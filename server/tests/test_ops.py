import json
from datetime import datetime, timedelta, timezone

import pytest

from app import ops
from tests.test_parts import ADMIN, db_only, env, say  # noqa: F401  (фикстура env)


def _status(tmp_path, monkeypatch, data):
    monkeypatch.setattr(ops, "BACKUP_DIR", str(tmp_path))
    if data is not None:
        (tmp_path / "last_status.json").write_text(json.dumps(data))


def test_backup_status(tmp_path, monkeypatch):
    now = datetime(2026, 12, 18, 6, 0, tzinfo=timezone.utc)
    _status(tmp_path, monkeypatch, None)
    assert ops.backup_status(now)["ok"] is False
    _status(tmp_path, monkeypatch, {"at": (now - timedelta(hours=3)).isoformat(), "size": "56K", "count": 2})
    st = ops.backup_status(now)
    assert st["ok"] and "56K" in st["text"] and "2 шт" in st["text"]
    _status(tmp_path, monkeypatch, {"at": (now - timedelta(hours=50)).isoformat(), "size": "56K", "count": 2})
    assert ops.backup_status(now)["ok"] is False
    _status(tmp_path, monkeypatch, {"at": now.isoformat(), "error": "step pg_dump, code 1"})
    assert "не удалась" in ops.backup_status(now)["text"]


def test_report_text_and_alerts():
    n = {"drivers_new": 1, "requests": 2, "answers": 3, "bookings": 0, "done": 0, "edits": 4, "shops": 1, "masters": 1}
    ok = {"ok": True, "text": "✅ копия"}
    warn = ops.alerts(ok, "диск: свободно 40 ГБ", 80, n)
    assert warn == ["⏳ правок карты ждут проверки: 4"]
    t = ops.report_text("0.7.3", ok, "диск: свободно 40 ГБ", n, warn)
    assert "0.7.3" in t and "запросов запчастей: 2" in t and "правок карты ждут проверки: 4" in t
    assert ops.alerts(ok, "диск: свободно 40 ГБ", 80, {**n, "edits": 0}) == []          # всё хорошо — молчим
    assert len(ops.alerts({"ok": False, "text": "❌ нет"}, "⚠️ диск: свободно 2 ГБ", 5, {**n, "edits": 0})) == 3


@db_only
def test_report_once_a_day(env, tmp_path, monkeypatch):
    import asyncio

    import asyncpg

    from app import db

    cl, fake, tg = env
    from app import admin

    async def cert():
        return 80
    monkeypatch.setattr(admin, "cert_days", cert)
    monkeypatch.setattr(ops, "REPORT_HOUR", 0)
    # всё в порядке — сводку не шлём, но и не повторяем проверку сегодня
    _status(tmp_path, monkeypatch, {"at": datetime.now(timezone.utc).isoformat(), "size": "1K", "count": 1})

    async def run1():
        c = await asyncpg.connect(db.database_url())
        try:
            await c.execute("DELETE FROM app_flags WHERE key='ops_report'")
            return await ops.tick(c, "test")
        finally:
            await c.close()
    assert asyncio.run(run1()) is False and not [t for ch, t in fake.msgs if ch == ADMIN]
    # копия старая — есть повод, пишем (на следующий «день»)
    _status(tmp_path, monkeypatch, {"at": (datetime.now(timezone.utc) - timedelta(hours=50)).isoformat(), "size": "1K", "count": 1})

    async def run():
        c = await asyncpg.connect(db.database_url())
        try:
            await c.execute("DELETE FROM app_flags WHERE key='ops_report'")
            return await ops.tick(c, "test"), await ops.tick(c, "test")
        finally:
            await c.close()

    first, second = asyncio.run(run())
    assert first is True and second is False
    assert "Сервер АвтоЖурнала" in fake.last(ADMIN) and "старая" in fake.last(ADMIN)
