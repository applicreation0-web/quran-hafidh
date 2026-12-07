#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${1:?Provide absolute staging directory}"
target="$1"
npm install --ignore-scripts
node --input-type=module <<'JS'
import fs from 'node:fs';
const packages=JSON.parse(fs.readFileSync('package-lock.json','utf8')).packages;
const expected={
  '@tilawa/core':'sha512-jPEiTIPPXfJFg+QI4g0jSvnLhziFUkxGQ0Xu/6WruPYK5BAW05DUEdkFgBtS0iaqXPSR+MyIm+/JVxkPNBhT5Q==',
  'onnxruntime-web':'sha512-q0y+JrrtukXSzsBWEMccVfqX25LRmosXHF+CaRJmg8pZClzcV7svNc4rKY3jL02Vb7QmRMDs1SigqR4CXAfKYQ=='
};
for(const [name,integrity] of Object.entries(expected))
  if(packages['node_modules/'+name]?.integrity!==integrity)throw new Error('Package integrity: '+name);
JS
python3 prepare-assets.py
npm run build
mkdir -p "$target/voice"
cp -a dist/. "$target/voice/"
printf 'HAAFIDH_VOICE_ASSETS=%s\n' "$target"
