"""Запись к мастеру: график, свободное время, заявка → ответ мастера → уведомление водителю."""
import asyncio
import hashlib
import hmac
import json
import os
import time
from datetime import date, timedelta
from urllib.parse import urlencode

import pytest

from app import masters
from tests.test_parts import ADMIN, DEV, SHOP, FakeTg, db_only, press, register_shop, say

MASTER = 444
DRIVER = 333


# ---------------- без базы ----------------

def M(**kw):
    base = {"mode": "days", "horizon": 3, "per_day": 4, "lunch_from": "13:00", "lunch_to": "14:00",
            "week": {str(i): {"on": i <= 4, "from": "10:00", "to": "18:00", "lunch": True} for i in range(1, 8)}}
    base["week"]["5"] = {"on": True, "from": "10:00", "to": "15:00", "lunch": False}
    base.update(kw)
    return base


def test_parse_week_text():
    assert masters.parse_week_text("пн-чт 10-18") == {"days": [1, 2, 3, 4], "from": "10:00", "to": "18:00"}
    assert masters.parse_week_text("Пт 10:00–15:00") == {"days": [5], "from": "10:00", "to": "15:00"}
    assert masters.parse_week_text("сб выходной") == {"days": [6], "off": True}
    assert masters.parse_week_text("будни с 9 до 17") == {"days": [1, 2, 3, 4, 5], "from": "9:00", "to": "17:00"}
    assert masters.parse_week_text("обед 13-14") == {"lunch": ("13:00", "14:00")}
    assert masters.parse_week_text("без обеда") == {"lunch": None}
    assert masters.parse_week_text("пн 18-10") is None
    assert masters.parse_week_text("привет") is None


def test_split_and_slots():
    m = M()
    mon = date(2026, 12, 14)
    assert masters.split_day(m, mon) == {"am": (600, 780), "pm": (840, 1080)}          # обед — граница
    fri = date(2026, 12, 18)
    assert masters.split_day(m, fri) == {"am": (600, 750), "pm": (750, 900)}          # без обеда — середина
    assert masters.week_day(m, date(2026, 12, 19)) is None                           # суббота — выходной
    assert masters.hourly_slots(m, mon) == ["10:00", "11:00", "12:00", "14:00", "15:00", "16:00", "17:00"]


def test_availability():
    m = M()
    start = date(2026, 12, 14)  # пн
    av = masters.availability(m, [(start, "am"), (start, "am")], start, 7, now_min=None)
    assert av[0]["state"] == "open" and av[0]["parts"][0]["free"] == 0 and av[0]["parts"][1]["free"] == 2
    assert av[3]["state"] == "request"            # дальше 3 дней — по заявке
    assert av[5]["state"] == "off"                # суббота
    full = masters.availability(m, [(start, "am")] * 2 + [(start, "pm")] * 2, start, 1)
    assert full[0]["state"] == "full"
    hourly = masters.availability(M(mode="hourly"), [(start, "10:00")], start, 1, now_min=11 * 60 + 30)
    free = [p["key"] for p in hourly[0]["parts"] if p["free"]]
    assert free == ["12:00", "14:00", "15:00", "16:00", "17:00"]
    req = masters.availability(M(mode="requests"), [], start, 2)
    assert [d["state"] for d in req] == ["request", "request"]
    assert masters.next_free_text(av) == "пн 14.12 — после обеда" or "после обеда" in masters.next_free_text(av)


def test_init_data(monkeypatch):
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "123456:TEST")
    fields = {"auth_date": str(int(time.time())), "user": json.dumps({"id": MASTER}), "query_id": "x"}
    check = "\n".join(f"{k}={v}" for k, v in sorted(fields.items()))
    key = hmac.new(b"WebAppData", b"123456:TEST", hashlib.sha256).digest()
    fields["hash"] = hmac.new(key, check.encode(), hashlib.sha256).hexdigest()
    good = urlencode(fields)
    assert masters.check_init_data(good) == MASTER
    assert masters.check_init_data(good.replace("query_id=x", "query_id=y")) is None


def make_init(uid: int) -> str:
    fields = {"auth_date": str(int(time.time())), "user": json.dumps({"id": uid})}
    check = "\n".join(f"{k}={v}" for k, v in sorted(fields.items()))
    key = hmac.new(b"WebAppData", b"123456:TEST", hashlib.sha256).digest()
    fields["hash"] = hmac.new(key, check.encode(), hashlib.sha256).hexdigest()
    return urlencode(fields)


