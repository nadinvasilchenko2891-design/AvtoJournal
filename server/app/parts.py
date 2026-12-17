"""
Запрос запчасти по магазинам (пилот: Измаил).

Водитель в приложении пишет, что нужно → запрос уходит магазинам в Telegram-бот →
магазин жмёт «Есть / Под заказ / Нет» и пишет цену одним сообщением («1250 Bosch») →
водитель видит ответы и выбирает → магазин получает «Вас выбрали — отложите».

Магазины подключаются только по ссылке-приглашению от владельца (/invite в боте).
Прайс (Excel / CSV / выгрузка из 1С) магазин присылает файлом в бот: по точному артикулу
бот отвечает водителю сам, по похожему названию — подсказывает магазину кнопкой.

Переключатель — в боте у владельца: /parts on | pilot | off. Выключено — кнопка исчезает
у всех водителей сразу (приложение спрашивает /v1/features).
"""
from __future__ import annotations

import asyncio
import base64
import csv
import html
import io
import logging
import os
import json
import re
import secrets
from decimal import Decimal
from datetime import datetime, timedelta, timezone

import asyncpg

from . import edits, telegram

log = logging.getLogger("avtojournal.parts")

SCHEMA = """
CREATE TABLE IF NOT EXISTS app_flags (
    key   text PRIMARY KEY,
    value text NOT NULL
);
CREATE TABLE IF NOT EXISTS shop_invites (
    code       text PRIMARY KEY,
    created_at timestamptz NOT NULL DEFAULT now(),
    used_by    bigint
);
CREATE TABLE IF NOT EXISTS shops (
    id            serial PRIMARY KEY,
    chat_id       bigint UNIQUE NOT NULL,
    name          text NOT NULL DEFAULT '',
    address       text NOT NULL DEFAULT '',
    phone         text NOT NULL DEFAULT '',
    city          text NOT NULL DEFAULT 'Измаил',
    lat           double precision,
    lon           double precision,
    active        boolean NOT NULL DEFAULT true,
    reg_step      text,
    await_request bigint,
    await_status  text,
    last_weekly   timestamptz,
    prices_at     timestamptz,
    created_at    timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS part_requests (
    id          bigserial PRIMARY KEY,
    device_id   text NOT NULL,
    what        text NOT NULL,
    urgency     text NOT NULL DEFAULT 'week',
    quality     text NOT NULL DEFAULT 'any',
    car         jsonb NOT NULL DEFAULT '{}'::jsonb,
    vin         text NOT NULL DEFAULT '',
    has_photo   boolean NOT NULL DEFAULT false,
    lat         double precision,
    lon         double precision,
    state       text NOT NULL DEFAULT 'open',
    ip          text NOT NULL DEFAULT '',
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS part_requests_dev_idx ON part_requests (device_id, created_at);
CREATE TABLE IF NOT EXISTS part_sends (
    request_id bigint NOT NULL,
    shop_id    int NOT NULL,
    message_id bigint,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (request_id, shop_id)
);
CREATE TABLE IF NOT EXISTS part_answers (
    id          bigserial PRIMARY KEY,
    request_id  bigint NOT NULL,
    shop_id     int NOT NULL,
    status      text NOT NULL,
    price       numeric,
    note        text NOT NULL DEFAULT '',
    auto        boolean NOT NULL DEFAULT false,
    chosen      boolean NOT NULL DEFAULT false,
    sold        boolean NOT NULL DEFAULT false,
    price_ok    boolean,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (request_id, shop_id)
);
CREATE TABLE IF NOT EXISTS shop_prices (
    id       bigserial PRIMARY KEY,
    shop_id  int NOT NULL,
    article  text NOT NULL DEFAULT '',
    art_norm text NOT NULL DEFAULT '',
    name     text NOT NULL DEFAULT '',
    brand    text NOT NULL DEFAULT '',
    price    numeric NOT NULL,
    qty      numeric
);
CREATE INDEX IF NOT EXISTS shop_prices_art_idx ON shop_prices (art_norm);
ALTER TABLE shop_prices ADD COLUMN IF NOT EXISTS cross_nums text NOT NULL DEFAULT '';
ALTER TABLE part_requests ADD COLUMN IF NOT EXISTS vehicle text NOT NULL DEFAULT '';
ALTER TABLE part_answers ADD COLUMN IF NOT EXISTS variant int NOT NULL DEFAULT 1;
ALTER TABLE part_answers DROP CONSTRAINT IF EXISTS part_answers_request_id_shop_id_key;
CREATE UNIQUE INDEX IF NOT EXISTS part_answers_rsv ON part_answers (request_id, shop_id, variant);
ALTER TABLE shops ADD COLUMN IF NOT EXISTS await_variant int;
CREATE INDEX IF NOT EXISTS shop_prices_shop_idx ON shop_prices (shop_id);
"""

MODES = ("off", "pilot", "on")
URGENCY = {"today": "нужно сегодня", "week": "в течение недели"}
QUALITY = {"any": "любой бренд", "orig": "только оригинал", "cheap": "аналог подешевле"}
STATUS = {"have": "в наличии", "order": "под заказ", "none": "нет"}
REQUEST_TTL = timedelta(days=3)
MAX_PHOTO = 3 * 1024 * 1024
MAX_PRICE_FILE = 20 * 1024 * 1024
MAX_VARIANTS = 3


PAUSED = "⏸ Сервис для партнёров АвтоЖурнала временно на паузе. Мы напишем, когда снова включим."


class PartsError(Exception):
    def __init__(self, status: int, message: str):
        super().__init__(message)
        self.status = status
        self.message = message


def daily_limit() -> int:
    return edits._int_env("PARTS_DAILY", 5)


def city() -> str:
    return os.environ.get("PARTS_CITY", "Измаил")


def now() -> datetime:
    return datetime.now(timezone.utc)


# ======================= переключатель =======================

async def mode(c: asyncpg.Connection) -> str:
    v = await c.fetchval("SELECT value FROM app_flags WHERE key='parts'")
    return v if v in MODES else os.environ.get("PARTS_MODE", "pilot")


async def set_mode(c: asyncpg.Connection, m: str) -> None:
    await c.execute(
        "INSERT INTO app_flags (key, value) VALUES ('parts', $1) ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value", m,
    )


