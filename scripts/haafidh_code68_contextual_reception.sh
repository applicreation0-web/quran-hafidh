#!/usr/bin/env bash
set -e -o pipefail
pkg=com.quransafeguard.hifz.alheekmaparity
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
prefix=com.quransafeguard.hifz.preview
mkdir -p final-contextual
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
status=0
run_case(){
  local class="$1" profile="$2" dest="$3"
  mkdir -p "$dest"
  adb shell am instrument -w -r -e haafidhAuditProfile "$profile" -e class "$prefix.$class" "$runner" | tr -d '\r' | tee "$dest/instrumentation.txt" || status=1
  grep -Fx 'OK (1 test)' "$dest/instrumentation.txt" || status=1
  adb pull "/sdcard/Android/data/$pkg/files" "$dest/screens" || status=1
}
for spec in compact320:960x2160:480:SMARTPHONE phone411:1233x2700:480:SMARTPHONE phone-landscape:2400x1080:480:SMARTPHONE boox-sim:1264x1680:240:BOOX tablet-sim:1600x2560:320:TABLET; do
  IFS=: read -r device size density profile <<< "$spec"
  adb shell wm size "$size"
  adb shell wm density "$density"
  adb shell pm clear "$pkg"
  run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#patternedHighlightsKeepGlyphsMaskAndDiagnosticIdentity' "$profile" "final-contextual/$device-patterns"
  adb shell pm clear "$pkg"
  run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#directMaskedReaderCounterAndCorrectionPreserveOriginalMask' "$profile" "final-contextual/$device"
  adb shell pm clear "$pkg"
  run_case 'FragilityReaderVisualInstrumentedTest#activeContextualReviewNeverDuplicatesControlsOrCreditsLearning' "$profile" "final-contextual/$device-active"
  if [[ "$device" == phone411 || "$device" == boox-sim ]]; then
    adb shell pm clear "$pkg"
    run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#contextualCorrectionDensityAndFiveFoliosPreserveLiveReader' "$profile" "final-contextual/$device-density"
  fi
done
adb shell wm size 1080x2400
adb shell wm density 480
adb shell pm clear "$pkg"
run_case 'FragilityReaderVisualInstrumentedTest#approvedActiveReviewBarDuringJokerAcrossProfiles' SMARTPHONE final-contextual/active-idle
adb shell wm size reset
adb shell wm density reset
exit "$status"
