"""
Правки и новые места от водителей: «Исправить» / «Добавить место» в приложении →
проверка владельцем в Telegram → видят все.

Без регистрации: правка привязана к ключу телефона (device_id + секрет, хранится только хеш).
На карту попадает только после кнопки «Принять» у проверяющего (TELEGRAM_ADMIN_CHAT_ID).

Защита от спама:
  * лимиты в день (телефон / новый телефон / интернет-адрес) и не больше N правок на проверке;
  * автофильтр мусора (ссылки, мат, «аааа», неправильные телефоны) — до проверяющего не доходит;
  * новое место — только если водитель рядом (по геолокации);
  * «Заблокировать» — все правки этого телефона молча отклоняются, он об этом не знает;
  * «Откатить» — вернуть как было после ошибочного «Принять».
"""
from __future__ import annotations

import hmac
import html
import json
import math
import os
import re

import asyncpg

from . import telegram
from .osm import FUELS, KINDS, SERVICES

SCHEMA = """
CREATE TABLE IF NOT EXISTS edit_devices (
    device_id   text PRIMARY KEY,
    secret_hash text NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    banned      boolean NOT NULL DEFAULT false
);
ALTER TABLE edit_devices ADD COLUMN IF NOT EXISTS banned boolean NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS place_edits (
    id            bigserial PRIMARY KEY,
    place_id      text NOT NULL,
    device_id     text NOT NULL,
    data          jsonb NOT NULL,
    state         text NOT NULL DEFAULT 'pending',
    created_at    timestamptz NOT NULL DEFAULT now(),
    decided_at    timestamptz,
    tg_message_id bigint
);
ALTER TABLE place_edits ADD COLUMN IF NOT EXISTS ip text NOT NULL DEFAULT '';
ALTER TABLE place_edits ADD COLUMN IF NOT EXISTS prev jsonb;
CREATE INDEX IF NOT EXISTS place_edits_device_idx ON place_edits (device_id, created_at);
CREATE INDEX IF NOT EXISTS place_edits_ip_idx ON place_edits (ip, created_at);
"""

REPORTS = {"closed": "закрыто навсегда", "moved": "не на том месте", "wrong_kind": "это другое место"}
SERVICE_WORDS = set(SERVICES.values())
FUEL_WORDS = set(FUELS.values())
NEAR_KM = 2.0          # новое место — не дальше этого от водителя
DUPLICATE_M = 50       # «рядом уже есть такое место»


def _int_env(name: str, default: int) -> int:
    try:
        return int(os.environ.get(name, "") or default)
    except ValueError:
        return default


def limits() -> dict:
    """Лимиты можно менять в /home/avtojournal/.env без обновления приложения."""
    return {
        "daily": _int_env("EDIT_DAILY", 10),           # обычный телефон в день
        "daily_new": _int_env("EDIT_DAILY_NEW", 3),    # новый телефон (первые дни) в день
        "new_days": _int_env("EDIT_NEW_DAYS", 3),
        "pending": _int_env("EDIT_PENDING_MAX", 5),    # одновременно на проверке
        "ip_daily": _int_env("EDIT_IP_DAILY", 15),     # с одного интернет-адреса в день
    }


class EditError(Exception):
    def __init__(self, status: int, message: str):
        super().__init__(message)
        self.status = status
        self.message = message


def admin_chat() -> int:
    try:
        return int(os.environ.get("TELEGRAM_ADMIN_CHAT_ID", "0") or 0)
    except ValueError:
        return 0


# ---------------- автофильтр мусора ----------------

_LINK = re.compile(r"(https?://|www\.|t\.me/|@\w{4,}|\.(com|ru|ua|net|org|shop|xyz|top)\b)", re.I)
_REPEAT = re.compile(r"(.)\1{3,}")
# корни грубых слов (рус/укр); проверяем по словам, чтобы не цеплять обычные слова
_RUDE = re.compile(r"(^|[^а-яёіїє])(х[уy][йяеёию]|п[иі]зд|[её]б[ауие]|бл[яа]д|сук[аи]|муда|г[ао]вн|залуп|пидор|дроч)", re.I)


