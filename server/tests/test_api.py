"""Проверка API на настоящей базе PostGIS (в GitHub Actions). Без DATABASE_URL тест пропускается."""
import asyncio
import json
import os
from pathlib import Path

import pytest

pytestmark = pytest.mark.skipif(not os.environ.get("DATABASE_URL"), reason="нет базы")

DATA = json.loads((Path(__file__).parent / "fixture_overpass.json").read_text(encoding="utf-8"))


@pytest.fixture(scope="module")
def client():
    import asyncpg
    from fastapi.testclient import TestClient

    from app import db
    from app.main import app
    from app.osm import parse

    async def prepare():
        c = await asyncpg.connect(db.database_url())
        await c.execute(db.SCHEMA)
        await c.execute("DELETE FROM places")
        await db.upsert_places(c, parse(DATA))
        # повторная загрузка не плодит дубли
        await db.upsert_places(c, parse(DATA))
        await c.close()

    asyncio.run(prepare())
    with TestClient(app) as cl:
        yield cl


def test_health(client):
    r = client.get("/health").json()
    assert r["ok"] and r["places"] == 7 and r["postgis"].startswith("3")


def test_nearby_sorted_and_filtered(client):
    r = client.get("/v1/places/nearby", params={"lat": 45.35, "lon": 28.84, "radius_km": 5}).json()["items"]
    ids = [p["id"] for p in r]
    assert ids[0] == "osm:node/1"  # OKKO прямо в точке
    assert "osm:node/6" not in ids  # Рени — далеко
    assert all(a["distance_m"] <= b["distance_m"] for a, b in zip(r, r[1:]))
    fuel = client.get("/v1/places/nearby", params={"lat": 45.35, "lon": 28.84, "radius_km": 50, "kinds": "fuel"}).json()["items"]
    assert {p["id"] for p in fuel} == {"osm:node/1", "osm:node/6"}
    assert fuel[0]["fuels"] == ["ДТ", "Газ"]


def test_bbox_and_place(client):
    r = client.get("/v1/places/bbox", params={"s": 45.3, "w": 28.8, "n": 45.4, "e": 28.9, "kinds": "car_repair,tyres"}).json()["items"]
    assert {p["id"] for p in r} == {"osm:way/2", "osm:node/3"}
    p = client.get("/v1/places/osm:way/2").json()
    assert p["name"] == "Мотор" and p["services"] == ["дизель", "автоэлектрик"]
    assert client.get("/v1/places/osm:node/999").status_code == 404


def test_bad_requests(client):
    assert client.get("/v1/places/nearby", params={"lat": 45.35, "lon": 28.84, "kinds": "pizza"}).status_code == 400
    assert client.get("/v1/places/bbox", params={"s": 40, "w": 20, "n": 50, "e": 30}).status_code == 400
    assert client.get("/v1/kinds").json()["kinds"][0] == {"id": "fuel", "title": "АЗС"}


def test_remove_unseen():
    import asyncpg
    from datetime import datetime, timezone

    from app import db
    from app.osm import parse

    async def go():
        c = await asyncpg.connect(db.database_url())
        since = datetime.now(timezone.utc)
        # новый импорт видит всё, кроме мойки (закрылась)
        await db.upsert_places(c, [p for p in parse(DATA) if p.id != "osm:node/4"])
        removed = await db.remove_unseen(c, "osm", (45.15, 28.2, 45.75, 29.75), since)
        left = await c.fetchval("SELECT count(*) FROM places")
        await c.close()
        return removed, left

    removed, left = asyncio.run(go())
    assert (removed, left) == (1, 6)
