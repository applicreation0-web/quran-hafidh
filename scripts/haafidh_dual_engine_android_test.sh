#!/usr/bin/env bash
set -euo pipefail
exec > >(tee dual-engine-setup.txt) 2>&1
trap 'echo "SETUP FAILED at line $LINENO"' ERR
apk="$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
test_apk="$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
test -f "$apk"; test -f "$test_apk"
aapt="$ANDROID_HOME/build-tools/36.0.0/aapt"
"$aapt" dump badging "$apk" > dual-engine-app-badging.txt
"$aapt" dump badging "$test_apk" > dual-engine-test-badging.txt
app_id="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" dual-engine-app-badging.txt)"
test_id="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" dual-engine-test-badging.txt)"
test -n "$app_id"; test -n "$test_id"
adb install -r "$apk"
adb install -r "$test_apk"
# Resolve the actual registered component after install rather than assuming
# aapt badging exposes the instrumentation entry on every SDK version.
adb shell pm list instrumentation | tr -d '\r' | tee dual-engine-registered.txt
component="$(awk -v pkg="$test_id" -v target="$app_id" '$1 ~ /^instrumentation:/ { c=$1; sub(/^instrumentation:/,"",c); split(c,p,"/"); if(p[1]==pkg && $2=="(target=" target ")") print c }' dual-engine-registered.txt)"
test -n "$component"
test "$(printf '%s\n' "$component" | wc -l)" -eq 1
adb shell svc wifi disable
adb shell svc data disable
adb logcat -c
trap 'adb logcat -d -s HaafidhPublicQA:I > dual-engine-qa-public.txt || true' EXIT
adb shell am instrument -w -r -e class com.quransafeguard.hifz.preview.PhoneticBatchInstrumentedTest "$component" | tee dual-engine-instrumentation.txt
grep -F 'OK (6 tests)' dual-engine-instrumentation.txt
if grep -E 'FAILURES|INSTRUMENTATION_FAILED' dual-engine-instrumentation.txt; then exit 1; fi

# Actual localized results and local playback lifecycle, not just source contracts.
adb shell am instrument -w -r -e class com.quransafeguard.hifz.preview.PhoneticScreenAuditInstrumentedTest "$component" | tee dual-engine-screen-audit.txt
grep -F 'OK (6 tests)' dual-engine-screen-audit.txt
 grep -F 'test=delayedCheckerDrainAndRepeatedLifecyclePausePreserveEvidence' dual-engine-screen-audit.txt
 grep -F 'test=phoneticHumanDecisionsSurviveJsonAndDoNotDoubleCount' dual-engine-screen-audit.txt
 grep -F 'test=automaticPhoneticLaunchRequiresExactClosedFullPage' dual-engine-screen-audit.txt
if grep -E 'FAILURES|INSTRUMENTATION_FAILED' dual-engine-screen-audit.txt; then exit 1; fi
