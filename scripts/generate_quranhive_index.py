#!/usr/bin/env python3
"""Build a versioned word index from the pinned QuranHive and Madinah geometry inputs."""
import argparse
import collections
from dataclasses import dataclass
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

@dataclass(frozen=True)
class WordReference:
    text: str
    sources: tuple
    # 0: exact same address; 1: same isolated word recorded elsewhere;
    # 2: one printed unit using two clips; 3: one spoken unit written in two boxes.
    scope: int = 0


def reference_rows(geometry, mapping):
    exact, excluded = compatible_rows(geometry, mapping)
    result = {k: WordReference(text,(k,)) for k,text in exact.items()}
    for (s,a),cut in { (2,181):3, (8,6):4, (13,37):8 }.items():
        assert mapping[(s,a,cut)] == "بَعْدَمَا"
        b,m=(2,164,27),(2,17,8)
        assert mapping[b]=="بَعْدَ" and mapping[m]=="مَا"
        for k in sorted(x for x in geometry if x[:2]==(s,a)):
            w=k[-1]
            source=b if w==cut else m if w==cut+1 else (s,a,w-(1 if w>cut+1 else 0))
            result[k]=WordReference(mapping[source],(source,),1 if source in (b,m) else 0)
    # The visual compound on this folio is covered by exactly two short
    # adjacent clips. No other word from the verse is part of the reference.
    s,a=15,7
    first,second=(s,a,1),(s,a,2)
    assert (mapping[first],mapping[second]) == ("لَّوْ","مَا")
    result[first]=WordReference("لَّوْمَا",(first,second),2)
    for k in sorted(x for x in geometry if x[:2]==(s,a) and x!=first):
        source=(s,a,k[-1]+1)
        result[k]=WordReference(mapping[source],(source,))
    # Two printed targets share the spoken name. Preserve separate positions
    # and display the precise word, with an explicit shared-audio caption.
    s,a=37,130
    assert mapping[(s,a,3)]=="إِلْيَاسِينَ"
    for w in (1,2):
        k=(s,a,w)
        result[k]=WordReference(mapping[k],(k,))
    result[(s,a,3)]=WordReference("إِلْ",((s,a,3),),3)
    result[(s,a,4)]=WordReference("يَاسِينَ",((s,a,3),),3)
    assert set(result)==geometry and {k[:2] for k in result.keys()-exact.keys()}==excluded
    return result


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
    refs = reference_rows(geometry_inventory(args.geometry), mapping)
    audio = zip_inventory(args.central)
    assert audio.keys() == mapping.keys()
    args.output.mkdir(parents=True,exist_ok=True)
    by_surah=collections.defaultdict(list)
    for (s,a,w),row in sorted(refs.items()):
        entries=[]
        for key in row.sources:
            if key in NEW_CLIPS or key[:2]==(1,1):
                values=(-2 if key in NEW_CLIPS else -1,0,0,0,0)
            else:
                values=audio[key]
            entries.append(",".join(map(str,("%03d_%03d_%03d.mp3"%key,*values))))
        by_surah[s].append("\t".join(map(str,(a,w,row.text,row.scope,*entries))))

    # AAPT treats .gz specially; the private suffix preserves the gzip bytes.
    for s,lines in by_surah.items():
        data=("\n".join(lines)+"\n").encode()
        (args.output/("%03d.qhw"%s)).write_bytes(gzip.compress(data,compresslevel=9,mtime=0))
    print("indexed",len(refs),"QCF positions; explicit split/join alignment for",sorted(EXPECTED_EXCLUSIONS))

if __name__ == "__main__":
    main()
