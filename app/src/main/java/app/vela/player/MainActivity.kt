package app.vela.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.vela.player.playback.LibMpvPlaybackController
import app.vela.player.playback.NativeMpv
import app.vela.player.playback.PlayerViewModel
import app.vela.player.ui.VelaApp

class MainActivity : ComponentActivity() {
    private lateinit var viewModel: PlayerViewModel
    private var hostToken = 0L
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
        stateHandler.post(refreshPlaybackState)
    }

    override fun onStop() {
        stateHandler.removeCallbacks(refreshPlaybackState)
        viewModel.stopHost(hostToken, isChangingConfigurations)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeMpv.configure(applicationContext)
        viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == PlayerViewModel::class.java)
                @Suppress("UNCHECKED_CAST")
                return PlayerViewModel(LibMpvPlaybackController()) as T
            }
        })[PlayerViewModel::class.java]
        hostToken = viewModel.bindHost()
        val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(::openMedia)
        }
        setContent {
            VelaApp(
                viewModel = viewModel,
                onOpenVideo = { openDocument.launch(arrayOf("video/*")) },
                onSurfaceCreated = { surface ->
                    viewModel.attachSurface(hostToken, surface)
                },
                onSurfaceDestroyed = { viewModel.detachSurface(hostToken) },
                onSurfaceResized = { width, height ->
                    viewModel.resizeSurface(hostToken, width, height)
                },
            )
        }
    }

    private fun openMedia(uri: Uri) {
        val readPermission = Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (contentResolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) {
            try {
                contentResolver.takePersistableUriPermission(uri, readPermission)
            } catch (_: SecurityException) {
                // Some document providers intentionally do not offer persistable access.
            }
        }
        viewModel.openMedia(uri, displayNameFor(uri))
    }

    private fun displayNameFor(uri: Uri): String = contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameColumn >= 0 && cursor.moveToFirst()) cursor.getString(nameColumn) else null
    } ?: "선택한 영상"

    override fun onDestroy() {
        viewModel.retireHost(hostToken)
        super.onDestroy()
    }
}
