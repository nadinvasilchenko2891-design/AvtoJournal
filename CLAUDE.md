# CLAUDE.md — АвтоЖурнал

Читать в начале каждой сессии. Обновлять после каждого релиза (раздел «Состояние» и «Журнал релизов»).

## Проект
- **Приложение**: Android «АвтоЖурнал» — журнал обслуживания авто. Kotlin, Compose Material3, Room, kotlinx-serialization, WorkManager, MapLibre (OpenFreeMap). Пакет `com.avtojournal`, код в `app/src/main/java/com/avtojournal`.
- **Сервер**: FastAPI + PostgreSQL/PostGIS на Contabo VPS, `https://api.avtojournal.shop`. Код в `server/app`.
- **Telegram-бот**: @AvtoJournal_bot (магазины запчастей, мастера/СТО, уведомления водителю, мини-приложения).
- Пользователь — владелец проекта, общается по-русски с телефона: отвечать кратко, простым языком.

## Порядок работы (обязательно)
1. Обсудить изменение.
2. Нарисовать макет на холсте (артефакт slug `aceaefd9-2c05-4221-8156-839d5a8e1d26`; на холсте держать только последнюю доску; генераторы досок — локально `/home/claude/gen/v*.py`, файлы — `/home/claude/design/project`).
3. Получить согласие пользователя.
4. Реализовать.
5. Прогнать CI (робот-тесты).
6. Релиз: push в ветку `v4`, затем `git push origin v4:main`; сообщить номер «Build APK #N» (артефакт `AvtoJournal-apk`) и команду обновления сервера.

## Ветки и CI
- Рабочая ветка `v4`, релиз — `v4:main`.
- `.github/workflows/build.yml` — сборка APK + юнит-тесты + робот на эмуляторе (`UiFlowTest`).
- `.github/workflows/server.yml` — pytest на PostGIS (env `PARTS_WEEKLY=0`).
- Версия приложения: `app/build.gradle.kts` (`versionCode`, `versionName`). Версия сервера: `VERSION` в `server/app/main.py`.

## Сервер: обновление и безопасность
- Обновление (команды для пользователя — только ASCII):
  `bash /home/avtojournal/app/server/deploy/update.sh` → должно напечатать `OK: server is up` и версию.
- Секреты только в `/home/avtojournal/.env` (токен бота и т.п.). Никогда не печатать, не коммитить.
- Ранее токен бота засветился в чате — пользователя просили отозвать (подтверждения не было).
- На VPS висит «System restart required» — предложить перезагрузку.

## Устройство сервера
- Модули: `main.py` (эндпоинты), `parts.py` (запросы запчастей магазинам, прайсы), `masters.py` (запись к мастерам, график, бот мастера), `cabinet.py` + `cabinet_html.py` (кабинет /mini/cabinet), `telegram.py`, `edits.py` (правки карты, авторизация устройств).
- Авторизация приложения: заголовки `X-Device-Id` / `X-Device-Secret` (= `settings.tgDeviceId/tgSecret`), `edits.check_device`. Telegram-чат водителя — `tg_devices.device_id`.
- Мини-приложения: заголовок `X-Tg-Init` (Telegram initData, HMAC: key=HMAC("WebAppData", token)), `masters.check_init_data`.
- Порядок в вебхуке: callbacks masters → parts → edits; сообщения masters → parts → telegram (masters первым: parts ловит «/invite» как префикс).
- Фоновые циклы в lifespan: `parts.weekly_loop`, `masters.loop` (раз в 10 мин: утренняя сводка 7:30, напоминание 18:00); выключены при `PARTS_WEEKLY=0`.
- asyncpg: jsonb приходит строкой (`json.loads` + isinstance), числа в numeric — через `Decimal`.
- Один чат может быть сразу магазином и мастером (у владельца так): `masters.handle_update` отдаёт в parts прайсы, ответы с ценой (`shops.await_request`) и непонятый текст; `/pause` действует на обе роли.
- Админ-команды бота: `/invite` (магазин), `/invite_master`, `/masters on|pilot|off`, `/cabinet_menu` (кнопка «Кабинет» всем партнёрам).

## Устройство приложения
- Общие стили: `ui/Common.kt` (Palette, IconTile), `StatusColors`, `Health`, классификатор `ItemKind`.
- Иконки material: только явные импорты (скрипт `/tmp/addimp.py file Icon1 Icon2`); wildcard нельзя — `filled.*` перекрывает List/Map.
- Запчасти: `data/PartsLogic.kt`, `ui/parts/PartsScreens.kt`. Мастера: `data/MastersLogic.kt` (+ `MastersApi`), `ui/masters/MastersScreens.kt` (+ `MasterImport`).
- Экран машины `ui/vehicle/VehicleDetailScreen.kt`: «Назад» по истории разделов; баннер «Мастер: работа выполнена → В журнал»; в Плане — «рекомендовано мастером».
- Перенесённые в журнал отметки мастеров — `AppSettings.importedBookings` (`booking:ID`).

## Окружение агента
- Локальная копия: `/home/claude/avtojournal`. Сеть для пакетов выключена; иконки — из `/home/claude/google/material-design-icons`.
- Запуск CI и ожидание: `WF=build.yml|server.yml BR=v4 bash /tmp/runwf.sh` (логи падений — `/tmp/last_fail_${WF}.log`). Скрипты в /tmp могут пропасть между сессиями — тогда через `gh run`.

## Состояние (11.12.2026)
- Приложение **4.18.0** (versionCode 27), Build APK **#117**. Сервер **0.7.1** (0.7.0 задеплоен; 0.7.1 — ждёт update.sh), `/cabinet_menu` выполнен (1 партнёр).
- Готово: запросы запчастей магазинам (варианты до 3, аналоги через «Кросс-номера», прайсы xlsx/csv); запись к мастеру (сборки 1–2: график недели + конкретные даты, задержки 30/60/120/своё, «Закончил», «Уехал до…», доп. работа с согласованием и фото, «Готово» → журнал, оценка); кабинет партнёра (магазин/мастер) и основа кабинета водителя; мастера на карте.
- Дальше / отложено: несколько мастеров в одном СТО; доработка кабинета; идеи бота (зимняя резина, рост расхода, гарантия, поездки, цена топлива, проверенная история, пробег одним ответом); будущее приложение для iPhone (кабинет водителя — его основа).

## Журнал релизов
| Build | Версия | Сервер | Что |
|---|---|---|---|
| #103 | 4.15.0 | 0.5.0 | Яркий стиль и иконки; запросы запчастей магазинам |
| #108 | 4.16.0 | — | Запросы по машине; до 3 вариантов; аналоги; «Назад» по разделам |
| #111 | 4.17.0 | 0.6.0 | Запись к мастеру (сборка 1) + уведомления в Telegram |
| — | — | 0.7.1 | Мастер+магазин в одном чате |
| #117 | 4.18.0 | 0.7.0 | Сборка 2 мастера, кабинет партнёра, «Готово» → журнал, мастера на карте |
