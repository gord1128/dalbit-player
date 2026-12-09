#!/usr/bin/env bash
set -euo pipefail

readonly project_root="$(cd "$(dirname "$0")/.." && pwd)"
readonly vendor_root="$project_root/native/vendor/mpv-android"
readonly build_root="${DALBIT_NATIVE_BUILD_ROOT:-$project_root/.native-build}"
readonly source_root="$build_root/mpv-android"
readonly runtime_lib_root="$build_root/runtime-libs/arm64-v8a"
readonly sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-${HOME}/Library/Android/sdk}}"
readonly ndk_version="29.0.14206865"
readonly reference_revision="3018d47277d5b3ca02acdd96466f261c1d23ee08"

require_command() {
    command -v "$1" >/dev/null || {
        echo "Missing required command: $1" >&2
        exit 1
    }
}

for command_name in git ginstall gsed wget meson ninja pkg-config; do
    require_command "$command_name"
done

[[ -d "$vendor_root/.git" ]] || { echo "Missing pinned vendor checkout" >&2; exit 1; }
[[ "$(git -C "$vendor_root" rev-parse HEAD)" == "$reference_revision" ]] || {
    echo "Vendor checkout is not pinned to $reference_revision" >&2
    exit 1
}
[[ -f "$sdk_root/ndk/$ndk_version/source.properties" ]] || {
    echo "Missing Android NDK $ndk_version" >&2
    exit 1
}

export PATH="/opt/homebrew/opt/libtool/libexec/gnubin:/opt/homebrew/opt/coreutils/libexec/gnubin:/opt/homebrew/bin:$PATH"
mkdir -p "$build_root"
if [[ ! -d "$source_root" ]]; then
    /usr/bin/ditto "$vendor_root" "$source_root"
fi

cd "$source_root/buildscripts"
mkdir -p sdk
[[ -e sdk/android-sdk-mac ]] || ln -s "$sdk_root" sdk/android-sdk-mac
[[ -e sdk/android-ndk-r29 ]] || ln -s "$sdk_root/ndk/$ndk_version" sdk/android-ndk-r29

./include/download-deps.sh

git -C deps/dav1d checkout --detach c0f2fe3
git -C deps/ffmpeg checkout --detach fc4960b
git -C deps/libass checkout --detach fadc390
git -C deps/libplacebo checkout --detach 8222476
git -C deps/libplacebo submodule update --init --recursive
git -C deps/mpv checkout --detach 9ce79bc

case "${1:-build}" in
    prepare)
        echo "Pinned sources prepared in $source_root"
        ;;
    build)
        /opt/homebrew/bin/bash ./buildall.sh --arch arm64 mpv
        mkdir -p "$runtime_lib_root"
        find "$source_root/buildscripts/prefix/arm64/lib" -maxdepth 1 -type f -name '*.so' -exec /usr/bin/ditto {} "$runtime_lib_root" \;
        /usr/bin/ditto \
            "$sdk_root/ndk/$ndk_version/toolchains/llvm/prebuilt/darwin-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" \
            "$runtime_lib_root/libc++_shared.so"
        ;;
    *)
        echo "Usage: $0 [prepare|build]" >&2
        exit 2
        ;;
esac
