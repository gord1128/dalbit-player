package app.dalbit.player.ui.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

private const val SOURCE_URL = "https://github.com/gord1128/dalbit-player"

@Composable
internal fun SettingsPane(
    thumbnailCacheBytes: Long,
    onClearThumbnails: () -> Unit,
    onOpenLicenses: () -> Unit,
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
