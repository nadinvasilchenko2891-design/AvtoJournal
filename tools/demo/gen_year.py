#!/usr/bin/env python3
"""
Тестовая машина для ручных проверок владельца: ровно последний год (до NOW) со всеми видами записей,
документами в разных состояниях (действует / скоро кончится / истёк), регламентом (в порядке / скоро / просрочено),
запчастями с гарантией, жалобами, кодами ошибок, фото и файлами.
Результат — обычный файл резервной копии (.zip): Настройки → «Файл копии» → «Загрузить из файла» → «Объединить».
В приложение НЕ входит. Для робота — отдельный gen_demo.py (там проверяются точные числа).

Запуск: python3 tools/demo/gen_year.py <папка> [ГГГГ-ММ-ДД — «сегодня», по умолчанию 2026-12-21] [--long] [--photos]
  --long   — два года (все 13 видов записей в каждом году; удобно для статистики «по годам»)
  --photos — фото почти к каждой записи (чек к каждой заправке, фото шин, долива, осмотра, мойки)
"""
import io
import json
import random
import sys
import uuid
import zipfile
from datetime import datetime, timedelta, timezone

from PIL import Image, ImageDraw, ImageFont

random.seed(7)
KYIV = timezone(timedelta(hours=2))
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
FONT_B = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_M = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
FLAGS = {a for a in sys.argv[1:] if a.startswith("--")}
ARGS = [a for a in sys.argv[1:] if not a.startswith("--")]
LONG = "--long" in FLAGS
PHOTOS = "--photos" in FLAGS
NOW = datetime(*map(int, (ARGS[1] if len(ARGS) > 1 else "2026-12-21").split("-")), 12, 0, tzinfo=KYIV)


def ms(dt):
    return int(dt.timestamp() * 1000)


def d(s, h=10, m=0):
    y, mo, da = map(int, s.split("-"))
    return datetime(y, mo, da, h, m, tzinfo=KYIV)


def nid():
    return str(uuid.uuid4())


def font(size, bold=False, mono=False):
    return ImageFont.truetype(FONT_M if mono else (FONT_B if bold else FONT), size)


# ---------------------------------------------------------------- картинки
images = {}   # имя файла -> bytes (jpg)
files = {}    # имя файла -> bytes


def save_img(img, prefix):
    name = f"demo_{prefix}_{uuid.uuid4().hex[:10]}.jpg"
    buf = io.BytesIO()
    img.convert("RGB").save(buf, "JPEG", quality=80)
    images[name] = buf.getvalue()
    return name


