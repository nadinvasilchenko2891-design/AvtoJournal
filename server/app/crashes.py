"""Отчёты об ошибках приложения (вылеты). Приходят без авторизации — только текст ошибки,
без данных пользователя. Одинаковые ошибки склеиваются: одно сообщение владельцу, счётчик растёт.
Храним 90 дней."""
from __future__ import annotations

import hashlib
import html
import re

from . import ops, telegram

SCHEMA = """
CREATE TABLE IF NOT EXISTS crash_reports (
    id          bigserial PRIMARY KEY,
    sig         text NOT NULL,
    version     text NOT NULL DEFAULT '',
    title       text NOT NULL DEFAULT '',
    place       text NOT NULL DEFAULT '',
    text        text NOT NULL,
    devices     text[] NOT NULL DEFAULT '{}',
    count       int NOT NULL DEFAULT 1,
    fixed       boolean NOT NULL DEFAULT false,
    tg_message_id bigint,
    first_at    timestamptz NOT NULL DEFAULT now(),
    last_at     timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS crash_sig_idx ON crash_reports (sig, version);
CREATE TABLE IF NOT EXISTS crash_ips (ip text NOT NULL, at timestamptz NOT NULL DEFAULT now());
"""
MAX_TEXT = 12_000
IP_DAILY = 30


class CrashError(Exception):
    def __init__(self, status: int, message: str):
        self.status, self.message = status, message


def parse(text: str) -> dict:
    """Из отчёта: версия, модель, экран, первая строка ошибки, первое место в нашем коде."""
    lines = [l.strip() for l in text.splitlines()]
    head = lines[0] if lines else ""
    screen = next((l.split(":", 1)[1].strip() for l in lines if l.startswith("Экран:")), "")
    title = next((l for l in lines if re.match(r"^[\w.$]+(Exception|Error)\b", l) or "Exception:" in l or "Error:" in l), "")
    if not title:
        title = next((l for l in lines[2:] if l and not re.match(r"^\d\d\.\d\d\.\d{4}", l) and not l.startswith(("Экран:", "Поток:"))), "ошибка")
    place = next((re.sub(r"^at\s+", "", l) for l in lines if l.startswith("at com.avtojournal")), "")
    model = head.split("·")[-1].strip() if "·" in head else ""
    return {"title": title[:200], "place": place[:200], "screen": screen[:80], "model": model[:60]}


def signature(p: dict) -> str:
    base = re.sub(r"\d+", "#", p["title"].split(":")[0]) + "|" + re.sub(r":\d+\)", ")", p["place"])
    return hashlib.sha1(base.encode()).hexdigest()[:16]


def message_text(r, p: dict | None = None) -> str:
    e = html.escape
    p = p or {}
    who = f"{r['count']} раз у {len(r['devices'])} чел." if r["count"] > 1 else "1 раз"
    return (f"💥 <b>Ошибка в приложении</b> · {e(r['version'])}\n<b>{e(r['title'])}</b>\n"
            + (f"{e(r['place'])}\n" if r["place"] else "")
            + (f"экран «{e(p.get('screen', ''))}»\n" if p.get("screen") else "")
            + f"<i>{who} · последний раз {r['last_at'].astimezone(ops._kyiv()):%d.%m %H:%M}</i>"
            + ("\n✅ отмечено «исправлено»" if r["fixed"] else ""))


def buttons(cid: int, fixed: bool) -> list:
    row = [{"text": "📋 Полный текст", "callback_data": f"cr:t:{cid}"}]
    if not fixed:
        row.append({"text": "✓ Исправлено", "callback_data": f"cr:f:{cid}"})
    return [row]


async def report(c, body: dict, ip: str) -> dict:
    text = str(body.get("text") or "").strip()[:MAX_TEXT]
    if len(text) < 10:
        raise CrashError(400, "Пустой отчёт")
    if ip:
        n = await c.fetchval("SELECT count(*) FROM crash_ips WHERE ip=$1 AND at > now() - interval '1 day'", ip)
        if n >= IP_DAILY:
            return {"ok": True}  # молча: не даём засыпать владельца
        await c.execute("INSERT INTO crash_ips (ip) VALUES ($1)", ip)
    version = str(body.get("version") or "")[:20]
    p = parse(text)
    sig = signature(p)
    dev = hashlib.sha1((ip + p["model"]).encode()).hexdigest()[:10]
    row = await c.fetchrow(
        """INSERT INTO crash_reports (sig, version, title, place, text, devices) VALUES ($1,$2,$3,$4,$5,ARRAY[$6])
           ON CONFLICT (sig, version) DO UPDATE SET count=crash_reports.count+1, last_at=now(), text=EXCLUDED.text, fixed=false,
             devices=CASE WHEN $6 = ANY(crash_reports.devices) THEN crash_reports.devices ELSE crash_reports.devices || $6 END
           RETURNING *""",
        sig, version, p["title"], p["place"], text, dev,
    )
    chat = ops.admin_chat()
    if chat and telegram.token():
        api = telegram.api()
        try:
            if row["tg_message_id"]:
                await api.edit_text(chat, row["tg_message_id"], message_text(row, p), buttons(row["id"], row["fixed"]))
            else:
                res = await api.send_buttons(chat, message_text(row, p), buttons(row["id"], row["fixed"]))
                mid = (res.get("result") or {}).get("message_id")
                if mid:
                    await c.execute("UPDATE crash_reports SET tg_message_id=$1 WHERE id=$2", mid, row["id"])
        except Exception:
            pass
    return {"ok": True}


async def handle_callback(c, cq: dict) -> bool:
    data = cq.get("data") or ""
    m = re.fullmatch(r"cr:([tf]):(\d+)", data)
    if not m:
        return False
    api = telegram.api()
    who = (cq.get("from") or {}).get("id")
    if who != ops.admin_chat():
        await api.answer_callback(cq.get("id", ""), "Только для владельца")
        return True
    row = await c.fetchrow("SELECT * FROM crash_reports WHERE id=$1", int(m.group(2)))
    if row is None:
        await api.answer_callback(cq.get("id", ""), "Отчёт удалён (старше 90 дней)")
        return True
    if m.group(1) == "t":
        await api.answer_callback(cq.get("id", ""), "")
        await api.send_message(who, f"<pre>{html.escape(row['text'][:3800])}</pre>")
    else:
        row = await c.fetchrow("UPDATE crash_reports SET fixed=true WHERE id=$1 RETURNING *", row["id"])
        await api.answer_callback(cq.get("id", ""), "Отмечено: исправлено")
        msg = cq.get("message") or {}
        if msg.get("message_id"):
            try:
                await api.edit_text(who, msg["message_id"], message_text(row), buttons(row["id"], True))
            except Exception:
                pass
    return True


async def cleanup(c) -> None:
    await c.execute("DELETE FROM crash_reports WHERE last_at < now() - interval '90 days'")
    await c.execute("DELETE FROM crash_ips WHERE at < now() - interval '2 days'")


async def open_count(c) -> int:
    return await c.fetchval("SELECT count(*) FROM crash_reports WHERE NOT fixed AND last_at > now() - interval '7 days'")
