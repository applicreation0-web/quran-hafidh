#!/usr/bin/env python3
"""Inject the verified private resources before the historical detached signing step."""

import argparse
from contextlib import nullcontext
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import zipfile

from prepare_husary_muallim_audio import canonical_names
from verify_code75_private_test import ATLAS_PATH, ATLAS_SHA256


APP_ID = "com.quransafeguard.hifz"
CERT_SHA256 = "66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14"
AUDIO_MANIFEST_SHA256 = "c8b4ed7f99ce670dc20e2cd79768628b4d9667a512e808cc636422797e800da2"
ACTIVATION = "assets/quranlab/activation.key"
AUDIO = "assets/audio/husary-muallim/"


def output(tool, *args):
    return subprocess.check_output([str(tool), *map(str, args)], text=True, stderr=subprocess.STDOUT)


def package(tool, apk):
    badging = output(tool, "dump", "badging", apk)
    match = re.search(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging, re.M)
    if not match:
        raise ValueError("Identité APK illisible")
    return match.groups()


def verified_private_assets(archive):
    allowlist = Path(__file__).with_name("haafidh_210_private_assets.sha256")
    hashes = {path: digest for digest, path in
              (line.split("  ", 1) for line in allowlist.read_text().splitlines())}
    hashes[ATLAS_PATH] = ATLAS_SHA256
    for name, digest in hashes.items():
        data = archive.read("assets/" + name)
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError(f"Ressource privée non conforme : {name}")
        yield "assets/" + name, data


def write_audio(archive, target):
    manifest = archive.read("sha256.txt")
    if hashlib.sha256(manifest).hexdigest() != AUDIO_MANIFEST_SHA256:
        raise ValueError("Manifeste Husary différent de l'archive historique")
    digests = {name: digest for digest, name in
               (line.split("  ", 1) for line in manifest.decode().splitlines())}
    names = canonical_names()
    upstream = archive.read("upstream_checksum.md5")
    source = json.loads(archive.read("source.json"))
    expected = set(names) | {"sha256.txt", "upstream_checksum.md5", "source.json"}
    if (len(archive.namelist()) != len(expected) or set(archive.namelist()) != expected
            or set(digests) != set(names) or source.get("fileCount") != len(names)
            or source.get("sha256Manifest") != AUDIO_MANIFEST_SHA256
            or source.get("upstreamChecksumSha256") != hashlib.sha256(upstream).hexdigest()):
        raise ValueError("Inventaire Husary différent du pack historique")
    for name in names:
        data = archive.read(name)
        if hashlib.sha256(data).hexdigest() != digests[name]:
            raise ValueError(f"Piste Husary non conforme : {name}")
        # Android AssetManager.openFd requires a stored MP3.
        target.writestr(AUDIO + name, data, compress_type=zipfile.ZIP_STORED)
    source.update(delivery="embedded-in-personal-apk", runtimeNetwork=False,
                  recommendedFileName=None, recommendedFolder=None)
    target.writestr(AUDIO + "source.json", json.dumps(source, ensure_ascii=False))
    target.writestr(AUDIO + "sha256.txt", manifest)
    target.writestr(AUDIO + "upstream_checksum.md5", upstream)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("staging-apk", "code64-apk", "activation-file", "build-tools", "output"):
        parser.add_argument("--" + name, type=Path, required=True)
    audio_source = parser.add_mutually_exclusive_group(required=True)
    audio_source.add_argument("--husary-zip", type=Path)
    audio_source.add_argument("--light", action="store_true")
    parser.add_argument("--version-code", default="75", choices=("75", "76"))
    args = parser.parse_args()
    if any(os.getenv(name, "").lower() == "true" for name in ("CI", "GITHUB_ACTIONS")):
        parser.error("L'injection des ressources et de l'activation doit rester hors CI.")
    os.umask(0o077)
    try:
        if args.output.exists() or args.output.is_symlink():
            raise ValueError("La sortie doit être un nouveau fichier")
        key = args.activation_file.read_bytes().strip()
        if len(key) > 1024 or not re.fullmatch(rb"qlk_v1_[A-Za-z0-9_-]+", key):
            raise ValueError("Activation Quran Lab locale invalide")
        aapt = args.build_tools / "aapt"
        signer = args.build_tools / "apksigner"
        align = args.build_tools / "zipalign"
        if package(aapt, args.staging_apk) != (APP_ID, args.version_code, "2.1.0"):
            raise ValueError("Le code de version ou le package ne correspond pas à l’entrée attendue")
        if subprocess.run([signer, "verify", args.staging_apk], capture_output=True).returncode == 0:
            raise ValueError("L'entrée doit rester non signée")
        if package(aapt, args.code64_apk) != (APP_ID, "64", "2.0.0"):
            raise ValueError("Le corpus doit provenir de l'APK code 64 historique")
        if f"Signer #1 certificate SHA-256 digest: {CERT_SHA256}" not in output(
                signer, "verify", "--print-certs", args.code64_apk):
            raise ValueError("Certificat inconnu pour le code 64")
        # Android APK v2 signing expects ZIP32. Python normally switches at
        # 2 GiB; the historical full audio pack fits the unsigned ZIP32 format.
        zipfile.ZIP64_LIMIT = (1 << 32) - 2
        with (TemporaryDirectory(prefix=".haafidh75-") as work,
              TemporaryDirectory(dir=args.output.parent, prefix=".haafidh75-") as delivery):
            unaligned = Path(work) / "unaligned.apk"
            aligned = Path(delivery) / "aligned.apk"
            audio_input = zipfile.ZipFile(args.husary_zip) if args.husary_zip else nullcontext()
            with (audio_input as audio,
                  zipfile.ZipFile(args.staging_apk) as src,
                  zipfile.ZipFile(args.code64_apk) as previous,
                  zipfile.ZipFile(unaligned, "w", allowZip64=False) as target):
                assets = dict(verified_private_assets(previous))
                names = src.namelist()
                if (len(names) != len(set(names)) or set(names) & set(assets)
                        or any(name == ACTIVATION or name.startswith(AUDIO) for name in names)):
                    raise ValueError("L'entrée de transfert contient déjà des ressources privées")
                for info in src.infolist():
                    target.writestr(info, src.read(info))
                for name, data in assets.items():
                    target.writestr(name, data, compress_type=zipfile.ZIP_DEFLATED)
                if audio is not None:
                    write_audio(audio, target)
                target.writestr(ACTIVATION, key)
            output(align, "-P", "16", "-f", "4", unaligned, aligned)
            output(align, "-P", "16", "-c", "4", aligned)
            os.link(aligned, args.output)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        # Never echo execution output or data read from the activation file.
        parser.exit(1, f"Assemblage privé interrompu ({type(error).__name__}).\n")
    print("Entrée privée alignée. Signature détachée du nouvel APK requise.")


if __name__ == "__main__":
    main()
