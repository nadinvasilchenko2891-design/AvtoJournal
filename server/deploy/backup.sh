#!/usr/bin/env bash
# Ежедневная копия базы АвтоЖурнала. Запускается таймером avtojournal-backup.timer
# от пользователя avtojournal. Хранит 14 последних копий в /home/avtojournal/backups.
# При ошибке — сообщение админу в Telegram. Статус для утренней сводки — last_status.json.
# Восстановление (вручную, от root):
#   sudo -u avtojournal pg_restore --clean --if-exists -d "$DATABASE_URL" /home/avtojournal/backups/aj-YYYY-MM-DD.dump
set -euo pipefail
DIR=/home/avtojournal/backups
KEEP=14
APP=/home/avtojournal/app/server
PY=/home/avtojournal/venv/bin/python
mkdir -p "$DIR"
chmod 700 "$DIR"
STEP="start"

fail() {
  local code=$?
  printf '{"at": "%s", "error": "step %s, code %s"}\n' "$(date -Is)" "$STEP" "$code" > "$DIR/last_status.json" || true
  (cd "$APP" && "$PY" -m app.ops notify "Копия базы АвтоЖурнала НЕ сделана (шаг: $STEP, код $code). Проверьте: journalctl -u avtojournal-backup.service -n 30") || true
  exit "$code"
}
trap fail ERR

OUT="$DIR/aj-$(date +%F).dump"
STEP="pg_dump"
pg_dump --format=custom --no-owner --file="$OUT.part" "$DATABASE_URL"
mv "$OUT.part" "$OUT"
STEP="check"
pg_restore --list "$OUT" >/dev/null
STEP="cleanup"
ls -1t "$DIR"/aj-*.dump | tail -n +$((KEEP + 1)) | xargs -r rm -f
SIZE=$(du -h "$OUT" | cut -f1)
COUNT=$(ls -1 "$DIR"/aj-*.dump | wc -l)
printf '{"at": "%s", "file": "%s", "size": "%s", "count": %s}\n' "$(date -Is)" "$(basename "$OUT")" "$SIZE" "$COUNT" > "$DIR/last_status.json"
echo "backup ok: $OUT ($SIZE)"
