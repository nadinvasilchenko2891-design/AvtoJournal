# Сервер АвтоЖурнала

FastAPI + PostgreSQL/PostGIS. Работает на сервере как служба `avtojournal.service`
за Apache: `https://api.avtojournal.shop` → `127.0.0.1:8200`.

| Адрес | Что |
|---|---|
| `GET /health` | жив ли сервер, сколько мест в базе, когда была загрузка |
| `GET /v1/kinds` | виды мест, специализации СТО, виды топлива |
| `GET /v1/places/nearby?lat=&lon=&radius_km=10&kinds=fuel,tyres` | места рядом, ближайшие первыми |
| `GET /v1/places/bbox?s=&w=&n=&e=&kinds=` | места в видимой части карты |
| `GET /v1/places/{id}` | одно место |
| `/docs` | описание API |

Места берутся из OpenStreetMap раз в неделю (`avtojournal-osm.timer`).
Регион — переменная `OSM_BBOX="юг,запад,север,восток"` в `/home/avtojournal/.env`
(по умолчанию Измаил, Рени, Килия, Болград).

Установка: `deploy/install.sh`, обновление: `deploy/update.sh`.
