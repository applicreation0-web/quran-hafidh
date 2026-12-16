"""Stage exact MIT source for an isolated audit, without the V3 lexicon loader."""
from pathlib import Path
import shutil
import sys
root=Path(__file__).resolve().parents[1]
src=root/"_heekma_source"/"lib/src/tasmee/engine"
out=Path(sys.argv[1])
(out/"models").mkdir(parents=True,exist_ok=True)
for name in ("quran_units.dart","phoneme_aligner.dart","range_tracker.dart","tasmee_error_kind.dart","error_detector.dart","final_reconciliation.dart","models/recitation_result.dart"):
    shutil.copyfile(src/name,out/name)
shutil.copyfile(root/"_heekma_source"/"LICENSE",out/"LICENSE")
# The three original reference data classes have no IO dependencies.
# Strip only the unrelated V3 gzip loader and imports, not their logic.
s=(src/"quran_reference.dart").read_text()
start=s.index("class QuranReferenceVerse")
end=s.index("class QuranPhonemeReference")
(out/"quran_reference.dart").write_text("import 'quran_units.dart';\n"+s[start:end])
shutil.copyfile(root/"scripts/heekma_portability_replay.dart",out/"replay.dart")
