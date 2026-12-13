---
version: alpha
name: "달빛 (Dalbit)"
description: "IINA 다크 머티리얼 — 영상만 색을 가지는 태블릿 어두운 방용 무채색 미디어 플레이어"
colors:
  primary: "#E8D7A0"
  on-primary: "#1A1814"
  primary-container: "#34312A"
  background: "#161618"
  on-background: "#E6E6E8"
  surface-lowest: "#101012"
  surface-sidebar: "#1C1C1F"
  surface-elevated: "#232327"
  surface-high: "#2A2A2F"
  surface-highest: "#3A3A40"
  on-surface-variant: "#A2A2A8"
  text-tertiary: "#89898F"
  list-divider: "#222225"
  outline-variant: "#2A2A2E"
  inverse-surface: "#E4E4E7"
  inverse-on-surface: "#161618"
  error: "#FFB4AB"
  on-error: "#690005"
  glass-capsule: "rgba(28, 28, 31, 0.86)"
  glass-fill: "rgba(255, 255, 255, 0.14)"
  glass-fill-subtle: "rgba(255, 255, 255, 0.10)"
  glass-fill-active: "rgba(232, 215, 160, 0.14)"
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
    fontSize: "11px"
    fontWeight: 500
    lineHeight: "15px"
    letterSpacing: "0.2px"
  timecode:
    fontFamily: "Roboto, 'Noto Sans KR', sans-serif"
    fontSize: "11px"
    fontWeight: 500
    lineHeight: "15px"
    letterSpacing: "0.2px"
    fontFeature: '"tnum"'
rounded:
  xs: "6px"
  sm: "8px"
  md: "12px"
  lg: "16px"
  xl: "28px"
  pill: "9999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "28px"
  pane-h: "40px"
components:
  button-primary:
    backgroundColor: "{colors.inverse-surface}"
    textColor: "{colors.inverse-on-surface}"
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
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.sm}"
    height: "42px"
  drawer-item-active:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    height: "56px"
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

**Creative North Star: "Darkroom Theater Chrome"**

달빛은 밤에 불을 끈 방에서 Android 태블릿으로 영상과 애니메이션을 볼 때 크롬이 시야를 빼앗지 않도록 설계한 "IINA 다크 머티리얼" 디자인 시스템이다. 전체 화면 바탕과 사이드바, 조작 패널을 무채색 어둠으로 가라앉혀 화면 위 영상과 마지막 장면 썸네일만 색을 갖게 한다.

화려한 장식이나 남색·금색 카드 더미 대신 macOS Finder와 IINA의 촘촘한 구조, 명확한 버튼 문법 4종, 1px 구분선 기반 목록으로 조작을 예측 가능하게 유지한다.

**Key Characteristics:**
- 무채색 톤 계층만으로 화면 깊이를 구성하고 그림자(drop shadow)를 쓰지 않는다.
- 달빛 강조색(`primary`)은 선택된 상태와 현재 위치 표시에만 제한적으로 사용한다.
- 주 버튼은 순백 대신 눈부심을 줄인 밝은 회색 알약을 사용한다.
- mpv `SurfaceView` 위에는 블러가 동작하지 않으므로 반투명 단색 조작 판과 불투명 설정 서랍으로 대비를 확보한다.

## Colors

전체 UI 크롬은 채도 없는 중립 회색 스케일을 따르며, 따뜻한 달빛 톤의 강조색 하나와 오류 확인용 연분홍 톤만 예외로 둔다.

### Primary
- **Moonlight Gold** (`primary`): 선택된 드로어 항목 텍스트, 세그먼트·탭 선택 칸 배경, 목록 선택 체크 표시, 폴더 목록의 진행 중 시간 표시에만 사용한다.
- **Deep Obsidian Ink** (`on-primary`): 선택된 세그먼트나 탭 위에서 높은 대비를 확보하는 어두운 글자색이다.
- **Muted Warm Umber** (`primary-container`): 사이드바 내비게이션 드로어에서 현재 열린 목적지 알약의 은은한 배경이다.

