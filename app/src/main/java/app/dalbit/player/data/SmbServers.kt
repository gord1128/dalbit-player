package app.dalbit.player.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.SecureRandom

data class SmbServer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 445,
    val share: String,
    val username: String,
    val domain: String = "",
    val lastPath: String = "",
)

class SmbServerStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<SmbServer> =
        read().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    @Synchronized
    fun find(id: String): SmbServer? = read().firstOrNull { it.id == id }

    @Synchronized
    fun find(host: String, port: Int, share: String): SmbServer? = read().firstOrNull {
        it.host.withoutBrackets().equals(host.withoutBrackets(), ignoreCase = true) &&
            it.port == port &&
            it.share.equals(share, ignoreCase = true)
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
    }

    @Synchronized
    fun setLastPath(id: String, path: String) {
        write(read().map { if (it.id == id) it.copy(lastPath = path) else it })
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

    private fun JSONObject.toServer(): SmbServer = SmbServer(
        id = getString("id"),
        name = optString("name"),
        host = getString("host"),
        port = optInt("port", 445),
        share = getString("share"),
        username = optString("username"),
        domain = optString("domain"),
        lastPath = optString("lastPath"),
    )

    private companion object {
        const val PREFS_NAME = "smb-servers"
        const val SERVERS_KEY = "servers"
        const val TOKEN_KEY = "stream-token"
        const val TOKEN_BYTES = 16
        const val TOKEN_LENGTH = TOKEN_BYTES * 2
    }
}

/** `smb://host[:port]/share/<segments>`; the port is omitted when it is the SMB default. */
fun SmbServer.uriFor(relativePath: String): Uri {
    // Uri.host reports IPv6 hosts with brackets; never wrap them twice.
    val bareHost = host.withoutBrackets()
    val hostPart = if (bareHost.contains(':')) "[$bareHost]" else bareHost
    val authority = if (port == 445) hostPart else "$hostPart:$port"
    // authority() would percent-encode the ':' before the port; host names and IPs need no encoding.
    val builder = Uri.Builder().scheme("smb").encodedAuthority(authority)
    builder.appendPath(share)
    for (segment in relativePath.split('/')) {
        if (segment.isNotEmpty()) builder.appendPath(segment)
    }
    return builder.build()
}

private fun String.withoutBrackets(): String = removePrefix("[").removeSuffix("]")
