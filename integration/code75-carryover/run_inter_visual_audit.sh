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
  timeout 240 adb shell am instrument -w -r -e class "$suite.$class" "$@" "$runner" > "$out/$id.log" || true
  if grep -Eq '^OK \([0-9]+ tests?\)' "$out/$id.log"; then
    grep -E '^OK \([0-9]+ tests?\)' "$out/$id.log"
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
adb shell settings put system font_scale 1.0
adb shell wm user-rotation lock 0
adb shell wm density 240
adb shell wm size 1200x1600
for lang in fr en wo; do
  run_case "boox-ui-$lang" InterUiInstrumentedTest -e inter_profile boox -e inter_locale "$lang"
  run_case "boox-correction-$lang" 'CarryoverDashboardInstrumentedTest#actualFatihaHitOffersOnlyTheTwoOverlappingCorrections' \
   -e auditVisual profil-boox -e inter_locale "$lang"
done
adb shell settings put system font_scale 1.3
run_case "boox-ui-wo-grand" InterUiInstrumentedTest -e inter_profile boox -e inter_locale wo -e inter_display_tag -grand
adb shell settings put system font_scale 1.0
adb shell wm density 160
adb shell wm size 432x891
run_case "smartphone-ui-wo" InterUiInstrumentedTest -e inter_profile smartphone -e inter_locale wo
run_case "smartphone-correction-wo" 'CarryoverDashboardInstrumentedTest#actualFatihaHitOffersOnlyTheTwoOverlappingCorrections' \
  -e auditVisual smartphone -e inter_locale wo
adb shell wm size 891x432
run_case "smartphone-paysage" 'CarryoverDashboardInstrumentedTest#denseRailChoosesExactWordBeforeOpeningMicrophone' \
  -e visual_profile SMARTPHONE -e visual_orientation landscape
mv "$out/frise-smartphone-landscape.png" "$out/07-correction-paysage-smartphone.png" || status=1
adb shell wm density 240
adb shell wm size 1920x1200
run_case "tablette-ui-en" InterUiInstrumentedTest -e inter_profile tablette -e inter_locale en
exit "$status"
