---
version: alpha
name: "달빛 (Dalbit)"
description: "Pure Cinema Darkroom & Daylight Liquid Glass — 라이브러리·설정에서 시스템/다크/라이트를 지원하며 영상 재생 화면은 어둡게 유지하는 태블릿 미디어 플레이어"
colors:
  primary: "#8EA0E6"
  on-primary: "#0C0C0E"
  primary-container: "#222845"
  on-primary-container: "#E4E8FA"
  primary-action: "#4B60C7"
  on-primary-action: "#F4F5FA"
  video-progress: "#EFE3C8"
  segmented-track: "#101014"
  tertiary: "#EFE3C8"
  background: "#0C0C0E"
  on-background: "#F4F4F6"
  surface-lowest: "#08080A"
  surface-sidebar: "#131316"
  surface-elevated: "#1A1A1E"
  surface-high: "#222227"
  surface-highest: "#2C2C32"
  on-surface-variant: "#A8A8B2"
  text-tertiary: "#8E8E98"
  list-divider: "#1D1D22"
  outline-variant: "#242429"
  inverse-surface: "#F2F2F4"
  inverse-on-surface: "#0C0C0E"
  error: "#FFB4AB"
  on-error: "#690005"
  glass-capsule: "rgba(21, 21, 24, 0.85)"
  glass-fill: "rgba(255, 255, 255, 0.14)"
  glass-fill-subtle: "rgba(255, 255, 255, 0.10)"
  glass-fill-active: "rgba(142, 160, 230, 0.12)"
  on-glass-primary: "#FFFFFF"
  on-glass-secondary: "#C9C9CE"
typography:
  headline-medium:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "28px"
    fontWeight: 600
    lineHeight: "36px"
    letterSpacing: "-0.3px"
  title-large:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "20px"
    fontWeight: 600
    lineHeight: "26px"
    letterSpacing: "-0.2px"
  title-medium:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "16px"
    fontWeight: 600
    lineHeight: "22px"
    letterSpacing: "-0.15px"
  title-small:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "14px"
    fontWeight: 600
    lineHeight: "20px"
    letterSpacing: "0px"
  body-large:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "15px"
    fontWeight: 400
    lineHeight: "22px"
    letterSpacing: "0px"
  body-medium:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: "20px"
    letterSpacing: "0px"
  body-small:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "12px"
    fontWeight: 400
    lineHeight: "18px"
    letterSpacing: "0px"
  label-large:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "14px"
    fontWeight: 500
    lineHeight: "20px"
    letterSpacing: "0px"
  label-medium:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "12px"
    fontWeight: 500
    lineHeight: "16px"
    letterSpacing: "0.1px"
  label-small:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "12px"
    fontWeight: 500
    lineHeight: "16px"
    letterSpacing: "0.2px"
  timecode:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "12px"
    fontWeight: 500
    lineHeight: "16px"
    letterSpacing: "0.2px"
    fontFeature: '"tnum"'
rounded:
  xs: "6px"
  sm: "8px"
  md: "10px"
  lg: "14px"
  xl: "18px"
  pill: "10px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "28px"
  pane-h: "40px"
