#!/usr/bin/env bash
set -euo pipefail
mkdir -p two-pages
git rev-parse HEAD > two-pages/COMMIT.txt
pkg=com.quransafeguard.hifz.alheekmaparity
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
adb shell cmd connectivity airplane-mode enable
adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
adb shell pm list instrumentation | tee two-pages/runners.txt
grep -F "$runner" two-pages/runners.txt
status=0
adb shell am instrument -w -r -e class 'com.quransafeguard.hifz.preview.HeekmaAcousticInstrumentedTest#twoCompleteBaqarahPagesAcousticAudit' "$runner" | tr -d '\r' | tee two-pages/instrumentation.txt || status=1
adb pull "/sdcard/Android/data/$pkg/files/heekma-two-pages.json" two-pages/heekma-two-pages.json || status=1
adb logcat -d -t 2000 > two-pages/logcat.txt || true
grep -Fx 'OK (1 test)' two-pages/instrumentation.txt || status=1
exit "$status"
