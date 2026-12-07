#!/usr/bin/env python3
"""Build-time only; no download or network permission at Android runtime."""
import concurrent.futures, hashlib, json, pathlib, subprocess, sys
project = pathlib.Path(__file__).resolve().parent
manifest = json.loads((project / 'pinned-assets.json').read_text())
root = project / 'public/tilawa/v2'
base = 'https://tilawa.dev/v2/'
def install(entry):
    target = root / entry['path']
    def valid(data):
        return len(data) == entry['bytes'] and hashlib.sha256(data).hexdigest() == entry['sha256']
    if target.exists() and valid(target.read_bytes()): return
    data = subprocess.check_output(['curl','-fsSL','--retry','2','--max-time','180',base+entry['path']])
    if not valid(data): raise ValueError('Integrity failure: '+entry['path'])
    target.parent.mkdir(parents=True,exist_ok=True)
    tmp = target.with_suffix(target.suffix+'.part')
    tmp.write_bytes(data)
    tmp.replace(target)
with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
    list(pool.map(install,manifest['files']))
(root / 'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
