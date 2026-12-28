#!/usr/bin/env bash
# Запуск тестов на эмуляторе и сбор скриншотов. Вызывается из .github/workflows/build.yml
set -u
# Две части — на двух эмуляторах одновременно (28.12.2026). Часть 1: база и расчёты, PART1, крупный шрифт.
# Часть 2: ВСЕ остальные сценарии (новые попадают сюда сами) и сжатая сборка. Без PART — всё подряд.
PART=${PART:-all}
PART1=" onboardingCreatesPlan ownCarHints fullUserJourney "
mine() { case "$PART" in 1) [[ "$PART1" == *" $1 "* ]];; 2) [[ "$PART1" != *" $1 "* ]];; *) true;; esac; }
for m in $PART1; do grep -q "fun $m() = dumpOnFailure" app/src/androidTest/java/com/avtojournal/UiFlowTest.kt || { echo "::error::В PART1 нет сценария $m — поправьте run-ui-tests.sh"; exit 1; }; done
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# эмулятор иногда отвечает не сразу — ждём полной загрузки и даём ему «успокоиться»
adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 2; done
sleep 10

# -g: сразу выдать разрешения (с Android 13 окно «Разрешить уведомления?» иначе закрывает экран)
# системные окна «приложение не отвечает» закрывали экран медленного эмулятора: карта на снимке «пустая», окно без фокуса (26.12)
adb shell settings put global hide_error_dialogs 1
adb install -r -g "$APP"
echo "Эмулятор: Android $(adb shell getprop ro.build.version.release | tr -d '\r')"
adb install -r "$TEST"
adb logcat -c || true

RUNNER=com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner
# Каждый сценарий робота — в своём процессе: у Compose Navigation есть известная ошибка при закрытии
# тестового экрана (issuetracker 460847526: «State must be at least CREATED…»), и она «перетекает» в
# следующий тест того же процесса. Отдельный процесс на сценарий — честный результат каждого.
run_main() {
  : > instrument.txt
  local ok=1
  if [ "$PART" != 2 ]; then
    adb shell am instrument -w -e notClass com.avtojournal.BigFontTest,com.avtojournal.UiFlowTest $RUNNER > part.txt
    cat part.txt | tee -a instrument.txt
    grep -q "^OK (" part.txt || ok=0
  fi
  for m in $(grep -oE "fun [a-zA-Z0-9_]+\(\) = dumpOnFailure" app/src/androidTest/java/com/avtojournal/UiFlowTest.kt | awk '{print $2}' | tr -d '()'); do
    mine "$m" || continue
    echo "--- UiFlowTest#$m" | tee -a instrument.txt
    adb shell am instrument -w -e class "com.avtojournal.UiFlowTest#$m" $RUNNER > part.txt
    cat part.txt | tee -a instrument.txt
    if ! grep -q "^OK (" part.txt; then
      ok=0
      # что было на экране в момент сбоя — сразу, пока следующий сценарий не затёр
      echo "===== ЭКРАН ПРИ СБОЕ $m (загрузка $(adb shell cat /proc/loadavg | cut -d' ' -f1)) ====="
      adb exec-out run-as com.avtojournal.app cat files/test-output/ui-tree.txt 2>/dev/null | grep -E "Ошибка|root|Text = " | head -60
      echo "===== КОНЕЦ ЭКРАНА ====="
    fi
  done
  if [ "$ok" = 1 ]; then echo "OK (all parts)" | tee -a instrument.txt; else echo "FAILURES!!!" | tee -a instrument.txt; fi
}
run_main

echo "===== КАРТА ====="; adb logcat -d -v time MapStyles:W UiFlowTest:W Mbgl:E '*:S' | cut -c1-300 | tail -30
echo "===== NAV TRACE (try 1) ====="; adb logcat -d -v time NavTrace:W '*:S' | tail -80; adb logcat -d -v time TestRunner:I '*:S' | grep -E "started:|finished:|failed:" | tail -20; echo "===== END NAV TRACE ====="
# один повтор с чистого листа: настоящая ошибка повторится, а сбой медленного эмулятора — нет
if grep -q "FAILURES!!!" instrument.txt || ! grep -q "^OK (" instrument.txt; then
  echo "::warning::Робот не прошёл с первой попытки — повторяю один раз с чистыми данными"
  cp instrument.txt instrument-try1.txt
  adb shell pm clear com.avtojournal.app >/dev/null 2>&1 || true
  adb shell pm grant com.avtojournal.app android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  sleep 5
  run_main
  if grep -q "^OK (all parts)" instrument.txt; then echo "::warning::Робот прошёл со ВТОРОЙ попытки — первая: instrument-try1.txt"; fi
fi

