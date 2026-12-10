package app.dalbit.player.update

/** A published release from the update feed. */
data class ReleaseInfo(
    val version: String,
    val apkUrl: String,
    val apkBytes: Long?,
    val notes: String,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float?) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo) : UpdateState
    data class NeedsPermission(val release: ReleaseInfo) : UpdateState
    data object Installing : UpdateState
    data class Failed(val message: String, val release: ReleaseInfo?) : UpdateState
}
