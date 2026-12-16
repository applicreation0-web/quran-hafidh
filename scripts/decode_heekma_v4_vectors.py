"""Use actual frozen V4 log_probs, not simulated audio or expected text.

Standard greedy CTC collapse of the final head (argmax per frame, collapse
adjacent identical IDs, drop blank 0 and word bar 1). No threshold, no
forced alignment, no claim of equivalence to the SDK's online snapshots.
Only clean/planted official recordings with unmodified references.
"""
import base64
import json
import struct
import sys
from pathlib import Path

src=json.loads(Path(sys.argv[1]).read_text())
rows=src["cases"]
by_id={r["id"]:r for r in rows}
out=[]
seen=set()
for r in rows:
    if r.get("kind") not in ("clean","planted"):
        continue
    if r.get("mutation") or r.get("calibration_changes") or r.get("opt_in"):
        continue
    heads=r.get("heads")
    if heads is None and r.get("heads_from"):
        donor=by_id[r["heads_from"]]
        if donor["context"]!=r["context"] or donor.get("clip")!=r.get("clip"):
            continue
        heads=donor.get("heads")
    if not heads or "log_probs" not in heads:
        continue
    k=(r["context"],r["clip"],tuple(r["ayah"]))
    if k in seen:
        continue
    seen.add(k)
    h=heads["log_probs"]
    assert h["classes"]==38
    raw=base64.b64decode(h["float32le_base64"],validate=True)
    assert len(raw)==h["frames"]*38*4
    decoded=[]
    last=-1
    for frame in struct.iter_unpack("<38f",raw):
        winner=max(range(38),key=frame.__getitem__)
        if winner!=last and winner not in (0,1):
            decoded.append(winner)
        last=winner
    anchors=[]
    surah,ayah=r["ayah"]
    path=r["path"];word=r["path_word"]
    assert len(path)==len(word) and path
    for u,w in zip(path,word):
        assert u not in (0,1)
        if not anchors or anchors[-1]["word"]!=w+1:
            assert w==len(anchors)
            anchors.append({"surah":surah,"ayah":ayah,"word":w+1,"units":[]})
        anchors[-1]["units"].append(u)
    out.append({"name":r["id"],"origin":"published_acoustic_heads",
        "kind":r["kind"],"anchors":anchors,"snapshots":[],"final":decoded})
assert any(c["kind"]=="clean" for c in out), "No clean real vectors"
assert any(c["kind"]=="planted" for c in out), "No planted real vectors"
m=src["model"]
print("HAAFIDH_FROZEN_REAL_CASES",len(out), "clean",sum(c["kind"]=="clean" for c in out),
      "planted",sum(c["kind"]=="planted" for c in out))
Path(sys.argv[2]).write_text(json.dumps({"model":m["version"],"build":"frozen_vendor_vectors",
    "calibration":m["calibration_sha256"],"cases":out}))
