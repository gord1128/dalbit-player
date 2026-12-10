package app.dalbit.player.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Receives PackageInstaller session status; success replaces the process. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmation != null) {
                    UpdateInstallEvents.confirmation.value = confirmation
                } else {
                    UpdateInstallEvents.messages.tryEmit(INSTALL_FAILED)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateInstallEvents.cancelled.tryEmit(Unit)
            else -> UpdateInstallEvents.messages.tryEmit(messageFor(status))
        }
    }

    private companion object {
        const val INSTALL_FAILED = "설치에 실패했습니다"

        /** The system's EXTRA_STATUS_MESSAGE is English developer text; users get these instead. */
        fun messageFor(status: Int): String = when (status) {
            PackageInstaller.STATUS_FAILURE_STORAGE -> "저장 공간이 부족해 설치하지 못했습니다"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "설치된 앱과 충돌해 설치하지 못했습니다"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "이 기기와 호환되지 않는 APK입니다"
            PackageInstaller.STATUS_FAILURE_INVALID -> "APK가 올바르지 않습니다"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "기기 정책이 설치를 막았습니다"
            else -> INSTALL_FAILED
        }
    }
}