### Neutral
- **Midnight Charcoal** (`background`): 홈과 탐색 화면 전체의 기본 바탕색이다.
- **Sidecar Graphite** (`surface-sidebar`): 고정/모달 드로어, 재생 설정 서랍, 대화 상자 표면색으로 바탕보다 한 단계 올려 영역을 나눈다.
- **Elevated Slate** (`surface-elevated`): 설정·재생 설정의 그룹 섹션(`GroupedSection`)과 세그먼트 트랙 배경이다.
- **Slate High / Highest** (`surface-high`, `surface-highest`): 비활성 트랙, 강조된 표면 단계, 호버/눌림 보조 면에 쓴다.
- **Theater Black** (`surface-lowest`): 가장 깊은 바탕(예: 썸네일 빈 프레임 배경)에 쓴다.
- **Soft Alabaster** (`on-background`) / **Muted Ash** (`on-surface-variant`) / **Subtle Pewter** (`text-tertiary`): 본문 제목, 부가 설명, 캡션·열 머리글 3단계 위계다.
- **Hairline Divider** (`list-divider`, `outline-variant`): 목록 행 사이와 그룹 행 내부를 나누는 1px 선이다.
- **Soft Fog Pill** (`inverse-surface` / `inverse-on-surface`): 어두운 방에서 순백(`#FFFFFF`)의 눈부심을 피하면서도 주된 행동을 분명히 드러내는 주 버튼 색이다.
- **Alert Coral** (`error` / `on-error`): 삭제 확인 버튼과 인증서 경고·오류 메시지에만 제한한다.
- **Theater Translucent Chrome** (`glass-capsule`, `glass-fill`, `glass-fill-subtle`, `glass-fill-active`, `on-glass-primary`, `on-glass-secondary`): 재생 화면 위 조작 판, 건너뛰기 캡슐, 보조 알약 버튼, 영상 위 흰색 타임코드에 사용한다.

### Named Rules
**The Selection-Only Accent Rule.** 강조색(`primary`)은 오직 선택 상태와 현재 위치 표시에만 쓰며, 재생 버튼·일반 아이콘·링크·테두리·장식 배지에 사용하지 않는다.
**The No-Glare White Rule.** 어두운 방 시청 환경에서 순백 주 버튼은 눈이 부시므로 주 버튼 배경은 밝은 회색(`inverse-surface`)으로 낮추고, 순백(`on-glass-primary`)은 영상 위 얇은 글리프·탐색 막대·고대비 오버레이 텍스트에만 사용한다.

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
- **Label Small / Timecode** (Medium, 11px, line-height 15px, tracking +0.2px): 재생 경과·남은 시간과 HUD 퍼센트(`fontFeatureSettings = "tnum"`).

### Named Rules
**The Tabular Timecode Rule.** 초 단위로 바뀌는 모든 재생 시간·남은 시간·스테퍼 수치는 고정폭 숫자(`tnum`)를 강제해 숫자 폭 변화로 레이아웃이 흔들리지 않게 한다.

## Layout

가로 태블릿(`600dp` 이상)을 기준으로 왼쪽 고정 내비게이션 드로어와 오른쪽 콘텐츠 영역으로 2단 분할하고, 좁은 폭이나 세로 화면(`600dp` 미만)에서는 모달 드로어와 상단 앱 바로 접는다.

- **고정 드로어 너비:** `288dp` (`600dp` 이상에서 상시 표시, 미만은 햄버거 메뉴로 여는 모달 드로어).
- **콘텐츠 여백:** 넓은 화면은 좌우 `40dp`, 상하 `28dp`; 좁은 화면(`600dp` 미만)은 좌우 `24dp`로 축소해 본문 폭을 확보한다.
- **이어서 보기 그리드:** 대표 최신 항목은 폭 전체 `312dp` 높이 장면 띠로 배치하고, 나머지 목록은 `900dp` 이상에서 2열, 미만에서 1열로 전환한다.
- **재생 조작 판 & 설정 서랍:** 하단 조작 판 최대 폭 `600dp`; 오른쪽 재생 설정 서랍 너비 `380dp`이며 열릴 때 조작 판을 숨겨 겹치지 않게 한다.
- **최소 터치 영역:** 모든 아이콘 버튼, 알약 버튼, 목록 행, 드로어 항목은 최소 `48dp`(그룹 행은 `52dp`, 드로어 항목은 `56dp`) 높이를 확보한다.

