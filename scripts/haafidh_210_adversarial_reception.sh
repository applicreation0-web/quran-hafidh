#!/usr/bin/env bash
set -euo pipefail
mkdir -p adversarial-evidence
exec > >(tee adversarial-evidence/runner.log) 2>&1
trap 'printf "Exit status: %s\\n" "$?"' EXIT
find hifz-app -path '*/outputs/apk/*' -name '*.apk' -print
apk="$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
testapk="$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
test -s "$apk"
test -s "$testapk"
package="$("$ANDROID_HOME/build-tools/36.0.0/aapt" dump badging "$apk" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)"
test -n "$package"
adb install -r "$apk"
adb install -r "$testapk"
runner="$(adb shell pm list instrumentation | tr -d '\r' | grep -F "(target=$package)" | sed 's/^instrumentation://;s/ (target=.*//')"
test -n "$runner"
adb shell wm size 1080x2400
adb shell wm density 480
adb shell am instrument -w -r -e class 'com.quransafeguard.hifz.preview.FragilityReaderVisualInstrumentedTest#adversarialJokerReadingProfileLanguageAndLifecycleMatrix' "$runner" | tee adversarial-evidence/instrumentation.txt
adb shell am instrument -w -r -e class 'com.quransafeguard.hifz.preview.FragilityReaderVisualInstrumentedTest#approvedActiveReviewBarDuringJokerAcrossProfiles' "$runner" | tee adversarial-evidence/approved-bar-instrumentation.txt
adb pull "/sdcard/Android/data/$package/files" adversarial-evidence/screens
grep -F 'test=adversarialJokerReadingProfileLanguageAndLifecycleMatrix' adversarial-evidence/instrumentation.txt
grep -F 'OK (1 test)' adversarial-evidence/instrumentation.txt
test "$(find adversarial-evidence/screens -name 'adversarial-reader-*.png' | wc -l)" -eq 6

grep -F "test=approvedActiveReviewBarDuringJokerAcrossProfiles" adversarial-evidence/approved-bar-instrumentation.txt
grep -F "OK (1 test)" adversarial-evidence/approved-bar-instrumentation.txt
test "$(find adversarial-evidence/screens -name 'approved-bar-*.png' | wc -l)" -eq 3

# Cross-feature reception: all 3 profiles x 3 languages, two JSON restores,
# uncertain voice evidence and lifecycle recreation during a Joker week.
adb shell am instrument -w -r -e class 'com.quransafeguard.hifz.preview.FragilityReaderVisualInstrumentedTest#jokerVoiceJournalBackupAndNineProfileLocaleCombinations' "$runner" | tee adversarial-evidence/joker-voice-backup-instrumentation.txt
grep -F 'test=jokerVoiceJournalBackupAndNineProfileLocaleCombinations' adversarial-evidence/joker-voice-backup-instrumentation.txt
grep -F 'OK (1 test)' adversarial-evidence/joker-voice-backup-instrumentation.txt
