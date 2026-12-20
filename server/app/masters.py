"""
Запись к мастеру (пилот: Измаил) + уведомления водителю в Telegram.

Мастер работает только в Telegram: заявки и ответы — кнопками в боте, график — в мини-приложении
(страница /mini/schedule, открывается кнопкой в боте) или сообщением боту («пн-чт 10-18», «обед 13-14»).
Водитель записывается в приложении; ответы, напоминания и «деталь пришла» получает в Telegram,
если подключена «Копия в Telegram» (та же привязка tg_devices).

Переключатель у владельца: /masters on | pilot | off. Мастера подключаются по ссылке /invite_master.
"""
from __future__ import annotations

import asyncio
import contextvars
import hashlib
import hmac
import html
import json
import logging
import math
import os
import re
import secrets
from datetime import date, datetime, timedelta, timezone
from urllib.parse import parse_qsl

import asyncpg

from . import edits, parts, telegram

log = logging.getLogger("avtojournal.masters")

SCHEMA = """
CREATE TABLE IF NOT EXISTS master_invites (
    code       text PRIMARY KEY,
    created_at timestamptz NOT NULL DEFAULT now(),
    used_by    bigint
);
CREATE TABLE IF NOT EXISTS masters (
    id          serial PRIMARY KEY,
    chat_id     bigint UNIQUE NOT NULL,
    name        text NOT NULL DEFAULT '',
    specs       text[] NOT NULL DEFAULT '{}',
    address     text NOT NULL DEFAULT '',
    phone       text NOT NULL DEFAULT '',
    city        text NOT NULL DEFAULT 'Измаил',
    lat         double precision,
    lon         double precision,
    active      boolean NOT NULL DEFAULT true,
    reg_step    text,
    mode        text NOT NULL DEFAULT 'days',
    horizon     int NOT NULL DEFAULT 3,
    per_day     int NOT NULL DEFAULT 4,
    remind      boolean NOT NULL DEFAULT true,
    week        jsonb NOT NULL DEFAULT '{}'::jsonb,
    lunch_from  text,
    lunch_to    text,
    await_state jsonb,
    last_morning date,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS bookings (
    id          bigserial PRIMARY KEY,
    master_id   int NOT NULL,
    device_id   text NOT NULL,
    vehicle     text NOT NULL DEFAULT '',
    car         jsonb NOT NULL DEFAULT '{}'::jsonb,
    items       jsonb NOT NULL DEFAULT '[]'::jsonb,
    want_date   date,
    want_part   text,
    driver_name text NOT NULL DEFAULT '',
    driver_phone text NOT NULL DEFAULT '',
    phone_ok    boolean NOT NULL DEFAULT false,
    state       text NOT NULL DEFAULT 'new',
    date        date,
    part        text,
    reminded    boolean NOT NULL DEFAULT false,
    driver_reply text NOT NULL DEFAULT '',
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS bookings_master_idx ON bookings (master_id, date);
CREATE INDEX IF NOT EXISTS bookings_dev_idx ON bookings (device_id, created_at);
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS notify_parts boolean NOT NULL DEFAULT true;
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS notify_masters boolean NOT NULL DEFAULT true;
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS notify_reminders boolean NOT NULL DEFAULT true;
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS phone text NOT NULL DEFAULT '';
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS reminders_day date;
ALTER TABLE tg_devices ADD COLUMN IF NOT EXISTS reminders_n int NOT NULL DEFAULT 0;
ALTER TABLE part_requests ADD COLUMN IF NOT EXISTS notified_at timestamptz;
ALTER TABLE part_answers ADD COLUMN IF NOT EXISTS hold_until text NOT NULL DEFAULT '';
CREATE TABLE IF NOT EXISTS master_days (
    master_id   int NOT NULL,
    date        date NOT NULL,
    kind        text NOT NULL DEFAULT 'tpl',
    t_from      text,
    t_to        text,
    lunch       boolean NOT NULL DEFAULT true,
    closed_from text,
    away_from   text,
    away_to     text,
    PRIMARY KEY (master_id, date)
);
CREATE TABLE IF NOT EXISTS booking_extras (
    id          bigserial PRIMARY KEY,
    booking_id  bigint NOT NULL,
    text        text NOT NULL,
    price       numeric,
    state       text NOT NULL DEFAULT 'asked',
    dismissed   boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS delay_min int NOT NULL DEFAULT 0;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS done jsonb;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS stars int;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS price_ok boolean;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS note text NOT NULL DEFAULT '';
"""

MODES = ("off", "pilot", "on")
RECEIVE = ("requests", "days", "hourly")
SPECS = {
    "chassis": "Ходовая", "engine": "Двигатель", "tires": "Шины", "electric": "Электрика",
    "diag": "Диагностика", "body": "Кузов", "oil": "Замена масла", "ac": "Кондиционер",
}
WD = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
WD_LONG = ["понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье"]
MONTHS = ["января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"]
STATES = {
    "new": "ждём ответ мастера", "callback": "мастер перезвонит", "proposed": "мастер предложил другое время",
    "confirmed": "подтверждено", "declined": "мастер занят", "cancelled": "отменено", "done": "выполнено",
}
ACTIVE = ("new", "callback", "proposed", "confirmed")
DAILY_LIMIT = 5


class MasterError(Exception):
    def __init__(self, status: int, message: str):
        super().__init__(message)
        self.status = status
        self.message = message


# ======================= время =======================

try:
    from zoneinfo import ZoneInfo
    KYIV = ZoneInfo("Europe/Kyiv")
except Exception:  # нет базы часовых поясов — зима
    KYIV = timezone(timedelta(hours=2))


def kyiv_now() -> datetime:
    return datetime.now(KYIV)


def hm(s: str | None) -> int | None:
    """«10:00» → 600 минут."""
    if not s:
        return None
    m = re.match(r"^(\d{1,2})(?::(\d{2}))?$", s.strip())
    if not m:
        return None
    h, mi = int(m.group(1)), int(m.group(2) or 0)
    if h > 24 or mi > 59:
        return None
    return h * 60 + mi


def fmt_hm(m: int) -> str:
    return f"{m // 60}:{m % 60:02d}"


def day_title(d: date, today: date | None = None) -> str:
    today = today or kyiv_now().date()
    rel = {0: "сегодня", 1: "завтра"}.get((d - today).days)
    base = f"{WD[d.weekday()].lower()} {d.day:02d}.{d.month:02d}"
    return f"{base} · {rel}" if rel else base


def part_title(part: str | None, m=None, d: date | None = None) -> str:
    if not part:
        return "время уточнит мастер"
    if part in ("am", "pm"):
        rng = ""
        if m is not None and d is not None:
            sp = split_day(m, d)
            if sp:
                a, b = sp[part]
                rng = f" · {fmt_hm(a)}–{fmt_hm(b)}"
        return ("утро" if part == "am" else "после обеда") + rng
    return part


# ======================= график =======================

def _ov(m, d: date):
    try:
        return (m.get("days_ov") or {}).get(d.isoformat())
    except AttributeError:
        return None


def week_day(m, d: date) -> dict | None:
    """Часы мастера на дату: обычная неделя, поверх — конкретная дата (свои часы / выходной / закончил / уехал).
    {"from":600,"to":1080,"lunch":(780,840)|None,"blocked":[(a,b)],"closed":bool} или None — выходной."""
    ov = _ov(m, d)
    if ov and ov["kind"] == "off":
        return None
    if ov and ov["kind"] == "hours":
        a, b, lunch_on = hm(ov["t_from"]), hm(ov["t_to"]), ov["lunch"]
    else:
        week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
        w = week.get(str(d.isoweekday()))
        if not w or not w.get("on"):
            return None
        a, b, lunch_on = hm(w.get("from")), hm(w.get("to")), w.get("lunch", True)
    if a is None or b is None or b <= a:
        return None
    lunch = None
    if lunch_on and m["lunch_from"] and m["lunch_to"]:
        la, lb = hm(m["lunch_from"]), hm(m["lunch_to"])
        if la is not None and lb is not None and a < la < lb < b:
            lunch = (la, lb)
    out = {"from": a, "to": b, "lunch": lunch, "blocked": [], "closed": False, "plan_to": b}
    if ov:
        cf = hm(ov["closed_from"])
        if cf is not None:
            out["to"] = min(b, max(a, cf))
            out["closed"] = out["to"] <= a or cf < b
        af, at = hm(ov["away_from"]), hm(ov["away_to"])
        if af is not None and at is not None and at > af:
            out["blocked"].append((af, at))
    return out


def _busy_at(w: dict, a: int, b: int) -> bool:
    """Интервал [a,b) попадает на «закончил» или «уехал»."""
    return a >= w["to"] or any(a < y and b > x for x, y in w["blocked"])


def split_day(m, d: date) -> dict | None:
    """Утро / после обеда: граница — обед, без обеда — середина дня (по плановым часам)."""
    w = week_day(m, d)
    if not w:
        return None
    if w["lunch"]:
        return {"am": (w["from"], w["lunch"][0]), "pm": (w["lunch"][1], w["plan_to"])}
    mid = (w["from"] + w["plan_to"]) // 2
    mid -= mid % 30
    return {"am": (w["from"], mid), "pm": (mid, w["to"])}


def hourly_slots(m, d: date) -> list[str]:
    w = week_day(m, d)
    if not w:
        return []
    out, t = [], w["from"]
    while t + 60 <= w["plan_to"]:
        if not (w["lunch"] and t < w["lunch"][1] and t + 60 > w["lunch"][0]):
            out.append(fmt_hm(t))
        t += 60
    return out