async def features(c: asyncpg.Connection) -> dict:
    m = await mode(c)
    shops = await c.fetchval("SELECT count(*) FROM shops WHERE active AND reg_step IS NULL")
    return {"parts": {"enabled": m != "off" and shops > 0, "pilot": m == "pilot", "city": city(), "shops": shops}}


# ======================= разбор текста =======================

def norm_article(s: str) -> str:
    return re.sub(r"[^0-9A-ZА-Я]", "", (s or "").upper())


def article_candidates(text: str) -> set[str]:
    """Похожие на артикул куски текста: латиница/цифры, есть цифра, длина от 5. «0 986 494 550» склеиваем."""
    toks = re.findall(r"[0-9A-Za-z][0-9A-Za-z\-./]*", text or "")
    out = set()
    for i in range(len(toks)):
        for j in range(i, min(i + 5, len(toks))):
            n = norm_article("".join(toks[i:j + 1]))
            if 5 <= len(n) <= 30 and any(ch.isdigit() for ch in n):
                out.add(n)
    return out


def stems(text: str) -> set[str]:
    words = re.findall(r"[a-zа-яёії]{4,}", (text or "").lower())
    skip = {"нужно", "нужна", "нужен", "комплект", "новый", "новые", "оригинал"}
    return {w[:5] for w in words if w not in skip}


_PRICE = re.compile(r"^\s*(\d[\d\s]{0,9}(?:[.,]\d{1,2})?)\s*(?:грн\.?|₴|uah)?\s*[,;:—-]?\s*(.*)$", re.I | re.S)


def parse_answer(text: str) -> tuple[float, str] | None:
    """«1250 Bosch 0986494» → (1250.0, «Bosch 0986494»)."""
    m = _PRICE.match(text or "")
    if not m:
        return None
    try:
        price = float(m.group(1).replace(" ", "").replace(",", "."))
    except ValueError:
        return None
    if price <= 0 or price > 10_000_000:
        return None
    return price, " ".join(m.group(2).split())[:160]


def money(v) -> str:
    v = float(v)
    s = f"{v:,.2f}".replace(",", " ").replace(".00", "").replace(".", ",")
    return s + " ₴"


def car_line(car: dict) -> str:
    a = " ".join(x for x in [car.get("brand", ""), car.get("model", "")] if x).strip()
    rest = [str(car[k]) for k in ("year", "engine", "fuel", "gearbox") if car.get(k)]
    return " · ".join([a] + rest) if a else " · ".join(rest)


def clean_request(body: dict) -> dict:
    what = " ".join(str(body.get("what") or "").split())[:200]
    if len(what) < 3 and not body.get("photo_b64"):
        raise PartsError(400, "Напишите, какая деталь нужна")
    if what:
        try:
            edits.check_text("Деталь", what)
        except edits.EditError as e:
            raise PartsError(400, e.message)
    car = body.get("car") or {}
    car = {k: " ".join(str(car.get(k) or "").split())[:40] for k in ("brand", "model", "year", "engine", "fuel", "gearbox") if car.get(k)}
    vin = norm_article(body.get("vin") or "")[:17]
    return {
        "what": what or "по фото",
        "urgency": body.get("urgency") if body.get("urgency") in URGENCY else "week",
        "quality": body.get("quality") if body.get("quality") in QUALITY else "any",
        "car": car,
        "vin": vin if len(vin) == 17 else "",
    }


# ======================= прайс =======================

HEAD = {
    "cross": ("кросс", "аналог", "замен", "оригинальн", "oem", "oe ", "oe-", "oe/"),
    "article": ("артикул", "код товара", "каталож", "номер", "article", "part", "арт"),
    "name": ("наименование", "название", "товар", "номенклатура", "name", "описание"),
    "brand": ("бренд", "производитель", "марка", "brand", "фирма"),
    "price": ("цена", "розн", "price", "стоимость", "грн"),
    "qty": ("остаток", "наличие", "кол", "qty", "склад"),
}


def _num(v) -> float | None:
    if v is None:
        return None
    if isinstance(v, (int, float)):
        return float(v)
    s = str(v).replace("\xa0", "").replace(" ", "").replace(",", ".")
    s = re.sub(r"[^\d.\-]", "", s)
    try:
        return float(s) if s else None
    except ValueError:
        return None


def _rows_from_file(filename: str, content: bytes) -> list[list]:
    low = filename.lower()
    if low.endswith((".xlsx", ".xlsm")):
        import openpyxl

        wb = openpyxl.load_workbook(io.BytesIO(content), read_only=True, data_only=True)
        ws = wb.worksheets[0]
        return [list(r) for r in ws.iter_rows(values_only=True)]
    if low.endswith((".csv", ".txt")):
        for enc in ("utf-8-sig", "cp1251"):
            try:
                text = content.decode(enc)
                break
            except UnicodeDecodeError:
                continue
        else:
            raise PartsError(400, "Не удалось прочитать файл")
        sample = text[:4000]
        delim = max([";", "\t", ","], key=sample.count)
        return [r for r in csv.reader(io.StringIO(text), delimiter=delim)]
    raise PartsError(400, "Пришлите прайс в формате Excel (.xlsx) или CSV. Старый .xls откройте в Excel и сохраните как .xlsx")


def parse_prices(filename: str, content: bytes) -> list[dict]:
    return parse_prices_ex(filename, content)[0]


def parse_prices_ex(filename: str, content: bytes) -> tuple[list[dict], list[str]]:
    """Строки прайса и пропущенные строки (без цены или без названия/артикула) — для кабинета."""
    rows = _rows_from_file(filename, content)
    # ищем строку заголовков среди первых 30
    cols: dict[str, int] = {}
    start = 0
    for i, r in enumerate(rows[:30]):
        found: dict[str, int] = {}
        for j, cell in enumerate(r):
            t = str(cell or "").strip().lower()
            if not t:
                continue
            for key, words in HEAD.items():
                if key not in found and any(t.startswith(w) or w in t for w in words):
                    found[key] = j
                    break
        if "price" in found and ("name" in found or "article" in found):
            cols, start = found, i + 1
            break
    if not cols:
        raise PartsError(400, "Не нашёл колонки. Нужна строка заголовков: «Артикул», «Наименование», «Цена» (и по желанию «Бренд», «Остаток»)")
    out = []
    skipped: list[str] = []
    for r in rows[start:]:
        def g(k):
            j = cols.get(k)
            return r[j] if j is not None and j < len(r) else None
        price = _num(g("price"))
        name = " ".join(str(g("name") or "").split())[:200]
        art = " ".join(str(g("article") or "").split())[:60]
        if not price or price <= 0 or (not name and not art):
            if any(str(x or "").strip() for x in r):
                skipped.append(" · ".join(str(x).strip() for x in r if str(x or "").strip())[:120])
            continue
        cross = " ".join(dict.fromkeys(n for n in (norm_article(x) for x in re.split(r"[;,/|\n]+", str(g("cross") or ""))) if len(n) >= 4))
        out.append({
            "article": art, "art_norm": norm_article(art), "name": name, "cross": cross,
            "brand": " ".join(str(g("brand") or "").split())[:60],
            "price": round(price, 2), "qty": _num(g("qty")),
        })
    if not out:
        raise PartsError(400, "В файле не нашлось строк с ценой")
    return out[:100_000], skipped


