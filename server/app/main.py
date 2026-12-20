"""
Сервер АвтоЖурнала.

Сейчас: карта автомобильных мест (из OpenStreetMap).
Дальше здесь же: правки мест от водителей, цены, Telegram-бот, облачная синхронизация.
"""
from __future__ import annotations

from contextlib import asynccontextmanager

import hmac
import logging
import os

from fastapi import FastAPI, Header, HTTPException, Query, Request
from pydantic import BaseModel

from . import cabinet, crashes, db, edits, masters, parts, telegram
from .osm import FUELS, KINDS, SERVICES

VERSION = "0.7.9"
log = logging.getLogger("avtojournal")


@asynccontextmanager
async def lifespan(app: FastAPI):
    app.state.pool = await db.connect()
    async with app.state.pool.acquire() as c:
        # два процесса стартуют одновременно — создаём таблицы по очереди
        async with c.transaction():
            await c.execute("SELECT pg_advisory_xact_lock(4207001)")
            await c.execute(telegram.SCHEMA)
            await c.execute(edits.SCHEMA)
            await c.execute(parts.SCHEMA)
            await c.execute(masters.SCHEMA)
            await c.execute(cabinet.SCHEMA)
            await c.execute(crashes.SCHEMA)
    if telegram.token() and os.environ.get("TG_SET_WEBHOOK", "1") != "0":
        try:
            res = await telegram.api().set_webhook(telegram.public_url() + "/tg/webhook", telegram.webhook_secret())
            log.warning("Telegram webhook: %s", res.get("description", res.get("ok")))
        except Exception as e:  # сервер работает и без бота
            log.warning("Telegram webhook не установлен: %s", e)
    weekly = None
    if os.environ.get("PARTS_WEEKLY", "1") != "0":
        import asyncio
        weekly = asyncio.create_task(parts.weekly_loop(app.state.pool))
        mloop = asyncio.create_task(masters.loop(app.state.pool))
    yield
    if weekly:
        weekly.cancel()
        mloop.cancel()
    await app.state.pool.close()


app = FastAPI(title="АвтоЖурнал API", version=VERSION, lifespan=lifespan, docs_url="/docs", redoc_url=None)


def parse_kinds(kinds: str | None) -> list[str] | None:
    if not kinds:
        return None
    out = [k.strip() for k in kinds.split(",") if k.strip()]
    bad = [k for k in out if k not in KINDS]
    if bad:
        raise HTTPException(400, f"Неизвестные виды мест: {', '.join(bad)}")
    return out or None


@app.get("/")
async def root():
    return {"service": "АвтоЖурнал API", "version": VERSION, "docs": "/docs"}


@app.get("/health")
async def health():
    async with app.state.pool.acquire() as c:
        postgis = await c.fetchval("SELECT postgis_version()")
        places = await c.fetchval("SELECT count(*) FROM places")
        last = await c.fetchrow("SELECT finished_at, found FROM imports ORDER BY id DESC LIMIT 1")
    return {
        "ok": True,
        "version": VERSION,
        "postgis": postgis,
        "places": places,
        "last_import": {"at": last["finished_at"].isoformat(), "found": last["found"]} if last else None,
    }


@app.get("/v1/kinds")
async def kinds():
    """Виды мест, специализации СТО и виды топлива — для фильтров на карте."""
    return {
        "kinds": [{"id": k, "title": t} for k, t in KINDS.items()],
        "services": list(SERVICES.values()) + ["самообслуживание", "круглосуточно"],
        "fuels": list(FUELS.values()),
    }


@app.get("/v1/places/nearby")
async def places_nearby(
    lat: float = Query(..., ge=-90, le=90),
    lon: float = Query(..., ge=-180, le=180),
    radius_km: float = Query(10, gt=0, le=100),
    kinds: str | None = Query(None, description="через запятую: fuel,tyres,car_repair…"),
    limit: int = Query(100, ge=1, le=500),
):
    """Места рядом с точкой, ближайшие первыми."""
    async with app.state.pool.acquire() as c:
        items = await db.nearby(c, lat, lon, radius_km * 1000, parse_kinds(kinds), limit)
    return {"items": items}