def availability(m, taken: list, start: date, days: int = 7, now_min: int | None = None) -> list[dict]:
    """Что видит водитель по датам. taken — [(date, part)] занятых (подтверждённые и предложенные)."""
    out = []
    for i in range(days):
        d = start + timedelta(days=i)
        w = week_day(m, d)
        item = {"date": d.isoformat(), "title": day_title(d, start), "hours": None, "state": "off", "parts": []}
        if w:
            item["hours"] = f"{fmt_hm(w['from'])}–{fmt_hm(w['to'])}"
        if m["mode"] == "requests" or i >= max(1, m["horizon"]):
            item["state"] = "request" if (w or m["mode"] == "requests") else "off"
            out.append(item)
            continue
        if not w:
            out.append(item)
            continue
        busy = [p for (bd, p) in taken if bd == d]
        cutoff = now_min if (i == 0 and now_min is not None) else -1
        if w["closed"]:
            item["hours"] = f"{fmt_hm(w['from'])}–{fmt_hm(w['to'])}" if w["to"] > w["from"] else None
        if m["mode"] == "days":
            sp = split_day(m, d)
            cap = {"am": (m["per_day"] + 1) // 2, "pm": m["per_day"] // 2}
            for p in ("am", "pm"):
                free = cap[p] - sum(1 for x in busy if x == p)
                a, b = sp[p]
                st_, en_ = max(a, cutoff), min(b, w["to"])
                left = [t for t in range(st_ - st_ % 30 + (30 if st_ % 30 else 0), en_, 30) if t + 30 <= en_ and not _busy_at(w, t, t + 30)]
                if en_ - st_ < 60 or len(left) < 2:
                    free = 0
                item["parts"].append({"key": p, "title": ("Утро" if p == "am" else "После обеда") + f" · {fmt_hm(a)}–{fmt_hm(b)}", "free": max(0, free)})
        else:
            for s in hourly_slots(m, d):
                t = hm(s)
                free = 0 if (s in busy or t <= cutoff or t + 60 > w["to"] or _busy_at(w, t, t + 60)) else 1
                item["parts"].append({"key": s, "title": s, "free": free})
        item["state"] = "open" if any(p["free"] for p in item["parts"]) else ("closed" if w["closed"] and i == 0 else "full")
        out.append(item)
    return out


def next_free_text(av: list[dict]) -> str:
    for it in av:
        if it["state"] == "open":
            p = next(p for p in it["parts"] if p["free"])
            return f"{it['title'].split(' · ')[-1] if ' · ' in it['title'] else it['title']} — {p['title'].split(' · ')[0].lower()}"
    if any(it["state"] == "request" for it in av):
        return "только по заявке"
    return "нет свободного времени"


# ======================= текст графика: «пн-чт 10-18», «обед 13-14» =======================

_WDN = {"пн": 1, "вт": 2, "ср": 3, "чт": 4, "пт": 5, "сб": 6, "вс": 7}
_TIME = r"(\d{1,2})(?:[:.](\d{2}))?"


def _t(h, mi) -> str:
    return f"{int(h)}:{int(mi or 0):02d}"


def parse_week_text(text: str) -> dict | None:
    """Разбор одной строки. Возвращает {"days":[1..7],"from","to"} / {"days":[..],"off":True} / {"lunch":("13:00","14:00")|None}."""
    t = " ".join(text.lower().replace("—", "-").replace("–", "-").split())
    if re.match(r"^без обеда$", t):
        return {"lunch": None}
    m = re.match(rf"^обед\s+(?:с\s+)?{_TIME}\s*(?:-|до)\s*{_TIME}$", t)
    if m:
        return {"lunch": (_t(m.group(1), m.group(2)), _t(m.group(3), m.group(4)))}
    m = re.match(r"^(будни|выходные|все дни|каждый день|(пн|вт|ср|чт|пт|сб|вс)(?:\s*-\s*(пн|вт|ср|чт|пт|сб|вс))?)\s+(.+)$", t)
    if not m:
        return None
    if m.group(1) == "будни":
        days = [1, 2, 3, 4, 5]
    elif m.group(1) == "выходные":
        days = [6, 7]
    elif m.group(1) in ("все дни", "каждый день"):
        days = list(range(1, 8))
    else:
        a = _WDN[m.group(2)]
        b = _WDN[m.group(3)] if m.group(3) else a
        days = list(range(a, b + 1)) if a <= b else list(range(a, 8)) + list(range(1, b + 1))
    rest = m.group(4).strip()
    if rest in ("выходной", "выходные", "не работаю", "нет"):
        return {"days": days, "off": True}
    tm = re.match(rf"^(?:с\s+)?{_TIME}\s*(?:-|до)\s*{_TIME}$", rest)
    if not tm:
        return None
    fr, to = _t(tm.group(1), tm.group(2)), _t(tm.group(3), tm.group(4))
    if hm(to) is None or hm(fr) is None or hm(to) <= hm(fr):
        return None
    return {"days": days, "from": fr, "to": to}


def week_summary(m) -> str:
    week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
    lines = []
    for i in range(1, 8):
        w = week.get(str(i))
        if w and w.get("on"):
            l = "" if (w.get("lunch", True) and m["lunch_from"]) else (" · без обеда" if m["lunch_from"] else "")
            lines.append(f"{WD[i - 1]} {w['from']}–{w['to']}{l}")
        else:
            lines.append(f"{WD[i - 1]} выходной")
    lunch = f"\nОбед: {m['lunch_from']}–{m['lunch_to']}" if m["lunch_from"] else "\nОбед: нет"
    return "\n".join(lines) + lunch


# ======================= переключатель и общее =======================

async def mode(c) -> str:
    v = await c.fetchval("SELECT value FROM app_flags WHERE key='masters'")
    return v if v in MODES else os.environ.get("MASTERS_MODE", "pilot")


async def features(c) -> dict:
    m = await mode(c)
    n = await c.fetchval("SELECT count(*) FROM masters WHERE active AND reg_step IS NULL")
    return {"enabled": m != "off" and n > 0, "pilot": m == "pilot", "city": parts.city(), "masters": n}


async def driver_chat(c, device_id: str, kind: str | None = None) -> int | None:
    """Чат водителя в Telegram (если подключена «Копия в Telegram» и этот вид уведомлений включён)."""
    row = await c.fetchrow("SELECT * FROM tg_devices WHERE device_id=$1 AND chat_id IS NOT NULL", device_id)
    if row is None:
        return None
    if kind and not row[f"notify_{kind}"]:
        return None
    return row["chat_id"]


async def notify_driver(c, device_id: str, kind: str, text: str, buttons: list | None = None) -> bool:
    chat = await driver_chat(c, device_id, kind)
    if chat is None:
        return False
    try:
        api = telegram.api()
        if buttons:
            await api.send_buttons(chat, text, buttons)
        else:
            await api.send_message(chat, text)
        return True
    except Exception as e:
        log.warning("Водителю не отправилось: %s", e)
        return False


def is_admin(chat_id) -> bool:
    return parts.is_admin(chat_id)


def car_line(b) -> str:
    car = b["car"] if isinstance(b["car"], dict) else json.loads(b["car"] or "{}")
    return parts.car_line(car)


def items_of(b) -> list[str]:
    it = b["items"] if isinstance(b["items"], list) else json.loads(b["items"] or "[]")
    return [str(x) for x in it]


async def _taken(c, master_id: int, start: date, days: int) -> list:
    rows = await c.fetch(
        "SELECT date, part FROM bookings WHERE master_id=$1 AND state IN ('confirmed','proposed') AND date >= $2 AND date < $3",
        master_id, start, start + timedelta(days=days),
    )
    return [(r["date"], r["part"]) for r in rows]


async def with_days(c, m) -> dict:
    """Мастер + его конкретные даты (переопределения обычной недели)."""
    d = dict(m)
    rows = await c.fetch("SELECT * FROM master_days WHERE master_id=$1 AND date >= $2", m["id"], kyiv_now().date() - timedelta(days=1))
    d["days_ov"] = {r["date"].isoformat(): dict(r) for r in rows}
    return d


async def master_availability(c, m, days: int = 7) -> list[dict]:
    now = kyiv_now()
    m = await with_days(c, m)
    taken = await _taken(c, m["id"], now.date(), days)
    return availability(m, taken, now.date(), days, now.hour * 60 + now.minute)


def master_public(m, av: list[dict] | None = None) -> dict:
    d = {
        "id": m["id"], "name": m["name"], "specs": [SPECS.get(s, s) for s in (m["specs"] or [])],
        "address": m["address"], "phone": m["phone"], "lat": m["lat"], "lon": m["lon"], "mode": m["mode"],
        "week": week_summary(m),
    }
    if av is not None:
        d["next_free"] = next_free_text(av)
        d["days"] = av
    return d


# ======================= водитель: API =======================

async def list_masters(c) -> list[dict]:
    rows = await c.fetch("SELECT * FROM masters WHERE active AND reg_step IS NULL ORDER BY id")
    out = []
    for m in rows:
        av = await master_availability(c, m)
        d = master_public(m, av)
        d.pop("days")
        out.append(d)
    return out


async def master_card(c, mid: int) -> dict:
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1 AND active AND reg_step IS NULL", mid)
    if m is None:
        raise MasterError(404, "Мастер не найден")
    av = await master_availability(c, m, days=max(7, m["horizon"] + 2))
    return master_public(m, av)


def booking_view(b, m) -> dict:
    return {
        "id": b["id"], "master": {"id": m["id"], "name": m["name"], "address": m["address"], "phone": m["phone"], "lat": m["lat"], "lon": m["lon"]},
        "items": items_of(b), "car": car_line(b), "state": b["state"], "state_text": STATES.get(b["state"], b["state"]),
        "want_date": b["want_date"].isoformat() if b["want_date"] else None, "want_part": b["want_part"],
        "date": b["date"].isoformat() if b["date"] else None, "part": b["part"],
        "when": (day_title(b["date"]) + ", " + part_title(b["part"], m, b["date"])) if b["date"] else None,
        "driver_reply": b["driver_reply"], "created_at": int(b["created_at"].timestamp() * 1000),
        "note": b["note"], "delay_min": b["delay_min"], "stars": b["stars"], "price_ok": b["price_ok"],
        "done": (b["done"] if isinstance(b["done"], dict) else json.loads(b["done"])) if b["done"] else None,
    }


async def create_booking(c, dev, body: dict) -> dict:
    f = await features(c)
    if not f["enabled"]:
        raise MasterError(403, "Запись к мастерам сейчас выключена")
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1 AND active AND reg_step IS NULL", int(body.get("master_id") or 0))
    if m is None:
        raise MasterError(404, "Мастер не найден")
    n = await c.fetchval("SELECT count(*) FROM bookings WHERE device_id=$1 AND created_at > now() - interval '1 day'", dev["device_id"])
    if n >= DAILY_LIMIT:
        raise MasterError(429, f"Сегодня больше нельзя (до {DAILY_LIMIT} заявок в день)")
    items = [" ".join(str(x).split())[:120] for x in (body.get("items") or []) if str(x).strip()][:8]
    for it in items:
        try:
            edits.check_text("Работа", it)
        except edits.EditError as e:
            raise MasterError(400, e.message)
    if not items:
        raise MasterError(400, "Напишите, что нужно сделать")
    phone = " ".join(str(body.get("phone") or "").split())[:32]
    tg = await c.fetchrow("SELECT * FROM tg_devices WHERE device_id=$1", dev["device_id"])
    phone_ok = bool(tg and tg["phone"] and phone and re.sub(r"\D", "", tg["phone"])[-9:] == re.sub(r"\D", "", phone)[-9:])
    if not phone and tg and tg["phone"]:
        phone, phone_ok = tg["phone"], True
    if not phone:
        raise MasterError(400, "Укажите телефон — мастеру нужно перезвонить")
    try:
        edits.check_phone(phone)
    except edits.EditError as e:
        raise MasterError(400, e.message)
    name = " ".join(str(body.get("name") or "").split())[:40]
    want_date, want_part = None, None
    if body.get("date"):
        try:
            want_date = date.fromisoformat(str(body["date"]))
        except ValueError:
            raise MasterError(400, "Неверная дата")
        av = await master_availability(c, m, days=max(7, m["horizon"] + 2))
        day = next((d for d in av if d["date"] == want_date.isoformat()), None)
        want_part = body.get("part") or None
        if day and day["state"] in ("open", "full") and want_part:
            p = next((p for p in day["parts"] if p["key"] == want_part), None)
            if p is None or not p["free"]:
                raise MasterError(409, "Это время уже заняли — выберите другое")
    car = body.get("car") or {}
    car = {k: " ".join(str(car.get(k) or "").split())[:40] for k in ("brand", "model", "year", "engine", "fuel", "gearbox", "odometer") if car.get(k)}
    b = await c.fetchrow(
        """INSERT INTO bookings (master_id, device_id, vehicle, car, items, want_date, want_part, driver_name, driver_phone, phone_ok)
           VALUES ($1,$2,$3,$4::jsonb,$5::jsonb,$6,$7,$8,$9,$10) RETURNING *""",
        m["id"], dev["device_id"], str(body.get("vehicle") or "")[:64], json.dumps(car, ensure_ascii=False),
        json.dumps(items, ensure_ascii=False), want_date, want_part, name, phone, phone_ok,
    )
    await send_new_booking(c, m, b)
    return booking_view(b, m)


async def my_bookings(c, device_id: str, vehicle: str | None) -> list[dict]:
    rows = await c.fetch(
        """SELECT b.*, m.id AS mid FROM bookings b JOIN masters m ON m.id=b.master_id
           WHERE b.device_id=$1 AND ($2::text IS NULL OR b.vehicle=$2) ORDER BY b.id DESC LIMIT 20""",
        device_id, vehicle,
    )
    out = []
    for b in rows:
        m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
        out.append(booking_view(b, m))
    return out


async def _own(c, bid: int, device_id: str):
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND device_id=$2", bid, device_id)
    if b is None:
        raise MasterError(404, "Запись не найдена")
    return b


async def booking_get(c, bid: int, device_id: str) -> dict:
    b = await _own(c, bid, device_id)
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
    v = booking_view(b, m)
    v["extras"] = [{"id": e["id"], "text": e["text"], "price": float(e["price"]) if e["price"] is not None else None, "state": e["state"]}
                   for e in await c.fetch("SELECT * FROM booking_extras WHERE booking_id=$1 ORDER BY id", bid)]
    return v


async def driver_accept(c, bid: int, device_id: str | None = None, b=None) -> dict:
    b = b or await _own(c, bid, device_id)
    if b["state"] != "proposed":
        raise MasterError(400, "Предложение уже неактуально")
    await c.execute("UPDATE bookings SET state='confirmed', updated_at=now() WHERE id=$1", b["id"])
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
    await _to_master(m, f"✅ Водитель согласен: <b>{day_title(b['date'])}, {part_title(b['part'], m, b['date'])}</b>\n{html.escape(car_line(b))}")
    return await booking_get(c, b["id"], b["device_id"])


async def driver_cancel(c, bid: int, device_id: str | None = None, b=None, why: str = "отменил запись") -> dict:
    b = b or await _own(c, bid, device_id)
    if b["state"] not in ACTIVE:
        raise MasterError(400, "Запись уже закрыта")
    await c.execute("UPDATE bookings SET state='cancelled', updated_at=now() WHERE id=$1", b["id"])
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
    when = f" на {day_title(b['date'])}, {part_title(b['part'], m, b['date'])}" if b["date"] else ""
    await _to_master(m, f"❌ Водитель {why}{when}\n{html.escape(car_line(b))}" + ("\nЭто время снова свободно." if b["date"] else ""))
    return await booking_get(c, b["id"], b["device_id"])


# ======================= уведомления: настройки и телефон =======================

async def prefs(c, device_id: str) -> dict:
    row = await c.fetchrow("SELECT * FROM tg_devices WHERE device_id=$1", device_id)
    if row is None:
        return {"linked": False, "parts": True, "masters": True, "reminders": True, "phone": ""}
    return {"linked": row["chat_id"] is not None, "parts": row["notify_parts"], "masters": row["notify_masters"],
            "reminders": row["notify_reminders"], "phone": row["phone"]}


async def set_prefs(c, device_id: str, body: dict) -> dict:
    for k in ("parts", "masters", "reminders"):
        if k in body and body[k] is not None:
            await c.execute(f"UPDATE tg_devices SET notify_{k}=$2 WHERE device_id=$1", device_id, bool(body[k]))
    return await prefs(c, device_id)


async def ask_phone(c, device_id: str) -> dict:
    chat = await driver_chat(c, device_id)
    if chat is None:
        raise MasterError(400, "Сначала подключите «Копию в Telegram» в Настройках")
    await telegram.api().call(
        "sendMessage", chat_id=chat, parse_mode="HTML",
        text="📱 Нажмите кнопку ниже — Telegram передаст ваш номер. Мастер увидит его, только когда вы к нему запишетесь.",
        reply_markup={"keyboard": [[{"text": "📱 Поделиться номером", "request_contact": True}]], "resize_keyboard": True, "one_time_keyboard": True},
    )
    return {"ok": True}


def digest_html(text: str) -> str:
    """Месячная сводка: строки сохраняем (лишние пробелы внутри — нет), первую делаем жирной, до 1500 знаков."""
    lines = [" ".join(l.split()) for l in str(text or "").replace("\r", "").split("\n")][:30]
    while lines and not lines[-1]:
        lines.pop()
    out, size = [], 0
    for i, l in enumerate(lines):
        if size + len(l) > 1500:
            break
        size += len(l) + 1
        out.append(f"<b>{html.escape(l)}</b>" if i == 0 else html.escape(l))
    return "\n".join(out)


async def forward_reminder(c, device_id: str, text: str, digest: bool = False) -> dict:
    """Напоминание о ТО/документах (или месячная сводка) дублем в Telegram — текст готовит приложение. Не больше 10 в сутки."""
    body = digest_html(text) if digest else None
    text = " ".join(str(text or "").split())[:400]
    if not text:
        raise MasterError(400, "Пусто")
    row = await c.fetchrow("SELECT * FROM tg_devices WHERE device_id=$1", device_id)
    if row is None or row["chat_id"] is None or not row["notify_reminders"]:
        return {"sent": False}
    today = kyiv_now().date()
    n = row["reminders_n"] if row["reminders_day"] == today else 0
    if n >= 10:
        return {"sent": False}
    await c.execute("UPDATE tg_devices SET reminders_day=$2, reminders_n=$3 WHERE device_id=$1", device_id, today, n + 1)
    ok = await notify_driver(c, device_id, "reminders", body if body else "🔔 " + html.escape(text))
    return {"sent": ok}


# ======================= магазины → водитель =======================

async def on_shop_answer(c, rid: int) -> None:
    """Новый ответ магазина: водителю сообщение, не чаще раза в 2 минуты на запрос."""
    r = await c.fetchrow("SELECT * FROM part_requests WHERE id=$1", rid)
    if r is None or r["state"] == "hidden":
        return
    if r["notified_at"] and datetime.now(timezone.utc) - r["notified_at"] < timedelta(minutes=2):
        return
    row = await c.fetchrow(
        """SELECT count(DISTINCT shop_id) AS shops, count(*) AS offers, min(price) AS minp
           FROM part_answers WHERE request_id=$1 AND status<>'none'""", rid,
    )
    if not row["offers"]:
        return
    if await notify_driver(
        c, r["device_id"], "parts",
        f"🛒 <b>{html.escape(r['what'])}</b>\nОтветили магазинов: {row['shops']} · предложений: {row['offers']}"
        + (f" · от <b>{parts.money(row['minp'])}</b>" if row["minp"] is not None else "")
        + "\nОткройте приложение → Запчасти.",
    ):
        await c.execute("UPDATE part_requests SET notified_at=now() WHERE id=$1", rid)


HOLD = {"t": "сегодня до вечера", "m": "до завтра 14:00", "2": "на 2 дня"}


async def shop_arrived(c, shop, aid: int, code: str | None) -> str:
    a = await c.fetchrow("SELECT * FROM part_answers WHERE id=$1 AND shop_id=$2", aid, shop["id"])
    if a is None or not a["chosen"]:
        return "Не найдено"
    if code is None:
        await telegram.api().send_buttons(shop["chat_id"], "До какого отложить?", [[
            {"text": "Сегодня", "callback_data": f"ph:{aid}:t"}, {"text": "Завтра 14:00", "callback_data": f"ph:{aid}:m"},
            {"text": "2 дня", "callback_data": f"ph:{aid}:2"},
        ]])
        return ""
    hold = HOLD.get(code, HOLD["m"])
    await c.execute("UPDATE part_answers SET hold_until=$2 WHERE id=$1", aid, hold)
    r = await c.fetchrow("SELECT * FROM part_requests WHERE id=$1", a["request_id"])
    sent = await notify_driver(
        c, r["device_id"], "parts",
        f"📦 <b>Деталь пришла</b>\n{html.escape(a['note'] or r['what'])} — {html.escape(shop['name'])}\n"
        f"Отложена: <b>{hold}</b>\n{html.escape(shop['address'])} · {html.escape(shop['phone'])}",
    )
    await telegram.api().send_message(shop["chat_id"], "Водителю сообщил: деталь пришла, отложена " + hold + (" ✅" if sent else
                                      "\n(Telegram у водителя не подключён — он увидит это в приложении)"))
    return ""


# ======================= мастер: бот =======================

async def _to_master(m, text: str, buttons: list | None = None) -> None:
    try:
        if buttons:
            await telegram.api().send_buttons(m["chat_id"], text, buttons)
        else:
            await telegram.api().send_message(m["chat_id"], text)
    except Exception as e:
        log.warning("Мастеру не отправилось: %s", e)


def schedule_button() -> list:
    return [[{"text": "📅 График", "web_app": {"url": telegram.public_url() + "/mini/schedule"}}]]


def booking_text(b, m) -> str:
    e = html.escape
    want = "когда удобно мастеру"
    if b["want_date"]:
        want = day_title(b["want_date"]) + ", " + part_title(b["want_part"], m, b["want_date"])
    items = "\n".join("• " + e(x) for x in items_of(b))
    who = " · ".join(x for x in [e(b["driver_name"]), e(b["driver_phone"])] if x)
    ok = " ✓ номер подтверждён" if b["phone_ok"] else ""
    return f"🔧 <b>Новая заявка №{b['id']}</b>\n<b>{want}</b>\n{e(car_line(b))}\n\n{items}\n\n{who}{ok}"


def booking_buttons(bid: int) -> list:
    return [
        [{"text": "✅ Подтвердить", "callback_data": f"bk:c:{bid}"}, {"text": "📞 Перезвоню", "callback_data": f"bk:r:{bid}"}],
        [{"text": "🕒 Другое время", "callback_data": f"bk:p:{bid}"}, {"text": "❌ Занят", "callback_data": f"bk:x:{bid}"}],
        [{"text": "🗂 Открыть в кабинете", "web_app": {"url": telegram.public_url() + f"/mini/cabinet#b{bid}"}}],
    ]


async def send_new_booking(c, m, b) -> None:
    await _to_master(m, booking_text(b, m), booking_buttons(b["id"]))


async def day_picker(c, m, bid: int, action: str) -> None:
    av = await master_availability(c, m, days=14)
    rows, row = [], []
    for d in av:
        if d["state"] == "off":
            continue
        dd = date.fromisoformat(d["date"])
        row.append({"text": f"{WD[dd.weekday()]} {dd.day:02d}.{dd.month:02d}" + ("" if d["state"] != "full" else " ·полно"),
                    "callback_data": f"bd:{bid}:{dd.strftime('%Y%m%d')}:{action}"})
        if len(row) == 3:
            rows.append(row)
            row = []
        if sum(len(r) for r in rows) + len(row) >= 9:
            break
    if row:
        rows.append(row)
    q = "На когда записали?" if action == "c" else "Когда можете?"
    await _to_master(m, q, rows or [[{"text": "Открыть график", "web_app": {"url": telegram.public_url() + "/mini/schedule"}}]])


async def part_picker(c, m, bid: int, d: date, action: str) -> None:
    m = await with_days(c, m)
    av = availability(m, await _taken(c, m["id"], d, 1), d, 1, None if d != kyiv_now().date() else kyiv_now().hour * 60 + kyiv_now().minute)
    opts = []
    if m["mode"] == "hourly":
        opts = [(p["key"], p["key"]) for p in av[0]["parts"] if p["free"]][:8]
    else:
        sp = split_day(m, d)
        if sp:
            opts = [("am", f"Утро {fmt_hm(sp['am'][0])}–{fmt_hm(sp['am'][1])}"), ("pm", f"После обеда {fmt_hm(sp['pm'][0])}–{fmt_hm(sp['pm'][1])}")]
        else:
            opts = [("am", "Утро"), ("pm", "После обеда")]
    ds = d.strftime("%Y%m%d")
    rows = [[{"text": t, "callback_data": f"bp:{bid}:{ds}:{k.replace(':', '')}:{action}"} for k, t in opts[i:i + 2]] for i in range(0, len(opts), 2)]
    rows.append([{"text": "Своё время", "callback_data": f"bt:{bid}:{ds}:{action}"}])
    await _to_master(m, f"{day_title(d)} — во сколько?", rows)


async def set_time(c, m, bid: int, d: date, part: str, action: str) -> None:
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
    if b is None or b["state"] not in ACTIVE:
        await _to_master(m, "Заявка уже закрыта")
        return
    state = "confirmed" if action == "c" else "proposed"
    await c.execute("UPDATE bookings SET state=$2, date=$3, part=$4, updated_at=now() WHERE id=$1", bid, state, d, part)
    m = await with_days(c, m)
    when = f"{day_title(d)}, {part_title(part, m, d)}"
    if state == "confirmed":
        await _to_master(m, f"Записал: <b>{when}</b>. Водителю ушло подтверждение ✅", work_buttons(bid))
        await notify_driver(
            c, b["device_id"], "masters",
            f"✅ <b>Запись подтверждена</b>\n{html.escape(m['name'])}\n<b>{when}</b>\n{html.escape(m['address'])}\n"
            f"<i>{html.escape(', '.join(items_of(b)))}</i>",
        )
    else:
        await _to_master(m, f"Предложил водителю: <b>{when}</b>. Ответ пришлю.")
        await notify_driver(
            c, b["device_id"], "masters",
            f"🕒 <b>Мастер предложил другое время</b>\n{html.escape(m['name'])}: <b>{when}</b>",
            [[{"text": "✓ Подходит", "callback_data": f"dv:y:{bid}"}, {"text": "Не подходит", "callback_data": f"dv:n:{bid}"}]],
        )


async def master_callback(c, m, data: str, cid: str) -> None:
    api = telegram.api()
    p = data.split(":")
    if p[0] == "bk":
        act, bid = p[1], int(p[2])
        b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
        if b is None or b["state"] not in ACTIVE:
            await api.answer_callback(cid, "Заявка уже закрыта")
            return
        await api.answer_callback(cid, "")
        if act == "c":
            if b["want_date"] and b["want_part"]:
                await set_time(c, m, bid, b["want_date"], b["want_part"], "c")
            else:
                await day_picker(c, m, bid, "c")
        elif act == "r":
            await c.execute("UPDATE bookings SET state='callback', updated_at=now() WHERE id=$1", bid)
            await notify_driver(c, b["device_id"], "masters", f"📞 <b>Мастер перезвонит</b>\n{html.escape(m['name'])} хочет уточнить детали.")
            await _to_master(m, f"Позвоните: <b>{html.escape(b['driver_phone'])}</b>\nКогда поговорите — нажмите, чем закончилось:",
                             [[{"text": "✅ Договорились", "callback_data": f"bk:ok:{bid}"}, {"text": "Не договорились", "callback_data": f"bk:no:{bid}"}]])
        elif act == "ok":
            await day_picker(c, m, bid, "c")
        elif act == "p":
            await day_picker(c, m, bid, "p")
        elif act in ("x", "no"):
            await c.execute("UPDATE bookings SET state='declined', updated_at=now() WHERE id=$1", bid)
            await _to_master(m, "Отметил: занят. Водителю сообщил.")
            await notify_driver(c, b["device_id"], "masters",
                                f"❌ <b>{html.escape(m['name'])}</b> не сможет принять. Выберите другого мастера в приложении.")
    elif p[0] == "bd":
        bid, ds, action = int(p[1]), p[2], p[3]
        await api.answer_callback(cid, "")
        await part_picker(c, m, bid, datetime.strptime(ds, "%Y%m%d").date(), action)
    elif p[0] == "bp":
        bid, ds, key, action = int(p[1]), p[2], p[3], p[4]
        part = key if key in ("am", "pm") else f"{int(key[:-2])}:{key[-2:]}"
        await api.answer_callback(cid, "")
        await set_time(c, m, bid, datetime.strptime(ds, "%Y%m%d").date(), part, action)
    elif p[0] == "bt":
        bid, ds, action = int(p[1]), p[2], p[3]
        await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"],
                        json.dumps({"kind": "time", "bid": bid, "date": ds, "action": action}))
        await api.answer_callback(cid, "")
        await _to_master(m, "Напишите время, например <b>15:30</b>")


