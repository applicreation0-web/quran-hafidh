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
BASE = "cb1386f2fee846046abc53b2ac220cd2b2a8ec8d"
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
    print("BLOCKER: V4 requires vendor activation/network and mandatory analytics; unchanged offline policy cannot authorize it.")
    print("This preflight does not inspect a merged APK manifest or prove behavior.")
    return 2 if frozen or network or not offline_guard or sdk else 0

if __name__ == "__main__":
    sys.exit(main())
