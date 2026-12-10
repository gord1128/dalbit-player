package app.dalbit.player.ui.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.GroupRow
import app.dalbit.player.ui.components.GroupedSection
import app.dalbit.player.update.UpdateState
import kotlin.math.roundToInt

private const val SOURCE_URL = "https://github.com/gord1128/dalbit-player"

@Composable
internal fun SettingsPane(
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
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        PaneTitle("설정")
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
    }
}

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
    ) {
        Text(label)
    }
}