def receipt(shop, lines, total, date, pay="Карта", extra=None):
    """Чек: магазин, позиции, итог."""
    w, h = 620, 260 + 46 * len(lines) + (40 if extra else 0)
    img = Image.new("RGB", (w, h), (252, 251, 246))
    dr = ImageDraw.Draw(img)
    y = 24
    dr.text((w // 2, y), shop, font=font(28, True), fill=(20, 20, 20), anchor="mt"); y += 44
    dr.text((w // 2, y), date.strftime("%d.%m.%Y  %H:%M"), font=font(20, mono=True), fill=(70, 70, 70), anchor="mt"); y += 40
    dr.line((30, y, w - 30, y), fill=(160, 160, 160), width=2); y += 16
    for name, amount in lines:
        dr.text((34, y), name[:34], font=font(21, mono=True), fill=(30, 30, 30))
        dr.text((w - 34, y), f"{amount:,.2f}".replace(",", " "), font=font(21, mono=True), fill=(30, 30, 30), anchor="ra")
        y += 46
    dr.line((30, y, w - 30, y), fill=(160, 160, 160), width=2); y += 18
    dr.text((34, y), "СУМА", font=font(26, True), fill=(10, 10, 10))
    dr.text((w - 34, y), f"{total:,.2f} грн".replace(",", " "), font=font(26, True), fill=(10, 10, 10), anchor="ra"); y += 44
    dr.text((34, y), f"Оплата: {pay}", font=font(20), fill=(70, 70, 70)); y += 34
    if extra:
        dr.text((34, y), extra, font=font(20), fill=(70, 70, 70))
    return save_img(img, "receipt")


def fuel_receipt(station, liters, price, total, date, currency="грн"):
    img = Image.new("RGB", (560, 360), (250, 250, 248))
    dr = ImageDraw.Draw(img)
    dr.text((280, 22), station, font=font(28, True), fill=(10, 60, 30), anchor="mt")
    dr.text((280, 64), date.strftime("%d.%m.%Y %H:%M"), font=font(20, mono=True), fill=(80, 80, 80), anchor="mt")
    dr.line((24, 100, 536, 100), fill=(170, 170, 170), width=2)
    rows = [("Паливо", "ДП Євро5"), ("Кількість", f"{liters:.2f} л"), ("Ціна", f"{price:.2f} {currency}/л")]
    y = 118
    for a, b in rows:
        dr.text((32, y), a, font=font(22), fill=(40, 40, 40))
        dr.text((528, y), b, font=font(22, mono=True), fill=(20, 20, 20), anchor="ra")
        y += 44
    dr.line((24, y + 4, 536, y + 4), fill=(170, 170, 170), width=2)
    dr.text((32, y + 24), "СУМА", font=font(28, True), fill=(0, 0, 0))
    dr.text((528, y + 24), f"{total:.2f} {currency}", font=font(28, True), fill=(0, 0, 0), anchor="ra")
    return save_img(img, "fuel")


def part_photo(title, sub, color):
    """Фото детали: коробка с надписью (иллюстрация)."""
    img = Image.new("RGB", (640, 480), (225, 228, 232))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle((90, 90, 550, 400), 26, fill=color)
    dr.rounded_rectangle((120, 150, 520, 340), 16, fill=(255, 255, 255))
    dr.text((320, 200), title, font=font(40, True), fill=color, anchor="mm")
    dr.text((320, 270), sub, font=font(28, mono=True), fill=(40, 40, 40), anchor="mm")
    dr.text((320, 440), "фото детали (демо)", font=font(18), fill=(110, 110, 110), anchor="mm")
    return save_img(img, "part")


def scene(text, bg, accent):
    """Фото места/ситуации — простая иллюстрация с подписью."""
    img = Image.new("RGB", (800, 600), bg)
    dr = ImageDraw.Draw(img)
    dr.rectangle((0, 380, 800, 600), fill=(90, 92, 96))
    dr.rounded_rectangle((180, 250, 620, 420), 40, fill=accent)
    dr.ellipse((230, 380, 330, 480), fill=(30, 30, 30))
    dr.ellipse((470, 380, 570, 480), fill=(30, 30, 30))
    dr.rectangle((250, 270, 550, 330), fill=(190, 215, 235))
    dr.text((400, 60), text, font=font(34, True), fill=(255, 255, 255), anchor="mm")
    dr.text((400, 560), "фото (демо)", font=font(18), fill=(230, 230, 230), anchor="mm")
    return img


def doc_card(title, lines, color):
    img = Image.new("RGB", (856, 540), (245, 246, 248))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle((20, 20, 836, 520), 28, fill=(255, 255, 255), outline=color, width=6)
    dr.rectangle((20, 20, 836, 110), fill=color)
    dr.text((50, 44), title, font=font(36, True), fill=(255, 255, 255))
    y = 150
    for a, b in lines:
        dr.text((60, y), a, font=font(24), fill=(110, 110, 110))
        dr.text((360, y), b, font=font(26, True), fill=(20, 20, 20))
        y += 58
    dr.text((428, 495), "ДЕМО — не настоящий документ", font=font(18), fill=(150, 150, 150), anchor="mm")
    return save_img(img, "doc")


def simple_pdf(title, lines):
    """Минимальный PDF (латиница в шрифте Helvetica не поддерживает кириллицу —
    поэтому заказ-наряд дополнительно лежит картинкой; PDF — для проверки «файл открывается»)."""
    content = ["BT /F1 20 Tf 50 780 Td (" + title + ") Tj ET"]
    y = 740
    for l in lines:
        content.append(f"BT /F1 12 Tf 50 {y} Td ({l}) Tj ET")
        y -= 20
    stream = "\n".join(content).encode("latin-1")
    objs = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        b"<< /Length " + str(len(stream)).encode() + b" >>\nstream\n" + stream + b"\nendstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    out = io.BytesIO()
    out.write(b"%PDF-1.4\n")
    offs = []
    for i, o in enumerate(objs, 1):
        offs.append(out.tell())
        out.write(f"{i} 0 obj\n".encode() + o + b"\nendobj\n")
    xref = out.tell()
    out.write(f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode())
    for o in offs:
        out.write(f"{o:010d} 00000 n \n".encode())
    out.write(f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode())
    return out.getvalue()


def work_order(no, date, odo, works, parts, total):
    """Заказ-наряд картинкой (с кириллицей)."""
    h = 360 + 40 * (len(works) + len(parts))
    img = Image.new("RGB", (900, h), (255, 255, 255))
    dr = ImageDraw.Draw(img)
    dr.text((40, 30), f"ЗАКАЗ-НАРЯД № {no}", font=font(34, True), fill=(20, 40, 90))
    dr.text((40, 80), f"Автосервис «Мотор», Измаил · {date.strftime('%d.%m.%Y')}", font=font(22), fill=(60, 60, 60))
    dr.text((40, 112), f"Skoda Octavia A7 1.6 TDI · пробег {odo:,} км".replace(",", " "), font=font(22), fill=(60, 60, 60))
    y = 160
    dr.text((40, y), "Работы", font=font(24, True), fill=(0, 0, 0)); y += 36
    for n, p in works:
        dr.text((60, y), n, font=font(21), fill=(30, 30, 30))
        dr.text((860, y), f"{p:.0f} грн", font=font(21, mono=True), fill=(30, 30, 30), anchor="ra"); y += 40
    dr.text((40, y), "Запчасти", font=font(24, True), fill=(0, 0, 0)); y += 36
    for n, p in parts:
        dr.text((60, y), n, font=font(21), fill=(30, 30, 30))
        dr.text((860, y), f"{p:.0f} грн", font=font(21, mono=True), fill=(30, 30, 30), anchor="ra"); y += 40
    dr.line((40, y + 6, 860, y + 6), fill=(0, 0, 0), width=2)
    dr.text((860, y + 24), f"ИТОГО: {total:.0f} грн", font=font(28, True), fill=(0, 0, 0), anchor="ra")
    return save_img(img, "order")


# ---------------------------------------------------------------- данные
V = nid()
created0 = d("2024-12-18", 18) if LONG else d("2025-12-20", 18)


def stamp(dt, late_days=0):
    c = ms(dt + timedelta(hours=2, days=late_days))
    return c


vehicle_photo = save_img(scene("Skoda Octavia A7 · ТЕСТ", (90, 140, 190), (40, 70, 110)), "car")
passport = [
    {"label": "Двигатель", "value": "1.6 TDI (CLHA), 110 л.с."},
    {"label": "Коробка передач", "value": "МКПП-5"},
    {"label": "Масло", "value": "5W-30 VW 504.00/507.00, 4,3 л"},
    {"label": "Антифриз", "value": "G13, 7,5 л"},
    {"label": "Размер шин", "value": "205/55 R16"},
    {"label": "Давление в шинах", "value": "2,3 / 2,3 бар"},
    {"label": "Аккумулятор", "value": "60 Ач, 540 А"},
    {"label": "Код краски", "value": "LF9R (серый металлик)"},
    {"label": "Лампы ближнего", "value": "H7"},
]
vehicle = {
    "id": V, "name": "Тест · Октавия", "brand": "Skoda", "model": "Octavia A7", "year": 2016,
    "plate": "BH 4521 KX", "vin": "TMBAG7NE5G0123456", "fuelType": "Дизель", "initialOdometer": 168200,
    "photoFile": vehicle_photo,
    "notes": "Тестовая машина для проверок: удалить — Паспорт → Данные → «Удалить автомобиль». Все данные выдуманы.",
    "createdAt": ms(created0), "updatedAt": ms(NOW), "secondFuel": "", "odometerPromptDays": 14,
    "baseConsumption": None, "passportJson": json.dumps(passport, ensure_ascii=False), "tankVolume": 50.0,
}

places = [
    ("Автосервис «Мотор»", "SERVICE", "+380 67 123 45 67", "Измаил, ул. Болградская, 112", "Мастер Сергей. Пн–Сб 9–18."),
    ("Шиномонтаж «Колесо»", "SERVICE", "+380 50 222 33 44", "Измаил, пр. Суворова, 5", ""),
    ("Диагностика «Сканер»", "SERVICE", "+380 96 555 10 10", "Измаил, ул. Шевченко, 40", "Есть VCDS, делают адаптации."),
    ("Автозапчасти «Деталь»", "SHOP", "+380 68 700 80 90", "Измаил, Центральный рынок", "Скидка 5% по карте клиента."),
    ("Exist.ua", "SHOP", "", "доставка Новой почтой", ""),
    ("OKKO Измаил", "FUEL", "", "Измаил, ул. Клушина", ""),
    ("WOG Измаил", "FUEL", "", "Измаил, объездная", ""),
    ("Rompetrol Galați", "FUEL", "", "Galați, Румыния", ""),
    ("Мойка «Блеск»", "SERVICE", "+380 93 111 22 33", "Измаил, ул. Котовского, 3", ""),
]
place_rows = [
    {"id": nid(), "name": n, "kind": k, "phone": p, "address": a, "notes": no,
     "createdAt": ms(created0), "updatedAt": ms(created0)}
    for n, k, p, a, no in places
]

records, photos, parts, attachments, codes, code_notes = [], [], [], [], [], []


def add_record(type_, title, dt, odo, cost, place="", notes="", late=0, **kw):
    r = {
        "id": nid(), "vehicleId": V, "type": type_, "title": title, "date": ms(dt), "odometer": odo,
        "cost": round(cost, 2), "liters": None, "place": place, "notes": notes,
        "createdAt": stamp(dt, late), "updatedAt": stamp(dt, late),
        "fullTank": True, "fuelKind": 0, "doneItemIds": "", "laborCost": None, "currency": "",
        "amountOriginal": None, "rate": None, "diagSystem": "", "diagTool": "", "missedPrevious": False,
        "paymentMethod": "",
    }
    r.update(kw)
    records.append(r)
    return r


def add_photo(rec, name):
    if isinstance(name, Image.Image):
        name = save_img(name, "photo")
    photos.append({"id": nid(), "recordId": rec["id"], "fileName": name, "createdAt": rec["createdAt"]})


def add_part(rec, name, brand="", number="", shop="", price=None, qty=None, warranty=None, notes=""):
    parts.append({
        "id": nid(), "recordId": rec["id"], "name": name, "brand": brand, "partNumber": number, "shop": shop,
        "price": price, "quantity": qty, "warrantyUntil": ms(warranty) if warranty else None, "notes": notes,
        "createdAt": rec["createdAt"], "updatedAt": rec["createdAt"],
    })


def add_file(owner_id, data, original, mime, desc, created):
    name = f"demo_{uuid.uuid4().hex[:10]}_{original}"
    files[name] = data
    attachments.append({
        "id": nid(), "ownerId": owner_id, "fileName": name, "originalName": original, "mimeType": mime,
        "size": len(data), "description": desc, "notes": "", "createdAt": created, "updatedAt": created,
    })


# ---------------- регламент
M = {}


def mitem(key, title, km=None, months=None, notes="", kit=None, **kw):
    it = {
        "id": nid(), "vehicleId": V, "title": title, "intervalKm": km, "intervalMonths": months, "enabled": True,
        "lastDoneDate": None, "lastDoneOdometer": None, "notifyKm": 500, "notifyDays": 7, "notes": notes,
        "createdAt": ms(created0), "updatedAt": ms(NOW), "oneTime": False, "dueDate": None, "dueOdometer": None,
        "done": False, "kitJson": json.dumps(kit, ensure_ascii=False) if kit else "",
    }
    it.update(kw)
    M[key] = it
    return it


oil_kit = [
    {"name": "Моторное масло", "brand": "Castrol EDGE 5W-30 LL", "partNumber": "15669E", "quantity": 4.5, "price": 2150.0, "shop": "Автозапчасти «Деталь»"},
    {"name": "Масляный фильтр", "brand": "MANN", "partNumber": "HU 7020 z", "quantity": 1.0, "price": 390.0, "shop": "Автозапчасти «Деталь»"},
]
mitem("oil", "Моторное масло и масляный фильтр", 15000, 12, "Допуск VW 507.00", kit=oil_kit)
mitem("air", "Воздушный фильтр", 30000, 24)
mitem("cabin", "Салонный фильтр", 15000, 12)
mitem("fuelf", "Топливный фильтр", 30000, 24, "Дизель — не тянуть, у нас бывает плохое топливо")
mitem("timing", "Ремень ГРМ + помпа", 120000, 60)
mitem("brakefl", "Тормозная жидкость", None, 24)
mitem("coolant", "Антифриз", 60000, 48)
mitem("gear", "Масло в МКПП", 90000, None)


def done(rec, *keys):
    ids = []
    for k in keys:
        it = M[k]
        ids.append(it["id"])
        it["lastDoneDate"] = rec["date"]
        it["lastDoneOdometer"] = rec["odometer"]
    rec["doneItemIds"] = ",".join(ids)


# Пункты, сделанные до покупки машины (со слов прошлого хозяина)
M["timing"].update(lastDoneDate=ms(d("2023-06-10")), lastDoneOdometer=120400)
M["coolant"].update(lastDoneDate=ms(d("2023-06-10")), lastDoneOdometer=120400)
M["gear"].update(lastDoneDate=ms(d("2022-03-01")), lastDoneOdometer=95000)
M["air"].update(lastDoneDate=ms(d("2024-05-20")), lastDoneOdometer=158000)
M["fuelf"].update(lastDoneDate=ms(d("2024-05-20")), lastDoneOdometer=158000)

# разовые
mitem("wipers", "Купить щётки дворников", oneTime=True, dueDate=ms(d("2026-10-15")), done=True)
mitem("align", "Проверить развал после ямы", oneTime=True, dueOdometer=199500, notes="Тянет вправо после ямы на трассе")
mitem("extinguisher", "Заменить огнетушитель (срок вышел)", oneTime=True, dueDate=ms(d("2026-12-20")))

# ---------------- заправки: от пробега 168 200 до ~197 900
odo = 168200
dt = d("2024-12-20", 8, 30) if LONG else d("2025-12-20", 8, 30)
fuel_places = ["OKKO Измаил", "WOG Измаил"]
price = 52.4
fills = 0
end = d("2026-12-19")
romania_trips = {d("2026-07-18").date(), d("2026-12-14").date()} | ({d("2025-07-19").date()} if LONG else set())
while dt < end:
    step_days = random.randint(12, 17)
    km = random.randint(620, 780)
    dt = dt + timedelta(days=step_days, hours=random.randint(-3, 5))
    if dt >= end:
        break
    odo += km
    cons = random.uniform(5.3, 6.4) if dt.month not in (12, 1, 2) else random.uniform(6.0, 7.0)
    liters = round(km * cons / 100, 2)
    price = min(62.0, price + random.uniform(-0.3, 0.55))
    fills += 1
    pay = "Карта" if fills % 4 else "Наличные"
    near_trip = any(abs((dt.date() - t).days) <= 9 for t in romania_trips)
    if near_trip and "Rompetrol" not in [r["place"] for r in records[-3:]]:
        ron = round(random.uniform(7.1, 7.5), 2)
        rate = 9.05 if dt.year == 2025 else (9.25 if dt.month < 10 else 9.4)
        orig = round(liters * ron, 2)
        r = add_record("FUEL", "Заправка", dt, odo, orig * rate, "Rompetrol Galați", liters=liters,
                       currency="RON", amountOriginal=orig, rate=rate, paymentMethod="Карта")
        add_photo(r, fuel_receipt("Rompetrol", liters, ron, orig, dt, "RON"))
        continue
    total = round(liters * price, 2)
    kw = {"liters": liters, "paymentMethod": pay}
    title = "Заправка"
    if fills == 9:
        kw["missedPrevious"] = True   # забыл записать прошлую
    if fills == 18:
        kw["fullTank"] = False        # долил 20 л
        liters2 = 20.0
        kw["liters"] = liters2
        total = round(liters2 * price, 2)
        odo -= km // 2
    r = add_record("FUEL", title, dt, odo, total, fuel_places[fills % 2], **kw)
    if PHOTOS or fills % 5 == 0:
        add_photo(r, fuel_receipt(fuel_places[fills % 2].split()[0], kw["liters"], price, total, dt))

LAST_ODO = odo


def odo_at(date):
    """Пробег на дату — по заправкам (для записей между ними)."""
    t = ms(date)
    prev = [r for r in records if r["type"] == "FUEL" and r["date"] <= t]
    nxt = [r for r in records if r["type"] == "FUEL" and r["date"] > t]
    a = prev[-1] if prev else {"date": ms(created0), "odometer": 168200}
    b = nxt[0] if nxt else None
    if not b:
        return a["odometer"] + 30
    k = (t - a["date"]) / max(1, b["date"] - a["date"])
    return int(a["odometer"] + k * (b["odometer"] - a["odometer"]))


# ---------------- (--long) первый год: все виды записей ещё раз, чтобы «по годам» было что сравнить
if LONG:
    dt = d("2025-02-15", 10)
    o = odo_at(dt)
    r = add_record("SERVICE", "ТО: масло, масляный и салонный фильтры", dt, o, 500 + 2050 + 360 + 590, "Автосервис «Мотор»",
                   laborCost=500.0, paymentMethod="Карта", notes="Сразу после покупки — сменил всё по маслу.")
    add_part(r, "Моторное масло", "Castrol EDGE 5W-30 LL", "15669E", "Автозапчасти «Деталь»", 2050.0, 4.5)
    add_part(r, "Масляный фильтр", "MANN", "HU 7020 z", "Автозапчасти «Деталь»", 360.0, 1)
    add_part(r, "Салонный фильтр", "MANN", "CUK 26 010", "Автозапчасти «Деталь»", 590.0, 1)
    done(r, "oil", "cabin")
    add_photo(r, work_order(1188, dt, o, [("Замена масла и фильтров", 500)], [("Castrol EDGE 5W-30 LL, 4,5 л", 2050), ("MANN HU 7020 z", 360), ("MANN CUK 26 010", 590)], 3500))
    for s_, l_ in [("2025-03-15", "Мойка"), ("2025-06-07", "Мойка"), ("2025-08-30", "Мойка + химчистка салона"), ("2025-11-22", "Мойка")]:
        dt = d(s_, 14)
        r = add_record("WASH", l_, dt, odo_at(dt), 1200 if "химчистка" in l_ else random.choice([250, 300]), "Мойка «Блеск»", paymentMethod="Наличные")
        if PHOTOS:
            add_photo(r, scene("Чистая машина", (70, 130, 180), (30, 60, 100)))
    dt = d("2025-03-01", 12)
    r = add_record("INSURANCE", "ОСАГО на год", dt, odo_at(dt), 2240, "", paymentMethod="Карта")
    add_photo(r, receipt("Страховая «Арсенал»", [("ОСЦПВ, 1 рік", 2240)], 2240, dt))
    for s_, title_ in [("2025-04-12", "Переобувка на лето"), ("2025-11-15", "Переобувка на зиму")]:
        dt = d(s_, 9, 30)
        r = add_record("TIRES", title_, dt, odo_at(dt), 750, "Шиномонтаж «Колесо»", laborCost=750.0, paymentMethod="Наличные")
        if PHOTOS:
            add_photo(r, scene(title_, (60, 60, 70), (20, 20, 25)))
    dt = d("2025-05-10", 15)
    r = add_record("DIAG", "Диагностика: загорелся ABS", dt, odo_at(dt), 350, "Диагностика «Сканер»",
                   notes="Датчик ABS переднего правого — грязь на кольце, почистили.", laborCost=350.0,
                   diagSystem="ABS", diagTool="VCDS", paymentMethod="Наличные")
    codes.append({"id": nid(), "recordId": r["id"], "code": "C0035", "status": "CLEARED", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]})
    code_notes.append({"id": nid(), "code": "C0035", "vehicleId": "", "description": "Датчик скорости колеса передний левый/правый — цепь",
                       "notes": "", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]})
    add_photo(r, scene("Горит ABS на приборке", (40, 40, 50), (220, 160, 30)))
    dt = d("2025-06-14", 11)
    o = odo_at(dt)
    r = add_record("REPAIR", "Сайлентблоки передних рычагов", dt, o, 1600 + 2380, "Автосервис «Мотор»", laborCost=1600.0,
                   paymentMethod="Карта", notes="Стук на ямах ушёл. Развал после замены — сделали.")
    add_part(r, "Сайлентблок рычага передний", "Lemförder", "37286 01", "Exist.ua", 1190.0, 2, warranty=d("2026-06-14"))
    add_photo(r, part_photo("LEMFÖRDER", "37286 01", (240, 200, 0)))
    add_photo(r, receipt("Exist.ua", [("Lemförder 37286 01 x2", 2380)], 2380, dt - timedelta(days=3), extra="Нова Пошта"))
    dt = d("2025-06-28", 19)
    r = add_record("OIL", "Долив масла 0,3 л", dt, odo_at(dt), 0, notes="Castrol EDGE 5W-30 из остатков", liters=0.3)
    if PHOTOS:
        add_photo(r, scene("Щуп: уровень между MIN и MAX", (120, 100, 60), (60, 50, 30)))
    dt = d("2025-07-16", 12)
    r = add_record("INSURANCE", "Зелёная карта на 15 дней", dt, odo_at(dt), 1100, "", paymentMethod="Карта")
    add_photo(r, receipt("Страховая «Арсенал»", [("Зелена картка 15 днів", 1100)], 1100, dt))
    dt = d("2025-07-17", 9)
    r = add_record("OTHER", "Rovinieta (Румыния), 30 дней", dt, odo_at(dt), 0, "", notes="Купил онлайн на erovinieta.ro",
                   currency="RON", amountOriginal=70.0, rate=9.05, paymentMethod="Карта")
    r["cost"] = round(70.0 * 9.05, 2)
    dt = d("2025-07-18", 7)
    r = add_record("INSPECTION", "Осмотр перед дорогой — замечаний: 1", dt, odo_at(dt), 0,
                   notes="Проверено пунктов: 12 из 12. Замечания: Омыватель.\nДолил омывайку.")
    if PHOTOS:
        add_photo(r, scene("Осмотр перед поездкой", (90, 150, 110), (40, 80, 50)))
    dt = d("2025-09-12", 10)
    add_record("FINE", "Штраф: не пристёгнут ремень", dt, odo_at(dt), 510, "", paymentMethod="Карта", notes="Оплачено в Дії.")
    dt = d("2025-10-04", 17)
    r = add_record("PARTS", "Коврики в салон и аптечка", dt, odo_at(dt), 1450 + 380, "Автозапчасти «Деталь»", paymentMethod="Наличные")
    add_part(r, "Коврики резиновые (комплект)", "Novline", "NLC.45.24.210k", "Автозапчасти «Деталь»", 1450.0, 1)
    add_part(r, "Аптечка автомобильная", "", "", "Автозапчасти «Деталь»", 380.0, 1)
    add_photo(r, receipt("Автозапчасти «Деталь»", [("Novline коврики", 1450), ("Аптечка", 380)], 1830, dt, "Наличные"))
    dt = d("2025-10-25", 13, 40)
    acc0 = add_record("ACCIDENT", "Задели зеркало на парковке (виновник уехал)", dt, odo_at(dt), 0,
                      notes="Что случилось: на парковке у рынка сбили левое зеркало, виновника нет.\nОформление: без полиции, сам.")
    add_photo(acc0, scene("Сбитое левое зеркало", (130, 130, 140), (60, 60, 70)))
    dt = d("2025-10-30", 12)
    r = add_record("REPAIR", "Корпус и стекло левого зеркала", dt, odo_at(dt), 300 + 1650, "Автосервис «Мотор»", laborCost=300.0,
                   paymentMethod="Карта")
    add_part(r, "Стекло зеркала левое с подогревом", "", "5E0857521", "Exist.ua", 1650.0, 1)

# ---------------- ТО №1 (январь 2026): масло, фильтры
dt = d("2026-01-24", 10)
o = odo_at(dt)
works = [("Замена масла и фильтра", 400), ("Замена салонного фильтра", 150), ("Осмотр ходовой", 0)]
pl = [("Castrol EDGE 5W-30 LL, 4,5 л", 2150), ("MANN HU 7020 z", 390), ("MANN CUK 26 010 (уголь)", 620)]
r = add_record("SERVICE", "ТО: масло, масляный и салонный фильтры", dt, o, 550 + 3160, "Автосервис «Мотор»",
               notes="Мастер сказал: передние колодки ~30%, к осени менять.", laborCost=550.0, paymentMethod="Карта")
add_part(r, "Моторное масло", "Castrol EDGE 5W-30 LL", "15669E", "Автозапчасти «Деталь»", 2150.0, 4.5)
add_part(r, "Масляный фильтр", "MANN", "HU 7020 z", "Автозапчасти «Деталь»", 390.0, 1)
add_part(r, "Салонный фильтр", "MANN", "CUK 26 010", "Автозапчасти «Деталь»", 620.0, 1)
done(r, "oil", "cabin")
add_photo(r, work_order(1452, dt, o, works, pl, 3710))
add_photo(r, part_photo("MANN-FILTER", "HU 7020 z", (30, 110, 60)))
add_file(r["id"], simple_pdf("Work order 1452", ["Skoda Octavia A7 1.6 TDI", f"Odometer: {o} km", "Oil + filters", "Total: 3710 UAH"]),
         "zakaz-naryad-1452.pdf", "application/pdf", "Заказ-наряд (PDF)", r["createdAt"])

# ---------------- Диагностика: Check Engine, P2002 (сажевый фильтр)
dt = d("2026-02-14", 15)
o = odo_at(dt)
r = add_record("DIAG", "Диагностика: загорелся Check Engine", dt, o, 400, "Диагностика «Сканер»",
               notes="Ездил много по городу. Предложили регенерацию на трассе, если не уйдёт — принудительная.",
               laborCost=400.0, diagSystem="Двигатель", diagTool="VCDS", paymentMethod="Наличные")
codes.append({"id": nid(), "recordId": r["id"], "code": "P2002", "status": "CLEARED", "createdAt": r["createdAt"], "updatedAt": ms(d("2026-03-01"))})
codes.append({"id": nid(), "recordId": r["id"], "code": "P0299", "status": "PENDING", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]})
add_file(r["id"], ("VCDS Scan 2026-02-14\nVIN: TMBAG7NE5G0123456  Mileage: %d km\n\n01-Engine\n"
                   "  P2002 00 - Particulate Filter Efficiency Below Threshold  [ACTIVE]\n"
                   "  P0299 00 - Turbo/Supercharger Underboost  [intermittent]\n"
                   "Soot mass calc: 28.4 g  Soot mass meas: 31.0 g\nDistance since last regen: 1210 km\n" % o).encode(),
         "vcds-log-2026-02-14.txt", "text/plain", "Лог VCDS", r["createdAt"])
add_photo(r, scene("Check Engine на приборке", (40, 40, 50), (200, 140, 20)))
code_notes += [
    {"id": nid(), "code": "P2002", "vehicleId": "", "description": "Сажевый фильтр: эффективность ниже порога",
     "notes": "", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]},
    {"id": nid(), "code": "P0299", "vehicleId": "", "description": "Недостаточное давление наддува",
     "notes": "", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]},
    {"id": nid(), "code": "P2002", "vehicleId": V, "description": "",
     "notes": "Уходит после 30–40 км по трассе на 2500–3000 об/мин.", "createdAt": r["createdAt"], "updatedAt": r["createdAt"]},
]

