"""«Исправить»: правка → сообщение проверяющему → «Принять» → видят все. Нужна база (DATABASE_URL)."""
import asyncio
import json
import os
from pathlib import Path

import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("DATABASE_URL"), reason="нет базы")

DATA = json.loads((Path(__file__).parent / "fixture_overpass.json").read_text(encoding="utf-8"))
ADMIN = 777
DEV = {"X-Device-Id": "edit-dev-0123456789", "X-Device-Secret": "edit-secret-0123456789"}


class FakeTg:
    def __init__(self):
        self.sent, self.answers, self.edited = [], [], []

    async def send_message(self, chat_id, text):
        return {"ok": True}

    async def send_buttons(self, chat_id, text, buttons):
        self.sent.append((chat_id, text, buttons))
        return {"ok": True, "result": {"message_id": 100 + len(self.sent)}}

    async def answer_callback(self, cid, text):
        self.answers.append(text)
        return {"ok": True}

    async def edit_text(self, chat_id, message_id, text, buttons=None):
        self.edited.append((chat_id, message_id, text, buttons))
        return {"ok": True}

    async def set_webhook(self, url, secret):
        return {"ok": True}


@pytest.fixture()
def env(monkeypatch):
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "123456:TEST")
    monkeypatch.setenv("TELEGRAM_ADMIN_CHAT_ID", str(ADMIN))
    monkeypatch.setenv("TG_SET_WEBHOOK", "0")
    import asyncpg
    from fastapi.testclient import TestClient

    from app import db, edits, telegram
    from app.main import app
    from app.osm import parse

    async def prepare():
        c = await asyncpg.connect(db.database_url())
        await c.execute(db.SCHEMA)
        await c.execute(edits.SCHEMA)
        await c.execute("DELETE FROM places; DELETE FROM place_fixes; DELETE FROM place_edits; DELETE FROM edit_devices")
        await db.upsert_places(c, parse(DATA))
        await c.close()

    asyncio.run(prepare())
    fake = FakeTg()
    telegram.set_api(fake)
    with TestClient(app) as cl:
        yield cl, fake, telegram


def press(cl, tg, data, who=ADMIN, mid=101, text="Правка"):
    return cl.post(
        "/tg/webhook",
        json={"callback_query": {"id": "cb1", "from": {"id": who}, "data": data,
                                 "message": {"message_id": mid, "chat": {"id": ADMIN}, "text": text}}},
        headers={"X-Telegram-Bot-Api-Secret-Token": tg.webhook_secret()},
    )


def place(cl, pid):
    items = cl.get("/v1/places/bbox", params={"s": 45.0, "w": 28.0, "n": 46.0, "e": 30.0}).json()["items"]
    return next((p for p in items if p["id"] == pid), None)


def test_accept_flow(env):
    cl, fake, tg = env
    pid = place(cl, "osm:node/1")["id"]
    before = place(cl, pid)
    assert "fixed_at" not in before

    r = cl.post("/v1/edits", json={"place_id": pid, "name": "  Окко   Европейская ", "phone": "+380 67 123 45 67",
                                   "services": ["ходовая", "чепуха"], "report": "nonsense"}, headers=DEV)
    assert r.status_code == 200, r.text
    eid = r.json()["id"]

    # проверяющему ушло сообщение с кнопками; на карте пока старое
    chat, text, buttons = fake.sent[-1]
    assert chat == ADMIN and f"Правка №{eid}" in text and "Окко Европейская" in text and "первая правка" in text
    assert buttons[0][0]["callback_data"] == f"ea:{eid}"
    assert place(cl, pid)["name"] == before["name"]

    # чужой не может принять
    press(cl, tg, f"ea:{eid}", who=999)
    assert fake.answers[-1] == "Это может делать только проверяющий"
    assert place(cl, pid)["name"] == before["name"]

    # проверяющий принимает → видят все, с датой правки
    press(cl, tg, f"ea:{eid}")
    assert fake.answers[-1] == "Принято"
    after = place(cl, pid)
    assert after["name"] == "Окко Европейская" and after["phone"] == "+380 67 123 45 67"
    assert after["services"] == ["ходовая"] and after["fixed_at"] > 0
    assert "Принято" in fake.edited[-1][2]

    # повторное нажатие
    press(cl, tg, f"ea:{eid}")
    assert fake.answers[-1] == "Уже решено"

    mine = cl.get("/v1/edits/mine", headers=DEV).json()["items"]
    assert mine[0] == {"id": eid, "place_id": pid, "state": "accepted"}


