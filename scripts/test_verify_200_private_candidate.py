import io
import json
import sqlite3
import tempfile
import unittest
import zipfile
from pathlib import Path

from private_translation_pack import CANON, build, inspect
from verify_200_private_candidate import (
    TRANSLATION_EDITIONS, verify_atlas_translation_coverage, verify_translation_database,
)


class PrivateCandidateVerifierTest(unittest.TestCase):
    def test_complete_atlas_fixture_and_missing_or_duplicate_localizations(self):
        units = [f"test-unit-{index}" for index in range(366)]
        passages = [f"test-passage-{index}" for index in range(1053)]
        source = json.dumps({"entries": [
            {"level": level, "id": key, "title": "Test title", "user_approved": True}
            for level, ids in (("UNIT", units), ("PASSAGE", passages))
            for key in ids
        ]}).encode()
        overlay = {"schema": "HAAFIDH_ATLAS_LOCALIZED_TITLES_V1", "contexts": []}
        for field, ids in (("units", units), ("passages", passages)):
            overlay[field] = [{"id": key, "fr": "Titre test", "en": "Test title", "wo": "Turu natt"} for key in ids]
        verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        first = overlay["units"][0]
        first["en"] = "Changed title"
        with self.assertRaisesRegex(SystemExit, "titre Atlas anglais modifié"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        first["en"] = "Test title"
        first["display_en"] = "Short caption"
        verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        first["en"] = "Changed title"
        with self.assertRaisesRegex(SystemExit, "titre Atlas anglais modifié"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        first["en"] = "Test title"
        first["display_en"] = ""
        with self.assertRaisesRegex(SystemExit, "titre Atlas anglais d’affichage"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        del first["display_en"]
        missing = overlay["units"].pop()
        with self.assertRaisesRegex(SystemExit, "couverture des traductions Atlas"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        overlay["units"].append(overlay["units"][0])
        with self.assertRaisesRegex(SystemExit, "dupliqué"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())
        overlay["units"][-1] = missing
        del missing["wo"]
        with self.assertRaisesRegex(SystemExit, "langue manquante"):
            verify_atlas_translation_coverage(source, json.dumps(overlay).encode())

    def test_pinned_edition_and_complete_sqlite_coverage_on_synthetic_rows(self):
        source = "fr.chiadmi"
        edition = TRANSLATION_EDITIONS[source]
        rows = [dict(surah=s, first_ayah=a, last_ayah=a, body="SYNTHETIC") for s, a in sorted(CANON)]
        report, segments = inspect(rows, source)
        metadata = dict(source_id=source, edition_id=edition, source_sha256="a" * 64, status="approved")
        metadata.update(dict.fromkeys(("editor", "edition", "source_url", "retrieval_date", "provenance",
                                       "rights_evidence"), "SYNTHETIC"))
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            pack = root / "pack.sqlite"
            audit_copy = root / "audit-copy.sqlite"
            build(pack, source, "a" * 64, segments, metadata, report)
            for issue in (None, "edition", "coverage"):
                if issue:
                    with sqlite3.connect(pack) as db:
                        if issue == "edition":
                            db.execute("UPDATE manifest SET value='other' WHERE key='edition_id'")
                        else:
                            db.execute("UPDATE manifest SET value=? WHERE key='edition_id'", (edition,))
                            db.execute("DELETE FROM segments WHERE surah=51 AND first_ayah=14")
                archive = io.BytesIO()
                with zipfile.ZipFile(archive, "w") as output:
                    output.write(pack, f"assets/reading_packs/{source}.sqlite")
                with zipfile.ZipFile(archive) as apk:
                    if issue:
                        error = "édition SQLite" if issue == "edition" else "6 236 versets"
                        with self.assertRaisesRegex(SystemExit, error):
                            verify_translation_database(apk, audit_copy, source, edition)
                    else:
                        verify_translation_database(apk, audit_copy, source, edition)


if __name__ == "__main__":
    unittest.main()
