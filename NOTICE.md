# NOTICE — 달빛 (Dalbit)

달빛은 GNU General Public License v3.0 이상(GPL-3.0-or-later)으로 배포됩니다. 전문은 [`LICENSE`](LICENSE)에 있습니다.
APK에 포함된 FFmpeg가 `--enable-gpl --enable-version3`으로 빌드되므로 앱 전체가 GPLv3 조건을 따릅니다.

## 대응 소스 (Corresponding Source)

- 앱 소스: <https://github.com/gord1128/dalbit-player> — 배포한 APK와 같은 커밋(릴리스 태그)을 기준으로 합니다.
- 네이티브 라이브러리는 `native/build-libmpv.sh`로 다시 만들 수 있습니다. 이 스크립트는 [mpv-android](https://github.com/mpv-android/mpv-android) 빌드 스크립트 커밋 `3018d47277d5b3ca02acdd96466f261c1d23ee08`을 `native/vendor/mpv-android`에 두고, 그 `download-deps.sh`가 받는 의존성 중 아래를 고정 커밋으로 체크아웃합니다.
  - dav1d `c0f2fe3`, FFmpeg `fc4960b`, libass `fadc390`, libplacebo `8222476`, mpv `9ce79bc`
  - 나머지 버전은 mpv-android `buildscripts/include/depinfo.sh`를 따릅니다: lua 5.2.4, libunibreak 7.0, HarfBuzz 14.2.0, FriBidi 1.0.16, FreeType 2.14.3, Mbed TLS 3.6.6, libxml2 2.15.3, Fontconfig 2.17.1.
  - Android NDK `29.0.14206865`(r29), arm64-v8a.
- 자세한 빌드 절차는 [`native/README.md`](native/README.md)를 보세요.

앱 안에서는 **설정 → 정보 → 오픈소스 라이선스**에서 같은 목록과 원문을 볼 수 있습니다. 원문 파일은 `app/src/main/assets/licenses/`에 있습니다.

## 네이티브 라이브러리 (APK의 `lib/arm64-v8a/*.so`)

| 구성 요소 | 버전 | 라이선스 | 출처 | 원문 |
|---|---|---|---|---|
| FFmpeg | 8.0 (fc4960b) | GPL-3.0-or-later (built with --enable-gpl --enable-version3) | <https://ffmpeg.org> | `ffmpeg-license.txt`, `dalbit-gpl3.txt`, `lgpl-2.1.txt` |
| mpv (libmpv) | 0.41.0 (9ce79bc) | GPL-2.0-or-later (built with the GPL feature set) | <https://mpv.io> | `mpv-copyright.txt`, `gpl-2.0.txt`, `lgpl-2.1.txt` |
| mpv-android buildscripts | 3018d47 | MIT | <https://github.com/mpv-android/mpv-android> | `mpv-android.txt` |
| libass | 0.17.4 (fadc390) | ISC | <https://github.com/libass/libass> | `libass.txt` |
| libplacebo | 7.362.0 (8222476) | LGPL-2.1-or-later | <https://code.videolan.org/videolan/libplacebo> | `libplacebo.txt` |
| dav1d | 1.5.3 (c0f2fe3) | BSD-2-Clause | <https://code.videolan.org/videolan/dav1d> | `dav1d.txt` |
| FreeType | 2.14.3 | FTL (FreeType License) | <https://freetype.org> | `freetype-license.txt`, `freetype-ftl.txt` |
| HarfBuzz | 14.2.0 | MIT (Old MIT) | <https://harfbuzz.github.io> | `harfbuzz.txt` |
| GNU FriBidi | 1.0.16 | LGPL-2.1-or-later | <https://github.com/fribidi/fribidi> | `fribidi.txt` |
| Fontconfig | 2.17.1 | MIT-style (HPND) | <https://www.freedesktop.org/wiki/Software/fontconfig/> | `fontconfig.txt` |
| libxml2 | 2.15.3 | MIT | <https://gitlab.gnome.org/GNOME/libxml2> | `libxml2.txt` |
| libunibreak | 7.0 | zlib | <https://github.com/adah1972/libunibreak> | `unibreak.txt` |
| Mbed TLS | 3.6.6 | Apache-2.0 OR GPL-2.0-or-later (used under Apache-2.0) | <https://www.trustedfirmware.org/projects/mbed-tls/> | `mbedtls.txt`, `apache-2.0.txt` |
| Lua | 5.2.4 | MIT | <https://www.lua.org> | `lua.txt` |
| LLVM libc++ (libc++_shared, NDK r29) | NDK 29.0.14206865 | Apache-2.0 WITH LLVM-exception | <https://libcxx.llvm.org> | `libcxx.txt` |

## Android / JVM 런타임 의존성

| 구성 요소 | 버전 | 라이선스 | 출처 | 원문 |
|---|---|---|---|---|
| AndroidX, Jetpack Compose, Material 3 | Compose BOM 2026.08.00 | Apache-2.0 | <https://developer.android.com/jetpack/androidx> | `apache-2.0.txt` |
| Kotlin standard library, kotlinx.coroutines | - | Apache-2.0 | <https://kotlinlang.org> | `apache-2.0.txt` |
| SMBJ | 0.13.0 | Apache-2.0 | <https://github.com/hierynomus/smbj> | `apache-2.0.txt` |
| ASN.1 One | 0.6.0 | Apache-2.0 | <https://github.com/hierynomus/asn-one> | `apache-2.0.txt` |
| OkHttp | 4.12.0 | Apache-2.0 | <https://square.github.io/okhttp/> | `apache-2.0.txt` |
| Okio | 3.6.0 | Apache-2.0 | <https://square.github.io/okio/> | `apache-2.0.txt` |
| MBassador | 1.3.0 | MIT | <https://github.com/bennidi/mbassador> | `mbassador.txt` |
| Bouncy Castle (bcprov-jdk18on) | 1.75 | Bouncy Castle License (MIT) | <https://www.bouncycastle.org> | `bouncycastle.txt` |
| SLF4J API | 2.0.9 | MIT | <https://www.slf4j.org> | `slf4j.txt` |

## 번들 셰이더와 아이콘 (`assets/shaders/`, `res/drawable/ic_*.xml`)

| 구성 요소 | 버전 | 라이선스 | 출처 | 원문 |
|---|---|---|---|---|
| AMD FidelityFX Super Resolution 1.0 (GLSL port) | - | MIT | <https://github.com/GPUOpen-Effects/FidelityFX-FSR> | `fsr.txt` |
| Anime4K | - | MIT (some files Unlicense) | <https://github.com/bloc97/Anime4K> | `anime4k.txt`, `anime4k-unlicense.txt` |
| ArtCNN | - | MIT | <https://github.com/Artoriuz/ArtCNN> | `artcnn.txt` |
| Snapdragon Game Super Resolution | - | BSD-3-Clause | <https://github.com/SnapdragonStudios/snapdragon-gsr> | `sgsr.txt` |
| Material Symbols (icons) | - | Apache-2.0 | <https://github.com/google/material-design-icons> | `apache-2.0.txt` |

## 테스트 자료

`app/src/androidTest/assets/seek-recreation-30s.mp4`는 이 저장소에서 직접 만든 합성 영상(남색 단색 320×180, 24fps, 30초, 소리 없음)이며 계측 테스트에만 쓰고 APK에는 들어가지 않습니다. 같은 형식의 영상은 다음 명령으로 만들 수 있습니다.

```sh
ffmpeg -f lavfi -i color=c=navy:s=320x180:r=24:d=30 -c:v libx264 -profile:v high -pix_fmt yuv420p seek-recreation-30s.mp4
```
