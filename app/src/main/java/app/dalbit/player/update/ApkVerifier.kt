package app.dalbit.player.update

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import java.io.File
import java.security.MessageDigest

/** Checks that a downloaded APK is this app, newer, and signed by the installed certificate. */
class ApkVerifier(private val context: Context) {
    sealed interface Result {
        data object Verified : Result
        data class Failure(val message: String) : Result
    }

    fun verify(apk: File): Result {
        val manager = context.packageManager
        val info = manager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return fail(apk, UNREADABLE)
        if (info.packageName != context.packageName) return fail(apk, OTHER_APP)
        val installed = runCatching {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return fail(apk, UNREADABLE)
        if (info.longVersionCode <= installed.longVersionCode) return fail(apk, OLDER)
        val downloaded = info.signingInfo?.apkContentsSigners?.map(::sha256)?.toSet().orEmpty()
        val current = installed.signingInfo?.apkContentsSigners?.map(::sha256)?.toSet().orEmpty()
        if (downloaded.isEmpty() || downloaded != current) return fail(apk, SIGNATURE_MISMATCH)
        return Result.Verified
    }

    private fun fail(apk: File, message: String): Result {
        apk.delete()
        return Result.Failure(message)
    }

    private fun sha256(signature: Signature): String =
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val UNREADABLE = "APK를 읽을 수 없습니다"
        const val OTHER_APP = "다른 앱의 APK입니다"
        const val OLDER = "지금 버전보다 새 버전이 아닙니다"
        const val SIGNATURE_MISMATCH = "서명이 다릅니다"
    }
}
