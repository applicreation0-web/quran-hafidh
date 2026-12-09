#!/usr/bin/env python3
"""Original checksum-verified Hussary samples solely for instrumentation; no Zipformer."""
import pathlib, subprocess, sys, hashlib
from prepare_husary_muallim_audio import upstream_manifest, BASE
root=pathlib.Path(sys.argv[1]); root.mkdir(parents=True,exist_ok=True)
samples=root/"original-reader"; samples.mkdir(exist_ok=True)
def download(name,dest):
    subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","90",BASE+"/"+name,"-o",str(dest)],check=True)
manifest=root/"upstream.md5"
download("000_checksum.md5",manifest)
expected=upstream_manifest(manifest.read_bytes())
for name in ["001001.mp3","114006.mp3","002110.mp3"]+[f"002{a:03d}.mp3" for a in range(80,91)]:
    dest=samples/name; download(name,dest)
    assert hashlib.md5(dest.read_bytes()).hexdigest()==expected[name],name
subprocess.run(["ffmpeg","-v","error","-i",str(samples/"002110.mp3"),"-ar","16000","-ac","1","-c:a","pcm_s16le",str(root/"002110.wav")],check=True)
manifest.unlink()
print("Original sample bytes verified; test-only partial corpus")