components:
  button-primary:
    backgroundColor: "{colors.primary-action}"
    textColor: "{colors.on-primary-action}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    padding: "0 20px"
    height: "48px"
  button-secondary:
    backgroundColor: "{colors.glass-fill}"
    textColor: "{colors.on-glass-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    padding: "0 20px"
    height: "48px"
  button-danger:
    backgroundColor: "{colors.error}"
    textColor: "{colors.on-error}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    padding: "0 20px"
    height: "48px"
  button-overlay:
    backgroundColor: "{colors.glass-capsule}"
    textColor: "{colors.on-glass-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    padding: "0 18px"
    height: "48px"
  button-icon:
    backgroundColor: "{colors.background}"
    textColor: "{colors.on-background}"
    rounded: "{rounded.pill}"
    size: "48px"
  segmented-item-active:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    typography: "{typography.label-large}"
    rounded: "{rounded.sm}"
    height: "40px"
  drawer-item-active:
    backgroundColor: "rgba(255, 255, 255, 0.09)"
    textColor: "{colors.on-background}"
    typography: "{typography.label-large}"
    rounded: "{rounded.sm}"
    height: "48px"
  control-capsule:
    backgroundColor: "{colors.glass-capsule}"
    textColor: "{colors.on-glass-secondary}"
    rounded: "{rounded.lg}"
    width: "600px"
  inspector-drawer:
    backgroundColor: "{colors.surface-sidebar}"
    textColor: "{colors.on-surface-variant}"
    rounded: "{rounded.xs}"
    width: "380px"
  grouped-section:
    backgroundColor: "{colors.surface-elevated}"
    textColor: "{colors.on-surface-variant}"
    rounded: "{rounded.md}"
    padding: "16px"
  dialog-surface:
    backgroundColor: "{colors.surface-sidebar}"
    textColor: "{colors.on-background}"
    rounded: "{rounded.lg}"
    padding: "24px"
  list-row:
    backgroundColor: "{colors.surface-lowest}"
    textColor: "{colors.text-tertiary}"
    typography: "{typography.body-medium}"
    padding: "16px"
  surface-tint:
    backgroundColor: "{colors.surface-high}"
    textColor: "{colors.outline-variant}"
  surface-border:
    backgroundColor: "{colors.surface-highest}"
    textColor: "{colors.list-divider}"
  glass-subtle:
    backgroundColor: "{colors.glass-fill-subtle}"
    textColor: "{colors.glass-fill-active}"
---

# Design System: 달빛 (Dalbit)

## Overview

**Creative North Star: "Pure Cinema Darkroom + Liquid Glass"**

달빛은 밤에 불을 끈 방에서 Android 태블릿으로 영상과 애니메이션을 볼 때 크롬이 시야를 빼앗지 않도록 설계한 무채색 다크룸 + 실제 GPU Liquid Glass(`io.github.kyant0:backdrop`) 디자인 시스템이다. 바탕·사이드바·카드는 무채색으로 두고, 색은 브랜드 로고 "Phase Drift"의 두 축만 쓴다: 누르고 고르는 조작은 **Phase Indigo**, 영상을 어디까지 봤는지는 **Moonlight Ivory**.

macOS Finder와 IINA의 촘촘한 구조 위에 라이브러리 사이드바·필터·세그먼트는 뒤쪽 앰비언트 아트워크를 실제로 굴절·블러 처리하는 Liquid Glass 레이어로 띄우고, 영상 재생 화면 위에서는 `SurfaceView` 제약에 맞춘 반투명 단색 캡슐로 대비를 확보한다.

**Key Characteristics:**
- 순수 무채색 뉴트럴 스케일(`#0C0C0E` → `#131316` → `#1A1A1E`)과 GPU Liquid Glass 굴절만으로 깊이를 만들고 드롭 섀도우나 가짜 3D 베벨을 쓰지 않는다.
- 인디고(`primary` `#8EA0E6`, `primary-action` `#4B60C7`)는 스위치·세그먼트 선택·사이드바 선택·체크·텍스트 액션·주 버튼에, 아이보리(`video-progress` `#EFE3C8`)는 영상·썸네일 위 진행 표시와 CC 활성 점에만 쓴다.
- 주 버튼은 순백 대신 중간 밝기의 인디고 알약(`#4B60C7` 위 `#F4F5FA`)을 써서 밤에 눈부시지 않으면서 브랜드를 드러낸다.
- 라이브러리 계층에서는 `rememberLayerBackdrop`으로 앰비언트 레이어만 캡처해 재귀 없이 `drawBackdrop` 블러·굴절을 적용하고, mpv `SurfaceView` 위에는 반투명 단색 조작 판을 쓴다.

## Colors

전체 UI 크롬은 채도 없는 중립 회색 스케일을 따르며, 브랜드 두 축(인디고·아이보리)과 오류 확인용 연분홍 톤만 예외로 둔다. 런처 아이콘 "Phase Drift"(인디고 `#4258C2` → `#6B80DC` → `#8EA0E6` → 아이보리 `#EFE2C0`)에서 그대로 가져왔다.

