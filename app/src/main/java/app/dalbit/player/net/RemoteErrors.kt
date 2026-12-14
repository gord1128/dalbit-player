package app.dalbit.player.net

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMBApiException
import java.io.FileNotFoundException
import java.io.IOException

/** What a failed network read means for the caller: retry, sign in again, or treat the path as gone. */
enum class RemoteErrorKind { NotFound, AuthFailed, ShareNotFound, UntrustedCertificate, ConnectionFailed, Other }

/**
 * Classifies a network failure by walking its cause chain. Specific kinds are looked up before the
 * generic IOException check so a missing file wrapped in a transport error is still reported as missing.
 */
fun classifyRemoteError(error: Throwable): RemoteErrorKind {
    val chain = generateSequence(error) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
    for (cause in chain) {
        specificKind(cause)?.let { return it }
    }
    for (cause in chain) {
        if (cause is IOException) return RemoteErrorKind.ConnectionFailed
    }
    return RemoteErrorKind.Other
}

fun isRemoteNotFound(error: Throwable): Boolean = classifyRemoteError(error) == RemoteErrorKind.NotFound

private fun specificKind(error: Throwable): RemoteErrorKind? = when (error) {
    is SMBApiException -> smbKind(error.status)
    is FileNotFoundException -> RemoteErrorKind.NotFound
    is WebDavAuthException -> RemoteErrorKind.AuthFailed
    is UntrustedCertificateException -> RemoteErrorKind.UntrustedCertificate
    else -> null
}

private fun smbKind(status: NtStatus): RemoteErrorKind? = when (status) {
    NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
    NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
    NtStatus.STATUS_NO_SUCH_FILE,
    NtStatus.STATUS_NOT_A_DIRECTORY,
    NtStatus.STATUS_FILE_DELETED -> RemoteErrorKind.NotFound

    NtStatus.STATUS_LOGON_FAILURE,
    NtStatus.STATUS_ACCESS_DENIED,
    NtStatus.STATUS_PASSWORD_EXPIRED,
    NtStatus.STATUS_ACCOUNT_DISABLED -> RemoteErrorKind.AuthFailed

    NtStatus.STATUS_BAD_NETWORK_NAME,
    NtStatus.STATUS_BAD_NETWORK_PATH -> RemoteErrorKind.ShareNotFound

    else -> null
}

private const val MAX_CAUSE_DEPTH = 16