## Elevation & Depth

달빛은 그림자(`elevation` shadow)를 쓰지 않고 표면 명도 차이(Tonal Layering)만으로 위계를 만든다.

- **바탕 → 서랍/시트 → 그룹 카드:** `#161618` → `#1C1C1F` → `#232327` 순으로 명도를 미세하게 올려 경계선 없이 면을 구분한다.
- **영상 위 오버레이 제약:** mpv 플레이어가 `SurfaceView` 위에서 렌더링되므로 Compose의 `Modifier.blur`로 뒤 영상을 흐릴 수 없다. 따라서 조작 판(`ControlCapsule`)과 칩(`OverlayPillButton`)은 반투명 단색(`rgba(28, 28, 31, 0.86)`)에 1px 테두리를 쓰고, 텍스트 밀도가 높은 재생 설정(`QuickInspectorDrawer`)은 불투명 단색(`#1C1C1F`)으로 처리한다.

### Named Rules
**The No-Shadow Tonal Rule.** 목록 카드나 패널에 그림자를 두지 않고 표면 명도 단계(`background` → `surface-sidebar` → `surface-elevated`)와 1px 선만으로 계층을 구분한다.

## Shapes

기능 위계에 따라 모서리 반경을 5단계로 통일한다.

- **Extra Small (`6dp`):** 썸네일 진행 바, 작은 내부 표시 요소.
- **Small (`8dp`):** 세그먼트 활성 칸, 좁은 썸네일, 입력 필드 모서리.
- **Medium (`12dp`):** 이어서 보기 장면 띠, 그룹 섹션(`GroupedSection`), 작은 썸네일.
- **Large (`16dp`):** 재생 조작 판(`ControlCapsule`), 모달 대화 상자(`DalbitDialogScrim`).
- **Extra Large / Pill (`28dp` / `9999px`):** 주/보조/위험/오버레이 알약 버튼과 드로어 선택 표시 알약.

## Components

모든 화면은 `DalbitControls.kt`의 제한된 컴포넌트 문법만 조합해 일관성을 유지한다.

### Buttons
- **Primary (`PrimaryPillButton`):** `inverse-surface` 배경, `inverse-on-surface` 텍스트, 완전한 알약 형태, 최소 높이 `48dp`. 한 화면이나 대화 상자의 가장 중요한 행동 하나에만 쓴다.
- **Secondary (`SecondaryPillButton`):** `glass-fill` 반투명 배경, `on-glass-primary` 텍스트, 완전한 알약 형태.
- **Danger (`DangerPillButton`):** `error` 배경, `on-error` 텍스트, 삭제 확인 대화 상자 전용이다.
- **Overlay (`OverlayPillButton`):** `glass-capsule` 배경 + `1dp` 밝은 테두리(`rgba(255, 255, 255, 0.28)`), 잠금 해제처럼 영상 위에 떠 있는 버튼 전용이다.
- **Skip (`SkipButton`):** 오프닝 건너뛰기 전용. 넷플릭스·라프텔처럼 모서리 `6dp`의 각진 상자를 쓴다. `glass-chip` 배경, `1dp` `on-glass-secondary` 테두리, 흰 글자 15sp SemiBold, 아이콘 없음, 최소 높이 `48dp`. 누르면 흰 배경에 어두운 글자로 뒤집힌다. 위치는 화면 오른쪽 아래(오른쪽 `40dp`)이고, 조작 판이 보이면 판 위로 올라간다.
- **Icon (`DalbitIconButton`):** 배경 없는 `48dp` 원형 터치 영역 안에 `24dp` 벡터 아이콘을 배치하며 한국어 `contentDescription`을 필수로 둔다.