ADMIN_HELP = (
    "Запись к мастерам — управление:\n/masters — состояние и список\n"
    "/masters on · /masters pilot · /masters off\n/invite_master — ссылка для мастера"
)


async def handle_admin(c, chat_id: int, text: str) -> bool:
    api = telegram.api()
    if text.startswith("/invite_master"):
        code = secrets.token_urlsafe(9).replace("-", "x").replace("_", "y")
        await c.execute("INSERT INTO master_invites (code) VALUES ($1)", code)
        await api.send_message(chat_id, "Ссылка для мастера (одноразовая) — перешлите ему:\n"
                                        f"https://t.me/{telegram.bot_username()}?start=master_{code}")
        return True
    if text.startswith("/cabinet_menu"):
        from .cabinet import set_menu
        chats = [r["chat_id"] for r in await c.fetch("SELECT chat_id FROM masters WHERE reg_step IS NULL UNION SELECT chat_id FROM shops WHERE reg_step IS NULL")]
        for ch in chats:
            await set_menu(ch)
        await api.send_message(chat_id, f"Кнопка «Кабинет» поставлена партнёрам: {len(chats)}")
        return True
    if text.startswith("/masters"):
        arg = text.split(maxsplit=1)[1].strip().lower() if len(text.split()) > 1 else ""
        if arg in MODES:
            await c.execute("INSERT INTO app_flags (key, value) VALUES ('masters',$1) ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value", arg)
        elif arg:
            await api.send_message(chat_id, "Не понял. " + ADMIN_HELP)
            return True
        m = await mode(c)
        title = {"off": "выключено ⛔", "pilot": f"пилот · {parts.city()} 🧪", "on": "включено ✅"}[m]
        n = await c.fetchval("SELECT count(*) FROM masters WHERE active AND reg_step IS NULL")
        week = await c.fetchrow("""SELECT count(*) AS n, count(*) FILTER (WHERE state='confirmed') AS ok
                                   FROM bookings WHERE created_at > now() - interval '7 days'""")
        await api.send_message(chat_id, f"Запись к мастерам: <b>{title}</b>\nМастеров: {n} · заявок за неделю: {week['n']} · подтверждено: {week['ok']}"
                               + ("" if n else "\nМастеров пока нет — у водителей раздел не виден. /invite_master — пригласить.")
                               + "\n\n" + ADMIN_HELP)
        for x in await c.fetch("SELECT * FROM masters ORDER BY id"):
            st = "регистрация не закончена" if x["reg_step"] else ("работает" if x["active"] else "выключен")
            await api.send_buttons(chat_id, f"🔧 <b>{html.escape(x['name'] or 'без названия')}</b> · {st}\n{html.escape(x['address'])} · {html.escape(x['phone'])}",
                                   [[{"text": "Выключить" if x["active"] else "Включить", "callback_data": f"ms:{0 if x['active'] else 1}:{x['id']}"}]])
        return True
    return False


