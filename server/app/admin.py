"""Вкладка «Админ» в кабинете (/mini/cabinet) — только для владельца (TELEGRAM_ADMIN_CHAT_ID).

Состояние сервера, сводка за сутки, карта (обновить сейчас), разделы магазины/мастера (вкл/пилот/выкл),
ссылки-приглашения, проверка правок карты (принять / отклонить / заблокировать).
Все действия только с данными АвтоЖурнала.
"""
from __future__ import annotations

import asyncio
import json
import logging
import os
import secrets
import socket
import ssl
from datetime import date, datetime, timezone
from urllib.parse import urlparse

from . import crashes, db, edits, masters, ops, parts, telegram

log = logging.getLogger("avtojournal.admin")
MODES = ("on", "pilot", "off")
MAP_COOLDOWN_MIN = 10
_map_task: asyncio.Task | None = None


def is_admin(uid: int | None) -> bool:
    return bool(uid) and uid == ops.admin_chat()


# ---------- состояние ----------

def _cert_days_sync(host: str) -> int | None:
    ctx = ssl.create_default_context()
    with socket.create_connection((host, 443), timeout=4) as s, ctx.wrap_socket(s, server_hostname=host) as t:
        na = t.getpeercert()["notAfter"]
    end = datetime.fromtimestamp(ssl.cert_time_to_seconds(na), timezone.utc)
    return (end - datetime.now(timezone.utc)).days


async def cert_days() -> int | None:
    host = urlparse(telegram.public_url()).hostname or ""
    try:
        return await asyncio.wait_for(asyncio.to_thread(_cert_days_sync, host), 6)
    except Exception as e:
        log.info("сертификат: %s", e)
        return None


def _next_map_update(today: date) -> str:
    y, m = (today.year + 1, 1) if today.month == 12 else (today.year, today.month + 1)
    return date(y, m, 1).strftime("%d.%m")


def _zone() -> str:
    raw = os.environ.get("OSM_BBOX", "").replace(" ", "")
    return {"45.15,28.20,47.85,31.10": "Одесская обл.", "": "Измаил и окрестности"}.get(raw, raw)


async def state(c, version: str) -> dict:
    last = await c.fetchrow("SELECT finished_at, found, removed FROM imports ORDER BY id DESC LIMIT 1")
    counts = await ops.day_counts(c)
    pm, mm = await parts.mode(c), await masters.mode(c)
    return {
        "version": version,
        "backup": ops.backup_status(),
        "disk": ops.disk_text(),
        "cert_days": await cert_days(),
        "day": counts,
        "edits_pending": await c.fetchval("SELECT count(*) FROM place_edits WHERE state='pending'"),
        "crashes": await crashes.open_count(c),
        "map": {
            "places": await c.fetchval("SELECT count(*) FROM places"),
            "driver_places": await c.fetchval("SELECT count(*) FROM places WHERE source='driver'"),
            "zone": _zone(),
            "updated": last["finished_at"].astimezone(ops._kyiv()).strftime("%d.%m %H:%M") if last else None,
            "found": last["found"] if last else None,
            "next": _next_map_update(datetime.now(ops._kyiv()).date()),
            "running": bool(_map_task and not _map_task.done()),
        },
        "parts": {"mode": pm, "count": await c.fetchval("SELECT count(*) FROM shops WHERE reg_step IS NULL")},
        "masters": {"mode": mm, "count": await c.fetchval("SELECT count(*) FROM masters WHERE reg_step IS NULL")},
    }


# ---------- разделы ----------

async def set_section(c, what: str, mode: str) -> dict:
    if mode not in MODES or what not in ("parts", "masters"):
        raise ValueError("Неверный раздел или режим")
    await c.execute("INSERT INTO app_flags (key, value) VALUES ($1, $2) ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value", what, mode)
    return {"ok": True, "what": what, "mode": mode}


