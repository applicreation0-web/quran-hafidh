#!/usr/bin/env python3
"""Stage public, checksum-verified Muʿallim ayahs for Android qualification."""
from collections import Counter
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

repository = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(repository / "scripts"))
from prepare_husary_muallim_audio import BASE, upstream_manifest

pages = tuple(map(int, sys.argv[2:])) or (14, 48, 77, 604)
out = Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
boxes = repository / "hifz-app/src/main/word-source/quran-ws-v1.1.2"
geometries = {}
for path in sorted(boxes.glob("word-boxes-*.json")):
    geometries.update(json.loads(path.read_text(encoding="utf-8"))["pages"])
assert len(geometries) == 604


def download(url):
    return subprocess.check_output(
        ["curl", "-fsSL", "--retry", "2", "--connect-timeout", "15", "--max-time", "75", url],
        timeout=120,
    )


upstream_md5 = upstream_manifest(download(f"{BASE}/000_checksum.md5"))
for folio in pages:
    counts = Counter(box[0].rsplit(":", 1)[0] for box in geometries[str(folio)])
    verses = [{"surah": s, "ayah": a, "words": count}
              for key, count in counts.items() for s, a in [map(int, key.split(":"))]]

    def verified_pcm(verse):
        name = f'{verse["surah"]:03}{verse["ayah"]:03}.mp3'
        mp3 = download(f"{BASE}/{name}")
        assert hashlib.md5(mp3).hexdigest() == upstream_md5[name], name
        sha = hashlib.sha256(mp3).hexdigest()
        with tempfile.NamedTemporaryFile(suffix=".mp3") as path:
            path.write(mp3)
            path.flush()
            pcm = subprocess.check_output(
                ["ffmpeg", "-v", "error", "-i", path.name, "-vn", "-ac", "1",
                 "-ar", "16000", "-f", "s16le", "-"],
                timeout=60,
            )
        assert pcm and len(pcm) % 2 == 0, name
        return pcm, sha

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        decoded = list(executor.map(verified_pcm, verses))
    with (out / f"folio-{folio}.pcm").open("wb") as target:
        for pcm, _ in decoded:
            target.write(pcm)
    (out / f"folio-{folio}.json").write_text(json.dumps(verses), encoding="utf-8")
    if os.environ.get("HAAFIDH_MICROPHONE_OMISSION") == "1:3" and folio == 1:
        assert sum(v["surah"] == 1 and v["ayah"] == 3 for v in verses) == 1
        with (out / "folio-1-omit-1-3.pcm").open("wb") as target:
            for verse, (pcm, _) in zip(verses, decoded):
                if (verse["surah"], verse["ayah"]) != (1, 3):
                    target.write(pcm)
            target.write(bytes(32000))  # Keep a natural margin before opening the report.
    print(f"Folio {folio}, original per-ayah audio concatenated (not a continuous take), "
          f"{len(verses)} ayahs, {sum(counts.values())} QCF words", flush=True)
    for verse, (_, sha) in zip(verses, decoded):
        print(f'{verse["surah"]}:{verse["ayah"]} MP3 SHA-256 {sha}', flush=True)
