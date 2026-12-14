package app.dalbit.player.ui.library

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dalbit.player.playback.AppThemeMode
import app.dalbit.player.playback.AudioLanguage
import app.dalbit.player.playback.ControlBarStyle
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.SubtitleLanguagePreference
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.SegmentedChoice
import app.dalbit.player.ui.components.passthroughSupporting
import app.dalbit.player.ui.components.GroupRow
import app.dalbit.player.ui.components.GroupSwitchRow
import app.dalbit.player.ui.components.GroupedSection
import app.dalbit.player.ui.components.RoundStepper
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.update.UpdateState
import kotlin.math.roundToInt

private const val SOURCE_URL = "https://github.com/gord1128/dalbit-player"

/**
 * Everything the main settings pane needs from the player. State and callbacks come from the same
 * StateFlows the inspector uses, so both stay in sync.
 */
data class PlayerSettingsState(
    val shader: ShaderPreset = ShaderPreset.None,
    val deband: Boolean = false,
    val defaultFit: VideoFit = VideoFit.Fit,
    val hardwareDecoding: Boolean = true,
    val audioPassthrough: Boolean = false,
    /** False on speaker/Bluetooth output, where passthrough is held off. */
    val passthroughAvailable: Boolean = true,
    val preferredAudioLanguage: AudioLanguage = AudioLanguage.Auto,
    val preferredSubtitleLanguage: SubtitleLanguagePreference = SubtitleLanguagePreference.Auto,
    val subtitleScale: Double = 1.0,
    val autoPlayNext: Boolean = false,
    val controlBarStyle: ControlBarStyle = ControlBarStyle.Floating,
    val themeMode: AppThemeMode = AppThemeMode.System,
    val debugLog: Boolean = false,
    /** Session-only loop; shown in the inspector, not the main settings. */
    val loopFile: Boolean = false,
    /** Header facts and the redacted engine log; polled while the log screen is open. */
    val logText: () -> String = { "" },
    val onSelectShader: (ShaderPreset) -> Unit = {},
    val onToggleDeband: (Boolean) -> Unit = {},
    val onSelectDefaultFit: (VideoFit) -> Unit = {},
    val onToggleHardwareDecoding: (Boolean) -> Unit = {},
    val onToggleAudioPassthrough: (Boolean) -> Unit = {},
    val onSelectAudioLanguage: (AudioLanguage) -> Unit = {},
    val onSelectSubtitleLanguage: (SubtitleLanguagePreference) -> Unit = {},
    val onSubtitleScaleChange: (Double) -> Unit = {},
    val onToggleAutoPlayNext: (Boolean) -> Unit = {},
    val onSelectControlBarStyle: (ControlBarStyle) -> Unit = {},
    val onSelectThemeMode: (AppThemeMode) -> Unit = {},
    val onToggleDebugLog: (Boolean) -> Unit = {},
    val onClearLog: () -> Unit = {},
    val onToggleLoopFile: (Boolean) -> Unit = {},
)

