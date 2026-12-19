#!/usr/bin/env bash
set -euo pipefail
app=com.quransafeguard.hifz.tajweedformer75
root="/sdcard/Android/data/$app/files"
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
suite=com.quransafeguard.hifz.preview
out="${RUNNER_TEMP:?}/haafidh-visual"
mkdir -p "$out"
adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
reset_display(){ adb shell settings put system font_scale 1.0 || true; adb shell wm size reset || true; adb shell wm density reset || true; adb shell wm user-rotation free || true; }
trap reset_display EXIT
status=0
run_case(){
  local id=$1 class=$2; shift 2
  adb shell am force-stop "$app"
  adb shell pm clear "$app" >/dev/null
  echo "Android visual case: $id"
  timeout 340 adb shell am instrument -w -r -e class "$suite.$class" "$@" "$runner" > "$out/$id.log" || true
  if grep -Eq '^OK \([0-9]+ tests?\)' "$out/$id.log"; then
    grep -E '^OK \([0-9]+ tests?\)|haafidh_hujurat_' "$out/$id.log"
  else
    grep -E 'haafidh_hujurat_' "$out/$id.log" || true
    tail -60 "$out/$id.log"
    status=1
  fi
  adb logcat -d -s HaafidhTerminalTrace:I | grep -E ' (picker|diagnostic) page=515 [a-zA-Z0-9_= ]+
  paths="$(adb shell "ls '$root'/*.png 2>/dev/null" | tr -d '\r')" || true
  while IFS= read -r p; do
    [[ "$p" =~ /[a-z0-9-]+\.png$ ]] || continue
    adb pull "$p" "$out/"
  done <<< "$paths"
}
adb shell wm user-rotation lock 0
run_case "hujurat-actual-picker" "CarryoverDashboardInstrumentedTest#canonicalFolioStartsAndContinuationsKeepTheirExactWords"
run_case "hujurat-active-real-pcm" "CarryoverDashboardInstrumentedTest#actualActiveRecitationOfHujuratStartsAtSourateAndReachesFolioEdge"
exit "$status"
 | tail -12 || true
  local paths p
  paths="$(adb shell "ls '$root'/*.png 2>/dev/null" | tr -d '\r')" || true
  while IFS= read -r p; do
    [[ "$p" =~ /[a-z0-9-]+\.png$ ]] || continue
    adb pull "$p" "$out/"
  done <<< "$paths"
}
adb shell wm user-rotation lock 0
run_case "hujurat-actual-picker" "CarryoverDashboardInstrumentedTest#canonicalFolioStartsAndContinuationsKeepTheirExactWords"
run_case "hujurat-active-real-pcm" "CarryoverDashboardInstrumentedTest#actualActiveRecitationOfHujuratStartsAtSourateAndReachesFolioEdge"
exit "$status"