# --- картинки экранов в лог: только если в сообщении коммита есть [shots] (менялся вид) ---
# Светлая тема + тёмная; мелкие WebP в base64. Разобрать: python3 tools/ci/shots_from_log.py лог папка
if [ "${ANDROID:-}" = 16 ] && git log -1 --format=%B | grep -qF '[shots]'; then
  # архив с телефона иногда приходит обрезанным (27.12) — проверяем и берём ещё раз
  pull_shots() { for k in 1 2 3; do adb exec-out run-as com.avtojournal.app tar cf - files/test-output > "$1"; tar tf "$1" >/dev/null 2>&1 && return 0; echo "обрезан $1, попытка $k"; sleep 5; done; return 0; }
  pip install -q pillow >/dev/null 2>&1 || pip install -q --break-system-packages pillow >/dev/null 2>&1 || true
  pull_shots light.tar
  if [ "$PART" = 2 ]; then python3 tools/ci/shots_to_log.py light.tar; else
  adb shell cmd uimode night yes; sleep 3
  adb shell pm clear com.avtojournal.app >/dev/null; adb shell pm grant com.avtojournal.app android.permission.POST_NOTIFICATIONS
  adb shell am instrument -w -e class "com.avtojournal.UiFlowTest#fullUserJourney,com.avtojournal.UiFlowTest#myMasters" $RUNNER | tail -5
  pull_shots dark.tar
  adb shell cmd uimode night no; sleep 3
  # тестовая машина с годом записей (как у владельца) обычным шрифтом: просрочки, валюты, длинные названия
  # pm clear отбирает и разрешения: без геолокации на теме «Карта» поверх приложения выходит системное окно
  adb shell pm clear com.avtojournal.app >/dev/null
  for p in POST_NOTIFICATIONS ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION CAMERA; do adb shell pm grant com.avtojournal.app android.permission.$p 2>/dev/null || true; done
  adb shell am instrument -w -e class "com.avtojournal.BigFontTest" $RUNNER | head -40
  pull_shots year.tar
  python3 tools/ci/shots_to_log.py light.tar dark.tar year.tar
  fi
fi

# --- крупный шрифт (как на телефонах с увеличенным текстом): отдельный прогон BigFontTest ---
if [ "$PART" != 2 ]; then
adb shell settings put system font_scale 1.3
sleep 2
adb shell am instrument -w -e class com.avtojournal.BigFontTest com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrument-bigfont.txt
adb shell settings put system font_scale 1.0
fi

mkdir -p test-output
# скриншоты лежат во внутренней папке приложения — забираем через run-as (debug-сборка)
adb exec-out run-as com.avtojournal.app tar cf - files/test-output > test-output/shots.tar 2>/dev/null || true
tar xf test-output/shots.tar -C test-output 2>/dev/null && rm -f test-output/shots.tar || true
adb logcat -d -v time AndroidRuntime:E TestRunner:I UiFlowTest:W '*:S' > test-output/logcat.txt || true
cp instrument.txt instrument-bigfont.txt instrument-try1.txt test-output/ 2>/dev/null || true
ls -la test-output test-output/files/test-output 2>/dev/null || true
if [ -f test-output/files/test-output/bigfont-report.txt ]; then
  echo "===== BIG FONT REPORT ====="
  cat test-output/files/test-output/bigfont-report.txt
  echo "===== END BIG FONT REPORT ====="
fi
if [ -f test-output/files/test-output/ui-tree.txt ]; then
  echo "===== UI TREE ====="
  cat test-output/files/test-output/ui-tree.txt
  echo "===== END UI TREE ====="
fi

# --- проверка сжатой (релизной) сборки: запуск + случайные нажатия, без падений ---
REL=$(ls app/build/outputs/apk/release/*.apk 2>/dev/null | head -1)
REL_OK=1
if [ "$PART" != 1 ] && [ -z "$REL" ]; then echo "::error::Нет сжатой сборки для проверки"; REL_OK=0; fi
if [ "$PART" != 1 ] && [ -n "$REL" ]; then
  adb uninstall com.avtojournal.app >/dev/null 2>&1 || true
  adb install -g "$REL"
  adb logcat -c || true
  adb shell am start -W -n com.avtojournal.app/com.avtojournal.MainActivity
  sleep 6
  adb shell monkey -p com.avtojournal.app --pct-syskeys 0 --pct-appswitch 0 --throttle 250 -s 42 600 > test-output/monkey.txt 2>&1 || true
  sleep 2
  adb logcat -d -v time AndroidRuntime:E '*:S' > test-output/release-logcat.txt || true
  if grep -q "FATAL EXCEPTION" test-output/release-logcat.txt || grep -q "// CRASH" test-output/monkey.txt; then
    echo "::error::Сжатая сборка упала — см. test-output/release-logcat.txt"
    cat test-output/release-logcat.txt | head -80
    REL_OK=0
  else
    echo "Сжатая сборка: запуск и 600 нажатий без падений"
  fi
fi
[ "$REL_OK" = 1 ] || exit 1

if [ "$PART" != 2 ] && { grep -q "FAILURES!!!" instrument-bigfont.txt || ! grep -q "^OK (" instrument-bigfont.txt; }; then
  echo "::error::Проверка крупного шрифта не прошла — см. BIG FONT REPORT выше и instrument-bigfont.txt"
  cat instrument-bigfont.txt | head -60
  exit 1
fi
if grep -q "FAILURES!!!" instrument.txt || ! grep -q "^OK (" instrument.txt; then
  echo "::error::Тесты на эмуляторе не прошли — подробности в instrument.txt"
  exit 1
fi
echo "Все тесты на эмуляторе прошли"
