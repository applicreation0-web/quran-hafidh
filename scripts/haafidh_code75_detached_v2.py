#!/usr/bin/env python3
"""Prepare and attach an APK v2 signature without exporting an APK or private key."""

import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import struct
import subprocess
from tempfile import TemporaryDirectory

from assemble_code75_private_offline import APP_ID, CERT_SHA256, package


MAGIC = b"APK Sig Block 42"
V2_ID = 0x7109871A
RSA_SHA256 = 0x0103
CHUNK = 1024 * 1024


def u32(value):
    return struct.pack("<I", value)


def lp(data):
    return u32(len(data)) + data


def take_field(data):
    if len(data) < 4:
        raise ValueError("Field length missing")
    size = struct.unpack_from("<I", data)[0]
    if size > len(data) - 4:
        raise ValueError("Truncated field")
    return data[4:4 + size], data[4 + size:]


def zip_sections(path):
    size = path.stat().st_size
    with path.open("rb") as stream:
        window = min(size, 65557)
        stream.seek(size - window)
        tail = stream.read(window)
    offset = tail.rfind(b"PK\x05\x06")
    end = tail[offset:] if offset >= 0 else b""
    if len(end) < 22 or len(end) != 22 + struct.unpack_from("<H", end, 20)[0]:
        raise ValueError("Invalid ZIP end record")
    disk, cd_disk, count_disk, count, cd_length, cd_offset = struct.unpack_from("<HHHHII", end, 4)
    if disk or cd_disk or count_disk != count or count == 65535 or cd_offset + cd_length != size - len(end):
        raise ValueError("Expected a single, complete ZIP32 APK")
    return cd_offset, cd_length, end


def v2_payload(path, offset):
    if offset < 32:
        return None
    with path.open("rb") as stream:
        stream.seek(offset - 24)
        size, magic = struct.unpack("<Q16s", stream.read(24))
        if magic != MAGIC:
            return None
        if not 24 <= size <= min(offset - 8, 8 * 1024 * 1024):
            raise ValueError("Invalid APK signing block length")
        stream.seek(offset - size - 8)
        if struct.unpack("<Q", stream.read(8))[0] != size:
            raise ValueError("APK signing block lengths disagree")
        data = stream.read(size - 24)
    while data:
        if len(data) < 12:
            raise ValueError("Truncated APK signing entry")
        size, kind = struct.unpack_from("<QI", data)
        if not 4 <= size <= len(data) - 8:
            raise ValueError("Invalid APK signing entry length")
        if kind == V2_ID:
            return data[12:8 + size]
        data = data[8 + size:]
    raise ValueError("APK signing block has no v2 signer")


def reference_certificate(path):
    offset, _, _ = zip_sections(path)
    payload = v2_payload(path, offset)
    if payload is None:
        raise ValueError("The reference APK has no v2 signature")
    signers, remaining = take_field(payload)
    signer, others = take_field(signers)
    signed_data, _ = take_field(signer)
    _, fields = take_field(signed_data)
    certificates, _ = take_field(fields)
    certificate, _ = take_field(certificates)
    if remaining or others or hashlib.sha256(certificate).hexdigest() != CERT_SHA256:
        raise ValueError("The reference lacks the historical signing certificate")
    return certificate


def signed_metadata(path, certificate):
    offset, directory_size, end = zip_sections(path)
    if v2_payload(path, offset) is not None:
        raise ValueError("The aligned input must be unsigned")
    chunks = []
    with path.open("rb") as stream:
        for section in (offset, directory_size):
            while section:
                segment = stream.read(min(CHUNK, section))
                if not segment:
                    raise ValueError("Truncated APK while computing v2 digest")
                section -= len(segment)
                chunks.append(hashlib.sha256(b"\xa5" + u32(len(segment)) + segment).digest())
    chunks.append(hashlib.sha256(b"\xa5" + u32(len(end)) + end).digest())
    digest = hashlib.sha256(b"\x5a" + u32(len(chunks)) + b"".join(chunks)).digest()
    return lp(lp(u32(RSA_SHA256) + lp(digest))) + lp(lp(certificate)) + lp(b"")


