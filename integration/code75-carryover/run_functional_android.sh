#!/usr/bin/env bash
# The emulator action invokes each input line as a separate shell command.
set -euo pipefail

adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"

result="$RUNNER_TEMP/carryover-functional.txt"
runner="com.quransafeguard.hifz.tajweedformer75.test/androidx.test.runner.AndroidJUnitRunner"
suite="com.quransafeguard.hifz.preview.CarryoverDashboardInstrumentedTest"
if [[ "${1:?expected true or false}" == true ]]; then
    adb shell am instrument -w -e class "${suite}#mainRecitationContinuesThroughScreenOffAndWake" "$runner" > "$result"
    expected='OK (1 test)'
else
    adb shell am instrument -w -e class "$suite" "$runner" > "$result"
    expected='OK (3 tests)'
fi
if ! grep -Fx "$expected" "$result"; then
    tail -60 "$result"
    exit 1
fi

if [[ "$1" == false ]]; then
    mkdir -p "$RUNNER_TEMP/carryover-captures"
    for screen in lecture-masquee revision-active; do
        adb pull "/sdcard/Android/data/com.quransafeguard.hifz.tajweedformer75/files/$screen.png" "$RUNNER_TEMP/carryover-captures/"
    done
fi
