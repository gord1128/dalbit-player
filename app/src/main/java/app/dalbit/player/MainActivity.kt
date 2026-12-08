package app.dalbit.player

import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import app.dalbit.player.net.SmbClient
import app.dalbit.player.net.SmbPlaybackManager
import app.dalbit.player.playback.ShaderManager
import app.dalbit.player.playback.LibMpvPlaybackController
import app.dalbit.player.playback.AudioFocusManager
import app.dalbit.player.playback.BecomingNoisyReceiver
import app.dalbit.player.playback.NativeMpv
import app.dalbit.player.playback.PlaybackLibrary
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlayerViewModel
import app.dalbit.player.subtitles.LocalSidecars
import app.dalbit.player.subtitles.SidecarCache
import app.dalbit.player.ui.DalbitApp
import app.dalbit.player.ui.NasViewModel
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private companion object {
        /** The subtitle cache is trimmed once per process, not per Activity recreation. */
        var cacheHygieneStarted = false
    }

    private lateinit var viewModel: PlayerViewModel
    private lateinit var nasViewModel: NasViewModel
    private var hostToken = 0L
    private var becomingNoisyReceiverRegistered = false
    private val becomingNoisyReceiver by lazy {
        BecomingNoisyReceiver(viewModel::pauseForBecomingNoisy)
    }
    private val stateHandler = Handler(Looper.getMainLooper())
    private val refreshPlaybackState = object : Runnable {
        override fun run() {
            viewModel.refreshPlaybackState()
            stateHandler.postDelayed(this, 250)
        }
    }

    override fun onStart() {
        viewModel.startHost(hostToken)
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        becomingNoisyReceiverRegistered = true
        stateHandler.post(refreshPlaybackState)
    }

    override fun onStop() {
        stateHandler.removeCallbacks(refreshPlaybackState)
        if (becomingNoisyReceiverRegistered) {
            unregisterReceiver(becomingNoisyReceiver)
            becomingNoisyReceiverRegistered = false
        }
        viewModel.stopHost(hostToken, isChangingConfigurations)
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
        val smb = SmbPlaybackManager(servers, credentials, sidecarCache)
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
                                if (file.readUri?.scheme == "smb") smb.reencode(file, charset) else sidecars.reencode(file, charset)
                            },
                            listEpisodes = { uri, name ->
                                if (uri.scheme == "smb") smb.listVideos(uri) else sidecars.listVideos(uri, name)
                            },
                            library = PlaybackLibrary(appContext),
                            mediaKey = { uri -> app.dalbit.player.data.MediaKeys.of(appContext, uri) },
                        )
                    }
                    modelClass.isAssignableFrom(NasViewModel::class.java) -> NasViewModel(servers, credentials) { SmbClient(it) }
                    else -> throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
                }) as T
            }
        }
        viewModel = ViewModelProvider(this, factory)[PlayerViewModel::class.java]
        nasViewModel = ViewModelProvider(this, factory)[NasViewModel::class.java]
        hostToken = viewModel.bindHost()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val isPlaying = (state as? PlaybackState.Ready)?.isPlaying == true
                    if (isPlaying) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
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
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        val isFullscreen = (window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0
        if (isFullscreen) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun setScreenBrightness(brightness: Float) {
        val lp = window.attributes
        lp.screenBrightness = brightness.coerceIn(0.01f, 1f)
        window.attributes = lp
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
        // Uri path segments are already decoded, so the SMB file name needs no further decoding.
        if (uri.scheme == "smb" || uri.scheme == "http" || uri.scheme == "https") {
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
        viewModel.retireHost(hostToken)
        super.onDestroy()
    }
}
