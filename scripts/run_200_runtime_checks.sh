#!/usr/bin/env bash
set -euo pipefail

test -z "${AYAH_THEMES_PRIVATE_114:-}"
test -z "${HIFZ_KEYSTORE_PATH:-}"
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
target=com.quransafeguard.hifz.ibnkathirtest
package=com.quransafeguard.hifz.preview
evidence=haafidh-runtime-evidence
device_dir="/sdcard/Android/data/$target/files"
runner="$target.test/androidx.test.runner.AndroidJUnitRunner"
fragility="$package.FragilityReaderVisualInstrumentedTest#standaloneVisibleMaskedAndDeferredPreserveAllAcquisitionAndActiveEvidence"

synthetic_init="$PWD/scripts/synthetic_reading.init.gradle"
reference="${1:?Expected the pinned 1.17.24 and 2.0.0 checkouts, or --min-sdk}"
if [[ "$reference" == --min-sdk ]]; then
    test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 26
    mkdir -p "$evidence/api26"
    adb shell dumpsys webviewupdate > "$evidence/api26/webview.txt"
    grep -Eq 'Current WebView package.*com\.' "$evidence/api26/webview.txt"
else
    previous_candidate="${2:?Expected the pinned 2.0.0 candidate checkout}"
    test "$(git -C "$reference" rev-parse HEAD)" = fe271ca6c3dff7b9e31ca5b0a2801c9fece3be0c
    test "$(git -C "$previous_candidate" rev-parse HEAD)" = 80cf1458948baf621bf0d7d725530b1535c68fd0
    official64="${3:?Expected the pinned official code64 source checkout}"
    test "$(git -C "$official64" rev-parse HEAD)" = b6b947b31bcc11b30f3e568e13270322515f5984
    for checkout in "$reference" "$previous_candidate" "$official64"; do
        test ! -d "$checkout/hifz-app/src/private114/assets"
        gradle --no-daemon --init-script "$synthetic_init" -p "$checkout" :hifz-app:assembleDebug :hifz-app:assembleDebugAndroidTest
    done
fi
gradle --no-daemon --init-script "$synthetic_init" :hifz-app:assembleDebug :hifz-app:assembleDebugAndroidTest
mapfile -t app_apk < <(find hifz-app/build/outputs/apk/debug -name '*.apk' -type f)
mapfile -t test_apk < <(find hifz-app/build/outputs/apk/androidTest/debug -name '*.apk' -type f)
test "${#app_apk[@]}" -eq 1
test "${#test_apk[@]}" -eq 1
check_synthetic_apk() {
    local asset_index
    asset_index="$(zipinfo -1 "$1")" || return 1
    if grep -Eq '^assets/(tafsir/|reading_packs/|atlas_private/|ayah_themes_private/|atlas/atlas_display_catalog_v1.json$)' <<< "$asset_index"; then
        echo "Unexpected private corpus in synthetic APK"
        return 1
    fi
}
check_synthetic_apk "${app_apk[0]}"

instrument() {
    local tests="$1" count="$2" output="$3"
    shift 3
    adb shell am instrument -w -r -e class "$tests" "$@" "$runner" | tr -d '\r' | tee "$output" || return 1
    grep -Eq "^OK \\($count tests?\\)$" "$output" || return 1
    grep -Fxq 'INSTRUMENTATION_CODE: -1' "$output"
}

