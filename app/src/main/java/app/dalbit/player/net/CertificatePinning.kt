package app.dalbit.player.net

import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale

/** Thrown when neither the system trust store nor the pinned fingerprint accepts the server certificate. */
class UntrustedCertificateException(
    val sha256: String,
    val subject: String,
    val notAfter: Long,
    val pinMismatch: Boolean,
) : IOException("untrusted certificate")

object CertificatePinning {

    /** SHA-256 of the certificate DER as uppercase hex without separators. */
    fun sha256(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return buildString(digest.size * 2) {
            for (byte in digest) append(String.format(Locale.ROOT, "%02X", byte))
        }
    }

    /** Display form "AB:CD:EF...". */
    fun formatForDisplay(sha256: String): String = sha256.chunked(2).joinToString(":")
}

/**
 * Accepts a chain that the pinned leaf fingerprint matches, or one that the system trust store
 * accepted for a matching hostname. Without a pin the certificate is reported as new
 * ([UntrustedCertificateException.pinMismatch] = false); a different pin reports a changed
 * certificate (true).
 */
internal fun evaluateTrust(
    chain: Array<X509Certificate>,
    pinnedSha256: String,
    systemOk: Boolean,
    hostnameOk: Boolean,
) {
    if (chain.isEmpty()) throw CertificateException("empty certificate chain")
    val leaf = chain[0]
    val sha256 = CertificatePinning.sha256(leaf)
    if (pinnedSha256.isNotEmpty() && sha256.equals(pinnedSha256, ignoreCase = true)) return
    if (systemOk && hostnameOk) return
    throw UntrustedCertificateException(
        sha256 = sha256,
        subject = leaf.subjectX500Principal.name,
        notAfter = leaf.notAfter.time,
        pinMismatch = pinnedSha256.isNotEmpty(),
    )
}