def test_reject_and_closed(env):
    cl, fake, tg = env
    a = cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "Мусор"}, headers=DEV).json()["id"]
    press(cl, tg, f"er:{a}")
    assert fake.answers[-1] == "Отклонено"
    assert place(cl, "osm:node/1")["name"] != "Мусор"

    b = cl.post("/v1/edits", json={"place_id": "osm:node/1", "report": "closed"}, headers=DEV).json()["id"]
    assert "закрыто навсегда" in fake.sent[-1][1] and "принято 0 из 1" in fake.sent[-1][1]
    press(cl, tg, f"ea:{b}")
    assert place(cl, "osm:node/1") is None  # закрытое место пропало с карты
    # еженедельный импорт OSM не возвращает его
    import asyncpg

    from app import db
    from app.osm import parse

    async def reimport():
        c = await asyncpg.connect(db.database_url())
        await db.upsert_places(c, parse(DATA))
        await c.close()

    asyncio.run(reimport())
    assert place(cl, "osm:node/1") is None


def test_guards(env):
    cl, fake, tg = env
    post = lambda body, h=DEV: cl.post("/v1/edits", json={"place_id": "osm:node/1", **body}, headers=h)
    assert post({}).status_code == 400  # пустая
    assert cl.post("/v1/edits", json={"place_id": "nope", "name": "x"}, headers=DEV).status_code == 404
    assert post({"name": "Окко"}, {}).status_code == 401
    # автофильтр мусора — до проверяющего не доходит и не тратит лимит
    for bad in ({"name": "Скидки www.spam.com"}, {"name": "сука заправка"}, {"name": "аааааа"}, {"name": "1234"},
                {"phone": "звоните"}, {"phone": "12"}):
        r = post(bad)
        assert r.status_code == 400, (bad, r.text)
    assert fake.sent == []
    bad_key = {**DEV, "X-Device-Secret": "another-secret-0123456"}
    assert post({"name": "Окко"}).status_code == 200
    assert post({"name": "Окко"}, bad_key).status_code == 401
    # новый телефон: 3 в день
    assert post({"name": "Окко 2"}).status_code == 200
    assert post({"name": "Окко 3"}).status_code == 200
    r = post({"name": "Окко 4"})
    assert r.status_code == 429 and "до 3" in r.json()["detail"]


def test_pending_and_ip_limits(env, monkeypatch):
    cl, fake, tg = env
    monkeypatch.setenv("EDIT_DAILY_NEW", "50")
    monkeypatch.setenv("EDIT_PENDING_MAX", "2")
    monkeypatch.setenv("EDIT_IP_DAILY", "3")
    post = lambda h: cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "Окко"}, headers=h)
    a = {**DEV, "X-Forwarded-For": "10.0.0.7"}
    assert post(a).status_code == 200 and post(a).status_code == 200
    r = post(a)
    assert r.status_code == 429 and "на проверке" in r.json()["detail"]
    # другой телефон из той же сети — лимит по адресу; подставной адрес в начале заголовка не помогает
    # (Apache дописывает настоящий адрес в конец, его и берём)
    b = {"X-Device-Id": "other-dev-0123456789", "X-Device-Secret": "other-secret-0123456789", "X-Forwarded-For": "1.2.3.4, 10.0.0.7"}
    assert post(b).status_code == 200
    r = post(b)
    assert r.status_code == 429 and "сети" in r.json()["detail"]