def check_text(field: str, v: str) -> None:
    low = v.lower()
    if _LINK.search(v):
        raise EditError(400, "Ссылки и адреса сайтов указывать нельзя")
    if _RUDE.search(low):
        raise EditError(400, "Уберите грубые слова")
    if _REPEAT.search(low.replace(" ", "")):
        raise EditError(400, f"Похоже на опечатку в поле «{field}»")
    if field == "Название" and sum(ch.isalpha() for ch in v) < 2:
        raise EditError(400, "В названии должны быть буквы")


def check_phone(v: str) -> None:
    if not re.fullmatch(r"[+\d\s()\-]{7,32}", v):
        raise EditError(400, "Телефон: только цифры, пробелы, + ( ) -")
    if not 7 <= sum(ch.isdigit() for ch in v) <= 15:
        raise EditError(400, "Проверьте телефон: должно быть от 7 до 15 цифр")


def clean(data: dict) -> dict:
    """Оставляем только понятные поля разумной длины. Пустая правка или мусор — ошибка."""
    out: dict = {}
    for key, limit, label in (("name", 80, "Название"), ("phone", 32, "Телефон"), ("opening_hours", 80, "Часы")):
        v = data.get(key)
        if isinstance(v, str) and v.strip():
            v = " ".join(v.split())[:limit]
            check_text(label, v)
            if key == "phone":
                check_phone(v)
            out[key] = v
    for key, allowed in (("services", SERVICE_WORDS), ("fuels", FUEL_WORDS)):
        v = data.get(key)
        if isinstance(v, list):
            vals = [x for x in dict.fromkeys(v) if isinstance(x, str) and x in allowed]
            if vals:
                out[key] = vals[:16]
    rep = data.get("report")
    if rep in REPORTS:
        out["report"] = rep
    if not out:
        raise EditError(400, "Пустая правка")
    return out


def distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6_371_000
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


# ---------------- телефоны ----------------

async def check_device(c: asyncpg.Connection, device_id: str, secret: str) -> asyncpg.Record:
    """Первый раз телефон регистрируется сам, дальше — только с тем же секретом."""
    if len(device_id) < 16 or len(secret) < 16:
        raise EditError(401, "Нет ключа устройства")
    row = await c.fetchrow("SELECT * FROM edit_devices WHERE device_id=$1", device_id)
    if row is None:
        await c.execute(
            "INSERT INTO edit_devices (device_id, secret_hash) VALUES ($1,$2) ON CONFLICT DO NOTHING",
            device_id, telegram.hash_secret(secret),
        )
        row = await c.fetchrow("SELECT * FROM edit_devices WHERE device_id=$1", device_id)
    elif not hmac.compare_digest(row["secret_hash"], telegram.hash_secret(secret)):
        raise EditError(401, "Неверный ключ устройства")
    return row


async def check_limits(c: asyncpg.Connection, dev: asyncpg.Record, ip: str) -> None:
    lim = limits()
    is_new = await c.fetchval("SELECT $1::timestamptz > now() - make_interval(days => $2)", dev["created_at"], lim["new_days"])
    daily = lim["daily_new"] if is_new else lim["daily"]
    today = await c.fetchval(
        "SELECT count(*) FROM place_edits WHERE device_id=$1 AND created_at > now() - interval '1 day'", dev["device_id"],
    )
    if today >= daily:
        raise EditError(429, f"Сегодня больше нельзя (до {daily} правок в день) — спасибо, продолжите завтра")
    pending = await c.fetchval(
        "SELECT count(*) FROM place_edits WHERE device_id=$1 AND state='pending'", dev["device_id"],
    )
    if pending >= lim["pending"]:
        raise EditError(429, f"У вас уже {pending} правок на проверке — дождитесь их, потом можно ещё")
    if ip:
        by_ip = await c.fetchval(
            "SELECT count(*) FROM place_edits WHERE ip=$1 AND created_at > now() - interval '1 day'", ip,
        )
        if by_ip >= lim["ip_daily"]:
            raise EditError(429, "Слишком много правок из этой сети сегодня — продолжите завтра")


