#!/usr/bin/env python3
"""Stage public, checksum-verified Muʿallim ayahs for Android qualification."""
from collections import Counter
import concurrent.futures
import hashlib
import json
import os
import re
from pathlib import Path
import subprocess
import sys
import tempfile

repository = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(repository / "scripts"))
from prepare_husary_muallim_audio import BASE, upstream_manifest

pages = tuple(map(int, sys.argv[2:])) or (14, 48, 77, 604)
# Paired witness for the transport comparison; leave other staging callers unchanged.
if pages == (515,):
    pages = (5, 515)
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
        return pcm, sha, mp3

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        decoded = list(executor.map(verified_pcm, verses))
    with (out / f"folio-{folio}.pcm").open("wb") as target:
        for pcm, _, _ in decoded:
            target.write(pcm)
    if folio == 515:
        part = [pcm for verse, (pcm, _, _) in zip(verses, decoded) if verse["surah"] == 49]
        assert [v["ayah"] for v in verses if v["surah"] == 49] == [1, 2, 3, 4]
        (out / "folio-515-from-49-1.pcm").write_bytes(b"".join(part))
        (out / "folio-515-from-49-1.json").write_text(
            json.dumps([verse for verse in verses if verse["surah"] == 49]), encoding="utf-8")
    for surah, ayah, last in {5: ((2, 27, 0),),
                             515: ((49, 4, 0), (49, 3, 0), (49, 3, 3))}.get(folio, ()):
        selected = [(v, pcm) for v, (pcm, _, _) in zip(verses, decoded)
                    if v["surah"] == surah and v["ayah"] >= ayah
                    and (not last or v["ayah"] <= last)]
        assert selected and selected[0][0]["ayah"] == ayah
        if last:
            assert selected[-1][0]["ayah"] == last
        stem = out / (f"folio-{folio}-from-{surah}-{ayah}" + (f"-to-{last}" if last else ""))
        stem.with_suffix(".pcm").write_bytes(b"".join(pcm for _, pcm in selected))
        stem.with_suffix(".json").write_text(json.dumps([v for v, _ in selected]), encoding="utf-8")
    if folio == 515:
        # Independent public speaker/source for the exact same verse and Android transport.
        alafasy = "https://everyayah.com/data/Alafasy_128kbps"
        audio = download(f"{alafasy}/049003.mp3")
        manifest = download(f"{alafasy}/000_checksum.md5").decode("utf-8-sig")
        matched = re.findall(r"(?m)^([0-9a-fA-F]{32})\s+\*?049003\.mp3[ \t\r]*$", manifest)
        assert matched == ["c30963ed50a482e50389104c893aefbc"]
        declared = matched[0]
        assert hashlib.md5(audio).hexdigest() == declared
        sha = hashlib.sha256(audio).hexdigest()
        assert sha == "2398388cccc0c324209f4207df4a2db257699d9b65a961a5700050d9556dd14c"
        alt = subprocess.run(
            ["ffmpeg", "-xerror", "-v", "error", "-f", "mp3", "-i", "pipe:0",
             "-vn", "-ac", "1", "-ar", "16000", "-f", "s16le", "pipe:1"],
            input=audio, stdout=subprocess.PIPE, check=True, timeout=60,
        ).stdout
        assert alt and len(alt) % 2 == 0
        exact = [v for v in verses if (v["surah"], v["ayah"]) == (49, 3)]
        assert len(exact) == 1 and exact[0]["words"] == 17
        stem = out / "folio-515-from-49-3-to-3-alafasy"
        stem.with_suffix(".pcm").write_bytes(alt)
        stem.with_suffix(".json").write_text(json.dumps(exact), encoding="utf-8")
        print(f"Independent Alafasy 49:3 MP3 SHA-256 {sha}; PCM bytes={len(alt)}", flush=True)
    (out / f"folio-{folio}.json").write_text(json.dumps(verses), encoding="utf-8")
    if os.environ.get("HAAFIDH_MICROPHONE_OMISSION") == "1:3" and folio == 1:
        assert sum(v["surah"] == 1 and v["ayah"] == 3 for v in verses) == 1
        with (out / "folio-1-omit-1-3.pcm").open("wb") as target:
            for verse, (pcm, _, _) in zip(verses, decoded):
                if (verse["surah"], verse["ayah"]) != (1, 3):
                    target.write(pcm)
            target.write(bytes(32000))  # Keep a natural margin before opening the report.
        if os.environ.get("HAAFIDH_MASKED_CORRECTION_WITNESS") == "1:3":
            correction = out / "functional"
            correction.mkdir(exist_ok=True)
            for verse, (pcm, _, mp3) in zip(verses, decoded):
                assert verse["surah"] == 1
                (correction / f'001{verse["ayah"]:03}.pcm').write_bytes(pcm)
                if verse["ayah"] == 3:
                    (correction / "001003.mp3").write_bytes(mp3)
    if os.environ.get("HAAFIDH_ACTIVE_CORRECTION_WITNESS") == "2:27" and folio == 5:
        targets = [i for i, v in enumerate(verses) if (v["surah"], v["ayah"]) == (2, 27)]
        assert len(targets) == 1 and 0 < targets[0] < len(verses) - 1
        target_index = targets[0]
        with (out / "folio-5-omit-2-27.pcm").open("wb") as track:
            for index, (pcm, _, _) in enumerate(decoded):
                if index != target_index:
                    track.write(pcm)
        correction = out / "functional"
        correction.mkdir(exist_ok=True)
        pcm, _, mp3 = decoded[target_index]
        (correction / "002027.pcm").write_bytes(pcm)
        (correction / "002027.mp3").write_bytes(mp3)
    print(f"Folio {folio}, original per-ayah audio concatenated (not a continuous take), "
          f"{len(verses)} ayahs, {sum(counts.values())} QCF words", flush=True)
    for verse, (_, sha, _) in zip(verses, decoded):
        print(f'{verse["surah"]}:{verse["ayah"]} MP3 SHA-256 {sha}', flush=True)
