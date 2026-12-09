# libmpv native build

Dalbit builds libmpv and its dependencies for `arm64-v8a` with the
[mpv-android](https://github.com/mpv-android/mpv-android) build scripts pinned to
a fixed commit. The shared libraries are copied to
`.native-build/runtime-libs/arm64-v8a/` and packaged into the APK as
`lib/arm64-v8a/*.so`.

## Pinned versions

- Build scripts: mpv-android commit `3018d47277d5b3ca02acdd96466f261c1d23ee08`
  (reference release `2026-04-25 Build`)
- NDK: `29.0.14206865` (NDK r29); ABI: `arm64-v8a`
- Dependency commits, checked out by `native/build-libmpv.sh` after
  `download-deps.sh`:
  - dav1d `c0f2fe3`
  - FFmpeg `fc4960b`
  - libass `fadc390`
  - libplacebo `8222476`
  - mpv `9ce79bc`
- Remaining versions follow mpv-android `buildscripts/include/depinfo.sh`:
  Lua 5.2.4, libunibreak 7.0, HarfBuzz 14.2.0, FriBidi 1.0.16, FreeType 2.14.3,
  Mbed TLS 3.6.6, libxml2 2.15.3, Fontconfig 2.17.1.

## Checkout

The vendor checkout and the build output are ignored by Git: they are a pinned
build reference, not code bundled into Dalbit.

```sh
git clone https://github.com/mpv-android/mpv-android native/vendor/mpv-android
git -C native/vendor/mpv-android checkout 3018d47277d5b3ca02acdd96466f261c1d23ee08
```

The build script refuses to run when the checkout is missing or not at that
commit, or when the pinned NDK is not installed.

## Host requirements

macOS with Homebrew: `bash` (4 or newer), `coreutils` (`ginstall`), `gnu-sed`
(`gsed`), `wget`, `meson`, `ninja`, `pkg-config`, and `libtool`. The script puts
their Homebrew paths first in `PATH`.

## Build

```sh
./native/build-libmpv.sh prepare   # download dependencies and check out the pins
./native/build-libmpv.sh build     # build mpv and copy the shared libraries
./gradlew :app:assembleDebug
```

`build` runs `buildscripts/buildall.sh --arch arm64 mpv`, copies
`prefix/arm64/lib/*.so` into the runtime library directory, and adds
`libc++_shared.so` from NDK r29.

## Build boundary

Native dependencies and build output live in the ignored `.native-build/`
directory. Set `DALBIT_NATIVE_BUILD_ROOT` for the native script and
`-PdalbitNativeBuildRoot` for Gradle to use another existing build directory.
Gradle caches retain their managed internal location.
The build script checks out every dependency to the exact revision recorded for
the selected reference build before compiling.

## Licensing

Dalbit's corresponding source is published at
<https://github.com/gord1128/dalbit-player>. The reference project is MIT licensed,
but its build output combines libmpv and multiple third-party components. Before
any Dalbit distribution, inventory the exact licenses for every built dependency
and include all required notices — see [`../NOTICE.md`](../NOTICE.md).
