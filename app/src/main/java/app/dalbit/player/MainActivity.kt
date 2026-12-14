package app.dalbit.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.dalbit.player.data.CacheHygieneManager
import app.dalbit.player.data.EncryptedCredentialRepository
import app.dalbit.player.data.SmbServerStore
import app.dalbit.player.net.DefaultRemoteClients
import app.dalbit.player.net.NETWORK_SCHEMES
import app.dalbit.player.net.SmbPlaybackManager
import app.dalbit.player.playback.ShaderManager
import app.dalbit.player.playback.LibMpvPlaybackController
import app.dalbit.player.playback.AudioFocusManager
import app.dalbit.player.playback.BecomingNoisyReceiver
import app.dalbit.player.playback.NativeMpv
import app.dalbit.player.playback.PlaybackLibrary
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlayerMediaSession
import app.dalbit.player.playback.PlayerViewModel
import app.dalbit.player.subtitles.LocalSidecars
import app.dalbit.player.subtitles.SidecarCache
import app.dalbit.player.ui.DalbitApp
import app.dalbit.player.ui.NasViewModel
import app.dalbit.player.ui.PipParams
import app.dalbit.player.update.UpdateViewModel
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private companion object {
        /** The subtitle cache is trimmed once per process, not per Activity recreation. */
        var cacheHygieneStarted = false

        const val ACTION_PIP_PLAY = "app.dalbit.player.action.PIP_PLAY"
        const val ACTION_PIP_PAUSE = "app.dalbit.player.action.PIP_PAUSE"
    }

    private lateinit var viewModel: PlayerViewModel
    private lateinit var nasViewModel: NasViewModel
    private lateinit var updateViewModel: UpdateViewModel
    private lateinit var mediaSession: PlayerMediaSession
    private var hostToken = 0L
    private var stopWatchingAudioOutputs: (() -> Unit)? = null
    /** True between onStart and onStop; the media session is active only while the app is visible. */
    private var hostStarted = false
    private var becomingNoisyReceiverRegistered = false
    private val becomingNoisyReceiver by lazy {
        BecomingNoisyReceiver(viewModel::pauseForBecomingNoisy)
    }
    /** PiP play/pause action; registered while the host runs, so it also works inside picture-in-picture. */
    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PIP_PLAY -> viewModel.play()
                ACTION_PIP_PAUSE -> viewModel.pause()
            }
        }
    }
    private var pipActionReceiverRegistered = false
    private val mediaSessionCallbacks = object : PlayerMediaSession.Callbacks {
        override fun play() = viewModel.play()
        override fun pause() = viewModel.pause()
        override fun seekTo(seconds: Double) = viewModel.seekTo(seconds)
        override fun next() = viewModel.playNext()
        override fun previous() = viewModel.playPrevious()
    }
    /** Mirrored into DalbitApp so every overlay can hide while the window is in picture-in-picture. */
    private val inPip = mutableStateOf(false)
    private val stateHandler = Handler(Looper.getMainLooper())
    private val refreshPlaybackState = object : Runnable {
        override fun run() {
            viewModel.refreshPlaybackState()
            stateHandler.postDelayed(this, 250)
        }
    }

    override fun onResume() {
        super.onResume()
        // Back from the unknown-sources settings screen: the update row continues to 설치.
        updateViewModel.onResume()
    }

    override fun onStart() {
        viewModel.startHost(hostToken)
        hostStarted = true
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        becomingNoisyReceiverRegistered = true
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter().apply {
                addAction(ACTION_PIP_PLAY)
                addAction(ACTION_PIP_PAUSE)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        pipActionReceiverRegistered = true
        stateHandler.post(refreshPlaybackState)
        updateMediaSession()
        updatePipParams()
    }

    override fun onPause() {
        // PiP keeps showing the video, so only a real exit takes the last frame here.
        if (!isChangingConfigurations && !isInPictureInPictureMode) viewModel.captureBeforeHidden(hostToken)
        super.onPause()
    }

    override fun onStop() {
        stateHandler.removeCallbacks(refreshPlaybackState)
        if (becomingNoisyReceiverRegistered) {
            unregisterReceiver(becomingNoisyReceiver)
            becomingNoisyReceiverRegistered = false
        }
        if (pipActionReceiverRegistered) {
            unregisterReceiver(pipActionReceiver)
            pipActionReceiverRegistered = false
        }
        hostStarted = false
        viewModel.stopHost(hostToken, isChangingConfigurations)
        // After stopHost: it clears isPlaying, so the session and PiP must read the paused state.
        updateMediaSession()
        updatePipParams()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeMpv.configure(applicationContext)
        val appContext = applicationContext
        val servers = SmbServerStore(appContext)
        val credentials = EncryptedCredentialRepository(appContext)
        val sidecarCache = SidecarCache(File(cacheDir, "subtitles"), NativeMpv.fontsDirectory(appContext))
        val sidecars = LocalSidecars(appContext, sidecarCache)
        val smb = SmbPlaybackManager(servers, credentials, sidecarCache, clientFactory = DefaultRemoteClients)
        val passthrough = app.dalbit.player.playback.PassthroughSupport(appContext)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return (when {
                    modelClass.isAssignableFrom(PlayerViewModel::class.java) -> {
                        val controller = LibMpvPlaybackController()
                        val audioFocus = AudioFocusManager(appContext, controller)
                        val shaders = ShaderManager(appContext, NativeMpv)
                        PlayerViewModel(
                            controller,
                            prepareSmb = smb::prepareSmbStream,
                            closeSmb = smb::release,
                            applyShader = { preset, deband -> shaders.applyShader(preset, deband) },
                            audioFocus = audioFocus,
                            prepareSidecars = sidecars::prepare,
                            importSubtitle = sidecars::import,
                            reencodeSubtitle = { file, charset ->
                                if (file.readUri?.scheme in NETWORK_SCHEMES) smb.reencode(file, charset) else sidecars.reencode(file, charset)
                            },
                            listEpisodes = { uri, name ->
                                if (uri.scheme in NETWORK_SCHEMES) smb.listVideos(uri) else sidecars.listVideos(uri, name)
                            },
                            library = PlaybackLibrary(appContext),
                            thumbnails = app.dalbit.player.playback.ThumbnailStore(File(appContext.cacheDir, "thumbs")),
                            preferences = app.dalbit.player.playback.PlayerPreferences(appContext),
                            mediaKey = { uri -> app.dalbit.player.data.MediaKeys.of(appContext, uri) },
                            passthroughSupported = passthrough::isSupported,
                        )
                    }
                    modelClass.isAssignableFrom(NasViewModel::class.java) -> NasViewModel(servers, credentials, DefaultRemoteClients)
                    modelClass.isAssignableFrom(UpdateViewModel::class.java) -> UpdateViewModel(appContext)
                    else -> throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
                }) as T
            }
        }
        viewModel = ViewModelProvider(this, factory)[PlayerViewModel::class.java]
        nasViewModel = ViewModelProvider(this, factory)[NasViewModel::class.java]
        updateViewModel = ViewModelProvider(this, factory)[UpdateViewModel::class.java]
        hostToken = viewModel.bindHost()
        stopWatchingAudioOutputs = passthrough.watch(viewModel::onAudioOutputsChanged)
        mediaSession = PlayerMediaSession(this, mediaSessionCallbacks)
        inPip.value = isInPictureInPictureMode
        addOnPictureInPictureModeChangedListener { info ->
            inPip.value = info.isInPictureInPictureMode
            // The state collector skips bar changes made while in PiP, so leaving PiP resyncs them.
            if (!info.isInPictureInPictureMode) setSystemBarsVisible(!viewModel.state.value.isPlayerScreen())
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // videoSize arrives after Ready, so the PiP ratio must be refreshed apart from state.
                combine(viewModel.state, viewModel.videoSize) { state, _ -> state }.collect { state ->
                    val isPlaying = (state as? PlaybackState.Ready)?.isPlaying == true
                    if (isPlaying) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    if (state == PlaybackState.Empty) restoreWindowBrightness()
                    updatePipParams()
                }
            }
        }

        // System bars stay hidden only while a video screen is up; the home screen and picture-in-picture keep them.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state
                    .map { it.isPlayerScreen() }
                    .distinctUntilChanged()
                    .collect { onPlayerScreen ->
                        if (!isInPictureInPictureMode) setSystemBarsVisible(!onPlayerScreen)
                    }
            }
        }

        // The session extrapolates position itself, so it only needs the raw values when one of them changes.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.state, viewModel.timeline, viewModel.options, viewModel.episodes) { _, _, _, _ -> }
                    .collect { updateMediaSession() }
            }
        }

        val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(::openMedia)
        }
        // Subtitle MIME types are unreliable on Android (.smi/.ass are often octet-stream).
        val openSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            // Kept so the picked subtitle can be reloaded the next time this video opens.
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Some providers grant only temporary access; the file still loads now.
            }
            viewModel.loadSubtitleFile(uri)
        }
        val openSubtitleFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                viewModel.rescanSidecars()
            }
        }

        setContent {
            DalbitApp(
                viewModel = viewModel,
                nasViewModel = nasViewModel,
                updateViewModel = updateViewModel,
                onOpenVideo = { openDocument.launch(arrayOf("video/*")) },
                onOpenSubtitle = { openSubtitle.launch(arrayOf("*/*")) },
                onAllowSubtitleFolder = { openSubtitleFolder.launch(null) },
                onSurfaceCreated = { surface ->
                    viewModel.attachSurface(hostToken, surface)
                },
                onSurfaceDestroyed = { viewModel.detachSurface(hostToken) },
                onSurfaceResized = { width, height ->
                    viewModel.resizeSurface(hostToken, width, height)
                },
                onToggleFullscreen = ::toggleFullscreen,
                onBrightnessChange = ::setScreenBrightness,
                onVolumeChange = ::setVolumeFraction,
                onVolumeRelative = ::adjustVolume,
                currentVolume = ::currentVolumeFraction,
                currentBrightness = ::currentBrightness,
                inPip = inPip.value,
                onEnterPip = if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) ::enterPip else null,
                onEffectiveThemeChanged = { dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                },
            )
        }

        if (!cacheHygieneStarted) {
            cacheHygieneStarted = true
            lifecycleScope.launch(Dispatchers.IO) {
                CacheHygieneManager(File(cacheDir, "subtitles")).enforceLimit()
            }
        }

        // A recreated Activity (rotation, process restore) still carries the old VIEW intent; it was handled already.
        val incoming = intent
        if (savedInstanceState == null &&
            incoming != null &&
            incoming.action == Intent.ACTION_VIEW &&
            (incoming.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        ) {
            incoming.data?.let(::openMedia)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let(::openMedia)
    }

    private fun toggleFullscreen() {
        // Root-window insets rather than a decorView listener: a listener there bypasses DecorView's own handling.
        val isFullscreen =
            ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(WindowInsetsCompat.Type.systemBars()) == false
        setSystemBarsVisible(isFullscreen)
    }

    private fun setSystemBarsVisible(visible: Boolean) {
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The notification shade or a PiP return can bring the bars back while a video screen stays up.
        if (hasFocus && !isInPictureInPictureMode && ::viewModel.isInitialized &&
            viewModel.state.value.isPlayerScreen()
        ) {
            setSystemBarsVisible(false)
        }
    }

    /** Loading, Ready and Ended are the video screens; Empty and Failed are the home side. */
    private fun PlaybackState.isPlayerScreen(): Boolean =
        this is PlaybackState.Loading || this is PlaybackState.Ready || this is PlaybackState.Ended

    private fun setScreenBrightness(brightness: Float) {
        val lp = window.attributes
        lp.screenBrightness = brightness.coerceIn(0.01f, 1f)
        window.attributes = lp
    }

    /** Window brightness if the player already set one, else the system level, else a safe default. */
    private fun currentBrightness(): Float {
        val windowBrightness = window.attributes.screenBrightness
        if (windowBrightness >= 0f) return windowBrightness.coerceIn(0.01f, 1f)
        val systemLevel = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrNull()
        return systemLevel?.let { (it.toFloat() / 255f).coerceIn(0.01f, 1f) } ?: 0.5f
    }

    /** Back on the home screen the app must stop overriding the system brightness. */
    private fun restoreWindowBrightness() {
        val lp = window.attributes
        if (lp.screenBrightness < 0f) return
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    private fun updateMediaSession() {
        val state = viewModel.state.value
        val timeline = viewModel.timeline.value
        val options = viewModel.options.value
        val episodes = viewModel.episodes.value
        val playing = (state as? PlaybackState.Ready)?.isPlaying == true
        mediaSession.update(
            active = hostStarted && (state is PlaybackState.Ready || state is PlaybackState.Ended),
            playing = playing,
            positionSeconds = timeline.positionSeconds,
            durationSeconds = timeline.durationSeconds,
            speed = options.speed,
            title = (state as? PlaybackState.Ready)?.displayName ?: (state as? PlaybackState.Ended)?.displayName,
            hasPrevious = episodes.previous != null,
            hasNext = episodes.next != null,
        )
    }

    /** Auto-enter only while a video plays; the ratio and the play/pause action are always current. */
    private fun buildPipParams(): PictureInPictureParams {
        val state = viewModel.state.value
        val playing = (state as? PlaybackState.Ready)?.isPlaying == true
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(pipAspectRatio())
            .setAutoEnterEnabled(hostStarted && playing)
        if (state is PlaybackState.Ready || state is PlaybackState.Ended) {
            params.setActions(listOf(pipAction(playing)))
        }
        return params.build()
    }

    private fun updatePipParams() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        setPictureInPictureParams(buildPipParams())
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val state = viewModel.state.value
        if (state is PlaybackState.Ready || state is PlaybackState.Ended) {
            runCatching { enterPictureInPictureMode(buildPipParams()) }
        }
    }

    private fun pipAspectRatio(): Rational {
        val size = viewModel.videoSize.value
        return PipParams.aspectRatio(size?.first, size?.second)
    }

    private fun pipAction(playing: Boolean): RemoteAction {
        val action = if (playing) ACTION_PIP_PAUSE else ACTION_PIP_PLAY
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val label = if (playing) "일시정지" else "재생"
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            if (playing) 2 else 1,
            Intent(action).setPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteAction(Icon.createWithResource(this, icon), label, label, pendingIntent)
    }

    private fun adjustVolume(delta: Float) {
        val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        val direction = if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    /** Absolute volume from a 0..1 drag; the app's own HUD replaces the system one. */
    private fun setVolumeFraction(fraction: Float) {
        val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val index = (fraction.coerceIn(0f, 1f) * max).roundToInt()
        if (index != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        }
    }

    private fun currentVolumeFraction(): Float {
        val audioManager = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return 0f
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0f
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun openMedia(uri: Uri) {
        if (uri.scheme == "content") {
            val readPermission = Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (contentResolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) {
                try {
                    contentResolver.takePersistableUriPermission(uri, readPermission)
                } catch (_: SecurityException) {
                    // Some document providers intentionally do not offer persistable access.
                }
            }
        }
        val persistentAccess = contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        viewModel.openMedia(uri, displayNameFor(uri), persistentAccess)
    }

    private fun displayNameFor(uri: Uri): String {
        // Uri path segments are already decoded, so the network folder file name needs no further decoding.
        if (uri.scheme in NETWORK_SCHEMES || uri.scheme == "http" || uri.scheme == "https") {
            return uri.lastPathSegment ?: uri.toString()
        }
        return runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "선택한 영상"
    }

    override fun onDestroy() {
        stopWatchingAudioOutputs?.invoke()
        if (::mediaSession.isInitialized) mediaSession.close()
        viewModel.retireHost(hostToken)
        super.onDestroy()
    }
}
