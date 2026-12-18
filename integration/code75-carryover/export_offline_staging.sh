#!/usr/bin/env bash
# Same CMS transfer envelope and recipient as the historical code 73/74 builds.
set -euo pipefail

sdk_tools="$ANDROID_HOME/build-tools/36.0.0"
code="${1:-75}"
case "$code" in 75|76) ;; *) exit 2 ;; esac
out="$RUNNER_TEMP/carryover${code}-offline"
staged="$out/input"
mkdir -p "$staged/build-tools/lib"
apk="$(find hifz-app/build-private114/outputs/apk/release -maxdepth 1 -name '*.apk' -print -quit)"
test -s "$apk"
"$sdk_tools/aapt" dump badging "$apk" > "$out/badging.txt"
grep -Fq "package: name='com.quransafeguard.hifz' versionCode='$code' versionName='2.1.0'" "$out/badging.txt"
if grep -q '^application-debuggable' "$out/badging.txt"; then exit 1; fi
"$sdk_tools/aapt" dump permissions "$apk" > "$out/permissions.txt"
grep -Fq android.permission.RECORD_AUDIO "$out/permissions.txt"
grep -Fq android.permission.INTERNET "$out/permissions.txt"
grep -Fq android.permission.ACCESS_NETWORK_STATE "$out/permissions.txt"
if grep -Fq android.permission.QUERY_ALL_PACKAGES "$out/permissions.txt"; then exit 1; fi
if "$sdk_tools/apksigner" verify "$apk" >/dev/null 2>&1; then exit 1; fi
python3 - "$apk" "$code" <<'PYCODE'
import sys
import zipfile
from pathlib import Path

with zipfile.ZipFile(sys.argv[1]) as apk:
    names = apk.namelist()
    assert len(names) == len(set(names)) and apk.testzip() is None
    if sys.argv[2] == "76":
        expected = {f"assets/quranhive/{s:03d}.qhw" for s in range(1,115)}
        actual = {name for name in names if name.startswith("assets/quranhive/") and not name.endswith("/")}
        assert actual == expected, "The Code 76 stage must carry all 114 QuranHive word indexes"
        for name in expected:
            with apk.open(name) as index:
                assert index.read(2) == bytes((31,139)), "Expected a gzip-compressed word index"
    blocked = ("assets/atlas_private/", "assets/ayah_themes_private/",
               "assets/reading_packs/", "assets/reading_review/", "assets/quranlab/",
               "assets/tafsir/al_jalalayn_", "assets/alheekma/", "assets/voice/", "assets/phonetic/")
    private_paths = {
        'assets/' + line.split('  ', 1)[1]
        for line in Path('scripts/haafidh_210_private_assets.sha256').read_text().splitlines()
    }
    private_paths.add("assets/atlas/atlas_localized_titles_v1.json")
    assert not (private_paths & set(names))
    assert not any(n.startswith(blocked) or n.endswith((".mp3", ".wav", ".ogg")) for n in names)
    assert all(f"lib/{abi}/libapp.so" in names for abi in ("arm64-v8a", "x86_64"))
PYCODE
certificate="integration/code75-carryover/private-transfer-recipient.pem"
openssl x509 -checkend 0 -noout -in "$certificate"
openssl x509 -in "$certificate" -noout -fingerprint -sha256 |
  grep -Fq '7C:62:54:DB:6A:5F:F4:DF:EB:00:E0:19:30:D1:50:22:C5:DF:4A:7B:05:37:DD:CA:80:96:A4:FB:E4:6E:2F:40'
install -m 0644 "$apk" "$staged/Haafidh${code}-UNSIGNED-INPUT.apk"
cp "$sdk_tools/zipalign" "$sdk_tools/aapt" "$staged/build-tools/"
cp "$sdk_tools/lib/apksigner.jar" "$staged/build-tools/lib/"
if test -d "$sdk_tools/lib64"; then cp -a "$sdk_tools/lib64" "$staged/build-tools/"; fi
(
  cd "$staged"
  sha256sum ./*.apk > SHA256.txt
  git -C "$GITHUB_WORKSPACE" rev-parse HEAD > COMMIT.txt
)
tar -C "$staged" -cf - . |
  openssl cms -encrypt -aes-256-gcm -stream -binary -outform DER \
    -out "$out/Haafidh${code}-private-input.cms" "$certificate"
