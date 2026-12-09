#!/usr/bin/env bash
set -euo pipefail
mkdir -p adversarial-evidence/learner
apk="$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
testapk="$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
adb install -r "$apk"
adb install -r "$testapk"
pkg=com.quransafeguard.hifz.ibnkathirtest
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
run_case 'HifzAndMapRuntimeSmokeInstrumentedTest#eachOfficialHifzModeOpensWithoutCrash' 1 modes
run_case 'FragilityReaderVisualInstrumentedTest#sabqiLanguageRecreationKeepsARevealUntilTheMaskedRepetitionIsCounted' 1 sabqi
run_case 'FragilityReaderVisualInstrumentedTest#deepItqanRevealSurvivesAllLanguageTransitions' 1 itqan
run_case 'FragilityReaderVisualInstrumentedTest#pausedMaintenanceClosesFromReaderWithoutReplacingLaterDeepReceipt' 1 consolidation
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sabqiItqanAndVoiceReferenceUseOriginalLocalReader' 1 audio
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sharedReaderAudioSurvivesBackgroundWithoutAutomaticPlayback' 1 reading
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#delayedCheckerDrainAndRepeatedLifecyclePausePreserveEvidence' 1 pause
run_case 'TilawaLearnerAudioAndPauseInstrumentedTest#sessionOnlyCorrectionShowsTheMushafAndNeverCreatesFutureAid' 1 session-correction
# Actual APK-bundled model and browser bridge. No injected checker events.
run_case 'TilawaAcousticReceptionInstrumentedTest#packagedEngineConsumesRealPcmAndRemainsConservative' 1 acoustic
adb pull "/sdcard/Android/data/$pkg/files" adversarial-evidence/learner/screens || status=1
exit "$status"
