package app.dalbit.player.net

import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer

/** URI schemes that reach a saved network folder and are played through [SmbPlaybackManager]. */
val NETWORK_SCHEMES: Set<String> = setOf("smb", "dav", "davs")

/** Opens a data source for a saved network folder; the caller owns the client and clears [password]. */
fun interface RemoteClientFactory {
    fun open(server: SmbServer, password: CharArray): SmbDataSource
}

/** SMB through smbj, WebDAV through [WebDavClient]. */
object DefaultRemoteClients : RemoteClientFactory {
    override fun open(server: SmbServer, password: CharArray): SmbDataSource = when (server.protocol) {
        FolderProtocol.SMB -> SmbClient(
            SmbConfig(
                host = server.host,
                port = server.port,
                share = server.share,
                username = server.username,
                domain = server.domain,
                password = password,
            )
        )
        FolderProtocol.WEBDAV -> WebDavClient(
            WebDavConfig(
                secure = server.secure,
                host = server.host,
                port = server.port,
                basePath = server.share,
                username = server.username,
                password = password,
                pinnedSha256 = server.certSha256,
            )
        )
    }
}
