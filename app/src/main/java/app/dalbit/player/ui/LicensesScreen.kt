package app.dalbit.player.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.GroupRow
import app.dalbit.player.ui.components.GroupedSection
import app.dalbit.player.ui.components.ListDivider
import app.dalbit.player.ui.components.SectionHeader
import app.dalbit.player.ui.theme.DalbitTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val LicensesAssetDir = "licenses"
private const val LicenseIndexAsset = "$LicensesAssetDir/index.json"
private const val DefaultAppName = "달빛 (Dalbit)"
private const val DefaultAppLicense = "GPL-3.0-or-later"
private const val DefaultSourceUrl = "https://github.com/gord1128/dalbit-player"
private const val AppNotice =
    "이 앱은 GNU General Public License v3.0 이상에 따라 배포되는 자유 소프트웨어이며, " +
        "FFmpeg·libmpv 등 오픈소스 구성 요소를 포함합니다."
private const val FileSeparator = "──────────"

internal data class LicenseApp(
    val name: String,
    val license: String,
    val sourceUrl: String,
    val licenseFile: String?,
)

internal data class LicenseComponent(
    val id: String,
    val name: String,
    val version: String,
    val license: String,
    val url: String?,
    val files: List<String>,
)

internal data class LicenseIndex(
    val app: LicenseApp?,
    val components: List<LicenseComponent>,
)

internal fun parseLicenseIndex(json: String): LicenseIndex {
    val root = JSONObject(json)
    val app = root.optJSONObject("app")?.let { obj ->
        LicenseApp(
            name = obj.optString("name").trim().ifEmpty { DefaultAppName },
            license = obj.optString("license").trim().ifEmpty { DefaultAppLicense },
            sourceUrl = obj.optString("sourceUrl").trim().ifEmpty { DefaultSourceUrl },
            licenseFile = safeAssetName(obj.optString("licenseFile")),
        )
    }
    val components = root.optJSONArray("components").orEmptyComponents()
    return LicenseIndex(app = app, components = components)
}

private fun JSONArray?.orEmptyComponents(): List<LicenseComponent> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) {
            val obj = optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val license = obj.optString("license").trim()
            if (id.isEmpty() || name.isEmpty() || license.isEmpty()) continue
            add(
                LicenseComponent(
                    id = id,
                    name = name,
                    version = obj.optString("version").trim(),
                    license = license,
                    url = obj.optString("url").trim().ifEmpty { null },
                    files = obj.optJSONArray("files").safeFiles(),
                ),
            )
        }
    }
}

private fun JSONArray?.safeFiles(): List<String> {
    if (this == null) return emptyList()
    val files = mutableListOf<String>()
    for (i in 0 until length()) {
        val name = safeAssetName(optString(i)) ?: continue
        if (name !in files) files += name
    }
    return files
}