REG = {
    "name": "Подключаем мастера к АвтоЖурналу 👋\n\nКак вас подписать для водителей? Например: <b>Сергей · СТО «Мотор»</b>",
    "specs": "Что делаете? Отметьте и нажмите «Готово»:",
    "place": "Где вы? Отправьте <b>геолокацию</b> (скрепка → Геопозиция) или напишите адрес.",
    "address": "Место есть. Теперь адрес текстом (улица, дом) — его покажем водителю:",
    "phone": "Телефон для водителей (например +380 67 123 45 67):",
    "mode": "Как принимать записи?",
}
DONE = (
    "Готово ✅ Вы подключены.\n\nОбычная неделя сейчас: пн–пт 9:00–18:00, обед 13–14.\n"
    "Поменять — кнопка <b>📅 График</b> или сообщением:\n<b>пн-чт 10-18</b> · <b>обед 13-14</b> · <b>без обеда</b> — обычная неделя\n"
    "<b>завтра 11-16</b> · <b>вт выходной</b> · <b>сегодня до 12</b> · <b>следующая неделя как эта</b> — конкретные дни\n\n"
    "Заявки водителей будут приходить сюда. На день — /today (там же «Задерживаюсь», «Закончил»). Пауза — /pause."
)
DEFAULT_WEEK = {str(i): {"on": i <= 5, "from": "9:00", "to": "18:00", "lunch": True} for i in range(1, 8)}


def specs_buttons(sel: list[str]) -> list:
    keys = list(SPECS)
    rows = [[{"text": ("✓ " if k in sel else "") + SPECS[k], "callback_data": f"mt:sp:{k}"} for k in keys[i:i + 2]] for i in range(0, len(keys), 2)]
    rows.append([{"text": "Готово →", "callback_data": "mt:spd"}])
    return rows


MODE_BUTTONS = [[{"text": "Только заявки", "callback_data": "mt:mode:requests"}],
                [{"text": "По дням (утро / после обеда)", "callback_data": "mt:mode:days"}],
                [{"text": "Почасово", "callback_data": "mt:mode:hourly"}]]


_CB_MSG: contextvars.ContextVar = contextvars.ContextVar("cb_msg", default=None)


async def _redraw(chat_id: int, text: str, buttons: list) -> None:
    """Переключатели (✓) — правим то же сообщение, а не шлём новое."""
    api = telegram.api()
    mid = _CB_MSG.get()
    if mid:
        try:
            await api.edit_text(chat_id, mid, text, buttons)
            return
        except Exception as e:
            log.info("Не удалось обновить сообщение: %s", e)
    await api.send_buttons(chat_id, text, buttons)


async def _start_master(c, chat_id: int, code: str) -> None:
    api = telegram.api()
    m = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1", chat_id)
    if m and m["reg_step"] is None:
        await api.send_message(chat_id, "Этот чат уже подключён как мастер «" + html.escape(m["name"]) + "».")
        return
    ok = await c.fetchval("UPDATE master_invites SET used_by=$1 WHERE code=$2 AND used_by IS NULL RETURNING code", chat_id, code)
    if not ok and not m:
        await api.send_message(chat_id, "Ссылка уже использована или неверная. Попросите новую у АвтоЖурнала.")
        return
    await c.execute(
        """INSERT INTO masters (chat_id, reg_step, city, week, lunch_from, lunch_to) VALUES ($1,'name',$2,$3::jsonb,'13:00','14:00')
           ON CONFLICT (chat_id) DO UPDATE SET reg_step='name'""",
        chat_id, parts.city(), json.dumps(DEFAULT_WEEK),
    )
    await api.send_message(chat_id, REG["name"])


async def _registration(c, m, msg: dict) -> None:
    api = telegram.api()
    chat_id = m["chat_id"]
    text = " ".join((msg.get("text") or "").split())
    step = m["reg_step"]
    try:
        if step == "name":
            if len(text) < 2:
                await api.send_message(chat_id, REG["name"])
                return
            edits.check_text("Название", text)
            await c.execute("UPDATE masters SET name=$2, reg_step='specs' WHERE id=$1", m["id"], text[:60])
            await api.send_buttons(chat_id, REG["specs"], specs_buttons([]))
        elif step == "specs":
            await api.send_buttons(chat_id, REG["specs"], specs_buttons(list(m["specs"] or [])))
        elif step in ("place", "address"):
            loc = msg.get("location")
            if loc and step == "place":
                await c.execute("UPDATE masters SET lat=$2, lon=$3, reg_step='address' WHERE id=$1", m["id"], loc["latitude"], loc["longitude"])
                await api.send_message(chat_id, REG["address"])
                return
            if len(text) < 4:
                await api.send_message(chat_id, REG[step])
                return
            edits.check_text("Адрес", text)
            await c.execute("UPDATE masters SET address=$2, reg_step='phone' WHERE id=$1", m["id"], text[:120])
            await api.send_message(chat_id, REG["phone"])
        elif step == "phone":
            phone = (msg.get("contact") or {}).get("phone_number") or text
            edits.check_phone(phone)
            await c.execute("UPDATE masters SET phone=$2, reg_step='mode' WHERE id=$1", m["id"], phone[:32])
            await api.send_buttons(chat_id, REG["mode"], MODE_BUTTONS)
        elif step == "mode":
            await api.send_buttons(chat_id, REG["mode"], MODE_BUTTONS)
    except edits.EditError as e:
        await api.send_message(chat_id, e.message)


async def _reg_callback(c, m, data: str, cid: str) -> None:
    api = telegram.api()
    if data.startswith("mt:sp:") and m["reg_step"] == "specs":
        k = data.split(":")[2]
        sel = list(m["specs"] or [])
        sel = [x for x in sel if x != k] if k in sel else sel + [k]
        await c.execute("UPDATE masters SET specs=$2 WHERE id=$1", m["id"], sel)
        await api.answer_callback(cid, "")
        await _redraw(m["chat_id"], "Что делаете? Отметьте и нажмите «Готово».\nОтмечено: " + (", ".join(SPECS[x] for x in sel) or "ничего"), specs_buttons(sel))
    elif data == "mt:spd" and m["reg_step"] == "specs":
        if not m["specs"]:
            await api.answer_callback(cid, "Отметьте хотя бы одно")
            return
        await c.execute("UPDATE masters SET reg_step='place' WHERE id=$1", m["id"])
        await api.answer_callback(cid, "")
        await api.send_message(m["chat_id"], REG["place"])
    elif data.startswith("mt:mode:"):
        md = data.split(":")[2]
        if md not in RECEIVE:
            return
        first = m["reg_step"] == "mode"
        await c.execute("UPDATE masters SET mode=$2, reg_step=NULL WHERE id=$1", m["id"], md)
        await api.answer_callback(cid, "Готово")
        if first:
            await api.send_buttons(m["chat_id"], DONE, schedule_button())
            from .cabinet import set_menu
            await set_menu(m["chat_id"])
            if edits.admin_chat() and edits.admin_chat() != m["chat_id"]:
                x = await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"])
                await api.send_message(edits.admin_chat(), f"🔧 Подключился мастер: <b>{html.escape(x['name'])}</b>\n{html.escape(x['address'])} · "
                                       + ", ".join(SPECS.get(s, s) for s in x["specs"]))


async def _master_text(c, m, msg: dict, also_shop: bool = False) -> bool:
    api = telegram.api()
    text = (msg.get("text") or "").strip()
    st = m["await_state"]
    st = st if isinstance(st, dict) else (json.loads(st) if st else None)
    if st and st.get("kind") not in (None, "time", "wk", "extra_photo") or (st and st.get("kind") == "extra_photo" and msg.get("photo")):
        if await build2_text(c, m, st, text, msg):
            return True
    if st and st.get("kind") == "time":
        t = hm(text.replace(".", ":"))
        if t is None:
            await api.send_message(m["chat_id"], "Напишите время так: <b>15:30</b>")
            return True
        await c.execute("UPDATE masters SET await_state=NULL WHERE id=$1", m["id"])
        await set_time(c, m, int(st["bid"]), datetime.strptime(st["date"], "%Y%m%d").date(), fmt_hm(t), st["action"])
        return True
    low = text.lower()
    if low.startswith("/pause"):
        await c.execute("UPDATE masters SET active=false WHERE id=$1", m["id"])
        await api.send_message(m["chat_id"], "Пауза: водители вас не видят. Вернуть — /resume")
        return True
    if low.startswith("/resume"):
        await c.execute("UPDATE masters SET active=true WHERE id=$1", m["id"])
        await api.send_message(m["chat_id"], "Снова принимаю заявки ✅")
        return True
    if low.startswith(("/schedule", "/grafik", "график")):
        await api.send_buttons(m["chat_id"], "Обычная неделя:\n" + week_summary(m), schedule_button())
        return True
    if low.startswith("/today") or low == "сегодня":
        await send_day(c, m, kyiv_now().date())
        return True
    if await build2_text(c, m, None, text, msg):
        return True
    # строки графика: «пн-чт 10-18», «обед 13-14» — можно несколько строк сразу
    changes = [parse_week_text(line) for line in re.split(r"[\n;,]+", text) if line.strip()]
    if changes and all(changes):
        week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
        lf, lt = m["lunch_from"], m["lunch_to"]
        for ch in changes:
            if "lunch" in ch:
                lf, lt = (ch["lunch"] if ch["lunch"] else (None, None))
                continue
            for d in ch["days"]:
                w = dict(week.get(str(d)) or {"lunch": True})
                if ch.get("off"):
                    w["on"] = False
                else:
                    w.update({"on": True, "from": ch["from"], "to": ch["to"]})
                week[str(d)] = w
        await c.execute("UPDATE masters SET week=$2::jsonb, lunch_from=$3, lunch_to=$4 WHERE id=$1", m["id"], json.dumps(week), lf, lt)
        m2 = await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"])
        await api.send_buttons(m["chat_id"], "Записал ✅ Обычная неделя:\n" + week_summary(m2), schedule_button())
        return True
    if also_shop:
        return False
    await api.send_buttons(
        m["chat_id"],
        "Заявки водителей приходят сюда сами.\nГрафик — кнопка ниже или сообщением: <b>пн-чт 10-18</b>, <b>обед 13-14</b>, "
        "<b>завтра 11-16</b>, <b>вт выходной</b>, <b>сегодня до 12</b>, <b>следующая неделя как эта</b>.\n"
        "Записи на сегодня, «задерживаюсь», «закончил» — /today · пауза — /pause",
        schedule_button(),
    )
    return True


