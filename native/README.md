# libmpv integration spike

Dalbit's first native playback spike targets only `arm64-v8a`, the ABI of the
Galaxy Tab S8 test device. The vendor checkout is intentionally ignored: it is
a pinned build reference, not code bundled into Dalbit.

## Provenance

- Build reference: `https://github.com/mpv-android/mpv-android.git`
- Pinned source revision: `3018d47277d5b3ca02acdd96466f261c1d23ee08`
- Reference release: `2026-04-25 Build`
- NDK: `29.0.14206865` (NDK r29)
- ABI: `arm64-v8a`
- Renderer policy: leave the reference defaults intact for the first spike.

The reference project is MIT licensed, but its build output combines libmpv
and multiple third-party components. Before any Dalbit distribution, inventory
the exact licenses for every built dependency and include all required notices.

## Build boundary

Native dependencies and build output are stored in the ignored `.native-build/`
directory on the external development drive. Set `DALBIT_NATIVE_BUILD_ROOT` for
the native script and `-PdalbitNativeBuildRoot` for Gradle to use another existing
external build directory. Gradle caches retain their managed internal location. The build script must check out every dependency to the exact revision
recorded for the selected reference build before compiling.
