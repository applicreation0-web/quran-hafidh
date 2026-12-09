#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$(realpath -m "$1")"
upstream=c9297f4b8d85ef9bcf7fdf45101d4fc460505cee
base=57cc9df5ae87234316d420abfeb0b1bbf642ed0f
git -C "$root" diff --exit-code "$base" HEAD -- hifz-core voice-runtime \
  hifz-app/src/main/java/com/quransafeguard/hifz/preview/OfflineTilawa.java \
  hifz-app/src/main/java/com/quransafeguard/hifz/preview/VoiceTrackerProjection.java \
  hifz-app/src/main/java/com/quransafeguard/hifz/preview/VoiceObservationWindow.java \
  hifz-app/src/main/java/com/quransafeguard/hifz/preview/MushafView.java
check_approved_blob(){
  local path="$1" expected="$2" actual
  actual="$(git -C "$root" rev-parse "HEAD:$path")"
  if [[ "$actual" != "$expected" ]]; then
    printf 'Unreviewed source delta: %s\nExpected: %s\nActual:   %s\n' "$path" "$expected" "$actual" >&2
    return 1
  fi
  printf 'Approved source: %s %s\n' "$path" "$actual"
}
# The explicitly reviewed final-report changes are the only permitted Activity delta.
# Freeze the complete approved blob, not an unrestricted exception to the live-path guard.
check_approved_blob "hifz-app/src/main/java/com/quransafeguard/hifz/preview/ActiveVoiceController.java" "46ea7ab33f7e816f9b2975bed09a50eb2abb7a3c"
# e2b2b72: paused-report page selection only; live tracker and render path unchanged.
check_approved_blob "hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzSessionActivity.java" "3c4d023ed2f3e9f76b9116259e5b3a4ff7b806a9"
check_approved_blob "hifz-app/src/main/java/com/quransafeguard/hifz/preview/StudyReaderActivity.java" "f3771050fad9acf48eed1c782d77bf12a2242fa5"
check_approved_blob "hifz-app/src/main/java/com/quransafeguard/hifz/preview/HifzAudioDialog.java" "ae095b0544e27e99b648e33b57e02cd940c63d22"
mkdir -p "$out"
# Stage production transport only; never package host stress programs.
mkdir -p "$out/host-java/com/quransafeguard/phonetic"
cp "$root/zipformer-android/host/SealedPageWav.java" "$out/host-java/com/quransafeguard/phonetic/"
git init -q "$out/upstream"
git -C "$out/upstream" remote add origin https://github.com/alheekmahlib/quran_library.git
git -C "$out/upstream" fetch --depth=1 --filter=blob:none origin "$upstream"
git -C "$out/upstream" sparse-checkout init --cone
git -C "$out/upstream" sparse-checkout set lib/src/tasmee assets/quran_lab
git -C "$out/upstream" checkout --detach "$upstream"
test "$(git -C "$out/upstream" rev-parse HEAD)" = "$upstream"
mkdir -p "$out/official/lib/src/tasmee/core/services" "$out/official/assets"
cp -a "$out/upstream/lib/src/tasmee/engine" "$out/official/lib/src/tasmee/"
cp "$out/upstream/lib/src/tasmee/core/services/tasmee_reference_store.dart" "$out/official/lib/src/tasmee/core/services/"
cp -a "$out/upstream/assets/quran_lab" "$out/official/assets/"
diff -qr "$out/upstream/lib/src/tasmee/engine" "$out/official/lib/src/tasmee/engine"
cmp "$out/upstream/lib/src/tasmee/core/services/tasmee_reference_store.dart" "$out/official/lib/src/tasmee/core/services/tasmee_reference_store.dart"
diff -qr "$out/upstream/assets/quran_lab" "$out/official/assets/quran_lab"
test "$(git -C "$out/upstream" hash-object assets/quran_lab/unit_word_map.json.gz)" = ca1e474804f72e6aded32bd4b21b4cd3f31fa799
test "$(git -C "$out/upstream" hash-object assets/quran_lab/ordered_quran_phonemes.json.gz)" = 4dfbcb1fe72ddaa2de2665cf3787aa4e7de83970
# Android's asset packager consumes one .gz suffix and decompresses it.
# Wrap only the transport copy so the APK retains the exact original gzip bytes
# under Flutter's original key. Official source/assets and asset manifest stay intact.
python3 - "$out" <<'PY'
import gzip, pathlib, sys
out=pathlib.Path(sys.argv[1])
source=out/"official/assets/quran_lab"
target=out/"android-assets/flutter_assets/packages/quran_library/assets/quran_lab"
target.mkdir(parents=True,exist_ok=True)
for name in ("ordered_quran_phonemes.json.gz","unit_word_map.json.gz"):
    original=(source/name).read_bytes()
    wrapped=gzip.compress(original,mtime=0)
    assert gzip.decompress(wrapped)==original
    (target/(name+".gz")).write_bytes(wrapped)
    print("Verified transport wrapper:",name,len(original),len(wrapped))
PY
# Minimal package metadata only: no unrelated network/UI plugins. Original engine source unmodified.
cat > "$out/official/pubspec.yaml" <<'YAML'
name: quran_library
version: 5.1.0
environment:
  sdk: '>=3.3.0 <4.0.0'
dependencies:
  flutter:
    sdk: flutter
  archive: 4.3.0
  path_provider: 2.1.6
  sherpa_onnx: 1.13.8
flutter:
  assets:
    - assets/quran_lab/
YAML
flutter create --template=module --org com.quransafeguard --project-name haafidh_zipformer "$out/module"
cp "$root/zipformer-android/main.dart" "$out/module/lib/main.dart"
cat > "$out/module/pubspec.yaml" <<'YAML'
name: haafidh_zipformer
version: 0.1.0
environment:
  sdk: '>=3.3.0 <4.0.0'
dependencies:
  flutter:
    sdk: flutter
  quran_library:
    path: ../official
flutter:
  module:
    androidX: true
    androidPackage: com.quransafeguard.haafidh_zipformer
    iosBundleIdentifier: com.quransafeguard.haafidhZipformer
YAML
cd "$out/module"
flutter pub get
flutter analyze lib/main.dart
flutter build aar --no-debug --no-profile --target-platform android-arm,android-arm64,android-x64
test -n "$(find build/host/outputs/repo -name '*.aar' -print -quit)"
find build/host/outputs/repo -type f -name '*.aar' -exec sha256sum {} + > "$out/aar-sha256.txt"
flutter --version > "$out/flutter-version.txt"
