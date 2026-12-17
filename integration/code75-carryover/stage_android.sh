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
# Test the pinned native scorer/reference boundary before packaging.
mkdir -p test
cp "$source_dir/test/worker_drain_test.dart" test/
flutter test test/worker_drain_test.dart
# Flutter's AAR publisher asks AGP for a Javadoc classifier. The SDK plugin's
# Dokka worker cannot read this JDK's sealed classes (PermittedSubclasses).
# Skip only that documentation task for this module; compile and package the
# unchanged official plugin as usual.
carryover_init_dir="${GRADLE_USER_HOME:-${HOME}/.gradle}/init.d"
mkdir -p "$carryover_init_dir"
carryover_init="$(mktemp "$carryover_init_dir/haafidh-carryover-XXXXXXXX.gradle")"
trap 'rm -f -- "$carryover_init"' EXIT
cat > "$carryover_init" <<'GROOVY'
if (System.getenv('HAAFIDH_CARRYOVER_CENTRAL_ALTERNATE') == '1') {
    gradle.beforeSettings { settings ->
        settings.pluginManagement.repositories.maven {
            name = 'MavenCentralKotlinFallback'
            url = 'https://repo1.maven.org/maven2'
            content { includeGroupByRegex('org[.]jetbrains[.]kotlin([.].*)?') }
        }
    }
}
gradle.beforeProject { project ->
    def module = System.getenv('HAAFIDH_CARRYOVER_AAR_ROOT')
    if (module != null &&
            project.rootProject.projectDir.canonicalFile == new File(module, '.android').canonicalFile &&
            project.name == 'quranlab_tajweedformer') {
        project.tasks.matching { task -> task.name == 'javaDocReleaseGeneration' }.configureEach {
            enabled = false
        }
    }
}
GROOVY
HAAFIDH_CARRYOVER_AAR_ROOT="$out/module" \
  flutter build aar --no-debug --no-profile --target-platform android-arm,android-arm64,android-x64
find build/host/outputs/repo -type f -name '*.aar' -exec sha256sum {} + > "$out/aar-sha256.txt"
test -s "$out/aar-sha256.txt"
cp pubspec.lock "$out/pubspec.lock"