# ---------------- с базой ----------------

@pytest.fixture()
def env(monkeypatch):
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "123456:TEST")
    monkeypatch.setenv("TELEGRAM_ADMIN_CHAT_ID", str(ADMIN))
    monkeypatch.setenv("TG_SET_WEBHOOK", "0")
    monkeypatch.setenv("PARTS_WEEKLY", "0")
    import asyncpg
    from fastapi.testclient import TestClient

    from app import db, edits, parts, telegram
    from app.main import app

    async def prepare():
        c = await asyncpg.connect(db.database_url())
        await c.execute(db.SCHEMA)
        await c.execute(edits.SCHEMA)
        await c.execute(telegram.SCHEMA)
        await c.execute(parts.SCHEMA)
        await c.execute(masters.SCHEMA)
        await c.execute("""DELETE FROM app_flags; DELETE FROM master_invites; DELETE FROM masters; DELETE FROM bookings;
                           DELETE FROM shop_invites; DELETE FROM shops; DELETE FROM part_requests; DELETE FROM part_sends;
                           DELETE FROM part_answers; DELETE FROM shop_prices; DELETE FROM edit_devices; DELETE FROM tg_devices""")
        # телефон водителя привязан к Telegram (как после «Копия в Telegram → Подключить»)
        await c.execute("INSERT INTO tg_devices (device_id, secret_hash, chat_id) VALUES ($1,$2,$3)",
                        DEV["X-Device-Id"], telegram.hash_secret(DEV["X-Device-Secret"]), DRIVER)
        await c.close()

    asyncio.run(prepare())
    fake = FakeTg()

    async def call(method, **data):
        if method == "setChatMenuButton":
            fake.menus = getattr(fake, "menus", []) + [data.get("chat_id")]
            return {"ok": True}
        fake.msgs.append((data.get("chat_id"), data.get("text", "")))
        return {"ok": True}
    fake.call = call
    telegram.set_api(fake)
    with TestClient(app) as cl:
        yield cl, fake, telegram


def register_master(cl, fake, tg):
    say(cl, tg, ADMIN, "/invite_master")
    code = fake.last(ADMIN).split("start=master_")[1].strip()
    say(cl, tg, MASTER, f"/start master_{code}")
    say(cl, tg, MASTER, "Сергей · СТО «Мотор»")
    n = len(fake.buttons)
    press(cl, tg, MASTER, "mt:sp:chassis")
    press(cl, tg, MASTER, "mt:sp:engine")
    assert len(fake.buttons) == n  # галочки правят то же сообщение, новых не шлём
    press(cl, tg, MASTER, "mt:spd")
    say(cl, tg, MASTER, location={"latitude": 45.35, "longitude": 28.84})
    say(cl, tg, MASTER, "ул. Болградская, 12")
    say(cl, tg, MASTER, "+380 67 111 22 33")
    press(cl, tg, MASTER, "mt:mode:days")
    assert "Вы подключены" in fake.buttons[-1][1]
    # все дни рабочие, чтобы тест не зависел от дня недели
    say(cl, tg, MASTER, "пн-вс 0-24\nбез обеда")
    assert "Записал" in fake.buttons[-1][1]


CAR = {"brand": "Skoda", "model": "Octavia A7", "year": "2016", "engine": "1.6 TDI"}


