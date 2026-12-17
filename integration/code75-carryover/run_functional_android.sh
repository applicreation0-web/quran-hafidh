#!/usr/bin/env bash
# The emulator action invokes each input line as a separate shell command.
set -euo pipefail

adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"

result="$RUNNER_TEMP/carryover-functional.txt"
runner="com.quransafeguard.hifz.tajweedformer75.test/androidx.test.runner.AndroidJUnitRunner"
suite="com.quransafeguard.hifz.preview.CarryoverDashboardInstrumentedTest"
overall=0
if [[ "${HAAFIDH_VIRTUAL_MIC_E2E:-false}" == true ]]; then
    remote="/sdcard/Android/data/com.quransafeguard.hifz.tajweedformer75/files"
    test_app=com.quransafeguard.hifz.tajweedformer75
    # The only host capture source is the dedicated PulseAudio monitor.
    # Prove Android receives both stable test tones before asking the SDK to recognize speech.
    adb shell pm grant "$test_app" android.permission.RECORD_AUDIO
    adb shell mkdir -p "$remote"
    adb shell rm -f "$remote/ci-audio-probe-ready"
    ffmpeg -y -v error -f lavfi -i 'sine=frequency=437:sample_rate=16000:duration=1.6' \
        -f lavfi -i 'sine=frequency=739:sample_rate=16000:duration=1.6' \
        -filter_complex '[0][1]concat=n=2:v=0:a=1' -f s16le "$RUNNER_TEMP/haafidh-probe.pcm"
    feed_microphone() {
        timeout 100 paplay --raw --device=haafidh_ci --format=s16le --channels=1 --rate=16000 "$1"
    }
    await_mic_marker() {
        timeout "$3" bash -c 'until adb shell test -f "$1"; do
            if ! kill -0 "$2" 2>/dev/null; then exit 1; fi
            sleep 0.3
        done' _ "$1" "$2"
    }
    (
        adb shell am instrument -w -r -e class "${suite}#androidMicrophoneReceivesHostMonitorTones" \
            "$runner" > "$result" &
        probe=$!
        trap 'kill "$probe" 2>/dev/null || true' EXIT
        await_mic_marker "$remote/ci-audio-probe-ready" "$probe" 25 || { tail -35 "$result"; exit 1; }
        feed_microphone "$RUNNER_TEMP/haafidh-probe.pcm"
        wait "$probe" || true
        grep -E '^INSTRUMENTATION_STATUS: haafidh_mic_probe_[a-z0-9_]+=[0-9]+$' "$result" || true
        grep -Fx 'OK (1 test)' "$result" || { tail -35 "$result"; exit 1; }
    )
    run_virtual_mic() (
        set -e
        local pcm="$1" gap="$2" instrument
        printf 'Virtual mic scenario expect_gap=%s\n' "$gap"
        adb shell am force-stop "$test_app" || exit 1
        adb shell pm clear "$test_app" >/dev/null || exit 1
        adb logcat -c || exit 1
        adb shell am instrument -w -r -e class "${suite}#virtualMicrophoneProducesAndPreservesARealPageReview" \
            -e expectGap "$gap" "$runner" > "$result" &
        instrument=$!
        trap 'kill "$instrument" 2>/dev/null || true' EXIT
        timeout 105 bash -c 'until adb shell test -f "$1/e2e-mic-ready"; do
            if ! kill -0 "$2" 2>/dev/null; then exit 1; fi
            sleep 1
        done' _ "$remote" "$instrument" || { tail -35 "$result"; exit 1; }
        feed_microphone "$RUNNER_TEMP/carryover-test-assets/$pcm" || exit 1
        sleep 0.8
        adb shell touch "$remote/e2e-mic-ended" || exit 1
        wait "$instrument" || true
        grep -E '^INSTRUMENTATION_STATUS: haafidh_e2e_[a-z_]+=-?[0-9]+$' "$result" || true
        adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
        adb logcat -d -s flutter:I | grep -E 'HaafidhTerminalTrace stage=(chunk|heads|submit|worker) [a-z0-9_= ]+$' | tail -25 || true
        grep -Fx 'OK (1 test)' "$result" || { tail -35 "$result"; exit 1; }
    )
    run_virtual_mic folio-1.pcm false || exit 1
    run_virtual_mic folio-1-omit-1-3.pcm true || overall=1
    exit "$overall"