def attach(path, destination, certificate, metadata, signature, tools, version_code="75"):
    if len(signature) != 512:
        raise ValueError("Invalid RSA-4096 signature length")
    offset, directory_length, end = zip_sections(path)
    with TemporaryDirectory(dir=destination.parent, prefix=".code75-sign-") as work:
        root = Path(work)
        cert = root / "certificate.der"
        cert.write_bytes(certificate)
        public = subprocess.check_output(["openssl", "x509", "-inform", "DER", "-in", str(cert), "-pubkey", "-noout"])
        key = root / "public.pem"
        key.write_bytes(public)
        public_der = subprocess.check_output(["openssl", "pkey", "-pubin", "-in", str(key), "-outform", "DER"])
        blob = root / "signature.bin"
        blob.write_bytes(signature)
        subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(key), "-signature", str(blob)],
                       input=metadata, check=True, stdout=subprocess.DEVNULL)
        payload = lp(lp(lp(metadata) + lp(lp(u32(RSA_SHA256) + lp(signature))) + lp(public_der)))
        pair = struct.pack("<QI", len(payload) + 4, V2_ID) + payload
        size = len(pair) + 24
        block = struct.pack("<Q", size) + pair + struct.pack("<Q", size) + MAGIC
        updated_end = bytearray(end)
        struct.pack_into("<I", updated_end, 16, offset + len(block))
        candidate = root / "signed.apk"
        with path.open("rb") as source, candidate.open("xb") as target:
            for length, suffix in ((offset, block), (directory_length, updated_end)):
                while length:
                    segment = source.read(min(length, CHUNK))
                    if not segment:
                        raise ValueError("Truncated APK during signing block insertion")
                    target.write(segment)
                    length -= len(segment)
                target.write(suffix)
        reports = subprocess.check_output([tools / "apksigner", "verify", "--verbose", "--print-certs", candidate], text=True)
        if ("Verified using v2 scheme (APK Signature Scheme v2): true" not in reports
                or f"Signer #1 certificate SHA-256 digest: {CERT_SHA256}" not in reports
                or package(tools / "aapt", candidate) != (APP_ID, version_code, "2.1.0")):
            raise ValueError("Signed package or certificate verification failed")
        subprocess.run([tools / "zipalign", "-P", "16", "-c", "4", candidate], check=True)
        # Exclusive destination even if a concurrent operation has since created it.
        os.link(candidate, destination)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--build-tools", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--signature", type=Path)
    parser.add_argument("--attestation", type=Path)
    parser.add_argument("--version-code", default="75", choices=("75", "76"))
    args = parser.parse_args()
    os.umask(0o077)
    if any(os.getenv(name, "").lower() == "true" for name in ("CI", "GITHUB_ACTIONS")):
        parser.error("The private APK must remain outside CI")
    if bool(args.signature) != bool(args.attestation) or args.output.exists() or args.output.is_symlink():
        parser.error("Use a fresh output and provide both signature and attestation to attach")
    certificate = reference_certificate(args.reference)
    if package(args.build_tools / "aapt", args.apk) != (APP_ID, args.version_code, "2.1.0"):
        parser.error("Expected the historical package at the selected version code")
    subprocess.run([args.build_tools / "zipalign", "-P", "16", "-c", "4", args.apk], check=True)
    metadata = signed_metadata(args.apk, certificate)
    metadata_digest = hashlib.sha256(metadata).hexdigest()
    if args.signature is None:
        with args.output.open("xb") as handle:
            handle.write(base64.b64encode(metadata) + b"\n")
        print(json.dumps({"length": len(metadata), "signedDataSha256": metadata_digest}))
        return
    signature = base64.b64decode(args.signature.read_bytes().strip(), validate=True)
    expected = {
        "CERT_SHA256": CERT_SHA256,
        "SIGNED_DATA_SHA256": metadata_digest,
        "SIGNATURE_SHA256": hashlib.sha256(signature).hexdigest(),
    }
    attestation = args.attestation.read_text().splitlines()
    if sorted(attestation) != sorted(f"{key}={value}" for key, value in expected.items()):
        parser.error("The detached attestation differs from this exact APK")
    attach(args.apk, args.output, certificate, metadata, signature, args.build_tools, args.version_code)
    with args.output.open("rb") as handle:
        print(json.dumps({"sha256": hashlib.file_digest(handle, "sha256").hexdigest(),
                          "size": args.output.stat().st_size, "certificate": CERT_SHA256}))


if __name__ == "__main__":
    main()