# ---------------- Поездка в Румынию: виньетка, зелёная карта
dt = d("2026-07-17", 9)
r = add_record("OTHER", "Rovinieta (Румыния), 30 дней", dt, odo_at(dt), 0, "", notes="Купил онлайн на erovinieta.ro",
               currency="RON", amountOriginal=70.0, rate=9.25, paymentMethod="Карта")
r["cost"] = round(70.0 * 9.25, 2)
dt = d("2026-07-16", 12)
r = add_record("INSURANCE", "Зелёная карта на 15 дней", dt, odo_at(dt), 1150, "", paymentMethod="Карта")
add_photo(r, receipt("Страховая «Арсенал»", [("Зелена картка 15 днів", 1150)], 1150, dt))

# ---------------- Тормоза (апрель 2026)
dt = d("2026-04-25", 11)
o = odo_at(dt)
r = add_record("REPAIR", "Передние тормозные колодки и диски", dt, o, 1200 + 1450 + 3400, "Автосервис «Мотор»",
               laborCost=1200.0, paymentMethod="Карта", notes="Диски были с бортиком 1,5 мм.")
add_part(r, "Колодки тормозные передние", "TRW", "GDB1550", "Exist.ua", 1450.0, 1, warranty=d("2027-04-25"))
add_part(r, "Диск тормозной передний", "ATE", "24.0125-0158.1", "Exist.ua", 1700.0, 2, warranty=d("2027-04-25"))
add_photo(r, part_photo("TRW", "GDB1550", (200, 30, 40)))
add_photo(r, part_photo("ATE", "24.0125-0158.1", (20, 70, 150)))
add_photo(r, receipt("Exist.ua", [("TRW GDB1550", 1450), ("ATE 24.0125-0158.1 x2", 3400)], 4850, dt - timedelta(days=4),
                     extra="Нова Пошта, ТТН 2045 0000 0000"))

