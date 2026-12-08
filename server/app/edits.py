"""
Правки мест от водителей: «Исправить» в приложении → проверка владельцем в Telegram → видят все.

Правка без регистрации: привязана к ключу телефона (device_id + секрет, хранится только хеш).
На карту попадает только после кнопки «Принять» у проверяющего (TELEGRAM_ADMIN_CHAT_ID).
"""
from __future__ import annotations

import hmac
import html
import json
import os

import asyncpg

from . import telegram
from .osm import FUELS, KINDS, SERVICES

SCHEMA = """
CREATE TABLE IF NOT EXISTS edit_devices (
    device_id   text PRIMARY KEY,
    secret_hash text NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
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
CREATE INDEX IF NOT EXISTS place_edits_device_idx ON place_edits (device_id, created_at);
"""

DAILY_LIMIT = 20
REPORTS = {"closed": "закрыто навсегда", "moved": "не на том месте", "wrong_kind": "это другое место"}
SERVICE_WORDS = set(SERVICES.values())
FUEL_WORDS = set(FUELS.values())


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


def clean(data: dict) -> dict:
    """Оставляем только понятные поля разумной длины. Пустая правка — ошибка."""
    out: dict = {}
    for key, limit in (("name", 80), ("phone", 32), ("opening_hours", 80)):
        v = data.get(key)
        if isinstance(v, str) and v.strip():
            out[key] = " ".join(v.split())[:limit]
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


async def check_device(c: asyncpg.Connection, device_id: str, secret: str) -> None:
    """Первый раз телефон регистрируется сам, дальше — только с тем же секретом."""
    if len(device_id) < 16 or len(secret) < 16:
        raise EditError(401, "Нет ключа устройства")
    row = await c.fetchrow("SELECT secret_hash FROM edit_devices WHERE device_id=$1", device_id)
    if row is None:
        await c.execute(
            "INSERT INTO edit_devices (device_id, secret_hash) VALUES ($1,$2) ON CONFLICT DO NOTHING",
            device_id, telegram.hash_secret(secret),
        )
    elif not hmac.compare_digest(row["secret_hash"], telegram.hash_secret(secret)):
        raise EditError(401, "Неверный ключ устройства")


def _fmt_list(v) -> str:
    return ", ".join(v) if v else "—"


def message_text(edit_id: int, place: dict, data: dict, accepted: int, total: int) -> str:
    e = html.escape
    kind = KINDS.get(place["kind"], "Место")
    title = place["name"] or place.get("brand") or "без названия"
    lines = [f"<b>Правка №{edit_id}</b> · {e(kind)}, {e(title)}"]
    if place.get("address"):
        lines.append(e(place["address"]))
    labels = {"name": "Название", "phone": "Телефон", "opening_hours": "Часы"}
    for key, label in labels.items():
        if key in data:
            old = place.get(key) or "пусто"
            lines.append(f"{label}: <s>{e(old)}</s> → <b>{e(data[key])}</b>")
    if "services" in data:
        lines.append(f"Работы: <s>{e(_fmt_list(place.get('services')))}</s> → <b>{e(_fmt_list(data['services']))}</b>")
    if "fuels" in data:
        lines.append(f"Топливо: <s>{e(_fmt_list(place.get('fuels')))}</s> → <b>{e(_fmt_list(data['fuels']))}</b>")
    if "report" in data:
        lines.append(f"Сообщение: <b>{e(REPORTS[data['report']])}</b> (место скроем с карты)")
    who = "первая правка" if total <= 1 else f"принято {accepted} из {total - 1} прошлых"
    lines.append(f"<i>Водитель #{e(data.get('_dev', '')[:4])} · {who}</i>")
    return "\n".join(lines)


def buttons(edit_id: int, lat: float, lon: float) -> list:
    return [
        [{"text": "✅ Принять", "callback_data": f"ea:{edit_id}"}, {"text": "❌ Отклонить", "callback_data": f"er:{edit_id}"}],
        [{"text": "🗺 Показать на карте", "url": f"https://www.openstreetmap.org/?mlat={lat:.6f}&mlon={lon:.6f}#map=18/{lat:.6f}/{lon:.6f}"}],
    ]