### Segmented Choice & Grouping
- **Segmented Choice (`SegmentedChoice`):** `surface-elevated` 트랙(`10dp` 반경) 위에 선택된 항목만 `primary` 배경 + `on-primary` 글자(`8dp` 반경)로 채운다. 항목 최소 높이는 터치 기준인 `48dp`다.
- **Grouped Section & Group Row (`GroupedSection`, `GroupRow`, `GroupDivider`):** `surface-elevated` 둥근 컨테이너(`12dp`) 안에 최소 높이 `52dp` 행을 넣고 왼쪽 시작 여백 `16dp`를 둔 `1dp` 선(`outline-variant`)으로 나눈다. 오른쪽에는 값 텍스트, 커스텀 컨트롤, 또는 선택 시 `primary` 체크 아이콘을 둔다(화살표 `>` 없음). 여러 값 중 하나를 고르는 행만 `selected`를 넘겨 라디오 시맨틱을 쓰고, 동작 행은 버튼 시맨틱을 쓴다.

### Navigation Drawer
- **Style:** `surface-sidebar` 배경(`288dp` 폭), `56dp` 높이 알약 행. 선택된 항목만 `primary-container` 배경과 `primary` 글자를 쓰고, 비선택 항목은 `on-surface-variant`를 쓴다.

### Control Capsule & Precision Scrubber
- **Floating Control Capsule:** `600dp` 너비의 `glass-capsule` 패널에 2행 구조(1행: 자막·화면맞춤 / 이전·10초·재생·10초·다음 / 잠금·재생 설정, 2행: 경과 시간 — 트랙 — 남은 시간)를 담는다.
- **Precision Scrubber:** 흰색 진행 막대와 버퍼·전체 트랙·챕터 눈금만 배치하고 강조색을 쓰지 않는다.

### Dialogs & Inputs
- **Dialogs:** `80%` 어두운 스크림 위에 `surface-sidebar` 기반 `16dp` 둥근 창을 띄우고 키보드 표시 시 `imePadding()`으로 스크롤을 보장한다.
- **Inputs:** Material 3 filled 스타일 입력 칸(종류 선택은 드롭다운 메뉴 유지)과 `RoundStepper`(36dp 원형 `−`/`+` 버튼이 담긴 `48dp` 터치 영역)만 사용한다.

## Do's and Don'ts

### Do:
- **Do** 목록 구분에는 테두리 카드 대신 `ListDivider`(`1dp` `#222225`) 또는 `GroupedSection` + `GroupDivider`를 사용한다.
- **Do** 모든 아이콘을 300 굵기 외곽선 벡터(`ic_*.xml`)로 통일하고 채움 아이콘은 재생(`ic_play`)과 일시정지(`ic_pause`)에만 쓴다.
- **Do** 시간·퍼센트·싱크 값처럼 실시간 변하는 숫자에 `TimecodeStyle`(`tnum`)을 적용한다.
- **Do** 모든 상호작용 대상의 터치 영역을 최소 `48dp` 이상으로 유지하고 한국어 접근성 설명을 제공한다.

### Don't:
- **Don't** 행마다 테두리 카드(`.border(...)`), 점선 추가 카드, 한쪽 세로 색 막대, 행 오른쪽 `>` 꺾쇠 아이콘을 넣지 않는다.
- **Don't** 문자 글리프(`›`, `✓`, `⏮`, `+`)를 아이콘 대신 쓰지 않는다.
- **Don't** 주 버튼에 순백(`#FFFFFF`)이나 금색(`primary`)을 채워 어두운 화면에서 눈부시게 만들지 않는다.
- **Don't** `SurfaceView` 위 조작 판이나 설정 서랍에 의미 없는 `Modifier.blur`를 걸지 않고, 재생 설정이 열려 있을 때 하단 조작 판을 동시에 띄우지 않는다.