# ---------------- Щётки, лампы — покупка
dt = d("2026-10-10", 17)
r = add_record("PARTS", "Щётки дворников и лампы", dt, odo_at(dt), 1180 + 640, "Автозапчасти «Деталь»", paymentMethod="Наличные")
add_part(r, "Щётки стеклоочистителя", "Bosch Aerotwin", "A297S", "Автозапчасти «Деталь»", 1180.0, 1)
add_part(r, "Лампа ближнего света", "Philips X-tremeVision", "H7 12972XV+", "Автозапчасти «Деталь»", 640.0, 2)
add_photo(r, receipt("Автозапчасти «Деталь»", [("Bosch Aerotwin A297S", 1180), ("Philips H7 XV+ (2 шт)", 640)], 1820, dt, "Наличные"))
M["wipers"]["lastDoneDate"] = r["date"]

# ---------------- Шиномонтаж: осень/весна
for s, title, cost in [("2026-04-05", "Переобувка на лето", 800), ("2026-11-14", "Переобувка на зиму + балансировка", 950)]:
    dt = d(s, 9, 30)
    r = add_record("TIRES", title, dt, odo_at(dt), cost, "Шиномонтаж «Колесо»", laborCost=float(cost), paymentMethod="Наличные")
    if PHOTOS:
        add_photo(r, scene(title, (60, 60, 70), (20, 20, 25)))

