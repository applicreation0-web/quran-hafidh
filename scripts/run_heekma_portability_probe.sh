#!/usr/bin/env bash
set -euo pipefail
probe="$RUNNER_TEMP/haafidh-v4-probe/build/outputs/apk"
out="$RUNNER_TEMP/heekma-proof"
pkg=com.quransafeguard.hifz.tajweedformer75
adb install -r "$(find "$probe/debug" -maxdepth 1 -name '*.apk' -print -quit)"
adb install -r "$(find "$probe/androidTest/debug" -maxdepth 1 -name '*.apk' -print -quit)"
adb shell am instrument -w -r -e class com.quransafeguard.hifz.preview.TajweedFormerSdkActivationTest "$pkg.test/androidx.test.runner.AndroidJUnitRunner" > "$out/instrumentation.txt"
if ! grep -Eq '^OK \(1 test\)' "$out/instrumentation.txt"; then
  echo "Public audio extraction failed (instrumentation report not printed)."
  grep -Eo 'AssertionError|IllegalStateException|ClassNotFoundException|TimeoutCancellationException|TajweedError|needs_connection' "$out/instrumentation.txt" | sort -u || true
  exit 1
fi
adb exec-out run-as "$pkg" cat files/heekma-portability.json > "$out/observations.json"
dart "$out/replay.dart" "$out/observations.json"
python3 - "$out/observations.json" <<'PY_GATE'
import json,sys
d=json.load(open(sys.argv[1]))
failures=d.get("failures",[])
audit=d.get("referenceAudit",{})
print("REFERENCE_AUDIT",json.dumps(audit,sort_keys=True))
reference_ok=(audit.get("checked")==6236 and audit.get("words")==77432 and audit.get("r011_expanded")==27 and audit.get("orthographic_merged")==1 and not audit.get("issues"))
print("GEOMETRY_EXTRACTION",len(d["cases"]),"completed",len(failures),"failed")
for failure in failures:
    print("GEOMETRY_FAILURE",json.dumps(failure,sort_keys=True))
if failures or not reference_ok:
    sys.exit(1)
PY_GATE
adb shell run-as "$pkg" rm files/heekma-portability.json
