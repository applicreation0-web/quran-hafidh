#!/usr/bin/env bash
set -euo pipefail
mkdir -p adversarial-evidence/learner
apk="$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
testapk="$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
adb install -r "$apk"
adb install -r "$testapk"
pkg="${HAAFIDH_RECEPTION_PACKAGE:-com.quransafeguard.hifz.ibnkathirtest}"
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
prefix=com.quransafeguard.hifz.preview
adb shell wm size 1080x2400
adb shell wm density 480
status=0
run_case(){
  local class="$1" count="$2" name="$3"
  adb shell am instrument -w -r -e class "$prefix.$class" "$runner" | tr -d '\r' | tee "adversarial-evidence/learner/$name.txt" || status=1
  grep -Eq "^OK \($count tests?\)$" "adversarial-evidence/learner/$name.txt" || status=1
}
if [[ "${1:-}" == --masked-reader-only ]]; then
  run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#maskedReadingWithoutPrivateCuesStartsRealVoiceController' 1 masked-reading-mic
  adb shell pm revoke "$pkg" android.permission.RECORD_AUDIO || status=1
  adb pull "/sdcard/Android/data/$pkg/files" adversarial-evidence/learner/screens || status=1
  test -s adversarial-evidence/learner/screens/masked-reading-page4-voice-started.png || status=1
  exit "$status"
fi
if [[ "${1:-}" == --multipage-only ]]; then
  run_case 'TilawaAcousticReceptionInstrumentedTest#nativeMultipageFollowsPaintedFolios' 1 native-voice-multipage
  adb pull "/sdcard/Android/data/$pkg/files" adversarial-evidence/learner/screens || status=1
  exit "$status"
fi
run_case 'HifzAndMapRuntimeSmokeInstrumentedTest#eachOfficialHifzModeOpensWithoutCrash' 1 modes
run_case 'FragilityReaderVisualInstrumentedTest#sabqiLanguageRecreationKeepsARevealUntilTheMaskedRepetitionIsCounted' 1 sabqi
run_case 'FragilityReaderVisualInstrumentedTest#deepItqanRevealSurvivesAllLanguageTransitions' 1 itqan
run_case 'FragilityReaderVisualInstrumentedTest#pausedMaintenanceClosesFromReaderWithoutReplacingLaterDeepReceipt' 1 consolidation
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sabqiItqanAndVoiceReferenceUseOriginalLocalReader' 1 audio
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sharedReaderAudioSurvivesBackgroundWithoutAutomaticPlayback' 1 reading
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#maskedReadingWithoutPrivateCuesStartsRealVoiceController' 1 masked-reading-mic
# Restore the no-permission precondition of subsequent cold-start UI tests.
adb shell pm revoke "$pkg" android.permission.RECORD_AUDIO || status=1
if [[ "$pkg" != com.quransafeguard.hifz.alheekmaparity ]]; then
  run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#delayedCheckerDrainAndRepeatedLifecyclePausePreserveEvidence' 1 pause
fi
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sessionOnlyCorrectionShowsTheMushafAndNeverCreatesFutureAid' 1 session-correction
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#directMaskedReaderCounterAndCorrectionPreserveOriginalMask' 1 direct-reader-correction
adb shell pm revoke "$pkg" android.permission.RECORD_AUDIO || status=1
# Actual APK-bundled model and browser bridge. No injected checker events.
if [[ "$pkg" = com.quransafeguard.hifz.alheekmaparity ]]; then
  run_case 'HeekmaAcousticInstrumentedTest#verifiedHussaryAndSilenceUseOfficialAndroidEngine' 1 heekma-acoustic
  run_case 'HeekmaAcousticInstrumentedTest#officialMicrophoneSessionStartsPausesResumesAndStops' 1 heekma-native-session
else
  run_case 'TilawaAcousticReceptionInstrumentedTest#packagedEngineConsumesRealPcmAndRemainsConservative' 1 acoustic
  run_case 'TilawaAcousticReceptionInstrumentedTest#nativeMultipageFollowsPaintedFolios' 1 native-voice-multipage
  run_case 'TilawaAcousticReceptionInstrumentedTest#nativeMaskedLectureFollowsPaintedFolios' 1 native-masked-lecture
fi
# Targeted coverage of populated, real learner sessions (not only opening a screen).
run_case 'FragilityReaderVisualInstrumentedTest#threePageBatchAdvancesResumesDefersAndReturnsWithoutActiveCredit' 1 active-manual-multipage
run_case 'FragilityReaderVisualInstrumentedTest#populatedFragilityHistorySeparatesRecentArchiveAndPendingAcrossLocales' 1 populated-fragility-history
adb pull "/sdcard/Android/data/$pkg/files" adversarial-evidence/learner/screens || status=1

# Distinct emulated screen geometries; no claim of physical e-ink qualification.
# Keep each viewport's evidence separate and remove old captures before testing.
for spec in smartphone:1080x2400:480 boox-sim:1264x1680:240 tablet-sim:1600x2560:320; do
  IFS=: read -r device size density <<< "$spec"
  dest="adversarial-evidence/learner/viewports/$device"
  mkdir -p "$dest"
  adb shell wm size "$size" || status=1
  adb shell wm density "$density" || status=1
  { adb shell wm size; adb shell wm density; } > "$dest/display.txt"
  for profile in SMARTPHONE BOOX TABLET; do
    adb shell rm -f "/sdcard/Android/data/$pkg/files/approved-bar-$profile.png" || status=1
  done
  run_case 'FragilityReaderVisualInstrumentedTest#approvedActiveReviewBarDuringJokerAcrossProfiles' 1 "active-joker-$device"
  for profile in SMARTPHONE BOOX TABLET; do
    adb pull "/sdcard/Android/data/$pkg/files/approved-bar-$profile.png" "$dest/approved-bar-$profile.png" || status=1
  done
done
adb shell wm size 1080x2400 || status=1
adb shell wm density 480 || status=1
exit "$status"
