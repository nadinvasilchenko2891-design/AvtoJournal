#!/usr/bin/env bash
# Обновление сервера после изменений в GitHub. Запускать от root:
#   bash /home/avtojournal/app/server/deploy/update.sh
set -euo pipefail
APP=/home/avtojournal/app
sudo -u avtojournal git -C "$APP" pull --ff-only
sudo -u avtojournal /home/avtojournal/venv/bin/pip install -q -r "$APP/server/requirements.txt"
cp "$APP/server/deploy/"avtojournal*.service "$APP/server/deploy/"avtojournal*.timer /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now avtojournal-backup.timer >/dev/null 2>&1 || true
systemctl restart avtojournal.service
# ждём запуска до 30 секунд
for i in $(seq 1 15); do
  if curl -sf -m 5 https://api.avtojournal.shop/health; then echo; echo "OK: server is up"; exit 0; fi
  sleep 2
done
echo "FAIL: server did not start. Last log lines:"
journalctl -u avtojournal.service -n 30 --no-pager
exit 1