run_update() {
    local checkout="$1" previous_code="$2"
    local -a old_app old_test
    mapfile -t old_app < <(find "$checkout/hifz-app/build/outputs/apk/debug" -name '*.apk' -type f)
    mapfile -t old_test < <(find "$checkout/hifz-app/build/outputs/apk/androidTest/debug" -name '*.apk' -type f)
    test "${#old_app[@]}" -eq 1
    test "${#old_test[@]}" -eq 1
    check_synthetic_apk "${old_app[0]}"
    local destroy="$package.ProcessDeathPersistenceInstrumentedTest"
    local dest="$evidence/debug-update-$previous_code-to-65"
    mkdir -p "$dest"
    adb install -r "${old_app[0]}"
    adb install -r "${old_test[0]}"
    adb shell dumpsys package "$target" > "$dest/before.txt"
    grep -Eq "^ *versionCode=$previous_code( |$)" "$dest/before.txt"
    local first_install
    first_install="$(awk -F= '/firstInstallTime=/{print $2; exit}' "$dest/before.txt")"
    test -n "$first_install"
    instrument "$destroy#a_prepareFixtureForExternalForceStop" 1 "$dest/prepare.txt"
    adb shell am force-stop "$target"
    adb install -r "${app_apk[0]}"
    adb install -r "${test_apk[0]}"
    adb shell dumpsys package "$target" > "$dest/after.txt"
    grep -Eq '^ *versionCode=65( |$)' "$dest/after.txt"
    test "$first_install" = "$(awk -F= '/firstInstallTime=/{print $2; exit}' "$dest/after.txt")"
    instrument "$destroy#b_verifyFixtureAfterExternalForceStop" 1 "$dest/verify.txt" -e strictAndroidUpdate true
}

run_case() {
    local size="$1" density="$2" font="$3" tests="$4" count="$5"
    shift 5
    local dest="$evidence/${size}-font${font}"
    mkdir -p "$dest"
    adb shell am force-stop "$target"
    adb shell wm size "$size"
    adb shell wm density "$density"
    adb shell settings put system font_scale "$font"
    test "$(adb shell settings get system font_scale | tr -d '\r')" = "$font"
    for screenshot in "$@"; do
        adb shell rm -f "$device_dir/$screenshot.png"
    done
    local status=0
    local -a profile_args=()
    if [[ -n "${HAAFIDH_DISPLAY_MATRIX_PROFILE:-}" ]]; then
        profile_args=(-e displayMatrixProfile "$HAAFIDH_DISPLAY_MATRIX_PROFILE")
    fi
    instrument "$tests" "$count" "$dest/result.txt" "${profile_args[@]}" || status=1
    for screenshot in "$@"; do
        adb pull "$device_dir/$screenshot.png" "$dest/" || status=1
        test -s "$dest/$screenshot.png" || status=1
    done
    if (( status != 0 )); then
        adb exec-out screencap -p > "$dest/failure-screen.png" || true
        adb shell dumpsys activity top > "$dest/failure-activity.txt" || true
    fi
    return "$status"
}

if [[ "$reference" == --min-sdk ]]; then
    adb install -r "${app_apk[0]}"
    adb install -r "${test_apk[0]}"
    instrument "$package.ReadingConsultationInstrumentedTest,$package.HaafidhLanguagePersistenceInstrumentedTest,$package.BackupSchemaRejectedInstrumentedTest" \
        12 "$evidence/api26/result.txt"
    exit 0
fi

# These unused apps have displayed ANR dialogs over Haafidh on the disposable
# Google APIs image, invalidating accessibility queries and folio screenshots.
# Leave ANR reporting enabled for Haafidh and the rest of the emulator.
for package_name in com.google.android.apps.nexuslauncher com.google.android.apps.messaging; do
    if [[ -n "$(adb shell pm path "$package_name" | tr -d '\r')" ]]; then
        adb shell pm disable-user --user 0 "$package_name"
    fi
done

