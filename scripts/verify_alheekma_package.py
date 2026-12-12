"""Verify that the test APK contains exactly the intended acoustic runtime."""
import hashlib
import sys
import zipfile

EXPECTED = {
    "assets/alheekma/model.onnx": "31755836528da336a6192121cd7bc82cb41752dddb65566fd000b89c8686da6b",
    "assets/alheekma/LICENSE-NPL-1.2.txt": "77526bdbfac94132e5114c3a34492c33f915e4b7f310f00b9995500d3610cab5",
    "tokens.txt": "252c10687e442aa9291973065fae19fa39bcd681c4f5612ec496a647e20b43a1",
    "ordered_quran_phonemes.json.gz": "21f32ff4a10abdd2f9676e616b5f53c79dc64d10941a1ce511b636926b789242",
    "unit_word_map.json.gz": "607f3d9bbc254b6ce85837e053074d37e3d35de23aa3b9951fd8f5f9693fb55f",
}
REFERENCE = "assets/flutter_assets/packages/quran_library/assets/quran_lab/"

with zipfile.ZipFile(sys.argv[1]) as apk:
    names = apk.namelist()
    assert not any(name.startswith(("assets/voice/", "assets/phonetic/")) for name in names)
    assert [name for name in names if name.endswith(".onnx")] == ["assets/alheekma/model.onnx"]
    for entry, expected in EXPECTED.items():
        key = entry if entry.startswith("assets/") else REFERENCE + entry
        assert names.count(key) == 1, key
        with apk.open(key) as source:
            assert hashlib.file_digest(source, "sha256").hexdigest() == expected, key
    for abi in ("arm64-v8a", "x86_64"):
        for library in ("libflutter.so", "libapp.so", "libsherpa-onnx-c-api.so"):
            assert f"lib/{abi}/{library}" in names, (abi, library)
    assert sum(name.startswith("assets/audio/husary-muallim/") and name.endswith(".mp3")
               for name in names) == 152
