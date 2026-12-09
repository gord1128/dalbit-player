package app.dalbit.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.SubtitleControls
import app.dalbit.player.playback.SubtitleEncoding
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

enum class InspectorTab(val title: String) {
    Video("비디오"),
    Audio("오디오"),
    Subtitles("자막"),
    Info("정보")
}

@Composable
fun VideoTabContent(
    currentShader: ShaderPreset,
    onSelectShader: (ShaderPreset) -> Unit,
    debandEnabled: Boolean,
    onToggleDeband: (Boolean) -> Unit,
    currentSpeed: Double,
    onSelectSpeed: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text("실시간 GLSL 업스케일러", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShaderChip("끄기", currentShader == ShaderPreset.None) { onSelectShader(ShaderPreset.None) }
                    ShaderChip("AMD FSR", currentShader == ShaderPreset.FSR) { onSelectShader(ShaderPreset.FSR) }
                    ShaderChip("Qualcomm SGSR", currentShader == ShaderPreset.SGSR) { onSelectShader(ShaderPreset.SGSR) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShaderChip("Anime4K 4K Pure", currentShader == ShaderPreset.Anime4KPure) { onSelectShader(ShaderPreset.Anime4KPure) }
                    ShaderChip("ArtCNN C4F16", currentShader == ShaderPreset.ArtCNN) { onSelectShader(ShaderPreset.ArtCNN) }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Deband (밴딩 제거)", color = Color.White, fontSize = 14.sp)
                Switch(checked = debandEnabled, onCheckedChange = onToggleDeband)
            }
        }

        item {
            Text("재생 배속", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.75, 1.0, 1.25, 1.5, 2.0).forEach { speed ->
                    ShaderChip("${speed}x", abs(currentSpeed - speed) < 0.001) { onSelectSpeed(speed) }
                }
            }
        }
    }
}

@Composable
fun AudioTabContent(
    audioTracks: List<MediaTrack>,
    selectedTrackId: Long?,
    onSelectTrack: (Long) -> Unit,
    audioDelaySeconds: Double,
    onAudioDelayChange: (Double) -> Unit,
    volumePercent: Int,
    onVolumePercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text("오디오 트랙", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (audioTracks.isEmpty()) {
                Text("트랙 없음", color = Color.Gray, fontSize = 12.sp)
            } else {
                audioTracks.forEach { track ->
                    val isSelected = track.id == selectedTrackId || (selectedTrackId == null && track.selected)
                    TrackRow(track.displayTitle(), isSelected) { onSelectTrack(track.id) }
                }
            }
        }

        item {
            Text("A-V 싱크 (오디오 딜레이)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("${(audioDelaySeconds * 1000).roundToInt()} ms", color = Color.LightGray, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAudioDelayChange(audioDelaySeconds - 0.05) }) { Text("-50ms") }
                Button(onClick = { onAudioDelayChange(0.0) }) { Text("0ms") }
                Button(onClick = { onAudioDelayChange(audioDelaySeconds + 0.05) }) { Text("+50ms") }
            }
        }

        item {
            Text("볼륨 증폭 ($volumePercent%)", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Slider(
                value = volumePercent.toFloat(),
                onValueChange = { onVolumePercentChange(it.roundToInt()) },
                valueRange = 100f..200f
            )
        }
    }
}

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
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Text("자막 트랙", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            TrackRow("끄기", selectedSubId == null) { onSelectSub(null) }
            subTracks.forEach { track ->
                TrackRow(track.displayTitle(), track.id == selectedSubId) { onSelectSub(track.id) }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenSubtitle) { Text("자막 파일 열기") }
                Button(onClick = onAllowSubtitleFolder) { Text("자막 폴더 허용") }
            }
            if (!subtitleFolderAccess) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "같은 이름의 자막을 자동으로 붙이려면 영상이 있는 폴더(또는 상위 폴더)를 허용하세요.",
                    color = Color.LightGray,
                    fontSize = 12.sp,
                )
            }
        }

        item {
            val delay = controls.delaySeconds
            Text("자막 싱크", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (controls.delayEnabled) String.format(java.util.Locale.US, "%+.1f 초", delay).replace("+0.0", "0.0")
                else "자막을 켜면 조절할 수 있습니다",
                color = Color.LightGray,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = controls.delayEnabled, onClick = { onSubDelayChange(delay - 0.5) }) { Text("-0.5s") }
                Button(enabled = controls.delayEnabled, onClick = { onSubDelayChange(0.0) }) { Text("0s") }
                Button(enabled = controls.delayEnabled, onClick = { onSubDelayChange(delay + 0.5) }) { Text("+0.5s") }
            }
        }

        item {
            Text("자막 인코딩", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    SubtitleEncoding.Auto to "자동",
                    SubtitleEncoding.Korean to "CP949",
                    SubtitleEncoding.Utf8 to "UTF-8",
                ).forEach { (encoding, label) ->
                    ShaderChip(label, controls.encoding == encoding, enabled = controls.encodingEnabled) { onSelectEncoding(encoding) }
                }
            }
            if (!controls.encodingEnabled) {
                Spacer(Modifier.height(6.dp))
                Text("외부 자막 파일을 고르면 바꿀 수 있습니다", color = Color.LightGray, fontSize = 12.sp)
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
    modifier: Modifier = Modifier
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

    val resolution = mediaInfo?.let { info ->
        if (info.width != null && info.height != null) "${info.width}×${info.height}" else null
    } ?: "-"
    val fps = mediaInfo?.fps?.let { String.format(java.util.Locale.US, "%.3f", it) } ?: "-"
    val cache = mediaInfo?.cacheSeconds?.let { String.format(java.util.Locale.US, "%.1f초", it) } ?: "-"

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("미디어 스트림 정보", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)

        if (mediaInfo?.softwareDecoding == true) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x33FF6B4A))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("SW 디코딩", color = Color(0xFFFFB4A0), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    "하드웨어 디코더가 이 형식을 지원하지 않아 CPU로 디코딩 중",
                    color = Color.LightGray,
                    fontSize = 11.sp,
                )
            }
        }

        InfoItem("파일명", displayName ?: "-")
        InfoItem("경로", mediaUri ?: "-")
        InfoItem("출처", mediaInfo?.source ?: "-")
        InfoItem("디코더", mediaInfo?.decoder?.let { if (it == "no") "소프트웨어(CPU)" else it } ?: "확인 중")
        InfoItem("코덱", mediaInfo?.videoFormat ?: "-")
        InfoItem("해상도", resolution)
        InfoItem("프레임", fps)
        InfoItem("픽셀 형식", mediaInfo?.pixelFormat ?: "-")
        InfoItem("버퍼", cache)
    }
}

@Composable
private fun InfoItem(label: String, value: String) {
    Column {
        Text(label, color = Color.Gray, fontSize = 11.sp)
        Text(value, color = Color.White, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun ShaderChip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    selected && enabled -> Color.White
                    selected -> Color(0x33FFFFFF)
                    else -> Color(0x26FFFFFF)
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = text,
            color = when {
                selected && enabled -> Color(0xFF16161A)
                selected -> Color(0x99FFFFFF)
                enabled -> Color.White
                else -> Color(0x66FFFFFF)
            },
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun TrackRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Color(0x33FFFFFF) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = (if (selected) "✓ " else "   ") + title,
            color = if (selected) Color.White else Color.LightGray,
            fontSize = 13.sp
        )
    }
}