async def save_prices(c: asyncpg.Connection, shop_id: int, items: list[dict]) -> int:
    async with c.transaction():
        await c.execute("DELETE FROM shop_prices WHERE shop_id=$1", shop_id)
        await c.copy_records_to_table(
            "shop_prices",
            records=[(shop_id, i["article"], i["art_norm"], i["name"], i["brand"], Decimal(str(i["price"])),
                      Decimal(str(i["qty"])) if i["qty"] is not None else None, " " + i.get("cross", "") + " ") for i in items],
            columns=["shop_id", "article", "art_norm", "name", "brand", "price", "qty", "cross_nums"],
        )
        await c.execute("UPDATE shops SET prices_at=now() WHERE id=$1", shop_id)
    return len(items)


def price_note(p) -> str:
    return " ".join(x for x in [p["brand"], p["article"], p["name"]] if x)[:160]


async def match_prices(c: asyncpg.Connection, shop_id: int, req: dict) -> tuple[asyncpg.Record | None, list, list]:
    """(точный артикул в наличии — отвечаем сами; до 3 подсказок магазину; тот же артикул без остатка — для пометки).

    Есть артикул в запросе → подсказываем только этот артикул и его аналоги по кросс-номерам.
    Нет артикула → по названию, если совпали все слова (минимум два), чтобы «фильтр» не тянул все фильтры.
    """
    arts = list(article_candidates(req["what"]))
    exact, similar, absent = None, [], []
    if arts:
        same = await c.fetch("SELECT * FROM shop_prices WHERE shop_id=$1 AND art_norm = ANY($2::text[]) ORDER BY price", shop_id, arts)
        in_stock = [r for r in same if r["qty"] is None or r["qty"] > 0]
        absent = [r for r in same if not (r["qty"] is None or r["qty"] > 0)]
        if in_stock:
            exact = in_stock[0]
        # аналоги: у позиции в прайсе наш номер среди кросс-номеров, или её номер среди кросс-номеров найденной позиции
        crosses = {n for r in same for n in (r["cross_nums"] or "").split()}
        likes = [f"% {a} %" for a in arts]
        rows = await c.fetch(
            """SELECT * FROM shop_prices WHERE shop_id=$1 AND (qty IS NULL OR qty > 0)
               AND NOT (art_norm = ANY($2::text[]))
               AND (cross_nums LIKE ANY($3::text[]) OR art_norm = ANY($4::text[])) ORDER BY price LIMIT 3""",
            shop_id, arts, likes, list(crosses),
        )
        similar = list(rows)
    else:
        want = stems(req["what"])
        if len(want) >= 2:
            rows = await c.fetch(
                "SELECT * FROM shop_prices WHERE shop_id=$1 AND lower(name) LIKE ALL($2::text[]) AND (qty IS NULL OR qty > 0) ORDER BY price LIMIT 3",
                shop_id, [f"%{w}%" for w in want],
            )
            similar = list(rows)
    return exact, similar, absent


# ======================= сообщения магазинам =======================

def request_text(rid: int, req: dict) -> str:
    e = html.escape
    lines = [f"🔔 <b>Запрос №{rid}</b> · {URGENCY.get(req['urgency'], '')}", f"<b>{e(req['what'])}</b>"]
    car = req.get("car") or {}
    if car:
        lines.append(e(car_line(car)))
    if req.get("vin"):
        lines.append(f"VIN: <code>{e(req['vin'])}</code>")
    lines.append(f"{QUALITY.get(req['quality'], '')} · {city()}")
    return "\n".join(lines)


def request_buttons(rid: int, similar: list | None = None) -> list:
    rows = [[
        {"text": "✅ Есть", "callback_data": f"pa:h:{rid}"},
        {"text": "🕒 Под заказ", "callback_data": f"pa:o:{rid}"},
        {"text": "❌ Нет", "callback_data": f"pa:n:{rid}"},
    ]]
    for p in similar or []:
        rows.append([{"text": f"📋 {money(p['price'])} · {price_note(p)[:40]}", "callback_data": f"pp:{rid}:{p['id']}"}])
    from .cabinet import open_button
    rows.append(open_button(f"r{rid}"))
    return rows


async def send_to_shops(c: asyncpg.Connection, rid: int, req: dict, photo: bytes | None) -> int:
    shops = await c.fetch("SELECT * FROM shops WHERE active AND reg_step IS NULL AND city=$1 ORDER BY id", city())
    api = telegram.api()
    sent = 0
    for s in shops:
        exact, similar, absent = await match_prices(c, s["id"], req)
        text = request_text(rid, req)
        if absent and not exact:
            text += "\n\nВ прайсе: <b>" + html.escape(price_note(absent[0])) + "</b> — нет в наличии"
        if exact:
            note = price_note(exact)
            await c.execute(
                """INSERT INTO part_answers (request_id, shop_id, status, price, note, auto) VALUES ($1,$2,'have',$3,$4,true)
                   ON CONFLICT DO NOTHING""",
                rid, s["id"], exact["price"], note,
            )
            text += f"\n\n🤖 Ответил по вашему прайсу: <b>{money(exact['price'])}</b> · {html.escape(note)}\nЕсли цена другая — нажмите «Есть» и напишите правильную."
        if similar:
            text += ("\n\nАналоги из вашего прайса — нажмите, чтобы отправить водителю ещё вариант:" if exact else
                     "\n\nВ вашем прайсе подходящее — нажмите, чтобы отправить водителю:")
        try:
            if photo:
                res = await api.send_photo(s["chat_id"], photo, text, request_buttons(rid, similar))
            else:
                res = await api.send_buttons(s["chat_id"], text, request_buttons(rid, similar))
            mid = (res.get("result") or {}).get("message_id")
            await c.execute(
                "INSERT INTO part_sends (request_id, shop_id, message_id) VALUES ($1,$2,$3) ON CONFLICT DO NOTHING", rid, s["id"], mid,
            )
            sent += 1
        except Exception as ex:  # один недоступный магазин не мешает остальным
            log.warning("Магазин %s: не отправилось: %s", s["id"], ex)
    return sent


