"""Запрос запчасти по магазинам: приглашение → регистрация → запрос → ответ → выбор. Часть тестов — без базы."""
import asyncio
import base64
import io
import os

import pytest

from app import parts

ADMIN = 777
SHOP = 555
DEV = {"X-Device-Id": "parts-dev-0123456789", "X-Device-Secret": "parts-secret-0123456789"}


# ---------------- без базы ----------------

def test_parse_answer():
    assert parts.parse_answer("1250 Bosch 0986494") == (1250.0, "Bosch 0986494")
    assert parts.parse_answer("1 250,50 грн TRW") == (1250.5, "TRW")
    assert parts.parse_answer("Bosch") is None
    assert parts.parse_answer("0") is None


def test_article_candidates():
    c = parts.article_candidates("Колодки Bosch 0 986 494 550 и фильтр HU7020z")
    assert "HU7020Z" in c
    assert parts.norm_article("0 986-494.550") == "0986494550"


def test_parse_prices_csv():
    csv = "Прайс магазина\nАртикул;Наименование;Бренд;Цена;Остаток\n0986494550;Колодки тормозные передние;Bosch;1 250,00;3\n;Пустая;;;\nHU7020z;Фильтр масляный;MANN;410;0\n"
    items = parts.parse_prices("price.csv", csv.encode("cp1251"))
    assert len(items) == 2
    assert items[0]["art_norm"] == "0986494550" and items[0]["price"] == 1250.0 and items[0]["brand"] == "Bosch"


def test_parse_prices_xlsx():
    import openpyxl
    wb = openpyxl.Workbook()
    ws = wb.active
    ws.append(["Код товара", "Номенклатура", "Цена розн."])
    ws.append(["GDB1550", "Колодки TRW", 1100])
    b = io.BytesIO()
    wb.save(b)
    items = parts.parse_prices("p.xlsx", b.getvalue())
    assert items == [{"article": "GDB1550", "art_norm": "GDB1550", "name": "Колодки TRW", "cross": "", "brand": "", "price": 1100.0, "qty": None}]


def test_parse_prices_cross():
    csv = "Артикул;Наименование;Бренд;Кросс-номера;Цена;Остаток\nHU 7020 z;Фильтр масляный;MANN;OX 388D; 03N115562;410;0\n"
    csv = "Артикул;Наименование;Бренд;Кросс-номера;Цена;Остаток\nHU 7020 z;Фильтр масляный;MANN;\"OX 388D, 03N115562\";410;0\n"
    items = parts.parse_prices("p.csv", csv.encode())
    assert items[0]["cross"] == "OX388D 03N115562" and items[0]["art_norm"] == "HU7020Z" and items[0]["price"] == 410.0


def test_parse_prices_bad():
    with pytest.raises(parts.PartsError):
        parts.parse_prices("p.csv", "a;b;c\n1;2;3\n".encode())
    with pytest.raises(parts.PartsError):
        parts.parse_prices("p.xls", b"xx")


# ---------------- с базой ----------------

db_only = pytest.mark.skipif(not os.environ.get("DATABASE_URL"), reason="нет базы")


class FakeTg:
    def __init__(self):
        self.msgs, self.buttons, self.photos, self.answers = [], [], [], []
        self.files = {}

    async def send_message(self, chat_id, text):
        self.msgs.append((chat_id, text))
        return {"ok": True}

    async def send_buttons(self, chat_id, text, buttons):
        self.buttons.append((chat_id, text, buttons))
        return {"ok": True, "result": {"message_id": 500 + len(self.buttons)}}

    async def send_photo(self, chat_id, photo, caption, buttons):
        self.photos.append((chat_id, caption, buttons))
        return {"ok": True, "result": {"message_id": 900}}

    async def answer_callback(self, cid, text):
        self.answers.append(text)
        return {"ok": True}

    async def edit_text(self, *a, **k):
        return {"ok": True}

    async def set_webhook(self, url, secret):
        return {"ok": True}

    async def download(self, file_id):
        return self.files[file_id]

    def last(self, chat):
        return [t for c, t in self.msgs if c == chat][-1]


