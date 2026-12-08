"""Бот и копии в Telegram — с заглушкой вместо Telegram. Нужна база (DATABASE_URL)."""
import os

import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("DATABASE_URL"), reason="нет базы")


class FakeTg:
    def __init__(self):
        self.messages, self.docs = [], []

    async def send_message(self, chat_id, text):
        self.messages.append((chat_id, text))
        return {"ok": True}

    async def send_document(self, chat_id, filename, content, caption):
        self.docs.append((chat_id, filename, len(content), caption))
        return {"ok": True}

    async def set_webhook(self, url, secret):
        return {"ok": True}


@pytest.fixture()
def env(monkeypatch):
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "123456:TEST")
    monkeypatch.setenv("TG_SET_WEBHOOK", "0")
    from fastapi.testclient import TestClient

    from app import telegram
    from app.main import app

    fake = FakeTg()
    telegram.set_api(fake)
    with TestClient(app) as cl:
        yield cl, fake, telegram


DEV = {"device_id": "dev-0123456789abcdef", "secret": "s3cr3t-0123456789abcdef"}
H = {"X-Device-Id": DEV["device_id"], "X-Device-Secret": DEV["secret"]}


def hook(cl, tg, text, chat_id=555, secret=None):
    return cl.post(
        "/tg/webhook",
        json={"message": {"chat": {"id": chat_id, "type": "private"}, "from": {"username": "ivan"}, "text": text}},
        headers={"X-Telegram-Bot-Api-Secret-Token": secret or tg.webhook_secret()},
    )


def test_full_flow(env):
    cl, fake, tg = env
    assert cl.get("/v1/tg/status", headers=H).json() == {"linked": False}
    url = cl.post("/v1/tg/link", json=DEV).json()["url"]
    assert url.startswith("https://t.me/AvtoJournal_bot?start=")
    code = url.split("start=")[1]

    # чужой без секрета — отбой
    assert hook(cl, tg, f"/start {code}", secret="wrong").status_code == 403
    # «Старт» по ссылке — привязка
    assert hook(cl, tg, f"/start {code}").status_code == 200
    assert "подключено" in fake.messages[-1][1]
    st = cl.get("/v1/tg/status", headers=H).json()
    assert st["linked"] and st["name"] == "@ivan"
    # повторно тот же код не работает
    hook(cl, tg, f"/start {code}", chat_id=777)
    assert "устарела" in fake.messages[-1][1]

    # копия уходит в чат
    r = cl.post("/v1/tg/backup", params={"filename": "AvtoJournal_2026-12-08.zip", "caption": "Копия"}, content=b"PK\x03\x04data", headers=H)
    assert r.status_code == 200, r.text
    assert fake.docs[-1][:3] == (555, "AvtoJournal_2026-12-08.zip", 8)
    # слишком часто
    assert cl.post("/v1/tg/backup", content=b"PK\x03\x04", headers=H).status_code == 409
    # не zip
    assert cl.post("/v1/tg/backup", content=b"hello", headers=H).status_code == 400
    # чужой секрет
    assert cl.post("/v1/tg/backup", content=b"PK\x03\x04", headers={**H, "X-Device-Secret": "x" * 20}).status_code == 401
    # перехват чужого device_id с другим секретом невозможен
    assert cl.post("/v1/tg/link", json={**DEV, "secret": "other-secret-0123456789"}).status_code == 400

    # /stop в чате — отключает
    hook(cl, tg, "/stop")
    assert cl.get("/v1/tg/status", headers=H).json() == {"linked": False}


def test_welcome_and_unlink(env):
    cl, fake, tg = env
    hook(cl, tg, "/start")
    assert "Копия в Telegram" in fake.messages[-1][1]
    code = cl.post("/v1/tg/link", json=DEV).json()["url"].split("start=")[1]
    hook(cl, tg, f"/start {code}", chat_id=999)
    assert cl.post("/v1/tg/unlink", headers=H).json() == {"ok": True}
    assert cl.get("/v1/tg/status", headers=H).json() == {"linked": False}
    assert cl.post("/v1/tg/backup", content=b"PK\x03\x04", headers=H).status_code == 409
