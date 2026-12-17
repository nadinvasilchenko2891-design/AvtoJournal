"""Служебное для владельца: утренняя сводка о сервере и сообщение, если ночная копия базы не удалась.

Сводка: раз в день после 8:00 (Киев) админу (TELEGRAM_ADMIN_CHAT_ID) — ТОЛЬКО если есть повод:
копия не сделана/старая, мало места, сертификат < 14 дней, правки карты ждут проверки.
Всё в порядке — молчим (состояние видно во вкладке «Админ»). Вызывается из masters.loop.
Из командной строки (backup.sh при ошибке):  python -m app.ops notify "текст"
"""
from __future__ import annotations

import json
import os
import shutil
import sys
from datetime import datetime, timezone

BACKUP_DIR = os.environ.get("BACKUP_DIR", "/home/avtojournal/backups")
REPORT_HOUR = 8


def admin_chat() -> int:
    try:
        return int(os.environ.get("TELEGRAM_ADMIN_CHAT_ID", "0") or 0)
    except ValueError:
        return 0


def backup_status(now: datetime | None = None) -> dict:
    """Читает last_status.json, который пишет backup.sh. ok=False — копии нет, она старая или с ошибкой."""
    now = now or datetime.now(timezone.utc)
    try:
        with open(os.path.join(BACKUP_DIR, "last_status.json"), encoding="utf-8") as f:
            st = json.load(f)
    except (OSError, ValueError):
        return {"ok": False, "text": "❌ копий базы ещё нет"}
    if st.get("error"):
        return {"ok": False, "text": f"❌ последняя копия не удалась: {st['error'][:200]}"}
    try:
        at = datetime.fromisoformat(st["at"])
    except (KeyError, ValueError):
        return {"ok": False, "text": "❌ не понял файл статуса копии"}
    hours = (now - at).total_seconds() / 3600
    when = at.astimezone(_kyiv()).strftime("%d.%m %H:%M")
    if hours > 36:
        return {"ok": False, "text": f"⚠️ последняя копия старая: {when} ({int(hours)} ч назад)"}
    return {"ok": True, "text": f"✅ копия базы {when}, {st.get('size', '?')}, хранится {st.get('count', '?')} шт."}


def _kyiv():
    from zoneinfo import ZoneInfo
    return ZoneInfo("Europe/Kyiv")


def disk_text() -> str:
    try:
        u = shutil.disk_usage("/")
    except OSError:
        return "диск: ?"
    free = u.free / 1024 ** 3
    pct = u.used * 100 / u.total
    mark = "⚠️ " if free < 5 or pct > 90 else ""
    return f"{mark}диск: свободно {free:.1f} ГБ ({100 - pct:.0f}%)"


async def day_counts(c) -> dict:
    q = {
        "drivers_new": "SELECT count(*) FROM tg_devices WHERE linked_at > now() - interval '1 day'",
        "requests": "SELECT count(*) FROM part_requests WHERE created_at > now() - interval '1 day'",
        "answers": "SELECT count(*) FROM part_answers WHERE created_at > now() - interval '1 day' AND status<>'none'",
        "bookings": "SELECT count(*) FROM bookings WHERE created_at > now() - interval '1 day'",
        "done": "SELECT count(*) FROM bookings WHERE state='done' AND updated_at > now() - interval '1 day'",
        "edits": "SELECT count(*) FROM place_edits WHERE state='pending'",
        "shops": "SELECT count(*) FROM shops WHERE reg_step IS NULL AND active",
        "masters": "SELECT count(*) FROM masters WHERE reg_step IS NULL AND active",
    }
    out = {}
    for k, sql in q.items():
        try:
            out[k] = await c.fetchval(sql)
        except Exception:
            out[k] = None
    return out


CERT_WARN_DAYS = 14


def alerts(backup: dict, disk: str, cert: int | None, n: dict) -> list[str]:
    """Поводы написать владельцу. Пусто — всё в порядке, сводку не шлём."""
    out = []
    if not backup.get("ok"):
        out.append(backup["text"])
    if disk.startswith("⚠️"):
        out.append(disk)
    if cert is not None and cert < CERT_WARN_DAYS:
        out.append(f"⚠️ сертификат сайта истекает через {cert} дн. — проверьте продление")
    if n.get("edits"):
        out.append(f"⏳ правок карты ждут проверки: {n['edits']}")
    return out


def report_text(version: str, backup: dict, disk: str, n: dict, warn: list[str] | None = None) -> str:
    v = lambda k: "?" if n.get(k) is None else n[k]
    lines = [
        f"🩺 <b>Сервер АвтоЖурнала</b> · {version}",
        *(f"<b>{w}</b>" for w in (warn or [])),
        backup["text"],
        disk,
        "",
        "<b>За сутки</b>",
        f"новых водителей в Telegram: {v('drivers_new')}",
        f"запросов запчастей: {v('requests')} · ответов магазинов: {v('answers')}",
        f"записей к мастерам: {v('bookings')} · сделано: {v('done')}",
        f"партнёров активно: магазинов {v('shops')}, мастеров {v('masters')}",
    ]
    lines.append("\nВсё остальное — в кабинете, вкладка «Админ».")
    return "\n".join(lines)


async def tick(c, version: str) -> bool:
    """Раз в день после 8:00 — сводка админу. True, если отправлена."""
    from . import telegram
    chat = admin_chat()
    if not chat or not telegram.token():
        return False
    now = datetime.now(_kyiv())
    if now.hour < REPORT_HOUR:
        return False
    today = now.date().isoformat()
    got = await c.fetchval(
        """INSERT INTO app_flags (key, value) VALUES ('ops_report', $1)
           ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value WHERE app_flags.value < EXCLUDED.value RETURNING value""", today)
    if not got:
        return False
    from .admin import cert_days
    from .crashes import cleanup
    await cleanup(c)
    backup, disk, n = backup_status(), disk_text(), await day_counts(c)
    warn = alerts(backup, disk, await cert_days(), n)
    if not warn:
        return False  # всё в порядке — не беспокоим
    await telegram.api().send_message(chat, report_text(version, backup, disk, n, warn))
    return True


def notify_sync(text: str) -> bool:
    """Отправить админу сообщение без сервера (для backup.sh). Токен берётся из окружения и не печатается."""
    import httpx
    tok = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    chat = admin_chat()
    if not tok or not chat:
        print("notify: нет TELEGRAM_BOT_TOKEN или TELEGRAM_ADMIN_CHAT_ID", file=sys.stderr)
        return False
    try:
        r = httpx.post(f"https://api.telegram.org/bot{tok}/sendMessage", data={"chat_id": chat, "text": text}, timeout=15)
        return r.status_code == 200
    except httpx.HTTPError as e:
        print(f"notify: {type(e).__name__}", file=sys.stderr)
        return False


if __name__ == "__main__":
    if len(sys.argv) >= 3 and sys.argv[1] == "notify":
        sys.exit(0 if notify_sync(" ".join(sys.argv[2:])) else 1)
    print("usage: python -m app.ops notify TEXT", file=sys.stderr)
    sys.exit(2)
