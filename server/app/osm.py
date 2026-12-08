"""
Автомобильные места из OpenStreetMap: что берём и как раскладываем по полочкам.

Чистые функции (без сети и базы) — их проверяют тесты.
"""
from __future__ import annotations

from dataclasses import dataclass, field

# Регион по умолчанию: Измаил и окрестности (Рени, Килия, Болград) — юг, запад, север, восток.
DEFAULT_BBOX = (45.15, 28.20, 45.75, 29.75)

# Виды мест в приложении. Порядок = порядок фильтров на карте.
KINDS = {
    "fuel": "АЗС",
    "charging": "Зарядка",
    "car_repair": "СТО",
    "tyres": "Шиномонтаж",
    "car_wash": "Мойка",
    "car_parts": "Запчасти",
    "car_dealer": "Автосалон",
    "inspection": "Техосмотр",
    "border": "Пункт пропуска",
}

# Специализации СТО из тегов service:vehicle:* → понятные слова
SERVICES = {
    "diesel": "дизель",
    "tyres": "шины",
    "electrical": "автоэлектрик",
    "glass": "стёкла",
    "body_repair": "кузовной ремонт",
    "painting": "покраска",
    "air_conditioning": "кондиционеры",
    "wheel_alignment": "развал-схождение",
    "transmission": "коробки передач",
    "oil_change": "замена масла",
    "brakes": "тормоза",
    "batteries": "аккумуляторы",
    "diagnostics": "диагностика",
    "suspension": "ходовая",
    "car_parts": "запчасти",
    "engine": "двигатель",
}

# Виды топлива на АЗС (fuel:*=yes)
FUELS = {
    "diesel": "ДТ",
    "octane_92": "А-92",
    "octane_95": "А-95",
    "octane_98": "А-98",
    "lpg": "Газ",
    "cng": "Метан",
    "adblue": "AdBlue",
}


def overpass_query(bbox: tuple[float, float, float, float] = DEFAULT_BBOX) -> str:
    s, w, n, e = bbox
    b = f"({s},{w},{n},{e})"
    return f"""[out:json][timeout:180];
(
  nwr["amenity"~"^(fuel|charging_station|car_wash|vehicle_inspection)$"]{b};
  nwr["shop"~"^(car_repair|tyres|car_parts|car)$"]{b};
  nwr["craft"="car_repair"]{b};
  nwr["barrier"="border_control"]{b};
);
out center tags;"""


def kind_of(tags: dict[str, str]) -> str | None:
    a, s = tags.get("amenity"), tags.get("shop")
    if a == "fuel":
        return "fuel"
    if a == "charging_station":
        return "charging"
    if a == "car_wash":
        return "car_wash"
    if a == "vehicle_inspection":
        return "inspection"
    if s == "tyres":
        return "tyres"
    if s == "car_repair" or tags.get("craft") == "car_repair":
        # шиномонтаж часто отмечают как СТО с одной услугой «шины»
        if tags.get("service:vehicle:tyres") == "yes" and not any(
            v == "yes" for k, v in tags.items() if k.startswith("service:vehicle:") and k != "service:vehicle:tyres"
        ):
            return "tyres"
        return "car_repair"
    if s == "car_parts":
        return "car_parts"
    if s == "car":
        return "car_dealer"
    if tags.get("barrier") == "border_control":
        return "border"
    return None


def _first(tags: dict[str, str], *keys: str) -> str:
    for k in keys:
        v = tags.get(k, "").strip()
        if v:
            return v
    return ""


def address_of(tags: dict[str, str]) -> str:
    street = _first(tags, "addr:street", "addr:place")
    house = tags.get("addr:housenumber", "").strip()
    city = _first(tags, "addr:city")
    # номер дома без улицы («22») ничего не говорит — не показываем
    parts = [p for p in [f"{street} {house}".strip() if street else "", city] if p]
    return ", ".join(parts)


@dataclass
class Place:
    id: str
    kind: str
    lat: float
    lon: float
    name: str = ""
    brand: str = ""
    phone: str = ""
    website: str = ""
    opening_hours: str = ""
    address: str = ""
    services: list[str] = field(default_factory=list)
    fuels: list[str] = field(default_factory=list)
    tags: dict[str, str] = field(default_factory=dict)


def parse_element(el: dict) -> Place | None:
    tags = el.get("tags") or {}
    kind = kind_of(tags)
    if kind is None:
        return None
    if "lat" in el and "lon" in el:
        lat, lon = el["lat"], el["lon"]
    elif "center" in el:
        lat, lon = el["center"]["lat"], el["center"]["lon"]
    else:
        return None
    services = [ru for k, ru in SERVICES.items() if tags.get(f"service:vehicle:{k}") == "yes"]
    fuels = [ru for k, ru in FUELS.items() if tags.get(f"fuel:{k}") == "yes"]
    if kind == "car_wash" and tags.get("self_service") == "yes":
        services.append("самообслуживание")
    if tags.get("opening_hours", "").strip() == "24/7":
        services.append("круглосуточно")
    return Place(
        id=f"osm:{el['type']}/{el['id']}",
        kind=kind,
        lat=float(lat),
        lon=float(lon),
        name=_first(tags, "name:ru", "name", "name:uk", "operator", "brand"),
        brand=_first(tags, "brand", "operator"),
        phone=_first(tags, "phone", "contact:phone", "phone:mobile", "contact:mobile"),
        website=_first(tags, "website", "contact:website", "url"),
        opening_hours=_first(tags, "opening_hours"),
        address=address_of(tags),
        services=services,
        fuels=fuels,
        tags=tags,
    )


def parse(data: dict) -> list[Place]:
    out: dict[str, Place] = {}
    for el in data.get("elements", []):
        p = parse_element(el)
        if p is not None:
            out[p.id] = p
    return list(out.values())
