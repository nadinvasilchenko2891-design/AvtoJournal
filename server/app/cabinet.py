"""Кабинет партнёра (Telegram мини-приложение /mini/cabinet).

Роли определяются по подписанным данным Telegram (initData): магазин, мастер, водитель (привязанный телефон).
Магазин: запросы (новые / отвечено / выбрали вас), запрос целиком с «добавить вариант», мой прайс, неделя, профиль.
Мастер: записи (сегодня / завтра / неделя / ждут ответа), запись целиком с историей визитов к этому мастеру, график, неделя, профиль.
Водитель: основа — мои запросы и записи только для чтения.
"""
from __future__ import annotations

import json
import logging
from datetime import timedelta

from . import masters, parts, telegram

log = logging.getLogger("avtojournal.cabinet")

SCHEMA = """
ALTER TABLE shops ADD COLUMN IF NOT EXISTS prices_skipped int NOT NULL DEFAULT 0;
ALTER TABLE shops ADD COLUMN IF NOT EXISTS prices_skipped_rows jsonb NOT NULL DEFAULT '[]'::jsonb;
"""


class CabError(Exception):
    def __init__(self, status: int, message: str):
        self.status, self.message = status, message


def cabinet_url(anchor: str = "") -> str:
    return telegram.public_url() + "/mini/cabinet" + (f"#{anchor}" if anchor else "")


def open_button(anchor: str, text: str = "🗂 Открыть в кабинете") -> list:
    return [{"text": text, "web_app": {"url": cabinet_url(anchor)}}]


async def set_menu(chat_id: int) -> None:
    """Кнопка «Кабинет» слева от поля ввода у партнёра."""
    try:
        await telegram.api().call("setChatMenuButton", chat_id=chat_id,
                                  menu_button={"type": "web_app", "text": "Кабинет", "web_app": {"url": cabinet_url()}})
    except Exception as e:
        log.warning("Кнопка меню %s: %s", chat_id, e)


async def who(c, init: str) -> dict:
    uid = masters.check_init_data(init)
    if uid is None:
        raise CabError(401, "Откройте кабинет из Telegram")
    shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1 AND reg_step IS NULL", uid)
    master = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1 AND reg_step IS NULL", uid)
    devs = [r["device_id"] for r in await c.fetch("SELECT device_id FROM tg_devices WHERE chat_id=$1", uid)]
    return {"uid": uid, "shop": shop, "master": master, "devices": devs}


def roles(w: dict) -> list[str]:
    from .admin import is_admin
    return [r for r, ok in (("shop", w["shop"]), ("master", w["master"]), ("driver", w["devices"]), ("admin", is_admin(w["uid"]))) if ok]


async def admin_uid(c, init: str) -> int:
    """Только владелец: проверка подписи Telegram + номер админ-чата."""
    from .admin import is_admin
    uid = masters.check_init_data(init)
    if uid is None:
        raise CabError(401, "Откройте кабинет из Telegram")
    if not is_admin(uid):
        raise CabError(403, "Только для владельца")
    return uid


async def _paused(c, w: dict) -> dict:
    """Выключенные разделы (/parts off, /masters off) в кабинете не показываем."""
    if w["shop"] and await parts.mode(c) == "off":
        w["shop"] = None
    if w["master"] and await masters.mode(c) == "off":
        w["master"] = None
    return w


async def me(c, init: str) -> dict:
    w = await _paused(c, await who(c, init))
    rs = roles(w)
    if not rs:
        raise CabError(404, "Кабинет для партнёров и водителей с подключённым приложением")
    return {"roles": rs,
            "shop": {"name": w["shop"]["name"], "active": w["shop"]["active"]} if w["shop"] else None,
            "master": {"name": w["master"]["name"], "active": w["master"]["active"]} if w["master"] else None}


def _ms(t) -> int:
    return int(t.timestamp() * 1000)


def _jl(v):
    return v if isinstance(v, (dict, list)) else json.loads(v or "null")


# ======================= магазин =======================

async def _shop(c, init: str):
    w = await _paused(c, await who(c, init))
    if not w["shop"]:
        raise CabError(403, "Вы не подключены как магазин")
    return w["shop"]


