#!/usr/bin/env bash
# Ежедневная копия базы АвтоЖурнала. Запускается таймером avtojournal-backup.timer
# от пользователя avtojournal. Хранит 14 последних копий в /home/avtojournal/backups.
# Восстановление (вручную, от root):
#   sudo -u avtojournal pg_restore --clean --if-exists -d "$DATABASE_URL" /home/avtojournal/backups/aj-YYYY-MM-DD.dump
set -euo pipefail
DIR=/home/avtojournal/backups
KEEP=14
mkdir -p "$DIR"
chmod 700 "$DIR"
OUT="$DIR/aj-$(date +%F).dump"
pg_dump --format=custom --no-owner --file="$OUT.part" "$DATABASE_URL"
mv "$OUT.part" "$OUT"
# проверка, что файл читается
pg_restore --list "$OUT" >/dev/null
ls -1t "$DIR"/aj-*.dump | tail -n +$((KEEP + 1)) | xargs -r rm -f
echo "backup ok: $OUT ($(du -h "$OUT" | cut -f1))"
