#!/usr/bin/env python3
"""Check the private code-64 APK against a historically signed reference, locally."""

from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import re
import sqlite3
import tempfile
import zipfile
import zlib
from contextlib import closing
from pathlib import Path

from build_11723_private_offline import HISTORICAL_CERT, PACKAGE, command, nogo, package_identity
from private_translation_pack import (
    CHIADMI_ELECTRONIC_EDITION, CONSOLIDATION_HASHES, SOURCES,
    WOLOF_CONSOLIDATED_EDITION, inspect, is_hash, valid_text,
)

ATLAS_TRANSLATIONS = "assets/atlas/atlas_localized_titles_v1.json"
TRANSLATION_EDITIONS = {"fr.chiadmi": CHIADMI_ELECTRONIC_EDITION, "wo.loo_ngaabu": WOLOF_CONSOLIDATED_EDITION}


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


def verify_atlas_translation_coverage(source: bytes, translation: bytes) -> None:
    """Require precisely the public-facing identities of the pinned editorial catalogue."""
    approved_titles = {"UNIT": {}, "PASSAGE": {}, "CONTEXT": {}}
    for row in json.loads(source)["entries"]:
        if row["user_approved"] is not True:
            continue
        level = row["level"]
        key = row["id"] if level != "CONTEXT" else row["id"] + "|" + row["unit_id"]
        if key in approved_titles[level]:
            nogo("identifiant dupliqué dans le catalogue Atlas source")
        approved_titles[level][key] = row["title"]
    overlay = json.loads(translation)
    if (set(overlay) != {"schema", "units", "passages", "contexts"}
            or overlay["schema"] != "HAAFIDH_ATLAS_LOCALIZED_TITLES_V1"):
        nogo("schéma de localisation Atlas invalide")
    if len(approved_titles["UNIT"]) != 366 or len(approved_titles["PASSAGE"]) != 1053:
        nogo("le catalogue de base doit contenir 366 unités et 1 053 passages approuvés")
    for level, field in (("UNIT", "units"), ("PASSAGE", "passages"), ("CONTEXT", "contexts")):
        keys = set()
        for row in overlay[field]:
            required = {"id", "fr", "en", "wo"}
            if set(row) not in (required, required | {"display_en"}) or row["id"] in keys:
                nogo("identifiant Atlas dupliqué ou langue manquante")
            if any(not valid_text(row[locale], 1000) for locale in ("fr", "en", "wo")):
                nogo("titre Atlas traduit vide ou illisible")
            if "display_en" in row and not valid_text(row["display_en"], 1000):
                nogo("titre Atlas anglais d’affichage vide ou illisible")
            key = row["id"]
            if key in approved_titles[level] and row["en"] != approved_titles[level][key]:
                nogo(f"titre Atlas anglais modifié : {field}/{key}")
            keys.add(key)
        if keys != approved_titles[level].keys():
            nogo(f"couverture des traductions Atlas inexacte : {field}")


def verify_translation_database(apk: zipfile.ZipFile, temporary: Path, source: str, edition: str) -> None:
    temporary.write_bytes(apk.read(f"assets/reading_packs/{source}.sqlite"))
    with closing(sqlite3.connect(f"{temporary.as_uri()}?mode=ro&immutable=1", uri=True)) as database:
        if (database.execute("PRAGMA integrity_check").fetchone() != ("ok",)
                or database.execute("PRAGMA encoding").fetchone() != ("UTF-8",)):
            nogo(f"intégrité ou encodage SQLite invalide : {source}")
        metadata = dict(database.execute("SELECT key,value FROM manifest"))
        language, author, title, _ = SOURCES[source]
        expected = dict(source_id=source, language=language, author=author, work_title=title,
                        edition_id=edition, kind="translation", canon="hafs-6236", schema_version="1",
                        expected_keys="6236", actual_keys="6236", rights_scope="personal-local", status="approved")
        if any(metadata.get(key) != value for key, value in expected.items()):
            nogo(f"identité ou édition SQLite inattendue : {source}")
        for key in ("editor", "edition", "source_url", "retrieval_date", "provenance", "rights_evidence"):
            if not valid_text(metadata.get(key), 4096):
                nogo(f"provenance SQLite manquante : {source}, {key}")
        hashes = ("source_sha256",) + (CONSOLIDATION_HASHES if source == "wo.loo_ngaabu" else ())
        if not all(is_hash(metadata.get(key)) for key in hashes):
            nogo(f"empreinte de provenance manquante : {source}")
        rows = [dict(surah=s, first_ayah=start, last_ayah=end, body=body) for s, start, end, body
                in database.execute("SELECT surah,first_ayah,last_ayah,body FROM segments")]
        report, _ = inspect(rows, source)
        if not report["complete"] or report["distinct_keys"] != 6236:
            nogo(f"les 6 236 versets ne sont pas couverts exactement une fois : {source}")


def verify_contents(reference: zipfile.ZipFile, candidate: zipfile.ZipFile, atlas_translation_hash: str) -> None:
    previous_assets = apk_assets(reference)
    current_assets = apk_assets(candidate)
    pins = asset_pins()
    allowed_additions = {path for path in pins if path.startswith("assets/reading_packs/")} | {ATLAS_TRANSLATIONS}
    if previous_assets - current_assets or current_assets - previous_assets - allowed_additions:
        nogo("inventaire APK divergent de la référence et des packs autorisés")
    for path, expected in pins.items():
        if path not in current_assets or hashlib.sha256(candidate.read(path)).hexdigest() != expected:
            nogo(f"ressource privée manquante ou différente : {path}")
    if ATLAS_TRANSLATIONS not in current_assets:
        nogo("les titres Atlas FR/EN/WO sont absents")
    translated_titles = candidate.read(ATLAS_TRANSLATIONS)
    if hashlib.sha256(translated_titles).hexdigest() != atlas_translation_hash:
        nogo("empreinte des titres Atlas FR/EN/WO différente de la version revue")
    verify_atlas_translation_coverage(
        candidate.read("assets/atlas/atlas_display_catalog_v1.json"), translated_titles)
    require_folio_parity(reference, candidate, current_assets)
    with tempfile.TemporaryDirectory(prefix="haafidh-apk-verify-") as directory:
        root = Path(directory)
        for source, edition in TRANSLATION_EDITIONS.items():
            verify_translation_database(candidate, root / f"{source}.sqlite", source, edition)
        if jalalayn(reference, root / "reference.sqlite") != jalalayn(candidate, root / "candidate.sqlite"):
            nogo("commentaires ou notes Al-Jalalayn modifiés")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--build-tools", type=Path, required=True)
    parser.add_argument("--atlas-translations-sha256", required=True,
                        help="SHA-256 de la localisation Atlas relue et approuvée")
    args = parser.parse_args()
    if not is_hash(args.atlas_translations_sha256):
        parser.error("SHA-256 Atlas invalide")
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
            verify_contents(reference, candidate, args.atlas_translations_sha256)
    except (OSError, KeyError, TypeError, ValueError, zipfile.BadZipFile, sqlite3.Error, zlib.error):
        nogo("APK, corpus ou fichier de référence illisible")
    print("PASS : identité APK, certificat historique, ressources privées, 604 folios QCF et Al-Jalalayn.")
    print("SHA-256 candidat : " + hashlib.sha256(args.candidate.read_bytes()).hexdigest())
    print("Qualification distincte requise : migration et essais sur appareil.")


if __name__ == "__main__":
    main()
