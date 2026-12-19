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
  timeout 420 adb shell am instrument -w -r -e class "$suite.$class" "$@" "$runner" > "$out/$id.log" || true
  if grep -Eq '^OK \([0-9]+ tests?\)' "$out/$id.log"; then
    grep -E '^OK \([0-9]+ tests?\)|(haafidh_carryover_(words|expected|last_word|pcm_ms|drain_ms)|haafidh_sdk_ayah_)' "$out/$id.log"
  else
    grep -E 'haafidh_hujurat_|haafidh_sdk_ayah_|haafidh_carryover_(words|expected|last_word|pcm_ms|drain_ms|neutral_words)' "$out/$id.log" | head -65 || true
    tail -60 "$out/$id.log"
    status=1
  fi
  adb logcat -d -s HaafidhTerminalTrace:I | grep -E ' (picker|diagnostic) page=515 [a-zA-Z0-9_= ]+$' | tail -12 || true
  local paths p
  paths="$(adb shell "ls '$root'/*.png 2>/dev/null" | tr -d '\r')" || true
  while IFS= read -r p; do
    [[ "$p" =~ /[a-z0-9-]+\.png$ ]] || continue
    adb pull "$p" "$out/"
  done <<< "$paths"
}
adb shell wm user-rotation lock 0
sdk='CarryoverPcmInstrumentedTest#continuousFatihaReachesOrderedDrain'
run_case "baqarah-mid-page-transport" "$sdk" -e folio 5 -e first_surah 2 -e first_ayah 27 -e preset normal
run_case "hujurat-only-49-4" "$sdk" -e folio 515 -e first_surah 49 -e first_ayah 4 -e preset normal
run_case "hujurat-same-input-with-drain-margin" "$sdk" -e folio 515 -e first_surah 49 -e first_ayah 1 -e trailing_ms 1500 -e preset normal
exit "$status"
