#!/usr/bin/env bash
# Запуск тестов на эмуляторе и сбор скриншотов. Вызывается из .github/workflows/build.yml
set -u
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# эмулятор иногда отвечает не сразу — ждём полной загрузки и даём ему «успокоиться»
adb wait-for-device
for i in $(seq 1 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 2; done
sleep 10

adb install -r "$APP"
adb install -r "$TEST"
adb logcat -c || true

adb shell am instrument -w -e notClass com.avtojournal.BigFontTest com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrument.txt

echo "===== NAV TRACE (try 1) ====="; adb logcat -d -v time NavTrace:W '*:S' | tail -150; adb logcat -d -v time TestRunner:I '*:S' | grep -E "started:|finished:|failed:" | tail -20; echo "===== END NAV TRACE ====="
# один повтор с чистого листа: настоящая ошибка повторится, а сбой медленного эмулятора — нет
if grep -q "FAILURES!!!" instrument.txt || ! grep -q "^OK (" instrument.txt; then
  echo "::warning::Робот не прошёл с первой попытки — повторяю один раз с чистыми данными"
  cp instrument.txt instrument-try1.txt
  adb shell pm clear com.avtojournal.app >/dev/null 2>&1 || true
  sleep 5
  adb shell am instrument -w -e notClass com.avtojournal.BigFontTest com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrument.txt
  if grep -q "^OK (" instrument.txt; then echo "::warning::Робот прошёл со ВТОРОЙ попытки — первая: instrument-try1.txt"; fi
fi

# --- крупный шрифт (как на телефонах с увеличенным текстом): отдельный прогон BigFontTest ---
adb shell settings put system font_scale 1.3
sleep 2
adb shell am instrument -w -e class com.avtojournal.BigFontTest com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrument-bigfont.txt
adb shell settings put system font_scale 1.0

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
if [ -n "$REL" ]; then
  adb uninstall com.avtojournal.app >/dev/null 2>&1 || true
  adb install "$REL"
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

if grep -q "FAILURES!!!" instrument-bigfont.txt || ! grep -q "^OK (" instrument-bigfont.txt; then
  echo "::error::Проверка крупного шрифта не прошла — см. BIG FONT REPORT выше и instrument-bigfont.txt"
  cat instrument-bigfont.txt | head -60
  exit 1
fi
if grep -q "FAILURES!!!" instrument.txt || ! grep -q "^OK (" instrument.txt; then
  echo "::error::Тесты на эмуляторе не прошли — подробности в instrument.txt"
  exit 1
fi
echo "Все тесты на эмуляторе прошли"
