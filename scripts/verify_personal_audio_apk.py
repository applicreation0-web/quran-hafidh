#!/usr/bin/env python3
"""Offline-only personal release audio gate. Never publish the APK or the corpus."""
import argparse
import hashlib
import json
import re
import shutil
import tempfile
import zipfile
from pathlib import Path
from prepare_husary_muallim_audio import canonical_names, BASE

ROOT = "assets/audio/husary-muallim/"
EXPECTED = set(canonical_names())
META = {"source.json", "sha256.txt", "upstream_checksum.md5"}
# Conservative single-APK boundary; larger packs require a separate qualified
# packaging design, not a silently transcoded recitation or ZIP64 APK.
MAX_APK_BYTES = (1 << 31) - 1

def require(ok, reason):
    if not ok:
        raise ValueError(reason)

def digest(stream, algorithm):
    h = hashlib.new(algorithm)
    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
        h.update(chunk)
    return h.hexdigest()

def manifest(raw, digits):
    records = {}
    for line in raw.decode("utf-8-sig").splitlines():
        # Accept standard md5sum / sha256sum text, including a leading ./.
        m = re.fullmatch(r"([0-9a-fA-F]{%d})\s+\*?(?:\./)?([0-9]{6}\.mp3)" % digits, line.strip())
        if not m:
            continue
        name = m[2]
        require(name not in records, "Duplicate checksum: " + name)
        records[name] = m[1].lower()
    require(set(records) == EXPECTED, "Checksum inventory is not exactly 6236 canonical ayahs")
    return records

def metadata(read, delivery="embedded-in-personal-apk"):
    raw = read("sha256.txt")
    upstream = read("upstream_checksum.md5")
    source = json.loads(read("source.json"))
    require(source.get("fileCount") == 6236, "Incorrect source count")
    require(str(source.get("baseUrl", "")).rstrip("/") == BASE, "Wrong reciter/source")
    require(source.get("delivery") == delivery, "Unexpected personal corpus delivery mode")
    require(source.get("runtimeNetwork") is False, "Audio must remain offline")
    require(source.get("sha256Manifest") == hashlib.sha256(raw).hexdigest(), "Manifest hash mismatch")
    require(source.get("upstreamChecksumSha256") == hashlib.sha256(upstream).hexdigest(), "Upstream evidence mismatch")
    return manifest(raw, 64), manifest(upstream, 32)

def verify_members(read, opened, names, delivery="embedded-in-personal-apk"):
    require(names == EXPECTED | META, "Missing, extra or noncanonical audio assets")
    sha, md5 = metadata(read, delivery)
    for name in sorted(EXPECTED):
        with opened(name) as stream:
            require(digest(stream, "sha256") == sha[name], "SHA-256 mismatch: " + name)
        with opened(name) as stream:
            require(digest(stream, "md5") == md5[name], "Upstream MD5 mismatch: " + name)

def verify_local_pack(pack):
    """Read-only validation of a previously imported historical local corpus.
    Never copy, transcode, delete or embed it; this is not an APK release gate.
    """
    require(pack.is_dir() and not pack.is_symlink(), "Local pack directory required")
    candidates = [p for p in pack.iterdir() if p.suffix.lower() == ".mp3" or p.name in META]
    require(all(p.is_file() and not p.is_symlink() for p in candidates),
            "Non-regular or linked audio asset")
    names = {p.name for p in candidates}
    require(all((pack/n).stat().st_size > 0 for n in names), "Empty local audio asset")
    verify_members(lambda n: (pack/n).read_bytes(), lambda n: (pack/n).open("rb"),
                   names, "local-zip-import")
    return 6236

def verify_apk(apk):
    require(apk.stat().st_size <= MAX_APK_BYTES, "Single APK exceeds conservative 2 GiB boundary")
    with zipfile.ZipFile(apk) as z:
        entries = [i for i in z.infolist() if not i.is_dir() and i.filename.startswith(ROOT)]
        names = [i.filename[len(ROOT):] for i in entries]
        require(len(names) == len(set(names)), "Duplicate audio entries")
        for info in entries:
            if info.filename.endswith(".mp3"):
                require(info.compress_type == zipfile.ZIP_STORED and info.file_size > 0,
                        "MP3 must be nonempty and directly accessible with AssetFileDescriptor")
        verify_members(lambda n: z.read(ROOT+n), lambda n: z.open(ROOT+n), set(names))
    return 6236

def embed(apk, pack, output):
    require(not output.exists(), "Refusing to overwrite candidate")
    require(apk.resolve() != output.resolve(), "Distinct output required")
    names = {p.name for p in pack.iterdir() if p.is_file() and not p.is_symlink() and
             (p.suffix.lower() == ".mp3" or p.name in META)}
    verify_members(lambda n: (pack/n).read_bytes(), lambda n: (pack/n).open("rb"), names)
    estimated = apk.stat().st_size + sum((pack/n).stat().st_size + 512 for n in names)
    require(estimated < MAX_APK_BYTES, "Original audio plus APK exceeds safe single-APK size; no silent re-encoding")
    with zipfile.ZipFile(apk) as z:
        require(not any(n.startswith(ROOT) for n in z.namelist()), "Audio already present")
        require(not any(n.upper().startswith("META-INF/") and n.upper().endswith((".RSA",".DSA",".EC",".SF"))
                        for n in z.namelist()), "Unsigned staging APK required")
        with apk.open("rb") as fp:
            fp.seek(z.start_dir-16)
            require(fp.read(16) != b"APK Sig Block 42", "Unsigned staging APK required")
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        candidate = Path(tmp)/"candidate.apk"
        shutil.copyfile(apk,candidate)
        with zipfile.ZipFile(candidate,"a",allowZip64=False) as z:
            for name in sorted(names):
                z.write(pack/name,ROOT+name,compress_type=zipfile.ZIP_STORED)
        verify_apk(candidate)
        candidate.replace(output)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("apk",type=Path,nargs="?")
    p.add_argument("--verify-local-pack",type=Path,
                   help="Read-only verification of an existing local corpus, not APK approval")
    p.add_argument("--pack",type=Path)
    p.add_argument("--output",type=Path)
    args=p.parse_args()
    if args.verify_local_pack:
        require(not (args.apk or args.pack or args.output), "Local verification is a separate operation")
        print("PASS: %d local canonical ayahs, original upstream checksums; no APK approval" % verify_local_pack(args.verify_local_pack))
        return
    require(args.apk is not None, "APK required unless verifying the existing local pack")
    require(bool(args.pack)==bool(args.output),"--pack and --output must be supplied together")
    if args.pack:
        embed(args.apk,args.pack,args.output)
        print("PASS: 6236 original audio files embedded; align and sign only after complete private reception")
    else:
        print("PASS: %d embedded canonical ayahs, original upstream checksums, stored MP3" % verify_apk(args.apk))

if __name__ == "__main__":
    main()
