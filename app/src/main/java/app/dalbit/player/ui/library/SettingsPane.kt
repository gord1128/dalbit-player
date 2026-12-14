package app.dalbit.player.ui.library

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.dalbit.player.playback.AudioLanguage
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.SegmentedChoice
import app.dalbit.player.ui.components.passthroughSupporting
import app.dalbit.player.ui.components.GroupRow
import app.dalbit.player.ui.components.GroupSwitchRow
import app.dalbit.player.ui.components.GroupedSection
import app.dalbit.player.ui.components.RoundStepper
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
    val subtitleScale: Double = 1.0,
    val autoPlayNext: Boolean = false,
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
    val onSubtitleScaleChange: (Double) -> Unit = {},
    val onToggleAutoPlayNext: (Boolean) -> Unit = {},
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var logOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = logOpen) { logOpen = false }
    if (logOpen) {
        DebugLogScreen(
            debugLogEnabled = settings.debugLog,
            logText = settings.logText,
            onClear = settings.onClearLog,
            onClose = { logOpen = false },
            modifier = modifier,
        )
        return
    }
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        PaneTitle("설정")
        GroupedSection(title = "영상") {
            val shaderOption = shaderOptions.firstOrNull { it.preset == settings.shader } ?: shaderOptions.first()
            GroupRow(
                label = "업스케일",
                supporting = shaderOption.supporting,
                trailing = {
                    SegmentedChoice(
                        options = shaderOptions,
                        selected = shaderOption,
                        label = { it.label },
                        onSelect = { settings.onSelectShader(it.preset) },
                        modifier = Modifier.width(300.dp),
                    )
                },
            )
            GroupDivider()
            GroupSwitchRow(
                label = "밴딩 제거",
                supporting = "어두운 그라데이션의 띠를 완화합니다",
                checked = settings.deband,
                onCheckedChange = settings.onToggleDeband,
            )
            GroupDivider()
            GroupRow(
                label = "기본 화면 비율",
                supporting = "영상에서 직접 바꾼 비율은 그 영상에만 남습니다",
                trailing = {
                    SegmentedChoice(
                        options = VideoFit.entries,
                        selected = settings.defaultFit,
                        label = { it.label },
                        onSelect = settings.onSelectDefaultFit,
                        modifier = Modifier.width(300.dp),
                    )
                },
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
            GroupRow(
                label = "선호 음성 언어",
                supporting = "다음에 여는 영상부터 적용합니다",
                trailing = {
                    SegmentedChoice(
                        options = AudioLanguage.entries,
                        selected = settings.preferredAudioLanguage,
                        label = { it.label },
                        onSelect = settings.onSelectAudioLanguage,
                        modifier = Modifier.width(360.dp),
                    )
                },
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
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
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
            )
            GroupDivider()
            GroupRow(
                label = "오픈소스 라이선스",
                supporting = "달빛(GPL-3.0-or-later)과 포함된 구성 요소의 고지와 원문",
                onClick = onOpenLicenses,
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
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(label)
    }
}