# ======================= водитель =======================

async def create_request(c: asyncpg.Connection, dev, body: dict, ip: str = "") -> dict:
    f = await features(c)
    if not f["parts"]["enabled"]:
        raise PartsError(403, "Запросы в магазины сейчас выключены")
    if dev["banned"]:
        # заблокированный не узнаёт о блокировке: запрос «отправлен», но магазинам не уходит
        rid = await c.fetchval(
            "INSERT INTO part_requests (device_id, what, state, ip, vehicle) VALUES ($1,$2,'hidden',$3,$4) RETURNING id",
            dev["device_id"], str(body.get("what") or "")[:200], ip, str(body.get("vehicle") or "")[:64],
        )
        return {"id": rid, "shops": f["parts"]["shops"]}
    today = await c.fetchval(
        "SELECT count(*) FROM part_requests WHERE device_id=$1 AND created_at > now() - interval '1 day'", dev["device_id"],
    )
    lim = daily_limit()
    if today >= lim:
        raise PartsError(429, f"Сегодня больше нельзя (до {lim} запросов в день) — продолжите завтра")
    req = clean_request(body)
    photo = None
    if body.get("photo_b64"):
        try:
            photo = base64.b64decode(body["photo_b64"], validate=False)
        except Exception:
            raise PartsError(400, "Фото не читается")
        if len(photo) > MAX_PHOTO or photo[:2] != b"\xff\xd8":
            raise PartsError(400, "Фото должно быть JPEG до 3 МБ")
    import json as _json

    rid = await c.fetchval(
        """INSERT INTO part_requests (device_id, what, urgency, quality, car, vin, has_photo, lat, lon, ip, vehicle)
           VALUES ($1,$2,$3,$4,$5::jsonb,$6,$7,$8,$9,$10,$11) RETURNING id""",
        dev["device_id"], req["what"], req["urgency"], req["quality"], _json.dumps(req["car"], ensure_ascii=False),
        req["vin"], photo is not None, body.get("lat"), body.get("lon"), ip, str(body.get("vehicle") or "")[:64],
    )
    n = await send_to_shops(c, rid, req, photo)
    return {"id": rid, "shops": n}


async def _own(c: asyncpg.Connection, rid: int, device_id: str) -> asyncpg.Record:
    r = await c.fetchrow("SELECT * FROM part_requests WHERE id=$1 AND device_id=$2", rid, device_id)
    if r is None:
        raise PartsError(404, "Запрос не найден")
    return r


async def shop_stats(c: asyncpg.Connection, shop_id: int) -> dict:
    row = await c.fetchrow(
        """SELECT count(*) FILTER (WHERE price_ok IS NOT NULL) AS rated,
                  count(*) FILTER (WHERE price_ok) AS ok,
                  avg(EXTRACT(EPOCH FROM (a.created_at - r.created_at)) / 60) FILTER (WHERE NOT a.auto) AS mins
           FROM part_answers a JOIN part_requests r ON r.id = a.request_id WHERE a.shop_id=$1""",
        shop_id,
    )
    return {"rated": row["rated"], "price_ok": row["ok"], "reply_min": int(row["mins"]) if row["mins"] is not None else None}


async def request_view(c: asyncpg.Connection, rid: int, device_id: str) -> dict:
    r = await _own(c, rid, device_id)
    total = await c.fetchval("SELECT count(*) FROM part_sends WHERE request_id=$1", rid)
    if r["state"] == "hidden":
        total = await c.fetchval("SELECT count(*) FROM shops WHERE active AND reg_step IS NULL")
    rows = await c.fetch(
        """SELECT a.*, s.name, s.address, s.phone, s.lat AS slat, s.lon AS slon FROM part_answers a
           JOIN shops s ON s.id = a.shop_id WHERE a.request_id=$1
           ORDER BY (a.status='none'), a.chosen DESC, a.shop_id, a.price NULLS LAST""",
        rid,
    )
    answers = []
    for a in rows:
        st = await shop_stats(c, a["shop_id"])
        chosen = bool(a["chosen"])
        answers.append({
            "id": a["id"], "variant": a["variant"], "shop_id": a["shop_id"], "status": a["status"], "price": float(a["price"]) if a["price"] is not None else None,
            "note": a["note"], "auto": a["auto"], "chosen": chosen, "price_ok": a["price_ok"],
            "shop": {
                "name": a["name"], "address": a["address"],
                # телефон магазина водитель видит всегда; телефон водителя магазин — только если его выбрали
                "phone": a["phone"], "lat": a["slat"], "lon": a["slon"],
                "rated": st["rated"], "price_ok": st["price_ok"], "reply_min": st["reply_min"],
            },
        })
    return {
        "id": r["id"], "what": r["what"], "urgency": r["urgency"], "quality": r["quality"],
        "state": "open" if r["state"] == "hidden" else r["state"],
        "created_at": int(r["created_at"].timestamp() * 1000),
        "shops_total": total, "answered": len({a["shop_id"] for a in answers}), "answers": answers,
    }


async def my_requests(c: asyncpg.Connection, device_id: str, vehicle: str | None = None) -> list[dict]:
    """Мои запросы; с vehicle — только для этой машины."""
    rows = await c.fetch(
        """SELECT r.id, r.what, r.state, r.created_at, r.vehicle,
                  (SELECT count(*) FROM part_answers a WHERE a.request_id=r.id AND a.status<>'none') AS offers
           FROM part_requests r WHERE r.device_id=$1 AND ($2::text IS NULL OR r.vehicle=$2) ORDER BY r.id DESC LIMIT 30""",
        device_id, vehicle,
    )
    return [{
        "id": r["id"], "what": r["what"], "state": "open" if r["state"] == "hidden" else r["state"],
        "created_at": int(r["created_at"].timestamp() * 1000), "offers": r["offers"], "vehicle": r["vehicle"],
    } for r in rows]


