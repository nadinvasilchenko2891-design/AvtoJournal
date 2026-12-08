"""
Загрузка автомобильных мест из OpenStreetMap в базу.

Запуск вручную:  python -m app.import_osm
Регион можно задать переменной OSM_BBOX="юг,запад,север,восток" (по умолчанию — Измаил и окрестности).
Запускается раз в неделю таймером avtojournal-osm.timer.
"""
from __future__ import annotations

import asyncio
import os
import sys
from datetime import datetime, timezone

import asyncpg
import httpx

from . import db
from .osm import DEFAULT_BBOX, overpass_query, parse

OVERPASS_URLS = [
    "https://overpass-api.de/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
]
ROUNDS = 3          # публичные серверы иногда перегружены — пробуем несколько кругов
PAUSE_SECONDS = 30
USER_AGENT = "AvtoJournal/1.0 (+https://avtojournal.shop)"


def bbox_from_env() -> tuple[float, float, float, float]:
    raw = os.environ.get("OSM_BBOX", "").strip()
    if not raw:
        return DEFAULT_BBOX
    s, w, n, e = (float(x) for x in raw.split(","))
    return (s, w, n, e)


async def fetch(bbox) -> dict:
    query = overpass_query(bbox)
    last: Exception | None = None
    async with httpx.AsyncClient(timeout=240, headers={"User-Agent": USER_AGENT}) as client:
        for rnd in range(ROUNDS):
            for url in OVERPASS_URLS:
                try:
                    r = await client.post(url, data={"data": query})
                    r.raise_for_status()
                    data = r.json()
                    if "elements" not in data:
                        raise ValueError("ответ без списка мест")
                    print(f"Ответил {url}")
                    return data
                except Exception as e:  # пробуем следующий сервер
                    last = e
                    print(f"Overpass {url}: {str(e)[:150]}", file=sys.stderr)
            if rnd < ROUNDS - 1:
                await asyncio.sleep(PAUSE_SECONDS)
    raise RuntimeError(f"OpenStreetMap недоступен: {last}")


async def run() -> int:
    bbox = bbox_from_env()
    started = datetime.now(timezone.utc)
    data = await fetch(bbox)
    places = parse(data)
    if not places:
        # пустой ответ — скорее сбой, чем «всё закрылось»: ничего не удаляем
        print("OpenStreetMap вернул 0 мест — база не изменена", file=sys.stderr)
        return 1
    conn = await asyncpg.connect(db.database_url())
    try:
        await conn.execute(db.SCHEMA)
        async with conn.transaction():
            await db.upsert_places(conn, places)
            removed = await db.remove_unseen(conn, "osm", bbox, started)
            await conn.execute(
                "INSERT INTO imports (source, started_at, found, removed) VALUES ('osm', $1, $2, $3)",
                started, len(places), removed,
            )
    finally:
        await conn.close()
    by_kind: dict[str, int] = {}
    for p in places:
        by_kind[p.kind] = by_kind.get(p.kind, 0) + 1
    print(f"Загружено мест: {len(places)}, убрано закрытых: {removed}. По видам: {by_kind}")
    return 0


if __name__ == "__main__":
    sys.exit(asyncio.run(run()))
