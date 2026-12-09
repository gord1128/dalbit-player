# 달빛 (Dalbit)

태블릿에서 애니메이션을 보기 위해 만든 Android 영상 플레이어입니다. 재생 엔진은 [mpv](https://mpv.io)(libmpv)이며, 로컬 파일과 네트워크 폴더(SMB 공유, WebDAV)를 재생하고 SMI/ASS 자막을 지원합니다. 자체 서명 HTTPS 인증서를 쓰는 WebDAV 서버는 처음 연결할 때 인증서 지문을 확인하고 고정합니다.

- 상태: 0.1.0, 개발 중
- 지원: Android 12 이상(minSdk 31), arm64-v8a

## 빌드

필요한 것: JDK 21, Android SDK, Android NDK `29.0.14206865`, macOS + Homebrew bash.

네이티브 라이브러리(libmpv와 의존성)를 먼저 빌드한 뒤 앱을 빌드합니다. 네이티브 빌드에는 `native/vendor/mpv-android`가 핀 커밋으로 체크아웃되어 있어야 합니다. 고정 버전과 준비 절차는 [`native/README.md`](native/README.md)에 있습니다.

```sh
git clone https://github.com/mpv-android/mpv-android native/vendor/mpv-android
git -C native/vendor/mpv-android checkout 3018d47277d5b3ca02acdd96466f261c1d23ee08
./native/build-libmpv.sh build
./gradlew :app:assembleDebug
```

릴리스 서명은 저장소 루트의 `keystore.properties`(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`)로 설정합니다. 이 파일과 키스토어는 Git에 올리지 마세요.

## 라이선스

달빛은 GNU General Public License v3.0 이상(GPL-3.0-or-later)으로 배포됩니다. 소스 코드는 <https://github.com/gord1128/dalbit-player>에 있습니다. 전문은 [`LICENSE`](LICENSE), 포함된 구성 요소와 대응 소스 안내는 [`NOTICE.md`](NOTICE.md)에 있습니다. 앱 안에서는 **설정 → 정보 → 오픈소스 라이선스** 화면에서 같은 목록과 원문을 볼 수 있습니다.

`docs/`는 개발 기록이며 사용자 문서가 아닙니다.
