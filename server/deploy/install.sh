#!/usr/bin/env bash
# Первая установка сервера АвтоЖурнала. Запускать от root:
#   bash /home/avtojournal/app/server/deploy/install.sh
set -euo pipefail
APP=/home/avtojournal/app
VENV=/home/avtojournal/venv

echo "== 1/5 Python-окружение"
apt-get install -y python3-venv git >/dev/null
[ -d "$VENV" ] || sudo -u avtojournal python3 -m venv "$VENV"
sudo -u avtojournal "$VENV/bin/pip" install -q --upgrade pip
sudo -u avtojournal "$VENV/bin/pip" install -q -r "$APP/server/requirements.txt"

echo "== 2/5 Службы"
cp "$APP/server/deploy/avtojournal.service" "$APP/server/deploy/avtojournal-osm.service" "$APP/server/deploy/avtojournal-osm.timer" /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now avtojournal.service
systemctl enable --now avtojournal-osm.timer

echo "== 3/5 Ждём запуска"
for i in $(seq 1 20); do curl -fs http://127.0.0.1:8200/health >/dev/null && break; sleep 1; done

echo "== 4/5 Загрузка мест из OpenStreetMap (1–3 минуты)"
systemctl start avtojournal-osm.service || true
journalctl -u avtojournal-osm.service -n 3 --no-pager -o cat

echo "== 5/5 Проверка"
curl -s https://api.avtojournal.shop/health; echo
