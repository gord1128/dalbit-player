package app.dalbit.player.update

import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import java.io.File

/** Starts a full-install PackageInstaller session for a verified APK. */
class ApkInstaller(private val context: Context) {
    private val installer get() = context.packageManager.packageInstaller

    fun canRequestPackageInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Commits the session; its status arrives through [commit]'s broadcast. */
    fun install(apk: File, commit: PendingIntent) {
        abandonSessions()
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("dalbit.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { input -> input.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(commit.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    /** Drops this app's unfinished sessions (an earlier attempt the user walked away from). */
    fun abandonSessions() {
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
    }
}
