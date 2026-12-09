"""
Telegram-бот @AvtoJournal_bot: копии данных приложения приходят владельцу в Telegram.

Как привязывается телефон:
  1. Приложение придумывает себе device_id и секрет, отправляет их на /v1/tg/link.
  2. Сервер отвечает одноразовой ссылкой t.me/AvtoJournal_bot?start=<код> (живёт 30 минут).
  3. Человек нажимает «Старт» в Telegram → бот получает «/start <код>» → запоминает chat_id.
Копия (/v1/tg/backup) идёт транзитом: сервер сразу отправляет файл в Telegram и нигде его не хранит.
"""
from __future__ import annotations

import hashlib
import hmac
import os
import secrets
from datetime import datetime, timedelta, timezone

import asyncpg
import httpx

SCHEMA = """
CREATE TABLE IF NOT EXISTS tg_devices (
    device_id    text PRIMARY KEY,
    secret_hash  text NOT NULL,
    link_code    text UNIQUE,
    code_expires timestamptz,
    chat_id      bigint,
    tg_name      text NOT NULL DEFAULT '',
    created_at   timestamptz NOT NULL DEFAULT now(),
    linked_at    timestamptz,
    last_backup  timestamptz,
    backups      int NOT NULL DEFAULT 0
);
"""

CODE_TTL = timedelta(minutes=30)
MAX_BACKUP_BYTES = 48 * 1024 * 1024        # Telegram принимает от бота файлы до 50 МБ
MIN_BACKUP_INTERVAL = timedelta(seconds=60)  # защита от случайной «очереди» отправок


def token() -> str:
    return os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()


def bot_username() -> str:
    return os.environ.get("TELEGRAM_BOT_USERNAME", "AvtoJournal_bot").strip()


def public_url() -> str:
    return os.environ.get("PUBLIC_URL", "https://api.avtojournal.shop").rstrip("/")


def webhook_secret() -> str:
    """Секрет для заголовка вебхука — производный от токена, отдельной настройки не нужно."""
    return hashlib.sha256(("aj-webhook:" + token()).encode()).hexdigest()[:48]


def hash_secret(s: str) -> str:
    return hashlib.sha256(s.encode()).hexdigest()


def now() -> datetime:
    return datetime.now(timezone.utc)


# ---------------- обращения к Telegram (подменяются в тестах) ----------------

class TelegramApi:
    def __init__(self, tok: str):
        self.base = f"https://api.telegram.org/bot{tok}"

    async def call(self, method: str, **data) -> dict:
        async with httpx.AsyncClient(timeout=30) as c:
            r = await c.post(f"{self.base}/{method}", json=data)
            return r.json()

    async def send_message(self, chat_id: int, text: str) -> dict:
        return await self.call("sendMessage", chat_id=chat_id, text=text, parse_mode="HTML", disable_web_page_preview=True)

    async def send_document(self, chat_id: int, filename: str, content: bytes, caption: str) -> dict:
        async with httpx.AsyncClient(timeout=120) as c:
            r = await c.post(
                f"{self.base}/sendDocument",
                data={"chat_id": str(chat_id), "caption": caption[:1000], "parse_mode": "HTML"},
                files={"document": (filename, content, "application/zip")},
            )
            return r.json()

    async def set_webhook(self, url: str, secret: str) -> dict:
        return await self.call(
            "setWebhook", url=url, secret_token=secret, allowed_updates=["message", "callback_query"], drop_pending_updates=False,
        )

    async def send_buttons(self, chat_id: int, text: str, buttons: list) -> dict:
        return await self.call(
            "sendMessage", chat_id=chat_id, text=text, parse_mode="HTML", disable_web_page_preview=True,
            reply_markup={"inline_keyboard": buttons},
        )

    async def edit_text(self, chat_id: int, message_id: int, text: str, buttons: list | None = None) -> dict:
        extra = {"reply_markup": {"inline_keyboard": buttons}} if buttons else {}
        return await self.call("editMessageText", chat_id=chat_id, message_id=message_id, text=text, parse_mode="HTML",
                               disable_web_page_preview=True, **extra)

    async def send_photo(self, chat_id: int, photo: bytes, caption: str, buttons: list) -> dict:
        import json as _json
        async with httpx.AsyncClient(timeout=60) as c:
            r = await c.post(
                f"{self.base}/sendPhoto",
                data={"chat_id": str(chat_id), "caption": caption[:1000], "parse_mode": "HTML",
                      "reply_markup": _json.dumps({"inline_keyboard": buttons})},
                files={"photo": ("part.jpg", photo, "image/jpeg")},
            )
            return r.json()

    async def download(self, file_id: str) -> bytes:
        """Файл, который прислали боту (прайс магазина)."""
        info = await self.call("getFile", file_id=file_id)
        path = (info.get("result") or {}).get("file_path")
        if not path:
            raise RuntimeError("Telegram не отдал файл")
        async with httpx.AsyncClient(timeout=120) as c:
            r = await c.get(self.base.replace("/bot", "/file/bot", 1) + "/" + path)
            r.raise_for_status()
            return r.content

    async def answer_callback(self, callback_id: str, text: str) -> dict:
        return await self.call("answerCallbackQuery", callback_query_id=callback_id, text=text)


_api: TelegramApi | None = None