@app.get("/v1/places/bbox")
async def places_bbox(
    s: float = Query(..., ge=-90, le=90),
    w: float = Query(..., ge=-180, le=180),
    n: float = Query(..., ge=-90, le=90),
    e: float = Query(..., ge=-180, le=180),
    kinds: str | None = None,
    limit: int = Query(500, ge=1, le=2000),
):
    """Места в видимой части карты."""
    if s >= n or w >= e:
        raise HTTPException(400, "Неверная область карты")
    if (n - s) * (e - w) > 4:  # примерно 200×150 км — дальше карта должна приблизиться
        raise HTTPException(400, "Слишком большая область — приблизьте карту")
    async with app.state.pool.acquire() as c:
        items = await db.in_bbox(c, s, w, n, e, parse_kinds(kinds), limit)
    return {"items": items}


@app.get("/v1/places/{place_id:path}")
async def place(place_id: str):
    async with app.state.pool.acquire() as c:
        p = await db.get_place(c, place_id)
    if not p:
        raise HTTPException(404, "Место не найдено")
    return p


# ======================= Telegram: копии в чат =======================

class LinkIn(BaseModel):
    device_id: str
    secret: str


def need_bot():
    if not telegram.token():
        raise HTTPException(503, "Бот не настроен на сервере")


async def device(c, device_id: str | None, secret: str | None):
    if not device_id or not secret:
        raise HTTPException(401, "Нет ключа устройства")
    row = await telegram.check_device(c, device_id, secret)
    if row is None:
        raise HTTPException(401, "Устройство не найдено — подключите Telegram заново")
    return row


@app.post("/v1/tg/link")
async def tg_link(body: LinkIn):
    """Ссылка для привязки телефона к Telegram: открыть → «Старт»."""
    need_bot()
    async with app.state.pool.acquire() as c:
        code = await telegram.start_link(c, body.device_id, body.secret)
    if code is None:
        raise HTTPException(400, "Неверный ключ устройства")
    return {"url": f"https://t.me/{telegram.bot_username()}?start={code}", "expires_min": 30}