async def shop_requests(c, init: str, tab: str) -> list[dict]:
    s = await _shop(c, init)
    rows = await c.fetch(
        """SELECT r.*, ps.created_at AS sent_at,
                  (SELECT count(*) FROM part_answers a WHERE a.request_id=r.id AND a.shop_id=$1) AS mine,
                  (SELECT bool_or(chosen) FROM part_answers a WHERE a.request_id=r.id AND a.shop_id=$1) AS chosen,
                  (SELECT count(DISTINCT shop_id) FROM part_answers a WHERE a.request_id=r.id AND a.status<>'none') AS shops
           FROM part_sends ps JOIN part_requests r ON r.id=ps.request_id
           WHERE ps.shop_id=$1 AND ps.created_at > now() - interval '14 days' ORDER BY ps.created_at DESC LIMIT 100""",
        s["id"],
    )
    out = []
    for r in rows:
        open_ = r["state"] != "closed" and parts.now() - r["created_at"] <= parts.REQUEST_TTL
        kind = "chosen" if r["chosen"] else ("answered" if r["mine"] else ("new" if open_ else "missed"))
        if tab != kind and not (tab == "answered" and kind == "chosen"):
            continue
        out.append({"id": r["id"], "what": r["what"], "car": parts.car_line(_jl(r["car"]) or {}), "urgency": parts.URGENCY.get(r["urgency"], ""),
                    "quality": parts.QUALITY.get(r["quality"], ""), "at": _ms(r["sent_at"]), "kind": kind, "shops": r["shops"], "open": open_})
    return out


async def shop_request(c, init: str, rid: int) -> dict:
    s = await _shop(c, init)
    r = await c.fetchrow("SELECT r.* FROM part_requests r JOIN part_sends ps ON ps.request_id=r.id AND ps.shop_id=$2 WHERE r.id=$1", rid, s["id"])
    if r is None:
        raise CabError(404, "Запрос не найден")
    mine = await c.fetch("SELECT * FROM part_answers WHERE request_id=$1 AND shop_id=$2 ORDER BY variant", rid, s["id"])
    others = await c.fetch("SELECT price FROM part_answers WHERE request_id=$1 AND shop_id<>$2 AND status<>'none' AND price IS NOT NULL", rid, s["id"])
    req = {"what": r["what"], "car": _jl(r["car"]) or {}, "vin": r["vin"], "quality": r["quality"], "urgency": r["urgency"]}
    exact, similar, _ = await parts.match_prices(c, s["id"], req)
    hits = ([exact] if exact else []) + list(similar or [])[:4]
    open_ = not await parts._can_answer(c, s, rid)
    return {
        "id": rid, "what": r["what"], "car": parts.car_line(req["car"]), "vin": r["vin"], "urgency": parts.URGENCY.get(r["urgency"], ""),
        "quality": parts.QUALITY.get(r["quality"], ""), "open": open_, "at": _ms(r["created_at"]),
        "mine": [{"variant": a["variant"], "status": a["status"], "status_t": parts.STATUS.get(a["status"], ""), "note": a["note"],
                  "price": float(a["price"]) if a["price"] is not None else None, "auto": a["auto"], "chosen": a["chosen"]} for a in mine],
        "others": {"count": len(others), "min": float(min(x["price"] for x in others)) if others else None},
        "price_hits": [{"id": p["id"], "note": parts.price_note(p), "price": float(p["price"])} for p in hits],
        "can_add": open_ and bool(await parts.next_variant(c, rid, s["id"])),
    }


async def shop_answer(c, init: str, rid: int, body: dict) -> dict:
    s = await _shop(c, init)
    status = body.get("status")
    if status not in ("have", "order", "none"):
        raise CabError(400, "Укажите: есть, под заказ или нет")
    price = None
    note = str(body.get("note") or "").strip()[:160]
    if status != "none":
        try:
            price = float(str(body.get("price")).replace(",", ".").replace(" ", ""))
        except ValueError:
            raise CabError(400, "Цена цифрами")
        if not 0 < price < 10_000_000:
            raise CabError(400, "Проверьте цену")
    variant = 1
    if status != "none":
        variant = await parts.next_variant(c, rid, s["id"])
        if not variant:
            raise CabError(400, f"Уже {parts.MAX_VARIANTS} варианта — больше нельзя")
    err = await parts._answer(c, s, rid, status, price, note, variant=variant)
    if err:
        raise CabError(400, err)
    return await shop_request(c, init, rid)


