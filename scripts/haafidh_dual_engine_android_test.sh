#!/usr/bin/env bash
set -euo pipefail
apk="$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
test_apk="$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
aapt="$ANDROID_HOME/build-tools/36.0.0/aapt"
runner="$("$aapt" dump badging "$test_apk" | sed -n "s/^instrumentation: name='\([^']*\)' targetPackage='\([^']*\)'.*/\1/p" | head -1)"
test_id="$("$aapt" dump badging "$test_apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)"
test -n "$runner"; test -n "$test_id"
adb install -r "$apk"
adb install -r "$test_apk"
adb shell svc wifi disable
adb shell svc data disable
adb shell am instrument -w -r -e class com.quransafeguard.hifz.preview.PhoneticBatchInstrumentedTest "$test_id/$runner" | tee dual-engine-instrumentation.txt
grep -F 'OK (1 test)' dual-engine-instrumentation.txt
! grep -E 'FAILURES|INSTRUMENTATION_FAILED' dual-engine-instrumentation.txt