### Primary
- **Phase Indigo** (`primary`, 다크 `#8EA0E6` / 라이트 `#4258C2`): 선택된 드로어 항목 아이콘·글자, 체크 표시, 텍스트 액션(비우기·확인), 진행 중 시간 표시, 포커스 링. 모든 표면 위 대비 `>= 4.5:1`.
- **Phase Indigo Action** (`primary-action` / `on-primary-action`, 다크 `#4B60C7`·`#F4F5FA` / 라이트 `#4258C2`·`#FFFFFF`): 주 버튼 채움과 스위치 켬 트랙·썸.
- **Indigo Container** (`primary-container` / `on-primary-container`, 다크 `#222845`·`#E4E8FA` / 라이트 `#E8ECFA`·`#1D2A6B`): 세그먼트 선택 칩, 서랍 현재 행.
- **Moonlight Ivory** (`video-progress`, 두 테마 `#EFE3C8`): 영상 스크러버 진행 구간, 홈·카드·배너 진행 바, CC 활성 점. 흰 종이 위 글자나 넓은 면 채움에는 쓰지 않는다.
- **Segmented Track** (`segmented-track`, 다크 `#101014` / 라이트 `#E6E6EE`): 카드(`#1A1A1E`) 안에서 세그먼트 트랙이 보이도록 한 단계 깊은 홈.
- **테마 모드 (`AppThemeMode`):** 설정 → 화면 → 테마에서 **시스템(기본값) / 다크 / 라이트**를 선택할 수 있으며, 라이브러리·폴더 탐색·설정에만 적용되고 영상 재생 화면(`Loading` / `Ready` / `Ended`) 및 조작 판은 항상 다크로 고정된다.
- **Daylight Palette (라이트 모드):** 바탕 `#F4F4F7`, 사이드바 `#FAFAFC`(Liquid Glass 틴트), 카드 `#FFFFFF`, 트랙 `#E6E6EE`, 강조 `Brand Indigo` (`#4258C2`, 흰 배경 대비 `6.2:1`), 본문 `#141417`, 보조 텍스트 `#55555F`/`#666672`.

### Neutral
- **Theater Black** (`background`, `#0C0C0E`): 홈과 탐색 화면 전체의 기본 바탕색이다.
- **Sidecar Charcoal** (`surface-sidebar`, `#131316`): 고정/모달 드로어, 재생 설정 서랍, 대화 상자 표면색으로 바탕보다 한 단계 올려 영역을 나눈다.
- **Elevated Charcoal** (`surface-elevated`, `#1A1A1E`): 설정·재생 설정의 그룹 섹션(`GroupedSection`)과 세그먼트 트랙 배경이다.
- **Charcoal High / Highest** (`surface-high` `#222227`, `surface-highest` `#2C2C32`): 비활성 트랙, 강조된 표면 단계, 호버/눌림 보조 면에 쓴다.
- **Pure Abyss** (`surface-lowest`, `#08080A`): 가장 깊은 바탕(예: 썸네일 빈 프레임 배경)에 쓴다.
- **Soft Alabaster** (`on-background`) / **Muted Ash** (`on-surface-variant`) / **Subtle Pewter** (`text-tertiary`): 본문 제목(`#F4F4F6`), 부가 설명(`#A8A8B2`), 캡션·열 머리글(`#8E8E98`, `>= 4.5:1`) 3단계 위계다.
- **Hairline Divider** (`list-divider`, `outline-variant`): 목록 행 사이(`#1D1D22`)와 그룹 행 내부(`#242429`)를 나누는 1px 선이다.
- **Soft Fog** (`inverse-surface` / `inverse-on-surface`): 스낵바 등 반전 표면에만 쓴다. 주 버튼은 `primary-action`을 쓴다.
- **Alert Coral** (`error` / `on-error`): 삭제 확인 버튼과 인증서 경고·오류 메시지에만 제한한다.
- **Theater Translucent Chrome** (`glass-capsule`, `glass-fill`, `glass-fill-subtle`, `glass-fill-active`, `on-glass-primary`, `on-glass-secondary`): 재생 화면 위 조작 판, 건너뛰기 캡슐, 보조 알약 버튼, 영상 위 흰색 타임코드에 사용한다.

