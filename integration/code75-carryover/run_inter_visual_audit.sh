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
    tail -60 "$out/$id.log"
    status=1
  fi
  local paths p
  paths="$(adb shell "ls '$root'/*.png 2>/dev/null" | tr -d '\r')" || true
  while IFS= read -r p; do
    [[ "$p" =~ /[a-z0-9-]+\.png$ ]] || continue
    adb pull "$p" "$out/"
  done <<< "$paths"
}
suiteTest='CarryoverDashboardInstrumentedTest'
run_case "audio-mot-non-cache-hors-ligne" "$suiteTest#coldWordAudioInAirplaneModeCanBeDeferredWithoutCorrectingOtherWords"
run_case "sauvegarde-restauration-interrompue" "$suiteTest#deferredExactWordSurvivesBackupAndInterruptedRestore"
run_case "continuite-veille-micro" "$suiteTest#mainRecitationContinuesThroughScreenOffAndWake"
run_case "hifz-apres-an-nas" "$suiteTest#personalPostNasUsesHizbWithoutDisplacingStartedJuki"
exit "$status"