@app.get("/v1/tg/status")
async def tg_status(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        row = await telegram.check_device(c, x_device_id or "", x_device_secret or "")
    if row is None or row["chat_id"] is None:
        return {"linked": False}
    return {
        "linked": True,
        "name": row["tg_name"],
        "last_backup": row["last_backup"].isoformat() if row["last_backup"] else None,
        "backups": row["backups"],
    }


@app.post("/v1/tg/backup")
async def tg_backup(
    request: Request,
    filename: str = Query("AvtoJournal.zip", max_length=120),
    caption: str = Query("", max_length=1000),
    x_device_id: str | None = Header(None),
    x_device_secret: str | None = Header(None),
):
    """Копия транзитом: тело запроса — zip-файл, сразу уходит в Telegram, на сервере не хранится."""
    need_bot()
    content = await request.body()
    if not content[:2] == b"PK":
        raise HTTPException(400, "Это не файл копии")
    async with app.state.pool.acquire() as c:
        dev = await device(c, x_device_id, x_device_secret)
        ok, msg = await telegram.send_backup(c, dev, filename, content, caption)
    if not ok:
        raise HTTPException(409, msg)
    return {"ok": True, "message": msg}


@app.post("/v1/tg/unlink")
async def tg_unlink(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        dev = await device(c, x_device_id, x_device_secret)
        if dev["chat_id"] is not None and telegram.token():
            try:
                await telegram.api().send_message(dev["chat_id"], "Копии отключены в приложении.")
            except Exception:
                pass
        await c.execute("UPDATE tg_devices SET chat_id=NULL, linked_at=NULL WHERE device_id=$1", dev["device_id"])
    return {"ok": True}


@app.post("/tg/webhook")
async def tg_webhook(request: Request, x_telegram_bot_api_secret_token: str | None = Header(None)):
    """Сюда Telegram присылает сообщения боту. Чужие запросы без секрета отбрасываем."""
    if not telegram.token() or not hmac.compare_digest(x_telegram_bot_api_secret_token or "", telegram.webhook_secret()):
        raise HTTPException(403, "forbidden")
    upd = await request.json()
    async with app.state.pool.acquire() as c:
        try:
            if upd.get("callback_query"):
                if await crashes.handle_callback(c, upd["callback_query"]):
                    pass
                elif not await masters.handle_callback(c, upd["callback_query"]) and not await parts.handle_callback(c, upd["callback_query"]):
                    await edits.handle_callback(c, upd["callback_query"])
            elif not await masters.handle_update(c, upd) and not await parts.handle_update(c, upd):
                await telegram.handle_update(c, upd)
        except Exception as e:
            log.warning("Ошибка обработки сообщения бота: %s", e)
    return {"ok": True}


# ======================= Правки мест от водителей =======================

class EditIn(BaseModel):
    place_id: str
    name: str | None = None
    phone: str | None = None
    opening_hours: str | None = None
    services: list[str] | None = None
    fuels: list[str] | None = None
    report: str | None = None


def client_ip(request: Request) -> str:
    """Адрес водителя. Сервер стоит за Apache: он ДОПИСЫВАЕТ настоящий адрес в конец X-Forwarded-For.
    Первые адреса в заголовке может подставить сам телефон (подделка, чтобы обойти лимиты), поэтому берём последний."""
    fwd = request.headers.get("x-forwarded-for", "")
    parts = [p.strip() for p in fwd.split(",") if p.strip()]
    return (parts[-1] if parts else (request.client.host if request.client else ""))[:64]


@app.post("/v1/edits")
async def edit_place(body: EditIn, request: Request, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    """«Исправить»: правка попадает на проверку, на карте — только после «Принять»."""
    async with app.state.pool.acquire() as c:
        try:
            dev = await edits.check_device(c, x_device_id or "", x_device_secret or "")
            place = await db.get_place(c, body.place_id)
            if not place:
                raise edits.EditError(404, "Место не найдено")
            return await edits.submit(c, place, dev, body.model_dump(), client_ip(request))
        except edits.EditError as e:
            raise HTTPException(e.status, e.message)


class NewPlaceIn(BaseModel):
    kind: str
    lat: float
    lon: float
    my_lat: float | None = None
    my_lon: float | None = None
    name: str | None = None
    phone: str | None = None
    opening_hours: str | None = None
    services: list[str] | None = None
    fuels: list[str] | None = None


@app.post("/v1/places/new")
async def new_place(body: NewPlaceIn, request: Request, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    """«Добавить место»: только рядом с водителем, на карте — после проверки."""
    async with app.state.pool.acquire() as c:
        try:
            dev = await edits.check_device(c, x_device_id or "", x_device_secret or "")
            return await edits.submit_new(c, dev, body.model_dump(), client_ip(request))
        except edits.EditError as e:
            raise HTTPException(e.status, e.message)


@app.get("/v1/edits/mine")
async def my_edits(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    """Состояние моих правок: pending / accepted / rejected."""
    async with app.state.pool.acquire() as c:
        try:
            await edits.check_device(c, x_device_id or "", x_device_secret or "")
        except edits.EditError as e:
            raise HTTPException(e.status, e.message)
        return {"items": await edits.mine(c, x_device_id)}


# ======================= Запрос запчасти по магазинам =======================

@app.get("/v1/features")
async def features():
    """Что сейчас включено на сервере (переключатель у владельца в боте: /parts on|pilot|off)."""
    async with app.state.pool.acquire() as c:
        f = await parts.features(c)
        f["masters"] = await masters.features(c)
        return f


class CarIn(BaseModel):
    brand: str | None = None
    model: str | None = None
    year: str | None = None
    engine: str | None = None
    fuel: str | None = None
    gearbox: str | None = None


class PartRequestIn(BaseModel):
    what: str = ""
    urgency: str = "week"
    quality: str = "any"
    car: CarIn | None = None
    vin: str | None = None
    photo_b64: str | None = None
    lat: float | None = None
    lon: float | None = None
    vehicle: str | None = None


async def _parts_dev(c, x_device_id, x_device_secret):
    try:
        return await edits.check_device(c, x_device_id or "", x_device_secret or "")
    except edits.EditError as e:
        raise HTTPException(e.status, e.message)


@app.post("/v1/parts/requests")
async def parts_create(body: PartRequestIn, request: Request, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        dev = await _parts_dev(c, x_device_id, x_device_secret)
        try:
            data = body.model_dump()
            data["car"] = (body.car.model_dump() if body.car else {})
            return await parts.create_request(c, dev, data, client_ip(request))
        except parts.PartsError as e:
            raise HTTPException(e.status, e.message)


@app.get("/v1/parts/requests")
async def parts_mine(vehicle: str | None = Query(None, max_length=64), x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return {"items": await parts.my_requests(c, x_device_id, vehicle)}


@app.get("/v1/parts/requests/{rid}")
async def parts_view(rid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await parts.request_view(c, rid, x_device_id)
        except parts.PartsError as e:
            raise HTTPException(e.status, e.message)


@app.post("/v1/parts/requests/{rid}/close")
async def parts_close(rid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await parts.close(c, rid, x_device_id)
        except parts.PartsError as e:
            raise HTTPException(e.status, e.message)


class ChooseIn(BaseModel):
    name: str | None = None
    phone: str | None = None


@app.post("/v1/parts/answers/{aid}/choose")
async def parts_choose(aid: int, body: ChooseIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await parts.choose(c, aid, x_device_id, body.name or "", body.phone or "")
        except parts.PartsError as e:
            raise HTTPException(e.status, e.message)


class RateIn(BaseModel):
    price_ok: bool


@app.post("/v1/parts/answers/{aid}/rate")
async def parts_rate(aid: int, body: RateIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await parts.rate(c, aid, x_device_id, body.price_ok)
        except parts.PartsError as e:
            raise HTTPException(e.status, e.message)


# ======================= Запись к мастеру и уведомления водителю =======================

def _merr(e):
    raise HTTPException(e.status, e.message)


@app.get("/v1/masters")
async def masters_list(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return {"items": await masters.list_masters(c)}


@app.get("/v1/masters/{mid}")
async def master_get(mid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.master_card(c, mid)
        except masters.MasterError as e:
            _merr(e)


class BookingIn(BaseModel):
    master_id: int
    items: list[str] = []
    date: str | None = None
    part: str | None = None
    name: str | None = None
    phone: str | None = None
    vehicle: str | None = None
    car: dict | None = None


@app.post("/v1/bookings")
async def booking_create(body: BookingIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        dev = await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.create_booking(c, dev, body.model_dump())
        except masters.MasterError as e:
            _merr(e)


@app.get("/v1/bookings")
async def bookings_mine(vehicle: str | None = Query(None, max_length=64), x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return {"items": await masters.my_bookings(c, x_device_id, vehicle)}


@app.get("/v1/bookings/{bid}")
async def booking_view(bid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.booking_get(c, bid, x_device_id)
        except masters.MasterError as e:
            _merr(e)


@app.post("/v1/bookings/{bid}/accept")
async def booking_accept(bid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.driver_accept(c, bid, x_device_id)
        except masters.MasterError as e:
            _merr(e)


@app.post("/v1/bookings/{bid}/cancel")
async def booking_cancel(bid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.driver_cancel(c, bid, x_device_id)
        except masters.MasterError as e:
            _merr(e)


class PrefsIn(BaseModel):
    parts: bool | None = None
    masters: bool | None = None
    reminders: bool | None = None


@app.get("/v1/me/notify")
async def notify_get(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return await masters.prefs(c, x_device_id)


@app.post("/v1/me/notify")
async def notify_set(body: PrefsIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return await masters.set_prefs(c, x_device_id, body.model_dump())


@app.post("/v1/me/phone")
async def phone_ask(x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.ask_phone(c, x_device_id)
        except masters.MasterError as e:
            _merr(e)


class ReminderIn(BaseModel):
    text: str
    # месячная сводка: несколько строк, первая — заголовок
    digest: bool = False


@app.post("/v1/notify/reminder")
async def reminder_forward(body: ReminderIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.forward_reminder(c, x_device_id, body.text, digest=body.digest)
        except masters.MasterError as e:
            _merr(e)


# ---------- мини-приложение мастера (открывается кнопкой «📅 График» в боте) ----------

@app.get("/mini/schedule")
async def mini_schedule():
    from fastapi.responses import HTMLResponse
    return HTMLResponse(masters.MINI_HTML)


@app.get("/v1/master/schedule")
async def mini_get(x_tg_init: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        try:
            return masters.mini_state(await masters.mini_master(c, x_tg_init or ""))
        except masters.MasterError as e:
            _merr(e)


@app.post("/v1/master/schedule")
async def mini_post(body: dict, x_tg_init: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        try:
            m = await masters.mini_master(c, x_tg_init or "")
            return await masters.mini_save(c, m, body)
        except masters.MasterError as e:
            _merr(e)


# ---------- сборка 2: оценка, доп. работа, «рекомендовано мастером», даты в мини-приложении ----------

class RateBookingIn(BaseModel):
    stars: int | None = None
    price_ok: bool | None = None


@app.post("/v1/bookings/{bid}/rate")
async def booking_rate(bid: int, body: RateBookingIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.rate_booking(c, bid, x_device_id, body.stars, body.price_ok)
        except masters.MasterError as e:
            _merr(e)


class ExtraAnswerIn(BaseModel):
    answer: str


@app.post("/v1/extras/{eid}/answer")
async def extra_answer(eid: int, body: ExtraAnswerIn, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.answer_extra(c, eid, x_device_id, body.answer)
        except masters.MasterError as e:
            _merr(e)


@app.get("/v1/recommendations")
async def recs(vehicle: str | None = Query(None, max_length=64), x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        return {"items": await masters.recommendations(c, x_device_id, vehicle)}


@app.post("/v1/recommendations/{eid}/dismiss")
async def recs_dismiss(eid: int, x_device_id: str | None = Header(None), x_device_secret: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        await _parts_dev(c, x_device_id, x_device_secret)
        try:
            return await masters.dismiss_recommendation(c, eid, x_device_id)
        except masters.MasterError as e:
            _merr(e)


@app.get("/v1/master/days")
async def mini_days_get(x_tg_init: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        try:
            return {"items": await masters.mini_days(c, await masters.mini_master(c, x_tg_init or ""))}
        except masters.MasterError as e:
            _merr(e)


@app.post("/v1/master/days")
async def mini_days_set(body: dict, x_tg_init: str | None = Header(None)):
    async with app.state.pool.acquire() as c:
        try:
            m = await masters.mini_master(c, x_tg_init or "")
            if body.get("copy_week"):
                return {"items": await masters.mini_copy_week(c, m)}
            return {"items": await masters.mini_set_day(c, m, body)}
        except masters.MasterError as e:
            _merr(e)


# ---------- кабинет партнёра и водителя (мини-приложение /mini/cabinet) ----------

@app.get("/mini/cabinet")
async def mini_cabinet():
    from fastapi.responses import HTMLResponse
    from .cabinet_html import HTML
    return HTMLResponse(HTML)


async def _cab(fn, *args):
    async with app.state.pool.acquire() as c:
        try:
            return await fn(c, *args)
        except cabinet.CabError as e:
            raise HTTPException(e.status, e.message)
        except masters.MasterError as e:
            _merr(e)


@app.get("/v1/cab/me")
async def cab_me(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.me, x_tg_init or "")


@app.get("/v1/cab/shop/requests")
async def cab_shop_requests(tab: str = Query("new", max_length=16), x_tg_init: str | None = Header(None)):
    return {"items": await _cab(cabinet.shop_requests, x_tg_init or "", tab)}


@app.get("/v1/cab/shop/request/{rid}")
async def cab_shop_request(rid: int, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_request, x_tg_init or "", rid)


@app.post("/v1/cab/shop/request/{rid}/answer")
async def cab_shop_answer(rid: int, body: dict, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_answer, x_tg_init or "", rid, body)


@app.get("/v1/cab/shop/prices")
async def cab_shop_prices(q: str = Query("", max_length=60), x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_prices, x_tg_init or "", q)


@app.get("/v1/cab/shop/week")
async def cab_shop_week(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_week, x_tg_init or "")


@app.get("/v1/cab/shop/profile")
async def cab_shop_profile(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_profile, x_tg_init or "", None)


@app.post("/v1/cab/shop/profile")
async def cab_shop_profile_set(body: dict, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.shop_profile, x_tg_init or "", body)


@app.get("/v1/cab/master/bookings")
async def cab_master_bookings(tab: str = Query("today", max_length=16), x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_bookings, x_tg_init or "", tab)


@app.get("/v1/cab/master/booking/{bid}")
async def cab_master_booking(bid: int, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_booking, x_tg_init or "", bid)


@app.post("/v1/cab/master/action")
async def cab_master_action(body: dict, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_action, x_tg_init or "", body)


@app.get("/v1/cab/master/week")
async def cab_master_week(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_week, x_tg_init or "")


@app.get("/v1/cab/master/profile")
async def cab_master_profile(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_profile, x_tg_init or "", None)


@app.post("/v1/cab/master/profile")
async def cab_master_profile_set(body: dict, x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.master_profile, x_tg_init or "", body)


@app.get("/v1/cab/driver")
async def cab_driver(x_tg_init: str | None = Header(None)):
    return await _cab(cabinet.driver, x_tg_init or "")


# ---------- кабинет: вкладка «Админ» (только владелец) ----------

async def _adm(fn, init, *args):
    from . import admin
    async with app.state.pool.acquire() as c:
        try:
            await cabinet.admin_uid(c, init or "")
            return await fn(c, *args)
        except cabinet.CabError as e:
            raise HTTPException(e.status, e.message)
        except ValueError as e:
            raise HTTPException(400, str(e))


@app.get("/v1/cab/admin/state")
async def adm_state(x_tg_init: str | None = Header(None)):
    from . import admin
    return await _adm(admin.state, x_tg_init, VERSION)


@app.post("/v1/cab/admin/section")
async def adm_section(body: dict, x_tg_init: str | None = Header(None)):
    from . import admin
    return await _adm(admin.set_section, x_tg_init, str(body.get("what")), str(body.get("mode")))


@app.post("/v1/cab/admin/invite")
async def adm_invite(body: dict, x_tg_init: str | None = Header(None)):
    from . import admin
    return {"link": await _adm(admin.invite, x_tg_init, str(body.get("kind")))}


@app.post("/v1/cab/admin/map_update")
async def adm_map(x_tg_init: str | None = Header(None)):
    from . import admin
    return await _adm(admin.map_update, x_tg_init, app.state.pool)


@app.get("/v1/cab/admin/edits")
async def adm_edits(x_tg_init: str | None = Header(None)):
    from . import admin
    return {"items": await _adm(admin.pending_edits, x_tg_init)}


@app.post("/v1/cab/admin/edits/{eid}")
async def adm_edit(eid: int, body: dict, x_tg_init: str | None = Header(None)):
    from . import admin
    return await _adm(admin.decide_edit, x_tg_init, eid, str(body.get("action")))


# ---------- отчёты об ошибках приложения ----------

@app.post("/v1/crash")
async def crash_report(body: dict, request: Request):
    async with app.state.pool.acquire() as c:
        try:
            return await crashes.report(c, body, client_ip(request))
        except crashes.CrashError as e:
            raise HTTPException(e.status, e.message)
