import json
from pathlib import Path

from app.osm import kind_of, overpass_query, parse

DATA = json.loads((Path(__file__).parent / "fixture_overpass.json").read_text(encoding="utf-8"))


def test_parse_kinds_and_fields():
    places = {p.id: p for p in parse(DATA)}
    # скамейка и отношение без координат отброшены
    assert set(places) == {f"osm:{t}/{i}" for t, i in [("node", 1), ("way", 2), ("node", 3), ("node", 4), ("node", 5), ("node", 6), ("node", 9)]}
    okko = places["osm:node/1"]
    assert okko.kind == "fuel"
    assert okko.fuels == ["ДТ", "Газ"]
    assert "круглосуточно" in okko.services
    assert okko.address == "вулиця Клушина 10, Ізмаїл"
    motor = places["osm:way/2"]
    assert motor.kind == "car_repair" and (motor.lat, motor.lon) == (45.355, 28.83)
    assert motor.services == ["дизель", "автоэлектрик"]
    assert motor.phone == "+380671234567"
    assert places["osm:node/3"].kind == "tyres"  # СТО только с шинами = шиномонтаж
    assert places["osm:node/4"].services == ["самообслуживание"]
    assert places["osm:node/5"].name == "Деталь"
    assert places["osm:node/9"].kind == "border"


def test_kind_of_unknown():
    assert kind_of({"amenity": "cafe"}) is None
    assert kind_of({"shop": "car"}) == "car_dealer"


def test_query_has_bbox():
    q = overpass_query((1.0, 2.0, 3.0, 4.0))
    assert "(1.0,2.0,3.0,4.0)" in q and "out center tags" in q