def api() -> TelegramApi:
    global _api
    if _api is None:
        _api = TelegramApi(token())
    return _api


def set_api(a) -> None:
    """Для тестов: подменить Telegram на заглушку."""
    global _api
    _api = a


# ---------------- логика ----------------

async def check_device(c: asyncpg.Connection, device_id: str, secret: str) -> asyncpg.Record | None:
    row = await c.fetchrow("SELECT * FROM tg_devices WHERE device_id=$1", device_id)
    if row is None or not hmac.compare_digest(row["secret_hash"], hash_secret(secret)):
        return None
    return row


async def start_link(c: asyncpg.Connection, device_id: str, secret: str) -> str | None:
    """Новая ссылка привязки. None — если такой телефон уже есть с другим секретом."""
    if len(device_id) < 16 or len(secret) < 16:
        return None
    code = secrets.token_urlsafe(18)[:24]
    row = await c.fetchrow("SELECT secret_hash FROM tg_devices WHERE device_id=$1", device_id)
    if row is not None and not hmac.compare_digest(row["secret_hash"], hash_secret(secret)):
        return None
    await c.execute(
        """
        INSERT INTO tg_devices (device_id, secret_hash, link_code, code_expires)
        VALUES ($1, $2, $3, $4)
        ON CONFLICT (device_id) DO UPDATE SET link_code=EXCLUDED.link_code, code_expires=EXCLUDED.code_expires
        """,
        device_id, hash_secret(secret), code, now() + CODE_TTL,
    )
    return code


def tg_name(user: dict) -> str:
    if user.get("username"):
        return "@" + user["username"]
    return " ".join(x for x in [user.get("first_name", ""), user.get("last_name", "")] if x).strip()


WELCOME = (
    "Привет! Я бот приложения <b>АвтоЖурнал</b>.\n\n"
    "Я присылаю резервные копии ваших данных: записи, фото, документы. "
    "Если телефон потеряется или сломается — всё восстановится из файла.\n\n"
    "Чтобы подключить: в приложении откройте <b>Настройки → Копия в Telegram → Подключить</b>."
)
LINKED = (
    "Готово, подключено ✅\n\n"
    "Копии будут приходить сюда. Восстановить: откройте файл копии на телефоне "
    "или в приложении — Настройки → «Загрузить из файла».\n\n"
    "Отключить: /stop"
)


async def handle_update(c: asyncpg.Connection, upd: dict) -> None:
    msg = upd.get("message") or {}
    chat = msg.get("chat") or {}
    chat_id = chat.get("id")
    text = (msg.get("text") or "").strip()
    if chat_id is None or chat.get("type") != "private":
        return
    if text.startswith("/start"):
        parts = text.split(maxsplit=1)
        code = parts[1].strip() if len(parts) > 1 else ""
        if code:
            row = await c.fetchrow(
                "SELECT device_id FROM tg_devices WHERE link_code=$1 AND code_expires > now()", code,
            )
            if row:
                await c.execute(
                    """UPDATE tg_devices SET chat_id=$1, tg_name=$2, linked_at=now(), link_code=NULL, code_expires=NULL
                       WHERE device_id=$3""",
                    chat_id, tg_name(msg.get("from") or {}), row["device_id"],
                )
                await api().send_message(chat_id, LINKED)
                return
            await api().send_message(chat_id, "Ссылка устарела. Нажмите «Подключить» в приложении ещё раз.")
            return
        await api().send_message(chat_id, WELCOME)
    elif text.startswith("/stop"):
        n = await c.execute("UPDATE tg_devices SET chat_id=NULL, linked_at=NULL WHERE chat_id=$1", chat_id)
        if n.endswith(" 0"):
            await api().send_message(chat_id, "Этот чат и так не подключён.")
        else:
            await api().send_message(chat_id, "Отключено. Копии больше не будут приходить. Подключить снова — в приложении.")
    else:
        await api().send_message(chat_id, WELCOME)


async def send_backup(c: asyncpg.Connection, dev: asyncpg.Record, filename: str, content: bytes, caption: str) -> tuple[bool, str]:
    if dev["chat_id"] is None:
        return False, "Telegram не подключён"
    if len(content) > MAX_BACKUP_BYTES:
        return False, "Копия больше 48 МБ — включите «без фото»"
    if dev["last_backup"] and now() - dev["last_backup"] < MIN_BACKUP_INTERVAL:
        return False, "Слишком часто — попробуйте через минуту"
    safe = "".join(ch for ch in filename if ch.isalnum() or ch in "._-") or "AvtoJournal.zip"
    if not safe.endswith(".zip"):
        safe += ".zip"
    res = await api().send_document(dev["chat_id"], safe, content, caption)
    if not res.get("ok"):
        desc = str(res.get("description", ""))
        if "blocked" in desc or "chat not found" in desc:
            await c.execute("UPDATE tg_devices SET chat_id=NULL, linked_at=NULL WHERE device_id=$1", dev["device_id"])
            return False, "Бот заблокирован в Telegram — подключите заново"
        return False, "Telegram не принял файл"
    await c.execute(
        "UPDATE tg_devices SET last_backup=now(), backups=backups+1 WHERE device_id=$1", dev["device_id"],
    )
    return True, "Отправлено"