@db_only
def test_booking_flow(env):
    cl, fake, tg = env
    assert cl.get("/v1/features").json()["masters"]["enabled"] is False
    register_master(cl, fake, tg)
    assert cl.get("/v1/features").json()["masters"]["enabled"] is True
    lst = cl.get("/v1/masters", headers=DEV).json()["items"]
    assert lst[0]["name"] == "Сергей · СТО «Мотор»" and "Ходовая" in lst[0]["specs"]
    card = cl.get(f"/v1/masters/{lst[0]['id']}", headers=DEV).json()
    tomorrow = (masters.kyiv_now().date() + timedelta(days=1)).isoformat()
    day = next(d for d in card["days"] if d["date"] == tomorrow)
    assert day["state"] == "open"

    # водитель: заявка на завтра после обеда
    r = cl.post("/v1/bookings", json={"master_id": lst[0]["id"], "items": ["Стук справа спереди на ямах", "Замена антифриза"],
                                       "date": tomorrow, "part": "pm", "name": "Олег", "phone": "+380 67 000 00 12",
                                       "vehicle": "car-A", "car": CAR}, headers=DEV)
    assert r.status_code == 200, r.text
    bid = r.json()["id"]
    chat, text, btns = fake.buttons[-1]
    assert chat == MASTER and "Стук справа" in text and "Octavia" in text and "+380 67 000 00 12" in text

    # мастер: «Другое время» → день → утро → водителю предложение с кнопками
    press(cl, tg, MASTER, f"bk:p:{bid}")
    day_btn = next(b for row in fake.buttons[-1][2] for b in row if b["callback_data"].endswith(masters.kyiv_now().date().strftime("%Y%m%d") + ":p"))
    press(cl, tg, MASTER, day_btn["callback_data"])
    am = fake.buttons[-1][2][0][0]["callback_data"]
    assert ":am:p" in am
    press(cl, tg, MASTER, am)
    v = cl.get(f"/v1/bookings/{bid}", headers=DEV).json()
    assert v["state"] == "proposed" and "утро" in v["when"]
    assert fake.buttons[-1][0] == DRIVER and "предложил другое время" in fake.buttons[-1][1]

    # водитель в Telegram: «Подходит»
    press(cl, tg, DRIVER, f"dv:y:{bid}")
    assert cl.get(f"/v1/bookings/{bid}", headers=DEV).json()["state"] == "confirmed"
    assert "Водитель согласен" in fake.last(MASTER)
    mine = cl.get("/v1/bookings", params={"vehicle": "car-A"}, headers=DEV).json()["items"]
    assert mine[0]["id"] == bid and mine[0]["master"]["phone"]

    # отмена водителем — мастеру сообщение
    assert cl.post(f"/v1/bookings/{bid}/cancel", headers=DEV).json()["state"] == "cancelled"
    assert "отменил" in fake.last(MASTER)