async def handle_update(c, upd: dict) -> bool:
    msg = upd.get("message") or {}
    chat = msg.get("chat") or {}
    chat_id = chat.get("id")
    if chat_id is None or chat.get("type") != "private":
        return False
    text = (msg.get("text") or "").strip()
    if is_admin(chat_id) and await handle_admin(c, chat_id, text):
        return True
    if text.startswith("/start master_"):
        if await mode(c) == "off":
            await telegram.api().send_message(chat_id, parts.PAUSED)
            return True
        await _start_master(c, chat_id, text.split("master_", 1)[1].strip())
        return True
    # номер водителя (кнопка «Поделиться номером»)
    contact = msg.get("contact")
    if contact and (contact.get("user_id") in (None, chat_id)):
        n = await c.execute("UPDATE tg_devices SET phone=$2 WHERE chat_id=$1", chat_id, contact.get("phone_number", "")[:32])
        if not n.endswith(" 0"):
            await telegram.api().call("sendMessage", chat_id=chat_id, text="Номер подтверждён ✅ Мастер увидит его, только когда вы к нему запишетесь.",
                                      reply_markup={"remove_keyboard": True})
            m0 = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1", chat_id)
            if m0 is None or m0["reg_step"] != "phone":
                return True
    m = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1", chat_id)
    if m is None:
        return False
    if await mode(c) == "off":
        # мастера на паузе: если этот чат ещё и магазин, а магазины включены — отдаём магазину
        if await c.fetchval("SELECT 1 FROM shops WHERE chat_id=$1", chat_id) and await parts.mode(c) != "off":
            return False
        if text.startswith("/") and not text.startswith(("/pause", "/resume", "/schedule", "/today", "/grafik")):
            return False
        await telegram.api().send_message(chat_id, parts.PAUSED)
        return True
    if m["reg_step"]:
        await _registration(c, m, msg)
        return True
    if text.startswith("/") and not text.startswith(("/pause", "/resume", "/schedule", "/today", "/grafik")):
        return False
    # один чат может быть и мастером, и магазином: магазину отдаём прайсы, ответы с ценой и всё, что мастер не понял
    shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1 AND reg_step IS NULL", chat_id)
    if shop is not None:
        st = m["await_state"]
        st = st if isinstance(st, dict) else (json.loads(st) if st else None)
        if msg.get("document") or (not st and shop["await_request"]):
            return False
        if text.lower().startswith(("/pause", "/resume")):
            on = text.lower().startswith("/resume")
            await c.execute("UPDATE masters SET active=$2 WHERE id=$1", m["id"], on)
            await c.execute("UPDATE shops SET active=$2 WHERE id=$1", shop["id"], on)
            await telegram.api().send_message(chat_id, "Снова принимаю заявки и запросы ✅" if on else
                                              "Пауза: не присылаю ни заявки к мастеру, ни запросы запчастей. Вернуть — /resume")
            return True
    return await _master_text(c, m, msg, shop is not None)


async def handle_callback(c, cq: dict) -> bool:
    data = cq.get("data") or ""
    if not re.match(r"^(bk|bd|bp|bt|mt|ms|dv|dr|pr|ph|dl|fin|aw|cl|ex|exa|dn|dly|wk|mvd|sch)(:|$)", data):
        return False
    api = telegram.api()
    cid = cq.get("id", "")
    who = (cq.get("from") or {}).get("id")
    _CB_MSG.set((cq.get("message") or {}).get("message_id"))
    if data.startswith("ms:"):
        if not is_admin(who):
            await api.answer_callback(cid, "Только для владельца")
            return True
        _, on, mid = data.split(":")
        await c.execute("UPDATE masters SET active=$2 WHERE id=$1", int(mid), on == "1")
        await api.answer_callback(cid, "Включён" if on == "1" else "Выключен")
        return True
    if await (parts.mode(c) if data.split(":")[0] in ("pr", "ph") else mode(c)) == "off":
        await api.answer_callback(cid, "Сервис на паузе")
        return True
    if data.startswith(("pr:", "ph:")):
        shop = await c.fetchrow("SELECT * FROM shops WHERE chat_id=$1 AND reg_step IS NULL", who)
        if shop is None:
            await api.answer_callback(cid, "Магазин не подключён")
            return True
        p = data.split(":")
        err = await shop_arrived(c, shop, int(p[1]), p[2] if p[0] == "ph" else None)
        await api.answer_callback(cid, err)
        return True
    if data.startswith(("exa:", "dly:")):
        _, act, xid = data.split(":")
        dev = await c.fetchval("SELECT device_id FROM tg_devices WHERE chat_id=$1", who)
        try:
            if data.startswith("exa:"):
                await answer_extra(c, int(xid), dev or "", act)
                await api.answer_callback(cid, {"y": "Передал: делайте", "l": "Сохранил в План", "c": "Передал мастеру"}[act])
            else:
                b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1", int(xid))
                if b is None or b["device_id"] != dev:
                    raise MasterError(404, "Запись не найдена")
                await c.execute("UPDATE bookings SET driver_reply='yes' WHERE id=$1", b["id"])
                mm = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
                await _to_master(mm, f"✓ {html.escape(car_line(b))} — согласен на новое время ({part_title(b['part'], await with_days(c, mm), b['date'])})")
                await api.answer_callback(cid, "Передал мастеру 👍")
        except MasterError as e:
            await api.answer_callback(cid, e.message)
        return True
    if data.startswith(("dv:", "dr:")):
        # ответы водителя в Telegram: принять предложение / «Будете?»
        _, act, bid = data.split(":")
        dev = await c.fetchval("SELECT device_id FROM tg_devices WHERE chat_id=$1", who)
        b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1", int(bid))
        if b is None or dev is None or b["device_id"] != dev:
            await api.answer_callback(cid, "Запись не найдена")
            return True
        try:
            if data.startswith("dv:"):
                if act == "y":
                    await driver_accept(c, b["id"], b=b)
                    await api.answer_callback(cid, "Записали ✅")
                else:
                    await driver_cancel(c, b["id"], b=b, why="не может в предложенное время")
                    await api.answer_callback(cid, "Передал мастеру")
            else:
                if act == "y":
                    await c.execute("UPDATE bookings SET driver_reply='yes' WHERE id=$1", b["id"])
                    await api.answer_callback(cid, "Отлично, мастер видит 👍")
                elif act == "m":
                    await driver_cancel(c, b["id"], b=b, why="просит перенести")
                    await api.answer_callback(cid, "")
                    await api.send_message(who, "Выберите новое время в приложении: Записаться к мастеру → мастер.")
                else:
                    await driver_cancel(c, b["id"], b=b)
                    await api.answer_callback(cid, "Отменено")
        except MasterError as e:
            await api.answer_callback(cid, e.message)
        return True
    m = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1", who)
    if m is None:
        await api.answer_callback(cid, "Мастер не подключён")
        return True
    if data.startswith("mt:"):
        await _reg_callback(c, m, data, cid)
        return True
    if data.startswith("wk:"):
        await wk_callback(c, m, data, cid)
        return True
    if data.startswith("mvd:"):
        d = datetime.strptime(data.split(":")[1], "%Y%m%d").date()
        rows = await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND date=$2 AND state IN ('confirmed','proposed')", m["id"], d)
        await move_bookings(c, m, rows, f"не сможет принять {day_title(d)}")
        await api.answer_callback(cid, f"Предупредил: {len(rows)}")
        return True
    if await build2_callback(c, m, data, cid):
        return True
    await master_callback(c, m, data, cid)
    return True


# ======================= расписание: утро мастера, «Будете?» водителю =======================

async def day_summary(c, m, d: date) -> str:
    m = await with_days(c, m)
    rows = await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND date=$2 AND state='confirmed' ORDER BY part", m["id"], d)
    w = week_day(m, d)
    head = f"☀️ <b>{day_title(d).capitalize()}</b>" + (f" · {fmt_hm(w['from'])}–{fmt_hm(w['to'])}" if w else " · выходной")
    if not rows:
        return head + "\nЗаписей нет."
    lines = []
    for b in rows:
        ok = "✓ подтвердил «Буду»" if b["driver_reply"] == "yes" else "⏳ ещё не ответил на напоминание"
        lines.append(f"<b>{part_title(b['part'], m, d)}</b> {html.escape(car_line(b))}\n· {html.escape(', '.join(items_of(b)))}\n<i>{ok}</i>")
    return head + f" — {len(rows)} " + ("запись" if len(rows) == 1 else "записи" if len(rows) < 5 else "записей") + "\n\n" + "\n".join(lines)


async def send_day(c, m, d: date) -> None:
    """Список на день + кнопки «Задерживаюсь / Закончил / Уехал», у каждой записи — «Нашли ещё / Готово»."""
    await _to_master(m, await day_summary(c, m, d), DAY_BUTTONS if d == kyiv_now().date() else None)
    mm = await with_days(c, m)
    for b in await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND date=$2 AND state='confirmed' ORDER BY part", m["id"], d):
        await _to_master(m, f"<b>{part_title(b['part'], mm, d)}</b> · {html.escape(car_line(b))}", work_buttons(b["id"]))


async def tick(c) -> None:
    if await mode(c) == "off":
        return  # мастера на паузе — ни сводок, ни напоминаний
    now = kyiv_now()
    today = now.date()
    if now.hour * 60 + now.minute >= 7 * 60 + 30:
        for m in await c.fetch(
            """UPDATE masters SET last_morning=$1 WHERE active AND reg_step IS NULL AND (last_morning IS NULL OR last_morning < $1)
               AND EXISTS (SELECT 1 FROM bookings b WHERE b.master_id=masters.id AND b.date=$1 AND b.state='confirmed') RETURNING *""", today,
        ):
            await send_day(c, m, today)
    if now.hour >= 18:
        tomorrow = today + timedelta(days=1)
        for b in await c.fetch(
            """UPDATE bookings SET reminded=true FROM masters m WHERE m.id=bookings.master_id AND m.remind
               AND bookings.date=$1 AND bookings.state='confirmed' AND NOT bookings.reminded RETURNING bookings.*""", tomorrow,
        ):
            m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", b["master_id"])
            await notify_driver(
                c, b["device_id"], "masters",
                f"🔔 <b>Напоминание: завтра, {part_title(b['part'], m, b['date'])}</b>\n{html.escape(m['name'])}\n{html.escape(m['address'])}\nБудете?",
                [[{"text": "👍 Буду", "callback_data": f"dr:y:{b['id']}"}, {"text": "Перенести", "callback_data": f"dr:m:{b['id']}"},
                  {"text": "Отменить", "callback_data": f"dr:n:{b['id']}"}]],
            )


async def loop(pool) -> None:
    while True:
        try:
            async with pool.acquire() as c:
                await tick(c)
        except Exception as e:
            log.warning("masters tick: %s", e)
        try:
            from . import ops
            from .main import VERSION
            async with pool.acquire() as c:
                await ops.tick(c, VERSION)
        except Exception as e:
            log.warning("ops tick: %s", e)
        await asyncio.sleep(600)


# ======================= мини-приложение: график =======================