# ---------------- Аккумулятор (январь 2026)
dt = d("2026-01-09", 8)
o = odo_at(dt)
r = add_record("PARTS", "Аккумулятор (старый не завёл на морозе)", dt, o, 4350, "Автозапчасти «Деталь»", paymentMethod="Карта",
               notes="Старый Varta 2019 года сдал в зачёт (−300 грн).")
add_part(r, "Аккумулятор", "Varta Blue Dynamic", "D59 560 409 054", "Автозапчасти «Деталь»", 4350.0, 1, warranty=d("2028-01-09"))
add_photo(r, part_photo("VARTA", "D59 60Ah 540A", (20, 60, 140)))
add_photo(r, receipt("Автозапчасти «Деталь»", [("Varta Blue D59 60Ah", 4650), ("Зачёт старого АКБ", -300)], 4350, dt,
                     extra="Гарантия 24 месяца"))

# ---------------- ТО №2 (ноябрь 2026) + все фильтры
dt = d("2026-11-21", 10)
o = odo_at(dt)
r = add_record("SERVICE", "ТО: масло, все фильтры, тормозная жидкость", dt, o, 1350 + 2290 + 410 + 680 + 720 + 980 + 350, "Автосервис «Мотор»",
               laborCost=1350.0, paymentMethod="Карта")
