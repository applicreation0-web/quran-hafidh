#!/usr/bin/env python3
"""Read-only preflight for the isolated code-75 experiment (no SDK or audio required).

Run: python3 scripts/audit_haafidh_code75_parity.py [--base VERIFIED_CODE74_SHA]
This is a source comparison, not Android or acoustic qualification.
"""
import argparse
import pathlib
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
BASE = "2dd2bb824d3ca44d69d7a66bb07aa62c3ebbfe25"
APP = "hifz-app/"
JAVA = APP + "src/main/java/com/quransafeguard/hifz/preview/"
ANDROID = "{http://schemas.android.com/apk/res/android}"
FROZEN = (
    "hifz-core/", APP + "src/main/res/", APP + "src/main/semantic-source/",
    APP + "src/main/word-source/", APP + "src/main/assets/",
    JAVA + "MushafView.java", JAVA + "HifzPrefs.java",
    JAVA + "HifzAudioDialog.java", JAVA + "SettingsActivity.java",
    JAVA + "MainActivity.java", JAVA + "StudyReaderActivity.java",
    JAVA + "HifzSessionActivity.java", JAVA + "VoiceQuickReview.java",
    JAVA + "VoiceCorrectionLevel.java", JAVA + "VoiceTakeStore.java",
    JAVA + "RecitationJournal.java", JAVA + "NativeDiagnosticPedagogy.java",
)

def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args], text=True).strip()

def read(path):
    return (ROOT / path).read_text(encoding="utf-8")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default=BASE, help="Verified code 74 commit to compare")
    args = parser.parse_args()
    base = git("rev-parse", "--verify", args.base + "^{commit}")
    base_gradle = git("show", base + ":" + APP + "build.gradle.kts")
    if not re.search(r"\bversionCode\s*=\s*74\b", base_gradle):
        print("ERROR: selected base is not versionCode 74", file=sys.stderr)
        return 2
    changed = set(git("diff", "--name-only", base, "--").splitlines())
    changed.update(git("ls-files", "--others", "--exclude-standard").splitlines())
    changed.update(git("diff", "--name-only", "--cached", base, "--").splitlines())
    frozen = sorted(p for p in changed if any(p == f or (f.endswith("/") and p.startswith(f)) for f in FROZEN))
    gradle = read(APP + "build.gradle.kts")
    manifest = ET.fromstring(read(APP + "src/main/AndroidManifest.xml"))
    permissions = {child.get(ANDROID + "name") for child in manifest if child.tag.startswith("uses-permission")}
    network = permissions & {"android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"}
    offline_guard = 'check(!manifest.contains("android.permission.INTERNET"))' in gradle
    sdk = bool(re.search(r"ai\.quranlab:tajweedformer", gradle))
    print("Verified comparison base:", base)
    print("Frozen-surface changes requiring explicit review:", len(frozen))
    for path in frozen:
        print("  REVIEW:", path)
    print("Offline source guard:", "present" if offline_guard else "MISSING")
    print("Network permissions in main manifest:", sorted(network))
    print("TajweedFormer dependency mentioned in app Gradle:", sdk)
    print("V4 connectivity exception approved for code 75 only; official key, dependency/merged manifest review and runtime qualification remain required.")
    print("This preflight does not inspect a merged APK manifest or prove behavior.")
    return 2 if frozen or network or not offline_guard or sdk else 0  # baseline-only check; new SDK/permissions require explicit review

if __name__ == "__main__":
    sys.exit(main())