fi
if [[ "${HAAFIDH_MASKED_CORRECTION_E2E:-false}" == true ]]; then
    adb logcat -c
    adb shell am instrument -w -r -e class "${suite}#realMaskedReadingWithShortPageAndNativeReread" "$runner" > "$result" || true
    grep -E '^INSTRUMENTATION_STATUS: haafidh_masked_[a-z0-9_]+=-?[0-9]+
    adb logcat -c
    adb shell am instrument -w -r -e class "${suite}#realActiveReviewWithLongPageAndNativeReread" "$runner" > "$result" || true
    grep -E '^INSTRUMENTATION_STATUS: haafidh_active_[a-z0-9_]+=-?[0-9]+$' "$result" || true
    adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
    grep -Fx 'OK (1 test)' "$result" || { tail -45 "$result"; exit 1; }
    exit 0
fi
if [[ "${HAAFIDH_ANDROID_PCM_UI:-false}" == true ]]; then
    test_app=com.quransafeguard.hifz.tajweedformer75
    run_pcm_case() {
        local method="$1"
        shift
        adb shell am force-stop "$test_app" || return 1
        adb shell pm clear "$test_app" >/dev/null || return 1
        adb logcat -c || return 1
        adb shell am instrument -w -r -e class "$method" "$@" "$runner" > "$result" || true
        grep -E '^INSTRUMENTATION_STATUS: haafidh_(e2e|carryover)_[a-z0-9_]+=-?[0-9]+$' "$result" || true
        adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
        grep -Fx 'OK (1 test)' "$result" || { tail -35 "$result"; return 1; }
    }
    if [[ "${HAAFIDH_REPEAT_PCM_CONTROL:-false}" == true ]]; then
        printf '%s\n' 'Identical complete folio 1: SDK transport control'
        run_pcm_case 'com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest#continuousFatihaReachesOrderedDrain' \
            -e folio 1 -e preset normal || overall=1
    fi
    for gap in false true; do
        printf 'Real reader UI with PCM fixture; expect_gap=%s\n' "$gap"
        run_pcm_case "${suite}#virtualMicrophoneProducesAndPreservesARealPageReview" \
            -e directUiPcm true -e expectGap "$gap" || overall=1
    done
    exit "$overall"
fi
if [[ "${HAAFIDH_HANDOFF_ONLY:-false}" == true ]]; then
    adb shell am instrument -w -e class "${suite}#actualLearnerScreensBlockAndRedrawAfterCorrection" \
        -e checkHandoff true "$runner" > "$result"
    if ! grep -Fxq 'OK (1 test)' "$result"; then
        tail -45 "$result"
        exit 1
    fi
    grep -Fx 'OK (1 test)' "$result"
    exit 0
fi
if [[ "${HAAFIDH_BOUNDARIES_ONLY:-false}" == true ]]; then
    test_class=com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest
    for folio in 48 604; do
        printf 'Carryover boundary, folio %s\n' "$folio"
        adb shell am force-stop com.quransafeguard.hifz.tajweedformer75
        if adb shell am instrument -w -r -e class "${test_class}#continuousFatihaReachesOrderedDrain" \
            -e folio "$folio" -e preset normal "$runner" > "$result" &&
            grep -Fxq 'OK (1 test)' "$result"; then
            grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$|^OK \(1 test\)$' "$result"
        else
            grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$' "$result" || true
            grep -Eo 'java.lang.AssertionError: (Missing recognized words after a surah transition|Mismatch at [0-9]+:[0-9]+|Missing or unexpected Android transport response)|[A-Za-z][A-Za-z0-9_.]+InstrumentedTest\.java:[0-9]+' "$result" || true
            overall=1
        fi
    done
    exit "$overall"
