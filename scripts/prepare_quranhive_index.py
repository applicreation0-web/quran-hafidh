#!/usr/bin/env python3
"""Stage small version-pinned public indexes; never fetch the 1.57 GB sound archive."""
import argparse
import hashlib
from pathlib import Path
import tempfile
from urllib.request import Request, urlopen
import generate_quranhive_index as index
import sys

AUDIO = ("https://huggingface.co/datasets/quranhive/quran_word_by_word_audio/resolve/"
         "8577ea2d867ee70602c31c592bba5b17c5427830/qh-quran-word-audio-files.zip")
MAPPING = ("https://huggingface.co/datasets/quranhive/quran_word_by_word_audio_mapping/resolve/"
           "c0aac9f/qh_wbw_audio_mapping.txt")

def stage(path, url, expected_size, sha, offset=None):
    if path.is_file() and path.stat().st_size==expected_size and hashlib.sha256(path.read_bytes()).hexdigest()==sha:
        return
    headers={"Accept-Encoding":"identity"}
    if offset is not None:
        end=offset+expected_size-1
        url+="?download=true&range_probe=%d-%d"%(offset,end)
        headers["Range"]="bytes=%d-%d"%(offset,end)
    with urlopen(Request(url,headers=headers),timeout=30) as response:
        if offset is not None:
            assert response.status==206
            assert response.headers["Content-Range"]=="bytes %d-%d/%d"%(offset,end,index.ARCHIVE_LENGTH)
        data=response.read(expected_size+1)
    assert len(data)==expected_size and hashlib.sha256(data).hexdigest()==sha
    with tempfile.NamedTemporaryFile(dir=path.parent,delete=False) as t:
        t.write(data)
        temp=Path(t.name)
    temp.replace(path)

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    for name in ("geometry","input-cache","output"):
        p.add_argument("--"+name,required=True,type=Path)
    a=p.parse_args()
    a.input_cache.mkdir(parents=True,exist_ok=True)
    m=a.input_cache/"mapping"
    z=a.input_cache/"central"
    stage(m,MAPPING,3820118,index.MAP_SHA256)
    stage(z,AUDIO,index.CENTRAL_LENGTH,index.CENTRAL_SHA256,index.CENTRAL_OFFSET)
    sys.argv=[sys.argv[0],"--geometry",str(a.geometry),"--mapping",str(m),
              "--central",str(z),"--output",str(a.output)]
    index.main()