def check_init_data(init: str) -> int | None:
    """Проверка подписи Telegram WebApp. Возвращает id пользователя или None."""
    tok = telegram.token()
    if not init or not tok:
        return None
    pairs = dict(parse_qsl(init, keep_blank_values=True))
    got = pairs.pop("hash", "")
    check = "\n".join(f"{k}={v}" for k, v in sorted(pairs.items()))
    key = hmac.new(b"WebAppData", tok.encode(), hashlib.sha256).digest()
    want = hmac.new(key, check.encode(), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(want, got):
        return None
    try:
        if int(pairs.get("auth_date", "0")) < datetime.now(timezone.utc).timestamp() - 86400:
            return None
        return int(json.loads(pairs.get("user", "{}")).get("id"))
    except Exception:
        return None


async def mini_master(c, init: str):
    uid = check_init_data(init)
    if uid is None:
        raise MasterError(401, "Откройте график из Telegram")
    m = await c.fetchrow("SELECT * FROM masters WHERE chat_id=$1 AND reg_step IS NULL", uid)
    if m is None:
        raise MasterError(404, "Вы не подключены как мастер")
    return m


def mini_state(m) -> dict:
    week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
    return {"name": m["name"], "mode": m["mode"], "horizon": m["horizon"], "per_day": m["per_day"], "remind": m["remind"],
            "week": {str(i): week.get(str(i)) or {"on": False, "from": "9:00", "to": "18:00", "lunch": True} for i in range(1, 8)},
            "lunch_from": m["lunch_from"], "lunch_to": m["lunch_to"]}


async def mini_save(c, m, body: dict) -> dict:
    md = body.get("mode") if body.get("mode") in RECEIVE else m["mode"]
    horizon = min(14, max(1, int(body.get("horizon") or m["horizon"])))
    per_day = min(30, max(1, int(body.get("per_day") or m["per_day"])))
    remind = bool(body.get("remind", m["remind"]))
    week = {}
    for i in range(1, 8):
        w = (body.get("week") or {}).get(str(i)) or {}
        fr, to = w.get("from") or "9:00", w.get("to") or "18:00"
        if hm(fr) is None or hm(to) is None or hm(to) <= hm(fr):
            raise MasterError(400, f"{WD[i - 1]}: проверьте часы")
        week[str(i)] = {"on": bool(w.get("on")), "from": fmt_hm(hm(fr)), "to": fmt_hm(hm(to)), "lunch": bool(w.get("lunch", True))}
    lf, lt = body.get("lunch_from"), body.get("lunch_to")
    if lf and lt:
        if hm(lf) is None or hm(lt) is None or hm(lt) <= hm(lf):
            raise MasterError(400, "Проверьте время обеда")
        lf, lt = fmt_hm(hm(lf)), fmt_hm(hm(lt))
    else:
        lf = lt = None
    await c.execute(
        "UPDATE masters SET mode=$2, horizon=$3, per_day=$4, remind=$5, week=$6::jsonb, lunch_from=$7, lunch_to=$8 WHERE id=$1",
        m["id"], md, horizon, per_day, remind, json.dumps(week), lf, lt,
    )
    return mini_state(await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"]))


MINI_HTML = """<!doctype html><html lang="ru"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>График</title><script src="https://telegram.org/js/telegram-web-app.js"></script>
<style>
body{margin:0;font:15px/1.4 -apple-system,Roboto,sans-serif;background:var(--tg-theme-secondary-bg-color,#F5F8FC);color:var(--tg-theme-text-color,#14213D)}
.box{background:var(--tg-theme-bg-color,#fff);border-radius:14px;padding:12px;margin:10px}
h3{margin:0 0 8px;font-size:16px}.mut{color:var(--tg-theme-hint-color,#526071);font-size:13px}
.seg{display:flex;background:rgba(127,127,127,.15);border-radius:11px;padding:3px;gap:3px}
.seg button{flex:1;border:0;background:none;padding:8px 0;border-radius:9px;font-weight:700;color:inherit;font-size:13px}
.seg button.on{background:var(--tg-theme-bg-color,#fff);color:var(--tg-theme-button-color,#1565C0);box-shadow:0 1px 2px #0002}
.row{display:flex;align-items:center;gap:8px;padding:7px 0;border-bottom:1px solid rgba(127,127,127,.15)}
.row b{width:28px}input[type=time]{font:inherit;border:1px solid rgba(127,127,127,.4);border-radius:8px;padding:4px 6px;background:none;color:inherit;width:86px}
.sw{margin-left:auto;width:22px;height:22px}.btn{display:block;width:calc(100% - 20px);margin:10px;border:0;border-radius:22px;padding:13px;font-weight:700;font-size:15px;
background:var(--tg-theme-button-color,#1565C0);color:var(--tg-theme-button-text-color,#fff)}
.lnk{border:1.5px solid rgba(127,127,127,.4);background:none;color:var(--tg-theme-link-color,#1565C0);border-radius:10px;padding:7px;font-weight:700;width:100%;margin-top:8px}
.num{display:flex;align-items:center;gap:10px}.num button{width:34px;height:30px;border-radius:8px;border:1px solid rgba(127,127,127,.4);background:none;color:inherit;font-size:18px}
.l{font-size:12px}#msg{text-align:center;margin:8px}
</style></head><body>
<div class="box"><h3>Как принимать записи</h3><div class="seg" id="mode"></div><div class="mut" id="modeHint" style="margin-top:6px"></div></div>
<div class="box"><h3>Открыто вперёд на</h3><div class="seg" id="hor"></div></div>
<div class="box"><div class="num"><h3 style="flex:1;margin:0">Машин в день</h3><button id="pm">−</button><b id="pd"></b><button id="pp">+</button></div></div>
<div class="box"><h3>Обычная неделя</h3><div class="mut">включите рабочие дни и поставьте часы</div><div id="week"></div>
<button class="lnk" id="copy">⧉ Как в понедельник — для всех рабочих дней</button></div>
<div class="box"><div class="row" style="border:0"><b style="width:auto">🍽 Обед</b><input type="checkbox" class="sw" id="lunchOn"></div>
<div id="lunchT" class="row" style="border:0"><input type="time" id="lf"> — <input type="time" id="lt"><span class="mut">для всех рабочих дней</span></div></div>
<div class="box"><div class="row" style="border:0"><div><b style="width:auto">Напоминать водителям накануне</b><div class="mut">«Будете?» — Буду / Перенести / Отменить</div></div><input type="checkbox" class="sw" id="rem"></div></div>
<button class="btn" id="save">Сохранить</button><div id="msg" class="mut"></div>
<script>
const tg=window.Telegram&&Telegram.WebApp;tg&&tg.ready();tg&&tg.expand();
const H={"X-Tg-Init":tg?tg.initData:""};let S=null;const WD=["Пн","Вт","Ср","Чт","Пт","Сб","Вс"];
const MODES=[["requests","Заявки","Водитель просто пишет, вы сами предлагаете время."],["days","По дням","Водитель выбирает день и «утро / после обеда». Точное время скажете сами."],["hourly","Почасово","Водитель выбирает час из свободных."]];
const HOR=[[1,"1 день"],[3,"3 дня"],[7,"Неделю"],[14,"2 недели"]];
function pad(t){if(!t)return"";const[a,b]=t.split(":");return(a.length<2?"0"+a:a)+":"+(b||"00")}
function seg(el,opts,val,cb){el.innerHTML="";opts.forEach(o=>{const b=document.createElement("button");b.textContent=o[1];if(o[0]===val)b.className="on";b.onclick=()=>cb(o[0]);el.appendChild(b)})}
function draw(){seg(mode,MODES,S.mode,v=>{S.mode=v;draw()});modeHint.textContent=MODES.find(m=>m[0]===S.mode)[2];
seg(hor,HOR,S.horizon,v=>{S.horizon=v;draw()});pd.textContent=S.per_day;
week.innerHTML="";for(let i=1;i<=7;i++){const w=S.week[i];const r=document.createElement("div");r.className="row";
r.innerHTML=`<b>${WD[i-1]}</b>`+(w.on?`<input type=time value="${pad(w.from)}" data-f=${i}> — <input type=time value="${pad(w.to)}" data-t=${i}>`+(S.lunch_from?`<label class=l><input type=checkbox ${w.lunch?"checked":""} data-l=${i}>обед</label>`:""):`<span class=mut>выходной</span>`)+`<input type=checkbox class=sw ${w.on?"checked":""} data-o=${i}>`;week.appendChild(r)}
week.querySelectorAll("[data-f]").forEach(e=>e.onchange=()=>S.week[e.dataset.f].from=e.value);
week.querySelectorAll("[data-t]").forEach(e=>e.onchange=()=>S.week[e.dataset.t].to=e.value);
week.querySelectorAll("[data-l]").forEach(e=>e.onchange=()=>S.week[e.dataset.l].lunch=e.checked);
week.querySelectorAll("[data-o]").forEach(e=>e.onchange=()=>{S.week[e.dataset.o].on=e.checked;draw()});
lunchOn.checked=!!S.lunch_from;lunchT.style.display=S.lunch_from?"flex":"none";lf.value=pad(S.lunch_from||"13:00");lt.value=pad(S.lunch_to||"14:00");rem.checked=S.remind}
pm.onclick=()=>{S.per_day=Math.max(1,S.per_day-1);draw()};pp.onclick=()=>{S.per_day=Math.min(30,S.per_day+1);draw()};
copy.onclick=()=>{const m=S.week[1];for(let i=2;i<=7;i++)if(S.week[i].on){S.week[i].from=m.from;S.week[i].to=m.to;S.week[i].lunch=m.lunch}draw()};
lunchOn.onchange=()=>{if(lunchOn.checked){S.lunch_from=lf.value||"13:00";S.lunch_to=lt.value||"14:00"}else{S.lunch_from=null;S.lunch_to=null}draw()};
lf.onchange=()=>S.lunch_from=lf.value;lt.onchange=()=>S.lunch_to=lt.value;rem.onchange=()=>S.remind=rem.checked;
save.onclick=async()=>{msg.textContent="Сохраняю…";const r=await fetch("/v1/master/schedule",{method:"POST",headers:{...H,"Content-Type":"application/json"},body:JSON.stringify(S)});
const j=await r.json();if(r.ok){S=j;draw();msg.textContent="Сохранено ✅";tg&&tg.HapticFeedback&&tg.HapticFeedback.notificationOccurred("success")}else msg.textContent=j.detail||"Ошибка"};
fetch("/v1/master/schedule",{headers:H}).then(async r=>{const j=await r.json();if(!r.ok){document.body.innerHTML='<div class=box>'+(j.detail||"Ошибка")+'</div>';return}S=j;draw()});
</script></body></html>"""


# ======================= сборка 2: даты, задержки, «закончил / уехал», доп. работа, «сделано» =======================

def work_buttons(bid: int) -> list:
    return [[{"text": "➕ Нашли ещё работу", "callback_data": f"ex:new:{bid}"}, {"text": "🏁 Готово", "callback_data": f"dn:s:{bid}"}],
            [{"text": "🗂 В кабинете", "web_app": {"url": telegram.public_url() + f"/mini/cabinet#b{bid}"}}]]


DAY_BUTTONS = [[{"text": "⏱ Задерживаюсь", "callback_data": "dl:menu"}, {"text": "🏁 Закончил на сегодня", "callback_data": "fin:ask"}],
               [{"text": "🚗 Уехал до…", "callback_data": "aw:ask"}, {"text": "📅 График", "callback_data": "sch:open"}]]

_REL = {"сегодня": 0, "завтра": 1, "послезавтра": 2}


def parse_minutes(text: str) -> int | None:
    """«40», «40 мин», «1.5 ч», «1:30», «полчаса», «час» → минуты."""
    t = text.lower().replace(",", ".").strip()
    if t in ("полчаса", "пол часа"):
        return 30
    if t in ("час", "1 час"):
        return 60
    m = re.match(r"^(\d{1,2}):(\d{2})$", t)
    if m:
        return int(m.group(1)) * 60 + int(m.group(2))
    m = re.match(r"^(\d+(?:\.\d+)?)\s*(ч|час|часа|часов|h)\b", t)
    if m:
        return int(round(float(m.group(1)) * 60))
    m = re.match(r"^(\d{1,3})\s*(м|мин|минут|минуты)?\.?$", t)
    if m:
        return int(m.group(1))
    return None


def parse_day_text(text: str, today: date) -> dict | None:
    """Конкретная дата: «завтра 11-16», «сегодня до 12», «22 с 6 до 12», «22.12 выходной», «вт выходной» (спросим: только эту дату или каждую).
    Возвращает {"date", "kind": "hours"/"off"/"until", ...} или {"weekday": n, ...} или {"copy_week": True}."""
    t = " ".join(text.lower().replace("—", "-").replace("–", "-").split())
    if re.match(r"^(следующая|следующую) неделя? ?(как|так же как) (эта|эту|текущая)$", t) or t in ("следующая неделя как эта", "неделя как эта"):
        return {"copy_week": True}
    m = re.match(r"^(сегодня|завтра|послезавтра|(\d{1,2})(?:\.(\d{1,2}))?|пн|вт|ср|чт|пт|сб|вс)\s+(.+)$", t)
    if not m:
        return None
    head, rest = m.group(1), m.group(4).strip()
    out: dict = {}
    if head in _REL:
        out["date"] = today + timedelta(days=_REL[head])
    elif head in _WDN:
        out["weekday"] = _WDN[head]
        ahead = (_WDN[head] - today.isoweekday()) % 7
        out["date"] = today + timedelta(days=ahead)
    else:
        day, mon = int(m.group(2)), int(m.group(3) or 0)
        try:
            if mon:
                d = date(today.year, mon, day)
                if d < today - timedelta(days=30):
                    d = date(today.year + 1, mon, day)
            else:
                d = date(today.year, today.month, day)
                if d < today:
                    d = date(today.year + (today.month == 12), today.month % 12 + 1, day)
        except ValueError:
            return None
        out["date"] = d
    if rest in ("выходной", "не работаю", "нет", "отдыхаю"):
        out["kind"] = "off"
        return out
    mm = re.match(rf"^до\s+{_TIME}$", rest)
    if mm:
        out.update({"kind": "until", "to": _t(mm.group(1), mm.group(2))})
        return out
    mm = re.match(rf"^(?:с\s+)?{_TIME}\s*(?:-|до)\s*{_TIME}$", rest)
    if mm:
        fr, to = _t(mm.group(1), mm.group(2)), _t(mm.group(3), mm.group(4))
        if hm(to) is None or hm(fr) is None or hm(to) <= hm(fr):
            return None
        out.update({"kind": "hours", "from": fr, "to": to})
        return out
    return None


async def set_day(c, m, d: date, kind: str, fr: str | None = None, to: str | None = None, lunch: bool = True) -> None:
    """Конкретная дата: hours — свои часы, off — выходной, tpl — как обычно (убрать особые часы)."""
    if kind == "tpl":
        await c.execute("UPDATE master_days SET kind='tpl', t_from=NULL, t_to=NULL WHERE master_id=$1 AND date=$2", m["id"], d)
        return
    await c.execute(
        """INSERT INTO master_days (master_id, date, kind, t_from, t_to, lunch) VALUES ($1,$2,$3,$4,$5,$6)
           ON CONFLICT (master_id, date) DO UPDATE SET kind=EXCLUDED.kind, t_from=EXCLUDED.t_from, t_to=EXCLUDED.t_to, lunch=EXCLUDED.lunch""",
        m["id"], d, kind, fr, to, lunch,
    )


async def copy_week(c, m) -> str:
    """«Следующая неделя как эта»: часы каждого дня этой недели → такие же даты следующей."""
    mm = await with_days(c, m)
    today = kyiv_now().date()
    monday = today - timedelta(days=today.weekday())
    lines = []
    for i in range(7):
        d = monday + timedelta(days=i)
        w = week_day(mm, d)
        nd = d + timedelta(days=7)
        if w:
            await set_day(c, m, nd, "hours", fmt_hm(w["from"]), fmt_hm(w["plan_to"]), w["lunch"] is not None)
            lines.append(f"{WD[i]} {fmt_hm(w['from'])}–{fmt_hm(w['plan_to'])}")
        else:
            await set_day(c, m, nd, "off")
            lines.append(f"{WD[i]} выходной")
    return f"Скопировал на {nd - timedelta(days=6):%d.%m}–{nd:%d.%m}:\n" + " · ".join(lines)


async def bookings_after(c, m, d: date, start_min: int, end_min: int | None = None) -> list:
    """Подтверждённые/предложенные записи на дату, попадающие в [start, end)."""
    mm = await with_days(c, m)
    sp = split_day(mm, d)
    out = []
    for b in await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND date=$2 AND state IN ('confirmed','proposed') ORDER BY id", m["id"], d):
        p = b["part"] or ""
        if p in ("am", "pm"):
            if not sp:
                continue
            a, z = sp[p]
        else:
            a = hm(p)
            if a is None:
                continue
            z = a + 60
        if z > start_min and (end_min is None or a < end_min):
            out.append(b)
    return out


async def move_bookings(c, m, rows: list, why: str) -> None:
    for b in rows:
        await c.execute("UPDATE bookings SET state='declined', note=$2, updated_at=now() WHERE id=$1", b["id"], why)
        await notify_driver(c, b["device_id"], "masters",
                            f"⚠️ <b>{html.escape(m['name'])}</b>: {why}.\nВыберите другой день в приложении: Записаться к мастеру → {html.escape(m['name'])}.")


async def apply_delay(c, m, minutes: int) -> str:
    now = kyiv_now()
    rows = await bookings_after(c, m, now.date(), now.hour * 60 + now.minute)
    rows = [b for b in rows if b["state"] == "confirmed"]
    if not rows:
        return "На сегодня дальше записей нет — предупреждать некого."
    lines = []
    for b in rows:
        p = b["part"] or ""
        await c.execute("UPDATE bookings SET delay_min=delay_min+$2, driver_reply='', updated_at=now() WHERE id=$1", b["id"], minutes)
        if p not in ("am", "pm") and hm(p) is not None:
            new = fmt_hm(hm(p) + minutes)
            await c.execute("UPDATE bookings SET part=$2 WHERE id=$1", b["id"], new)
            when = f"было <b>{p}</b> → можно к <b>{new}</b>"
            lines.append(f"• {html.escape(car_line(b))} — к {new}")
        else:
            when = f"задержка примерно <b>{minutes} мин</b>"
            lines.append(f"• {html.escape(car_line(b))} — +{minutes} мин")
        await notify_driver(
            c, b["device_id"], "masters",
            f"⏱ <b>Мастер задерживается</b>\n{html.escape(m['name'])}: предыдущая машина затянулась.\n{when}",
            [[{"text": "👍 Ок", "callback_data": f"dly:y:{b['id']}"}, {"text": "Перенести", "callback_data": f"dr:m:{b['id']}"}]],
        )
    return f"Предупредил водителей ({len(rows)}):\n" + "\n".join(lines) + "\nИх ответы пришлю."


async def close_ask(c, m, kind: str, until: str | None = None) -> None:
    """«Закончил на сегодня» (kind=fin) или «Уехал до HH:MM» (kind=aw): если есть записи — спросить, что с ними."""
    now = kyiv_now()
    t0 = now.hour * 60 + now.minute
    t0 -= t0 % 5
    end = hm(until) if until else None
    rows = await bookings_after(c, m, now.date(), t0, end)
    code = f"{kind}:{t0}:{end or 0}"
    what = f"с {fmt_hm(t0)}" if kind == "fin" else f"{fmt_hm(t0)}–{until}"
    if not rows:
        await do_close(c, m, kind, t0, end, [], "none")
        await _to_master(m, ("✅ Сегодня приём закрыт " if kind == "fin" else "✅ Закрыто ") + what + ". Записей на это время не было.")
        return
    mm = await with_days(c, m)
    lst = "\n".join(f"• {part_title(b['part'], mm, b['date'])} — {html.escape(car_line(b))}" for b in rows)
    await _to_master(m, f"Закрыть приём {what}?\n⚠️ На это время у вас записи ({len(rows)}):\n{lst}", [
        [{"text": "Предложить им перенос", "callback_data": f"cl:mv:{code}"}],
        [{"text": "Я сам позвоню", "callback_data": f"cl:me:{code}"}, {"text": "Отмена", "callback_data": "cl:no"}],
    ])


async def do_close(c, m, kind: str, t0: int, end: int | None, rows: list, how: str) -> None:
    d = kyiv_now().date()
    col = "closed_from" if kind == "fin" else "away_from"
    await c.execute(
        f"""INSERT INTO master_days (master_id, date, kind, {col}{", away_to" if kind == "aw" else ""}) VALUES ($1,$2,'tpl',$3{", $4" if kind == "aw" else ""})
            ON CONFLICT (master_id, date) DO UPDATE SET {col}=EXCLUDED.{col}{", away_to=EXCLUDED.away_to" if kind == "aw" else ""}""",
        *([m["id"], d, fmt_hm(t0)] + ([fmt_hm(end)] if kind == "aw" else [])),
    )
    if how == "mv":
        await move_bookings(c, m, rows, "сегодня не сможет принять" if kind == "fin" else f"не сможет до {fmt_hm(end)}")


async def create_extra(c, m, bid: int, text: str) -> None:
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
    if b is None:
        return
    nums = [int(x) for x in re.findall(r"\b(\d{2,6})\b", text) if int(x) >= 50]
    total = sum(nums) if nums else None
    clean = re.sub(r"\s+", " ", text).strip()[:300]
    eid = await c.fetchval("INSERT INTO booking_extras (booking_id, text, price) VALUES ($1,$2,$3) RETURNING id", bid, clean, total)
    await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps({"kind": "extra_photo", "eid": eid}))
    sent = await notify_driver(
        c, b["device_id"], "masters",
        f"🔧 <b>Мастер нашёл ещё работу</b>\n{html.escape(m['name'])} · {html.escape(car_line(b))}\n\n<b>{html.escape(clean)}</b>"
        + (f"\nИтого: <b>{total:,} ₴</b>".replace(",", " ") if total else "") + "\nДелать?",
        [[{"text": "✅ Да, делайте", "callback_data": f"exa:y:{eid}"}, {"text": "⏸ Не сейчас", "callback_data": f"exa:l:{eid}"}],
         [{"text": "📞 Позвоню мастеру", "callback_data": f"exa:c:{eid}"}]],
    )
    await _to_master(m, "Отправил водителю на согласование" + (f": итого <b>{total:,} ₴</b>".replace(",", " ") if total else "") +
                     ("" if sent else "\n(Telegram у водителя не подключён — он увидит в приложении)") +
                     "\nМожно приложить фото — пришлите следующим сообщением.")


EXTRA_ANS = {"y": ("yes", "✅ Водитель согласовал — делайте."), "l": ("later", "⏸ Водитель: не сейчас. Работа попала ему в План как «рекомендовано мастером»."),
             "c": ("call", "📞 Водитель хочет позвонить — ждите звонка.")}


async def answer_extra(c, eid: int, device_id: str, ans: str) -> dict:
    e = await c.fetchrow("SELECT e.*, b.device_id, b.master_id FROM booking_extras e JOIN bookings b ON b.id=e.booking_id WHERE e.id=$1", eid)
    if e is None or e["device_id"] != device_id:
        raise MasterError(404, "Не найдено")
    if ans not in EXTRA_ANS:
        raise MasterError(400, "Неверный ответ")
    st, txt = EXTRA_ANS[ans]
    await c.execute("UPDATE booking_extras SET state=$2 WHERE id=$1", eid, st)
    m = await c.fetchrow("SELECT * FROM masters WHERE id=$1", e["master_id"])
    await _to_master(m, f"{txt}\n<i>{html.escape(e['text'])}</i>\nответ сохранён {kyiv_now():%d.%m %H:%M}")
    return {"ok": True, "state": st}


def parse_done_lines(text: str) -> list[dict]:
    out = []
    for part in re.split(r"[\n;,]+", text):
        p = part.strip()
        if not p:
            continue
        mm = re.match(r"^(.*?)[\s\-—:]*(\d[\d\s]{0,7})\s*(?:грн|₴)?\.?$", p)
        if mm and mm.group(1).strip():
            out.append({"name": mm.group(1).strip()[:80], "price": int(mm.group(2).replace(" ", ""))})
        else:
            out.append({"name": p[:80], "price": None})
    return out


async def done_ticks(c, m, bid: int, sel: list[int], redraw: bool = False) -> None:
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
    if b is None:
        return
    extras = [r["text"] for r in await c.fetch("SELECT text FROM booking_extras WHERE booking_id=$1 AND state='yes' ORDER BY id", bid)]
    items = items_of(b) + extras
    rows = [[{"text": ("✓ " if i in sel else "") + it[:30], "callback_data": f"dn:t:{bid}:{i}"}] for i, it in enumerate(items[:8])]
    rows.append([{"text": "Дальше →", "callback_data": f"dn:n:{bid}"}])
    text = f"🏁 <b>{html.escape(car_line(b))} — готово?</b>\nОтметьте, что сделали — водителю придёт запись в журнал."
    await (_redraw(m["chat_id"], text, rows) if redraw else _to_master(m, text, rows))


async def finish_done(c, m, st: dict, odometer: int | None) -> None:
    bid = int(st["bid"])
    b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
    if b is None:
        return
    extras = [r["text"] for r in await c.fetch("SELECT text FROM booking_extras WHERE booking_id=$1 AND state='yes' ORDER BY id", bid)]
    items = items_of(b) + extras
    ticked = [items[i] for i in st.get("sel", []) if i < len(items)]
    lines = st.get("lines") or []
    total = sum(x["price"] or 0 for x in lines) or None
    done = {"ticked": ticked, "lines": lines, "total": total, "odometer": odometer, "at": kyiv_now().isoformat()}
    await c.execute("UPDATE bookings SET state='done', done=$2::jsonb, updated_at=now() WHERE id=$1", bid, json.dumps(done, ensure_ascii=False))
    await c.execute("UPDATE masters SET await_state=NULL WHERE id=$1", m["id"])
    det = "\n".join(f"• {html.escape(x['name'])}" + (f" — {x['price']:,}".replace(",", " ") if x["price"] else "") for x in lines)
    await _to_master(m, f"Готово ✅ Водитель получил запись" + (f" на <b>{total:,} ₴</b>".replace(",", " ") if total else "") + " с отметкой «подтверждено мастером».")
    await notify_driver(c, b["device_id"], "masters",
                        f"🏁 <b>Работа выполнена</b> — {html.escape(m['name'])}\n{det}" + (f"\nИтого: <b>{total:,} ₴</b>".replace(",", " ") if total else "")
                        + "\nЗапись появится в журнале, когда откроете приложение. Оцените визит там же.")


async def rate_booking(c, bid: int, device_id: str, stars: int | None, price_ok: bool | None) -> dict:
    b = await _own(c, bid, device_id)
    if b["state"] != "done":
        raise MasterError(400, "Оценить можно после визита")
    await c.execute("UPDATE bookings SET stars=coalesce($2, stars), price_ok=coalesce($3, price_ok) WHERE id=$1",
                    bid, max(1, min(5, stars)) if stars else None, price_ok)
    return {"ok": True}


async def recommendations(c, device_id: str, vehicle: str | None) -> list[dict]:
    rows = await c.fetch(
        """SELECT e.*, m.id AS mid, m.name AS mname, b.vehicle FROM booking_extras e JOIN bookings b ON b.id=e.booking_id JOIN masters m ON m.id=b.master_id
           WHERE b.device_id=$1 AND ($2::text IS NULL OR b.vehicle=$2) AND e.state='later' AND NOT e.dismissed ORDER BY e.id DESC LIMIT 20""",
        device_id, vehicle,
    )
    return [{"id": r["id"], "text": r["text"], "price": float(r["price"]) if r["price"] is not None else None,
             "master_id": r["mid"], "master": r["mname"], "created_at": int(r["created_at"].timestamp() * 1000)} for r in rows]


async def dismiss_recommendation(c, eid: int, device_id: str) -> dict:
    n = await c.execute("""UPDATE booking_extras e SET dismissed=true FROM bookings b WHERE b.id=e.booking_id AND e.id=$1 AND b.device_id=$2""", eid, device_id)
    if n.endswith(" 0"):
        raise MasterError(404, "Не найдено")
    return {"ok": True}


async def build2_callback(c, m, data: str, cid: str) -> bool:
    """Кнопки мастера сборки 2. True — обработано."""
    api = telegram.api()
    p = data.split(":")
    if p[0] == "sch":
        await api.answer_callback(cid, "")
        await api.send_buttons(m["chat_id"], "Обычная неделя:\n" + week_summary(m), schedule_button())
        return True
    if p[0] == "dl":
        await api.answer_callback(cid, "")
        if p[1] == "menu":
            await _to_master(m, "На сколько сдвинуть следующих?", [[
                {"text": "30 мин", "callback_data": "dl:30"}, {"text": "1 час", "callback_data": "dl:60"}, {"text": "2 часа", "callback_data": "dl:120"}],
                [{"text": "Своё время", "callback_data": "dl:own"}]])
        elif p[1] == "own":
            await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps({"kind": "delay"}))
            await _to_master(m, "На сколько? Например: <b>40 мин</b>, <b>1.5 ч</b> или <b>1:15</b>")
        else:
            await _to_master(m, await apply_delay(c, m, int(p[1])))
        return True
    if p[0] == "fin":
        await api.answer_callback(cid, "")
        await close_ask(c, m, "fin")
        return True
    if p[0] == "aw":
        await api.answer_callback(cid, "")
        if p[1] == "ask":
            now = kyiv_now()
            opts = [fmt_hm(h * 60) for h in range(now.hour + 1, min(now.hour + 5, 22))]
            await _to_master(m, "До скольки не будет?", [[{"text": f"до {t}", "callback_data": f"aw:{t.replace(':', '')}"} for t in opts[:4]],
                                                       [{"text": "Своё время", "callback_data": "aw:own"}]])
        elif p[1] == "own":
            await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps({"kind": "away"}))
            await _to_master(m, "До скольки? Например: <b>15:30</b>")
        else:
            await close_ask(c, m, "aw", f"{int(p[1][:-2])}:{p[1][-2:]}")
        return True
    if p[0] == "cl":
        await api.answer_callback(cid, "")
        if p[1] == "no":
            await _to_master(m, "Хорошо, ничего не меняю.")
            return True
        kind, t0, end = p[2], int(p[3]), int(p[4]) or None
        rows = await bookings_after(c, m, kyiv_now().date(), t0, end)
        await do_close(c, m, kind, t0, end, rows, p[1])
        what = f"с {fmt_hm(t0)}" if kind == "fin" else f"{fmt_hm(t0)}–{fmt_hm(end)}"
        await _to_master(m, ("✅ Сегодня закрыто " if kind == "fin" else "✅ Закрыто ") + what + ".\n" +
                         (f"Водителям ({len(rows)}) ушло: «выберите другой день»." if p[1] == "mv" else "Записи остались — позвоните водителям сами."))
        return True
    if p[0] == "ex" and p[1] == "new":
        await api.answer_callback(cid, "")
        await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps({"kind": "extra", "bid": int(p[2])}))
        await _to_master(m, "Что нашли? Работа и цена одним сообщением, например:\n<b>шаровая левая люфт, деталь 900 работа 400</b>")
        return True
    if p[0] == "dn":
        await api.answer_callback(cid, "")
        bid = int(p[2])
        st = m["await_state"]
        st = st if isinstance(st, dict) else (json.loads(st) if st else {})
        if p[1] == "s":
            b = await c.fetchrow("SELECT * FROM bookings WHERE id=$1 AND master_id=$2", bid, m["id"])
            n = len(items_of(b)) if b else 0
            st = {"kind": "done_tick", "bid": bid, "sel": list(range(n))}
        elif p[1] == "t":
            if st.get("kind") != "done_tick" or st.get("bid") != bid:
                st = {"kind": "done_tick", "bid": bid, "sel": []}
            i = int(p[3])
            st["sel"] = [x for x in st["sel"] if x != i] if i in st["sel"] else st["sel"] + [i]
        elif p[1] == "n":
            if st.get("bid") != bid:
                st = {"kind": "done_tick", "bid": bid, "sel": []}
            st["kind"] = "done_sum"
            await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps(st))
            await _to_master(m, "Что меняли и сколько всего? Одним сообщением:\n<b>стойка стабилизатора 650, антифриз 1200, работа 1600</b>\nили «пропустить»")
            return True
        await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps(st))
        await done_ticks(c, m, bid, st["sel"], redraw=p[1] == "t")
        return True
    return False