@pytest.fixture()
def env(monkeypatch):
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "123456:TEST")
    monkeypatch.setenv("TELEGRAM_ADMIN_CHAT_ID", str(ADMIN))
    monkeypatch.setenv("TG_SET_WEBHOOK", "0")
    monkeypatch.setenv("PARTS_WEEKLY", "0")
    import asyncpg
    from fastapi.testclient import TestClient

    from app import db, edits, telegram
    from app.main import app

    async def prepare():
        c = await asyncpg.connect(db.database_url())
        await c.execute(db.SCHEMA)
        await c.execute(edits.SCHEMA)
        await c.execute(parts.SCHEMA)
        await c.execute("""DELETE FROM app_flags; DELETE FROM shop_invites; DELETE FROM shops; DELETE FROM part_requests;
                           DELETE FROM part_sends; DELETE FROM part_answers; DELETE FROM shop_prices; DELETE FROM edit_devices""")
        await c.close()

    asyncio.run(prepare())
    fake = FakeTg()
    telegram.set_api(fake)
    with TestClient(app) as cl:
        yield cl, fake, telegram


def say(cl, tg, chat, text=None, **extra):
    msg = {"chat": {"id": chat, "type": "private"}, "from": {"id": chat}}
    if text is not None:
        msg["text"] = text
    msg.update(extra)
    return cl.post("/tg/webhook", json={"message": msg}, headers={"X-Telegram-Bot-Api-Secret-Token": tg.webhook_secret()})


def press(cl, tg, chat, data):
    return cl.post("/tg/webhook", json={"callback_query": {"id": "cb", "from": {"id": chat}, "data": data, "message": {"message_id": 1, "chat": {"id": chat}}}},
                   headers={"X-Telegram-Bot-Api-Secret-Token": tg.webhook_secret()})


def register_shop(cl, fake, tg, chat=SHOP):
    say(cl, tg, ADMIN, "/invite")
    link = fake.last(ADMIN)
    code = link.split("start=shop_")[1].strip()
    say(cl, tg, chat, f"/start shop_{code}")
    say(cl, tg, chat, "Автозапчасти Деталь")
    say(cl, tg, chat, location={"latitude": 45.35, "longitude": 28.84})
    say(cl, tg, chat, "ул. Европейская, 15")
    say(cl, tg, chat, "+380 67 123 45 67")
    assert "Магазин подключён" in fake.last(chat)


CAR = {"brand": "Volkswagen", "model": "Touran", "year": "2013", "engine": "2.0 TDI", "fuel": "дизель"}


@db_only
def test_full_flow(env):
    cl, fake, tg = env
    assert cl.get("/v1/features").json()["parts"]["enabled"] is False   # магазинов ещё нет
    register_shop(cl, fake, tg)
    f = cl.get("/v1/features").json()["parts"]
    assert f["enabled"] and f["pilot"] and f["shops"] == 1

    r = cl.post("/v1/parts/requests", json={"what": "Колодки тормозные передние", "urgency": "today", "car": CAR}, headers=DEV)
    assert r.status_code == 200, r.text
    rid = r.json()["id"]
    assert r.json()["shops"] == 1
    chat, text, btns = fake.buttons[-1]
    assert chat == SHOP and "Колодки тормозные передние" in text and "Touran" in text and "сегодня" in text

    press(cl, tg, SHOP, f"pa:h:{rid}")
    say(cl, tg, SHOP, "1250 Bosch 0986494")
    assert "Отправлено водителю" in fake.buttons[-1][1] and "Ещё вариант" in fake.buttons[-1][2][0][0]["text"]

    v = cl.get(f"/v1/parts/requests/{rid}", headers=DEV).json()
    assert v["answered"] == 1 and v["shops_total"] == 1
    a = v["answers"][0]
    assert a["price"] == 1250.0 and a["note"] == "Bosch 0986494" and a["status"] == "have"
    assert a["shop"]["name"] == "Автозапчасти Деталь" and a["shop"]["lat"] == 45.35

    ch = cl.post(f"/v1/parts/answers/{a['id']}/choose", json={"name": "Олег", "phone": "+380 67 000 00 12"}, headers=DEV)
    assert ch.status_code == 200 and ch.json()["shop"]["phone"].startswith("+380")
    assert "Вас выбрали" in fake.buttons[-1][1] and "Олег" in fake.buttons[-1][1]
    assert cl.post(f"/v1/parts/answers/{a['id']}/rate", json={"price_ok": True}, headers=DEV).status_code == 200
    press(cl, tg, SHOP, f"ps:{a['id']}")
    assert "продано" in fake.answers[-1]

    mine = cl.get("/v1/parts/requests", headers=DEV).json()["items"]
    assert mine[0]["id"] == rid and mine[0]["offers"] == 1

    # чужой телефон не видит запрос
    other = {"X-Device-Id": "other-dev-0123456789", "X-Device-Secret": "other-secret-0123456789"}
    assert cl.get(f"/v1/parts/requests/{rid}", headers=other).status_code == 404


