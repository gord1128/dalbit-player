package app.dalbit.player.ui

import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dalbit.player.playback.PlayerViewModel
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.update.UpdateViewModel

@Composable
fun DalbitApp(
    viewModel: PlayerViewModel,
    nasViewModel: NasViewModel,
    updateViewModel: UpdateViewModel,
    onOpenVideo: () -> Unit,
    onOpenSubtitle: () -> Unit,
    onAllowSubtitleFolder: () -> Unit,
    onSurfaceCreated: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onSurfaceResized: (Int, Int) -> Unit,
    onToggleFullscreen: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
    currentVolume: () -> Float = { 1.0f },
    currentBrightness: () -> Float = { 0.7f },
    /** The window is in picture-in-picture, so every overlay must stay out of the way. */
    inPip: Boolean = false,
) {
    val shader by viewModel.shader.collectAsState()
    val shaderFallbackNotice by viewModel.shaderFallbackNotice.collectAsState()
    val deband by viewModel.deband.collectAsState()
    val state by viewModel.state.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val controlError by viewModel.controlError.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val subtitleFolderAccess by viewModel.subtitleFolderAccess.collectAsState()
    val subtitleControls by viewModel.subtitleControls.collectAsState()
    val options by viewModel.options.collectAsState()
    val mediaInfo by viewModel.mediaInfo.collectAsState()
    val recent by viewModel.recent.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val touchLocked by viewModel.touchLocked.collectAsState()
    val skipPrompt by viewModel.skipPrompt.collectAsState()
    val nasServers by nasViewModel.servers.collectAsState()
    val nasBrowser by nasViewModel.browser.collectAsState()
    val nasSaving by nasViewModel.saving.collectAsState()
    val nasSaveVersion by nasViewModel.saveVersion.collectAsState()
    val nasTrustPrompt by nasViewModel.trustPrompt.collectAsState()
    val nasSaveError by nasViewModel.saveError.collectAsState()
    val thumbnailCacheBytes by viewModel.thumbnailCacheBytes.collectAsState()
    val updateState by updateViewModel.state.collectAsState()
    val updateConfirmation by updateViewModel.installConfirmation.collectAsState()
    val context = LocalContext.current
    // The system install confirmation starts from the foreground UI, never from the receiver.
    LaunchedEffect(updateConfirmation) {
        val confirmation = updateConfirmation ?: return@LaunchedEffect
        updateViewModel.onConfirmationStarted(runCatching { context.startActivity(confirmation) }.isSuccess)
    }

    DalbitTheme {
        Box(Modifier.fillMaxSize()) {
            VideoSurface(
                onSurfaceCreated = onSurfaceCreated,
                onSurfaceDestroyed = onSurfaceDestroyed,
                onSurfaceResized = onSurfaceResized,
                modifier = Modifier.fillMaxSize(),
            )
            HomeScreen(
                state = state,
                options = options,
                mediaInfo = mediaInfo,
                recent = recent,
                onOpenVideo = onOpenVideo,
                onCloseMedia = viewModel::closeMedia,
                onOpenRecent = viewModel::openRecent,
                onRemoveRecent = viewModel::removeRecent,
                nasServers = nasServers,
                nasBrowser = nasBrowser,
                onNasOpenServer = nasViewModel::openServer,
                onNasSaveServer = nasViewModel::saveServer,
                onNasRemoveServer = nasViewModel::removeServer,
                onNasOpenFolder = nasViewModel::openFolder,
                onNasGoUp = nasViewModel::goUp,
                onNasClose = nasViewModel::closeBrowser,
                onNasOpenVideo = { uri, name -> viewModel.openMedia(uri, name, persistentAccess = true) },
                nasSaving = nasSaving,
                nasSaveVersion = nasSaveVersion,
                nasTrustPrompt = nasTrustPrompt,
                nasSaveError = nasSaveError,
                onNasTrustCertificate = nasViewModel::trustCertificate,
                onNasDismissTrust = nasViewModel::dismissTrust,
                onNasDismissSaveError = nasViewModel::dismissSaveError,
                currentShader = shader,
                onSelectShader = viewModel::selectShader,
                shaderFallbackNotice = shaderFallbackNotice,
                debandEnabled = deband,
                onToggleDeband = viewModel::setDeband,
                onTogglePlayback = viewModel::togglePlayback,
                timeline = timeline,
                onSeekTo = viewModel::seekTo,
                onReplay = viewModel::replay,
                controlError = controlError,
                onDismissError = viewModel::dismissControlError,
                onSubtitlePositionChange = viewModel::setSubtitlePosition,
                onToggleFullscreen = onToggleFullscreen,
                onToggleSubtitles = viewModel::toggleSubtitles,
                onCycleFit = viewModel::cycleFit,
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                currentVolume = currentVolume,
                onVolumeRelative = onVolumeRelative,
                onSelectSpeed = viewModel::setSpeed,
                onAudioDelayChange = viewModel::setAudioDelay,
                onVolumePercentChange = viewModel::setVolume,
                onRefreshMediaInfo = viewModel::refreshMediaInfo,
                audioTracks = tracks.filter { it.type == "audio" },
                onSelectAudioTrack = viewModel::selectAudioTrack,
                subTracks = tracks.filter { it.type == "sub" },
                onSelectSubTrack = viewModel::selectSubtitleTrack,
                onOpenSubtitle = onOpenSubtitle,
                subtitleFolderAccess = subtitleFolderAccess,
                onAllowSubtitleFolder = onAllowSubtitleFolder,
                subtitleControls = subtitleControls,
                onSubDelayChange = viewModel::setSubtitleDelay,
                onSelectEncoding = viewModel::setSubtitleEncoding,
                hasPrevious = episodes.previous != null,
                hasNext = episodes.next != null,
                onPrevious = viewModel::playPrevious,
                onNext = viewModel::playNext,
                inPip = inPip,
                currentBrightness = currentBrightness,
                touchLocked = touchLocked,
                onSetTouchLocked = viewModel::setTouchLocked,
                skipPrompt = skipPrompt,
                onSkipOpening = viewModel::skipOpening,
                onNasRetry = nasViewModel::retry,
                thumbnailCacheBytes = thumbnailCacheBytes,
                onClearThumbnails = viewModel::clearThumbnails,
                updateState = updateState,
                onCheckUpdate = updateViewModel::check,
                onDownloadUpdate = updateViewModel::download,
                onInstallUpdate = updateViewModel::install,
                onOpenInstallPermission = { runCatching { context.startActivity(updateViewModel.installPermissionIntent()) } },
                onCancelUpdateInstall = updateViewModel::cancelInstall,
                onSelectFit = viewModel::setFit,
            )
        }
    }
}