async def choose(c: asyncpg.Connection, answer_id: int, device_id: str, name: str = "", phone: str = "") -> dict:
    a = await c.fetchrow("SELECT * FROM part_answers WHERE id=$1", answer_id)
    if a is None:
        raise PartsError(404, "Ответ не найден")
    r = await _own(c, a["request_id"], device_id)
    if a["status"] == "none":
        raise PartsError(400, "У этого магазина нет детали")
    name = " ".join((name or "").split())[:40]
    phone = " ".join((phone or "").split())[:32]
    if phone:
        try:
            edits.check_phone(phone)
        except edits.EditError as e:
            raise PartsError(400, e.message)
    if name:
        try:
            edits.check_text("Имя", name)
        except edits.EditError as e:
            raise PartsError(400, e.message)
    shop = await c.fetchrow("SELECT * FROM shops WHERE id=$1", a["shop_id"])
    first = not a["chosen"]
    await c.execute("UPDATE part_answers SET chosen=true WHERE id=$1", answer_id)
    await c.execute("UPDATE part_requests SET state='chosen' WHERE id=$1 AND state='open'", r["id"])
    if first and shop and r["state"] != "hidden":
        until = "сегодня до 19:00" if r["urgency"] == "today" else "в ближайшие дни"
        who = ", ".join(x for x in [name, phone] if x) or "водитель не оставил контакт — приедет сам"
        text = (
            f"🎉 <b>Вас выбрали по запросу №{r['id']}</b>\n"
            f"Отложите: {html.escape(a['note'] or r['what'])} — {money(a['price']) if a['price'] is not None else 'цена при встрече'}\n"
            f"Водитель: {html.escape(who)}\nЗаберёт {until}"
        )
        try:
            btns = [{"text": "✅ Продано", "callback_data": f"ps:{answer_id}"}]
            if a["status"] == "order":
                btns.insert(0, {"text": "📦 Пришло", "callback_data": f"pr:{answer_id}"})
            await telegram.api().send_buttons(shop["chat_id"], text, [btns])
        except Exception as ex:
            log.warning("Магазин %s: не отправилось «выбрали»: %s", shop["id"], ex)
    return {"ok": True, "shop": {"name": shop["name"], "address": shop["address"], "phone": shop["phone"], "lat": shop["lat"], "lon": shop["lon"]}}


async def rate(c: asyncpg.Connection, answer_id: int, device_id: str, price_ok: bool) -> dict:
    a = await c.fetchrow("SELECT * FROM part_answers WHERE id=$1", answer_id)
    if a is None:
        raise PartsError(404, "Ответ не найден")
    await _own(c, a["request_id"], device_id)
    if not a["chosen"]:
        raise PartsError(400, "Оценить можно только выбранный магазин")
    await c.execute("UPDATE part_answers SET price_ok=$2 WHERE id=$1", answer_id, price_ok)
    return {"ok": True}


async def close(c: asyncpg.Connection, rid: int, device_id: str) -> dict:
    await _own(c, rid, device_id)
    await c.execute("UPDATE part_requests SET state='closed' WHERE id=$1", rid)
    return {"ok": True}


# ======================= бот: магазины и владелец =======================

def is_admin(chat_id) -> bool:
    return bool(edits.admin_chat()) and chat_id == edits.admin_chat()


REG_NAME = "Подключаем магазин к АвтоЖурналу 👋\n\nКак называется магазин? (так его увидят водители)"
REG_PLACE = ("Где магазин? Отправьте <b>геолокацию</b> (скрепка → Геопозиция) — водители увидят расстояние и маршрут.\n"
             "Или просто напишите адрес: «Измаил, ул. Европейская, 15».")
REG_PHONE = "Телефон магазина для водителей (например +380 67 123 45 67):"
REG_DONE = (
    "Готово ✅ Магазин подключён.\n\n"
    "Как это работает:\n"
    "• водитель спрашивает деталь — запрос приходит сюда с машиной и деталью;\n"
    "• нажмите «Есть» и напишите цену одним сообщением: <b>1250 Bosch</b>;\n"
    "• если выберут вас — пришлю, что отложить.\n\n"
    "Прайс: пришлите сюда файл Excel (.xlsx) или CSV с колонками «Артикул», «Наименование», «Цена» — "
    "по точному артикулу я буду отвечать сам, сразу.\n\n"
    "Команды: /prices — мой прайс, /pause — не присылать запросы, /resume — снова присылать."
)
ADMIN_HELP = (
    "Запросы запчастей — управление:\n"
    "/parts — состояние\n/parts on · /parts pilot · /parts off — включить / пилот / выключить\n"
    "/invite — ссылка для подключения магазина\n/shops — магазины (вкл/выкл)"
)


async def _admin_status(c) -> str:
    m = await mode(c)
    shops = await c.fetchval("SELECT count(*) FROM shops WHERE active AND reg_step IS NULL")
    reqs = await c.fetchval("SELECT count(*) FROM part_requests WHERE created_at > now() - interval '7 days'")
    title = {"off": "выключено ⛔", "pilot": f"пилот · {city()} 🧪", "on": "включено ✅"}[m]
    note = "" if shops else "\nМагазинов пока нет — у водителей кнопка не видна. /invite — пригласить."
    return f"Запросы запчастей: <b>{title}</b>\nМагазинов: {shops} · запросов за неделю: {reqs}{note}\n\n{ADMIN_HELP}"


