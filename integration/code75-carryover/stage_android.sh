#!/usr/bin/env bash
set -euo pipefail

source_dir="$(cd "$(dirname "$0")" && pwd)"
out="$(realpath -m "${1:?provide an empty staging directory}")"
mkdir -p "$out"
if [ -e "$out/module" ]; then
  echo "Android carryover staging directory already contains a module." >&2
  exit 1
fi

flutter create --template=module --org com.quransafeguard   --project-name haafidh_code75_carryover "$out/module"
cd "$out/module"
cp "$source_dir"/lib/*.dart lib/
cp "$source_dir/stage_transport.py" .
cp "$source_dir/pubspec.yaml" pubspec.yaml
cat >> pubspec.yaml <<'YAML'
flutter:
  assets:
    - LICENSE-Quran-Tarteel.txt
  module:
    androidX: true
    androidPackage: com.quransafeguard.haafidh_code75_carryover
    iosBundleIdentifier: com.quransafeguard.haafidhCode75Carryover
YAML
python3 stage_transport.py
cp .upstream-quran-tarteel/LICENSE LICENSE-Quran-Tarteel.txt

flutter pub get
flutter analyze lib
flutter build aar --no-debug --no-profile --target-platform android-arm,android-arm64,android-x64
find build/host/outputs/repo -type f -name '*.aar' -exec sha256sum {} + > "$out/aar-sha256.txt"
test -s "$out/aar-sha256.txt"
cp pubspec.lock "$out/pubspec.lock"
