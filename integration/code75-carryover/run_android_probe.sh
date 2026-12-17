#!/usr/bin/env bash
set -euo pipefail

output=hifz-app/build/outputs/apk
report="$RUNNER_TEMP/carryover-instrumentation.txt"
app="$(find "$output/debug" -maxdepth 1 -name '*.apk' -print -quit)"
tests="$(find "$output/androidTest/debug" -maxdepth 1 -name '*.apk' -print -quit)"
test -f "$app" && test -f "$tests"
aapt="$(find "$ANDROID_HOME/build-tools" -type f -name aapt -print -quit)"
permissions="$("$aapt" dump permissions "$app")"
for required in android.permission.INTERNET android.permission.ACCESS_NETWORK_STATE; do
  if ! grep -Fq "name='$required'" <<< "$permissions"; then
    echo "Missing required Quran Lab SDK permission: $required"
    exit 1
  fi
done
adb install -r "$app"
adb install -r "$tests"
overall=0
for specimen in '1 normal' '1 easy' '604 normal' '604 easy'; do
  read -r folio preset <<< "$specimen"
  echo "Android carryover specimen: folio $folio, native preset $preset"
adb logcat -b crash -c
adb shell am instrument -w -r \
  -e folio "$folio" -e preset "$preset" \
  -e class com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest#continuousFatihaReachesOrderedDrain \
  com.quransafeguard.hifz.tajweedformer75.test/androidx.test.runner.AndroidJUnitRunner > "$report" || true
grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z_]+=[0-9]+$|^INSTRUMENTATION_STATUS: haafidh_carryover_coordinate=[0-9]+:[0-9]+:[0-9]+ native=(recognized|skipped|missing) projected=(true|false)$' "$report" || true
if ! grep -Eq '^OK \(1 test\)' "$report"; then
  grep -Eo 'V4_[A-Za-z0-9_]{1,60}|No native diagnostic event in the drained Fatiha take|Native transport did not reveal all written words|Last word absent before the end acknowledgement|Missing recognized words after a surah transition|Missing or unexpected Android transport response|invalid-event|unexpected-rating|shortMsg=[A-Za-z0-9_. ]+' "$report" || true
  # Android can abort before instrumentation emits a status. Retain crash types
  # and relevant frames without dumping app logs, native diagnostic payloads,
  # configuration parameters, or SDK messages.
  adb logcat -b crash -d -v brief | python3 -c '
import re
import sys
prefix = re.compile(r"(?:FATAL EXCEPTION: [A-Za-z0-9_. -]+|Fatal signal [0-9]+ \([A-Z]+\))")
exception = re.compile(r"(?:Caused by: )?(?:[a-z][A-Za-z0-9_]+\.)+[A-Za-z0-9_]+(?:Exception|Error)")
java_frame = re.compile(r"at (?:com\.quransafeguard\.hifz|ai\.quranlab|io\.flutter)\.[A-Za-z0-9_.<>$]+\([A-Za-z0-9_.: -]+\)")
native_frame = re.compile(r"#[0-9]+\s+pc [0-9a-f]+.*?/(lib[A-Za-z0-9_.-]+\.so)")
for line in sys.stdin:
    for pattern in (prefix, exception, java_frame, native_frame):
        match = pattern.search(line)
        if match:
            print("Carryover crash:", match.group(1) if pattern is native_frame else match.group())
            break
' || true
  overall=1
fi
done
exit "$overall"