async def invite(c, kind: str) -> str:
    code = secrets.token_urlsafe(9).replace("-", "x").replace("_", "y")
    if kind == "shop":
        await c.execute("INSERT INTO shop_invites (code) VALUES ($1)", code)
    elif kind == "master":
        await c.execute("INSERT INTO master_invites (code) VALUES ($1)", code)
    else:
        raise ValueError("Неверный вид ссылки")
    return f"https://t.me/{telegram.bot_username()}?start={kind}_{code}"


# ---------- карта: обновить сейчас ----------

async def _run_map_update(pool) -> None:
    from . import import_osm
    chat = ops.admin_chat()
    try:
        code = await import_osm.run()
        async with pool.acquire() as c:
            last = await c.fetchrow("SELECT found, removed FROM imports ORDER BY id DESC LIMIT 1")
            total = await c.fetchval("SELECT count(*) FROM places")
        text = (f"🗺 Карта обновлена: найдено {last['found']}, убрано закрытых {last['removed']}. Всего мест: {total}"
                if code == 0 and last else "⚠️ Карта не обновлена: OpenStreetMap вернул пустой ответ, база не изменена")
    except Exception as e:
        log.warning("map update: %s", e)
        text = f"⚠️ Карта не обновлена: {str(e)[:200]}"
    if chat:
        try:
            await telegram.api().send_message(chat, text)
        except Exception:
            pass


async def map_update(c, pool) -> dict:
    global _map_task
    if _map_task and not _map_task.done():
        return {"ok": False, "text": "Обновление уже идёт"}
    recent = await c.fetchval("SELECT count(*) FROM imports WHERE finished_at > now() - make_interval(mins => $1)", MAP_COOLDOWN_MIN)
    if recent:
        return {"ok": False, "text": f"Карту обновляли меньше {MAP_COOLDOWN_MIN} минут назад"}
    _map_task = asyncio.create_task(_run_map_update(pool))
    return {"ok": True, "text": "Обновление началось — 1–3 минуты. Итог придёт в чат."}


# ---------- правки карты ----------

async def pending_edits(c) -> list[dict]:
    out = []
    for r in await c.fetch("SELECT * FROM place_edits WHERE state='pending' ORDER BY id LIMIT 30"):
        data = r["data"] if isinstance(r["data"], dict) else json.loads(r["data"])
        if data.get("new"):
            place = {"kind": data.get("kind", ""), "lat": data.get("lat"), "lon": data.get("lon")}
        else:
            place = await db.get_place(c, r["place_id"]) or {"kind": "", "lat": None, "lon": None}
        st = await c.fetchrow("SELECT count(*) AS total, count(*) FILTER (WHERE state='accepted') AS accepted FROM place_edits WHERE device_id=$1", r["device_id"])
        out.append({
            "id": r["id"], "new": bool(data.get("new")), "html": edits.message_text(r["id"], place, data, st["accepted"], st["total"], r["device_id"]),
            "lat": place.get("lat"), "lon": place.get("lon"), "at": int(r["created_at"].timestamp() * 1000),
        })
    return out


VERDICT = {"accept": "✅ Принято — видят все водители", "reject": "❌ Отклонено"}


async def decide_edit(c, edit_id: int, action: str) -> dict:
    row = await c.fetchrow("SELECT * FROM place_edits WHERE id=$1", edit_id)
    if row is None:
        raise ValueError("Правка не найдена")
    if action in VERDICT:
        ok, _ = await edits.decide(c, edit_id, action == "accept")
        if not ok:
            return {"ok": False, "text": "Уже решено"}
        verdict = VERDICT[action]
        kb = edits.undo_buttons(edit_id) if action == "accept" else None
    elif action == "ban":
        n = await edits.ban(c, edit_id)
        verdict = f"🚫 Водитель заблокирован · отклонено правок: {n}"
        kb = None
    else:
        raise ValueError("Неизвестное действие")
    # то же сообщение в чате — с решением, чтобы не нажать там ещё раз
    chat, mid = ops.admin_chat(), row["tg_message_id"]
    if chat and mid:
        try:
            await telegram.api().edit_text(chat, mid, f"Правка №{edit_id}\n\n<b>{verdict}</b> (в кабинете)", kb)
        except Exception:
            pass
    return {"ok": True, "text": verdict}