async def submit(c: asyncpg.Connection, place: dict, device_id: str, data: dict) -> dict:
    """Новая правка. Возвращает {id, state}."""
    data = clean(data)
    today = await c.fetchval(
        "SELECT count(*) FROM place_edits WHERE device_id=$1 AND created_at > now() - interval '1 day'", device_id,
    )
    if today >= DAILY_LIMIT:
        raise EditError(429, f"Не больше {DAILY_LIMIT} правок в день — спасибо, продолжите завтра")
    edit_id = await c.fetchval(
        "INSERT INTO place_edits (place_id, device_id, data) VALUES ($1,$2,$3::jsonb) RETURNING id",
        place["id"], device_id, json.dumps(data, ensure_ascii=False),
    )
    # сообщаем проверяющему
    chat = admin_chat()
    if chat and telegram.token():
        stats = await c.fetchrow(
            "SELECT count(*) AS total, count(*) FILTER (WHERE state='accepted') AS accepted FROM place_edits WHERE device_id=$1",
            device_id,
        )
        text = message_text(edit_id, place, {**data, "_dev": device_id}, stats["accepted"], stats["total"])
        try:
            res = await telegram.api().send_buttons(chat, text, buttons(edit_id, place["lat"], place["lon"]))
            mid = (res.get("result") or {}).get("message_id")
            if mid:
                await c.execute("UPDATE place_edits SET tg_message_id=$1 WHERE id=$2", mid, edit_id)
        except Exception:  # правка сохранена, сообщение — не главное
            pass
    return {"id": edit_id, "state": "pending"}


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


async def decide(c: asyncpg.Connection, edit_id: int, accept: bool) -> tuple[bool, asyncpg.Record | None]:
    """Принять/отклонить. False — если правки нет или уже решена."""
    async with c.transaction():
        row = await c.fetchrow("SELECT * FROM place_edits WHERE id=$1 FOR UPDATE", edit_id)
        if row is None or row["state"] != "pending":
            return False, row
        await c.execute(
            "UPDATE place_edits SET state=$1, decided_at=now() WHERE id=$2", "accepted" if accept else "rejected", edit_id,
        )
        if accept:
            await apply_fix(c, row["place_id"], json.loads(row["data"]) if isinstance(row["data"], str) else row["data"])
    return True, row


async def handle_callback(c: asyncpg.Connection, cq: dict) -> None:
    """Нажатие «Принять» / «Отклонить» под сообщением бота."""
    cid = cq.get("id", "")
    who = (cq.get("from") or {}).get("id")
    data = cq.get("data") or ""
    msg = cq.get("message") or {}
    api = telegram.api()
    if not admin_chat() or who != admin_chat():
        await api.answer_callback(cid, "Это может делать только проверяющий")
        return
    if not (data.startswith("ea:") or data.startswith("er:")):
        await api.answer_callback(cid, "")
        return
    try:
        edit_id = int(data[3:])
    except ValueError:
        await api.answer_callback(cid, "")
        return
    accept = data.startswith("ea:")
    ok, row = await decide(c, edit_id, accept)
    if not ok:
        await api.answer_callback(cid, "Уже решено" if row else "Правка не найдена")
        return
    verdict = "✅ Принято — видят все водители" if accept else "❌ Отклонено"
    await api.answer_callback(cid, "Принято" if accept else "Отклонено")
    chat_id = (msg.get("chat") or {}).get("id")
    if chat_id and msg.get("message_id"):
        old = msg.get("text") or f"Правка №{edit_id}"
        await api.edit_text(chat_id, msg["message_id"], html.escape(old) + f"\n\n<b>{verdict}</b>")


async def mine(c: asyncpg.Connection, device_id: str) -> list[dict]:
    rows = await c.fetch(
        "SELECT id, place_id, state FROM place_edits WHERE device_id=$1 ORDER BY id DESC LIMIT 100", device_id,
    )
    return [dict(r) for r in rows]