@db_only
def test_switch_and_limits(env, monkeypatch):
    cl, fake, tg = env
    register_shop(cl, fake, tg)
    say(cl, tg, ADMIN, "/parts off")
    assert "выключено" in fake.last(ADMIN)
    assert cl.get("/v1/features").json()["parts"]["enabled"] is False
    assert cl.post("/v1/parts/requests", json={"what": "Фильтр"}, headers=DEV).status_code == 403
    say(cl, tg, ADMIN, "/parts on")
    f = cl.get("/v1/features").json()["parts"]
    assert f["enabled"] and not f["pilot"]
    # не админ не может переключать: сообщение уходит обычному боту
    say(cl, tg, 12345, "/parts off")
    assert cl.get("/v1/features").json()["parts"]["enabled"] is True

    monkeypatch.setenv("PARTS_DAILY", "2")
    for _ in range(2):
        assert cl.post("/v1/parts/requests", json={"what": "Фильтр салонный"}, headers=DEV).status_code == 200
    assert cl.post("/v1/parts/requests", json={"what": "Фильтр салонный"}, headers=DEV).status_code == 429
    assert cl.post("/v1/parts/requests", json={"what": "смотри www.spam.com"}, headers={**DEV, "X-Device-Id": "parts-dev-2-0123456789"}).status_code == 400


@db_only
def test_price_list_auto_answer(env):
    cl, fake, tg = env
    register_shop(cl, fake, tg)
    csv = "Артикул;Наименование;Бренд;Цена;Остаток\n0986494550;Колодки тормозные передние VW Touran;Bosch;1250;3\nGDB1550;Колодки тормозные передние;TRW;1100;2\n"
    fake.files["F1"] = csv.encode("utf-8")
    say(cl, tg, SHOP, document={"file_id": "F1", "file_name": "price.csv", "file_size": 200})
    assert "Принято 2 позиций" in fake.last(SHOP)

    # точный артикул — отвечаем сами
    r = cl.post("/v1/parts/requests", json={"what": "Колодки 0 986 494 550"}, headers=DEV).json()
    v = cl.get(f"/v1/parts/requests/{r['id']}", headers=DEV).json()
    assert v["answers"][0]["auto"] is True and v["answers"][0]["price"] == 1250.0
    assert "Ответил по вашему прайсу" in fake.buttons[-1][1]

    # по названию — подсказка магазину кнопкой
    r2 = cl.post("/v1/parts/requests", json={"what": "Колодки тормозные передние"}, headers=DEV).json()
    btns = fake.buttons[-1][2]
    assert len(btns) == 4  # «Есть/Под заказ/Нет» + 2 похожих + «Открыть в кабинете»
    press(cl, tg, SHOP, btns[1][0]["callback_data"])
    v2 = cl.get(f"/v1/parts/requests/{r2['id']}", headers=DEV).json()
    assert v2["answers"][0]["price"] in (1100.0, 1250.0) and v2["answers"][0]["auto"] is False