# ---------------- сообщение проверяющему ----------------

def _fmt_list(v) -> str:
    return ", ".join(v) if v else "—"


def message_text(edit_id: int, place: dict, data: dict, accepted: int, total: int, dev: str, extra: str = "") -> str:
    e = html.escape
    kind = KINDS.get(place["kind"], "Место")
    if data.get("new"):
        lines = [f"<b>Новое место №{edit_id}</b> · {e(kind)}"]
        for key, label in (("name", "Название"), ("phone", "Телефон"), ("opening_hours", "Часы")):
            if key in data:
                lines.append(f"{label}: <b>{e(data[key])}</b>")
        if "services" in data:
            lines.append(f"Работы: <b>{e(_fmt_list(data['services']))}</b>")
        if "fuels" in data:
            lines.append(f"Топливо: <b>{e(_fmt_list(data['fuels']))}</b>")
    else:
        title = place.get("name") or place.get("brand") or "без названия"
        lines = [f"<b>Правка №{edit_id}</b> · {e(kind)}, {e(title)}"]
        if place.get("address"):
            lines.append(e(place["address"]))
        for key, label in (("name", "Название"), ("phone", "Телефон"), ("opening_hours", "Часы")):
            if key in data:
                old = place.get(key) or "пусто"
                lines.append(f"{label}: <s>{e(old)}</s> → <b>{e(data[key])}</b>")
        if "services" in data:
            lines.append(f"Работы: <s>{e(_fmt_list(place.get('services')))}</s> → <b>{e(_fmt_list(data['services']))}</b>")
        if "fuels" in data:
            lines.append(f"Топливо: <s>{e(_fmt_list(place.get('fuels')))}</s> → <b>{e(_fmt_list(data['fuels']))}</b>")
        if "report" in data:
            lines.append(f"Сообщение: <b>{e(REPORTS[data['report']])}</b> (место скроем с карты)")
    if extra:
        lines.append(extra)
    who = "первая правка" if total <= 1 else f"принято {accepted} из {total - 1} прошлых"
    lines.append(f"<i>Водитель #{e(dev[:4])} · {who}</i>")
    return "\n".join(lines)


def buttons(edit_id: int, lat: float, lon: float) -> list:
    return [
        [{"text": "✅ Принять", "callback_data": f"ea:{edit_id}"}, {"text": "❌ Отклонить", "callback_data": f"er:{edit_id}"}],
        [
            {"text": "🗺 На карте", "url": f"https://www.openstreetmap.org/?mlat={lat:.6f}&mlon={lon:.6f}#map=18/{lat:.6f}/{lon:.6f}"},
            {"text": "🚫 Заблокировать", "callback_data": f"eb:{edit_id}"},
        ],
    ]


def undo_buttons(edit_id: int) -> list:
    return [[{"text": "↩️ Откатить", "callback_data": f"eu:{edit_id}"}]]


async def notify(c: asyncpg.Connection, edit_id: int, place: dict, data: dict, device_id: str, extra: str = "") -> None:
    chat = admin_chat()
    if not chat or not telegram.token():
        return
    stats = await c.fetchrow(
        "SELECT count(*) AS total, count(*) FILTER (WHERE state='accepted') AS accepted FROM place_edits WHERE device_id=$1",
        device_id,
    )
    text = message_text(edit_id, place, data, stats["accepted"], stats["total"], device_id, extra)
    try:
        res = await telegram.api().send_buttons(chat, text, buttons(edit_id, place["lat"], place["lon"]))
        mid = (res.get("result") or {}).get("message_id")
        if mid:
            await c.execute("UPDATE place_edits SET tg_message_id=$1 WHERE id=$2", mid, edit_id)
    except Exception:  # правка сохранена, сообщение — не главное
        pass