async def handle_admin(c, chat_id: int, text: str) -> bool:
    api = telegram.api()
    if text.startswith("/parts"):
        arg = text.split(maxsplit=1)[1].strip().lower() if len(text.split()) > 1 else ""
        if arg in MODES:
            await set_mode(c, arg)
        elif arg:
            await api.send_message(chat_id, "Не понял. " + ADMIN_HELP)
            return True
        await api.send_message(chat_id, await _admin_status(c))
        return True
    if text.startswith("/invite"):
        code = secrets.token_urlsafe(9).replace("-", "x").replace("_", "y")
        await c.execute("INSERT INTO shop_invites (code) VALUES ($1)", code)
        await api.send_message(
            chat_id,
            "Ссылка для магазина (одноразовая) — перешлите продавцу:\n"
            f"https://t.me/{telegram.bot_username()}?start=shop_{code}",
        )
        return True
    if text.startswith("/shops"):
        rows = await c.fetch("SELECT * FROM shops ORDER BY id")
        if not rows:
            await api.send_message(chat_id, "Магазинов пока нет. /invite — пригласить.")
            return True
        for s in rows:
            st = await shop_stats(c, s["id"])
            chosen = await c.fetchval("SELECT count(*) FROM part_answers WHERE shop_id=$1 AND chosen", s["id"])
            answered = await c.fetchval("SELECT count(*) FROM part_answers WHERE shop_id=$1", s["id"])
            prices = await c.fetchval("SELECT count(*) FROM shop_prices WHERE shop_id=$1", s["id"])
            state = "регистрация не закончена" if s["reg_step"] else ("работает" if s["active"] else "выключен")
            text_ = (f"<b>{html.escape(s['name'] or 'без названия')}</b> · {state}\n{html.escape(s['address'])} · {html.escape(s['phone'])}\n"
                     f"ответов: {answered} · выбрали: {chosen} · прайс: {prices} поз."
                     + (f" · отвечает за ~{st['reply_min']} мин" if st["reply_min"] is not None else ""))
            btn = [[{"text": "Выключить" if s["active"] else "Включить", "callback_data": f"sh:{0 if s['active'] else 1}:{s['id']}"}]]
            await api.send_buttons(chat_id, text_, btn)
        return True
    return False


async def _start_shop(c, chat_id: int, code: str) -> None:
    api = telegram.api()
    shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1", chat_id)
    if shop and shop["reg_step"] is None:
        await api.send_message(chat_id, "Этот чат уже подключён как магазин «" + html.escape(shop["name"]) + "».")
        return
    ok = await c.fetchval("UPDATE shop_invites SET used_by=$1 WHERE code=$2 AND used_by IS NULL RETURNING code", chat_id, code)
    if not ok and not shop:
        await api.send_message(chat_id, "Ссылка уже использована или неверная. Попросите новую у АвтоЖурнала.")
        return
    await c.execute(
        """INSERT INTO shops (chat_id, reg_step, city) VALUES ($1,'name',$2)
           ON CONFLICT (chat_id) DO UPDATE SET reg_step='name'""",
        chat_id, city(),
    )
    await api.send_message(chat_id, REG_NAME)


async def _registration(c, shop, msg: dict) -> None:
    api = telegram.api()
    chat_id = shop["chat_id"]
    text = " ".join((msg.get("text") or "").split())
    step = shop["reg_step"]
    try:
        if step == "name":
            if len(text) < 2:
                await api.send_message(chat_id, "Напишите название магазина текстом.")
                return
            edits.check_text("Название", text)
            await c.execute("UPDATE shops SET name=$2, reg_step='place' WHERE id=$1", shop["id"], text[:60])
            await api.send_message(chat_id, REG_PLACE)
        elif step == "place":
            loc = msg.get("location")
            if loc:
                await c.execute("UPDATE shops SET lat=$2, lon=$3, reg_step='address' WHERE id=$1", shop["id"], loc["latitude"], loc["longitude"])
                await api.send_message(chat_id, "Отлично, место есть. Теперь адрес текстом (улица, дом) — его покажем водителю:")
                return
            if len(text) < 4:
                await api.send_message(chat_id, REG_PLACE)
                return
            edits.check_text("Адрес", text)
            await c.execute("UPDATE shops SET address=$2, reg_step='phone' WHERE id=$1", shop["id"], text[:120])
            await api.send_message(chat_id, REG_PHONE)
        elif step == "address":
            if len(text) < 4:
                await api.send_message(chat_id, "Напишите адрес: улица и дом.")
                return
            edits.check_text("Адрес", text)
            await c.execute("UPDATE shops SET address=$2, reg_step='phone' WHERE id=$1", shop["id"], text[:120])
            await api.send_message(chat_id, REG_PHONE)
        elif step == "phone":
            contact = (msg.get("contact") or {}).get("phone_number")
            phone = contact or text
            edits.check_phone(phone)
            await c.execute("UPDATE shops SET phone=$2, reg_step=NULL WHERE id=$1", shop["id"], phone[:32])
            await api.send_message(chat_id, REG_DONE)
            from .cabinet import set_menu
            await set_menu(chat_id)
            if edits.admin_chat() and edits.admin_chat() != chat_id:
                s = await c.fetchrow("SELECT * FROM shops WHERE id=$1", shop["id"])
                await api.send_message(edits.admin_chat(), f"🏪 Подключился магазин: <b>{html.escape(s['name'])}</b>\n{html.escape(s['address'])} · {html.escape(s['phone'])}")
    except edits.EditError as e:
        await api.send_message(chat_id, e.message)


async def _can_answer(c, shop, rid: int) -> str:
    r = await c.fetchrow("SELECT * FROM part_requests WHERE id=$1", rid)
    if r is None or not await c.fetchval("SELECT 1 FROM part_sends WHERE request_id=$1 AND shop_id=$2", rid, shop["id"]):
        return "Запрос не найден"
    if r["state"] == "closed" or now() - r["created_at"] > REQUEST_TTL:
        return "Запрос уже закрыт"
    return ""


async def next_variant(c, rid: int, shop_id: int) -> int:
    """Номер следующего варианта магазина по запросу (1…3); 0 — больше нельзя."""
    n = await c.fetchval("SELECT coalesce(max(variant), 0) FROM part_answers WHERE request_id=$1 AND shop_id=$2 AND status<>'none'", rid, shop_id)
    return n + 1 if n < MAX_VARIANTS else 0