### Named Rules
**The Two-Axis Brand Rule.** 인디고는 사용자가 누르고·켜고·고르는 크롬(선택, 스위치, 주 버튼, 텍스트 액션, 포커스)에만, 아이보리는 시청 진행 표시에만 쓴다. 바탕·카드·사이드바에 남색 틴트를 깔지 않고, 재생 조작 판의 재생·탐색 버튼은 무채색으로 둔다. 영상 위에서 인디고를 쓰지 않는다(불투명 서랍 안은 예외).
**The No-Glare Rule.** 어두운 방에서 순백 면은 눈이 부시므로 주 버튼은 중간 밝기 인디고(`primary-action`)로 채우고, 순백(`on-glass-primary`)은 영상 위 얇은 글리프·고대비 오버레이 텍스트에만 사용한다.

## Typography

**Display Font:** Roboto (한글: Noto Sans KR, 시스템 기본)
**Body Font:** Roboto (한글: Noto Sans KR, 시스템 기본)
**Label/Mono Font:** Tabular Figures (`tnum`) 적용 Timecode

**Character:** 한국어와 영문·숫자 파일명이 섞여도 어색하지 않도록 제목은 자간을 살짝 조이고(`-0.15dp`~`-0.3dp`), 본문은 `0dp` 자간에 `1.35`~`1.5` 줄간격을 유지한다.

### Hierarchy
- **Headline Medium** (SemiBold, 28px, line-height 36px): 넓은 화면 본문 최상단 화면 제목("이어서 보기", "설정").
- **Title Large** (SemiBold, 20px, line-height 26px): 좁은 화면 상단 앱 바, 대화 상자·라이선스 제목.
- **Title Medium** (SemiBold, 16px, line-height 22px): 빈 상태 제목, 이어서 보기 대표 띠 제목, 드로어 앱 이름.
- **Title Small** (SemiBold, 14px, line-height 20px): 재생 설정 상단 헤더 등 밀도 높은 소제목.
- **Body Large** (Regular, 15px, line-height 22px): 폴더 탐색·라이선스 구성 요소 등 기본 목록 행 제목.
- **Body Medium** (Regular, 14px, line-height 20px): 그룹 행 라벨, 설명 본문, 인증서 상세 표.
- **Body Small** (Regular, 12px, line-height 18px): 파일 크기·자막 정보, 보조 설명, 2열 이어서 보기 부제, 라이선스 원문.
- **Label Large** (Medium, 14px, line-height 20px): 알약 버튼, 세그먼트, 드로어 항목 라벨.
- **Label Medium** (Medium, 12px, line-height 16px, tracking +0.1px): 그룹 섹션 머리글(`SectionHeader`).
- **Label Small / Timecode** (Medium, 12px, line-height 16px, tracking +0.2px): 재생 경과·남은 시간과 HUD 퍼센트(`fontFeatureSettings = "tnum"`).

### Named Rules
**The Tabular Timecode Rule.** 초 단위로 바뀌는 모든 재생 시간·남은 시간·스테퍼 수치는 고정폭 숫자(`tnum`)를 강제해 숫자 폭 변화로 레이아웃이 흔들리지 않게 한다.

## Layout

가로 태블릿(`840dp` 이상, M3 Expanded)을 기준으로 왼쪽 고정 내비게이션 드로어와 오른쪽 콘텐츠 영역으로 2단 분할하고, `840dp` 미만(세로 태블릿·분할 화면)에서는 모달 드로어와 상단 앱 바(현재 화면 제목 표시)로 접는다.

