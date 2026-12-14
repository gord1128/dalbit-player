package app.dalbit.player.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.dalbit.player.R
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.TrackLabels
import app.dalbit.player.playback.SubtitleControls
import app.dalbit.player.playback.SubtitleEncoding
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.playback.computeUpscalePlan
import app.dalbit.player.playback.isBitmapSubtitle
import app.dalbit.player.ui.theme.DalbitTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

enum class InspectorTab(val title: String) {
    Video("비디오"),
    Audio("오디오"),
    Subtitles("자막"),
    Info("정보")
}

@Composable
private fun InspectorTabColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

@Composable
fun VideoTabContent(
    currentShader: ShaderPreset,
    onSelectShader: (ShaderPreset) -> Unit,
    debandEnabled: Boolean,
    onToggleDeband: (Boolean) -> Unit,
    currentSpeed: Double,
    onSelectSpeed: (Double) -> Unit,
    modifier: Modifier = Modifier,
    currentFit: VideoFit = VideoFit.Fit,
    onSelectFit: (VideoFit) -> Unit = {},
    mediaInfo: MediaInfo? = null,
    shaderFallbackNotice: String? = null,
    hardwareDecoding: Boolean = true,
    onToggleHardwareDecoding: (Boolean) -> Unit = {},
    loopFile: Boolean = false,
    onToggleLoopFile: (Boolean) -> Unit = {},
) {
    val speeds = listOf(0.75, 1.0, 1.25, 1.5, 2.0)
    val selectedSpeed = speeds.firstOrNull { abs(it - currentSpeed) < 0.001 } ?: currentSpeed
    val decoderLabel = when {
        mediaInfo?.decoder == null -> "확인 중"
        mediaInfo.softwareDecoding -> "소프트웨어"
        else -> "하드웨어 (MediaCodec)"
    }
    val shaderOptions = listOf(
        ShaderOption(ShaderPreset.None, "끄기", "기본 확대만 사용"),
        ShaderOption(ShaderPreset.FSR, "FSR", "가볍고 발열이 적음"),
        ShaderOption(ShaderPreset.Anime4K, "Anime4K", "선 복원 + 확대, 발열이 큼"),
    )

    InspectorTabColumn(modifier = modifier) {
        Column {
            SectionHeader("화면 비율")
            SegmentedChoice(
                options = VideoFit.entries,
                selected = currentFit,
                label = { it.label },
                onSelect = onSelectFit,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column {
            SectionHeader("재생 속도")
            SegmentedChoice(
                options = speeds,
                selected = selectedSpeed,
                label = { speed -> speedLabel(speed) },
                onSelect = onSelectSpeed,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        GroupedSection(
            title = "업스케일",
            footer = shaderFallbackNotice,
        ) {
            shaderOptions.forEachIndexed { index, option ->
                if (index > 0) GroupDivider()
                GroupRow(
                    label = option.label,
                    supporting = option.supporting,
                    selected = currentShader == option.preset,
                    onClick = { onSelectShader(option.preset) },
                )
            }
        }

        GroupedSection(title = "디코더") {
            GroupRow(label = "현재 디코더", value = decoderLabel)
            GroupDivider()
            GroupSwitchRow(
                label = "하드웨어 디코딩",
                supporting = "끄면 CPU로 디코딩합니다. 화면이 깨지는 파일에만 쓰세요",
                checked = hardwareDecoding,
                onCheckedChange = onToggleHardwareDecoding,
            )
        }

        GroupedSection {
            GroupSwitchRow(
                label = "밴딩 제거",
                supporting = "어두운 그라데이션의 띠를 완화합니다",
                checked = debandEnabled,
                onCheckedChange = onToggleDeband,
            )
            GroupDivider()
            GroupSwitchRow(
                label = "한 편 반복",
                supporting = "이 영상이 끝나면 처음부터 다시 재생합니다",
                checked = loopFile,
                onCheckedChange = onToggleLoopFile,
            )
        }
    }
}

private data class ShaderOption(
    val preset: ShaderPreset,
    val label: String,
    val supporting: String,
)

@Composable
fun AudioTabContent(
    audioTracks: List<MediaTrack>,
    selectedTrackId: Long?,
    onSelectTrack: (Long) -> Unit,
    audioDelaySeconds: Double,
    onAudioDelayChange: (Double) -> Unit,
    volumePercent: Int,
    onVolumePercentChange: (Int) -> Unit,
    passthroughEnabled: Boolean = false,
    passthroughAvailable: Boolean = true,
    onTogglePassthrough: (Boolean) -> Unit = {},
    /** Reads the engine's audio output format; cheap, polled while this tab is visible. */
    spdifOutput: () -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    val currentSpdifOutput by rememberUpdatedState(spdifOutput)
    var spdif by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            spdif = currentSpdifOutput()
            delay(1_000)
        }
    }

    InspectorTabColumn(modifier = modifier) {
        GroupedSection(title = "오디오 트랙") {
            if (audioTracks.isEmpty()) {
                GroupRow(
                    label = "트랙 없음",
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                audioTracks.forEachIndexed { index, track ->
                    if (index > 0) GroupDivider()
                    val isSelected = track.id == selectedTrackId || (selectedTrackId == null && track.selected)
                    GroupRow(
                        label = track.displayTitle(),
                        supporting = TrackLabels.trackDetail(track),
                        selected = isSelected,
                        onClick = { onSelectTrack(track.id) },
                    )
                }
            }
        }

        GroupedSection(title = "재생") {
            GroupSwitchRow(
                label = "패스스루",
                supporting = passthroughSupporting(passthroughEnabled, passthroughAvailable),
                checked = passthroughEnabled,
                onCheckedChange = onTogglePassthrough,
            )
            GroupDivider()
            if (spdif) {
                // The engine cannot amplify a bitstream; the slider would do nothing.
                GroupRow(
                    label = "볼륨 증폭",
                    supporting = "패스스루 중에는 수신 기기에서 볼륨을 조절하세요",
                )
            } else {
                VolumeBoostRow(
                    volumePercent = volumePercent,
                    onVolumePercentChange = onVolumePercentChange,
                )
            }
            GroupDivider()
            GroupRow(
                label = "싱크",
                trailing = {
                    RoundStepper(
                        value = formatAudioDelay(audioDelaySeconds),
                        onDecrease = { onAudioDelayChange(audioDelaySeconds - 0.05) },
                        onIncrease = { onAudioDelayChange(audioDelaySeconds + 0.05) },
                        decreaseLabel = "오디오 싱크 50밀리초 앞당기기",
                        increaseLabel = "오디오 싱크 50밀리초 늦추기",
                    )
                },
            )
        }
    }
}

/**
 * Software volume boost: the range starts at 100%, so the row says so, the track ends are labelled
 * and the slider is a thin capsule with a round indigo thumb instead of the stock M3 bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeBoostRow(
    volumePercent: Int,
    onVolumePercentChange: (Int) -> Unit,
) {
    val colors = DalbitTheme.colors
    val primary = MaterialTheme.colorScheme.primary
    val interaction = remember { MutableInteractionSource() }
    val value = volumePercent.coerceIn(100, 200)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "볼륨 증폭",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "기본 100% · 최대 200%",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                )
            }
            Text(
                text = "$value%",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.widthIn(min = 44.dp),
                textAlign = TextAlign.End,
                maxLines = 1,
            )
            DalbitIconButton(
                icon = R.drawable.ic_restart,
                contentDescription = "볼륨 초기화",
                onClick = { onVolumePercentChange(100) },
                tint = MaterialTheme.colorScheme.secondary,
                iconSize = 18,
                enabled = value != 100,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onVolumePercentChange(it.roundToInt()) },
            valueRange = 100f..200f,
            modifier = Modifier.fillMaxWidth(),
            interactionSource = interaction,
            colors = SliderDefaults.colors(
                thumbColor = primary,
                activeTrackColor = primary,
                inactiveTrackColor = colors.scrubberTrack,
            ),
            thumb = {
                Box(
                    Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(primary),
                )
            },
            track = { state ->
                val fraction = ((state.value - 100f) / 100f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.scrubberTrack),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(primary),
                    )
                }
            },
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "100%",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontSize = 11.sp),
                color = colors.textTertiary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "200%",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontSize = 11.sp),
                color = colors.textTertiary,
            )
        }
    }
}

/** Passthrough row note; on a speaker or Bluetooth the setting is kept but not used. */
internal fun passthroughSupporting(enabled: Boolean, available: Boolean): String =
    if (enabled && !available) "지금 출력(스피커·블루투스)은 지원하지 않아 일반 재생합니다. HDMI 리시버에 연결하면 켜집니다"
    else "HDMI 리시버로 AC-3/DTS를 그대로 보냅니다. 볼륨 증폭은 꺼집니다"

@Composable
fun SubtitlesTabContent(
    subTracks: List<MediaTrack>,
    selectedSubId: Long?,
    onSelectSub: (Long?) -> Unit,
    onOpenSubtitle: () -> Unit,
    subtitleFolderAccess: Boolean,
    onAllowSubtitleFolder: () -> Unit,
    controls: SubtitleControls,
    onSubDelayChange: (Double) -> Unit,
    onSelectEncoding: (SubtitleEncoding) -> Unit,
    secondarySubId: Long? = null,
    onSelectSecondary: (Long?) -> Unit = {},
    subtitleScale: Double = 1.0,
    onSubtitleScaleChange: (Double) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var encodingExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(controls.encodingEnabled) {
        if (!controls.encodingEnabled) encodingExpanded = false
    }

    val encodingOptions = listOf(
        SubtitleEncoding.Auto,
        SubtitleEncoding.Korean,
        SubtitleEncoding.Utf8,
    )
    // The primary track cannot also be the secondary; bitmap subtitles cannot be a secondary at all.
    val secondaryCandidates = subTracks.filter { it.id != selectedSubId }

    InspectorTabColumn(modifier = modifier) {
        GroupedSection(title = "자막 트랙") {
            GroupRow(
                label = "끄기",
                selected = selectedSubId == null,
                onClick = { onSelectSub(null) },
            )
            subTracks.forEach { track ->
                GroupDivider()
                GroupRow(
                    label = track.displayTitle(),
                    supporting = TrackLabels.trackDetail(track),
                    selected = track.id == selectedSubId,
                    onClick = { onSelectSub(track.id) },
                )
            }
        }

        GroupedSection(
            title = "보조 자막",
            footer = "보조 자막은 화면 위쪽에 함께 표시합니다.",
        ) {
            GroupRow(
                label = "끄기",
                selected = secondarySubId == null,
                onClick = { onSelectSecondary(null) },
            )
            secondaryCandidates.forEach { track ->
                GroupDivider()
                val bitmap = track.isBitmapSubtitle()
                GroupRow(
                    label = track.displayTitle(),
                    supporting = if (bitmap) "그림 자막은 보조로 표시할 수 없습니다" else TrackLabels.trackDetail(track),
                    selected = if (bitmap) null else track.id == secondarySubId,
                    labelColor = if (bitmap) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    onClick = if (bitmap) null else ({ onSelectSecondary(track.id) }),
                )
            }
        }

        GroupedSection {
            if (controls.delayEnabled) {
                GroupRow(
                    label = "싱크",
                    trailing = {
                        RoundStepper(
                            value = formatSubtitleDelay(controls.delaySeconds),
                            onDecrease = { onSubDelayChange(controls.delaySeconds - 0.5) },
                            onIncrease = { onSubDelayChange(controls.delaySeconds + 0.5) },
                            decreaseLabel = "자막 싱크 0.5초 앞당기기",
                            increaseLabel = "자막 싱크 0.5초 늦추기",
                        )
                    },
                )
            } else {
                GroupRow(
                    label = "싱크",
                    supporting = "자막을 켜면 조절할 수 있습니다",
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            GroupDivider()

            GroupRow(
                label = "크기",
                supporting = "ASS 자막은 자체 크기를 씁니다",
                trailing = {
                    RoundStepper(
                        value = "${(subtitleScale * 100).roundToInt()}%",
                        onDecrease = { onSubtitleScaleChange(subtitleScale - 0.1) },
                        onIncrease = { onSubtitleScaleChange(subtitleScale + 0.1) },
                        decreaseLabel = "자막 크기 10퍼센트 줄이기",
                        increaseLabel = "자막 크기 10퍼센트 키우기",
                    )
                    // Only while scaled, so the size and sync steppers keep one right edge.
                    if (subtitleScale != 1.0) {
                        DalbitIconButton(
                            icon = R.drawable.ic_restart,
                            contentDescription = "자막 크기 초기화",
                            onClick = { onSubtitleScaleChange(1.0) },
                            tint = MaterialTheme.colorScheme.secondary,
                            iconSize = 18,
                        )
                    }
                },
            )

            GroupDivider()

            if (controls.encodingEnabled) {
                GroupRow(
                    label = "인코딩",
                    value = encodingLabel(controls.encoding),
                    onClick = { encodingExpanded = !encodingExpanded },
                    trailing = {
                        Icon(
                            painterResource(R.drawable.ic_expand_more),
                            contentDescription = null,
                            tint = DalbitTheme.colors.textTertiary,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(if (encodingExpanded) 180f else 0f),
                        )
                    },
                )
                if (encodingExpanded) {
                    encodingOptions.forEach { option ->
                        GroupDivider()
                        GroupRow(
                            label = encodingLabel(option),
                            selected = controls.encoding == option,
                            onClick = {
                                onSelectEncoding(option)
                                encodingExpanded = false
                            },
                        )
                    }
                }
            } else {
                GroupRow(
                    label = "인코딩",
                    supporting = "외부 자막 파일을 고르면 바꿀 수 있습니다",
                    value = encodingLabel(controls.encoding),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        GroupedSection(
            footer = if (!subtitleFolderAccess) {
                "같은 이름의 자막을 자동으로 붙이려면 영상이 있는 폴더(또는 상위 폴더)를 허용하세요."
            } else {
                null
            },
        ) {
            GroupRow(label = "자막 파일 열기", onClick = onOpenSubtitle, showChevron = true)
            if (!subtitleFolderAccess) {
                GroupDivider()
                GroupRow(label = "자막 폴더 허용", onClick = onAllowSubtitleFolder)
            }
        }
    }
}

@Composable
fun InfoTabContent(
    mediaUri: String?,
    displayName: String?,
    mediaInfo: MediaInfo? = null,
    onRefreshMediaInfo: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Shows the same facts as a live panel over the video. */
    statsOverlayVisible: Boolean = false,
    onToggleStatsOverlay: (Boolean) -> Unit = {},
    /** Maps a raw URI host to the user's server name; wired by the caller, empty leaves the host. */
    serverNameFor: (String) -> String? = { null },
) {
    // The engine only reports stream facts on request; refresh while this tab is visible and the app is started.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                onRefreshMediaInfo()
                delay(1000)
            }
        }
    }

    val colors = DalbitTheme.colors
    // The shader chain only makes sense once both the source and the on-screen video area are known.
    val upscale = mediaInfo?.let { info ->
        val preset = info.shader
        val sourceWidth = info.width
        val sourceHeight = info.height
        val outputWidth = info.outputWidth
        val outputHeight = info.outputHeight
        if (preset != null && sourceWidth != null && sourceHeight != null &&
            outputWidth != null && outputHeight != null
        ) {
            computeUpscalePlan(preset, sourceWidth, sourceHeight, outputWidth, outputHeight)
        } else {
            null
        }
    }
    val entries = buildList {
        displayName?.takeIf { it.isNotBlank() }?.let {
            add(InfoEntry(label = "파일", value = it))
        }
        formatMediaLocation(mediaUri, mediaInfo?.source, serverNameFor)?.let {
            add(InfoEntry(label = "위치", value = it))
        }
        mediaInfo?.let { info ->
            if (info.width != null && info.height != null && info.width > 0 && info.height > 0) {
                add(InfoEntry(label = "해상도", value = "${info.width}×${info.height}", tabular = true))
            }
        }
        mediaInfo?.fps?.let {
            add(InfoEntry(label = "프레임", value = String.format(Locale.US, "%.3f fps", it), tabular = true))
        }
        mediaInfo?.videoFormat?.takeIf { it.isNotBlank() }?.let {
            add(InfoEntry(label = "영상 코덱", value = formatVideoCodec(it)))
        }
        mediaInfo?.decoder?.let { decoder ->
            add(
                InfoEntry(
                    label = "디코더",
                    value = if (mediaInfo.softwareDecoding) "소프트웨어" else "하드웨어",
                    supporting = if (mediaInfo.softwareDecoding) "CPU" else decoder,
                ),
            )
        }
        mediaInfo?.pixelFormat?.takeIf { it.isNotBlank() }?.let {
            add(InfoEntry(label = "픽셀 형식", value = it))
        }
        upscale?.let { plan ->
            add(
                InfoEntry(
                    label = "업스케일",
                    value = plan.shaderLabel,
                    supporting = mediaInfo?.shaderFallbackNotice,
                ),
            )
            add(
                InfoEntry(
                    label = "업스케일 해상도",
                    value = plan.resolutionText,
                    supporting = plan.supportingText,
                    tabular = plan.showsResolution,
                ),
            )
        }
        mediaInfo?.cacheSeconds?.let {
            add(InfoEntry(label = "캐시", value = String.format(Locale.US, "%.1f초", it), tabular = true))
        }
    }

    InspectorTabColumn(modifier = modifier) {
        GroupedSection {
            GroupSwitchRow(
                label = "화면에 통계 표시",
                supporting = "영상 위에 재생 통계를 띄웁니다",
                checked = statsOverlayVisible,
                onCheckedChange = onToggleStatsOverlay,
            )
        }

        if (mediaInfo?.softwareDecoding == true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(colors.warningContainer)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "SW 디코딩",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onWarningContainer,
                )
                Text(
                    text = "하드웨어 디코더가 이 형식을 지원하지 않아 CPU로 디코딩 중",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        GroupedSection {
            if (entries.isEmpty()) {
                GroupRow(
                    label = "스트림 정보를 확인하는 중…",
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) GroupDivider()
                    InfoTableRow(entry)
                }
            }
        }
    }
}

private data class InfoEntry(
    val label: String,
    val value: String,
    val supporting: String? = null,
    val tabular: Boolean = false,
)

@Composable
private fun InfoTableRow(entry: InfoEntry) {
    val colors = DalbitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.label,
            modifier = Modifier.width(120.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
            color = colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.value,
                style = if (entry.tabular) {
                    MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.supporting != null) {
                Text(
                    text = entry.supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatAudioDelay(seconds: Double): String =
    String.format(Locale.US, "%+.2f초", seconds)
        .replace("+0.00", "0.00")
        .replace("-0.00", "0.00")

private fun formatSubtitleDelay(seconds: Double): String =
    String.format(Locale.US, "%+.1f초", seconds)
        .replace("+0.0", "0.0")
        .replace("-0.0", "0.0")

private fun encodingLabel(encoding: SubtitleEncoding): String = when (encoding) {
    SubtitleEncoding.Auto -> "자동"
    SubtitleEncoding.Korean -> "CP949"
    SubtitleEncoding.Utf8 -> "UTF-8"
}

private fun formatVideoCodec(raw: String): String = when (raw.trim().lowercase(Locale.US)) {
    "h264", "avc1" -> "H.264"
    "hevc", "h265" -> "HEVC"
    "av1" -> "AV1"
    "vp9" -> "VP9"
    else -> raw.trim().uppercase(Locale.US)
}

/** `0.75×` … `2.0×`: whole steps keep one decimal, fractional steps drop it, always with the unit. */
internal fun speedLabel(speed: Double): String {
    val text = if (speed == 1.0 || speed == 2.0) String.format(Locale.US, "%.1f", speed) else speed.toString()
    return "$text×"
}

internal fun formatMediaLocation(
    mediaUri: String?,
    source: String?,
    serverNameFor: (String) -> String? = { null },
): String? {
    val fallback = source?.let { if (it == "로컬") "이 기기" else it }?.takeIf { it.isNotBlank() }
    if (mediaUri.isNullOrBlank()) return fallback
    val uri = runCatching { Uri.parse(mediaUri) }.getOrNull() ?: return fallback
    return when (uri.scheme?.lowercase(Locale.US)) {
        "content", "file" -> "이 기기"
        "smb", "dav", "davs", "http", "https" -> {
            val host = uri.host?.takeIf { it.isNotBlank() }
            // The registered server name reads better than the raw address; fall back to the host.
            val hostLabel = host?.let { serverNameFor(it)?.takeIf { name -> name.isNotBlank() } ?: it }
            val folder = uri.pathSegments.dropLast(1).filter { it.isNotBlank() }.joinToString("/")
            listOfNotNull(hostLabel, folder.takeIf { it.isNotBlank() })
                .joinToString(" · ")
                .ifBlank { fallback ?: "" }
                .ifBlank { null }
        }
        else -> fallback
    }
}
