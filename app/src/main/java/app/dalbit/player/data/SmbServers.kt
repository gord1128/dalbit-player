package app.dalbit.player.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom

enum class FolderProtocol { SMB, WEBDAV }

data class SmbServer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 445,
    /** SMB: the share name. WebDAV: the start path without a leading or trailing '/', empty for the root. */
    val share: String,
    val username: String,
    val domain: String = "",
    val lastPath: String = "",
    val protocol: FolderProtocol = FolderProtocol.SMB,
    /** WebDAV only: true uses https. */
    val secure: Boolean = true,
    /** WebDAV only: the SHA-256 of the certificate the user trusts (upper-case hex, no colons); empty pins none. */
    val certSha256: String = "",
)

/** One folder pinned in the sidebar: [path] is relative to the share ("" is the root), as the browser holds it. */
data class FolderPin(val serverId: String, val path: String)

class SmbServerStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<SmbServer> =
        read().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    @Synchronized
    fun find(id: String): SmbServer? = read().firstOrNull { it.id == id }

    @Synchronized
    fun find(host: String, port: Int, share: String): SmbServer? = read().firstOrNull {
        it.protocol == FolderProtocol.SMB &&
            it.host.withoutBrackets().equals(host.withoutBrackets(), ignoreCase = true) &&
            it.port == port &&
            it.share.equals(share, ignoreCase = true)
    }

    /** The WebDAV server whose start path is the longest leading part of [path], or null. */
    @Synchronized
    fun findWebDav(host: String, port: Int, secure: Boolean, path: String): SmbServer? {
        val segments = path.split('/').filter { it.isNotEmpty() }
        return read()
            .filter {
                it.protocol == FolderProtocol.WEBDAV &&
                    it.secure == secure &&
                    it.port == port &&
                    it.host.withoutBrackets().equals(host.withoutBrackets(), ignoreCase = true)
            }
            .filter { server ->
                val prefix = server.shareSegments()
                prefix.size <= segments.size && prefix.indices.all { segments[it] == prefix[it] }
            }
            .maxByOrNull { it.shareSegments().size }
    }

    @Synchronized
    fun save(server: SmbServer) {
        require(server.port in 1..65535) { "SMB port out of range: ${server.port}" }
        val normalized = server.normalized()
        val servers = read().toMutableList()
        val index = servers.indexOfFirst { it.id == normalized.id }
        if (index >= 0) servers[index] = normalized else servers.add(normalized)
        write(servers)
    }

    @Synchronized
    fun remove(id: String) {
        write(read().filterNot { it.id == id })
        // A deleted folder must not leave pinned paths behind that can never open.
        writePins(pins().filterNot { it.serverId == id })
    }

    @Synchronized
    fun setLastPath(id: String, path: String) {
        write(read().map { if (it.id == id) it.copy(lastPath = path) else it })
    }

    /** Pinned folders in the order they were pinned. */
    @Synchronized
    fun pins(): List<FolderPin> {
        val raw = prefs.getString(PINS_KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val serverId = item.optString("server")
                if (serverId.isEmpty()) return@mapNotNull null
                FolderPin(serverId, item.optString("path").trim('/'))
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    @Synchronized
    fun addPin(serverId: String, path: String) {
        val pin = FolderPin(serverId, path.trim('/'))
        val current = pins()
        if (pin in current) return
        writePins(current + pin)
    }

    @Synchronized
    fun removePin(serverId: String, path: String) {
        val pin = FolderPin(serverId, path.trim('/'))
        val current = pins()
        if (pin !in current) return
        writePins(current.filterNot { it == pin })
    }

    @Synchronized
    fun streamToken(): String {
        prefs.getString(TOKEN_KEY, null)?.let { return it }

        val bytes = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }
        val token = buildString(TOKEN_LENGTH) {
            for (byte in bytes) {
                append(Character.forDigit((byte.toInt() shr 4) and 0xF, 16))
                append(Character.forDigit(byte.toInt() and 0xF, 16))
            }
        }
        prefs.edit().putString(TOKEN_KEY, token).apply()
        return token
    }

    private fun read(): List<SmbServer> {
        val raw = prefs.getString(SERVERS_KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.toServer() }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun write(servers: List<SmbServer>) {
        val array = JSONArray()
        for (server in servers) array.put(server.toJson())
        prefs.edit().putString(SERVERS_KEY, array.toString()).apply()
    }

    private fun writePins(pins: List<FolderPin>) {
        val array = JSONArray()
        for (pin in pins) array.put(JSONObject().put("server", pin.serverId).put("path", pin.path))
        prefs.edit().putString(PINS_KEY, array.toString()).apply()
    }

    private fun SmbServer.normalized(): SmbServer {
        val trimmedHost = host.trim().withoutBrackets()
        return copy(
            name = name.trim().ifEmpty { trimmedHost },
            host = trimmedHost,
            share = share.trim().trim('/', '\\'),
        )
    }

    private fun SmbServer.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("host", host)
        .put("port", port)
        .put("share", share)
        .put("username", username)
        .put("domain", domain)
        .put("lastPath", lastPath)
        .put("protocol", protocol.name)
        .put("secure", secure)
        .put("cert", certSha256)

    private fun JSONObject.toServer(): SmbServer = SmbServer(
        id = getString("id"),
        name = optString("name"),
        host = getString("host"),
        port = optInt("port", 445),
        share = getString("share"),
        username = optString("username"),
        domain = optString("domain"),
        lastPath = optString("lastPath"),
        protocol = optString("protocol").let { name ->
            FolderProtocol.entries.firstOrNull { it.name == name } ?: FolderProtocol.SMB
        },
        secure = optBoolean("secure", true),
        certSha256 = optString("cert"),
    )

    private companion object {
        const val PREFS_NAME = "smb-servers"
        const val SERVERS_KEY = "servers"
        const val PINS_KEY = "pins"
        const val TOKEN_KEY = "stream-token"
        const val TOKEN_BYTES = 16
        const val TOKEN_LENGTH = TOKEN_BYTES * 2
    }
}

/**
 * `smb://host[:port]/share/<segments>` (the port is omitted when it is the SMB default), or
 * `davs://host:port/<share>/<segments>` for WebDAV (`dav://` when [SmbServer.secure] is false).
 */
fun SmbServer.uriFor(relativePath: String): Uri {
    // Uri.host reports IPv6 hosts with brackets; never wrap them twice.
    val bareHost = host.withoutBrackets()
    val hostPart = if (bareHost.contains(':')) "[$bareHost]" else bareHost
    // authority() would percent-encode the ':' before the port; host names and IPs need no encoding.
    val builder = when (protocol) {
        FolderProtocol.SMB ->
            Uri.Builder().scheme("smb")
                .encodedAuthority(if (port == 445) hostPart else "$hostPart:$port")
        FolderProtocol.WEBDAV ->
            Uri.Builder().scheme(if (secure) "davs" else "dav")
                .encodedAuthority("$hostPart:$port")
    }
    for (segment in shareSegments()) builder.appendPath(segment)
    for (segment in relativePath.split('/')) {
        if (segment.isNotEmpty()) builder.appendPath(segment)
    }
    return builder.build()
}

/** SMB 445; WebDAV https 5006 and http 5005 (the Synology defaults). */
fun SmbServer.defaultPort(): Int = when (protocol) {
    FolderProtocol.SMB -> 445
    FolderProtocol.WEBDAV -> if (secure) 5006 else 5005
}

/** The start path as URI path segments; the root is empty. */
internal fun SmbServer.shareSegments(): List<String> = share.split('/').filter { it.isNotEmpty() }

private fun String.withoutBrackets(): String = removePrefix("[").removeSuffix("]")
