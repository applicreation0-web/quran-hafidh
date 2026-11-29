#!/usr/bin/env python3
"""Offline translation indexing audit. Never fetches, prints or uploads corpus text.
For Parquet input, install pyarrow in the private working environment.
No row is silently discarded; an explicit hash-bound reviewed exclusion list
is required before building a pack from ambiguous rows.
"""
import argparse
import collections
import hashlib
import io
import json
import os
import pathlib
import sqlite3
import tempfile

COUNTS = (7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,98,135,
          112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,182,88,75,85,54,53,89,
          59,37,35,38,29,18,45,60,49,62,55,78,96,29,22,24,13,14,11,11,18,12,12,30,
          52,52,44,28,28,20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,15,
          21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6)
CANON = {(s,a) for s,n in enumerate(COUNTS,1) for a in range(1,n+1)}
assert len(CANON) == 6236 and len(COUNTS) == 114
SOURCES = {
    "fr.chiadmi": ("fr","Mohammed Chiadmi","Le Noble Coran","tawhid"),
    "en.cleary": ("en","Thomas Cleary","The Qur’an: A New Translation","starlatch-2004"),
    "wo.loo_ngaabu": ("wo","Sëriñ Seexunaa Lóo Ngaabu",
                    "Alxuraan — Ci pirim aw dégginam ci wolof","latin-2014")
}
MAX_TEXT = 65536
WOLOF_CONSOLIDATED_EDITION = "latin-2020-consolidated"
CHIADMI_ELECTRONIC_EDITION = "electronic-2013-v1.1"
CONSOLIDATION_HASHES = ("base_pdf_sha256", "comparison_pdf_sha256", "correction_log_sha256")

def is_hash(value):
    return isinstance(value, str) and len(value)==64 and all(c in "0123456789abcdef" for c in value)

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def integer(v):
    if isinstance(v,bool) or not isinstance(v,(int,float)) or int(v)!=v:
        raise ValueError("non-integer reference")
    return int(v)

def valid_text(v, limit=MAX_TEXT):
    return isinstance(v,str) and bool(v.strip()) and "\x00" not in v and "\ufffd" not in v and len(v.encode("utf-16-le"))//2 <= limit

def read_rows(raw, suffix, source):
    # Parse exactly the immutable bytes whose digest is recorded in the review.
    if suffix.lower() == ".parquet":
        if source != "wo.loo_ngaabu":
            raise ValueError("Parquet adapter is only for the Wolof dataset")
        import pyarrow.parquet as pq
        return pq.read_table(io.BytesIO(raw)).to_pylist()
    rows = json.loads(raw.decode("utf-8"))
    if not isinstance(rows,list):
        raise ValueError("expected a JSON list of segments")
    return rows