add_part(r, "Моторное масло", "Castrol EDGE 5W-30 LL", "15669E", "Автозапчасти «Деталь»", 2290.0, 4.5)
add_part(r, "Масляный фильтр", "MANN", "HU 7020 z", "Автозапчасти «Деталь»", 410.0, 1)
add_part(r, "Салонный фильтр", "MANN", "CUK 26 010", "Автозапчасти «Деталь»", 680.0, 1)
add_part(r, "Воздушный фильтр", "MANN", "C 27 009", "Автозапчасти «Деталь»", 720.0, 1)
add_part(r, "Топливный фильтр", "MANN", "WK 820/17", "Автозапчасти «Деталь»", 980.0, 1)
add_part(r, "Тормозная жидкость DOT 4", "ATE", "03.9901-6202.2", "Автозапчасти «Деталь»", 350.0, 1)
done(r, "oil", "cabin", "air", "fuelf", "brakefl")
pl = [("Castrol EDGE 5W-30 LL, 4,5 л", 2290), ("MANN HU 7020 z", 410), ("MANN CUK 26 010", 680), ("MANN C 27 009", 720), ("MANN WK 820/17", 980), ("ATE DOT 4, 1 л", 350)]
add_photo(r, work_order(1733, dt, o, [("ТО-масло, 4 фильтра", 900), ("Прокачка тормозов", 450)], pl, 6780))
add_file(r["id"], simple_pdf("Work order 1733", ["Oil, 4 filters, brake fluid", f"Odometer: {o} km", "Total: 6780 UAH"]),
         "zakaz-naryad-1733.pdf", "application/pdf", "Заказ-наряд (PDF)", r["createdAt"])