@Composable
internal fun SettingsPane(
    settings: PlayerSettingsState,
    thumbnailCacheBytes: Long,
    onClearThumbnails: () -> Unit,
    onOpenLicenses: () -> Unit,
    updateState: UpdateState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onCancelUpdateInstall: () -> Unit,
    showTitle: Boolean = true,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var logOpen by rememberSaveable { mutableStateOf(false) }
    var shortcutsOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = logOpen) { logOpen = false }
    BackHandler(enabled = !logOpen && shortcutsOpen) { shortcutsOpen = false }
    if (logOpen) {
        DebugLogScreen(
            debugLogEnabled = settings.debugLog,
            logText = settings.logText,
            onClear = settings.onClearLog,
            onClose = { logOpen = false },
            onShowMessage = onShowMessage,
            modifier = modifier,
        )
        return
    }
    if (shortcutsOpen) {
        ShortcutsHelpScreen(
            onClose = { shortcutsOpen = false },
            modifier = modifier,
        )
        return
    }
    BoxWithConstraints(modifier) {
        val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
        val compact = maxWidth < 620.dp || LocalDensity.current.fontScale >= 1.25f
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontal, vertical = if (showTitle) 28.dp else 12.dp)
                .widthIn(max = 820.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (showTitle) PaneTitle("설정")
            GroupedSection(title = "화면") {
                SegmentedSettingRow(
                    label = "테마",
                    supporting = "라이브러리와 설정에 적용되며 영상 재생 화면은 어둡게 유지됩니다",
                    options = AppThemeMode.entries,
                    selected = settings.themeMode,
                    optionLabel = { it.label },
                    onSelect = settings.onSelectThemeMode,
                    compact = compact,
                    wideWidth = 240.dp,
                )
            }
            GroupedSection(title = "영상") {
                val shaderOption = shaderOptions.firstOrNull { it.preset == settings.shader } ?: shaderOptions.first()
                SegmentedSettingRow(
                    label = "업스케일",
                    supporting = shaderOption.supporting,
                    options = shaderOptions,
                    selected = shaderOption,
                    optionLabel = { it.label },
                    onSelect = { settings.onSelectShader(it.preset) },
                    compact = compact,
                    wideWidth = 240.dp,
                )
                GroupDivider()
                GroupSwitchRow(
                    label = "밴딩 제거",
                    supporting = "어두운 그라데이션의 띠를 완화합니다",
                    checked = settings.deband,
                    onCheckedChange = settings.onToggleDeband,
                )
                GroupDivider()
                SegmentedSettingRow(
                    label = "기본 화면 비율",
                    supporting = "영상에서 직접 바꾼 비율은 그 영상에만 남습니다",
                    options = VideoFit.entries,
                    selected = settings.defaultFit,
                    optionLabel = { it.label },
                    onSelect = settings.onSelectDefaultFit,
                    compact = compact,
                    wideWidth = 240.dp,
                )
                GroupDivider()
                GroupSwitchRow(
                    label = "하드웨어 디코딩",
                    supporting = "끄면 CPU로 디코딩합니다. 화면이 깨지는 파일에만 쓰세요",
                    checked = settings.hardwareDecoding,
                    onCheckedChange = settings.onToggleHardwareDecoding,
                )
            }
            GroupedSection(title = "오디오") {
                SegmentedSettingRow(
                    label = "선호 음성 언어",
                    supporting = "다음에 여는 영상부터 적용합니다",
                    options = AudioLanguage.entries,
                    selected = settings.preferredAudioLanguage,
                    optionLabel = { it.label },
                    onSelect = settings.onSelectAudioLanguage,
                    compact = compact,
                    wideWidth = 320.dp,
                )
                GroupDivider()
                GroupSwitchRow(
                    label = "패스스루",
                    supporting = passthroughSupporting(settings.audioPassthrough, settings.passthroughAvailable),
                    checked = settings.audioPassthrough,
                    onCheckedChange = settings.onToggleAudioPassthrough,
                )
            }
            GroupedSection(title = "자막") {
                SegmentedSettingRow(
                    label = "선호 자막 언어",
                    supporting = "직접 고른 자막이 없는 영상에 다음부터 적용합니다",
                    options = SubtitleLanguagePreference.entries,
                    selected = settings.preferredSubtitleLanguage,
                    optionLabel = { it.label },
                    onSelect = settings.onSelectSubtitleLanguage,
                    compact = compact,
                    wideWidth = 400.dp,
                )
                GroupDivider()
                GroupRow(
                    label = "자막 크기",
                    supporting = "50%에서 200%까지 10%씩",
                    trailing = {
                        RoundStepper(
                            value = "${(settings.subtitleScale * 100).roundToInt()}%",
                            onDecrease = { settings.onSubtitleScaleChange(stepSubtitleScale(settings.subtitleScale, -10)) },
                            onIncrease = { settings.onSubtitleScaleChange(stepSubtitleScale(settings.subtitleScale, 10)) },
                            decreaseLabel = "자막 크기 줄이기",
                            increaseLabel = "자막 크기 늘리기",
                        )
                    },
                )
            }
            GroupedSection(title = "재생") {
                GroupSwitchRow(
                    label = "다음 화 자동 재생",
                    supporting = "다음 영상이 있으면 이어서 재생합니다",
                    checked = settings.autoPlayNext,
                    onCheckedChange = settings.onToggleAutoPlayNext,
                )
                GroupDivider()
                SegmentedSettingRow(
                    label = "조작 바 모양",
                    supporting = "플로팅은 화면 중앙에, 하단 고정은 양손 엄지에 가깝게 배치합니다",
                    options = ControlBarStyle.entries,
                    selected = settings.controlBarStyle,
                    optionLabel = { it.label },
                    onSelect = settings.onSelectControlBarStyle,
                    compact = compact,
                    wideWidth = 240.dp,
                )
                GroupDivider()
                GroupRow(
                    label = "제스처 및 단축키",
                    supporting = "화면 스와이프, 핀치 줌, 키보드 단축키 안내",
                    onClick = { shortcutsOpen = true },
                    showChevron = true,
                )
            }
            GroupedSection(title = "저장 공간") {
                GroupRow(
                    label = "썸네일 캐시",
                    supporting = "이어서 보기에 쓰는 마지막 장면",
                    value = Formatter.formatShortFileSize(context, thumbnailCacheBytes),
                    trailing = {
                        TextButton(
                            onClick = onClearThumbnails,
                            enabled = thumbnailCacheBytes > 0,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("비우기")
                        }
                    },
                )
            }
            GroupedSection(title = "정보") {
                GroupRow(label = "버전", value = version)
                GroupDivider()
                UpdateRow(
                    state = updateState,
                    onCheck = onCheckUpdate,
                    onDownload = onDownloadUpdate,
                    onInstall = onInstallUpdate,
                    onOpenPermission = onOpenInstallPermission,
                    onCancelInstall = onCancelUpdateInstall,
                )
                GroupDivider()
                GroupRow(
                    label = "소스 코드",
                    value = SOURCE_URL.removePrefix("https://"),
                    // No browser installed throws; the row then simply does nothing.
                    onClick = { runCatching { uriHandler.openUri(SOURCE_URL) } },
                    showChevron = true,
                )
                GroupDivider()
                GroupRow(
                    label = "오픈소스 라이선스",
                    supporting = "달빛(GPL-3.0-or-later)과 포함된 구성 요소의 고지와 원문",
                    onClick = onOpenLicenses,
                    showChevron = true,
                )
            }
            GroupedSection(title = "개발자") {
                GroupSwitchRow(
                    label = "디버그 로그",
                    supporting = "재생 중 엔진의 기록을 남깁니다",
                    checked = settings.debugLog,
                    onCheckedChange = settings.onToggleDebugLog,
                )
                GroupDivider()
                GroupRow(
                    label = "로그 보기",
                    supporting = "주소와 자격 증명은 가려서 보여 줍니다",
                    onClick = { logOpen = true },
                    showChevron = true,
                )
            }
        }
    }
}

