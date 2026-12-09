#!/usr/bin/env python3
"""Reuse the frozen host diagnostic pairs, without running or changing the engine.
Additional contiguous multi-ayah recordings are unedited public MP3s; record hashes.
"""
import ast, hashlib, json, pathlib, subprocess, sys, wave
root=pathlib.Path(sys.argv[1])
out=root/"phonetic-test"
out.mkdir(parents=True,exist_ok=True)
source=pathlib.Path(__file__).with_name("zipformer_requalification.py")
data={}
for node in ast.parse(source.read_text()).body:
    if isinstance(node,ast.Assign):
        for target in node.targets:
            if isinstance(target,ast.Name) and target.id in ("audiohash","pairs"):
                data[target.id]=ast.literal_eval(node.value)
assert len(data["pairs"])==11
from functools import lru_cache
hashes={}
@lru_cache(None)
def pcm(ayah):
    name=f"002{ayah:03d}.mp3"
    mp3=root/name
    subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","90","https://everyayah.com/data/Husary_Muallim_128kbps/"+name,"-o",str(mp3)],check=True)
    digest=hashlib.sha256(mp3.read_bytes()).hexdigest()
    if str(ayah) in data["audiohash"]:
        assert digest==data["audiohash"][str(ayah)],name
    hashes[name]=digest
    result=subprocess.check_output(["ffmpeg","-v","error","-i",str(mp3),"-ar","16000","-ac","1","-f","s16le","-"],timeout=60)
    assert result and len(result)%2==0
    return result
def write(name,raw):
    path=out/name
    with wave.open(str(path),"wb") as f:
        f.setparams((1,2,16000,0,"NONE","not compressed"))
        f.writeframes(raw)
    return hashlib.sha256(path.read_bytes()).hexdigest()
manifest=[]
edited110=None
for i,(kind,a,w,da,dw,start,end,ds,de) in enumerate(data["pairs"],1):
    raw,donor=pcm(a),pcm(da)
    assert 0<=start<end<=len(raw)//32 and 0<=ds<de<=len(donor)//32
    edited=raw[:start*32]+donor[ds*32:de*32]+raw[end*32:]
    for mode,samples in [("control",raw),("edited",edited)]:
        name=f"diagnostic-{i:02d}-{mode}.wav"
        manifest.append(dict(asset=name,kind=kind,ayah=a,word=w,edited=mode=="edited",sha256=write(name,samples)))
    if a==110 and kind=="lettre":
        edited110=edited
assert edited110 is not None
write("002110.wav",pcm(110))
write("002110-substitution.wav",edited110)
# The canonical geometry in the Android test must prove that this range crosses a folio.
tail=b"".join(pcm(a) for a in (111,112,113))
write("multipage-control.wav",pcm(110)+tail)
write("multipage-edited.wav",edited110+tail)
(out/"diagnostic-manifest.json").write_text(json.dumps(manifest))
(root/"dual-fixture-provenance.txt").write_text(json.dumps({"mp3Sha256":hashes,"cases":manifest,"multipage":"2:110-113; concatenated public ayah recordings, not continuous human take"},indent=2))

# Original-byte samples for the shared historical reader. No conversion or
# distribution in the application; these are instrumentation-only assets.
from prepare_husary_muallim_audio import upstream_manifest, BASE
checksum=root/"reader-original.md5"
subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","120",BASE+"/000_checksum.md5","-o",str(checksum)],check=True)
expected=upstream_manifest(checksum.read_bytes())
samples=out/"original-reader"
samples.mkdir(exist_ok=True)
for name in ["001001.mp3","114006.mp3","002110.mp3"]+[f"002{a:03d}.mp3" for a in range(80,91)]:
    mp3=root/name
    if not mp3.exists():
        subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","90",BASE+"/"+name,"-o",str(mp3)],check=True)
    raw=mp3.read_bytes()
    assert hashlib.md5(raw).hexdigest()==expected[name],name
    (samples/name).write_bytes(raw)
print("PASS: original historical MP3 samples for shared reader instrumentation")

# Complete physical first folio: all seven Fatiha ayahs, unchanged public
# recordings, provider checksum verified, not a continuous human test.
fatiha=[]
for ayah in range(1,8):
    name=f"001{ayah:03d}.mp3"
    mp3=root/name
    if not mp3.exists():
        subprocess.run(["curl","-fL","--retry","3","--connect-timeout","20","--max-time","90",BASE+"/"+name,"-o",str(mp3)],check=True)
    assert hashlib.md5(mp3.read_bytes()).hexdigest()==expected[name],name
    samples_pcm=subprocess.check_output(["ffmpeg","-v","error","-i",str(mp3),"-ar","16000","-ac","1","-f","s16le","-"],timeout=60)
    assert samples_pcm and len(samples_pcm)%2==0
    fatiha.append(samples_pcm)
digest=write("full-fatiha-control.wav",b"".join(fatiha))
proof=json.loads((root/"dual-fixture-provenance.txt").read_text())
proof["fullFatiha"]={"verses":"1:1-7","wavSha256":digest,"kind":"concatenated original public ayahs"}
(root/"dual-fixture-provenance.txt").write_text(json.dumps(proof,indent=2))