- **고정 드로어 너비:** `216dp` (`840dp` 이상에서 상시 표시되며 헤더 토글로 `60dp` 아이콘 레일로 축소 가능, 미만은 햄버거 메뉴로 여는 모달 드로어). 레일·조작 판 아이콘 사이 간격은 최소 `8dp`를 유지하고, `LocalReduceMotion`(`ANIMATOR_DURATION_SCALE == 0`) 시 전환과 서랍 모션을 즉시 전환한다.
- **콘텐츠 여백 & 글꼴 확대 대응:** 넓은 화면은 좌우 `40dp`, 상하 `28dp`; 좁은 화면(`600dp` 미만)은 좌우 `24dp`로 축소한다. 알약 버튼·세그먼트(`SegmentedChoice`, `SortSegmentedChoice`)·필터 칩은 고정 높이 대신 `heightIn(min = ...)`을 사용해 시스템 `font_scale 1.3+`에서도 라벨이 잘리지 않으며, 설정 세그먼트는 `fontScale >= 1.25f`에서 세로 적층한다.
- **이어서 보기 그리드:** 대표 최신 항목은 실제 썸네일이 있을 때만 `232dp` 시네마틱 스포트라이트(`LeadHero`)로 배치하고, 썸네일이 없을 때는 빈 상자 대신 Liquid Glass 한 줄 재개 바(`CompactResumeStrip`)를 쓴다. 나머지 목록은 `parseMediaDisplay`로 작품명·회차를 분리한 프레임리스 `16:9` 포스터 카드 그리드(`>=1060dp` 4열, `>=740dp` 3열, `>=460dp` 2열, 미만 1열, 가로 구분선 없음)로 표시하며 다 본 영상은 최근 정렬에서 하단 섹션으로 분리한다.
- **재생 조작 판 & 서랍 (`ControlCapsule`, `QuickInspectorDrawer`, `PlaylistChaptersDrawer`):** 조작 판은 `Floating`(중앙 최대 `600dp`)과 `BottomWide`(하단 고정 와이드 바) 두 가지 스타일을 지원한다. 오른쪽 회차·챕터 서랍과 재생 설정 서랍은 `600dp` 이상에서 `380dp` 우측 서랍, `600dp` 미만에서 `68%` 높이 하단 시트(상단 핸들 + 아래로 스와이프 닫기 지원)로 전환하며 조작 판과 동시에 열리지 않는다.
- **접근성 · 피드백:** 모든 클릭 가능 컴포넌트에 키보드 포커스 링(`dalbitFocusRing`)을 표시하고, `목록에서 빼기`·`고정 해제`·`캐시 비우기`·`로그 복사`는 M3 `Snackbar`(필요 시 `실행 취소` 제공)로 피드백한다.
- **최소 터치 영역:** 모든 아이콘 버튼, 알약 버튼, 목록 행, 드로어 항목은 최소 `48dp`(그룹 행은 `52dp`) 높이와 `8dp` 이상 간격을 확보한다.

## Elevation & Depth

달빛은 그림자(`elevation` shadow)나 가짜 3D 베벨(`opticalRimBorder`)을 쓰지 않고, 순수 무채색 명도 계층과 실제 GPU Liquid Glass(`io.github.kyant0:backdrop`)로 깊이를 만든다.

- **바탕 → 서랍/시트 → 그룹 카드:** `#0C0C0E` → `#131316` → `#1A1A1E` 순으로 명도를 미세하게 올려 경계선 없이 면을 구분한다.
- **라이브러리 Liquid Glass 레이어:** `LibraryScreen`의 Layer 0 앰비언트 아트워크에만 `layerBackdrop`을 부착하고, 사이드바·재개 바·필터 칩·세그먼트가 `Modifier.liquidGlass(...)`(`vibrancy()` + `blur()` + `lens()` + 선택적 `Highlight.Ambient`)로 뒤쪽 색감을 실시간 굴절한다.
- **영상 위 오버레이 제약:** mpv 플레이어가 `SurfaceView` 위에서 렌더링되므로 Compose의 `Modifier.blur`로 뒤 영상을 흐릴 수 없다. 따라서 조작 판(`ControlCapsule`)과 칩(`OverlayPillButton`)은 반투명 단색(`rgba(21, 21, 24, 0.85)`)에 1px `glassBorder`를 쓰고, 텍스트 밀도가 높은 서랍(`QuickInspectorDrawer`, `PlaylistChaptersDrawer`)은 불투명 단색(`#131316`)으로 처리한다.

