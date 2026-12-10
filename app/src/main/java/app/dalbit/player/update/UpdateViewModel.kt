package app.dalbit.player.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dalbit.player.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DOWNLOAD_FAILED = "다운로드에 실패했습니다"
private const val APK_MISSING = "설치할 APK가 없습니다"
private const val INSTALL_FAILED = "설치를 시작할 수 없습니다"

/** Manual update flow: check the GitHub release feed, download, verify, install. */
class UpdateViewModel(
    context: Context,
    private val feed: FeedFetcher = HttpFeedFetcher(),
    private val downloader: UpdateDownloader = UpdateDownloader(context.cacheDir),
    private val verifier: ApkVerifier = ApkVerifier(context),
    private val installer: ApkInstaller = ApkInstaller(context),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val context = context.applicationContext

    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    /** versionName as shown in 버전, build suffix included. */
    val installedVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    /** One check/download/install at a time; a second call while busy is ignored. */
    private val busy = AtomicBoolean(false)
    private var installRelease: ReleaseInfo? = null

    init {
        viewModelScope.launch(io) { runCatching { downloader.clear() } }
        viewModelScope.launch {
            UpdateInstallEvents.cancelled.collect {
                val release = installRelease
                if (release != null && mutableState.value == UpdateState.Installing) {
                    mutableState.value = UpdateState.ReadyToInstall(release)
                }
            }
        }
        viewModelScope.launch {
            UpdateInstallEvents.messages.collect { message ->
                if (mutableState.value == UpdateState.Installing) {
                    mutableState.value = UpdateState.Failed(message, installRelease)
                }
            }
        }
    }

    /** System install confirmation for the foreground activity to start; see [onConfirmationStarted]. */
    val installConfirmation: StateFlow<Intent?> = UpdateInstallEvents.confirmation.asStateFlow()

    /** The activity took the pending confirmation; [started] false means the system refused to show it. */
    fun onConfirmationStarted(started: Boolean) {
        UpdateInstallEvents.confirmation.value = null
        if (!started) cancelInstall()
    }

    /** Leaves 설치 중 (e.g. the confirmation was left open in the background): drops the session. */
    fun cancelInstall() {
        val release = installRelease ?: return
        if (mutableState.value != UpdateState.Installing) return
        UpdateInstallEvents.confirmation.value = null
        runCatching { installer.abandonSessions() }
        mutableState.value = UpdateState.ReadyToInstall(release)
    }

    /** Back from the unknown-sources screen: continue once installs are allowed. */
    fun onResume() {
        val current = mutableState.value
        if (current is UpdateState.NeedsPermission && installer.canRequestPackageInstalls()) {
            mutableState.value = UpdateState.ReadyToInstall(current.release)
        }
    }

    fun check() {
        if (mutableState.value == UpdateState.Installing) return
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                checkOnce()
            } finally {
                busy.set(false)
            }
        }
    }

    /** Suspended form of [check], so tests can run it without a main looper. */
    internal suspend fun checkOnce() {
        mutableState.value = UpdateState.Checking
        val response = withContext(io) {
            runCatching { feed.fetch(BuildConfig.UPDATE_FEED_URL) }
                .getOrElse { FeedResponse.Failure(UpdateFeed.CHECK_FAILED) }
        }
        mutableState.value = when (response) {
            FeedResponse.NotFound -> UpdateState.UpToDate
            is FeedResponse.Failure -> UpdateState.Failed(response.message, null)
            is FeedResponse.Body -> releaseState(response.json)
        }
    }

    private fun releaseState(json: String): UpdateState = when (val parsed = UpdateFeed.parse(json)) {
        is UpdateFeed.Parsed.Release -> {
            val available = UpdateFeed.parts(parsed.info.version)
            val installed = UpdateFeed.parts(UpdateFeed.stripBuildSuffix(installedVersion)).orEmpty()
            when {
                available == null -> UpdateState.Failed(UpdateFeed.INVALID_VERSION, null)
                UpdateFeed.isNewer(available, installed) -> UpdateState.Available(parsed.info)
                else -> UpdateState.UpToDate
            }
        }
        UpdateFeed.Parsed.NoApk -> UpdateState.Failed(UpdateFeed.NO_APK, null)
        is UpdateFeed.Parsed.Invalid -> UpdateState.Failed(parsed.message, null)
    }

    fun download() {
        val release = when (val current = mutableState.value) {
            is UpdateState.Available -> current.release
            is UpdateState.Failed -> current.release ?: return
            else -> return
        }
        if (!busy.compareAndSet(false, true)) return
        mutableState.value = UpdateState.Downloading(release, null)
        viewModelScope.launch {
            try {
                val file = withContext(io) {
                    downloader.download(release.apkUrl, release.apkBytes) { progress ->
                        mutableState.value = UpdateState.Downloading(release, progress)
                    }
                }
                val result = withContext(io) {
                    runCatching { verifier.verify(file) }
                        .getOrElse { ApkVerifier.Result.Failure(ApkVerifier.UNREADABLE) }
                }
                mutableState.value = when (result) {
                    ApkVerifier.Result.Verified -> UpdateState.ReadyToInstall(release)
                    is ApkVerifier.Result.Failure -> UpdateState.Failed(result.message, release)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.value = UpdateState.Failed(DOWNLOAD_FAILED, release)
            } finally {
                busy.set(false)
            }
        }
    }

    fun install() {
        val release = when (val current = mutableState.value) {
            is UpdateState.ReadyToInstall -> current.release
            is UpdateState.NeedsPermission -> current.release
            else -> return
        }
        if (!installer.canRequestPackageInstalls()) {
            mutableState.value = UpdateState.NeedsPermission(release)
            return
        }
        if (!busy.compareAndSet(false, true)) return
        installRelease = release
        mutableState.value = UpdateState.Installing
        viewModelScope.launch {
            try {
                val apk = downloader.target
                if (!apk.isFile) {
                    mutableState.value = UpdateState.Failed(APK_MISSING, release)
                    return@launch
                }
                withContext(io) { installer.install(apk, installPendingIntent()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.value = UpdateState.Failed(INSTALL_FAILED, release)
            } finally {
                busy.set(false)
            }
        }
    }

    /** Unknown-sources screen for this package; the user returns and taps 설치 again. */
    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    private fun installPendingIntent(): PendingIntent {
        val intent = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