# ---------------- приём правок ----------------

async def _insert(c, place_id: str, device_id: str, data: dict, ip: str, state: str) -> int:
    return await c.fetchval(
        "INSERT INTO place_edits (place_id, device_id, data, ip, state) VALUES ($1,$2,$3::jsonb,$4,$5) RETURNING id",
        place_id, device_id, json.dumps(data, ensure_ascii=False), ip, state,
    )


async def submit(c: asyncpg.Connection, place: dict, dev: asyncpg.Record, data: dict, ip: str = "") -> dict:
    """Правка существующего места. Возвращает {id, state}."""
    data = clean(data)
    await check_limits(c, dev, ip)
    if dev["banned"]:  # заблокированный не узнаёт об этом: ответ как обычно, но правка сразу отклонена
        edit_id = await _insert(c, place["id"], dev["device_id"], data, ip, "rejected")
        return {"id": edit_id, "state": "pending"}
    edit_id = await _insert(c, place["id"], dev["device_id"], data, ip, "pending")
    await notify(c, edit_id, place, data, dev["device_id"])
    return {"id": edit_id, "state": "pending"}


async def submit_new(c: asyncpg.Connection, dev: asyncpg.Record, body: dict, ip: str = "") -> dict:
    """Новое место. Водитель должен быть рядом. Возвращает {id, place_id, state}."""
    kind = body.get("kind")
    if kind not in KINDS:
        raise EditError(400, "Выберите, что это за место")
    try:
        lat, lon = float(body["lat"]), float(body["lon"])
        my_lat, my_lon = float(body["my_lat"]), float(body["my_lon"])
    except (KeyError, TypeError, ValueError):
        raise EditError(400, "Нужна ваша геолокация: добавлять можно только места рядом с вами")
    if not (-90 <= lat <= 90 and -180 <= lon <= 180):
        raise EditError(400, "Неверные координаты")
    if distance_m(lat, lon, my_lat, my_lon) > NEAR_KM * 1000:
        raise EditError(400, f"Добавлять можно только места рядом с вами (до {NEAR_KM:g} км)")
    data = clean({k: body.get(k) for k in ("name", "phone", "opening_hours", "services", "fuels")})
    if "name" not in data:
        raise EditError(400, "Укажите название — хотя бы «СТО» или «Шиномонтаж»")
    await check_limits(c, dev, ip)
    data.update({"new": True, "kind": kind, "lat": round(lat, 7), "lon": round(lon, 7)})
    state = "rejected" if dev["banned"] else "pending"
    edit_id = await _insert(c, "drv:pending", dev["device_id"], data, ip, state)
    place_id = f"drv:{edit_id}"
    await c.execute("UPDATE place_edits SET place_id=$1 WHERE id=$2", place_id, edit_id)
    if state == "pending":
        # рядом уже есть такое же? — подсказываем проверяющему
        dup = await c.fetchrow(
            """
            SELECT COALESCE(NULLIF(name,''), NULLIF(brand,''), 'без названия') AS title,
                   ST_Distance(geom, ST_SetSRID(ST_MakePoint($2,$1),4326)::geography) AS d
            FROM places WHERE kind=$3 AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint($2,$1),4326)::geography, $4)
            ORDER BY d LIMIT 1
            """,
            lat, lon, kind, DUPLICATE_M,
        )
        extra = f"⚠️ Рядом уже есть: {html.escape(dup['title'])} ({round(dup['d'])} м) — возможно, дубль" if dup else ""
        place = {"id": place_id, "kind": kind, "lat": lat, "lon": lon}
        await notify(c, edit_id, place, data, dev["device_id"], extra)
    return {"id": edit_id, "place_id": place_id, "state": "pending"}


# ---------------- решения проверяющего ----------------

async def _snapshot(c, place_id: str) -> dict | None:
    r = await c.fetchrow("SELECT name, phone, opening_hours, services, fuels, closed FROM place_fixes WHERE place_id=$1", place_id)
    return dict(r) if r else None


