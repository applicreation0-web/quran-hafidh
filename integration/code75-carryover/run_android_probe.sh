#!/usr/bin/env bash
set -euo pipefail

output=hifz-app/build/outputs/apk
report="$RUNNER_TEMP/carryover-instrumentation.txt"
app="$(find "$output/debug" -maxdepth 1 -name '*.apk' -print -quit)"
tests="$(find "$output/androidTest/debug" -maxdepth 1 -name '*.apk' -print -quit)"
test -f "$app" && test -f "$tests"
adb install -r "$app"
adb install -r "$tests"
adb shell am instrument -w -r \
  -e class com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest \
  com.quransafeguard.hifz.tajweedformer75.test/androidx.test.runner.AndroidJUnitRunner > "$report"
grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z_]+=[0-9]+$' "$report" || true
if ! grep -Eq '^OK \(1 test\)' "$report"; then
  grep -Eo 'V4_[A-Za-z0-9_]{1,60}|No native diagnostic event in the drained Fatiha take|Native transport did not reveal all written words|Last word absent before the end acknowledgement|Missing or unexpected Android transport response|invalid-event|unexpected-rating|shortMsg=[A-Za-z0-9_. ]+' "$report" || true
  exit 1
fi
echo "Fatiha PCM sample and ordered Android drain verified on the emulator."