@db_only
def test_photo_and_shops_admin(env):
    cl, fake, tg = env
    register_shop(cl, fake, tg)
    jpg = base64.b64encode(b"\xff\xd8" + b"0" * 100).decode()
    r = cl.post("/v1/parts/requests", json={"what": "", "photo_b64": jpg, "car": CAR}, headers=DEV)
    assert r.status_code == 200, r.text
    assert fake.photos and "по фото" in fake.photos[-1][1]
    press(cl, tg, SHOP, f"pa:n:{r.json()['id']}")
    v = cl.get(f"/v1/parts/requests/{r.json()['id']}", headers=DEV).json()
    assert v["answers"][0]["status"] == "none"
    say(cl, tg, ADMIN, "/shops")
    assert "Автозапчасти Деталь" in fake.buttons[-1][1]
    press(cl, tg, ADMIN, fake.buttons[-1][2][0][0]["callback_data"])
    assert cl.get("/v1/features").json()["parts"]["enabled"] is False  # единственный магазин выключен


@db_only
def test_variants_analogs_and_vehicle(env):
    cl, fake, tg = env
    register_shop(cl, fake, tg)
    csv = ("Артикул;Наименование;Бренд;Кросс-номера;Цена;Остаток\n"
           "HU 7020 z;Фильтр масляный;MANN;OX 388D;410;0\n"
           "OX 388D;Фильтр масляный;Mahle;HU 7020 z;380;6\n"
           "F 026 407 157;Фильтр масляный;Bosch;HU7020z;450;2\n"
           "CU 2939;Фильтр салонный;MANN;;390;7\n")
    fake.files["F2"] = csv.encode()
    say(cl, tg, SHOP, document={"file_id": "F2", "file_name": "p.csv", "file_size": 300})

    # артикул без остатка → пометка «нет в наличии» и только аналоги (не салонный фильтр)
    r = cl.post("/v1/parts/requests", json={"what": "Фильтр HU 7020 z", "vehicle": "car-A"}, headers=DEV).json()
    chat, text, btns = fake.buttons[-1]
    assert "нет в наличии" in text
    labels = " ".join(b[0]["text"] for b in btns[1:])
    assert "Mahle" in labels and "Bosch" in labels and "салонный" not in labels

    # одно слово «фильтр» — подсказок нет
    cl.post("/v1/parts/requests", json={"what": "Фильтр", "vehicle": "car-B"}, headers=DEV)
    assert len([r for r in fake.buttons[-1][2] if "callback_data" in r[0]]) == 1

    # магазин: «Есть» + цена, затем «Ещё вариант» дважды, третий — последний
    rid = r["id"]
    press(cl, tg, SHOP, f"pa:h:{rid}")
    say(cl, tg, SHOP, "520 MANN HU7020z")
    assert fake.buttons[-1][2][0][0]["callback_data"] == f"pv:{rid}"
    press(cl, tg, SHOP, btns[1][0]["callback_data"])          # аналог из прайса — вариант 2
    press(cl, tg, SHOP, f"pv:{rid}")
    say(cl, tg, SHOP, "2350 VAG 03N115562 завтра")
    assert "больше не нужно" in fake.last(SHOP)
    press(cl, tg, SHOP, f"pv:{rid}")
    assert "больше не нужно" in fake.answers[-1]
    v = cl.get(f"/v1/parts/requests/{rid}", headers=DEV).json()
    assert sorted(a["variant"] for a in v["answers"]) == [1, 2, 3]
    assert [a["price"] for a in v["answers"]] == sorted(a["price"] for a in v["answers"])

    # запросы по машине
    assert [x["what"] for x in cl.get("/v1/parts/requests", params={"vehicle": "car-A"}, headers=DEV).json()["items"]] == ["Фильтр HU 7020 z"]
    assert len(cl.get("/v1/parts/requests", headers=DEV).json()["items"]) == 2

    # «Нет» убирает варианты магазина
    press(cl, tg, SHOP, f"pa:n:{rid}")
    v = cl.get(f"/v1/parts/requests/{rid}", headers=DEV).json()
    assert [a["status"] for a in v["answers"]] == ["none"]