async def apply_fix(c: asyncpg.Connection, place_id: str, data: dict) -> None:
    """Принятая правка → поверх данных OSM. Не указанные поля не трогаем."""
    closed = "report" in data
    await c.execute(
        """
        INSERT INTO place_fixes (place_id, name, phone, opening_hours, services, fuels, closed, fixed_at)
        VALUES ($1,$2,$3,$4,$5,$6,$7, now())
        ON CONFLICT (place_id) DO UPDATE SET
            name = COALESCE(EXCLUDED.name, place_fixes.name),
            phone = COALESCE(EXCLUDED.phone, place_fixes.phone),
            opening_hours = COALESCE(EXCLUDED.opening_hours, place_fixes.opening_hours),
            services = COALESCE(EXCLUDED.services, place_fixes.services),
            fuels = COALESCE(EXCLUDED.fuels, place_fixes.fuels),
            closed = place_fixes.closed OR EXCLUDED.closed,
            fixed_at = now()
        """,
        place_id, data.get("name"), data.get("phone"), data.get("opening_hours"),
        data.get("services"), data.get("fuels"), closed,
    )


async def create_place(c: asyncpg.Connection, place_id: str, data: dict) -> None:
    """Новое место от водителя: хранится как source='driver' — импорт OSM его не трогает."""
    await c.execute(
        """
        INSERT INTO places (id, source, kind, name, phone, opening_hours, services, fuels, geom, seen_at, updated_at)
        VALUES ($1,'driver',$2,$3,$4,$5,$6,$7, ST_SetSRID(ST_MakePoint($9,$8),4326)::geography, now(), now())
        ON CONFLICT (id) DO NOTHING
        """,
        place_id, data["kind"], data.get("name", ""), data.get("phone", ""), data.get("opening_hours", ""),
        data.get("services") or [], data.get("fuels") or [], data["lat"], data["lon"],
    )
    # «Добавил водитель · сегодня» — через ту же отметку времени правки
    await c.execute(
        "INSERT INTO place_fixes (place_id, fixed_at) VALUES ($1, now()) ON CONFLICT (place_id) DO UPDATE SET fixed_at=now()",
        place_id,
    )


def _data(row) -> dict:
    d = row["data"]
    return json.loads(d) if isinstance(d, str) else d


async def decide(c: asyncpg.Connection, edit_id: int, accept: bool) -> tuple[bool, asyncpg.Record | None]:
    """Принять/отклонить. False — если правки нет или уже решена."""
    async with c.transaction():
        row = await c.fetchrow("SELECT * FROM place_edits WHERE id=$1 FOR UPDATE", edit_id)
        if row is None or row["state"] != "pending":
            return False, row
        data = _data(row)
        prev = None
        if accept:
            if data.get("new"):
                await create_place(c, row["place_id"], data)
            else:
                prev = await _snapshot(c, row["place_id"])
                await apply_fix(c, row["place_id"], data)
        await c.execute(
            "UPDATE place_edits SET state=$1, decided_at=now(), prev=$3::jsonb WHERE id=$2",
            "accepted" if accept else "rejected", edit_id, json.dumps(prev, ensure_ascii=False) if prev else None,
        )
    return True, row


async def undo(c: asyncpg.Connection, edit_id: int) -> bool:
    """«Откатить» принятую правку: вернуть как было до неё."""
    async with c.transaction():
        row = await c.fetchrow("SELECT * FROM place_edits WHERE id=$1 FOR UPDATE", edit_id)
        if row is None or row["state"] != "accepted":
            return False
        data = _data(row)
        if data.get("new"):
            await c.execute("DELETE FROM places WHERE id=$1 AND source='driver'", row["place_id"])
            await c.execute("DELETE FROM place_fixes WHERE place_id=$1", row["place_id"])
        else:
            prev = row["prev"]
            prev = json.loads(prev) if isinstance(prev, str) else prev
            if prev is None:
                await c.execute("DELETE FROM place_fixes WHERE place_id=$1", row["place_id"])
            else:
                await c.execute(
                    """UPDATE place_fixes SET name=$2, phone=$3, opening_hours=$4, services=$5, fuels=$6, closed=$7
                       WHERE place_id=$1""",
                    row["place_id"], prev.get("name"), prev.get("phone"), prev.get("opening_hours"),
                    prev.get("services"), prev.get("fuels"), bool(prev.get("closed")),
                )
        await c.execute("UPDATE place_edits SET state='undone', decided_at=now() WHERE id=$1", edit_id)
    return True


