import hashlib, json, tempfile, unittest, zipfile
from pathlib import Path
from verify_personal_audio_apk import ROOT, EXPECTED, BASE, verify_apk, embed, verify_local_pack

class PersonalAudioGateTest(unittest.TestCase):
    # Synthetic bytes only. These tests exercise packaging integrity, not audio quality.
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.base=Path(self.temp.name)
        self.pack=self.base/"pack";self.pack.mkdir()
        sha=[];md5=[]
        for name in sorted(EXPECTED):
            data=("synthetic fixture "+name).encode()
            (self.pack/name).write_bytes(data)
            sha.append(hashlib.sha256(data).hexdigest()+"  "+name+"\n")
            md5.append(hashlib.md5(data).hexdigest()+"  "+name+"\n")
        s="".join(sha).encode();m="".join(md5).encode()
        (self.pack/"sha256.txt").write_bytes(s)
        (self.pack/"upstream_checksum.md5").write_bytes(m)
        (self.pack/"source.json").write_text(json.dumps(dict(fileCount=6236,baseUrl=BASE,
            delivery="embedded-in-personal-apk",runtimeNetwork=False,
            sha256Manifest=hashlib.sha256(s).hexdigest(),upstreamChecksumSha256=hashlib.sha256(m).hexdigest())))
        self.apk=self.base/"unsigned.apk"
        with zipfile.ZipFile(self.apk,"w") as z:z.writestr("classes.dex",b"synthetic baseline")
    def tearDown(self):
        self.temp.cleanup()
    def test_missing_audio_rejected(self):
        with self.assertRaises(ValueError):verify_apk(self.apk)
    def test_full_embedded_inventory_and_no_baseline_change(self):
        out=self.base/"complete.apk"
        embed(self.apk,self.pack,out)
        self.assertEqual(6236,verify_apk(out))
        with zipfile.ZipFile(out) as z:
            self.assertEqual(b"synthetic baseline",z.read("classes.dex"))
    def test_missing_middle_verse_rejected_even_with_first_and_last(self):
        (self.pack/"002075.mp3").unlink()
        with self.assertRaises(ValueError):embed(self.apk,self.pack,self.base/"bad.apk")
    def test_wrong_audio_bytes_rejected(self):
        (self.pack/"002075.mp3").write_bytes(b"substituted bytes")
        with self.assertRaises(ValueError):embed(self.apk,self.pack,self.base/"bad.apk")
    def test_compressed_mp3_rejected(self):
        with zipfile.ZipFile(self.apk,"a") as z:z.writestr(ROOT+"001001.mp3",b"fixture",compress_type=zipfile.ZIP_DEFLATED)
        with self.assertRaises(ValueError):verify_apk(self.apk)

    def mark_local(self):
        source=self.pack/"source.json"
        data=json.loads(source.read_text())
        data["delivery"]="local-zip-import"
        source.write_text(json.dumps(data))

    def test_existing_local_pack_verified_without_copy_or_mutation(self):
        self.mark_local()
        before={p.name:(p.stat().st_size,p.stat().st_mtime_ns) for p in self.pack.iterdir()}
        self.assertEqual(6236,verify_local_pack(self.pack))
        self.assertEqual(before,{p.name:(p.stat().st_size,p.stat().st_mtime_ns) for p in self.pack.iterdir()})
        with self.assertRaises(ValueError):embed(self.apk,self.pack,self.base/"not-embedded.apk")

    def test_local_pack_missing_middle_or_wrong_bytes_rejected(self):
        self.mark_local()
        target=self.pack/"002075.mp3"
        original=target.read_bytes()
        target.unlink()
        with self.assertRaises(ValueError):verify_local_pack(self.pack)
        target.write_bytes(original+b"bad")
        with self.assertRaises(ValueError):verify_local_pack(self.pack)

    def test_embedded_delivery_not_misrepresented_as_historical_local_pack(self):
        with self.assertRaises(ValueError):verify_local_pack(self.pack)

if __name__=="__main__":unittest.main()
