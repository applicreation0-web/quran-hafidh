#!/usr/bin/env python3
"""Check the staged, personal APK's asset allowlists without changing their bytes."""
import argparse
import json
from pathlib import Path

from prepare_husary_muallim_audio import canonical_names, sha256, verify

ATLAS_PATH = "atlas/atlas_localized_titles_v1.json"
ATLAS_SHA256 = "4e8a63731dcb0dab5a548ee03964d61703ad478d4a8a9608eb0514db4ec5aab4"


def exact_files(root: Path, expected: set[str]) -> None:
    if root.is_symlink() or not root.is_dir():
        raise ValueError(f"Staging directory unavailable: {root.name}")
    paths = list(root.rglob("*"))
    if any(path.is_symlink() for path in paths):
        raise ValueError("Symlinks are forbidden in staged assets")
    files = {path.relative_to(root).as_posix() for path in paths if path.is_file()}
    if files != expected:
        raise ValueError(f"Invalid staged inventory for {root.name}: "
                         f"{len(expected - files)} missing, {len(files - expected)} unexpected")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("corpus", type=Path)
    parser.add_argument("audio", type=Path)
    args = parser.parse_args()
    allowlist = Path(__file__).with_name("haafidh_210_private_assets.sha256")
    hashes = {path: digest for digest, path in
              (line.split("  ", 1) for line in allowlist.read_text().splitlines())}
    hashes[ATLAS_PATH] = ATLAS_SHA256
    exact_files(args.corpus, set(hashes))
    for relative, expected in hashes.items():
        if sha256(args.corpus / relative) != expected:
            raise ValueError(f"Private asset SHA-256 mismatch: {relative}")

    prefix = "audio/husary-muallim/"
    names = canonical_names()
    metadata = ["source.json", "sha256.txt", "upstream_checksum.md5"]
    exact_files(args.audio, {prefix + name for name in names + metadata})
    folder = args.audio / prefix
    lines, digest = verify(folder)
    source = json.loads((folder / "source.json").read_text(encoding="utf-8"))
    if (folder / "sha256.txt").read_text() != "\n".join(lines) + "\n":
        raise ValueError("Husary SHA-256 manifest mismatch")
    if (source.get("sha256Manifest") != digest or source.get("fileCount") != len(names)
            or source.get("upstreamChecksumSha256") != sha256(folder / "upstream_checksum.md5")
            or source.get("runtimeNetwork") is not False
            or source.get("delivery") != "embedded-in-personal-apk"):
        raise ValueError("Husary source metadata mismatch")
    print(f"Verified personal staging: {len(hashes)} private assets, {len(names)} Husary ayat")


if __name__ == "__main__":
    main()