def test_new_place_flow(env):
    cl, fake, tg = env
    okko = place(cl, "osm:node/1")
    lat, lon = okko["lat"] + 0.0002, okko["lon"]  # ~22 м от OKKO
    body = {"kind": "fuel", "lat": lat, "lon": lon, "name": "Моя АЗС", "fuels": ["ДТ"]}
    # без геолокации и издалека — нельзя
    assert cl.post("/v1/places/new", json=body, headers=DEV).status_code == 400
    far = cl.post("/v1/places/new", json={**body, "my_lat": lat + 0.1, "my_lon": lon}, headers=DEV)
    assert far.status_code == 400 and "рядом" in far.json()["detail"]
    r = cl.post("/v1/places/new", json={**body, "my_lat": lat + 0.001, "my_lon": lon}, headers=DEV)
    assert r.status_code == 200, r.text
    eid, pid = r.json()["id"], r.json()["place_id"]
    assert pid == f"drv:{eid}" and place(cl, pid) is None
    text = fake.sent[-1][1]
    assert f"Новое место №{eid}" in text and "Моя АЗС" in text and "Рядом уже есть" in text

    press(cl, tg, f"ea:{eid}")
    p = place(cl, pid)
    assert p["name"] == "Моя АЗС" and p["fuels"] == ["ДТ"] and p["fixed_at"] > 0
    assert fake.edited[-1][3][0][0]["callback_data"] == f"eu:{eid}"  # после «Принять» — кнопка «Откатить»

    # импорт OSM не удаляет места водителей
    import asyncpg
    from datetime import datetime, timedelta, timezone

    from app import db

    async def reimport():
        c = await asyncpg.connect(db.database_url())
        await db.remove_unseen(c, "osm", (45.0, 28.0, 46.0, 30.0), datetime.now(timezone.utc) + timedelta(days=1))
        await c.close()

    asyncio.run(reimport())
    assert place(cl, pid) is not None

    press(cl, tg, f"eu:{eid}", text=fake.edited[-1][2])
    assert fake.answers[-1] == "Откатили" and place(cl, pid) is None


def test_undo_fix_and_ban(env):
    cl, fake, tg = env
    before = place(cl, "osm:node/1")["name"]
    a = cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "Ошибка"}, headers=DEV).json()["id"]
    press(cl, tg, f"ea:{a}")
    assert place(cl, "osm:node/1")["name"] == "Ошибка"
    press(cl, tg, f"eu:{a}")
    assert place(cl, "osm:node/1")["name"] == before

    # блокировка: всё на проверке отклонено, новые правки молча отклоняются и не приходят проверяющему
    b = cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "Спам один"}, headers=DEV).json()["id"]
    press(cl, tg, f"eb:{b}")
    assert fake.answers[-1] == "Водитель заблокирован"
    sent = len(fake.sent)
    r = cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "Спам два"}, headers=DEV)
    assert r.status_code == 200 and r.json()["state"] == "pending"
    assert len(fake.sent) == sent
    states = {e["id"]: e["state"] for e in cl.get("/v1/edits/mine", headers=DEV).json()["items"]}
    assert states[b] == "pending"  # спамер не видит, что заблокирован
    press(cl, tg, f"ea:{b}")
    assert fake.answers[-1] == "Уже решено"


def _init(uid):
    from tests.test_masters import make_init
    return {"X-Tg-Init": make_init(uid)}


