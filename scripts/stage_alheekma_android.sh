#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$(realpath -m "$1")"
upstream=a292b6da4e74e6c1f7d8093b08b3c423a74d7c69
mkdir -p "$out"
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
git -C "$out/upstream" show HEAD:LICENSE > "$out/official/assets/quran_lab/LICENSE-QuranLibrary-MIT.txt"
(
  cd "$out/official/assets/quran_lab"
  sha256sum -c <<'HASHES'
252c10687e442aa9291973065fae19fa39bcd681c4f5612ec496a647e20b43a1  tokens.txt
21f32ff4a10abdd2f9676e616b5f53c79dc64d10941a1ce511b636926b789242  ordered_quran_phonemes.json.gz
607f3d9bbc254b6ce85837e053074d37e3d35de23aa3b9951fd8f5f9693fb55f  unit_word_map.json.gz
HASHES
)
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
version: 5.2.0
environment:
  sdk: '>=3.3.0 <4.0.0'
dependencies:
  flutter:
    sdk: flutter
  # Versions from the upstream Al-Heekma application lockfile, not tuning.
  archive: 4.7.1
  dio: 5.11.1
  get: 4.7.3
  path: 1.9.1
  path_provider: 2.1.6
  record: 7.2.0
  record_android: 2.3.0
  record_platform_interface: 2.2.0
  sherpa_onnx: 2.0.4
  sherpa_onnx_android_arm64: 2.0.4
  sherpa_onnx_android_armeabi: 2.0.4
  sherpa_onnx_android_x86_64: 2.0.4
flutter:
  assets:
    - assets/quran_lab/
YAML
flutter create --template=module --org com.quransafeguard --project-name haafidh_alheekma "$out/module"
cp "$root/alheekma-android/main.dart" "$out/module/lib/main.dart"
cp "$root/alheekma-android/native_session_port.dart" "$out/module/lib/native_session_port.dart"
cat > "$out/module/pubspec.yaml" <<'YAML'
name: haafidh_alheekma
version: 0.1.0
environment:
  sdk: '>=3.3.0 <4.0.0'
dependencies:
  flutter:
    sdk: flutter
  quran_library:
    path: ../official
dev_dependencies:
  flutter_test:
    sdk: flutter
flutter:
  module:
    androidX: true
    androidPackage: com.quransafeguard.haafidh_alheekma
    iosBundleIdentifier: com.quransafeguard.haafidhAlheekma
YAML
cd "$out/module"
flutter pub get
flutter analyze lib
mkdir -p test
cp "$root/alheekma-android/coverage_test.dart" test/coverage_test.dart
flutter test test/coverage_test.dart
build_log="$out/flutter-aar.log"
for attempt in 1 2 3; do
  if flutter build aar --no-debug --no-profile --target-platform android-arm,android-arm64,android-x64 2>&1 | tee "$build_log"; then
    break
  fi
  if [ "$attempt" -eq 3 ] || ! grep -Eq '(429|Too Many Requests)' "$build_log"; then
    exit 1
  fi
  sleep "$((attempt * 25))"
done
test -n "$(find build/host/outputs/repo -name '*.aar' -print -quit)"
find build/host/outputs/repo -type f -name '*.aar' -exec sha256sum {} + > "$out/aar-sha256.txt"
flutter --version > "$out/flutter-version.txt"
