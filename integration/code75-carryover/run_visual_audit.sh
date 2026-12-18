#!/usr/bin/env bash
set -euo pipefail
app=com.quransafeguard.hifz.tajweedformer75
root="/sdcard/Android/data/$app/files"
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"
suite=com.quransafeguard.hifz.preview.CarryoverDashboardInstrumentedTest
out="${RUNNER_TEMP:?}/haafidh-visual"
mkdir -p "$out"
adb install -r "$(find hifz-app/build/outputs/apk/debug -name '*.apk' -print -quit)"
adb install -r "$(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -print -quit)"
reset_display(){ adb shell wm size reset || true; adb shell wm density reset || true; adb shell wm user-rotation free || true; }
trap reset_display EXIT
status=0
for profile in smartphone profil-boox; do
    adb shell wm user-rotation lock 0
    if [[ "$profile" == smartphone ]]; then
        adb shell wm density 160
        adb shell wm size 432x891
    else
        adb shell wm density 225
        adb shell wm size 1264x1680
    fi
    methods=(actualFatihaHitOffersOnlyTheTwoOverlappingCorrections coldWordAudioInAirplaneModeCanBeDeferredWithoutCorrectingOtherWords)
    for method in "${methods[@]}"; do
        adb shell am force-stop "$app"
        adb shell pm clear "$app" >/dev/null
        printf 'Visual case: %s %s\n' "$profile" "$method"
        adb shell am instrument -w -r -e class "${suite}#${method}" -e auditVisual "$profile" "$runner" > "$out/test.txt" || true
        if grep -Fxq 'OK (1 test)' "$out/test.txt"; then
            grep -Fx 'OK (1 test)' "$out/test.txt"
            paths=""
            for attempt in 1 2 3 4 5; do
                timeout 12 adb wait-for-device || true
                paths="$(adb shell "ls '$root'/*.png 2>/dev/null" | tr -d '\r')" && break
                sleep 2
            done
            if [[ -z "$paths" ]]; then status=1; continue; fi
            while IFS= read -r path; do
                [[ "$path" =~ /[0-9][0-9]-[a-z0-9-]+\.png$ ]] || continue
                adb pull "$path" "$out/"
            done <<< "$paths"
        else
            tail -35 "$out/test.txt"
            status=1
        fi
    done
done
adb shell am force-stop "$app"
adb shell pm clear "$app" >/dev/null
adb shell am instrument -w -r -e class "${suite}#finalReportExplainsOnlyVerifiedNativeSoundPairs" "$runner" > "$out/test.txt" || true
grep -Fx 'OK (1 test)' "$out/test.txt" || { tail -35 "$out/test.txt"; status=1; }
for profile in SMARTPHONE TABLET; do
    if [[ "$profile" == SMARTPHONE ]]; then size=891x432; density=160; tag=smartphone; else size=1920x1200; density=240; tag=tablette; fi
    adb shell am force-stop "$app"
    adb shell pm clear "$app" >/dev/null
    adb shell wm density "$density"
    adb shell wm size "$size"
    echo "Visual landscape case: $profile"
    adb shell am instrument -w -r -e class "${suite}#denseRailChoosesExactWordBeforeOpeningMicrophone" \
        -e visual_profile "$profile" -e visual_orientation landscape "$runner" > "$out/test.txt" || true
    if grep -Fxq 'OK (1 test)' "$out/test.txt"; then
        grep -Fx 'OK (1 test)' "$out/test.txt"
        adb pull "$root/frise-${profile,,}-landscape.png" "$out/07-correction-paysage-$tag.png"
    else
        tail -40 "$out/test.txt"
        status=1
    fi
done
exit "$status"
