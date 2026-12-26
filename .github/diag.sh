adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell settings put system font_scale 1.3; sleep 3
for t in focusDiag focusDiag; do adb shell am instrument -w -e class "com.avtojournal.UiFlowTest#$t" com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | tail -6; done
adb shell settings put system font_scale 1.0; sleep 2
for t in 1 2 3; do adb shell am instrument -w -e class "com.avtojournal.UiFlowTest#myMasters" com.avtojournal.app.test/androidx.test.runner.AndroidJUnitRunner | grep -E "OK|розов|Tests run"; done
adb logcat -d | grep -iE "DIAG|розовых|mbgl.*(error|fail|warn|timeout)|ANR in|Mbgl.*E " | cut -c1-420 | tail -70 | sed 's/^/@@ /'
for u in https://tiles.openfreemap.org/styles/liberty; do echo "@@ $(curl -s -o /dev/null -w '%{http_code} %{time_total}' $u) $u"; done
