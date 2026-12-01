#!/usr/bin/env python3
"""Check the private code-64 APK against a historically signed reference, locally."""

from __future__ import annotations

import argparse
import gzip
import hashlib
import re
import sqlite3
import tempfile
import zipfile
import zlib
from pathlib import Path

from build_11723_private_offline import HISTORICAL_CERT, PACKAGE, command, nogo, package_identity


def verify_signer(apksigner: Path, apk: Path) -> None:
    result = command([str(apksigner), "verify", "--verbose", "--print-certs", str(apk)])
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f:]+)", result, re.I | re.M)
    if [fingerprint.replace(":", "").lower() for fingerprint in signers] != [HISTORICAL_CERT]:
        nogo("identité ou nombre de signataires APK inattendu")
    if "Verified using v2 scheme (APK Signature Scheme v2): true" not in result:
        nogo("signature APK v2 indisponible")


def asset_pins() -> dict[str, str]:
    pins = {}
    for line in Path(__file__).with_name("haafidh_200_private_assets.sha256").read_text(encoding="utf-8").splitlines():
        expected, relative = line.split("  ", maxsplit=1)
        pins["assets/" + relative] = expected
    if len(pins) != 9:
        nogo("inventaire des ressources privées incomplet")
    return pins


def apk_assets(apk: zipfile.ZipFile) -> set[str]:
    names = apk.namelist()
    if len(set(names)) != len(names) or apk.testzip() is not None:
        nogo("archive APK endommagée ou avec entrées dupliquées")
    return {path for path in names if path.startswith("assets/") and not path.endswith("/")}


def require_folio_parity(reference: zipfile.ZipFile, candidate: zipfile.ZipFile, assets: set[str]) -> None:
    prefix = "assets/mushaf/hafs/kfqc/svg-br/"
    pages = {f"{prefix}{page:03d}.svg.br" for page in range(1, 605)}
    if {path for path in assets if path.startswith(prefix)} != pages:
        nogo("les 604 folios QCF ne sont pas présents exactement une fois")
    geometry = {"assets/reader109/geometry.json", "assets/reader109/waqf.json"}
    if not geometry.issubset(assets):
        nogo("géométrie QCF incomplète")
    for path in sorted(pages | geometry):
        if reference.read(path) != candidate.read(path):
            nogo("folio ou géométrie modifié")


def jalalayn(apk: zipfile.ZipFile, temporary: Path) -> dict[str, list]:
    prefix = "assets/tafsir/al_jalalayn_en.sqlite.gz.part"
    parts = [f"{prefix}{i:02d}" for i in range(4)]
    if {path for path in apk.namelist() if path.startswith(prefix)} != set(parts):
        nogo("fichiers Al-Jalalayn manquants ou en surnombre")
    temporary.write_bytes(gzip.decompress(b"".join(apk.read(path) for path in parts)))
    database = sqlite3.connect(f"{temporary.as_uri()}?mode=ro&immutable=1", uri=True)
    try:
        if database.execute("PRAGMA integrity_check").fetchone() != ("ok",):
            nogo("intégrité SQLite Al-Jalalayn non conforme")
        data = {
            "commentary": database.execute("SELECT * FROM verse_commentary ORDER BY surah, ayah").fetchall(),
            "notes": database.execute("SELECT * FROM verse_note ORDER BY surah, ayah, ordinal").fetchall(),
        }
        if len(data["commentary"]) != 6236:
            nogo("couverture Al-Jalalayn incomplète")
        return data
    finally:
        database.close()


def verify_contents(reference: zipfile.ZipFile, candidate: zipfile.ZipFile) -> None:
    previous_assets = apk_assets(reference)
    current_assets = apk_assets(candidate)
    pins = asset_pins()
    allowed_additions = {path for path in pins if path.startswith("assets/reading_packs/")}
    if previous_assets - current_assets or current_assets - previous_assets - allowed_additions:
        nogo("inventaire APK divergent de la référence et des packs autorisés")
    for path, expected in pins.items():
        if path not in current_assets or hashlib.sha256(candidate.read(path)).hexdigest() != expected:
            nogo(f"ressource privée manquante ou différente : {path}")
    require_folio_parity(reference, candidate, current_assets)
    with tempfile.TemporaryDirectory(prefix="haafidh-apk-verify-") as directory:
        root = Path(directory)
        if jalalayn(reference, root / "reference.sqlite") != jalalayn(candidate, root / "candidate.sqlite"):
            nogo("commentaires ou notes Al-Jalalayn modifiés")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--build-tools", type=Path, required=True)
    args = parser.parse_args()
    aapt, apksigner = (args.build_tools / name for name in ("aapt", "apksigner"))
    if not all(path.is_file() for path in (aapt, apksigner, args.reference, args.candidate)):
        nogo("outils Android ou APK privé absents")
    if package_identity(aapt, args.reference) not in {(PACKAGE, 62, "1.17.24"), (PACKAGE, 63, "2.0.0")}:
        nogo("la référence doit être 1.17.24/code 62 ou 2.0.0/code 63")
    if package_identity(aapt, args.candidate) != (PACKAGE, 64, "2.0.0"):
        nogo("identité attendue : Quran Haafidh 2.0.0/code 64")
    for apk in (args.reference, args.candidate):
        verify_signer(apksigner, apk)
    badging = command([str(aapt), "dump", "badging", str(args.candidate)])
    forbidden = (
        "application-debuggable",
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.QUERY_ALL_PACKAGES",
    )
    if any(token in badging for token in forbidden):
        nogo("APK débogable ou permission réseau/visibilité non autorisée")
    manifest = command([str(aapt), "dump", "xmltree", str(args.candidate), "AndroidManifest.xml"])
    if not re.search(r"android:allowBackup\(0x[0-9a-f]+\)=\(type 0x12\)0x0(?:\s|$)", manifest):
        nogo("la sauvegarde système Android doit rester désactivée")
    try:
        with zipfile.ZipFile(args.reference) as reference, zipfile.ZipFile(args.candidate) as candidate:
            verify_contents(reference, candidate)
    except (OSError, KeyError, zipfile.BadZipFile, sqlite3.Error, zlib.error):
        nogo("APK, corpus ou fichier de référence illisible")
    print("PASS : identité APK, certificat historique, ressources privées, 604 folios QCF et Al-Jalalayn.")
    print("SHA-256 candidat : " + hashlib.sha256(args.candidate.read_bytes()).hexdigest())
    print("Qualification distincte requise : migration et essais sur appareil.")


if __name__ == "__main__":
    main()