async def shop_prices(c, init: str, q: str = "") -> dict:
    s = await _shop(c, init)
    n = await c.fetchval("SELECT count(*) FROM shop_prices WHERE shop_id=$1", s["id"])
    used = await c.fetchval("""SELECT count(*) FROM part_answers WHERE shop_id=$1 AND auto AND created_at > now() - interval '7 days'""", s["id"])
    found = []
    q = q.strip()
    if len(q) >= 2:
        an = parts.norm_article(q)
        found = await c.fetch(
            """SELECT * FROM shop_prices WHERE shop_id=$1 AND (art_norm LIKE $2 OR name ILIKE $3 OR cross_nums LIKE $4) ORDER BY price LIMIT 30""",
            s["id"], (an or "\x00") + "%", f"%{q}%", f"% {an or chr(0)}%",
        )
    return {"count": n, "updated": _ms(s["prices_at"]) if s["prices_at"] else None, "auto_week": used,
            "skipped": s["prices_skipped"], "skipped_rows": _jl(s["prices_skipped_rows"])[:10],
            "found": [{"article": p["article"], "name": p["name"], "brand": p["brand"], "price": float(p["price"]),
                       "qty": float(p["qty"]) if p["qty"] is not None else None} for p in found]}


async def shop_week(c, init: str) -> dict:
    s = await _shop(c, init)
    sid = s["id"]
    got = await c.fetchval("SELECT count(*) FROM part_sends WHERE shop_id=$1 AND created_at > now() - interval '7 days'", sid)
    ans = await c.fetchval("""SELECT count(DISTINCT a.request_id) FROM part_answers a JOIN part_sends ps ON ps.request_id=a.request_id AND ps.shop_id=a.shop_id
                              WHERE a.shop_id=$1 AND ps.created_at > now() - interval '7 days' AND a.status<>'none'""", sid)
    chosen = await c.fetchval("""SELECT count(DISTINCT a.request_id) FROM part_answers a JOIN part_sends ps ON ps.request_id=a.request_id AND ps.shop_id=a.shop_id
                                 WHERE a.shop_id=$1 AND ps.created_at > now() - interval '7 days' AND a.chosen""", sid)
    reply = await c.fetchval("""SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM a.created_at - ps.created_at))
                                FROM part_answers a JOIN part_sends ps ON ps.request_id=a.request_id AND ps.shop_id=a.shop_id
                                WHERE a.shop_id=$1 AND a.variant=1 AND NOT a.auto AND ps.created_at > now() - interval '7 days'""", sid)
    miss = await c.fetch("""SELECT r.what FROM part_sends ps JOIN part_requests r ON r.id=ps.request_id
                            WHERE ps.shop_id=$1 AND ps.created_at > now() - interval '7 days'
                              AND NOT EXISTS (SELECT 1 FROM part_answers a WHERE a.request_id=r.id AND a.shop_id=$1 AND a.status<>'none')
                            ORDER BY ps.created_at DESC LIMIT 30""", sid)
    tops: dict[str, int] = {}
    for r in miss:
        k = " ".join(r["what"].lower().split()[:3])
        tops[k] = tops.get(k, 0) + 1
    return {"got": got, "answered": ans, "chosen": chosen, "reply_min": round(reply / 60) if reply is not None else None,
            "missing": [{"what": k, "n": v} for k, v in sorted(tops.items(), key=lambda x: -x[1])[:6]]}


async def shop_profile(c, init: str, body: dict | None) -> dict:
    s = await _shop(c, init)
    if body:
        await c.execute("UPDATE shops SET name=$2, address=$3, phone=$4, active=$5 WHERE id=$1", s["id"],
                        str(body.get("name", s["name"]))[:80] or s["name"], str(body.get("address", s["address"]))[:160],
                        str(body.get("phone", s["phone"]))[:32], bool(body.get("active", s["active"])))
        s = await c.fetchrow("SELECT * FROM shops WHERE id=$1", s["id"])
    return {"name": s["name"], "address": s["address"], "phone": s["phone"], "active": s["active"], "city": s["city"]}


# ======================= мастер =======================

async def _master(c, init: str):
    w = await _paused(c, await who(c, init))
    if not w["master"]:
        raise CabError(403, "Вы не подключены как мастер")
    return w["master"]


def _bk(b, m) -> dict:
    v = masters.booking_view(b, m)
    v.update({"driver_name": b["driver_name"], "driver_phone": b["driver_phone"], "phone_ok": b["phone_ok"]})
    return v


