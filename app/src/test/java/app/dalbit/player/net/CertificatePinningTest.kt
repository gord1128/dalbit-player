package app.dalbit.player.net

import java.io.ByteArrayInputStream
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificatePinningTest {

    private val cert: X509Certificate = CertificateFactory.getInstance("X.509").run {
        generateCertificate(ByteArrayInputStream(SELF_SIGNED_PEM.toByteArray())) as X509Certificate
    }

    private val pin = CertificatePinning.sha256(cert)

    private fun untrusted(chain: Array<X509Certificate>, pinnedSha256: String, systemOk: Boolean, hostnameOk: Boolean) =
        assertThrows(UntrustedCertificateException::class.java) {
            evaluateTrust(chain, pinnedSha256, systemOk, hostnameOk)
        }

    @Test
    fun `sha256 is uppercase hex without separators`() {
        assertEquals(
            "726F2F4093547AFA0ECDDA0F33990C463158BFF17A3DBA0C0D526D1719A56EA7",
            pin,
        )
    }

    @Test
    fun `display format separates every byte with colons`() {
        assertEquals(
            "72:6F:2F:40:93:54:7A:FA:0E:CD:DA:0F:33:99:0C:46:31:58:BF:F1:7A:3D:BA:0C:0D:52:6D:17:19:A5:6E:A7",
            CertificatePinning.formatForDisplay(pin),
        )
    }

    @Test
    fun `system trusted chain for a matching hostname passes without a pin`() {
        evaluateTrust(arrayOf(cert), "", systemOk = true, hostnameOk = true)
    }

    @Test
    fun `pinned fingerprint passes even when the system rejects it`() {
        evaluateTrust(arrayOf(cert), pin, systemOk = false, hostnameOk = false)
    }

    @Test
    fun `pin mismatch still passes when the system accepts the hostname`() {
        evaluateTrust(arrayOf(cert), "DEADBEEF", systemOk = true, hostnameOk = true)
    }

    @Test
    fun `system trusted certificate with a mismatched hostname is a new certificate`() {
        val error = untrusted(arrayOf(cert), "", systemOk = true, hostnameOk = false)

        assertFalse(error.pinMismatch)
    }

    @Test
    fun `untrusted certificate without a pin is reported as new`() {
        val error = untrusted(arrayOf(cert), "", systemOk = false, hostnameOk = true)

        assertEquals(pin, error.sha256)
        assertEquals(cert.subjectX500Principal.name, error.subject)
        assertEquals(cert.notAfter.time, error.notAfter)
        assertFalse(error.pinMismatch)
    }

    @Test
    fun `untrusted certificate with another fingerprint is reported as changed`() {
        val error = untrusted(arrayOf(cert), "DEADBEEF", systemOk = false, hostnameOk = true)

        assertTrue(error.pinMismatch)
    }

    @Test
    fun `empty chain is a certificate exception`() {
        assertThrows(CertificateException::class.java) {
            evaluateTrust(emptyArray(), pin, systemOk = true, hostnameOk = true)
        }
    }
}

private const val SELF_SIGNED_PEM = """-----BEGIN CERTIFICATE-----
MIIDEDCCAfigAwIBAgIUFyfs0FniyAsJJc9YTH+N+xrbnqswDQYJKoZIhvcNAQEL
BQAwGjEYMBYGA1UEAwwPZGFsYml0LXRlc3QtbmFzMB4XDTI2MTIwOTEyNDMzMloX
DTI3MDEwODEyNDMzMlowGjEYMBYGA1UEAwwPZGFsYml0LXRlc3QtbmFzMIIBIjAN
BgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApWr2tyQsWvxzVzASbL5XnskCb4ve
KQT7Vg3/JLlSxq2KFGG44KwOn/baxG57alw+wf8esXM1rZylPTSQPTCyWlsxV8/K
Im2cuYs1Cyd6gLWmCHu58NYhTv3IsdYKdJux33k6HTrrhGYHLipDq3vlnQS8/AuA
orPBqcjX4Ck+cjHdgXIiQUbVXHUJrB09E9cLoOr7ZrGa3UJK6WvPyKka8l5YudCb
lmSuh4QFVHsmgPTYLbPb0V03vz9VdkaMU0Rsn5bIUTIGcewRSJonEt6CbM2rDB3j
w2jnl4AzU1tFNBmuURoTNThVf3Hc1nvxOuACWVWCl4qrxiHKTR3MQcQy9QIDAQAB
o04wTDAdBgNVHQ4EFgQUTLJcKv4TwIjBcpkgKp/QoavEVhwwDwYDVR0TAQH/BAUw
AwEB/zAaBgNVHREEEzARgg9kYWxiaXQtdGVzdC1uYXMwDQYJKoZIhvcNAQELBQAD
ggEBAJwnzznlRQhx1xwcwd2gVatkKquBIM/fePJQyTsV2loQDarywtn/ltsm+PxK
x0ZuO9QVx5ouO0zmmCHitRDsqWvdO2ztr9XNJ4RHh7pFWJHR7vxsiYyCoUpJUAws
8XseUii397RKJYO7nxjuJgxwoWpkHmne1J29J/fwVt7w/ebhZM9lbpPoTD4ll7sO
jKQoE3QnujRw/C3zK3la3SjApa0+ToX9Fz+tic+S3GnJS9i8CX+UGsTlCYu8klGZ
s9RP6IOXoAlyIPHjzU8HDFBNhT7C919dxNpLi3kJTC1JfqiiSyEvC1K8mLDeNiVk
7m2qsdj8zl90kBDmpk68ukOcwIg=
-----END CERTIFICATE-----"""
