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
        val subtitle = java.io.File("/cache/movie.smi")
        val viewModel = PlayerViewModel(controller, prepareSmb = {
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
        val viewModel = PlayerViewModel(controller, prepareSmb = { throw java.io.IOException("auth") })
        viewModel.openMedia(Uri.parse("smb://nas/Storage/movie.mkv"), "movie.mkv")
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        org.junit.Assert.assertTrue(viewModel.state.value is PlaybackState.Failed)
        assertEquals(emptyList<Uri>(), controller.loadedUris)
    }

    @Test
    fun `shader selection publishes only options accepted by the engine`() {
        val controller = FakePlaybackController()
        val calls = mutableListOf<Pair<ShaderPreset, Boolean>>()
        val viewModel = PlayerViewModel(controller, applyShader = { preset, deband ->
            calls.add(preset to deband)
            preset != ShaderPreset.Anime4K
        })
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
        library.save(RecentMedia(video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "off")))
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
        library.save(RecentMedia(video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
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
        library.save(RecentMedia(video.toString(), "movie.mkv", settings = MediaSettings(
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
        library.save(RecentMedia(video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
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
        library.save(RecentMedia(video.toString(), "movie.mkv", settings = MediaSettings(subtitle = "uri:${chosen.source}")))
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
        override fun abandonFocus() = Unit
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
            trackList = trackList.map { it.copy(selected = it.type == type && it.id == id) }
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
