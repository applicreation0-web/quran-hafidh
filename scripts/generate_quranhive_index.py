#!/usr/bin/env python3
"""Build a versioned word index from the pinned QuranHive and Madinah geometry inputs."""
import argparse
import collections
import csv
import gzip
import hashlib
import json
from pathlib import Path
import re
import tempfile
import zipfile

ARCHIVE_LENGTH = 1571986326
CENTRAL_OFFSET = 1563391957
CENTRAL_LENGTH = ARCHIVE_LENGTH - CENTRAL_OFFSET
CENTRAL_SHA256 = "6fb689ea09757f9b55b66f8c6cc8637b3cdae2c33ed1e418bed9d4c08ffdacc2"
MAP_SHA256 = "c4561ec4473b4f912399f888817b5f99a84af58d898f3c0ed847dd8e52b78f22"
NEW_CLIPS = {(2,281,8),(3,152,32),(3,161,14),(19,77,6),(19,97,4),(55,14,5)}
EXPECTED_EXCLUSIONS = {(2,181),(8,6),(13,37),(15,7),(37,130)}

def geometry_inventory(root):
    tokens = []
    for p in sorted(root.glob("word-boxes-*.json")):
        data = json.loads(p.read_bytes())
        assert data["source_release"] == "v1.1.2"
        tokens.extend(tuple(map(int, row[0].split(":"))) for rows in data["pages"].values() for row in rows)
    assert len(tokens) == len(set(tokens)) == 77432
    return set(tokens)

def mapping_inventory(path):
    assert hashlib.sha256(path.read_bytes()).hexdigest() == MAP_SHA256
    result = {}
    with path.open(encoding="utf-8", newline="") as src:
        for item in csv.DictReader(src, delimiter="\t"):
            key = tuple(map(int,item["word_id"].removeprefix("#").split(":")))
            expected = "%03d_%03d_%03d" % key
            assert item["wordplay"] == expected and key not in result
            word = item["arb_word"]
            assert word.strip() == word and word and not any(c in word for c in "\t\r\n")
            result[key] = word
    assert len(result) == 77425
    return result

def compatible_rows(geometry, mapping):
    mapping = dict(mapping)
    for i, word in enumerate(("بِسْمِ", "ٱللَّهِ", "ٱلرَّحْمَٰنِ", "ٱلرَّحِيمِ"), 1):
        assert (1,1,i) not in mapping
        mapping[(1,1,i)] = word
    excluded = {k[:2] for k in geometry.symmetric_difference(mapping)}
    assert excluded == EXPECTED_EXCLUSIONS
    return {k:v for k,v in mapping.items() if k[:2] not in excluded}, excluded

def zip_inventory(path):
    assert path.stat().st_size == CENTRAL_LENGTH
    # Sparse reconstruction: only the ZIP central directory, locator and EOCD are read.
    with tempfile.TemporaryFile() as f:
        f.seek(CENTRAL_OFFSET)
        data = path.read_bytes()
        assert hashlib.sha256(data).hexdigest() == CENTRAL_SHA256
        f.write(data)
        f.seek(0)
        with zipfile.ZipFile(f) as z:
            seen={}
            for info in z.infolist():
                if info.is_dir():
                    continue
                m = re.fullmatch(r"qh-quran-word-audio-files/(\d{3})_(\d{3})_(\d{3})\.mp3",info.filename)
                assert m, info.filename
                k = tuple(map(int,m.groups()))
                assert k not in seen and info.flag_bits & 1 == 0
                assert info.compress_type in (0,8) and 0 < info.compress_size <= 262144
                assert 0 < info.file_size <= 262144 and 0 <= info.header_offset < CENTRAL_OFFSET
                seen[k] = (info.header_offset,info.compress_size,info.file_size,info.compress_type,info.CRC)
    assert len(seen) == 77425
    return seen

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("geometry", "mapping", "central", "output"):
        parser.add_argument("--"+name, required=True,type=Path)
    args = parser.parse_args()
    mapping = mapping_inventory(args.mapping)
    compatible, excluded = compatible_rows(geometry_inventory(args.geometry), mapping)
    audio = zip_inventory(args.central)
    assert audio.keys() == mapping.keys()
    args.output.mkdir(parents=True,exist_ok=True)
    by_surah=collections.defaultdict(list)
    for (s,a,w),word in sorted(compatible.items()):
        key=(s,a,w)
        if key in NEW_CLIPS or key[:2]==(1,1):
            values=(-2 if key in NEW_CLIPS else -1,0,0,0,0)
        else:
            values=audio[key]
        by_surah[s].append("\t".join(map(str,(a,w,word,*values))))
    for s,lines in by_surah.items():
        data=("\n".join(lines)+"\n").encode()
        (args.output/("%03d.tsv.gz"%s)).write_bytes(gzip.compress(data,compresslevel=9,mtime=0))
    print("verified",len(compatible),"references for 114 surahs; excluded",sorted(excluded))

if __name__ == "__main__":
    main()
