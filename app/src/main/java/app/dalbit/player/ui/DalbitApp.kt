package app.dalbit.player.ui

import android.view.Surface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dalbit.player.playback.PlaybackState
import app.dalbit.player.playback.PlayerViewModel
import app.dalbit.player.ui.library.PlayerSettingsState
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.resolveDarkTheme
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
    onEnterPip: (() -> Unit)? = null,
    onEffectiveThemeChanged: (Boolean) -> Unit = {},
) {
    val shader by viewModel.shader.collectAsState()
    val shaderFallbackNotice by viewModel.shaderFallbackNotice.collectAsState()
    val deband by viewModel.deband.collectAsState()
    val hardwareDecoding by viewModel.hardwareDecoding.collectAsState()
    val audioPassthrough by viewModel.audioPassthrough.collectAsState()
    val passthroughAvailable by viewModel.passthroughAvailable.collectAsState()
    val preferredAudioLanguage by viewModel.preferredAudioLanguage.collectAsState()
    val preferredSubtitleLanguage by viewModel.preferredSubtitleLanguage.collectAsState()
    val defaultFit by viewModel.defaultFit.collectAsState()
    val controlBarStyle by viewModel.controlBarStyle.collectAsState()
    val sidebarCollapsed by viewModel.sidebarCollapsed.collectAsState()
    val folderSort by viewModel.folderSort.collectAsState()
    val recentSort by viewModel.recentSort.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val autoPlayNext by viewModel.autoPlayNext.collectAsState()
    val debugLog by viewModel.debugLog.collectAsState()
    val loopFile by viewModel.loopFile.collectAsState()
    val state by viewModel.state.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val controlError by viewModel.controlError.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val subtitleFolderAccess by viewModel.subtitleFolderAccess.collectAsState()
    val subtitleControls by viewModel.subtitleControls.collectAsState()
    val subtitleScale by viewModel.subtitleScale.collectAsState()
    val options by viewModel.options.collectAsState()
    val mediaInfo by viewModel.mediaInfo.collectAsState()
    val recent by viewModel.recent.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val episodePlaylist by viewModel.episodePlaylist.collectAsState()
    val chapters by viewModel.chapters.collectAsState()
    val speedBoostActive by viewModel.speedBoostActive.collectAsState()
    val touchLocked by viewModel.touchLocked.collectAsState()
    val skipPrompt by viewModel.skipPrompt.collectAsState()
    val nasServers by nasViewModel.servers.collectAsState()
    val nasPins by nasViewModel.pins.collectAsState()
    val nasBrowser by nasViewModel.browser.collectAsState()
    val nasSaving by nasViewModel.saving.collectAsState()
    val nasSaveVersion by nasViewModel.saveVersion.collectAsState()
    val nasTrustPrompt by nasViewModel.trustPrompt.collectAsState()
    val nasSaveError by nasViewModel.saveError.collectAsState()
    val thumbnailCacheBytes by viewModel.thumbnailCacheBytes.collectAsState()
    val updateState by updateViewModel.state.collectAsState()
    val updateConfirmation by updateViewModel.installConfirmation.collectAsState()
    val videoTransform by viewModel.videoTransform.collectAsState()
    val statsOverlayVisible by viewModel.statsOverlayVisible.collectAsState()
    val autoNextCountdown by viewModel.autoNextCountdown.collectAsState()
    val context = LocalContext.current
    // The system install confirmation starts from the foreground UI, never from the receiver.
    LaunchedEffect(updateConfirmation) {
        val confirmation = updateConfirmation ?: return@LaunchedEffect
        updateViewModel.onConfirmationStarted(runCatching { context.startActivity(confirmation) }.isSuccess)
    }

    val systemDark = isSystemInDarkTheme()
    val onPlayerScreen =
        state is PlaybackState.Loading || state is PlaybackState.Ready || state is PlaybackState.Ended
    val effectiveDark = resolveDarkTheme(themeMode, systemDark, onPlayerScreen)
    LaunchedEffect(effectiveDark) {
        onEffectiveThemeChanged(effectiveDark)
    }

    DalbitTheme(darkTheme = effectiveDark) {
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
                onHideRecent = viewModel::hideRecent,
                onRestoreRecent = viewModel::restoreRecent,
                nasServers = nasServers,
                nasBrowser = nasBrowser,
                onNasOpenServer = nasViewModel::openServer,
                onNasSaveServer = nasViewModel::saveServer,
                onNasRemoveServer = nasViewModel::removeServer,
                onNasOpenFolder = nasViewModel::openFolder,
                onNasGoUp = nasViewModel::goUp,
                onNasOpenPath = nasViewModel::openPath,
                onNasTogglePin = nasViewModel::togglePin,
                onNasOpenPin = nasViewModel::openServerAt,
                onNasRemovePin = nasViewModel::removePin,
                onNasRestorePin = nasViewModel::addPin,
                nasPins = nasPins,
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
                onSelectSecondarySubTrack = viewModel::selectSecondarySubtitle,
                subtitleScale = subtitleScale,
                onSubtitleScaleChange = viewModel::setSubtitleScale,
                hasPrevious = episodes.previous != null,
                hasNext = episodes.next != null,
                onPrevious = viewModel::playPrevious,
                onNext = viewModel::playNext,
                episodePlaylist = episodePlaylist,
                chapters = chapters,
                onSelectEpisode = viewModel::openEpisode,
                controlBarStyle = controlBarStyle,
                sidebarCollapsed = sidebarCollapsed,
                onToggleSidebarCollapsed = { viewModel.setSidebarCollapsed(!sidebarCollapsed) },
                folderSort = folderSort,
                onSelectFolderSort = viewModel::setFolderSort,
                recentSort = recentSort,
                onSelectRecentSort = viewModel::selectRecentSort,
                speedBoostActive = speedBoostActive,
                onSpeedBoostChange = { boosting ->
                    if (boosting) viewModel.startSpeedBoost() else viewModel.endSpeedBoost()
                },
                inPip = inPip,
                onEnterPip = onEnterPip,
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
                playerSettings = PlayerSettingsState(
                    shader = shader,
                    deband = deband,
                    defaultFit = defaultFit,
                    hardwareDecoding = hardwareDecoding,
                    audioPassthrough = audioPassthrough,
                    passthroughAvailable = passthroughAvailable,
                    preferredAudioLanguage = preferredAudioLanguage,
                    preferredSubtitleLanguage = preferredSubtitleLanguage,
                    subtitleScale = subtitleScale,
                    autoPlayNext = autoPlayNext,
                    controlBarStyle = controlBarStyle,
                    themeMode = themeMode,
                    debugLog = debugLog,
                    loopFile = loopFile,
                    logText = viewModel::debugLogText,
                    onSelectShader = viewModel::selectShader,
                    onToggleDeband = viewModel::setDeband,
                    onSelectDefaultFit = viewModel::setDefaultFit,
                    onToggleHardwareDecoding = viewModel::setHardwareDecoding,
                    onToggleAudioPassthrough = viewModel::setAudioPassthrough,
                    onSelectAudioLanguage = viewModel::setPreferredAudioLanguage,
                    onSelectSubtitleLanguage = viewModel::setPreferredSubtitleLanguage,
                    onSubtitleScaleChange = viewModel::setSubtitleScale,
                    onToggleAutoPlayNext = viewModel::setAutoPlayNext,
                    onSelectControlBarStyle = viewModel::setControlBarStyle,
                    onSelectThemeMode = viewModel::setThemeMode,
                    onToggleDebugLog = viewModel::setDebugLog,
                    onClearLog = viewModel::clearDebugLog,
                    onToggleLoopFile = viewModel::setLoopFile,
                ),
                spdifOutput = viewModel::isSpdifOutput,
                videoTransform = videoTransform,
                videoArea = viewModel::videoAreaSize,
                onVideoTransform = viewModel::setVideoTransform,
                onResetVideoTransform = viewModel::resetVideoTransform,
                statsOverlayVisible = statsOverlayVisible,
                onToggleStatsOverlay = viewModel::setStatsOverlayVisible,
                autoNextCountdown = autoNextCountdown,
                onPlayNextNow = viewModel::playNextNow,
                onCancelAutoNext = viewModel::cancelAutoNext,
            )
        }
    }
}