# ---------------- Свист ремня → жалоба → ремонт
dt_c = d("2026-05-02", 8)
complaint_belt = {"id": nid(), "vehicleId": V, "text": "Свист из-под капота на холодную 1–2 минуты", "date": ms(dt_c),
                  "odometer": odo_at(dt_c), "resolved": True, "resolvedRecordId": None, "resolvedDate": None,
                  "notes": "", "createdAt": ms(dt_c), "updatedAt": ms(d("2026-05-16"))}
dt = d("2026-05-16", 12)
o = odo_at(dt)
r = add_record("REPAIR", "Ремень генератора и натяжитель", dt, o, 700 + 2650, "Автосервис «Мотор»", laborCost=700.0,
               paymentMethod="Карта", notes="Натяжитель подклинивал.")
add_part(r, "Ремень поликлиновой", "Contitech", "6PK1153", "Автозапчасти «Деталь»", 650.0, 1)
add_part(r, "Натяжитель ремня", "INA", "534 0368 10", "Автозапчасти «Деталь»", 2000.0, 1, warranty=d("2027-05-16"))
complaint_belt.update(resolvedRecordId=r["id"], resolvedDate=r["date"])

# ---------------- Долив масла, мойки, штраф, осмотр
for s, l in [("2026-02-28", 0.4), ("2026-09-28", 0.5)]:
    dt = d(s, 19)
    r = add_record("OIL", f"Долив масла {l:g} л".replace(".", ","), dt, odo_at(dt), 0, notes="Castrol EDGE 5W-30 из остатков", liters=l)
    if PHOTOS:
        add_photo(r, scene("Щуп: уровень у MIN", (120, 100, 60), (60, 50, 30)))
for s in ["2026-01-17", "2026-03-14", "2026-05-23", "2026-07-25", "2026-09-19", "2026-11-28"]:
    dt = d(s, 14)
    r = add_record("WASH", "Мойка", dt, odo_at(dt), random.choice([250, 300, 350]), "Мойка «Блеск»", paymentMethod="Наличные")
    if PHOTOS:
        add_photo(r, scene("Чистая машина", (70, 130, 180), (30, 60, 100)))
dt = d("2026-08-22", 16)
r = add_record("FINE", "Штраф: превышение скорости (+24 км/ч)", dt, odo_at(dt), 340, "", paymentMethod="Карта",
               notes="Оплачено в Дії в течение 10 дней — 50% скидки.")
dt = d("2026-10-03", 13)
add_record("FINE", "Штраф: парковка в неположенном месте", dt, odo_at(dt), 255, "", paymentMethod="Карта",
           notes="Оплачено в Дії.")
dt = d("2026-12-12", 8)
add_record("INSPECTION", "Осмотр перед дорогой — без замечаний", dt, odo_at(dt), 0,
           notes="Проверено пунктов: 12 из 12. Замечаний нет.")
dt = d("2026-12-11", 12)
r = add_record("INSURANCE", "Зелёная карта на 21 день", dt, odo_at(dt), 1380, "", paymentMethod="Карта")
add_photo(r, receipt("Страховая «Арсенал»", [("Зелена картка 21 день", 1380)], 1380, dt))
dt = d("2026-12-13", 9)
r = add_record("OTHER", "Rovinieta (Румыния), 7 дней", dt, odo_at(dt), 0, "", notes="Купил онлайн на erovinieta.ro",
               currency="RON", amountOriginal=35.0, rate=9.4, paymentMethod="Карта")
r["cost"] = round(35.0 * 9.4, 2)
dt = d("2026-12-17", 16)
r = add_record("DIAG", "Диагностика: стук справа спереди", dt, odo_at(dt), 300, "Диагностика «Сканер»",
               notes="Стойка стабилизатора правая — люфт. Заменить в ближайшее время.", laborCost=300.0,
               diagSystem="Ходовая", diagTool="Подъёмник, осмотр", paymentMethod="Наличные")
dt = d("2026-08-06", 7, 30)
add_record("INSPECTION", "Осмотр перед дорогой — замечаний: 1", dt, odo_at(dt), 0,
           notes="Проверено пунктов: 12 из 12. Замечания: Давление в шинах.\nПодкачал задние до 2,3.")

# ---------------- ДТП во дворе (царапина бампера)
dt = d("2026-06-12", 18, 20)
o = odo_at(dt)
acc = add_record("ACCIDENT", "ДТП с BH 7788 AC, Измаил, двор ул. Комсомольской", dt, o, 0,
                 notes="Что случилось: при выезде задним ходом зацепили задний бампер.\n"
                       "Второй участник: Иван (демо), +380 00 000 00 00, BH 7788 AC, Renault Logan серый\n"
                       "Его страховая: ТАС, полис 000000000\nОформление: европротокол")
add_photo(acc, scene("Царапина на заднем бампере", (120, 130, 140), (60, 60, 70)))
add_photo(acc, scene("Общий вид, 2 машины", (110, 150, 120), (80, 90, 100)))
dt = d("2026-06-25", 11)
r = add_record("REPAIR", "Покраска заднего бампера (по страховке)", dt, odo_at(dt), 0, "Автосервис «Мотор»",
               notes="Оплатила страховая виновника по европротоколу. Мы ничего не платили.")

# ---------------- Страховка ОСАГО + документы
dt = d("2026-03-01", 12)
osago_rec = add_record("INSURANCE", "ОСАГО на год", dt, odo_at(dt), 2380, "", paymentMethod="Карта")
add_photo(osago_rec, receipt("Страховая «Арсенал»", [("ОСЦПВ, 1 рік", 2380)], 2380, dt))