@Composable
private fun <T> SegmentedSettingRow(
    label: String,
    supporting: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    compact: Boolean,
    wideWidth: Dp,
) {
    if (!compact) {
        GroupRow(
            label = label,
            supporting = supporting,
            trailing = {
                SegmentedChoice(
                    options = options,
                    selected = selected,
                    label = optionLabel,
                    onSelect = onSelect,
                    modifier = Modifier.width(wideWidth),
                )
            },
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
            Text(
                supporting,
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp),
            )
            SegmentedChoice(
                options = options,
                selected = selected,
                label = optionLabel,
                onSelect = onSelect,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
            )
        }
    }
}

private data class ShaderChoice(val preset: ShaderPreset, val label: String, val supporting: String)

private val shaderOptions = listOf(
    ShaderChoice(ShaderPreset.None, "끄기", "기본 확대만 사용"),
    ShaderChoice(ShaderPreset.FSR, "FSR", "가볍고 발열이 적음"),
    ShaderChoice(ShaderPreset.Anime4K, "Anime4K", "선 복원 + 확대, 발열이 큼"),
)

/** Rounds to whole percent before stepping, so repeated taps never drift below 50% or above 200%. */
private fun stepSubtitleScale(scale: Double, deltaPercent: Int): Double =
    ((scale * 100).roundToInt() + deltaPercent).coerceIn(50, 200) / 100.0

/** 업데이트 row: the state's value, supporting text, and actions. */
@Composable
private fun UpdateRow(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenPermission: () -> Unit,
    onCancelInstall: () -> Unit,
) {
    val value = when (state) {
        UpdateState.Idle -> null
        UpdateState.Checking -> "확인 중…"
        UpdateState.UpToDate -> "최신 버전"
        is UpdateState.Available -> "새 버전 ${state.release.version}"
        is UpdateState.Downloading -> state.progress?.let { "받는 중 ${(it * 100).roundToInt()}%" } ?: "받는 중…"
        is UpdateState.ReadyToInstall -> "${state.release.version} 준비됨"
        is UpdateState.NeedsPermission, is UpdateState.Failed -> null
        UpdateState.Installing -> "설치 중…"
    }
    val supporting = when (state) {
        is UpdateState.NeedsPermission -> "설치하려면 달빛의 '출처를 알 수 없는 앱 설치'를 허용해야 합니다"
        is UpdateState.Failed -> state.message
        else -> null
    }
    val trailing: (@Composable RowScope.() -> Unit)? = when (state) {
        UpdateState.Idle -> ({ UpdateAction("확인", onCheck) })
        UpdateState.Checking, is UpdateState.Downloading -> null
        UpdateState.Installing -> ({ UpdateAction("취소", onCancelInstall) })
        UpdateState.UpToDate -> ({ UpdateAction("다시 확인", onCheck) })
        is UpdateState.Available -> ({ UpdateAction("받기", onDownload) })
        is UpdateState.ReadyToInstall -> ({ UpdateAction("설치", onInstall) })
        is UpdateState.NeedsPermission -> ({
            UpdateAction("허용하기", onOpenPermission)
            UpdateAction("설치", onInstall)
        })
        is UpdateState.Failed -> ({ UpdateAction("다시 시도", if (state.release != null) onDownload else onCheck) })
    }
    GroupRow(label = "업데이트", supporting = supporting, value = value, trailing = trailing)
}

@Composable
private fun UpdateAction(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(label)
    }
}