fi
if [[ "${HAAFIDH_FOLIO5_ONLY:-false}" != true ]]; then
    if [[ "${1:?expected true or false}" == true ]]; then
        adb shell am instrument -w -e class "${suite}#mainRecitationContinuesThroughScreenOffAndWake" "$runner" > "$result"
        expected='OK (1 test)'
    else
        standard="$suite#opensAndClearsTheSameFinalReportsInBothModes,$suite#actualLearnerScreensBlockAndRedrawAfterCorrection,$suite#mainRecitationContinuesThroughScreenOffAndWake"
        adb shell am instrument -w -e class "$standard" "$runner" > "$result"
        expected='OK (3 tests)'
    fi
    if ! grep -Fx "$expected" "$result"; then
        tail -60 "$result"
        overall=1
    elif [[ "$1" == false ]]; then
        mkdir -p "$RUNNER_TEMP/carryover-captures"
        for screen in lecture-masquee revision-active; do
            adb pull "/sdcard/Android/data/com.quransafeguard.hifz.tajweedformer75/files/$screen.png" "$RUNNER_TEMP/carryover-captures/"
        done
    fi
fi

if [[ "${GITHUB_REF_NAME:-}" == fix/haafidh-code76-integration-reception ]]; then
    adb shell pm grant com.quransafeguard.hifz.tajweedformer75 android.permission.RECORD_AUDIO
    adb logcat -c
    test_class=com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest
    adb shell am instrument -w -r -e class "${test_class}#pageFiveAtAcquisitionCadence" "$runner" > "$result" || true
    grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$' "$result" || true
    adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
    adb logcat -d -s flutter:I | grep -E 'HaafidhTerminalTrace stage=(chunk|heads|submit|worker) [a-z0-9_= ]+$' || true
    if ! grep -Fx 'OK (1 test)' "$result"; then
        grep -Eo 'java.lang.AssertionError: (No live projection|Folio 5 last word|EOF to final|Fixture reached EOF|Missing or unexpected)|java.io.FileNotFoundException: folio-5\.(pcm|json)|V4_[A-Za-z0-9_]{1,60}|shortMsg=[A-Za-z0-9_. ]+|Error in [A-Za-z0-9_.#]+|No tests found|[a-z][A-Za-z0-9_.]+(Error|Exception)(:|$)|[A-Za-z][A-Za-z0-9_.]+InstrumentedTest\\.java:[0-9]+' "$result" || true
        overall=1
    fi
fi
exit "$overall"
 "$result" || true
    adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
    grep -Fx 'OK (1 test)' "$result" || { tail -45 "$result"; exit 1; }
    exit 0
fi
if [[ "${HAAFIDH_ACTIVE_CORRECTION_E2E:-false}" == true ]]; then
    adb logcat -c
    adb shell am instrument -w -r -e class "${suite}#realActiveReviewWithLongPageAndNativeReread" "$runner" > "$result" || true
    grep -E '^INSTRUMENTATION_STATUS: haafidh_active_[a-z0-9_]+=-?[0-9]+$' "$result" || true
    adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
    grep -Fx 'OK (1 test)' "$result" || { tail -45 "$result"; exit 1; }
    exit 0
fi
if [[ "${HAAFIDH_ANDROID_PCM_UI:-false}" == true ]]; then
    test_app=com.quransafeguard.hifz.tajweedformer75
    run_pcm_case() {
        local method="$1"
        shift
        adb shell am force-stop "$test_app" || return 1
        adb shell pm clear "$test_app" >/dev/null || return 1
        adb logcat -c || return 1
        adb shell am instrument -w -r -e class "$method" "$@" "$runner" > "$result" || true
        grep -E '^INSTRUMENTATION_STATUS: haafidh_(e2e|carryover)_[a-z0-9_]+=-?[0-9]+$' "$result" || true
        adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
        grep -Fx 'OK (1 test)' "$result" || { tail -35 "$result"; return 1; }
    }
    if [[ "${HAAFIDH_REPEAT_PCM_CONTROL:-false}" == true ]]; then
        printf '%s\n' 'Identical complete folio 1: SDK transport control'
        run_pcm_case 'com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest#continuousFatihaReachesOrderedDrain' \
            -e folio 1 -e preset normal || overall=1
    fi
    for gap in false true; do
        printf 'Real reader UI with PCM fixture; expect_gap=%s\n' "$gap"
        run_pcm_case "${suite}#virtualMicrophoneProducesAndPreservesARealPageReview" \
            -e directUiPcm true -e expectGap "$gap" || overall=1
    done
    exit "$overall"