/** Asset paths stay inside `assets/licenses`: no absolute paths and no "." / ".." segments. */
private fun safeAssetName(raw: String?): String? {
    val name = raw?.trim().orEmpty()
    if (name.isEmpty()) return null
    if (name.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
    return name
}

private data class LicenseEntry(
    val key: String,
    val name: String,
    val license: String,
    val url: String?,
    val files: List<String>,
)

@Composable
fun LicensesScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var index by remember { mutableStateOf<LicenseIndex?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<LicenseEntry?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(LicenseIndexAsset).bufferedReader().use { it.readText() }
            }.mapCatching { parseLicenseIndex(it) }
        }
        index = loaded.getOrNull()
        loadFailed = loaded.isFailure
    }

    BackHandler(enabled = selected != null) { selected = null }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val entry = selected
        if (entry == null) {
            LicensesList(
                index = index,
                loadFailed = loadFailed,
                uriHandler = uriHandler,
                onClose = onClose,
                onSelect = { selected = it },
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight(),
            )
        } else {
            LicenseTextViewer(
                entry = entry,
                context = context,
                uriHandler = uriHandler,
                onBack = { selected = null },
                onClose = onClose,
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun LicensesList(
    index: LicenseIndex?,
    loadFailed: Boolean,
    uriHandler: UriHandler,
    onClose: () -> Unit,
    onSelect: (LicenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "오픈소스 라이선스",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
            DalbitIconButton(
                icon = R.drawable.ic_close,
                contentDescription = "닫기",
                onClick = onClose,
            )
        }

        when {
            loadFailed -> Text(
                text = "라이선스 정보를 불러올 수 없습니다.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 16.dp),
            )

            index == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
            }

            else -> {
                val app = index.app
                val appName = app?.name ?: DefaultAppName
                val appLicense = app?.license ?: DefaultAppLicense
                val sourceUrl = app?.sourceUrl ?: DefaultSourceUrl
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp),
                ) {
                    item(key = "app") {
                        GroupedSection(title = "달빛") {
                            GroupRow(
                                label = appLicense,
                                supporting = AppNotice,
                                onClick = app?.licenseFile?.let { licenseFile ->
                                    {
                                        onSelect(
                                            LicenseEntry(
                                                key = "app",
                                                name = appName,
                                                license = appLicense,
                                                url = sourceUrl,
                                                files = listOf(licenseFile),
                                            ),
                                        )
                                    }
                                },
                            )
                            if (sourceUrl.startsWith("https://")) {
                                GroupDivider()
                                GroupRow(
                                    label = "소스 코드",
                                    onClick = { runCatching { uriHandler.openUri(sourceUrl) } },
                                    trailing = {
                                        Text(
                                            text = sourceUrl.removePrefix("https://"),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                textDecoration = TextDecoration.Underline,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    item(key = "components-header") {
                        SectionHeader(
                            text = "포함된 구성 요소",
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                    items(index.components, key = { it.id }) { component ->
                        ComponentRow(
                            component = component,
                            onClick = {
                                onSelect(
                                    LicenseEntry(
                                        key = component.id,
                                        name = component.name,
                                        license = component.license,
                                        url = component.url,
                                        files = component.files,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComponentRow(
    component: LicenseComponent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = component.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (component.version.isNotEmpty()) {
                    Text(
                        text = component.version,
                        color = DalbitTheme.colors.textTertiary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = component.license,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
        ListDivider()
    }
}

@Composable
private fun LicenseTextViewer(
    entry: LicenseEntry,
    context: Context,
    uriHandler: UriHandler,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var paragraphs by remember(entry.key) { mutableStateOf<List<String>?>(null) }
    var loadFailed by remember(entry.key) { mutableStateOf(false) }

    LaunchedEffect(entry.key) {
        val loaded = withContext(Dispatchers.IO) { readLicenseParagraphs(context, entry.files) }
        if (loaded.isEmpty()) {
            loadFailed = true
        } else {
            paragraphs = loaded
        }
    }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DalbitIconButton(
                icon = R.drawable.ic_arrow_back,
                contentDescription = "목록으로",
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = entry.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.license,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DalbitIconButton(
                icon = R.drawable.ic_close,
                contentDescription = "닫기",
                onClick = onClose,
            )
        }

        entry.url?.takeIf { it.startsWith("https://") }?.let { url ->
            TextButton(
                onClick = { runCatching { uriHandler.openUri(url) } },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = url.removePrefix("https://"),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = TextDecoration.Underline,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        ListDivider()

        val text = paragraphs
        when {
            loadFailed -> Text(
                text = "원문을 불러올 수 없습니다.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )

            text == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp),
                )
            }

            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(text, key = { index, _ -> index }) { _, paragraph ->
                    SelectionContainer {
                        Text(
                            text = paragraph,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private fun readLicenseParagraphs(context: Context, files: List<String>): List<String> {
    val texts = files.mapNotNull { file ->
        runCatching {
            context.assets.open("$LicensesAssetDir/$file").bufferedReader().use { it.readText() }
        }.getOrNull()
            ?.replace("\r\n", "\n")
            ?.replace('\r', '\n')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }
    if (texts.isEmpty()) return emptyList()
    return texts.joinToString("\n\n$FileSeparator\n\n")
        .split(Regex("\\n\\s*\\n"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}