async def ban(c: asyncpg.Connection, edit_id: int) -> int:
    """Заблокировать водителя этой правки: всё его на проверке — отклонено. Возвращает сколько отклонено."""
    dev = await c.fetchval("SELECT device_id FROM place_edits WHERE id=$1", edit_id)
    if dev is None:
        return -1
    await c.execute("UPDATE edit_devices SET banned=true WHERE device_id=$1", dev)
    res = await c.execute(
        "UPDATE place_edits SET state='rejected', decided_at=now() WHERE device_id=$1 AND state='pending'", dev,
    )
    return int(res.split()[-1])


async def handle_callback(c: asyncpg.Connection, cq: dict) -> None:
    """Нажатия кнопок под сообщением бота: принять / отклонить / заблокировать / откатить."""
    cid = cq.get("id", "")
    who = (cq.get("from") or {}).get("id")
    data = cq.get("data") or ""
    msg = cq.get("message") or {}
    api = telegram.api()
    if not admin_chat() or who != admin_chat():
        await api.answer_callback(cid, "Это может делать только проверяющий")
        return
    m = re.fullmatch(r"e([arbu]):(\d+)", data)
    if not m:
        await api.answer_callback(cid, "")
        return
    action, edit_id = m.group(1), int(m.group(2))
    chat_id = (msg.get("chat") or {}).get("id")
    old = html.escape(re.split(r"\n\n(?:✅|❌|🚫|↩️)", msg.get("text") or f"Правка №{edit_id}")[0])

    async def show(verdict: str, keyboard: list | None = None):
        if chat_id and msg.get("message_id"):
            await api.edit_text(chat_id, msg["message_id"], old + f"\n\n<b>{verdict}</b>", keyboard)

    if action in "ar":
        ok, row = await decide(c, edit_id, action == "a")
        if not ok:
            await api.answer_callback(cid, "Уже решено" if row else "Правка не найдена")
            return
        if action == "a":
            await api.answer_callback(cid, "Принято")
            await show("✅ Принято — видят все водители", undo_buttons(edit_id))
        else:
            await api.answer_callback(cid, "Отклонено")
            await show("❌ Отклонено")
    elif action == "b":
        n = await ban(c, edit_id)
        if n < 0:
            await api.answer_callback(cid, "Правка не найдена")
            return
        await api.answer_callback(cid, "Водитель заблокирован")
        await show(f"🚫 Водитель заблокирован · отклонено правок: {n}. Его новые правки сюда больше не придут")
    elif action == "u":
        if not await undo(c, edit_id):
            await api.answer_callback(cid, "Откатить нельзя")
            return
        await api.answer_callback(cid, "Откатили")
        await show("↩️ Откатили — стало как было")


async def mine(c: asyncpg.Connection, device_id: str) -> list[dict]:
    rows = await c.fetch(
        "SELECT id, place_id, state FROM place_edits WHERE device_id=$1 ORDER BY id DESC LIMIT 100", device_id,
    )
    # заблокированный не должен узнать, что его правки отклонены автоматически: для него они «на проверке»
    banned = await c.fetchval("SELECT banned FROM edit_devices WHERE device_id=$1", device_id)
    out = [dict(r) for r in rows]
    if banned:
        for r in out:
            if r["state"] == "rejected":
                r["state"] = "pending"
    for r in out:
        if r["state"] == "undone":
            r["state"] = "rejected"
    return out
