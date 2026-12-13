package app.dalbit.player.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.theme.DalbitTheme
import kotlinx.coroutines.delay

/** Full-pane viewer for the raw engine log; the newest lines are at the bottom. */
@Composable
internal fun DebugLogScreen(
    debugLogEnabled: Boolean,
    logText: () -> String,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentText by rememberUpdatedState(logText)
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            text = currentText()
            delay(1_000)
        }
    }
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    val header = buildString {
        append("달빛 ").append(version.ifBlank { "?" }).append('\n')
        append(Build.MODEL).append(" · Android ").append(Build.VERSION.RELEASE)
        append(" (SDK ").append(Build.VERSION.SDK_INT).append(')')
    }
    val body = buildString {
        append(header).append("\n\n").append(text)
    }
    val scroll = rememberScrollState()
    // The new text lays out a frame after the poll, so follow maxValue rather than the old height.
    LaunchedEffect(text) {
        snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) }
    }

    val copyBody: () -> Unit = {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("달빛 디버그 로그", body))
            Toast.makeText(context, "복사했습니다", Toast.LENGTH_SHORT).show()
        }
    }
    val shareBody: () -> Unit = {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        runCatching { context.startActivity(Intent.createChooser(send, "로그 공유")) }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DalbitIconButton(
                icon = R.drawable.ic_arrow_back,
                contentDescription = "설정으로",
                onClick = onClose,
            )
            Text(
                "디버그 로그",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = shareBody,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("공유")
            }
            TextButton(
                onClick = copyBody,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("복사")
            }
            TextButton(
                onClick = {
                    onClear()
                    text = ""
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("비우기")
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        if (!debugLogEnabled || text.isBlank()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "디버그 로그를 켜고 영상을 재생하면 여기에 기록됩니다",
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.widthIn(max = 320.dp),
                )
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 12.dp)) {
                SelectionContainer {
                    Text(
                        body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }
}
