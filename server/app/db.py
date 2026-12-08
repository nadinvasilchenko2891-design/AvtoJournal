"""База: подключение, схема, запись и поиск мест."""
from __future__ import annotations

import json
import os

import asyncpg

from .osm import Place

SCHEMA = """
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE IF NOT EXISTS places (
    id            text PRIMARY KEY,
    source        text NOT NULL DEFAULT 'osm',
    kind          text NOT NULL,
    name          text NOT NULL DEFAULT '',
    brand         text NOT NULL DEFAULT '',
    phone         text NOT NULL DEFAULT '',
    website       text NOT NULL DEFAULT '',
    opening_hours text NOT NULL DEFAULT '',
    address       text NOT NULL DEFAULT '',
    services      text[] NOT NULL DEFAULT '{}',
    fuels         text[] NOT NULL DEFAULT '{}',
    tags          jsonb NOT NULL DEFAULT '{}',
    geom          geography(Point, 4326) NOT NULL,
    seen_at       timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS places_geom_idx ON places USING gist (geom);
CREATE INDEX IF NOT EXISTS places_kind_idx ON places (kind);

CREATE TABLE IF NOT EXISTS imports (
    id          bigserial PRIMARY KEY,
    source      text NOT NULL,
    started_at  timestamptz NOT NULL,
    finished_at timestamptz NOT NULL DEFAULT now(),
    found       int NOT NULL,
    removed     int NOT NULL
);
"""


def database_url() -> str:
    url = os.environ.get("DATABASE_URL", "")
    if not url:
        raise RuntimeError("DATABASE_URL не задан (файл /home/avtojournal/.env)")
    return url


async def connect() -> asyncpg.Pool:
    pool = await asyncpg.create_pool(database_url(), min_size=1, max_size=5)
    async with pool.acquire() as c:
        await c.execute(SCHEMA)
    return pool


async def upsert_places(c: asyncpg.Connection, places: list[Place], source: str = "osm") -> None:
    rows = [
        (
            p.id, source, p.kind, p.name, p.brand, p.phone, p.website, p.opening_hours, p.address,
            p.services, p.fuels, json.dumps(p.tags, ensure_ascii=False), p.lon, p.lat,
        )
        for p in places
    ]
    await c.executemany(
        """
        INSERT INTO places (id, source, kind, name, brand, phone, website, opening_hours, address,
                            services, fuels, tags, geom, seen_at, updated_at)
        VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12::jsonb,
                ST_SetSRID(ST_MakePoint($13,$14),4326)::geography, now(), now())
        ON CONFLICT (id) DO UPDATE SET
            kind=EXCLUDED.kind, name=EXCLUDED.name, brand=EXCLUDED.brand, phone=EXCLUDED.phone,
            website=EXCLUDED.website, opening_hours=EXCLUDED.opening_hours, address=EXCLUDED.address,
            services=EXCLUDED.services, fuels=EXCLUDED.fuels, tags=EXCLUDED.tags, geom=EXCLUDED.geom,
            seen_at=now(),
            updated_at=CASE WHEN places.tags IS DISTINCT FROM EXCLUDED.tags OR NOT ST_Equals(places.geom::geometry, EXCLUDED.geom::geometry)
                            THEN now() ELSE places.updated_at END
        """,
        rows,
    )


async def remove_unseen(c: asyncpg.Connection, source: str, bbox: tuple[float, float, float, float], since) -> int:
    """Места, которых больше нет в OSM (закрылись/удалили), убираем — но только в обновлённом регионе."""
    s, w, n, e = bbox
    res = await c.execute(
        """
        DELETE FROM places
        WHERE source=$1 AND seen_at < $2
          AND ST_Intersects(geom::geometry, ST_MakeEnvelope($3,$4,$5,$6,4326))
        """,
        source, since, w, s, e, n,
    )
    return int(res.split()[-1])


FIELDS = """id, kind, name, brand, phone, website, opening_hours, address, services, fuels,
            ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon"""


def row_to_dict(r: asyncpg.Record) -> dict:
    d = dict(r)
    if "distance_m" in d and d["distance_m"] is not None:
        d["distance_m"] = round(d["distance_m"])
    return d


async def nearby(c: asyncpg.Connection, lat: float, lon: float, radius_m: float, kinds: list[str] | None, limit: int):
    rows = await c.fetch(
        f"""
        SELECT {FIELDS}, ST_Distance(geom, pt) AS distance_m
        FROM places, (SELECT ST_SetSRID(ST_MakePoint($2,$1),4326)::geography AS pt) q
        WHERE ST_DWithin(geom, pt, $3) AND ($4::text[] IS NULL OR kind = ANY($4))
        ORDER BY distance_m
        LIMIT $5
        """,
        lat, lon, radius_m, kinds, limit,
    )
    return [row_to_dict(r) for r in rows]


async def in_bbox(c: asyncpg.Connection, s: float, w: float, n: float, e: float, kinds: list[str] | None, limit: int):
    rows = await c.fetch(
        f"""
        SELECT {FIELDS}
        FROM places
        WHERE ST_Intersects(geom::geometry, ST_MakeEnvelope($2,$1,$4,$3,4326))
          AND ($5::text[] IS NULL OR kind = ANY($5))
        LIMIT $6
        """,
        s, w, n, e, kinds, limit,
    )
    return [row_to_dict(r) for r in rows]


async def get_place(c: asyncpg.Connection, place_id: str):
    r = await c.fetchrow(f"SELECT {FIELDS}, updated_at FROM places WHERE id=$1", place_id)
    return row_to_dict(r) if r else None
