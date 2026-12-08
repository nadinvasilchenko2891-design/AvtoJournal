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

    async def edit_text(self, chat_id, message_id, text):
        self.edited.append((chat_id, message_id, text))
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


def press(cl, tg, data, who=ADMIN, mid=101):
    return cl.post(
        "/tg/webhook",
        json={"callback_query": {"id": "cb1", "from": {"id": who}, "data": data,
                                 "message": {"message_id": mid, "chat": {"id": ADMIN}, "text": "Правка"}}},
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
    assert cl.post("/v1/edits", json={"place_id": "osm:node/1"}, headers=DEV).status_code == 400  # пустая
    assert cl.post("/v1/edits", json={"place_id": "nope", "name": "x"}, headers=DEV).status_code == 404
    assert cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "x"}).status_code == 401
    bad = {**DEV, "X-Device-Secret": "another-secret-0123456"}
    cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "x"}, headers=DEV)
    assert cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "x"}, headers=bad).status_code == 401
    for _ in range(19):
        cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "x"}, headers=DEV)
    assert cl.post("/v1/edits", json={"place_id": "osm:node/1", "name": "x"}, headers=DEV).status_code == 429
