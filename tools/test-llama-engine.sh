#!/bin/bash
# Builds the llama.cpp text engine for this computer and runs its tests. Needs no phone and no model.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}/cmake/3.31.6/bin"
[ -d "$sdk" ] && PATH="$sdk:$PATH"
src="$root/llama-engine/src/main/cpp"
build="$root/llama-engine/build/host"
cmake -S "$src" -B "$build" -G Ninja -DCMAKE_BUILD_TYPE=Release -DTINYLLAMA_HOST_TESTS=ON > /dev/null
ninja -C "$build" engine_test
"$build/engine_test" "$src/llama.cpp"
