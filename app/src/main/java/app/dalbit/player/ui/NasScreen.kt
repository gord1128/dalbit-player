package app.dalbit.player.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.uriFor
import app.dalbit.player.net.SmbEntry
import java.util.UUID

/** Server list shown on the home screen, above the recent list. */
@Composable
fun NasServerSection(
    servers: List<SmbServer>,
    onOpenServer: (String) -> Unit,
    onSaveServer: (SmbServer, CharArray?) -> Unit,
    onRemoveServer: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialogOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SmbServer?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "NAS",
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                editing = null
                dialogOpen = true
            }) {
                Text("서버 추가", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (servers.isEmpty()) {
            Text(
                text = "등록된 NAS 서버가 없습니다",
                color = Color.Gray,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        servers.forEach { server ->
            ServerRow(
                server = server,
                onOpen = { onOpenServer(server.id) },
                onEdit = {
                    editing = server
                    dialogOpen = true
                },
                onRemove = { onRemoveServer(server.id) },
            )
        }
    }

    if (dialogOpen) {
        NasServerDialog(
            initial = editing,
            onDismiss = { dialogOpen = false },
            onSave = { server, password ->
                dialogOpen = false
                onSaveServer(server, password)
            },
        )
    }
}

/** Folder browser for one server; [onOpenVideo] receives the video's smb:// URI and its name. */
@Composable
fun NasBrowserScreen(
    browser: NasBrowserState,
    onGoUp: () -> Unit,
    onClose: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenVideo: (Uri, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val error = browser.error
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val canGoUp = error == null && !browser.loading && browser.path.isNotEmpty()
            TextButton(
                onClick = onGoUp,
                enabled = canGoUp,
            ) {
                Text("↑ 위로", color = if (canGoUp) Color.LightGray else Color.DarkGray)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = browser.server.name,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "/${browser.path}",
                    color = Color.LightGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            TextButton(onClick = onClose) {
                Text("닫기", color = Color.LightGray)
            }
        }

        when {
            browser.loading -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
            }

            error != null -> Text(
                text = error,
                color = Color.White,
                modifier = Modifier.padding(top = 16.dp),
            )

            browser.entries.isEmpty() -> Text(
                text = "영상이 없습니다",
                color = Color.LightGray,
                modifier = Modifier.padding(top = 16.dp),
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(browser.entries, key = { it.name }) { entry ->
                    BrowserRow(
                        entry = entry,
                        onClick = {
                            if (entry.isDirectory) {
                                onOpenFolder(entry.name)
                            } else {
                                onOpenVideo(browser.videoUri(entry), entry.name)
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun NasBrowserState.videoUri(entry: SmbEntry): Uri =
    server.uriFor(if (path.isEmpty()) entry.name else "$path/${entry.name}")

@Composable
private fun ServerRow(
    server: SmbServer,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x14FFFFFF))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = server.name,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${server.host}/${server.share}",
                color = Color.LightGray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        TextButton(onClick = onEdit) {
            Text("편집", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onRemove)
                .semantics { contentDescription = "서버 삭제" },
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun BrowserRow(entry: SmbEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x14FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = entry.name,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (entry.isDirectory) {
            Text("폴더", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun NasServerDialog(
    initial: SmbServer?,
    onDismiss: () -> Unit,
    onSave: (SmbServer, CharArray?) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember { mutableStateOf((initial?.port ?: 445).toString()) }
    var share by remember { mutableStateOf(initial?.share.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    val portValue = port.toIntOrNull()
    val portValid = portValue != null && portValue in 1..65535
    val passwordMissing = initial == null && password.isEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "NAS 서버 추가" else "NAS 서버 편집") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NasField(value = name, onValueChange = { name = it }, label = "이름")
                NasField(value = host, onValueChange = { host = it }, label = "주소")
                NasField(
                    value = port,
                    onValueChange = { port = it },
                    label = "포트",
                    keyboardType = KeyboardType.Number,
                    isError = !portValid,
                    supportingText = if (portValid) null else "1~65535 사이의 포트를 입력하세요",
                )
                NasField(value = share, onValueChange = { share = it }, label = "공유 이름")
                NasField(value = username, onValueChange = { username = it }, label = "사용자")
                NasField(
                    value = password,
                    onValueChange = { password = it },
                    label = if (initial == null) "비밀번호" else "비밀번호 (비우면 유지)",
                    masked = true,
                    isError = passwordMissing,
                    supportingText = if (passwordMissing) "비밀번호를 입력하세요" else null,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = portValid && host.isNotBlank() && share.isNotBlank() && !passwordMissing,
                onClick = {
                    val secret = if (password.isEmpty()) null else password.toCharArray()
                    password = ""
                    onSave(
                        SmbServer(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name,
                            host = host,
                            port = portValue ?: 445,
                            share = share,
                            username = username,
                            domain = initial?.domain.orEmpty(),
                            lastPath = initial?.lastPath.orEmpty(),
                        ),
                        secret,
                    )
                },
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}

@Composable
private fun NasField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    masked: Boolean = false,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}