### Named Rules
**The No-Shadow Tonal Rule.** 목록 카드나 패널에 그림자를 두지 않고 표면 명도 단계(`background` → `surface-sidebar` → `surface-elevated`)와 1px 선만으로 계층을 구분한다.

## Shapes

기능 위계에 따라 모서리 반경을 5단계로 통일한다.

- **Extra Small (`6dp`):** 썸네일 진행 바, 세그먼트 활성 칸.
- **Small (`8dp`):** 세그먼트 트랙, 필터 칩, 검색 입력 칸.
- **Medium (`10dp`):** 주/보조 버튼(`40dp` 시각 높이 / `48dp` 터치 영역), 사이드바·레일 선택 칸, `16:9` 포스터 카드, 그룹 섹션(`GroupedSection`).
- **Large (`14dp`):** 이어서 보기 대표 스포트라이트, 재생 조작 판(`ControlCapsule`), 종료 카드, 모달 대화 상자.
- **Extra Large (`18dp`):** 대형 강조 컨테이너.
- **평면 1px 헤어라인 / Liquid Glass 경계:** 인위적 입체 그라데이션 테두리 대신 일반 컨트롤은 단색 `glassBorder`(`1dp`, `rgba(255,255,255,0.08)`)를 쓰고, Liquid Glass 면만 필요 시 `Highlight.Ambient`를 제한적으로 쓴다.

## Components

모든 화면은 `DalbitControls.kt`의 제한된 컴포넌트 문법만 조합해 일관성을 유지한다.

### Buttons
- **Primary (`PrimaryPillButton`):** `primary-action` 배경, `on-primary-action` 텍스트, 완전한 알약 형태, 최소 높이 `48dp`. 한 화면이나 대화 상자의 가장 중요한 행동 하나에만 쓴다.
- **Secondary (`SecondaryPillButton`):** `glass-fill` 반투명 배경, `on-glass-primary` 텍스트, 완전한 알약 형태.
- **Danger (`DangerPillButton`):** `error` 배경, `on-error` 텍스트, 삭제 확인 대화 상자 전용이다.
- **Overlay (`OverlayPillButton`):** `glass-capsule` 배경 + `1dp` 밝은 테두리(`rgba(255, 255, 255, 0.28)`), 잠금 해제처럼 영상 위에 떠 있는 버튼 전용이다.
- **Skip (`SkipButton`):** 오프닝 건너뛰기 전용. 넷플릭스·라프텔처럼 모서리 `6dp`의 각진 상자를 쓴다. `glass-chip` 배경, `1dp` `on-glass-secondary` 테두리, 흰 글자 15sp SemiBold, 아이콘 없음, 최소 높이 `48dp`. 누르면 흰 배경에 어두운 글자로 뒤집힌다. 위치는 화면 오른쪽 아래(오른쪽 `40dp`)이고, 조작 판이 보이면 판 위로 올라간다.
- **Icon (`DalbitIconButton`):** 배경 없는 `48dp` 원형 터치 영역 안에 `24dp` 벡터 아이콘을 배치하며 한국어 `contentDescription`을 필수로 둔다.

### Segmented Choice & Grouping
- **Segmented Choice (`SegmentedChoice`):** `segmented-track` 트랙(`10dp` 반경) 위에 선택된 항목만 `primary-container` 배경 + `on-primary-container` 글자(라이트: 흰 칩 + `primary` 글자)로 채워 한눈에 선택 상태가 보이게 한다. 항목 터치 영역은 최소 `48dp`. 정렬처럼 선택지가 하나뿐이면 내용 폭 토글 칩으로 줄인다.
- **Switch (`GroupSwitchRow`):** 켬 = `primary-action` 트랙 + `on-primary-action` 썸, 끔은 Material 기본.
- **Grouped Section & Group Row (`GroupedSection`, `GroupRow`, `GroupDivider`):** `surface-elevated` 둥근 컨테이너(`12dp`) 안에 최소 높이 `52dp` 행을 넣고 왼쪽 시작 여백 `16dp`를 둔 `1dp` 선(`outline-variant`)으로 나눈다. 오른쪽에는 값 텍스트, 커스텀 컨트롤, 또는 선택 시 `primary` 체크 아이콘을 둔다. 다른 화면이나 외부 링크로 이동하는 행에만 `16dp` `text-tertiary` 꺾쇠(`showChevron`)를 둔다. 여러 값 중 하나를 고르는 행만 `selected`를 넘겨 라디오 시맨틱을 쓰고, 동작 행은 버튼 시맨틱을 쓴다.