def normalize(row, source):
    if not isinstance(row,dict):
        raise ValueError("not a row object")
    if "translation" in row:
        if source != "wo.loo_ngaabu":
            raise ValueError("dataset French column is not Chiadmi")
        s = integer(row["sourate"])
        a = z = integer(row["verset"])
        body = row["translation"]["wo"]
        notes = []
    else:
        s = integer(row["surah"])
        a = integer(row["first_ayah"])
        z = integer(row["last_ayah"])
        body = row["body"]
        notes = row.get("notes",[])
    if not (1 <= s <= 114 and 1 <= a <= z <= COUNTS[s-1]):
        raise ValueError("out-of-canon segment")
    if not valid_text(body):
        raise ValueError("invalid body")
    if not isinstance(notes,list) or len(notes)>64 or not all(valid_text(n) for n in notes):
        raise ValueError("invalid notes")
    if sum(len(n.encode("utf-16-le"))//2 for n in notes)>MAX_TEXT:
        raise ValueError("notes too long")
    return s,a,z,body,notes

def inspect(rows, source, excluded=()):
    excluded = set(excluded)
    if any(type(i) is not int or not 0 <= i < len(rows) for i in excluded):
        raise ValueError("invalid exclusion row index")
    coverage = collections.defaultdict(list)
    invalid, segments = [], []
    for i,row in enumerate(rows):
        if i in excluded:
            continue
        try:
            s,a,z,body,notes = normalize(row,source)
        except (KeyError,TypeError,ValueError,OverflowError,UnicodeError):
            invalid.append(i)
            continue
        segments.append((s,a,z,body,notes))
        for k in range(a,z+1):
            coverage[s,k].append(i)
    duplicates = {f"{s}:{a}": indexes for (s,a),indexes in sorted(coverage.items()) if len(indexes)>1}
    missing = [f"{s}:{a}" for s,a in sorted(CANON-set(coverage))]
    report = {"input_rows":len(rows),"excluded_rows":sorted(excluded),
              "segments":len(segments),"distinct_keys":len(coverage),
              "missing_keys":missing,"duplicate_or_overlapping_keys":duplicates,
              "invalid_rows":invalid,"complete":not (missing or duplicates or invalid)}
    return report, sorted(segments,key=lambda seg:seg[:3])

def build(path, source, digest, segments, review, report):
    if not report["complete"]:
        raise ValueError("incomplete or ambiguous coverage")
    if path.exists():
        raise FileExistsError("refusing to replace existing pack")
    lang,author,title,default_edition = SOURCES[source]
    edition_id = review.get("edition_id", default_edition)
    consolidated = source == "wo.loo_ngaabu" and edition_id == WOLOF_CONSOLIDATED_EDITION
    electronic_chiadmi = source == "fr.chiadmi" and edition_id == CHIADMI_ELECTRONIC_EDITION
    if edition_id != default_edition and not consolidated and not electronic_chiadmi:
        raise ValueError("unsupported edition for source")
    metadata = dict(source_id=source,language=lang,author=author,work_title=title,
                    edition_id=edition_id,kind="translation",canon="hafs-6236",
                    schema_version="1",expected_keys="6236",actual_keys="6236",
                    rights_scope="personal-local",status="approved",source_sha256=digest)
    if review.get("source_sha256") != digest or review.get("source_id") != source or review.get("status") != "approved":
        raise ValueError("review is not approved for these exact source bytes")
    for key in ("editor","edition","source_url","retrieval_date","provenance","rights_evidence"):
        v = review.get(key)
        if not valid_text(v,4096):
            raise ValueError("missing reviewed metadata: "+key)
        metadata[key] = v
    if consolidated:
        for key in CONSOLIDATION_HASHES:
            value = review.get(key)
            if not is_hash(value):
                raise ValueError("missing or invalid consolidation hash: "+key)
            metadata[key] = value
    with tempfile.TemporaryDirectory(dir=path.parent) as temp:
        stage = pathlib.Path(temp)/"pack.sqlite"
        db = sqlite3.connect(stage)
        try:
            db.executescript("""
                PRAGMA journal_mode=DELETE;
                CREATE TABLE manifest(key TEXT PRIMARY KEY,value TEXT NOT NULL);
                CREATE TABLE segments(surah INTEGER NOT NULL,first_ayah INTEGER NOT NULL,last_ayah INTEGER NOT NULL,body TEXT NOT NULL,PRIMARY KEY(surah,first_ayah));
                CREATE TABLE notes(surah INTEGER NOT NULL,first_ayah INTEGER NOT NULL,position INTEGER NOT NULL,body TEXT NOT NULL,PRIMARY KEY(surah,first_ayah,position));
            """)
            db.executemany("INSERT INTO manifest VALUES(?,?)",metadata.items())
            for s,a,z,body,notes in segments:
                db.execute("INSERT INTO segments VALUES(?,?,?,?)",(s,a,z,body))
                db.executemany("INSERT INTO notes VALUES(?,?,?,?)",((s,a,i,n) for i,n in enumerate(notes,1)))
            db.commit()
            if db.execute("PRAGMA integrity_check").fetchone()!=("ok",):
                raise ValueError("SQLite integrity check failed")
        finally:
            db.close()
        if stage.stat().st_size>64*1024*1024:
            raise ValueError("pack exceeds Android limit")
        # Publish a fully closed, validated file atomically, without overwriting.
        # The staging directory is on the destination filesystem. Hard-link
        # creation either succeeds atomically or fails closed (including on
        # filesystems without hard links); never expose a partially copied pack.
        with stage.open("rb") as completed:
            os.fsync(completed.fileno())
        digest_out=sha(stage)
        os.link(stage,path)
    return digest_out

def self_test():
    rows = [dict(surah=s,first_ayah=a,last_ayah=a,body="SYNTHETIC") for s,a in sorted(CANON)]
    report,segments=inspect(rows,"fr.chiadmi")
    assert report["complete"] and report["distinct_keys"]==6236
    dup=rows+[dict(rows[13],body="SYNTHETIC HEADING")]
    bad,_=inspect(dup,"fr.chiadmi")
    assert not bad["complete"] and bad["duplicate_or_overlapping_keys"]=={"2:7":[13,6236]}
    assert inspect(dup,"fr.chiadmi",[6236])[0]["complete"]
    assert not inspect(rows[1:],"fr.chiadmi")[0]["complete"]
    assert not inspect(rows+[dict(surah=115,first_ayah=1,last_ayah=1,body="SYNTHETIC")],"fr.chiadmi")[0]["complete"]
    grouped=[dict(rows[0],last_ayah=2)]+rows[2:]
    assert inspect(grouped,"fr.chiadmi")[0]["complete"]
    assert not inspect([dict(sourate=1,verset=1,translation={"fr":"SYNTHETIC"})],"fr.chiadmi")[0]["complete"]
    with tempfile.TemporaryDirectory() as temp:
        p=pathlib.Path(temp)/"test.sqlite"
        input_path=pathlib.Path(temp)/"input.json"
        input_path.write_text(json.dumps(rows),encoding="utf-8")
        snapshot=input_path.read_bytes()
        snapshot_hash=hashlib.sha256(snapshot).hexdigest()
        input_path.write_text("[]",encoding="utf-8")
        assert hashlib.sha256(snapshot).hexdigest()==snapshot_hash
        assert inspect(read_rows(snapshot,".json","fr.chiadmi"),"fr.chiadmi")[0]["complete"]
        assert not inspect(read_rows(input_path.read_bytes(),".json","fr.chiadmi"),"fr.chiadmi")[0]["complete"]
        review=dict(source_sha256="a"*64,source_id="fr.chiadmi",status="approved")
        review.update({k:"SYNTHETIC" for k in ("editor","edition","source_url","retrieval_date","provenance","rights_evidence")})
        output_hash=build(p,"fr.chiadmi","a"*64,segments,review,report)
        assert output_hash==sha(p) and len(output_hash)==64
        with sqlite3.connect(p) as db:
            assert db.execute("SELECT count(*) FROM segments").fetchone()==(6236,)
            assert db.execute("SELECT value FROM manifest WHERE key='source_id'").fetchone()==("fr.chiadmi",)
        try:
            build(p,"fr.chiadmi","a"*64,segments,review,report)
        except FileExistsError:
            assert sha(p)==output_hash
        else:
            raise AssertionError("existing pack overwritten")
        fr_electronic = pathlib.Path(temp)/"fr2013.sqlite"
        build(fr_electronic,"fr.chiadmi","a"*64,segments,
              dict(review,edition_id=CHIADMI_ELECTRONIC_EDITION),report)
        with sqlite3.connect(fr_electronic) as db:
            assert db.execute("SELECT value FROM manifest WHERE key='edition_id'").fetchone()==(CHIADMI_ELECTRONIC_EDITION,)
        wo_review = dict(review,source_id="wo.loo_ngaabu",edition_id=WOLOF_CONSOLIDATED_EDITION)
        wo_report,wo_segments = inspect(rows,"wo.loo_ngaabu")
        target = pathlib.Path(temp)/"wo.sqlite"
        try:
            build(target,"wo.loo_ngaabu","a"*64,wo_segments,wo_review,wo_report)
        except ValueError:
            assert not target.exists()
        else:
            raise AssertionError("missing consolidation provenance accepted")
        wo_review.update({k:"b"*64 for k in CONSOLIDATION_HASHES})
        build(target,"wo.loo_ngaabu","a"*64,wo_segments,wo_review,wo_report)
        with sqlite3.connect(target) as db:
            meta=dict(db.execute("SELECT key,value FROM manifest"))
            assert meta["edition_id"]==WOLOF_CONSOLIDATED_EDITION
            assert all(meta[k]=="b"*64 for k in CONSOLIDATION_HASHES)
    print("PASS: synthetic coverage, overlap, missing keys, bounds, grouped segments, source identity, SQLite, immutable input snapshot, atomic no-overwrite and consolidation provenance guards")

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--self-test",action="store_true")
    p.add_argument("--source",choices=SOURCES)
    p.add_argument("--input",type=pathlib.Path)
    p.add_argument("--review",type=pathlib.Path)
    p.add_argument("--output",type=pathlib.Path)
    args=p.parse_args()
    if args.self_test:
        self_test()
        return
    if not args.source or not args.input:
        p.error("--source and --input required")
    raw=args.input.read_bytes()
    digest=hashlib.sha256(raw).hexdigest()
    review=json.loads(args.review.read_text(encoding="utf-8")) if args.review else {}
    if args.review and (review.get("source_sha256")!=digest or review.get("source_id")!=args.source):
        p.error("review must match exact input hash and source")
    excluded=review.get("excluded_rows",[])
    if not isinstance(excluded,list) or any(type(i) is not int for i in excluded) or len(set(excluded))!=len(excluded):
        p.error("excluded_rows must be unique integer indices")
    reasons=review.get("exclusion_reasons",{})
    if excluded and (not isinstance(reasons,dict) or any(not valid_text(reasons.get(str(i)),4096) for i in excluded)):
        p.error("every excluded row requires an explicit reviewed reason")
    if review.get("edition_id") == WOLOF_CONSOLIDATED_EDITION and args.input.suffix.lower() != ".json":
        p.error("consolidated Wolof edition requires reviewed explicit JSON segments, not raw Parquet")
    report,segments=inspect(read_rows(raw,args.input.suffix,args.source),args.source,excluded)
    report.update(source_id=args.source,source_sha256=digest)
    print(json.dumps(report,ensure_ascii=False,indent=2))
    if args.output:
        if not args.review:
            p.error("building requires a reviewed manifest")
        print("PACK SHA256:",build(args.output,args.source,digest,segments,review,report))
    elif not report["complete"]:
        raise SystemExit(2)

if __name__=="__main__":
    main()
