#!/usr/bin/env bash
# Обновление сервера после изменений в GitHub. Запускать от root:
#   bash /home/avtojournal/app/server/deploy/update.sh
set -euo pipefail
APP=/home/avtojournal/app
sudo -u avtojournal git -C "$APP" pull --ff-only
sudo -u avtojournal /home/avtojournal/venv/bin/pip install -q -r "$APP/server/requirements.txt"
cp "$APP/server/deploy/"avtojournal*.service "$APP/server/deploy/"avtojournal*.timer /etc/systemd/system/
systemctl daemon-reload
systemctl restart avtojournal.service
sleep 2
curl -s https://api.avtojournal.shop/health; echo
