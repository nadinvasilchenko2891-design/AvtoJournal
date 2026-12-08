"""
Сервер АвтоЖурнала.

Сейчас: карта автомобильных мест (из OpenStreetMap).
Дальше здесь же: правки мест от водителей, цены, Telegram-бот, облачная синхронизация.
"""
from __future__ import annotations

from contextlib import asynccontextmanager

from fastapi import FastAPI, HTTPException, Query

from . import db
from .osm import FUELS, KINDS, SERVICES

VERSION = "0.1.0"


@asynccontextmanager
async def lifespan(app: FastAPI):
    app.state.pool = await db.connect()
    yield
    await app.state.pool.close()


app = FastAPI(title="АвтоЖурнал API", version=VERSION, lifespan=lifespan, docs_url="/docs", redoc_url=None)


def parse_kinds(kinds: str | None) -> list[str] | None:
    if not kinds:
        return None
    out = [k.strip() for k in kinds.split(",") if k.strip()]
    bad = [k for k in out if k not in KINDS]
    if bad:
        raise HTTPException(400, f"Неизвестные виды мест: {', '.join(bad)}")
    return out or None


@app.get("/")
async def root():
    return {"service": "АвтоЖурнал API", "version": VERSION, "docs": "/docs"}


@app.get("/health")
async def health():
    async with app.state.pool.acquire() as c:
        postgis = await c.fetchval("SELECT postgis_version()")
        places = await c.fetchval("SELECT count(*) FROM places")
        last = await c.fetchrow("SELECT finished_at, found FROM imports ORDER BY id DESC LIMIT 1")
    return {
        "ok": True,
        "version": VERSION,
        "postgis": postgis,
        "places": places,
        "last_import": {"at": last["finished_at"].isoformat(), "found": last["found"]} if last else None,
    }


@app.get("/v1/kinds")
async def kinds():
    """Виды мест, специализации СТО и виды топлива — для фильтров на карте."""
    return {
        "kinds": [{"id": k, "title": t} for k, t in KINDS.items()],
        "services": list(SERVICES.values()) + ["самообслуживание", "круглосуточно"],
        "fuels": list(FUELS.values()),
    }


@app.get("/v1/places/nearby")
async def places_nearby(
    lat: float = Query(..., ge=-90, le=90),
    lon: float = Query(..., ge=-180, le=180),
    radius_km: float = Query(10, gt=0, le=100),
    kinds: str | None = Query(None, description="через запятую: fuel,tyres,car_repair…"),
    limit: int = Query(100, ge=1, le=500),
):
    """Места рядом с точкой, ближайшие первыми."""
    async with app.state.pool.acquire() as c:
        items = await db.nearby(c, lat, lon, radius_km * 1000, parse_kinds(kinds), limit)
    return {"items": items}


@app.get("/v1/places/bbox")
async def places_bbox(
    s: float = Query(..., ge=-90, le=90),
    w: float = Query(..., ge=-180, le=180),
    n: float = Query(..., ge=-90, le=90),
    e: float = Query(..., ge=-180, le=180),
    kinds: str | None = None,
    limit: int = Query(500, ge=1, le=2000),
):
    """Места в видимой части карты."""
    if s >= n or w >= e:
        raise HTTPException(400, "Неверная область карты")
    if (n - s) * (e - w) > 4:  # примерно 200×150 км — дальше карта должна приблизиться
        raise HTTPException(400, "Слишком большая область — приблизьте карту")
    async with app.state.pool.acquire() as c:
        items = await db.in_bbox(c, s, w, n, e, parse_kinds(kinds), limit)
    return {"items": items}


@app.get("/v1/places/{place_id:path}")
async def place(place_id: str):
    async with app.state.pool.acquire() as c:
        p = await db.get_place(c, place_id)
    if not p:
        raise HTTPException(404, "Место не найдено")
    return p
