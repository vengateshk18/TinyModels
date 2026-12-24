#!/usr/bin/env bash
# Apache-2.0 Marqo/nsfw-image-detection-384, ONNX export at the pinned revision.
set -euo pipefail
cd "$(dirname "$0")/.."
dir=app/src/imageStudio/assets/image-safety
sha=7b81155313d894bba3a3b9bace059a6da2a0c509d10cea43fcb0b3c5a4edd26d
target="$dir/marqo-nsfw-384.onnx"
mkdir -p "$dir"
verify() { printf '%s  %s\n' "$sha" "$1" | shasum -a 256 -c -; }
if [ -f "$target" ] && verify "$target"; then exit 0; fi
file=$(mktemp "$dir/.marqo.XXXXXX")
trap 'rm -f "$file"' EXIT
curl --proto '=https' --proto-redir '=https' --fail --silent --show-error --location --max-time 180 \
  'https://huggingface.co/Marqo/nsfw-image-detection-384/resolve/b2d8f0c3abe6e05062288460ecf58e42ea690e84/onnx/model.onnx' -o "$file"
verify "$file"
mv -f "$file" "$target"
