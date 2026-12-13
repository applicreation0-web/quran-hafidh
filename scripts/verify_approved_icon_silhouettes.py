#!/usr/bin/env python3
"""Verify approved Lucide geometry independently from whole-file fingerprints.

The digests below were produced from the pinned SVG geometry after review, not
from Git blob bytes. They cover pathData plus stroke/fill/cap/join attributes.
The two historical originals without an external approved SVG remain outside
this automatic silhouette verdict and must be reported NON_CERTIFIABLE.
"""
import csv
import hashlib
import pathlib
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
DRAWABLE = ROOT / "hifz-app/src/main/res/drawable"
MANIFEST = ROOT / "docs/FROZEN_UI_ICONS_13_PLUS_10.tsv"
A = "{http://schemas.android.com/apk/res/android}"
PIN = "f93beca5957187620e30ae771d220d88501be621"
# V10 reconciles these exact reviewed vectors with the earlier manifest:
# brain, pencil, eraser and circle-play: eb18db553594c354397180de39d5a9b9f4a69da7.
# Pause and resume circle paths: eb18db55, with only stroke width changed by V7.
# Eye separate pupil path: 97798de928c6b0ca23bda02a5d614997b041717c.
APPROVED = {
    "ic_ui_home.xml": "075fef82ef28951d424364a03c780f69eed7317636dce17eed8df1be17d21e79",
    "ic_ui_recall_key.xml": "2b54255d7f1e763e565f4572020f80ac372dca5a534ed2e72322babc627f0354",
    "ic_ui_semantic_map.xml": "1324709d9daf48750193221e9785d73ba25b02917a345966b202f0e7395a5a24",
    "ic_ui_focus.xml": "986142e0e21c65c88c9329a650e5a7175fde99daaa6cede32330506b676577a7",
    "ic_ui_revision.xml": "49fbb96c424db0a68fc3251f91f87762d4282fa6ec974a873d51a3bb4fb59648",
    "ic_ui_edit.xml": "3b131ab6f84b60061d7301c836dcf9eff5239ab42f6b12d57fc3090eff3e042f",
    "ic_ui_difficulty.xml": "b1d45d0d1cf89f441984c1ec818ec5d9d52e2b9f61a05551ae521c21974f726c",
    "ic_ui_quiz.xml": "a88d987cfaec9189e22b436ba9835f12dff2e8248b15cc1de30490f7e1547f4c",
    "ic_ui_progress_map.xml": "c0a07f03aaf784ad7e6ab023b038f767493be21e1c33b2c05a4f1e807c56994b",
    "ic_ui_resume.xml": "a83eb1cf308cfb8b93d69f3d689e4d9fa47893fdf5c5d67823774a14c4d5d57d",
    "ic_ui_back.xml": "579895b438caf48a115f02da49ab770d29237d7d55d73c45d8a067268408aebb",
    "ic_ui_validate.xml": "2f590f750fbcab6b1417ec7ed2c0d5617b2f583993f7be719a88713bca5445ef",
    "ic_ui_close.xml": "13d179963f2fe90cac85a5faa978e043dfb19ebf90ea0284838d48fa88674dea",
    "ic_ui_undo.xml": "c46dfca59d735617d0e13c64d7eed73ed9b163d2cfc6cd9ac2a2f5bd20adfd3d",
    "ic_ui_annotation_erase.xml": "5f8166ebc2d6252a08741eef011f59f5aef2849d2b33200c0bd8dc4655c03cac",
    "ic_ui_info.xml": "8c38ed8efd1251e867ac1d8f259fa9b9ec759792989d8ea7b28e2d7997665f50",
    "ic_ui_reveal.xml": "87960407e367be933a37fd55dde03140d9963120574d297bef792de67bc29b25",
    "ic_ui_record.xml": "7fd038206cdf5fca05fc4fcb520584934bd3f4f8239d421a3493352a2cb9a7ab",
    "ic_ui_play.xml": "a83eb1cf308cfb8b93d69f3d689e4d9fa47893fdf5c5d67823774a14c4d5d57d",
    "ic_ui_pause.xml": "77c0520d5d3a1079a3b362bc6437b0e0c20304608e173c3a740bcdfd48f9930e",
    "ic_ui_more.xml": "55123d791d90cd03af73b204e7b353a986b9382662407cc835b198e4e1598982",
}


# V7 approved this optical adjustment while preserving the pinned Lucide geometry.
V7_STROKE_22 = {
    "ic_ui_back.xml",
    "ic_ui_close.xml",
    "ic_ui_focus.xml",
    "ic_ui_pause.xml",
    "ic_ui_resume.xml",
    "ic_ui_validate.xml",
}


def geometry_digest(path):
    root = ET.parse(path).getroot()
    pieces = []
    for item in root.findall("path"):
        if path.name in V7_STROKE_22:
            if item.get(A + "strokeWidth") != "2.2":
                raise SystemExit(f"SILHOUETTE FAIL: V7 stroke width changed for {path.name}")
            item.set(A + "strokeWidth", "2")
        pieces.append("|".join(item.get(A + key, "") for key in (
            "pathData", "strokeWidth", "strokeLineCap", "strokeLineJoin",
            "fillColor", "strokeColor")))
    return hashlib.sha256("\n".join(pieces).encode()).hexdigest()


rows = list(csv.reader((line for line in MANIFEST.read_text(encoding="utf-8").splitlines()
                        if line and not line.startswith("#")), delimiter="\t"))
lucide = {row[3] for row in rows if row[5].startswith("lucide:")}
if lucide != set(APPROVED):
    raise SystemExit("SILHOUETTE FAIL: approved Lucide inventory changed")
for filename, expected in APPROVED.items():
    actual = geometry_digest(DRAWABLE / filename)
    if actual != expected:
        raise SystemExit(f"SILHOUETTE FAIL: {filename}: {actual} != {expected}")

key = ET.parse(DRAWABLE / "ic_ui_recall_key.xml").getroot().findall("path")
if len(key) != 2 or not key[0].get(A + "pathData", "").startswith("M2.586 17.414"):
    raise SystemExit("SILHOUETTE FAIL: approved key-round body/keyhole missing")
if key[0].get(A + "strokeWidth") != "2":
    raise SystemExit("SILHOUETTE FAIL: approved key-round 2-unit stroke missing")
if key[1].get(A + "fillColor") != "#121211" or key[1].get(A + "strokeWidth") != "2":
    raise SystemExit("SILHOUETTE FAIL: approved stroked keyhole missing")

manual = [row[3] for row in rows if row[5] == "frozen-original"]
if set(manual) != {"ic_ui_reading.xml", "ic_ui_tafsir.xml"}:
    raise SystemExit("SILHOUETTE FAIL: manual-review inventory changed")
print(f"PASS: 21 approved Lucide silhouettes match pinned geometry {PIN}; "
      "2 historical originals remain NON_CERTIFIABLE without approved references")