def test_admin_tab(env, monkeypatch):
    """Вкладка «Админ»: только владелец; состояние, разделы, приглашения, правки карты."""
    cl, fake, tg = env
    from app import admin

    async def no_cert():
        return 80
    monkeypatch.setattr(admin, "cert_days", no_cert)
    assert cl.get("/v1/cab/admin/state", headers=_init(999)).status_code == 403
    assert cl.get("/v1/cab/admin/state", headers={"X-Tg-Init": "bad"}).status_code == 401
    assert "admin" in cl.get("/v1/cab/me", headers=_init(ADMIN)).json()["roles"]
    st = cl.get("/v1/cab/admin/state", headers=_init(ADMIN)).json()
    assert st["map"]["places"] > 0 and st["cert_days"] == 80 and st["edits_pending"] == 0

    r = cl.post("/v1/cab/admin/section", json={"what": "parts", "mode": "off"}, headers=_init(ADMIN))
    assert r.json()["mode"] == "off"
    assert cl.get("/v1/cab/admin/state", headers=_init(ADMIN)).json()["parts"]["mode"] == "off"
    assert cl.post("/v1/cab/admin/section", json={"what": "parts", "mode": "boom"}, headers=_init(ADMIN)).status_code == 400
    cl.post("/v1/cab/admin/section", json={"what": "parts", "mode": "pilot"}, headers=_init(ADMIN))
    link = cl.post("/v1/cab/admin/invite", json={"kind": "master"}, headers=_init(ADMIN)).json()["link"]
    assert "?start=master_" in link

    pid = place(cl, "osm:node/1")["id"]
    eid = cl.post("/v1/edits", json={"place_id": pid, "phone": "+380 67 111 22 33"}, headers=DEV).json()["id"]
    items = cl.get("/v1/cab/admin/edits", headers=_init(ADMIN)).json()["items"]
    assert items[0]["id"] == eid and "+380 67 111 22 33" in items[0]["html"] and items[0]["lat"]
    r = cl.post(f"/v1/cab/admin/edits/{eid}", json={"action": "accept"}, headers=_init(ADMIN)).json()
    assert r["ok"] and place(cl, pid)["phone"] == "+380 67 111 22 33"
    assert "в кабинете" in fake.edited[-1][2]          # сообщение в чате тоже помечено
    assert cl.post(f"/v1/cab/admin/edits/{eid}", json={"action": "reject"}, headers=_init(ADMIN)).json()["ok"] is False
    assert cl.get("/v1/cab/admin/edits", headers=_init(ADMIN)).json()["items"] == []


CRASH = """АвтоЖурнал 4.19.0 · Android 14 · samsung SM-A525F
Экран: машина · Карта
17.12.2026 21:56:01
Поток: main

java.lang.IllegalStateException: карта не загрузилась
\tat com.avtojournal.ui.map.MapTabKt.MapTab(MapTab.kt:412)
\tat androidx.compose.runtime.Recomposer.run(Recomposer.kt:1)
"""


def test_crash_reports(env):
    """Отчёт об ошибке → одно сообщение владельцу; повтор — счётчик в том же сообщении; «Полный текст», «Исправлено»."""
    cl, fake, tg = env
    from app import crashes
    p = crashes.parse(CRASH)
    assert p["title"].startswith("java.lang.IllegalStateException") and "MapTab.kt" in p["place"] and p["screen"] == "машина · Карта"
    assert cl.post("/v1/crash", json={"text": "x"}).status_code == 400
    assert cl.post("/v1/crash", json={"text": CRASH, "version": "4.19.0"}).json()["ok"]
    chat, text, kb = fake.sent[-1]
    assert chat == ADMIN and "Ошибка в приложении" in text and "IllegalStateException" in text and "1 раз" in text
    n_sent = len(fake.sent)
    cl.post("/v1/crash", json={"text": CRASH.replace("21:56:01", "22:01:00"), "version": "4.19.0"}, headers={"X-Forwarded-For": "5.5.5.5"})
    assert len(fake.sent) == n_sent                       # новое сообщение не шлём
    assert "2 раз у 2 чел." in fake.edited[-1][2]          # обновили старое
    cid = int(kb[0][0]["callback_data"].split(":")[2])
    press(cl, tg, f"cr:f:{cid}")
    assert fake.answers[-1] == "Отмечено: исправлено"
    press(cl, tg, f"cr:t:{cid}", who=999)
    assert fake.answers[-1] == "Только для владельца"