consultation="$package.ReadingConsultationInstrumentedTest#offlinePanelKeepsVerseAndFontOnRecreationAndClosesOnMask"
frames=(fragilite-visible fragilite-masquee fragilite-cible fragilite-reprise)
run_update "$reference" 62
# Only disposable synthetic emulator packages with the debug suffix are uninstalled.
adb uninstall "$target.test"
adb uninstall "$target"
run_update "$previous_candidate" 63
adb uninstall "$target.test"
adb uninstall "$target"
run_update "$official64" 64
phone_cases=(
    "$package.HaafidhLanguagePersistenceInstrumentedTest"
    "$package.ProcessDeathPersistenceInstrumentedTest#exportHoldsTheRestoreLockForEveryStore"
    "$fragility"
    "$package.FragilityReaderVisualInstrumentedTest#languageRecreationKeepsOutstandingAssistedRecall"
    "$package.FragilityReaderVisualInstrumentedTest#languageRecreationKeepsPausedTimedRecall"
    "$package.FragilityReaderVisualInstrumentedTest#legacyTimedCorrectionMigratesWithoutMandatoryTimeOrLosingAnyOfTwelvePages"
    "$package.BooxTodaySelectedDayInstrumentedTest#localizedRailShowsSevenDistinctDaysAndSpansTheYearBoundary"
    "$package.FragilityReaderVisualInstrumentedTest#sabqiLanguageRecreationKeepsARevealUntilTheMaskedRepetitionIsCounted"
    "$package.ReadingConsultationInstrumentedTest"
    "$package.CorrespondenceContextInstrumentedTest#relationTitleAndHeaderFollowTheLocaleWithoutChangingVersePartners"
    "$package.BackupSchemaRejectedInstrumentedTest"
    "$package.FragilityReaderVisualInstrumentedTest#deepItqanRevealSurvivesAllLanguageTransitions"
    "$package.FragilityReaderVisualInstrumentedTest#pausedMaintenanceClosesFromReaderWithoutReplacingLaterDeepReceipt"
)
phone_tests="$(IFS=,; printf '%s' "${phone_cases[*]}")"
matrix_status=0
run_case 720x1600 360 1.0 "$phone_tests" 22 \
    "${frames[@]}" fragility-fr fragility-en fragility-wo setup-summary-en \
    calendar-fr calendar-en calendar-wo parcours-fr parcours-en parcours-wo consultation-synthetic \
    settings-fr settings-en settings-wo corpus-fr corpus-en corpus-wo \
    diagnostic-fr diagnostic-en diagnostic-wo || matrix_status=1
run_case 1080x2400 440 1.0 "$fragility,$consultation" 2 "${frames[@]}" consultation-synthetic || matrix_status=1
run_case 900x1200 220 1.5 "$fragility,$consultation" 2 "${frames[@]}" consultation-synthetic || matrix_status=1
run_case 1404x1872 240 1.5 "$fragility,$consultation" 2 "${frames[@]}" consultation-synthetic || matrix_status=1
display_matrix="$package.DisplayProfileInstrumentedTest#localizedPickerPersistsProfileWithoutChangingHifz"
reader_rotation="$package.DisplayProfileInstrumentedTest#readerConsultationKeepsItsActionsAfterRotation"
display_shots=(display-profile-fr display-profile-en display-profile-wo)
HAAFIDH_DISPLAY_MATRIX_PROFILE=SMARTPHONE run_case 720x1280 360 1.35 "$display_matrix,$reader_rotation" 2 \
    "${display_shots[@]}" consultation-portrait consultation-landscape || matrix_status=1
HAAFIDH_DISPLAY_MATRIX_PROFILE=BOOX run_case 960x1280 240 1.5 "$display_matrix" 1 "${display_shots[@]}" || matrix_status=1
HAAFIDH_DISPLAY_MATRIX_PROFILE=TABLET run_case 1280x1920 240 1.5 "$display_matrix" 1 "${display_shots[@]}" || matrix_status=1
# Isolated follow-up: new tests use separate evidence folders and synthetic assets.
all_transitions="$package.DisplayProfileInstrumentedTest#all36LocalizedProfileTransitionsPreserveHifzBackup"
reader_transition="$package.DisplayProfileInstrumentedTest#readerRestoresTranslationCursorAcrossProfileChanges"
credit_invariance="$package.HifzAndMapRuntimeSmokeInstrumentedTest#displayRecreationDoesNotAwardHifzCredit"
run_case 720x1440 360 1.0 "$all_transitions,$reader_transition,$credit_invariance" 3 || matrix_status=1
adb shell dumpsys activity exit-info "$target" > "$evidence/activity-exits.txt"
exit "$matrix_status"
