package app.dalbit.player.playback

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PlayerViewModelTest {
    @Test
    fun `prepared SMB stream preserves display URI and attaches subtitles only after playback begins`() {
        val controller = FakePlaybackController()
        val source = Uri.parse("smb://nas/Storage/movie.mkv")
        val proxy = Uri.parse("http://127.0.0.1:8920/stream?path=movie.mkv")
        val subtitle = app.dalbit.player.subtitles.SidecarFile(
            java.io.File("/cache/movie.smi"), "smb://nas/Storage/movie.smi", Uri.parse("smb://nas/Storage/movie.smi"))
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
            app.dalbit.player.net.SmbStreamResult(proxy, listOf(subtitle))
        })
        viewModel.openMedia(source, "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf(proxy), controller.loadedUris)
        assertEquals(emptyList<String>(), controller.subtitles)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(source, "movie.mkv", true), viewModel.state.value)
        assertEquals(listOf("/cache/movie.smi"), controller.subtitles)
        viewModel.refreshPlaybackState()
        assertEquals(1, controller.subtitles.size)
    }

    @Test
    fun `SMB preparation failure does not leave the screen loading or reach native playback`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ -> throw java.io.IOException("auth") })
        viewModel.openMedia(Uri.parse("smb://nas/Storage/movie.mkv"), "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        org.junit.Assert.assertTrue(viewModel.state.value is PlaybackState.Failed)
        assertEquals(emptyList<Uri>(), controller.loadedUris)
    }

    @Test
    fun `a missing network folder setup is explained on the failure screen`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
            throw app.dalbit.player.net.SmbSetupException("네트워크 폴더 비밀번호가 없습니다")
        })
        val uri = Uri.parse("smb://nas/Storage/movie.mkv")
        viewModel.openMedia(uri, "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(PlaybackState.Failed(uri, "movie.mkv", "네트워크 폴더 비밀번호가 없습니다"), viewModel.state.value)
    }

    @Test
    fun `webdav media is prepared through the network stream`() {
        val controller = FakePlaybackController()
        val proxy = Uri.parse("http://127.0.0.1:8920/token/davs/nas%3A5006/video/anime/ep01.mkv")
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
            app.dalbit.player.net.SmbStreamResult(proxy, emptyList())
        })
        val source = Uri.parse("davs://nas:5006/video/anime/ep01.mkv")
        viewModel.openMedia(source, "ep01.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(listOf(proxy), controller.loadedUris)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(source, "ep01.mkv", true), viewModel.state.value)
    }

    @Test
    fun `dav without a stream preparer explains the missing network connection`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("dav://nas:5005/video/ep01.mkv")
        viewModel.openMedia(uri, "ep01.mkv")
        assertEquals(PlaybackState.Failed(uri, "ep01.mkv", "네트워크 폴더에 연결할 수 없습니다"), viewModel.state.value)
        assertEquals(emptyList<Uri>(), controller.loadedUris)
    }

    @Test
    fun `the info tab labels the network folder protocol`() {
        fun sourceLabel(uri: String): String? {
            val controller = FakePlaybackController()
            val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
                app.dalbit.player.net.SmbStreamResult(Uri.parse("http://127.0.0.1:8920/token/x.mkv"), emptyList())
            })
            viewModel.openMedia(Uri.parse(uri), "ep01.mkv")
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            controller.status = PlaybackStatus.Playing
            viewModel.refreshPlaybackState()
            viewModel.refreshMediaInfo()
            return viewModel.mediaInfo.value?.source
        }
        assertEquals("네트워크 폴더 (SMB)", sourceLabel("smb://nas/Storage/ep01.mkv"))
        assertEquals("네트워크 폴더 (WebDAV)", sourceLabel("davs://nas:5006/video/ep01.mkv"))
    }

    @Test
    fun `episode navigation finds the current video by name when the folder lists other URIs`() {
        val controller = FakePlaybackController()
        val folder = listOf("ep01.mkv", "ep02.mkv", "ep03.mkv").map {
            Episode(Uri.parse("content://tree/doc/$it"), it)
        }
        val viewModel = PlayerViewModel(controller, listEpisodes = { _, _ -> folder })
        viewModel.openMedia(Uri.parse("content://media/external/video/media/2"), "ep02.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(EpisodeNav(folder[0], folder[2]), viewModel.episodes.value)
        viewModel.playNext()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(folder[2].uri, controller.loadedUris.last())
        assertEquals(EpisodeNav(folder[1], null), viewModel.episodes.value)
    }

    @Test
    fun `shader selection publishes only options accepted by the engine`() {
        val controller = FakePlaybackController()
        val calls = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            calls.add(preset to deband)
            preset != ShaderPreset.Anime4K
        })
        play(viewModel, controller, video)
        viewModel.selectShader(ShaderPreset.FSR)
        viewModel.setDeband(true)
        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(ShaderPreset.FSR, viewModel.shader.value)
        assertEquals(true, viewModel.deband.value)
        assertEquals(listOf(ShaderPreset.FSR to false, ShaderPreset.FSR to true,
            ShaderPreset.Anime4K to true), calls)
        org.junit.Assert.assertNotNull(viewModel.controlError.value)
    }

    @Test
    fun `passthrough stays off on outputs that cannot take bitstreams and follows a plugged receiver`() {
        val controller = FakePlaybackController()
        var receiver = false
        val viewModel = PlayerViewModel(controller, passthroughSupported = { receiver })
        play(viewModel, controller, video)

        viewModel.setAudioPassthrough(true)
        assertEquals("", controller.options["audio-spdif"])
        assertEquals(false, viewModel.passthroughAvailable.value)

        receiver = true
        viewModel.onAudioOutputsChanged()
        assertEquals("ac3,eac3,dts,dts-hd,truehd", controller.options["audio-spdif"])

        receiver = false
        viewModel.onAudioOutputsChanged()
        assertEquals("", controller.options["audio-spdif"])
    }

    @Test
    fun `main settings changes with no file open are stored and applied at the next playback`() {
        val controller = FakePlaybackController()
        controller.properties["container-fps"] = "23.976"
        val applied = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            applied.add(preset to deband)
            false
        })

        viewModel.selectShader(ShaderPreset.Anime4K)
        viewModel.setDeband(true)
        viewModel.setSubtitleScale(1.2)

        org.junit.Assert.assertNull(viewModel.controlError.value)
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(true, viewModel.deband.value)
        assertEquals(1.2, viewModel.subtitleScale.value, 0.001)
        assertEquals(emptyList<Pair<ShaderPreset, Boolean>>(), applied)

        play(viewModel, controller, video)
        assertEquals(ShaderPreset.Anime4K to true, applied.first())
        assertEquals("1.2", controller.options["sub-scale"])
    }

    @Test
    fun `SMB requests without a stream preparer fail without reaching native playback`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("smb://nas/Storage/movie.mkv")
        viewModel.openMedia(uri, "movie.mkv")
        assertEquals(emptyList<Uri>(), controller.loadedUris)
        org.junit.Assert.assertTrue(viewModel.state.value is PlaybackState.Failed)
    }

    @Test
    fun `an engine lost after accepting media becomes an error instead of loading forever`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Empty
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `accepted load stays loading until native playback is confirmed`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")

        viewModel.openMedia(uri, "sample.mp4")

        assertEquals(listOf(uri), controller.loadedUris)
        assertEquals(
            PlaybackState.Loading,
            viewModel.state.value,
        )
    }

    @Test
    fun `native playback pause eof and late failure drive the screen`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", true), viewModel.state.value)
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", false), viewModel.state.value)
        controller.status = PlaybackStatus.Ended
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ended(uri, "sample.mp4"), viewModel.state.value)
        controller.status = PlaybackStatus.Failed
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `polling cannot overwrite an immediate load failure with old playback`() {
        val controller = FakePlaybackController(Result.failure(IllegalStateException("load")))
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Failed(uri, "sample.mp4", "이 영상을 열 수 없습니다"), viewModel.state.value)
    }

    @Test
    fun `opening a URI with a controller failure exposes a safe error`() {
        val uri = Uri.parse("content://media/external/video/media/99")
        val controller = FakePlaybackController(loadResult = Result.failure(IllegalStateException("native")))
        val viewModel = PlayerViewModel(controller)

        viewModel.openMedia(uri, "broken.mp4")

        assertEquals(
            PlaybackState.Failed(uri, "broken.mp4", "이 영상을 열 수 없습니다"),
            viewModel.state.value,
        )
    }

    @Test
    fun `becoming noisy pauses active playback and cancels automatic resume`() {
        val controller = FakePlaybackController()
        val focus = FakePlaybackAudioFocus()
        val viewModel = PlayerViewModel(controller, audioFocus = focus)
        viewModel.openMedia(Uri.parse("content://media/42"), "sample.mp4")
        // Loading always sets the play/pause intent (pause is global in mpv); only later calls matter here.
        controller.pausedValues.clear()
        controller.status = PlaybackStatus.Playing

        viewModel.pauseForBecomingNoisy()

        assertEquals(listOf(true), controller.pausedValues)
        assertEquals(1, focus.userPauseCount)
        controller.status = PlaybackStatus.Paused
        viewModel.pauseForBecomingNoisy()
        assertEquals(listOf(true), controller.pausedValues)
    }

    @Test
    fun `audio focus is requested before a media load`() {
        val events = mutableListOf<String>()
        val controller = FakePlaybackController(events = events)
        val focus = FakePlaybackAudioFocus(events = events)
        val viewModel = PlayerViewModel(controller, audioFocus = focus)

        viewModel.openMedia(Uri.parse("content://media/42"), "sample.mp4")

        assertEquals(listOf("focus", "load"), events)
        assertEquals(1, focus.requestCount)
    }

    @Test
    fun `media is not loaded when audio focus is denied`() {
        val controller = FakePlaybackController()
        val focus = FakePlaybackAudioFocus(granted = false)
        val viewModel = PlayerViewModel(controller, audioFocus = focus)
        val uri = Uri.parse("content://media/42")

        viewModel.openMedia(uri, "sample.mp4")

        assertEquals(emptyList<Uri>(), controller.loadedUris)
        assertEquals(
            PlaybackState.Failed(uri, "sample.mp4", "오디오 포커스를 얻지 못했습니다"),
            viewModel.state.value,
        )
    }

    @Test
    fun `toggling ready media resumes it through the controller`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val uri = Uri.parse("content://media/external/video/media/42")
        viewModel.openMedia(uri, "sample.mp4")
        controller.pausedValues.clear()
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()

        viewModel.togglePlayback()

        assertEquals(listOf(false), controller.pausedValues)
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", isPlaying = false), viewModel.state.value)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(uri, "sample.mp4", isPlaying = true), viewModel.state.value)
    }

    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun library() = PlaybackLibrary(org.robolectric.RuntimeEnvironment.getApplication())
    private fun sidecar(name: String, readable: Boolean = true) = app.dalbit.player.subtitles.SidecarFile(
        java.io.File("/cache/subtitles/local/$name"), "content://doc/$name", if (readable) Uri.parse("content://tree/$name") else null)
    private fun found(vararg files: app.dalbit.player.subtitles.SidecarFile) =
        app.dalbit.player.subtitles.SidecarResult(files.toList(), folderAccessible = true)
    private val video = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMovies%2Fmovie.mkv")

    @Test
    fun `local sidecar subtitles are shown by default instead of the embedded track`() {
        val controller = FakePlaybackController()
        controller.addEmbedded(selected = true)
        val best = sidecar("movie.ko.srt")
        val other = sidecar("movie.en.srt")
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(best, other) })
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(listOf(best.file.absolutePath to true, other.file.absolutePath to false), controller.subtitleAdds)
        assertEquals(best.file.absolutePath, controller.selectedSub()?.externalFilename)
    }

    @Test
    fun `sidecars found for a replaced video are not attached to the next one`() {
        val controller = FakePlaybackController()
        val late = kotlinx.coroutines.CompletableDeferred<app.dalbit.player.subtitles.SidecarResult>()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { uri, _, _, _, _ ->
            if (uri.lastPathSegment == "1") late.await() else found()
        })
        viewModel.openMedia(Uri.parse("content://media/external/video/media/1"), "first.mkv")
        viewModel.openMedia(Uri.parse("content://media/external/video/media/2"), "second.mkv")
        late.complete(found(sidecar("first.srt")))
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(emptyList<Pair<String, Boolean>>(), controller.subtitleAdds)
    }

    @Test
    fun `a picked subtitle file is added, selected and not added twice`() {
        val controller = FakePlaybackController()
        val picked = sidecar("picked.smi")
        val viewModel = PlayerViewModel(controller, importSubtitle = { _, _ -> picked })
        viewModel.openMedia(Uri.parse("content://media/external/video/media/3"), "movie.mkv")
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()
        viewModel.loadSubtitleFile(Uri.parse("content://downloads/picked.smi"))
        idle()
        viewModel.loadSubtitleFile(Uri.parse("content://downloads/picked.smi"))
        idle()
        assertEquals(listOf(picked.file.absolutePath to true), controller.subtitleAdds)
        assertEquals(picked.file.absolutePath, controller.selectedSub()?.externalFilename)
    }

    @Test
    fun `a remembered off choice survives sidecars that arrive after playback starts`() {
        val library = library()
        library.save(RecentMedia(video.toString(), video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "off")))
        val controller = FakePlaybackController()
        controller.addEmbedded(selected = true)
        val late = kotlinx.coroutines.CompletableDeferred<app.dalbit.player.subtitles.SidecarResult>()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> late.await() }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(null, controller.selectedSub())
        late.complete(found(sidecar("movie.ko.srt")))
        idle()
        assertEquals(listOf("/cache/subtitles/local/movie.ko.srt" to false), controller.subtitleAdds)
        assertEquals(null, controller.selectedSub())
    }

    @Test
    fun `a remembered sidecar is selected over the best match on reopen`() {
        val library = library()
        val best = sidecar("movie.ko.srt")
        val chosen = sidecar("movie.en.srt")
        library.save(RecentMedia(video.toString(), video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(best, chosen) }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(chosen.file.absolutePath, controller.selectedSub()?.externalFilename)
    }

    @Test
    fun `a remembered picked file that cannot be read falls back to the best sidecar`() {
        val library = library()
        library.save(RecentMedia(video.toString(), video.toString(), "movie.mkv", settings = MediaSettings(
            subtitle = "uri:content://gone/a.srt", externalSubtitles = listOf(ExternalSubtitle("content://gone/a.srt", "a.srt")))))
        val controller = FakePlaybackController()
        val best = sidecar("movie.ko.srt")
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(best) },
            importSubtitle = { _, _ -> null }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(best.file.absolutePath, controller.selectedSub()?.externalFilename)
    }

    @Test
    fun `subtitle delay is kept per subtitle and restored when the video opens again`() {
        val library = library()
        val korean = sidecar("movie.ko.srt")
        val english = sidecar("movie.en.srt")
        fun open(controller: FakePlaybackController): PlayerViewModel {
            val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(korean, english) }, library = library)
            viewModel.openMedia(video, "movie.mkv")
            idle()
            controller.status = PlaybackStatus.Playing
            viewModel.refreshPlaybackState()
            return viewModel
        }
        val first = FakePlaybackController()
        val viewModel = open(first)
        viewModel.setSubtitleDelay(0.5)
        assertEquals("0.50", first.options["sub-delay"])
        viewModel.selectSubtitleTrack(first.trackFor(english).id)
        assertEquals("0.00", first.options["sub-delay"])
        assertEquals(0.0, viewModel.subtitleControls.value.delaySeconds, 0.0)

        val second = FakePlaybackController()
        open(second)
        // The last choice (English, no delay) is restored; Korean keeps its own delay for later.
        assertEquals(english.file.absolutePath, second.selectedSub()?.externalFilename)
        assertEquals("0.00", second.options["sub-delay"])
        val koreanStyle = library.find(video.toString())!!.settings.subtitleStyles["uri:${korean.source}"]
        assertEquals(0.5, koreanStyle!!.delay, 0.0)
    }

    @Test
    fun `encoding changes reload the subtitle twice and later settings follow the new track`() {
        val library = library()
        val korean = sidecar("movie.ko.smi")
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(korean) },
            reencodeSubtitle = { _, _ -> true }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        viewModel.setSubtitleEncoding(SubtitleEncoding.Korean)
        idle()
        viewModel.setSubtitleEncoding(SubtitleEncoding.Utf8)
        idle()
        viewModel.setSubtitleDelay(-1.0)
        assertEquals(2, controller.reloads)
        assertEquals(korean.file.absolutePath, controller.selectedSub()?.externalFilename)
        val style = library.find(video.toString())!!.settings.subtitleStyles["uri:${korean.source}"]!!
        assertEquals(SubtitleEncoding.Utf8, style.encoding)
        assertEquals(-1.0, style.delay, 0.0)
        assertEquals("-1.00", controller.options["sub-delay"])
    }

    @Test
    fun `encoding cannot be changed for embedded or unreadable subtitles`() {
        val controller = FakePlaybackController()
        controller.addEmbedded(selected = true)
        var calls = 0
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, _, _, _ -> found(sidecar("movie.en.srt", readable = false)) },
            reencodeSubtitle = { _, _ -> calls++; true })
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(false, viewModel.subtitleControls.value.encodingEnabled)
        viewModel.setSubtitleEncoding(SubtitleEncoding.Korean)
        viewModel.selectSubtitleTrack(1)
        viewModel.setSubtitleEncoding(SubtitleEncoding.Korean)
        idle()
        assertEquals(0, calls)
    }

    @Test
    fun `a folder grant during the first search keeps the remembered subtitle`() {
        val library = library()
        val best = sidecar("movie.ko.srt")
        val chosen = sidecar("movie.en.srt")
        library.save(RecentMedia(video.toString(), video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
        val controller = FakePlaybackController()
        val first = kotlinx.coroutines.CompletableDeferred<app.dalbit.player.subtitles.SidecarResult>()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, reset, _, _ ->
            if (reset) first.await() else found(best, chosen)
        }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        viewModel.rescanSidecars()
        first.complete(found(best, chosen))
        idle()
        assertEquals(chosen.file.absolutePath, controller.selectedSub()?.externalFilename)
        assertEquals(2, controller.subtitleAdds.size)
    }

    @Test
    fun `a remembered sidecar is shown once a folder grant makes it reachable`() {
        val library = library()
        val chosen = sidecar("movie.en.srt")
        library.save(RecentMedia(video.toString(), video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSidecars = { _, _, reset, _, _ ->
            if (reset) app.dalbit.player.subtitles.SidecarResult(emptyList(), folderAccessible = false)
            else found(sidecar("movie.ko.srt"), chosen)
        }, library = library)
        viewModel.openMedia(video, "movie.mkv")
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        viewModel.rescanSidecars()
        idle()
        assertEquals(chosen.file.absolutePath, controller.selectedSub()?.externalFilename)
    }

    @Test
    fun `the same file through another URI keeps its subtitle delay, one recent entry and the reopenable URI`() {
        val library = library()
        val controller = FakePlaybackController()
        controller.addEmbedded(selected = true)
        val other = Uri.parse("content://media/external/video/media/7")
        val viewModel = PlayerViewModel(controller, library = library, mediaKey = { "local:primary/Movies/movie.mkv" })
        play(viewModel, controller, video, persistent = true)
        viewModel.setSubtitleDelay(1.5)
        controller.options.clear()
        play(viewModel, controller, other)
        assertEquals("1.50", controller.options["sub-delay"])
        val recent = viewModel.recent.value.single()
        // A temporary grant (e.g. a file manager's VIEW intent) must not replace the URI that can be reopened later.
        assertEquals(video.toString(), recent.uri)
    }

    @Test
    fun `the same file opened through another URI resumes from the library position`() {
        val library = library()
        val key = "local:primary/Movies/movie.mkv"
        library.save(RecentMedia(key, video.toString(), "movie.mkv", positionSeconds = 50.0, durationSeconds = 1440.0))
        val controller = FakePlaybackController()
        controller.time = PlaybackTimeline(positionSeconds = 0.0, durationSeconds = 1440.0, seekable = true)
        val viewModel = PlayerViewModel(controller, library = library, mediaKey = { key })
        play(viewModel, controller, Uri.parse("content://media/external/video/media/7"))
        assertEquals(listOf(50.0), controller.seeks)
        // The fallback is a single seek, not a correction repeated on every poll.
        viewModel.refreshPlaybackState()
        assertEquals(listOf(50.0), controller.seeks)
    }

    @Test
    fun `a restored or finished file is not seeked back`() {
        val library = library()
        val key = "local:primary/Movies/movie.mkv"
        // Same URI: mpv's own watch-later already restored the position, so the fallback must not move it.
        library.save(RecentMedia(key, video.toString(), "movie.mkv", positionSeconds = 50.0, durationSeconds = 1440.0))
        val controller = FakePlaybackController()
        controller.time = PlaybackTimeline(positionSeconds = 50.0, durationSeconds = 1440.0, seekable = true)
        val viewModel = PlayerViewModel(controller, library = library, mediaKey = { key })
        play(viewModel, controller, video)
        assertEquals(emptyList<Double>(), controller.seeks)

        // Watched to the end: the next opening starts over instead of resuming at the end.
        library.save(RecentMedia(key, video.toString(), "movie.mkv", positionSeconds = 1440.0,
            durationSeconds = 1440.0, completed = true))
        val fresh = FakePlaybackController()
        fresh.time = PlaybackTimeline(positionSeconds = 0.0, durationSeconds = 1440.0, seekable = true)
        val reopened = PlayerViewModel(fresh, library = library, mediaKey = { key })
        play(reopened, fresh, video)
        assertEquals(emptyList<Double>(), fresh.seeks)
    }

    @Test
    fun `progress is saved every 10 seconds while playing and finishing clears the resume point`() {
        val library = library()
        var now = 0L
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, library = library, clock = { now })
        val token = viewModel.bindHost()
        controller.time = PlaybackTimeline(positionSeconds = 30.0, durationSeconds = 1440.0, seekable = true)
        play(viewModel, controller, video)
        now = 9_000
        viewModel.refreshPlaybackState()
        assertEquals(0, controller.watchLaterSaves)
        now = 10_000
        controller.time = controller.time.copy(positionSeconds = 40.0)
        viewModel.refreshPlaybackState()
        assertEquals(1, controller.watchLaterSaves)
        assertEquals(40.0, library.find(video.toString())!!.positionSeconds, 0.0)
        controller.status = PlaybackStatus.Ended
        viewModel.refreshPlaybackState()
        assertEquals(1, controller.watchLaterDeletes)
        org.junit.Assert.assertTrue(library.find(video.toString())!!.completed)
        // Leaving after the end must not write the end position back as a resume point.
        viewModel.stopHost(token, changingConfigurations = false)
        assertEquals(1, controller.watchLaterSaves)
    }

    @Test
    fun `audio delay stays on the 50 ms grid within one second`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        viewModel.setAudioDelay(0.1 + 0.05)
        assertEquals("0.15", controller.options["audio-delay"])
        viewModel.setAudioDelay(-0.05 + 0.05)
        assertEquals("0.00", controller.options["audio-delay"])
        viewModel.setAudioDelay(5.0)
        assertEquals("1.00", controller.options["audio-delay"])
        assertEquals(1.0, viewModel.options.value.audioDelay, 0.0)
    }

    @Test
    fun `CC toggle brings back the subtitle that was shown, not the first one`() {
        val controller = FakePlaybackController()
        controller.addEmbedded(selected = false)
        controller.addEmbedded(selected = true)
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        viewModel.toggleSubtitles()
        org.junit.Assert.assertNull(controller.selectedSub())
        viewModel.toggleSubtitles()
        assertEquals(2L, controller.selectedSub()?.id)
    }

    @Test
    fun `screen fit is remembered per video and reset for a video without one`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, library = library())
        val second = Uri.parse("content://media/external/video/media/9")
        play(viewModel, controller, video)
        viewModel.setFit(VideoFit.Fill)
        assertEquals("1", controller.options["panscan"])
        play(viewModel, controller, second)
        assertEquals("0", controller.options["panscan"])
        assertEquals(VideoFit.Fit, viewModel.options.value.fit)
        play(viewModel, controller, video)
        assertEquals("1", controller.options["panscan"])
        assertEquals(VideoFit.Fill, viewModel.options.value.fit)
    }

    @Test
    fun `closing the player saves progress and stays on the home screen`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, library = library())
        controller.time = PlaybackTimeline(positionSeconds = 100.0, durationSeconds = 1440.0, seekable = true)
        play(viewModel, controller, video)
        viewModel.closeMedia()
        assertEquals(PlaybackState.Empty, viewModel.state.value)
        assertEquals(1, controller.watchLaterSaves)
        assertEquals(true, controller.pausedValues.last())
        assertEquals(100.0, viewModel.recent.value.single().positionSeconds, 0.0)
        // The fake engine still reports the old file; polling must not pull the screen back to it.
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Empty, viewModel.state.value)
    }

    @Test
    fun `closing the player saves watch-later, stops mpv, then closes SMB`() {
        val events = mutableListOf<String>()
        val controller = FakePlaybackController(events = events)
        val viewModel = PlayerViewModel(controller, closeSmb = { events += "closeSmb" })
        play(viewModel, controller, video)
        events.clear()
        viewModel.closeMedia()
        assertEquals(1, controller.stops)
        assertEquals(listOf("saveWatchLater", "stop", "closeSmb"), events)
        assertEquals(PlaybackState.Empty, viewModel.state.value)
    }

    @Test
    fun `a new file plays even though the closed previous one left mpv paused`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        viewModel.closeMedia()
        viewModel.openMedia(Uri.parse("content://media/external/video/media/9"), "b.mkv")
        assertEquals(false, controller.pausedValues.last())
    }

    @Test
    fun `reopening a recent entry whose URI lost its grant keeps that entry`() {
        val controller = FakePlaybackController()
        var identified = true
        val viewModel = PlayerViewModel(controller, library = library(), mediaKey = {
            if (identified) "local:primary/Movies/movie.mkv" else it.toString()
        })
        play(viewModel, controller, video)
        identified = false
        viewModel.openRecent(viewModel.recent.value.single())
        assertEquals("local:primary/Movies/movie.mkv", viewModel.recent.value.single().key)
    }

    @Test
    fun `a replay is not undone by the end flag still set on the next poll`() {
        var now = 0L
        val controller = FakePlaybackController()
        val focus = FakePlaybackAudioFocus()
        val viewModel = PlayerViewModel(controller, audioFocus = focus, clock = { now })
        controller.time = PlaybackTimeline(positionSeconds = 1440.0, durationSeconds = 1440.0, seekable = true)
        play(viewModel, controller, video)
        controller.status = PlaybackStatus.Ended
        viewModel.refreshPlaybackState()
        val abandonsAtEnd = focus.abandonCount
        viewModel.replay()
        now = 250
        viewModel.refreshPlaybackState()
        assertEquals(abandonsAtEnd, focus.abandonCount)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(PlaybackState.Ready(video, "movie.mkv", true), viewModel.state.value)
    }

    @Test
    fun `media-key pause is idempotent and play needs a visible player`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        controller.pausedValues.clear()
        viewModel.pause()
        viewModel.pause()
        assertEquals(listOf(true, true), controller.pausedValues)
        controller.status = PlaybackStatus.Paused
        viewModel.refreshPlaybackState()
        viewModel.play()
        assertEquals(listOf(true, true), controller.pausedValues)
        val token = viewModel.bindHost()
        viewModel.startHost(token)
        viewModel.play()
        assertEquals(false, controller.pausedValues.last())
    }

    @Test
    fun `the opening chapter is offered while it plays and skipping seeks to its end`() {
        val controller = FakePlaybackController()
        controller.chapterList = listOf(MediaChapter("Prologue", 0.0), MediaChapter("Opening", 90.0), MediaChapter("Part A", 180.0))
        controller.time = PlaybackTimeline(positionSeconds = 100.0, durationSeconds = 1440.0, seekable = true)
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        assertEquals(SkipTarget("오프닝 건너뛰기", 90.0, 180.0), viewModel.skipPrompt.value)
        viewModel.skipOpening()
        assertEquals(listOf(180.0), controller.seeks)
        controller.time = controller.time.copy(positionSeconds = 120.0)
        viewModel.refreshPlaybackState()
        org.junit.Assert.assertNull(viewModel.skipPrompt.value)
    }

    @Test
    fun `leaving the app shows the video as paused before the next poll`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        val token = viewModel.bindHost()
        viewModel.startHost(token)
        play(viewModel, controller, video)
        viewModel.stopHost(token, changingConfigurations = false)
        assertEquals(PlaybackState.Ready(video, "movie.mkv", false), viewModel.state.value)
    }

    @Test
    fun `the video size is published once the decoder reports it and cleared for the next file`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        org.junit.Assert.assertNull(viewModel.videoSize.value)
        controller.properties["width"] = "1440"
        controller.properties["height"] = "1080"
        viewModel.refreshPlaybackState()
        assertEquals(1440 to 1080, viewModel.videoSize.value)
        // The next file's decoder has not reported a size yet; the old one must not carry over.
        controller.properties.clear()
        viewModel.openMedia(Uri.parse("content://media/external/video/media/9"), "b.mkv")
        org.junit.Assert.assertNull(viewModel.videoSize.value)
    }

    @Test
    fun `touch lock is released when the video ends`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)
        viewModel.setTouchLocked(true)
        assertEquals(true, viewModel.touchLocked.value)
        controller.status = PlaybackStatus.Ended
        viewModel.refreshPlaybackState()
        assertEquals(false, viewModel.touchLocked.value)
    }

    @Test
    fun `anime4k stays active on 24fps video`() {
        val controller = FakePlaybackController()
        controller.properties["container-fps"] = "23.976"
        val applied = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            applied.add(preset to deband)
            true
        })
        play(viewModel, controller, video)

        viewModel.selectShader(ShaderPreset.Anime4K)

        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.Anime4K to false), applied)
        org.junit.Assert.assertNull(viewModel.shaderFallbackNotice.value)
    }

    @Test
    fun `upscale and deband choices reach mpv on the next launch`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        PlayerViewModel(FakePlaybackController(), applyShader = { _, _ -> true }, preferences = PlayerPreferences(context)).apply {
            selectShader(ShaderPreset.Anime4K)
            setDeband(true)
        }
        val controller = FakePlaybackController()
        controller.properties["container-fps"] = "23.976"
        val applied = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            applied.add(preset to deband)
            true
        }, preferences = PlayerPreferences(context))

        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(true, viewModel.deband.value)
        play(viewModel, controller, video)

        assertEquals(listOf(ShaderPreset.Anime4K to true), applied)
    }

    @Test
    fun `anime4k falls back to fsr on 60fps video while keeping the selected preset`() {
        val controller = FakePlaybackController()
        controller.properties["container-fps"] = "60"
        val applied = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            applied.add(preset to deband)
            true
        })
        play(viewModel, controller, video)

        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals("60fps 영상이라 FSR로 재생 중", viewModel.shaderFallbackNotice.value)

        viewModel.setDeband(true)
        assertEquals("60fps 영상이라 FSR로 재생 중", viewModel.shaderFallbackNotice.value)
        assertEquals(listOf(ShaderPreset.FSR to false, ShaderPreset.FSR to true), applied)
    }

    @Test
    fun `anime4k falls back to fsr when speed exceeds 35 effective fps and restores when slowed`() {
        val controller = FakePlaybackController()
        controller.properties["estimated-vf-fps"] = "30"
        val applied = mutableListOf<ShaderPreset>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, _ ->
            applied.add(preset)
            true
        })
        play(viewModel, controller, video)

        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(listOf(ShaderPreset.Anime4K), applied)
        org.junit.Assert.assertNull(viewModel.shaderFallbackNotice.value)

        viewModel.setSpeed(2.0)
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.Anime4K, ShaderPreset.FSR), applied)
        assertEquals("2배속(60fps) 재생이라 FSR로 재생 중", viewModel.shaderFallbackNotice.value)

        viewModel.setSpeed(1.0)
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.Anime4K, ShaderPreset.FSR, ShaderPreset.Anime4K), applied)
        org.junit.Assert.assertNull(viewModel.shaderFallbackNotice.value)
    }

    @Test
    fun `anime4k restores when opening a 24fps file after a 60fps file`() {
        val controller = FakePlaybackController()
        controller.properties["container-fps"] = "60"
        val applied = mutableListOf<ShaderPreset>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, _ ->
            applied.add(preset)
            true
        })
        play(viewModel, controller, video)

        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.FSR), applied)
        assertEquals("60fps 영상이라 FSR로 재생 중", viewModel.shaderFallbackNotice.value)

        controller.properties["container-fps"] = "24"
        play(viewModel, controller, Uri.parse("content://media/external/video/media/9"))
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.FSR, ShaderPreset.Anime4K), applied)
        org.junit.Assert.assertNull(viewModel.shaderFallbackNotice.value)
    }

    @Test
    fun `late fps discovery triggers fsr fallback on subsequent poll`() {
        val controller = FakePlaybackController()
        val applied = mutableListOf<ShaderPreset>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, _ ->
            applied.add(preset)
            true
        })
        play(viewModel, controller, video)

        viewModel.selectShader(ShaderPreset.Anime4K)
        assertEquals(listOf(ShaderPreset.Anime4K), applied)
        org.junit.Assert.assertNull(viewModel.shaderFallbackNotice.value)

        controller.properties["estimated-vf-fps"] = "59.94"
        viewModel.refreshPlaybackState()
        assertEquals(ShaderPreset.Anime4K, viewModel.shader.value)
        assertEquals(listOf(ShaderPreset.Anime4K, ShaderPreset.FSR), applied)
        assertEquals("60fps 영상이라 FSR로 재생 중", viewModel.shaderFallbackNotice.value)
    }

    @Test
    fun `chapters and full episode playlist are exposed during playback`() {
        val controller = FakePlaybackController().apply {
            chapterList = listOf(
                MediaChapter("Cold Open", 0.0),
                MediaChapter("Opening", 95.0),
                MediaChapter("Part A", 185.0),
            )
        }
        val folder = listOf("ep01.mkv", "ep02.mkv", "ep03.mkv").map {
            Episode(Uri.parse("content://tree/doc/$it"), it)
        }
        val viewModel = PlayerViewModel(controller, listEpisodes = { _, _ -> folder })
        viewModel.openMedia(folder[1].uri, folder[1].name)
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()

        assertEquals(controller.chapterList, viewModel.chapters.value)
        assertEquals(EpisodePlaylist(folder, 1), viewModel.episodePlaylist.value)

        viewModel.closeMedia()
        assertEquals(emptyList<MediaChapter>(), viewModel.chapters.value)
        assertEquals(EpisodePlaylist(), viewModel.episodePlaylist.value)
    }

    @Test
    fun `speed boost temporarily raises speed and restores prior speed cleanly`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        play(viewModel, controller, video)

        viewModel.setSpeed(1.25)
        assertEquals("1.25", controller.options["speed"])

        viewModel.startSpeedBoost(2.0)
        assertEquals(true, viewModel.speedBoostActive.value)
        assertEquals("2.00", controller.options["speed"])
        assertEquals(1.25, viewModel.options.value.speed, 0.001)

        viewModel.endSpeedBoost()
        assertEquals(false, viewModel.speedBoostActive.value)
        assertEquals("1.25", controller.options["speed"])
    }

    @Test
    fun `sidebarCollapsed defaults to false and updates state cleanly`() {
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller)
        assertEquals(false, viewModel.sidebarCollapsed.value)
        viewModel.setSidebarCollapsed(true)
        assertEquals(true, viewModel.sidebarCollapsed.value)
        viewModel.setSidebarCollapsed(false)
        assertEquals(false, viewModel.sidebarCollapsed.value)
    }

    @Test
    fun `sort selection flips the same key and starts another at its default`() {
        val viewModel = PlayerViewModel(FakePlaybackController())
        assertEquals(FolderSortSpec(FolderSort.Name, SortDirection.Ascending), viewModel.folderSort.value)
        assertEquals(RecentSortSpec(RecentOrder.Recent, SortDirection.Descending), viewModel.recentSort.value)

        viewModel.selectFolderSort(FolderSort.Name)
        assertEquals(FolderSortSpec(FolderSort.Name, SortDirection.Descending), viewModel.folderSort.value)
        viewModel.selectFolderSort(FolderSort.Size)
        assertEquals(FolderSortSpec(FolderSort.Size, SortDirection.Descending), viewModel.folderSort.value)
        viewModel.selectFolderSort(FolderSort.Size)
        assertEquals(FolderSortSpec(FolderSort.Size, SortDirection.Ascending), viewModel.folderSort.value)

        viewModel.selectRecentSort(RecentOrder.Recent)
        assertEquals(RecentSortSpec(RecentOrder.Recent, SortDirection.Ascending), viewModel.recentSort.value)
        viewModel.selectRecentSort(RecentOrder.Name)
        assertEquals(RecentSortSpec(RecentOrder.Name, SortDirection.Ascending), viewModel.recentSort.value)
        viewModel.selectRecentSort(RecentOrder.Name)
        assertEquals(RecentSortSpec(RecentOrder.Name, SortDirection.Descending), viewModel.recentSort.value)
    }

    @Test
    fun `sort choices persist for a new view model on the same preferences`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        PlayerViewModel(FakePlaybackController(), preferences = PlayerPreferences(context)).apply {
            selectFolderSort(FolderSort.Size)
            selectRecentSort(RecentOrder.Name)
        }
        val viewModel = PlayerViewModel(FakePlaybackController(), preferences = PlayerPreferences(context))
        assertEquals(FolderSortSpec(FolderSort.Size, SortDirection.Descending), viewModel.folderSort.value)
        assertEquals(RecentSortSpec(RecentOrder.Name, SortDirection.Ascending), viewModel.recentSort.value)
    }

    @Test
    fun `unknown stored sort strings read as defaults`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        context.getSharedPreferences("player-preferences", android.content.Context.MODE_PRIVATE).edit()
            .putString("folder-sort-key", "Rating")
            .putString("folder-sort-dir", "Sideways")
            .putString("recent-sort-key", "Duration")
            .putString("recent-sort-dir", "Sideways")
            .apply()
        val viewModel = PlayerViewModel(FakePlaybackController(), preferences = PlayerPreferences(context))
        assertEquals(FolderSortSpec(FolderSort.Name, SortDirection.Ascending), viewModel.folderSort.value)
        assertEquals(RecentSortSpec(RecentOrder.Recent, SortDirection.Descending), viewModel.recentSort.value)
    }

    @Test
    fun `a relocated network file migrates its history entry and resumes at the old position`() {
        val library = library()
        val oldUri = Uri.parse("smb://nas/Storage/RelocatedOpen/S01E01.mkv")
        val newUri = Uri.parse("smb://nas/Storage/RelocatedOpen%20(2025)/Season%2001/RelocatedOpen%20-%20S01E01.mkv")
        val oldKey = oldUri.toString()
        library.save(RecentMedia(oldKey, oldKey, "S01E01.mkv", positionSeconds = 120.0, durationSeconds = 600.0, updatedAt = 1L))
        val proxy = Uri.parse("http://127.0.0.1:8920/token/nas/Storage/new.mkv")
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
            app.dalbit.player.net.SmbStreamResult(proxy, emptyList(), resolvedUri = newUri)
        }, library = library)
        viewModel.openMedia(oldUri, "S01E01.mkv")
        idle()
        org.junit.Assert.assertNull(library.find(oldKey))
        val migrated = library.find(newUri.toString())
        assertEquals(120.0, migrated?.positionSeconds ?: 0.0, 0.0)
        assertEquals(newUri.lastPathSegment, migrated?.name)
        controller.time = PlaybackTimeline(0.0, 600.0, seekable = true)
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
        assertEquals(listOf(120.0), controller.seeks)
        assertEquals(PlaybackState.Ready(newUri, newUri.lastPathSegment!!, true), viewModel.state.value)
    }

    @Test
    fun `a missing network file reports its nearest folder and leaves the history untouched`() {
        val library = library()
        val uri = Uri.parse("smb://nas/Storage/MissingCase/S01E01.mkv")
        val key = uri.toString()
        library.save(RecentMedia(key, key, "S01E01.mkv", positionSeconds = 300.0, updatedAt = 1234L))
        library.save(RecentMedia("smb://nas/Storage/Other.mkv", "smb://nas/Storage/Other.mkv", "Other.mkv", updatedAt = 5678L))
        val before = library.recent().map { it.key }
        assertEquals(listOf("smb://nas/Storage/Other.mkv", key), before)
        val controller = FakePlaybackController()
        val viewModel = PlayerViewModel(controller, prepareSmb = { _, _ ->
            throw app.dalbit.player.net.SmbMissingFileException("s1", "MissingCase", ambiguous = false)
        }, library = library)
        viewModel.openMedia(uri, "S01E01.mkv")
        idle()
        val failed = viewModel.state.value as PlaybackState.Failed
        assertEquals("파일을 찾을 수 없습니다", failed.message)
        assertEquals(true, failed.missingFile)
        assertEquals(key, failed.libraryKey)
        assertEquals("s1" to "MissingCase", failed.nearestFolder)
        assertEquals(false, failed.ambiguous)
        val record = library.find(key)
        assertEquals(1234L, record?.updatedAt)
        assertEquals(300.0, record?.positionSeconds ?: 0.0, 0.0)
        assertEquals(before, library.recent().map { it.key })
        assertEquals(emptyList<Uri>(), controller.loadedUris)
    }

    private fun play(viewModel: PlayerViewModel, controller: FakePlaybackController, uri: Uri, persistent: Boolean = false) {
        viewModel.openMedia(uri, "movie.mkv", persistent)
        idle()
        controller.status = PlaybackStatus.Playing
        viewModel.refreshPlaybackState()
    }

    private class FakePlaybackAudioFocus(
        private val events: MutableList<String>? = null,
        var granted: Boolean = true,
    ) : PlaybackAudioFocus {
        var requestCount = 0
        var userPauseCount = 0
        override fun requestFocus(): Boolean {
            requestCount += 1
            events?.add("focus")
            return granted
        }
        var abandonCount = 0
        override fun abandonFocus() { abandonCount += 1 }
        override fun onUserPaused() { userPauseCount += 1 }
    }

    private class FakePlaybackController(
        private val loadResult: Result<Unit> = Result.success(Unit),
        private val events: MutableList<String>? = null,
    ) : PlaybackController {
        val subtitleAdds = mutableListOf<Pair<String, Boolean>>()
        val subtitles get() = subtitleAdds.map { it.first }
        val options = mutableMapOf<String, String>()
        var reloads = 0
        private var trackList = emptyList<MediaTrack>()
        private var nextId = 1L

        fun addEmbedded(selected: Boolean) {
            trackList = trackList + MediaTrack(nextId++, "sub", "English", "eng", selected, external = false)
        }
        fun selectedSub() = trackList.firstOrNull { it.type == "sub" && it.selected }
        fun trackFor(file: app.dalbit.player.subtitles.SidecarFile) = trackList.first { it.externalFilename == file.file.absolutePath }

        // Mirrors mpv: sub-add appends a track; select switches to it; sub-reload replaces it with a new id.
        override fun addSubtitle(uri: String, select: Boolean): Boolean {
            subtitleAdds.add(uri to select)
            val track = MediaTrack(nextId++, "sub", uri.substringAfterLast('/'), null, false, external = true, externalFilename = uri)
            trackList = trackList + track
            if (select) selectTrack("sub", track.id)
            return true
        }
        override fun selectTrack(type: String, id: Long?): Boolean {
            trackList = trackList.map { if (it.type == type) it.copy(selected = it.id == id) else it }
            return true
        }
        override fun reloadSubtitle(id: Long): Boolean {
            val old = trackList.first { it.id == id }
            reloads++
            trackList = trackList.filterNot { it.id == id } + old.copy(id = nextId++)
            return true
        }
        override fun setOption(name: String, value: String): Boolean { options[name] = value; return true }
        override fun tracks(): List<MediaTrack> = trackList
        var time = PlaybackTimeline()
        var watchLaterSaves = 0
        var watchLaterDeletes = 0
        var stops = 0
        override fun timeline(): PlaybackTimeline = time
        override fun saveWatchLater(): Boolean { watchLaterSaves++; events?.add("saveWatchLater"); return true }
        override fun deleteWatchLater(): Boolean { watchLaterDeletes++; return true }
        override fun stop(): Boolean { stops++; events?.add("stop"); return true }
        var chapterList = emptyList<MediaChapter>()
        val properties = mutableMapOf<String, String>()
        override fun property(name: String): String? = properties[name]
        val seeks = mutableListOf<Double>()
        override fun chapters(): List<MediaChapter> = chapterList
        override fun seekTo(seconds: Double): Boolean { seeks += seconds; return true }
        val loadedUris = mutableListOf<Uri>()
        val pausedValues = mutableListOf<Boolean>()
        var status = PlaybackStatus.Loading

        override fun playbackStatus(): PlaybackStatus = status

        override fun load(uri: Uri): Result<Unit> {
            loadedUris += uri
            events?.add("load")
            return loadResult
        }

        override fun setPaused(paused: Boolean) {
            pausedValues += paused
        }
    }
}