fi
if [[ "${HAAFIDH_HANDOFF_ONLY:-false}" == true ]]; then
    adb shell am instrument -w -e class "${suite}#actualLearnerScreensBlockAndRedrawAfterCorrection" \
        -e checkHandoff true "$runner" > "$result"
    if ! grep -Fxq 'OK (1 test)' "$result"; then
        tail -45 "$result"
        exit 1
    fi
    grep -Fx 'OK (1 test)' "$result"
    exit 0
fi
if [[ "${HAAFIDH_BOUNDARIES_ONLY:-false}" == true ]]; then
    test_class=com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest
    for folio in 48 604; do
        printf 'Carryover boundary, folio %s\n' "$folio"
        adb shell am force-stop com.quransafeguard.hifz.tajweedformer75
        if adb shell am instrument -w -r -e class "${test_class}#continuousFatihaReachesOrderedDrain" \
            -e folio "$folio" -e preset normal "$runner" > "$result" &&
            grep -Fxq 'OK (1 test)' "$result"; then
            grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$|^OK \(1 test\)$' "$result"
        else
            grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$' "$result" || true
            grep -Eo 'java.lang.AssertionError: (Missing recognized words after a surah transition|Mismatch at [0-9]+:[0-9]+|Missing or unexpected Android transport response)|[A-Za-z][A-Za-z0-9_.]+InstrumentedTest\.java:[0-9]+' "$result" || true
            overall=1
        fi
    done
    exit "$overall"
fi
if [[ "${HAAFIDH_FOLIO5_ONLY:-false}" != true ]]; then
    if [[ "${1:?expected true or false}" == true ]]; then
        adb shell am instrument -w -e class "${suite}#mainRecitationContinuesThroughScreenOffAndWake" "$runner" > "$result"
        expected='OK (1 test)'
    else
        standard="$suite#opensAndClearsTheSameFinalReportsInBothModes,$suite#actualLearnerScreensBlockAndRedrawAfterCorrection,$suite#mainRecitationContinuesThroughScreenOffAndWake"
        adb shell am instrument -w -e class "$standard" "$runner" > "$result"
        expected='OK (3 tests)'
    fi
    if ! grep -Fx "$expected" "$result"; then
        tail -60 "$result"
        overall=1
    elif [[ "$1" == false ]]; then
        mkdir -p "$RUNNER_TEMP/carryover-captures"
        for screen in lecture-masquee revision-active; do
            adb pull "/sdcard/Android/data/com.quransafeguard.hifz.tajweedformer75/files/$screen.png" "$RUNNER_TEMP/carryover-captures/"
        done
    fi
fi

if [[ "${GITHUB_REF_NAME:-}" == fix/haafidh-code76-integration-reception ]]; then
    adb shell pm grant com.quransafeguard.hifz.tajweedformer75 android.permission.RECORD_AUDIO
    adb logcat -c
    test_class=com.quransafeguard.hifz.preview.CarryoverPcmInstrumentedTest
    adb shell am instrument -w -r -e class "${test_class}#pageFiveAtAcquisitionCadence" "$runner" > "$result" || true
    grep -E '^INSTRUMENTATION_STATUS: haafidh_carryover_[a-z0-9_]+=[0-9]+$' "$result" || true
    adb logcat -d -s HaafidhVoice:I | grep -E 'Voice (engine-ready|finished|failure-)[a-zA-Z0-9_-]* micMs=' || true
    adb logcat -d -s flutter:I | grep -E 'HaafidhTerminalTrace stage=(chunk|heads|submit|worker) [a-z0-9_= ]+$' || true
    if ! grep -Fx 'OK (1 test)' "$result"; then
        grep -Eo 'java.lang.AssertionError: (No live projection|Folio 5 last word|EOF to final|Fixture reached EOF|Missing or unexpected)|java.io.FileNotFoundException: folio-5\.(pcm|json)|V4_[A-Za-z0-9_]{1,60}|shortMsg=[A-Za-z0-9_. ]+|Error in [A-Za-z0-9_.#]+|No tests found|[a-z][A-Za-z0-9_.]+(Error|Exception)(:|$)|[A-Za-z][A-Za-z0-9_.]+InstrumentedTest\\.java:[0-9]+' "$result" || true
        overall=1
    fi
fi
exit "$overall"