async def _answer(c, shop, rid: int, status: str, price, note: str, auto: bool = False, variant: int = 1) -> str:
    err = await _can_answer(c, shop, rid)
    if err:
        return err
    if status == "none":
        await c.execute("DELETE FROM part_answers WHERE request_id=$1 AND shop_id=$2 AND NOT chosen", rid, shop["id"])
    else:
        await c.execute("DELETE FROM part_answers WHERE request_id=$1 AND shop_id=$2 AND status='none'", rid, shop["id"])
    await c.execute(
        """INSERT INTO part_answers (request_id, shop_id, variant, status, price, note, auto) VALUES ($1,$2,$3,$4,$5,$6,$7)
           ON CONFLICT (request_id, shop_id, variant) DO UPDATE SET status=EXCLUDED.status, price=EXCLUDED.price,
               note=EXCLUDED.note, auto=EXCLUDED.auto, created_at=now()""",
        rid, shop["id"], variant, status, Decimal(str(price)) if price is not None else None, note, auto,
    )
    if status != "none":
        from . import masters  # уведомить водителя в Telegram (без циклического импорта)
        await masters.on_shop_answer(c, rid)
    return ""


def more_buttons(rid: int) -> list:
    return [[{"text": "➕ Ещё вариант", "callback_data": f"pv:{rid}"}, {"text": "Готово", "callback_data": f"pd:{rid}"}]]


async def _shop_text(c, shop, msg: dict) -> None:
    api = telegram.api()
    chat_id = shop["chat_id"]
    text = (msg.get("text") or "").strip()
    if text.startswith("/pause"):
        await c.execute("UPDATE shops SET active=false WHERE id=$1", shop["id"])
        await api.send_message(chat_id, "Пауза: запросы не приходят. Вернуть — /resume")
        return
    if text.startswith("/resume"):
        await c.execute("UPDATE shops SET active=true WHERE id=$1", shop["id"])
        await api.send_message(chat_id, "Снова присылаю запросы ✅")
        return
    if text.startswith("/prices"):
        n = await c.fetchval("SELECT count(*) FROM shop_prices WHERE shop_id=$1", shop["id"])
        when = shop["prices_at"].astimezone(timezone(timedelta(hours=2))).strftime("%d.%m.%Y") if shop["prices_at"] else None
        await api.send_message(chat_id, f"В прайсе: {n} позиций" + (f", обновлён {when}" if when else "") +
                               "\nОбновить — пришлите новый файл Excel (.xlsx) или CSV.")
        return
    if shop["await_request"]:
        parsed = parse_answer(text)
        if parsed is None:
            await api.send_message(chat_id, "Напишите цену цифрами и бренд, например: <b>1250 Bosch</b>")
            return
        price, note = parsed
        rid, variant = shop["await_request"], shop["await_variant"] or 1
        err = await _answer(c, shop, rid, shop["await_status"] or "have", price, note, variant=variant)
        await c.execute("UPDATE shops SET await_request=NULL, await_status=NULL, await_variant=NULL WHERE id=$1", shop["id"])
        if err:
            await api.send_message(chat_id, err)
            return
        st = "в наличии" if shop["await_status"] != "order" else "под заказ"
        sent = f"Отправлено водителю: <b>{html.escape(note or 'деталь')} — {money(price)}</b>, {st}."
        if variant >= MAX_VARIANTS:
            await api.send_message(chat_id, sent + f"\nЭто {MAX_VARIANTS} варианта — больше не нужно 👍 Если выберут вас — пришлю контакт.")
        else:
            await api.send_buttons(chat_id, sent + "\nЕсть ещё вариант — дешевле или оригинал?", more_buttons(rid))
        return
    await api.send_message(chat_id, "Запросы водителей приходят сюда сами. Прайс — пришлите файлом. /prices · /pause")


async def _shop_document(c, shop, msg: dict) -> None:
    api = telegram.api()
    chat_id = shop["chat_id"]
    doc = msg["document"]
    name = doc.get("file_name") or "price"
    if (doc.get("file_size") or 0) > MAX_PRICE_FILE:
        await api.send_message(chat_id, "Файл больше 20 МБ — Telegram не даёт боту его скачать. Разбейте или сожмите.")
        return
    try:
        content = await api.download(doc["file_id"])
        items, skipped = parse_prices_ex(name, content)
        n = await save_prices(c, shop["id"], items)
        await c.execute("UPDATE shops SET prices_skipped=$2, prices_skipped_rows=$3::jsonb WHERE id=$1", shop["id"], len(skipped), json.dumps(skipped[:50], ensure_ascii=False))
        await api.send_message(chat_id, f"📎 Принято {n} позиций" + (f", пропущено {len(skipped)} (без цены или названия — список в кабинете)" if skipped else "") +
                               ". По точному артикулу отвечаю водителям сам. Обновляйте раз в неделю — напомню в понедельник.")
    except PartsError as e:
        await api.send_message(chat_id, e.message)
    except Exception as e:
        log.warning("Прайс магазина %s: %s", shop["id"], e)
        await api.send_message(chat_id, "Не получилось прочитать файл. Пришлите Excel (.xlsx) или CSV с колонками «Артикул», «Наименование», «Цена».")


async def handle_update(c: asyncpg.Connection, upd: dict) -> bool:
    """True — сообщение про магазины/запчасти и уже обработано."""
    msg = upd.get("message") or {}
    chat = msg.get("chat") or {}
    chat_id = chat.get("id")
    if chat_id is None or chat.get("type") != "private":
        return False
    text = (msg.get("text") or "").strip()
    if is_admin(chat_id) and await handle_admin(c, chat_id, text):
        return True
    if text.startswith("/start shop_"):
        if await mode(c) == "off":
            await telegram.api().send_message(chat_id, PAUSED)
            return True
        await _start_shop(c, chat_id, text.split("shop_", 1)[1].strip())
        return True
    shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1", chat_id)
    if shop is None:
        return False
    if await mode(c) == "off":
        if text.startswith("/") and not text.startswith(("/prices", "/pause", "/resume")):
            return False
        await telegram.api().send_message(chat_id, PAUSED)
        return True
    if shop["reg_step"]:
        await _registration(c, shop, msg)
        return True
    if text.startswith("/") and not text.startswith(("/prices", "/pause", "/resume")):
        return False  # /start, /stop и прочее — копии в Telegram, обработает основной бот
    if msg.get("document"):
        await _shop_document(c, shop, msg)
        return True
    await _shop_text(c, shop, msg)
    return True


