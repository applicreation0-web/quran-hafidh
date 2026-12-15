#!/usr/bin/env bash
set -euo pipefail
pkg=com.quransafeguard.hifz.alheekmaparity
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
prefix=com.quransafeguard.hifz.preview
adb shell cmd connectivity airplane-mode enable
adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
status=0
run_case(){
  local profile="$1" case_name="$2" dest="$3"
  mkdir -p "$dest"
  adb shell pm clear "$pkg"
  if ! adb shell am instrument -w -r -e haafidhAuditProfile "$profile" -e class "$prefix.$case_name" "$runner" | tr -d '\r' | tee "$dest/instrumentation.txt"; then status=1; fi
  grep -Eq '^OK \([1-9][0-9]* tests?\)$' "$dest/instrumentation.txt" || status=1
  adb pull "/sdcard/Android/data/$pkg/files" "$dest/screens" || true
}
for spec in compact320:960x2160:480:SMARTPHONE phone411:1233x2700:480:SMARTPHONE phone-landscape:2400x1080:480:SMARTPHONE boox-sim:1264x1680:240:BOOX tablet-sim:1600x2560:320:TABLET; do
  IFS=: read -r device size density profile <<< "$spec"
  adb shell wm size "$size"
  adb shell wm density "$density"
  run_case "$profile" 'TilawaLearnerAudioAndPauseInstrumentedTest#correctionLevelsKeepCounterRailMaskAndJournalConsistent' "three-diagnostics/$device"
done
# The previous full campaign qualified microphone, audio, pause, navigation and slots.
# For a presentation-only retest, keep the same five-profile guide/counter/rail assertions.
if [[ "${HAAFIDH_GUIDE_ONLY:-0}" == 1 ]]; then exit "$status"; fi
adb shell wm size 1080x2400
adb shell wm density 480
run_case SMARTPHONE 'FragilityReaderVisualInstrumentedTest#approvedActiveReviewBarDuringJokerAcrossProfiles' 'three-diagnostics/navigation'
run_case SMARTPHONE 'HeekmaAcousticInstrumentedTest#officialMicrophoneSessionStartsPausesResumesAndStops' 'three-diagnostics/microphone'
run_case SMARTPHONE 'HeekmaAcousticInstrumentedTest#verifiedHussaryAndSilenceUseOfficialAndroidEngine' 'three-diagnostics/audio'
run_case SMARTPHONE 'TilawaLearnerAudioAndPauseInstrumentedTest#delayedCheckerDrainAndRepeatedLifecyclePausePreserveEvidence' 'three-diagnostics/pause'
run_case SMARTPHONE 'ActiveReviewSlotsInstrumentedTest' 'three-diagnostics/calendar-and-slots'
exit "$status"
