package app.dalbit.player.net

import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2MessageCommandCode
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.protocol.transport.TransportException
import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteErrorsTest {

    private fun smb(status: NtStatus): Throwable = SMBApiException(
        status.value,
        SMB2MessageCommandCode.SMB2_CREATE,
        status.name,
        null
    )

    @Test
    fun `missing file is not found`() {
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(FileNotFoundException("gone")))
        assertTrue(isRemoteNotFound(FileNotFoundException("gone")))
    }

    @Test
    fun `nested cause chain keeps the specific kind`() {
        val error = IOException("transport", RuntimeException("read", FileNotFoundException("gone")))
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(error))
        assertTrue(isRemoteNotFound(error))
    }

    @Test
    fun `io failure is a connection failure`() {
        assertEquals(RemoteErrorKind.ConnectionFailed, classifyRemoteError(IOException("reset")))
        assertEquals(RemoteErrorKind.ConnectionFailed, classifyRemoteError(TransportException("reset")))
        assertFalse(isRemoteNotFound(IOException("reset")))
    }

    @Test
    fun `smb statuses map to kinds`() {
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(smb(NtStatus.STATUS_OBJECT_NAME_NOT_FOUND)))
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(smb(NtStatus.STATUS_OBJECT_PATH_NOT_FOUND)))
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(smb(NtStatus.STATUS_NO_SUCH_FILE)))
        assertEquals(RemoteErrorKind.NotFound, classifyRemoteError(smb(NtStatus.STATUS_NOT_A_DIRECTORY)))
        assertEquals(RemoteErrorKind.AuthFailed, classifyRemoteError(smb(NtStatus.STATUS_LOGON_FAILURE)))
        assertEquals(RemoteErrorKind.AuthFailed, classifyRemoteError(smb(NtStatus.STATUS_ACCESS_DENIED)))
        assertEquals(RemoteErrorKind.AuthFailed, classifyRemoteError(smb(NtStatus.STATUS_PASSWORD_EXPIRED)))
        assertEquals(RemoteErrorKind.AuthFailed, classifyRemoteError(smb(NtStatus.STATUS_ACCOUNT_DISABLED)))
        assertEquals(RemoteErrorKind.ShareNotFound, classifyRemoteError(smb(NtStatus.STATUS_BAD_NETWORK_NAME)))
        assertEquals(RemoteErrorKind.ShareNotFound, classifyRemoteError(smb(NtStatus.STATUS_BAD_NETWORK_PATH)))
        assertEquals(RemoteErrorKind.Other, classifyRemoteError(smb(NtStatus.STATUS_OBJECT_NAME_COLLISION)))
    }

    @Test
    fun `webdav failures map to kinds`() {
        assertEquals(RemoteErrorKind.AuthFailed, classifyRemoteError(WebDavAuthException()))
        assertEquals(
            RemoteErrorKind.UntrustedCertificate,
            classifyRemoteError(UntrustedCertificateException("AB12", "CN=nas", 0L, pinMismatch = false))
        )
    }

    @Test
    fun `unknown failure is other`() {
        assertEquals(RemoteErrorKind.Other, classifyRemoteError(IllegalStateException("boom")))
        assertFalse(isRemoteNotFound(IllegalStateException("boom")))
    }
}