async def build2_text(c, m, st: dict | None, text: str, msg: dict) -> bool:
    """Ответы мастера в ожидаемых шагах сборки 2 и сообщения о конкретных датах. True — обработано."""
    api = telegram.api()
    kind = (st or {}).get("kind")
    if kind == "delay":
        mins = parse_minutes(text)
        if not mins or mins > 600:
            await _to_master(m, "Напишите так: <b>40 мин</b>, <b>1.5 ч</b> или <b>1:15</b>")
            return True
        await c.execute("UPDATE masters SET await_state=NULL WHERE id=$1", m["id"])
        await _to_master(m, await apply_delay(c, m, mins))
        return True
    if kind == "away":
        t = hm(text.replace(".", ":").replace("до", "").strip())
        if t is None:
            await _to_master(m, "Напишите время так: <b>15:30</b>")
            return True
        await c.execute("UPDATE masters SET await_state=NULL WHERE id=$1", m["id"])
        await close_ask(c, m, "aw", fmt_hm(t))
        return True
    if kind == "extra":
        if len(text) < 3:
            await _to_master(m, "Опишите работу и цену одним сообщением.")
            return True
        await create_extra(c, m, int(st["bid"]), text)
        return True
    if kind == "extra_photo" and msg.get("photo"):
        e = await c.fetchrow("SELECT e.*, b.device_id FROM booking_extras e JOIN bookings b ON b.id=e.booking_id WHERE e.id=$1", int(st["eid"]))
        chat = await driver_chat(c, e["device_id"], "masters") if e else None
        if chat:
            await api.call("sendPhoto", chat_id=chat, photo=msg["photo"][-1]["file_id"], caption="📷 Фото от мастера: " + e["text"][:200])
            await _to_master(m, "Фото отправил водителю ✅")
        else:
            await _to_master(m, "Фото не отправилось: у водителя не подключён Telegram.")
        return True
    if kind == "done_sum":
        st["lines"] = [] if text.lower().startswith("пропус") else parse_done_lines(text)
        st["kind"] = "done_odo"
        await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"], json.dumps(st, ensure_ascii=False))
        total = sum(x["price"] or 0 for x in st["lines"])
        await _to_master(m, (f"Итого: <b>{total:,} ₴</b>\n".replace(",", " ") if total else "") + "Пробег на выезде? Числом, или «пропустить»")
        return True
    if kind == "done_odo":
        digits = re.sub(r"\D", "", text)
        odo = int(digits) if digits and not text.lower().startswith("пропус") and 0 < len(digits) <= 7 else None
        await finish_done(c, m, st, odo)
        return True
    # конкретные даты: «завтра 11-16», «сегодня до 12», «22 с 6 до 12», «вт выходной», «следующая неделя как эта»
    today = kyiv_now().date()
    pd = parse_day_text(text, today)
    if pd is None:
        return False
    if pd.get("copy_week"):
        await _to_master(m, await copy_week(c, m) + " ✅", schedule_button())
        return True
    d = pd["date"]
    if pd["kind"] == "until":
        mm = await with_days(c, m)
        w = week_day(mm, d)
        if not w:
            await _to_master(m, f"{day_title(d)} у вас и так выходной.")
            return True
        if d == today:
            await close_ask(c, m, "fin") if hm(pd["to"]) <= today_min() else await set_day(c, m, d, "hours", fmt_hm(w["from"]), pd["to"], w["lunch"] is not None)
            if hm(pd["to"]) > today_min():
                await _to_master(m, f"Сегодня — до <b>{pd['to']}</b> ✅")
            return True
        await set_day(c, m, d, "hours", fmt_hm(w["from"]), pd["to"], w["lunch"] is not None)
        await _to_master(m, f"{day_title(d).capitalize()} — {fmt_hm(w['from'])}–{pd['to']} ✅")
        return True
    if "weekday" in pd:
        # «вт выходной», «пт 10-15»: только ближайшая дата или каждый такой день?
        await c.execute("UPDATE masters SET await_state=$2::jsonb WHERE id=$1", m["id"],
                        json.dumps({"kind": "wk", "date": d.isoformat(), "wd": pd["weekday"], "k": pd["kind"], "from": pd.get("from"), "to": pd.get("to")}))
        what = "выходной" if pd["kind"] == "off" else f"{pd['from']}–{pd['to']}"
        await _to_master(m, f"<b>{WD[pd['weekday'] - 1]} — {what}</b>. Только {day_title(d)} или каждый {WD_LONG[pd['weekday'] - 1]}?",
                         [[{"text": f"Только {d:%d.%m}", "callback_data": "wk:1"}, {"text": f"Каждый {WD[pd['weekday'] - 1].lower()}", "callback_data": "wk:all"}]])
        return True
    await apply_day_change(c, m, d, pd["kind"], pd.get("from"), pd.get("to"))
    return True