### Navigation Drawer
- **Style:** Liquid Glass 굴절을 입힌 `surface-sidebar`(`216dp` 폭 / 축소 시 `60dp` 레일), `48dp` 이상 터치 행. 선택된 항목만 옅은 인디고 채움(`sidebarSelectionFill`, 다크 `#6B80DC` 16% / 라이트 `#4258C2` 11%)과 `primary` 아이콘·글자를 쓰고, 비선택 항목은 `on-surface-variant`를 쓴다. 앰비언트 썸네일 블러는 이어서 보기 화면에만 깐다.

### Control Capsule & Precision Scrubber
- **Floating Control Capsule:** `600dp` 너비의 `glass-capsule` 패널에 2행 구조(1행: 자막·화면맞춤 / 이전·10초·재생·10초·다음 / 잠금·재생 설정, 2행: 경과 시간 — 트랙 — 남은 시간)를 담는다.
- **Precision Scrubber:** 둥근 트랙 위 진행 구간은 `video-progress`(아이보리), 휴지 시 `10dp`·끄는 중 `14dp` 원형 썸, 버퍼·챕터 눈금은 흰색 반투명. 홈 카드의 진행 바와 같은 색 문법이다.
- **Top bar:** 1행 작품명, 2행 회차·시즌(시리즈가 아니면 위치). 원시 파일명·확장자·슬래시 경로는 재생 설정 → 정보 탭에만 둔다.

### Dialogs & Inputs
- **Dialogs:** `80%` 어두운 스크림 위에 `surface-sidebar` 기반 `16dp` 둥근 창을 띄우고 키보드 표시 시 `imePadding()`으로 스크롤을 보장한다.
- **Inputs:** Material 3 filled 스타일 입력 칸(예시 플레이스홀더, 선택 항목은 `(선택)` 표기), 두 가지 중 하나를 고르는 종류 선택은 `SegmentedChoice`, 그리고 `RoundStepper`(36dp 원형 `−`/`+` 버튼이 담긴 `48dp` 터치 영역)만 사용한다.

## Do's and Don'ts

### Do:
- **Do** 목록 구분에는 테두리 카드 대신 `ListDivider`(`1dp` `#222225`) 또는 `GroupedSection` + `GroupDivider`를 사용한다.
- **Do** 모든 아이콘을 300 굵기 외곽선 벡터(`ic_*.xml`)로 통일하고 채움 아이콘은 재생(`ic_play`)과 일시정지(`ic_pause`)에만 쓴다.
- **Do** 시간·퍼센트·싱크 값처럼 실시간 변하는 숫자에 `TimecodeStyle`(`tnum`)을 적용한다.
- **Do** 모든 상호작용 대상의 터치 영역을 최소 `48dp` 이상으로 유지하고 한국어 접근성 설명을 제공한다.

### Don't:
- **Don't** 행마다 테두리 카드(`.border(...)`), 점선 추가 카드, 한쪽 세로 색 막대를 넣지 않고, 선택·토글 행에 꺾쇠를 붙이지 않는다.
- **Don't** 목록에 파일 확장자, 원시 IP, 상태가 없는 행의 기본값 텍스트("새 화" 같은)를 반복해 띄우지 않는다.
- **Don't** 문자 글리프(`›`, `✓`, `⏮`, `+`)를 아이콘 대신 쓰지 않는다.
- **Don't** 주 버튼에 순백(`#FFFFFF`)이나 아이보리를 채워 어두운 화면에서 눈부시게 만들지 않고, 바탕·카드에 인디고 틴트를 깔지 않는다.
- **Don't** `SurfaceView` 위 조작 판이나 설정 서랍에 의미 없는 `Modifier.blur`를 걸지 않고, 재생 설정이 열려 있을 때 하단 조작 판을 동시에 띄우지 않는다.
