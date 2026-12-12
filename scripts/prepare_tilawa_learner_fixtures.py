#!/usr/bin/env python3
"""Original checksum-verified Hussary samples solely for instrumentation; no Zipformer."""
import pathlib, subprocess, sys, hashlib, os, zipfile
from prepare_husary_muallim_audio import upstream_manifest, BASE
root=pathlib.Path(sys.argv[1]); root.mkdir(parents=True,exist_ok=True)
samples=root/"original-reader"; samples.mkdir(exist_ok=True)
from prepare_husary_muallim_audio import HISTORICAL_PREFIX_SHA256, canonical_names
previous=os.environ.get("HAAFIDH_PREVIOUS_TEST_APK")
verified={}
if previous:
    with zipfile.ZipFile(previous) as z:
        prefix_path="assets/audio/husary-muallim/"
        sha=z.read(prefix_path+"sha256.txt")
        assert hashlib.sha256(sha).hexdigest()==HISTORICAL_PREFIX_SHA256
        verified={name:dig for dig,name in (line.split() for line in sha.decode().splitlines())}
        assert set(verified)==set(canonical_names()[:152])
        for name,dig in verified.items():
            data=z.read(prefix_path+name)
            assert hashlib.sha256(data).hexdigest()==dig,name
            (samples/name).write_bytes(data)
    print("Reused all 152 independently pinned Hussary files from prior test artifact")
def download(name,dest):
    subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","90",BASE+"/"+name,"-o",str(dest)],check=True)
manifest=root/"upstream.md5"
download("000_checksum.md5",manifest)
expected=upstream_manifest(manifest.read_bytes())
for name in ["001001.mp3","114006.mp3","002110.mp3","002111.mp3","002112.mp3"]+[f"002{a:03d}.mp3" for a in (*range(80,91),*range(94,98))]:
    dest=samples/name
    if not dest.is_file(): download(name,dest)
    assert hashlib.md5(dest.read_bytes()).hexdigest()==expected[name],name
# Keep original samples separately; raw PCM avoids WAV metadata offsets.
for ayah in (110,111,112,*range(80,91),*range(94,98)):
    name=f"002{ayah:03d}"
    subprocess.run(["ffmpeg","-v","error","-i",str(samples/(name+".mp3")),"-ar","16000","-ac","1","-f","s16le",str(root/(name+".pcm"))],check=True)
# Accelerate the original continuous reference without raising its pitch.
# These are controlled tempo stress fixtures, not new human recitations.
continuous=b"".join((root/f"002{a:03d}.pcm").read_bytes() for a in (110,111,112))
for speed in ("1.25","1.50","1.75","2.00"):
    subprocess.run(["ffmpeg","-v","error","-f","s16le","-ar","16000","-ac","1","-i","pipe:0",
        "-af","atempo="+speed,"-f","s16le",str(root/("continuous-x"+speed+".pcm"))],
        input=continuous,check=True)
# Preserve existing pause-transport fixture contract (standard 44-byte WAV).
import wave
with wave.open(str(root/"002110.wav"),"wb") as out:
    out.setparams((1,2,16000,0,"NONE","not compressed"))
    out.writeframes((root/"002110.pcm").read_bytes())
# Reconstruct the exact historical preview archive from the same original bytes,
# not a fake installed marker. The pinned prefix digest is the acceptance gate.
import json, zipfile, concurrent.futures
from prepare_husary_muallim_audio import HISTORICAL_PREFIX_SHA256, canonical_names
prefix=canonical_names()[:152]
def get_prefix(name):
    dest=samples/name
    if not dest.is_file(): download(name,dest)
    raw=dest.read_bytes()
    if hashlib.md5(raw).hexdigest()!=expected[name]: raise RuntimeError(name)
    return f"{hashlib.sha256(raw).hexdigest()}  {name}\n"
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as executor:
    sha_manifest="".join(executor.map(get_prefix,prefix)).encode()
if hashlib.sha256(sha_manifest).hexdigest()!=HISTORICAL_PREFIX_SHA256:
    raise RuntimeError("Historical prefix SHA-256 mismatch")
with zipfile.ZipFile(root/"historical-preview-audio.zip","w",compression=zipfile.ZIP_STORED) as z:
    for name in prefix: z.write(samples/name,name)
    z.writestr("sha256.txt",sha_manifest)
    z.writestr("source.json",json.dumps({"fileCount":152,"source":"EveryAyah Husary Muallim","reciter":"Al-Husary Muallim","scope":"voice-lab-pages-1-22"}))
print("Verified historical 152-ayah preview import fixture")
# Stage the verified bytes as application assets for the isolated debug APK.
# Keep the sibling directory outside the instrumentation APK's asset tree.
import shutil
embedded=root.with_name(root.name+"-embedded")/"audio"/"husary-muallim"
embedded.mkdir(parents=True,exist_ok=True)
for name in prefix:
    shutil.copyfile(samples/name,embedded/name)
(embedded/"sha256.txt").write_bytes(sha_manifest)
(embedded/"source.json").write_text(json.dumps({
    "fileCount":152,"source":"EveryAyah Husary Muallim",
    "reciter":"Al-Husary Muallim","scope":"voice-lab-pages-1-22"
}),encoding="utf-8")
assert {p.name for p in embedded.iterdir()}==set(prefix)|{"sha256.txt","source.json"}
print("Verified embedded preview audio:",embedded)

manifest.unlink()
print("Original sample bytes verified; test-only partial corpus")