def today_min() -> int:
    n = kyiv_now()
    return n.hour * 60 + n.minute


async def apply_day_change(c, m, d: date, kind: str, fr: str | None, to: str | None) -> None:
    mm = await with_days(c, m)
    w = week_day(mm, d)
    lunch = (w["lunch"] is not None) if w else True
    await set_day(c, m, d, kind, fr, to, lunch)
    what = "выходной" if kind == "off" else f"{fr}–{to}"
    rows = []
    if kind == "off":
        rows = [b for b in await c.fetch("SELECT * FROM bookings WHERE master_id=$1 AND date=$2 AND state IN ('confirmed','proposed')", m["id"], d)]
    warn = f"\n⚠️ На этот день записи ({len(rows)}) — предложить им перенос?" if rows else " Записей на этот день нет ✅"
    await _to_master(m, f"{day_title(d).capitalize()} — <b>{what}</b>." + warn,
                     [[{"text": "Предложить перенос", "callback_data": f"mvd:{d:%Y%m%d}"}, {"text": "Позвоню сам", "callback_data": "cl:no"}]] if rows else None)


async def wk_callback(c, m, data: str, cid: str) -> None:
    api = telegram.api()
    st = m["await_state"]
    st = st if isinstance(st, dict) else (json.loads(st) if st else {})
    await api.answer_callback(cid, "")
    if st.get("kind") != "wk":
        return
    await c.execute("UPDATE masters SET await_state=NULL WHERE id=$1", m["id"])
    if data == "wk:1":
        await apply_day_change(c, m, date.fromisoformat(st["date"]), st["k"], st.get("from"), st.get("to"))
        return
    week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
    w = dict(week.get(str(st["wd"])) or {"lunch": True})
    if st["k"] == "off":
        w["on"] = False
    else:
        w.update({"on": True, "from": st["from"], "to": st["to"]})
    week[str(st["wd"])] = w
    await c.execute("UPDATE masters SET week=$2::jsonb WHERE id=$1", m["id"], json.dumps(week))
    m2 = await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"])
    await _to_master(m, "Записал в обычную неделю ✅\n" + week_summary(m2), schedule_button())


# ---------- мини-приложение: конкретные даты ----------

async def mini_days(c, m, days: int = 14) -> list[dict]:
    mm = await with_days(c, m)
    today = kyiv_now().date()
    out = []
    for i in range(days):
        d = today + timedelta(days=i)
        ov = _ov(mm, d)
        w = week_day(mm, d)
        if ov and ov["closed_from"] and d == today:
            kind = "closed"
        elif ov and ov["kind"] == "hours":
            kind = "own"
        elif ov and ov["kind"] == "off":
            kind = "off"
        elif w:
            kind = "tpl"
        else:
            kind = "off_tpl"
        out.append({"date": d.isoformat(), "title": day_title(d, today), "wd": WD[d.weekday()], "kind": kind,
                    "hours": f"{fmt_hm(w['from'])}–{fmt_hm(w['plan_to'])}" if w else None,
                    "from": fmt_hm(w["from"]) if w else None, "to": fmt_hm(w["plan_to"]) if w else None,
                    "lunch": (w["lunch"] is not None) if w else True,
                    "closed_from": ov["closed_from"] if ov else None, "away": f"{ov['away_from']}–{ov['away_to']}" if ov and ov["away_from"] else None})
    return out


async def mini_set_day(c, m, body: dict) -> list[dict]:
    try:
        d = date.fromisoformat(str(body.get("date")))
    except ValueError:
        raise MasterError(400, "Неверная дата")
    kind = body.get("kind")
    if kind not in ("tpl", "hours", "off"):
        raise MasterError(400, "Неверный тип дня")
    fr, to = body.get("from"), body.get("to")
    if kind == "hours":
        if hm(fr) is None or hm(to) is None or hm(to) <= hm(fr):
            raise MasterError(400, "Проверьте часы")
        fr, to = fmt_hm(hm(fr)), fmt_hm(hm(to))
    if body.get("every"):
        week = m["week"] if isinstance(m["week"], dict) else json.loads(m["week"] or "{}")
        w = dict(week.get(str(d.isoweekday())) or {"lunch": True})
        if kind == "off":
            w["on"] = False
        elif kind == "hours":
            w.update({"on": True, "from": fr, "to": to, "lunch": bool(body.get("lunch", True))})
        week[str(d.isoweekday())] = w
        await c.execute("UPDATE masters SET week=$2::jsonb WHERE id=$1", m["id"], json.dumps(week))
        await c.execute("DELETE FROM master_days WHERE master_id=$1 AND date >= $2 AND extract(isodow FROM date)=$3 AND closed_from IS NULL AND away_from IS NULL",
                        m["id"], kyiv_now().date(), d.isoweekday())
    else:
        await set_day(c, m, d, kind, fr, to, bool(body.get("lunch", True)))
    return await mini_days(c, await c.fetchrow("SELECT * FROM masters WHERE id=$1", m["id"]))


async def mini_copy_week(c, m) -> list[dict]:
    await copy_week(c, m)
    return await mini_days(c, m)
