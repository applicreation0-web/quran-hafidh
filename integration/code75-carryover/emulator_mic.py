#!/usr/bin/env python3
"""Feed a verified mono 16 kHz PCM fixture to the local CI emulator microphone."""
import argparse
import os
from pathlib import Path
import tempfile
import time

# Wire layout of AudioFormat and AudioPacket in Google's emulator_controller.proto.
def varint(number):
    if number < 0:
        raise ValueError("unsigned wire value")
    result = bytearray()
    while number >= 128:
        result.append((number & 127) | 128)
        number >>= 7
    result.append(number)
    return bytes(result)


def integer(field, value):
    return varint(field << 3) + varint(value)


def blob(field, value):
    return varint(field << 3 | 2) + varint(len(value)) + value


def audio_packet(samples, capture_us):
    audio_format = integer(1, 16000) + integer(3, 1)  # Mono, signed 16-bit LE.
    return blob(1, audio_format) + integer(2, capture_us) + blob(3, samples)


def discovery(port):
    home = Path.home()
    runtime = os.environ.get("XDG_RUNTIME_DIR")
    android = [Path(os.environ.get(key, home / ".android"))
               for key in ("ANDROID_EMULATOR_HOME", "ANDROID_USER_HOME")]
    roots = [*android, Path("/run/user") / str(os.getuid()), home / ".cache",
             Path(tempfile.gettempdir()), Path(tempfile.gettempdir()) / ("android-" + os.environ.get("USER", ""))]
    if runtime:
        roots.insert(0, Path(runtime))
    tokens = set()
    for path in {root / "avd" / "running" for root in roots}:
        for ini in path.glob("pid_*.ini"):
            try:
                pid = int(ini.stem.removeprefix("pid_").removesuffix("_info"))
                os.kill(pid, 0)
                data = dict(line.split("=", 1) for line in ini.read_text().splitlines() if "=" in line)
            except (OSError, ValueError):
                continue
            if data.get("grpc.port") == str(port) and data.get("grpc.token"):
                tokens.add(data["grpc.token"])
    if len(tokens) != 1:
        raise SystemExit("Local authenticated emulator discovery is missing or ambiguous")
    return tokens.pop()


def stream_pcm(path):
    started = time.monotonic()
    capture = time.time_ns() // 1000
    elapsed = 0.0
    with path.open("rb") as source:
        while samples := source.read(1280):  # 40 ms, at acquisition cadence.
            time.sleep(max(0.0, started + elapsed - time.monotonic()))
            yield audio_packet(samples, capture + round(elapsed * 1_000_000))
            elapsed += len(samples) / 32000


def main():
    import grpc
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("pcm", type=Path)
    args = parser.parse_args()
    size = args.pcm.stat().st_size
    if not 0 < args.port < 65536 or not 32000 <= size <= 32_000_000 or size % 2:
        parser.error("invalid port or PCM fixture")
    token = discovery(args.port)
    with grpc.secure_channel(f"127.0.0.1:{args.port}", grpc.local_channel_credentials()) as channel:
        rpc = channel.stream_unary("/android.emulation.control.EmulatorController/injectAudio")
        try:
            rpc(stream_pcm(args.pcm), timeout=30 + size / 32000,
                metadata=(("authorization", "Bearer " + token),))
        except grpc.RpcError as error:
            raise SystemExit(f"Virtual microphone stream failed: {error.code().name}")
    print(f"Virtual microphone streamed {size} bytes")


if __name__ == "__main__":
    main()
