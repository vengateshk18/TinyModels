#!/usr/bin/env bash
# Build an experimental Android GPU APK and its smoke-test APK, not a release.
# The standard Gradle build remains CPU-only. No installation on a device.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
ndk="$sdk/ndk/28.2.13676358"
cmake_bin="$sdk/cmake/3.31.6/bin"
export PATH="$cmake_bin:$PATH"

deps="${TINY_VULKAN_DEPS_DIR:-${TMPDIR:-/tmp}/tinymodels-image-vulkan-deps}"
mkdir -p "$deps"
# Pin and check Khronos source revisions before using them as headers.
prepare_repo() {
    local directory="$1" remote="$2" tag="$3" revision="$4"
    if [[ ! -d "$directory/.git" ]]; then
        git clone --depth 1 --branch "$tag" "$remote" "$directory"
    fi
    if [[ "$(git -C "$directory" rev-parse HEAD)" != "$revision" ]] ||
        [[ -n "$(git -C "$directory" status --porcelain --untracked-files=no)" ]]; then
        echo "Unexpected dependency checkout: $directory. Use a clean TINY_VULKAN_DEPS_DIR." >&2
        exit 1
    fi
}
prepare_repo "$deps/Vulkan-Headers" https://github.com/KhronosGroup/Vulkan-Headers.git v1.4.372 b32b336a4e540ca06c830c48deee337b6f5bca20
prepare_repo "$deps/SPIRV-Headers" https://github.com/KhronosGroup/SPIRV-Headers.git vulkan-sdk-1.4.370.0 fb1379425b16e58dcbdda7be0f8604a7f5cdce78
cmake -S "$deps/SPIRV-Headers" -B "$deps/spirv-build" -DCMAKE_INSTALL_PREFIX="$deps/spirv-install"
cmake --install "$deps/spirv-build" >/dev/null
case "$(uname -s)" in
    Darwin) host=darwin-x86_64 ;;
    Linux) host=linux-x86_64 ;;
    *) echo "Set TINY_VULKAN_GLSLC and use a supported Android SDK host." >&2; exit 1 ;;
esac
glslc="${TINY_VULKAN_GLSLC:-$ndk/shader-tools/$host/glslc}"
[[ -x "$glslc" ]] || { echo "Missing host glslc: $glslc" >&2; exit 1; }

cd "$root"
# Pass JVM/toolchain arguments as needed for the local Gradle installation.
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest \
    -PimageStudioVulkan=true \
    "-PimageVulkanHeaders=$deps/Vulkan-Headers/include" \
    "-PimageSpirvHeadersConfig=$deps/spirv-install/share/cmake/SPIRV-Headers" \
    "-PimageGlslc=$glslc" "$@"

echo "Experimental GPU APK built under app/build/outputs/apk/debug."
echo "Physical-device smoke is separate: opt in to ImageGenerationNativeTest with imageVulkanSmoke=true."