documents, doc_photos = [], []


def add_doc(type_, title, number, issue, expiry, notes, img):
    doc = {"id": nid(), "vehicleId": V, "type": type_, "title": title, "number": number,
           "issueDate": ms(issue) if issue else None, "expiryDate": ms(expiry) if expiry else None,
           "notifyDays": 14, "notes": notes, "createdAt": ms(created0), "updatedAt": ms(created0)}
    documents.append(doc)
    if img:
        doc_photos.append({"id": nid(), "documentId": doc["id"], "fileName": img, "createdAt": ms(created0)})
    return doc


add_doc("Страховка (ОСАГО)", "Арсенал Страхование", "ЕР-000000000", d("2026-03-01"), d("2027-02-28"), "Электронный полис, проверка на mtsbu.ua",
        doc_card("Поліс ОСЦПВ", [("Номер", "ЕР-000000000"), ("Страховик", "Арсенал (демо)"), ("Діє до", "28.02.2027"), ("Авто", "BH 4521 KX")], (20, 90, 160)))
add_doc("Зелёная карта", "Арсенал Страхование", "UA/000/0000000", d("2026-12-11"), d("2026-12-31"), "На поездку в Румынию",
        doc_card("Green Card", [("Номер", "UA/000/0000000"), ("Країни", "RO, MD"), ("Діє до", "31.12.2026")], (30, 140, 70)))
add_doc("Техпаспорт", "Свидетельство о регистрации", "ВХА 000000", d("2024-12-17") if LONG else d("2025-12-19"), None, "",
        doc_card("Свідоцтво про реєстрацію", [("Серія, номер", "ВХА 000000"), ("Номер", "BH 4521 KX"), ("VIN", "TMBAG7NE5G0123456")], (90, 70, 140)))
add_doc("Водительские права", "", "ВХТ 000000", d("2021-05-12"), d("2051-05-12"), "", None)
doc_ext = add_doc("Другое", "Огнетушитель", "", d("2021-11-01"), d("2026-11-01"), "Срок годности на баллоне", None)

# Файл к документу — сканы в PDF
add_file(documents[0]["id"], simple_pdf("OSAGO policy (demo)", ["Policy EP-000000000", "Valid till 28.02.2027"]),
         "polis-osago.pdf", "application/pdf", "Полис PDF", ms(created0))

# ---------------- Шины
tires = [
    {"id": nid(), "vehicleId": V, "season": "SUMMER", "brand": "Michelin", "model": "Primacy 4", "size": "205/55 R16",
     "dotYear": 2022, "storage": "Гараж, на стеллаже", "treadMm": 5.5, "installed": False,
     "installedDate": None, "installedOdometer": None, "kmDriven": 16800, "notes": "Купил вместе с машиной",
     "createdAt": ms(created0), "updatedAt": ms(d("2026-11-14"))},
    {"id": nid(), "vehicleId": V, "season": "WINTER", "brand": "Nokian", "model": "WR Snowproof", "size": "205/55 R16",
     "dotYear": 2023, "storage": "", "treadMm": 6.8, "installed": True,
     "installedDate": ms(d("2026-11-14", 9, 30)), "installedOdometer": odo_at(d("2026-11-14")), "kmDriven": 5200,
     "notes": "", "createdAt": ms(created0), "updatedAt": ms(d("2026-11-14"))},
]

# ---------------- Жалобы
complaints = [
    complaint_belt,
    {"id": nid(), "vehicleId": V, "text": "Стук справа спереди на ямах", "date": ms(d("2026-10-30")),
     "odometer": odo_at(d("2026-10-30")), "resolved": False, "resolvedRecordId": None, "resolvedDate": None,
     "notes": "Похоже на стойку стабилизатора", "createdAt": ms(d("2026-10-30")), "updatedAt": ms(d("2026-10-30"))},
    {"id": nid(), "vehicleId": V, "text": "Осмотр: Давление в шинах", "date": ms(d("2026-08-06")),
     "odometer": odo_at(d("2026-08-06")), "resolved": True, "resolvedRecordId": None, "resolvedDate": ms(d("2026-08-06")),
     "notes": "Подкачал сам", "createdAt": ms(d("2026-08-06")), "updatedAt": ms(d("2026-08-06"))},
]

# ---------------- Показания пробега (без заправки)
odometers = [{"id": nid(), "vehicleId": V, "date": ms(d("2026-12-20", 20)), "odometer": LAST_ODO + 140, "createdAt": ms(d("2026-12-20", 20))}]

# ---------------- Одна запись, внесённая задним числом (для «проверяемой истории»)
for r in records:
    if r["title"].startswith("Покраска"):
        r["createdAt"] = r["updatedAt"] = ms(d("2026-07-20"))

records.sort(key=lambda r: r["date"])

data = {
    "format": "avtojournal-backup", "formatVersion": 4, "appVersion": "test-year", "exportedAt": ms(NOW),
    "vehicles": [vehicle], "records": records, "photos": photos, "reminders": [],
    "parts": parts, "maintenance": list(M.values()), "documents": documents, "documentPhotos": doc_photos,
    "tires": tires, "odometerReadings": odometers, "places": place_rows, "attachments": attachments,
    "recordCodes": codes, "codeNotes": code_notes, "complaints": complaints,
}

out_dir = ARGS[0] if ARGS else "."
path = f"{out_dir}/AvtoJournal_test_{'2years' if LONG else 'year'}{'_photos' if PHOTOS else ''}.zip"
with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("data.json", json.dumps(data, ensure_ascii=False, indent=1))
    for n, b in images.items():
        z.writestr("photos/" + n, b)
    for n, b in files.items():
        z.writestr("files/" + n, b)

by_type = {}
for r in records:
    by_type[r["type"]] = by_type.get(r["type"], 0) + 1
print(path)
print("records", len(records), by_type)
print("photos", len(photos), "docPhotos", len(doc_photos), "images", len(images), "files", len(files))
print("parts", len(parts), "maintenance", len(M), "documents", len(documents), "tires", len(tires),
      "places", len(place_rows), "codes", len(codes), "complaints", len(complaints), "last odo", LAST_ODO)
