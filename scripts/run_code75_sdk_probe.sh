#!/usr/bin/env bash
set -euo pipefail
probe="${1:?probe output directory required}/build/outputs/apk"
report="${2:?private report path required}"
app="$(find "$probe/debug" -maxdepth 1 -name '*.apk' -print -quit)"
tests="$(find "$probe/androidTest/debug" -maxdepth 1 -name '*.apk' -print -quit)"
test -f "$app" && test -f "$tests"
adb install -r "$app"
adb install -r "$tests"
adb shell am instrument -w -r -e class com.quransafeguard.hifz.preview.TajweedFormerSdkActivationTest com.quransafeguard.hifz.tajweedformer75.test/androidx.test.runner.AndroidJUnitRunner > "$report"
grep -E '^INSTRUMENTATION_RESULT: haafidh_calibration_(sha256|context|recitation)=[A-Za-z0-9_,=-]+ '^OK \(1 test\)' "$report"; then
    echo "SDK sample test failed; sanitized SDK status only:"
    grep -Eo 'Quran Lab SDK failure: [a-z_]+ stage=[A-Za-z0-9_-]+ reason=[A-Za-z0-9_-]+ needs=[A-Za-z0-9_-]+ http=[A-Za-z0-9_-]+ error=[A-Za-z0-9_-]+' "$report" || true
    grep -Eo 'Calibration unavailable|Reference unavailable|Reference empty|No final chunk|Empty final sample output|Missing required head: [a-z0-9_]+|Empty required head: [a-z0-9_]+|Head shape: [a-z0-9_]+|Key not accepted|Model not verified|ClassNotFoundException|NoClassDefFoundError|UnsatisfiedLinkError|TimeoutCancellationException' "$report" || true
    exit 1
fi
echo "Real V4 SDK sample test passed (one instrumented test)."
grep -Eo 'HAAFIDH_V4_SAMPLE_OK model=[a-zA-Z0-9._-]+ build=[a-f0-9]+ calibration=[a-f0-9]+' "$report" || true
 "$report" || true
if ! grep -Eq '^OK \(1 test\)' "$report"; then
    echo "SDK sample test failed; sanitized SDK status only:"
    grep -Eo 'Quran Lab SDK failure: [a-z_]+ stage=[A-Za-z0-9_-]+ reason=[A-Za-z0-9_-]+ needs=[A-Za-z0-9_-]+ http=[A-Za-z0-9_-]+ error=[A-Za-z0-9_-]+' "$report" || true
    grep -Eo 'Calibration unavailable|Reference unavailable|Reference empty|No final chunk|Empty final sample output|Missing required head: [a-z0-9_]+|Empty required head: [a-z0-9_]+|Head shape: [a-z0-9_]+|Key not accepted|Model not verified|ClassNotFoundException|NoClassDefFoundError|UnsatisfiedLinkError|TimeoutCancellationException' "$report" || true
    exit 1
fi
echo "Real V4 SDK sample test passed (one instrumented test)."
grep -Eo 'HAAFIDH_V4_SAMPLE_OK model=[a-zA-Z0-9._-]+ build=[a-f0-9]+ calibration=[a-f0-9]+' "$report" || true
