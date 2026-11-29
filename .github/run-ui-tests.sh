#!/usr/bin/env bash
# Запуск тестов на эмуляторе и сбор скриншотов. Вызывается из .github/workflows/build.yml
set -u
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

adb install -r "$APP"
adb install -r "$TEST"
adb logcat -c || true

adb shell am instrument -w com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tee instrument.txt

mkdir -p test-output
adb pull /sdcard/Android/data/com.avtojournal.app/files/screenshots test-output/ || true
adb logcat -d -v time AndroidRuntime:E TestRunner:I UiFlowTest:W '*:S' > test-output/logcat.txt || true
cp instrument.txt test-output/ || true

if grep -q "FAILURES!!!" instrument.txt || ! grep -q "^OK (" instrument.txt; then
  echo "::error::Тесты на эмуляторе не прошли — подробности в instrument.txt"
  exit 1
fi
echo "Все тесты на эмуляторе прошли"