@db_only
def test_callback_and_reminder(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    mid = cl.get("/v1/masters", headers=DEV).json()["items"][0]["id"]
    bid = cl.post("/v1/bookings", json={"master_id": mid, "items": ["Диагностика"], "phone": "+380 67 000 00 12"}, headers=DEV).json()["id"]
    assert "когда удобно мастеру" in fake.buttons[-1][1]
    press(cl, tg, MASTER, f"bk:r:{bid}")
    assert "Мастер перезвонит" in fake.last(DRIVER)
    press(cl, tg, MASTER, f"bk:ok:{bid}")
    tomorrow = (masters.kyiv_now().date() + timedelta(days=1)).strftime("%Y%m%d")
    press(cl, tg, MASTER, f"bd:{bid}:{tomorrow}:c")
    press(cl, tg, MASTER, f"bt:{bid}:{tomorrow}:c")          # «Своё время»
    say(cl, tg, MASTER, "15.30")
    v = cl.get(f"/v1/bookings/{bid}", headers=DEV).json()
    assert v["state"] == "confirmed" and v["part"] == "15:30"
    assert "Запись подтверждена" in fake.last(DRIVER)

    # «Будете?» накануне и ответ водителя
    import asyncpg
    from app import db

    async def run_tick():
        c = await asyncpg.connect(db.database_url())
        await c.execute("UPDATE bookings SET date=$1 WHERE id=$2", masters.kyiv_now().date() + timedelta(days=1), bid)
        orig = masters.kyiv_now
        masters.kyiv_now = lambda: orig().replace(hour=19)
        try:
            await masters.tick(c)
        finally:
            masters.kyiv_now = orig
        await c.close()
    asyncio.run(run_tick())
    assert "Будете?" in fake.buttons[-1][1] and fake.buttons[-1][0] == DRIVER
    press(cl, tg, DRIVER, f"dr:y:{bid}")
    assert "мастер видит" in fake.answers[-1]


@db_only
def test_switch_prefs_and_shop_notify(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    say(cl, tg, ADMIN, "/masters off")
    assert cl.get("/v1/features").json()["masters"]["enabled"] is False
    say(cl, tg, ADMIN, "/masters pilot")

    p = cl.get("/v1/me/notify", headers=DEV).json()
    assert p["linked"] and p["parts"] and p["masters"]
    assert cl.post("/v1/me/notify", json={"reminders": False}, headers=DEV).json()["reminders"] is False
    assert cl.post("/v1/notify/reminder", json={"text": "Масло — осталось 500 км"}, headers=DEV).json()["sent"] is False
    cl.post("/v1/me/notify", json={"reminders": True}, headers=DEV)
    assert cl.post("/v1/notify/reminder", json={"text": "Масло — осталось 500 км"}, headers=DEV).json()["sent"] is True
    assert "Масло" in fake.last(DRIVER)
    dg = "📊 Octavia — итоги: ноябрь\nПотрачено 4 300 ₴\n• Заправка — 3 100 ₴\n\nВпереди (30 дней):\n• Страховка <ОСАГО> — через 20 дней"
    assert cl.post("/v1/notify/reminder", json={"text": dg, "digest": True}, headers=DEV).json()["sent"] is True
    last = fake.last(DRIVER)
    assert last.startswith("<b>📊 Octavia — итоги: ноябрь</b>\nПотрачено") and "\n• Заправка" in last
    assert "&lt;ОСАГО&gt;" in last and "🔔" not in last

    # номер через Telegram
    assert cl.post("/v1/me/phone", headers=DEV).status_code == 200
    say(cl, tg, DRIVER, contact={"phone_number": "+380670000012", "user_id": DRIVER})
    assert cl.get("/v1/me/notify", headers=DEV).json()["phone"] == "+380670000012"

    # магазин ответил — водителю сообщение; «под заказ» → «Пришло»
    register_shop(cl, fake, tg)
    rid = cl.post("/v1/parts/requests", json={"what": "Шаровая опора левая"}, headers=DEV).json()["id"]
    press(cl, tg, SHOP, f"pa:o:{rid}")
    say(cl, tg, SHOP, "2350 VAG 5Q0698151 завтра")
    assert "Шаровая опора" in fake.last(DRIVER) and "предложений: 1" in fake.last(DRIVER)
    aid = cl.get(f"/v1/parts/requests/{rid}", headers=DEV).json()["answers"][0]["id"]
    cl.post(f"/v1/parts/answers/{aid}/choose", json={}, headers=DEV)
    assert fake.buttons[-1][2][0][0]["callback_data"] == f"pr:{aid}"
    press(cl, tg, SHOP, f"pr:{aid}")
    press(cl, tg, SHOP, f"ph:{aid}:m")
    assert "Деталь пришла" in fake.last(DRIVER)


@db_only
def test_mini_app(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    init = make_init(MASTER)
    assert cl.get("/mini/schedule").status_code == 200
    assert cl.get("/v1/master/schedule", headers={"X-Tg-Init": "bad"}).status_code == 401
    st = cl.get("/v1/master/schedule", headers={"X-Tg-Init": init}).json()
    st["mode"] = "hourly"
    st["week"]["5"] = {"on": True, "from": "10:00", "to": "15:00", "lunch": False}
    st["lunch_from"], st["lunch_to"] = "13:00", "14:00"
    r = cl.post("/v1/master/schedule", headers={"X-Tg-Init": init}, json=st)
    assert r.status_code == 200 and r.json()["mode"] == "hourly" and r.json()["week"]["5"]["to"] == "15:00"
    st["week"]["1"] = {"on": True, "from": "18:00", "to": "10:00"}
    assert cl.post("/v1/master/schedule", headers={"X-Tg-Init": init}, json=st).status_code == 400


# ---------------- сборка 2 ----------------

def test_parse_build2():
    t = date(2026, 12, 11)  # пт
    assert masters.parse_day_text("завтра 11-16", t) == {"date": date(2026, 12, 12), "kind": "hours", "from": "11:00", "to": "16:00"}
    assert masters.parse_day_text("сегодня до 12", t)["kind"] == "until"
    assert masters.parse_day_text("22 с 6 до 12", t)["date"] == date(2026, 12, 22)
    assert masters.parse_day_text("вт выходной", t) == {"weekday": 2, "date": date(2026, 12, 15), "kind": "off"}
    assert masters.parse_day_text("следующая неделя как эта", t) == {"copy_week": True}
    assert masters.parse_day_text("пн-чт 10-18", t) is None
    assert [masters.parse_minutes(x) for x in ("40 мин", "1.5 ч", "1:15", "полчаса")] == [40, 90, 75, 30]
    assert masters.parse_done_lines("стойка 650, антифриз 1200\nработа 1600") == [
        {"name": "стойка", "price": 650}, {"name": "антифриз", "price": 1200}, {"name": "работа", "price": 1600}]


def test_overrides_availability():
    m = M(mode="hourly")
    d = date(2026, 12, 14)
    m["days_ov"] = {d.isoformat(): {"kind": "hours", "t_from": "6:00", "t_to": "12:00", "lunch": False, "closed_from": None, "away_from": "8:00", "away_to": "10:00"}}
    av = masters.availability(m, [], d, 1)
    assert [p["key"] for p in av[0]["parts"] if p["free"]] == ["6:00", "7:00", "10:00", "11:00"]
    m["days_ov"][d.isoformat()] = {"kind": "tpl", "t_from": None, "t_to": None, "lunch": True, "closed_from": "12:00", "away_from": None, "away_to": None}
    av = masters.availability(m, [], d, 1, now_min=11 * 60 + 30)
    assert av[0]["state"] == "closed"


def _confirmed_today(cl, fake, tg):
    mid = cl.get("/v1/masters", headers=DEV).json()["items"][0]["id"]
    today = masters.kyiv_now().date().isoformat()
    bid = cl.post("/v1/bookings", json={"master_id": mid, "items": ["Стук справа", "Антифриз"], "date": today, "part": "pm",
                                        "phone": "+380 67 000 00 12", "vehicle": "car-A", "car": CAR}, headers=DEV).json()["id"]
    press(cl, tg, MASTER, f"bk:c:{bid}")
    assert cl.get(f"/v1/bookings/{bid}", headers=DEV).json()["state"] == "confirmed"
    return bid


@db_only
def test_delay_finish_and_dates(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    bid = _confirmed_today(cl, fake, tg)
    say(cl, tg, MASTER, "/today")
    assert any(b[2] == masters.DAY_BUTTONS for b in fake.buttons if b[0] == MASTER)
    press(cl, tg, MASTER, "dl:own")
    say(cl, tg, MASTER, "40 мин")
    assert "Мастер задерживается" in fake.buttons[-2][1] or "Мастер задерживается" in fake.buttons[-1][1] or any("задерживается" in b[1] for b in fake.buttons if b[0] == DRIVER)
    press(cl, tg, DRIVER, f"dly:y:{bid}")
    assert "согласен на новое время" in fake.last(MASTER)

    press(cl, tg, MASTER, "fin:ask")
    mv = next(b for row in fake.buttons[-1][2] for b in row if b["callback_data"].startswith("cl:mv:"))
    press(cl, tg, MASTER, mv["callback_data"])
    assert cl.get(f"/v1/bookings/{bid}", headers=DEV).json()["state"] == "declined"
    assert "сегодня не сможет" in fake.last(DRIVER)
    card = cl.get(f"/v1/masters/{cl.get('/v1/masters', headers=DEV).json()['items'][0]['id']}", headers=DEV).json()
    assert card["days"][0]["state"] in ("closed", "full")

    # конкретные даты сообщением
    say(cl, tg, MASTER, "завтра 11-16")
    tomorrow = (masters.kyiv_now().date() + timedelta(days=1)).isoformat()
    card = cl.get(f"/v1/masters/{card['id']}", headers=DEV).json()
    assert next(d for d in card["days"] if d["date"] == tomorrow)["hours"] == "11:00–16:00"
    say(cl, tg, MASTER, "вт выходной")
    assert "Только" in fake.buttons[-1][1]
    press(cl, tg, MASTER, "wk:all")
    assert "Вт выходной" in fake.buttons[-1][1]
    say(cl, tg, MASTER, "следующая неделя как эта")
    assert "Скопировал" in fake.buttons[-1][1]


@db_only
def test_extra_and_done(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    bid = _confirmed_today(cl, fake, tg)
    press(cl, tg, MASTER, f"ex:new:{bid}")
    say(cl, tg, MASTER, "шаровая левая люфт, деталь 900 работа 400")
    chat, text, btns = fake.buttons[-1]
    assert chat == DRIVER and "1 300" in text
    eid = int(btns[0][0]["callback_data"].split(":")[2])
    press(cl, tg, DRIVER, f"exa:l:{eid}")
    assert "не сейчас" in fake.last(MASTER)
    recs = cl.get("/v1/recommendations", params={"vehicle": "car-A"}, headers=DEV).json()["items"]
    assert recs[0]["text"].startswith("шаровая") and recs[0]["price"] == 1300.0
    assert cl.post(f"/v1/recommendations/{eid}/dismiss", headers=DEV).status_code == 200
    assert cl.get("/v1/recommendations", headers=DEV).json()["items"] == []

    press(cl, tg, MASTER, f"dn:s:{bid}")
    press(cl, tg, MASTER, f"dn:t:{bid}:1")          # снять «Антифриз»
    press(cl, tg, MASTER, f"dn:n:{bid}")
    say(cl, tg, MASTER, "стойка стабилизатора 650, работа 1600")
    say(cl, tg, MASTER, "196742")
    v = cl.get(f"/v1/bookings/{bid}", headers=DEV).json()
    assert v["state"] == "done" and v["done"]["total"] == 2250 and v["done"]["odometer"] == 196742
    assert v["done"]["ticked"] == ["Стук справа"]
    assert "Работа выполнена" in fake.last(DRIVER)
    assert cl.post(f"/v1/bookings/{bid}/rate", json={"stars": 5, "price_ok": True}, headers=DEV).status_code == 200


@db_only
def test_mini_days(env):
    cl, fake, tg = env
    register_master(cl, fake, tg)
    init = make_init(MASTER)
    days = cl.get("/v1/master/days", headers={"X-Tg-Init": init}).json()["items"]
    assert len(days) == 14 and days[0]["kind"] == "tpl"
    d = days[2]["date"]
    r = cl.post("/v1/master/days", headers={"X-Tg-Init": init}, json={"date": d, "kind": "hours", "from": "6:00", "to": "12:00", "lunch": False}).json()["items"]
    assert r[2]["kind"] == "own" and r[2]["hours"] == "6:00–12:00"
    r = cl.post("/v1/master/days", headers={"X-Tg-Init": init}, json={"date": d, "kind": "off"}).json()["items"]
    assert r[2]["kind"] == "off"
    r = cl.post("/v1/master/days", headers={"X-Tg-Init": init}, json={"copy_week": True}).json()["items"]
    assert len(r) == 14


# ---------------- кабинет ----------------

@db_only
def test_cabinet(env):
    cl, fake, tg = env
    assert cl.get("/v1/cab/me", headers={"X-Tg-Init": "bad"}).status_code == 401
    assert "Кабинет" in cl.get("/mini/cabinet").text
    register_master(cl, fake, tg)
    register_shop(cl, fake, tg)
    assert MASTER in fake.menus and SHOP in fake.menus  # кнопка «Кабинет» у партнёров
    H = lambda u: {"X-Tg-Init": make_init(u)}
    assert cl.get("/v1/cab/me", headers=H(SHOP)).json()["roles"] == ["shop"]
    assert cl.get("/v1/cab/me", headers=H(MASTER)).json()["roles"] == ["master"]
    assert cl.get("/v1/cab/me", headers=H(DRIVER)).json()["roles"] == ["driver"]
    assert cl.get("/v1/cab/shop/week", headers=H(MASTER)).status_code == 403

    # магазин: новый запрос → ответ из кабинета → второй вариант → «отвечено»
    rid = cl.post("/v1/parts/requests", json={"what": "Шаровая опора левая"}, headers=DEV).json()["id"]
    assert any(b.get("web_app") for row in fake.buttons[-1][2] for b in row)
    new = cl.get("/v1/cab/shop/requests", params={"tab": "new"}, headers=H(SHOP)).json()["items"]
    assert new[0]["id"] == rid
    r = cl.post(f"/v1/cab/shop/request/{rid}/answer", json={"status": "have", "price": "1 250", "note": "Lemforder"}, headers=H(SHOP)).json()
    assert r["mine"][0]["price"] == 1250.0 and r["can_add"]
    r = cl.post(f"/v1/cab/shop/request/{rid}/answer", json={"status": "order", "price": 2350, "note": "VAG"}, headers=H(SHOP)).json()
    assert [a["variant"] for a in r["mine"]] == [1, 2]
    assert cl.get("/v1/cab/shop/requests", params={"tab": "answered"}, headers=H(SHOP)).json()["items"][0]["id"] == rid
    assert cl.post(f"/v1/cab/shop/request/{rid}/answer", json={"status": "have", "price": "abc"}, headers=H(SHOP)).status_code == 400
    w = cl.get("/v1/cab/shop/week", headers=H(SHOP)).json()
    assert w["got"] == 1 and w["answered"] == 1
    pr = cl.get("/v1/cab/shop/prices", params={"q": "фильтр"}, headers=H(SHOP)).json()
    assert pr["count"] == 0 and pr["found"] == []
    p = cl.post("/v1/cab/shop/profile", json={"active": False}, headers=H(SHOP)).json()
    assert p["active"] is False and p["name"]

    # мастер: записи, ждут ответа, запись целиком, неделя
    mid = cl.get("/v1/masters", headers=DEV).json()["items"][0]["id"]
    today = masters.kyiv_now().date().isoformat()
    bid = cl.post("/v1/bookings", json={"master_id": mid, "items": ["ТО"], "date": today, "part": "pm",
                                        "phone": "+380 67 000 00 12", "vehicle": "car-A", "car": CAR}, headers=DEV).json()["id"]
    j = cl.get("/v1/cab/master/bookings", params={"tab": "pending"}, headers=H(MASTER)).json()
    assert j["pending"] == 1 and j["items"][0]["id"] == bid
    press(cl, tg, MASTER, f"bk:c:{bid}")
    j = cl.get("/v1/cab/master/bookings", params={"tab": "today"}, headers=H(MASTER)).json()
    assert j["items"][0]["state"] == "confirmed"
    one = cl.get(f"/v1/cab/master/booking/{bid}", headers=H(MASTER)).json()
    assert one["history"] == [] and one["items"] == ["ТО"]
    assert "Предупредил" in cl.post("/v1/cab/master/action", json={"action": "delay", "minutes": 30}, headers=H(MASTER)).json()["text"]
    assert cl.get("/v1/cab/master/week", headers=H(MASTER)).json()["got"] == 1
    assert cl.post("/v1/cab/master/profile", json={"phone": "+380 67 999"}, headers=H(MASTER)).json()["phone"] == "+380 67 999"

    # водитель: только чтение
    d = cl.get("/v1/cab/driver", headers=H(DRIVER)).json()
    assert d["requests"][0]["id"] == rid and d["bookings"][0]["id"] == bid


@db_only
def test_same_chat_master_and_shop(env):
    """Один Telegram — и мастер, и магазин: цены, прайс и роли в кабинете не путаются."""
    cl, fake, tg = env
    register_shop(cl, fake, tg, chat=MASTER)
    register_master(cl, fake, tg)
    assert cl.get("/v1/cab/me", headers={"X-Tg-Init": make_init(MASTER)}).json()["roles"] == ["shop", "master"]
    rid = cl.post("/v1/parts/requests", json={"what": "Колодки передние"}, headers=DEV).json()["id"]
    press(cl, tg, MASTER, f"pa:h:{rid}")
    say(cl, tg, MASTER, "1250 Bosch")
    assert any(a["price"] == 1250 for a in cl.get(f"/v1/parts/requests/{rid}", headers=DEV).json()["answers"])
    say(cl, tg, MASTER, "пн-пт 9-18")          # график мастера по-прежнему понимается
    assert "Записал" in fake.buttons[-1][1]
    fake.files["F9"] = "Артикул;Наименование;Цена\nA1;Фильтр;100\n".encode()
    say(cl, tg, MASTER, document={"file_id": "F9", "file_name": "p.csv", "file_size": 50})
    assert "Принято 1" in fake.last(MASTER)


@db_only
def test_paused_partners(env):
    """/parts off и /masters off: водители не видят, партнёрам тишина, кабинет без этих ролей."""
    cl, fake, tg = env
    register_shop(cl, fake, tg, chat=MASTER)
    register_master(cl, fake, tg)
    say(cl, tg, ADMIN, "/parts off")
    say(cl, tg, ADMIN, "/masters off")
    f = cl.get("/v1/features", headers=DEV).json()
    assert not f["parts"]["enabled"] and not f["masters"]["enabled"]
    assert cl.post("/v1/parts/requests", json={"what": "Колодки"}, headers=DEV).status_code == 403
    say(cl, tg, MASTER, "пн-пт 9-18")
    assert "на паузе" in fake.last(MASTER)
    press(cl, tg, MASTER, "dl:menu")
    assert fake.answers[-1] == "Сервис на паузе"
    assert cl.get("/v1/cab/me", headers={"X-Tg-Init": make_init(MASTER)}).status_code == 404
    say(cl, tg, ADMIN, "/parts pilot")
    say(cl, tg, ADMIN, "/masters pilot")
    assert cl.get("/v1/cab/me", headers={"X-Tg-Init": make_init(MASTER)}).json()["roles"] == ["shop", "master"]
