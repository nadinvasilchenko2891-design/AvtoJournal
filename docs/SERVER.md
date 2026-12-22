# SERVER.md — устройство сервера

Читать перед любой правкой в `server/`. Правила безопасности и границы — в CLAUDE.md.

- Модули: `main.py` (эндпоинты), `parts.py` (запросы запчастей магазинам, прайсы), `masters.py` (запись к мастерам, график, бот мастера), `cabinet.py` + `cabinet_html.py` (кабинет /mini/cabinet), `telegram.py`, `edits.py` (правки карты, авторизация устройств).
- Авторизация приложения: заголовки `X-Device-Id` / `X-Device-Secret` (= `settings.tgDeviceId/tgSecret`), `edits.check_device`. Telegram-чат водителя — `tg_devices.device_id`.
- Мини-приложения: заголовок `X-Tg-Init` (Telegram initData, HMAC: key=HMAC("WebAppData", token)), `masters.check_init_data`.
- Порядок в вебхуке: callbacks masters → parts → edits; сообщения masters → parts → telegram (masters первым: parts ловит «/invite» как префикс).
- Фоновые циклы в lifespan: `parts.weekly_loop`, `masters.loop` (раз в 10 мин: утренняя сводка 7:30, напоминание 18:00); выключены при `PARTS_WEEKLY=0`.
- asyncpg: jsonb приходит строкой (`json.loads` + isinstance), числа в numeric — через `Decimal`.
- Один чат может быть сразу магазином и мастером (у владельца так): `masters.handle_update` отдаёт в parts прайсы, ответы с ценой (`shops.await_request`) и непонятый текст; `/pause` действует на обе роли.
- Кнопки-переключатели с ✓ перерисовывать через `masters._redraw` (editMessageText по message_id из callback), не слать новое сообщение.
- Выключено (`off`) = полная тишина для партнёров: бот отвечает «на паузе», нет итогов/сводок/напоминаний, кабинет без этой роли, водительские запросы/записи → 403 (с 0.7.4).
- Вкладка «Админ» в кабинете (`app/admin.py`, `/v1/cab/admin/*`, с 0.7.5): только `TELEGRAM_ADMIN_CHAT_ID` (подпись initData + номер). Состояние (версия, копия, диск, сертификат через TLS к своему домену, сутки), карта «Обновить сейчас» (импорт OSM в процессе сервера, не чаще раза в 10 мин, итог — сообщением), разделы parts/masters on|pilot|off с подтверждением, ссылки-приглашения, правки карты принять/отклонить/заблокировать (сообщение в чате помечается «в кабинете»).
- Админ-команды бота: `/invite` (магазин), `/invite_master`, `/masters on|pilot|off`, `/cabinet_menu` (кнопка «Кабинет» всем партнёрам).

## Обслуживание
- Копия базы: `deploy/backup.sh` + `avtojournal-backup.timer` (каждую ночь ~03:40, 14 копий в `/home/avtojournal/backups`, формат pg_dump custom; восстановление — команда в шапке backup.sh). Таймер включает `update.sh`. Работает с 17.12 (первая копия 56K). Копия пока только на том же сервере. backup.sh пишет `backups/last_status.json`; при ошибке шлёт админу сообщение (`python -m app.ops notify`).
- `app/ops.py`: утренняя сводка админу после 8:00 Киев раз в день (флаг `app_flags.ops_report`) — с 0.7.6 ТОЛЬКО при поводе (`ops.alerts`: копия не сделана/старше 36 ч, мало места, сертификат < 14 дн., правки на проверке); иначе молчит. Вызывается из `masters.loop`.
- Сертификат `api.avtojournal.shop`: Let's Encrypt, authenticator/installer = apache, certbot.timer включён. 17.12: до 08.03.2027, пробное продление успешно (первый запуск без --cert-name дал разовый failure, повтор — success).
- Смена токена бота: вебхук-секрет и проверка мини-приложений выводятся из токена — после смены и рестарта всё подхватывается само, люди переподключаться НЕ должны (chat_id не меняется).
- Отчёты об ошибках: `CrashLog` (файл + exit reasons) → `CrashPrompt` в MainActivity по `settings.crashMode` (ask/auto/never) → `CrashSender` POST `/v1/crash` (без авторизации). Сервер `crashes.py`: склейка по сигнатуре (ошибка + первое место в com.avtojournal) и версии, одно сообщение владельцу с «Полный текст»/«Исправлено», лимит 30/сутки с IP, хранение 90 дней.