async def handle_callback(c: asyncpg.Connection, cq: dict) -> bool:
    data = cq.get("data") or ""
    if not re.match(r"^(pa|pp|ps|pv|pd|sh):", data):
        return False
    api = telegram.api()
    cid = cq.get("id", "")
    who = (cq.get("from") or {}).get("id")
    if data.startswith("sh:"):
        if not is_admin(who):
            await api.answer_callback(cid, "Только для владельца")
            return True
        _, on, sid = data.split(":")
        await c.execute("UPDATE shops SET active=$2 WHERE id=$1", int(sid), on == "1")
        await api.answer_callback(cid, "Включён" if on == "1" else "Выключен")
        return True
    if await mode(c) == "off":
        await api.answer_callback(cid, "Сервис на паузе")
        return True
    shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1 AND reg_step IS NULL", who)
    if shop is None:
        await api.answer_callback(cid, "Магазин не подключён")
        return True
    if data.startswith("pa:"):
        _, st, rid = data.split(":")
        rid = int(rid)
        if st == "n":
            err = await _answer(c, shop, rid, "none", None, "")
            await api.answer_callback(cid, err or "Понял, нет в наличии")
            return True
        if not await c.fetchval("SELECT 1 FROM part_sends WHERE request_id=$1 AND shop_id=$2", rid, shop["id"]):
            await api.answer_callback(cid, "Запрос не найден")
            return True
        status = "have" if st == "h" else "order"
        await c.execute("UPDATE shops SET await_request=$2, await_status=$3, await_variant=1 WHERE id=$1", shop["id"], rid, status)
        await api.answer_callback(cid, "")
        hint = "Например: <b>1250 Bosch 0986494</b>" if status == "have" else "Например: <b>1100 TRW, завтра к 12:00</b>"
        await api.send_message(shop["chat_id"], f"Запрос №{rid}: напишите цену и бренд одним сообщением.\n{hint}")
        return True
    if data.startswith("pp:"):
        _, rid, pid = data.split(":")
        p = await c.fetchrow("SELECT * FROM shop_prices WHERE id=$1 AND shop_id=$2", int(pid), shop["id"])
        if p is None:
            await api.answer_callback(cid, "Позиции уже нет в прайсе")
            return True
        rid = int(rid)
        note = price_note(p)
        same = await c.fetchval(
            "SELECT variant FROM part_answers WHERE request_id=$1 AND shop_id=$2 AND note=$3 AND status<>'none'", rid, shop["id"], note,
        )
        variant = same or await next_variant(c, rid, shop["id"])
        if not variant:
            await api.answer_callback(cid, f"Уже {MAX_VARIANTS} варианта — больше не нужно")
            return True
        err = await _answer(c, shop, rid, "have", p["price"], note, variant=variant)
        await api.answer_callback(cid, err or f"Отправлено: {money(p['price'])}")
        return True
    if data.startswith("pv:"):
        rid = int(data.split(":")[1])
        err = await _can_answer(c, shop, rid)
        variant = await next_variant(c, rid, shop["id"])
        if err or not variant:
            await api.answer_callback(cid, err or f"Уже {MAX_VARIANTS} варианта — больше не нужно")
            return True
        await c.execute("UPDATE shops SET await_request=$2, await_status='have', await_variant=$3 WHERE id=$1", shop["id"], rid, variant)
        await api.answer_callback(cid, "")
        await api.send_message(shop["chat_id"], f"Запрос №{rid}, вариант {variant}: цена и бренд одним сообщением.\nНапример: <b>780 Fremax FBP-1527</b> или <b>2350 VAG 5Q0698151 завтра</b>")
        return True
    if data.startswith("pd:"):
        await c.execute("UPDATE shops SET await_request=NULL, await_status=NULL, await_variant=NULL WHERE id=$1", shop["id"])
        await api.answer_callback(cid, "Готово 👍 Если выберут вас — пришлю контакт")
        return True
    if data.startswith("ps:"):
        aid = int(data.split(":")[1])
        res = await c.execute("UPDATE part_answers SET sold=true WHERE id=$1 AND shop_id=$2", aid, shop["id"])
        await api.answer_callback(cid, "Отмечено: продано 👍" if res.endswith(" 1") else "Не найдено")
        return True
    return False


# ======================= раз в неделю =======================

async def weekly(c: asyncpg.Connection) -> int:
    """Итог недели каждому магазину (не чаще раза в 6 дней). Вызывается по расписанию. Выключено — молчим."""
    sent = 0
    if await mode(c) == "off":
        return 0
    shops = await c.fetch(
        """UPDATE shops SET last_weekly=now() WHERE active AND reg_step IS NULL
           AND (last_weekly IS NULL OR last_weekly < now() - interval '6 days') RETURNING *""",
    )
    for s in shops:
        got = await c.fetchval("SELECT count(*) FROM part_sends WHERE shop_id=$1 AND created_at > now() - interval '7 days'", s["id"])
        ans = await c.fetchrow(
            """SELECT count(*) AS n, count(*) FILTER (WHERE chosen) AS chosen,
                      coalesce(sum(price) FILTER (WHERE sold), 0) AS sold
               FROM part_answers WHERE shop_id=$1 AND created_at > now() - interval '7 days'""",
            s["id"],
        )
        st = await shop_stats(c, s["id"])
        text = (f"📊 <b>Неделя «{html.escape(s['name'])}»</b>\nЗапросов: {got} · вы ответили: {ans['n']}\n"
                f"Вас выбрали: {ans['chosen']} раз" + (f" · продано на {money(ans['sold'])}" if ans["sold"] else ""))
        if st["reply_min"] is not None:
            text += f"\nСреднее время ответа: {st['reply_min']} мин"
        if s["prices_at"] is None:
            text += "\n\n📎 Пришлите прайс (Excel или CSV) — по точному артикулу буду отвечать водителям сам, сразу."
        elif now() - s["prices_at"] > timedelta(days=7):
            text += "\n\n📎 Прайс старше недели — пришлите свежий файл."
        try:
            await telegram.api().send_message(s["chat_id"], text)
            sent += 1
        except Exception as e:
            log.warning("Итог недели магазину %s: %s", s["id"], e)
    return sent


async def weekly_loop(pool) -> None:
    """Понедельник, после 9:00 по Киеву. Проверяем раз в час; двойную отправку не даёт last_weekly."""
    while True:
        try:
            kyiv = datetime.now(timezone.utc) + timedelta(hours=2)
            if kyiv.weekday() == 0 and kyiv.hour >= 9:
                async with pool.acquire() as c:
                    await weekly(c)
        except Exception as e:
            log.warning("weekly: %s", e)
        await asyncio.sleep(3600)
