#!/usr/bin/env python3
"""Fail-closed byte-integrity contract for the 13+10 BOOX glyph files.

This check deliberately does not claim visual conformity. Approved Lucide
geometry is checked independently by verify_approved_icon_silhouettes.py.
"""
import csv
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
MANIFEST = ROOT / "docs/FROZEN_UI_ICONS_13_PLUS_10.tsv"
PRIMARY = ["home","book-open","waypoints","key-round","book-text","scan","brain","flag",
           "pencil","check-circle","chart-no-axes-column","refresh-cw","arrow-left"]
SECONDARY = ["check","x","undo-2","eraser","info","eye","mic","circle-play","pause","ellipsis"]
PIN = "f93beca5957187620e30ae771d220d88501be621"

def fail(message):
    raise SystemExit("CONTRACTUAL ICONS FAIL: " + str(message))

raw = MANIFEST.read_text(encoding="utf-8").splitlines()
rows = list(csv.reader([line for line in raw if line and not line.startswith("#")], delimiter="\t"))
if len(rows) != 23: fail(f"Expected 23 unique rows, got {len(rows)}")
if len({row[2] for row in rows}) != 23: fail("Duplicate role or name")
if [r[2] for r in rows if r[0]=="principal"] != PRIMARY: fail("Primary icon list or order changed")
if [r[2] for r in rows if r[0]=="secondaire"] != SECONDARY: fail("Secondary icon list or order changed")
if sum(r[0]=="principal" for r in rows) != 13: fail("Primary count changed")
if sum(r[0]=="secondaire" for r in rows) != 10: fail("Secondary count changed")
immutable = {
    "ic_ui_reading.xml":"630eb9f4ded2387ab929f5945c6b634b5dee6b85",
    "ic_ui_tafsir.xml":"351e7d25c5a7785e087c5f0b2435fe5c3103336e",
}
historical_recall_key = "bb6670756b22dfb43ab94d9c56e2c66ac87ce7d3"
for row in rows:
    if len(row)!=6: fail(f"Incorrect row format: {row}")
    kind, role, icon, filename, expected, source = row
    path=ROOT/"hifz-app/src/main/res/drawable"/filename
    if not path.is_file(): fail(f"Missing drawable: {filename}")
    if not re.fullmatch("[a-f0-9]{40}",expected): fail(f"Invalid fingerprint for {filename}")
    actual=subprocess.check_output(["git","hash-object",str(path)],cwd=ROOT,text=True).strip()
    if actual!=expected: fail(f"Changed frozen icon {icon} ({filename}): expected {expected}, got {actual}")
    if filename in immutable and immutable[filename]!=expected: fail(f"Original pictogram overwritten: {filename}")
    if filename == "ic_ui_recall_key.xml":
        if expected == historical_recall_key: fail("Rejected historical key silhouette restored")
        if source != "lucide:key-round": fail("Approved key-round provenance missing")
    if source != "frozen-original" and not source.startswith("lucide:"):
        fail(f"Unverified pictogram provenance: {filename}")
    text=path.read_text(encoding="utf-8")
    for needle in ['android:width="24dp"','android:height="24dp"',
                   'android:viewportWidth="24"','android:viewportHeight="24"']:
        if needle not in text: fail(f"BOOX visual code mismatch {filename}: {needle}")
    if 'android:strokeColor="#121211"' not in text and not (
            filename in immutable and 'android:fillColor="#121211"' in text):
        fail(f"BOOX ink color mismatch: {filename}")
    if "android:pathData=" not in text: fail(f"No vector geometry: {filename}")

# V10.1 keeps the frozen circular clock icon and reuses the original plain
# Android Pause drawable from 9405dcb8 for Hikma microphone and correction audio.
historical_voice_pause=ROOT/"hifz-app/src/main/res/drawable/ic_ui_voice_pause.xml"
if subprocess.check_output(["git","hash-object",str(historical_voice_pause)],cwd=ROOT,text=True).strip() != "6edfcc5e2dcbae9a50cdb84dfffe122bbb262126":
    fail("Historical plain Pause drawable changed")

java=ROOT/"hifz-app/src/main/java/com/quransafeguard/hifz/preview"
roles={
    "StudyReaderActivity.java": (
        r'ic_ui_revision,getString\(R.string.reading_recall\),\s*v -> toggleFreeActiveMask\(',
        r'ic_ui_audio,getString\(R.string.free_mem_audio\),v->toggleReadingAudio\(',
        r'ic_ui_edit, getString\(R.string.reading_annotate\), v -> toggleAnnotationMode\(',
        r'ic_ui_annotation_erase, getString\(R.string.reading_annotation_clear\),\s*v -> annotationOverlay.clearCurrentPage\(',
        r'ic_ui_tafsir, getString\(R.string.reading_tafsir\), v -> openConsultation\(ReadingSource.Kind.TAFSIR\)',
    ),
    "HifzSessionActivity.java": (
        r'ic_ui_reveal,\s*getString\(R.string.itqan_reader_reveal\)',
        r'ic_ui_atlas_similar,getString\(R.string.atlas_marker_similarity\),v->openRevisionDiscriminant\(',
        r'ic_ui_correspondances,getString\(R.string.correspondence_title\)',
    ),
    "VoiceQuickReview.java": (
        r'ic_ui_jump_next,activity.getString\(R.string.fragility_next\),v->next\(',
        r'ic_ui_validate,activity.getString\(VoiceCorrectionLevel.nativeDashboard\(\)\?R.string.voice_correction_acknowledge',
        r'ic_ui_voice_report,activity.getString\(reportTitle\(\)\)',
    ),
}
for filename, patterns in roles.items():
    source=(java/filename).read_text(encoding="utf-8")
    for pattern in patterns:
        if not re.search(pattern,source): fail(f"Role or action mismatch: {filename}/{pattern}")
reader=(java/"StudyReaderActivity.java").read_text(encoding="utf-8")
if reader.count('readerActions.addView(')<4: fail("Permanent reader controls missing")
for suffix in ('home','route','compass','door','column','buttress','keystone','torch','mirror'):
    path = ROOT/'hifz-app/src/main/res/drawable'/('ic_palace_'+suffix+'.xml')
    if not path.is_file():
        fail(f"Missing dedicated BOOX memory-palace vector: {suffix}")
print(f"PASS: byte integrity for exact {len(PRIMARY)}+{len(SECONDARY)} contract files; "
      f"role bindings and frozen originals checked; Lucide commit {PIN}")