async def master_bookings(c, init: str, tab: str) -> dict:
    m = await _master(c, init)
    mm = await masters.with_days(c, m)
    today = masters.kyiv_now().date()
    if tab == "pending":
        rows = await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND state IN ('new','callback') ORDER BY id", m["id"])
    else:
        a, z = {"today": (today, today), "tomorrow": (today + timedelta(days=1),) * 2, "week": (today, today + timedelta(days=6))}.get(tab, (today, today))
        rows = await c.fetch("""SELECT * FROM bookings WHERE master_id=$1 AND date BETWEEN $2 AND $3 AND state IN ('confirmed','proposed','done')
                                ORDER BY date, part""", m["id"], a, z)
    pending = await c.fetchval("SELECT count(*) FROM bookings WHERE master_id=$1 AND state IN ('new','callback')", m["id"])
    w = masters.week_day(mm, today)
    return {"items": [_bk(b, mm) for b in rows], "pending": pending,
            "today": {"hours": f"{masters.fmt_hm(w['from'])}–{masters.fmt_hm(w['to'])}" if w else None, "closed": bool(w and w["closed"])}}


async def master_booking(c, init: str, bid: int) -> dict:
    m = await _master(c, init)
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
    if b is None:
        raise CabError(404, "Запись не найдена")
    v = _bk(b, await masters.with_days(c, m))
    v["extras"] = [{"id": e["id"], "text": e["text"], "price": float(e["price"]) if e["price"] is not None else None, "state": e["state"]}
                   for e in await c.fetch("SELECT * FROM booking_extras WHERE booking_id=$1 ORDER BY id", bid)]
    hist = await c.fetch("""SELECT * FROM bookings WHERE master_id=$1 AND device_id=$2 AND vehicle=$3 AND id<>$4 AND state='done'
                            ORDER BY date DESC LIMIT 10""", m["id"], b["device_id"], b["vehicle"], bid)
    v["history"] = [{"id": h["id"], "date": h["date"].isoformat() if h["date"] else None, "items": masters.items_of(h),
                     "total": (_jl(h["done"]) or {}).get("total"), "stars": h["stars"]} for h in hist]
    return v


async def master_action(c, init: str, body: dict) -> dict:
    m = await _master(c, init)
    act = body.get("action")
    if act == "delay":
        mins = int(body.get("minutes") or 0)
        if not 5 <= mins <= 600:
            raise CabError(400, "От 5 минут до 10 часов")
        return {"text": await masters.apply_delay(c, m, mins)}
    if act in ("finish", "away"):
        until = body.get("until") if act == "away" else None
        if act == "away" and masters.hm(until or "") is None:
            raise CabError(400, "До скольки?")
        await masters.close_ask(c, m, "fin" if act == "finish" else "aw", masters.fmt_hm(masters.hm(until)) if until else None)
        return {"text": "Отправил в бот — подтвердите там, что делать с записями."}
    raise CabError(400, "Неизвестное действие")


async def master_week(c, init: str) -> dict:
    m = await _master(c, init)
    rows = await c.fetch("SELECT state, done, stars FROM bookings WHERE master_id=$1 AND created_at > now() - interval '7 days'", m["id"])
    done = [r for r in rows if r["state"] == "done"]
    stars = [r["stars"] for r in done if r["stars"]]
    return {"got": len(rows), "confirmed": sum(r["state"] in ("confirmed", "done") for r in rows), "done": len(done),
            "declined": sum(r["state"] in ("declined", "cancelled") for r in rows),
            "total": sum(((_jl(r["done"]) or {}).get("total") or 0) for r in done),
            "stars": round(sum(stars) / len(stars), 1) if stars else None,
            "extras_yes": await c.fetchval("""SELECT count(*) FROM booking_extras e JOIN bookings b ON b.id=e.booking_id
                                              WHERE b.master_id=$1 AND e.state='yes' AND e.created_at > now() - interval '7 days'""", m["id"])}


async def master_profile(c, init: str, body: dict | None) -> dict:
    m = await _master(c, init)
    if body:
        await c.execute("UPDATE masters SET name=$2, address=$3, phone=$4, active=$5 WHERE id=$1", m["id"],
                        str(body.get("name", m["name"]))[:80] or m["name"], str(body.get("address", m["address"]))[:160],
                        str(body.get("phone", m["phone"]))[:32], bool(body.get("active", m["active"])))
        m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"])
    return {"name": m["name"], "address": m["address"], "phone": m["phone"], "active": m["active"], "specs": list(m["specs"] or [])}


# ======================= водитель (основа) =======================

async def driver(c, init: str) -> dict:
    w = await who(c, init)
    if not w["devices"]:
        raise CabError(403, "Подключите Telegram в приложении: Настройки → Telegram")
    reqs, bks = [], []
    for d in w["devices"]:
        reqs += await parts.my_requests(c, d)
        bks += await masters.my_bookings(c, d, None)
    return {"requests": reqs[:30], "bookings": bks[:30]}
