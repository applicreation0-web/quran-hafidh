#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${1:?Provide absolute staging directory}"
target="$1"
npm install --ignore-scripts
python3 prepare-assets.py
npm run build
mkdir -p "$target/voice"
cp -a dist/. "$target/voice/"
printf 'HAAFIDH_VOICE_ASSETS=%s\n' "$target"
