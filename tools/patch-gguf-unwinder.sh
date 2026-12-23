#!/usr/bin/env bash
# Rebuild libtmunwd.so and patch app/libs/gguf_lib-release.aar so libgguf_lib.so
# binds its _Unwind_* imports to the NDK's libunwind instead of libpdfium.so's
# leaked copy (SIGBUS in __gxx_personality_v0 whenever llama.cpp threw a C++
# exception). See tools/gguf-unwinder/tmunwd.c for the full story.
#
# usage: tools/patch-gguf-unwinder.sh ORIGINAL.aar
#   ORIGINAL.aar is the unpatched ToolNeuron gguf_lib AAR, for example:
#   git show 343d512:app/libs/gguf_lib-release.aar > /tmp/gguf_lib-original.aar
# Checked by GgufUnwinderLinkageTest.
set -euo pipefail
cd "$(dirname "$0")/.."

original=${1:?usage: tools/patch-gguf-unwinder.sh ORIGINAL.aar}
ndk_version=$(sed -n 's/.*ndkVersion = "\(.*\)".*/\1/p' app/build.gradle.kts)
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties)}
ndk="$sdk/ndk/$ndk_version"
prebuilt=$(echo "$ndk"/toolchains/llvm/prebuilt/*)
clang="$prebuilt/bin/clang"
clang_lib=$(echo "$prebuilt"/lib/clang/*/lib/linux)
api=29  # app minSdk

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
unzip -q "$original" 'jni/*' -d "$work/aar"

shims=()
for abi in arm64-v8a x86_64; do
  case $abi in
    arm64-v8a) triple=aarch64-linux-android; arch=aarch64 ;;
    x86_64) triple=x86_64-linux-android; arch=x86_64 ;;
  esac
  out="$work/$abi/libtmunwd.so"
  mkdir -p "$work/$abi/objs"
  # The NDK builds libunwind.a with hidden visibility so it never leaks out of
  # the libraries it is linked into. Here leaking the _Unwind_* API is the whole
  # point, so make those symbols protected: exported, and the shim's own calls
  # still bind to its own copy.
  (cd "$work/$abi/objs" && "$prebuilt/bin/llvm-ar" x "$clang_lib/$arch/libunwind.a")
  "$prebuilt/bin/llvm-nm" --defined-only --extern-only "$clang_lib/$arch/libunwind.a" 2>/dev/null \
    | awk '$3 ~ /^_Unwind_/ {print $3}' | sort -u > "$work/$abi/api.txt"
  for obj in "$work/$abi"/objs/*.o; do
    "$prebuilt/bin/llvm-objcopy" --set-symbols-visibility="$work/$abi/api.txt"=protected "$obj"
  done
  "$prebuilt/bin/llvm-ar" rcsD "$work/$abi/libunwind_exported.a" "$work/$abi"/objs/*.o
  "$clang" --target="$triple$api" -shared -fPIC -O2 -nostdlib++ \
    -o "$out" tools/gguf-unwinder/tmunwd.c \
    -Wl,--whole-archive "$work/$abi/libunwind_exported.a" -Wl,--no-whole-archive \
    -Wl,--version-script=tools/gguf-unwinder/tmunwd.map \
    -Wl,-soname,libtmunwd.so \
    -Wl,-z,max-page-size=16384 -Wl,-z,now -Wl,--build-id=sha1 \
    -Wl,--no-as-needed -L"$work/aar/jni/$abi" -lpdfium -ldl
  "$prebuilt/bin/llvm-strip" --strip-unneeded "$out"
  shims+=("$abi=$out")
done

python3 -I tools/gguf-unwinder/patch_aar.py "$original" "$work/gguf_lib-release.aar" "${shims[@]}"
mv -f "$work/gguf_lib-release.aar" app/libs/gguf_lib-release.aar
echo "Patched app/libs/gguf_lib-release.aar"
