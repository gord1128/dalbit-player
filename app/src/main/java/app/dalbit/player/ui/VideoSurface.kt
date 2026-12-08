package app.dalbit.player.ui

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
fun VideoSurface(
    onSurfaceCreated: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    modifier: Modifier = Modifier,
    onSurfaceResized: (Int, Int) -> Unit = { _, _ -> },
) {
    val currentCreated by rememberUpdatedState(onSurfaceCreated)
    val currentDestroyed by rememberUpdatedState(onSurfaceDestroyed)
    val currentResized by rememberUpdatedState(onSurfaceResized)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = remember(context) { SurfaceView(context) }

    DisposableEffect(view, lifecycle) {
        fun publishSurface(holder: SurfaceHolder, width: Int, height: Int) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                holder.surface.isValid && width > 0 && height > 0
            ) {
                currentCreated(holder.surface)
                currentResized(width, height)
            }
        }
        val callback = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                publishSurface(holder, width, height)
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) = currentDestroyed()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    val frame = view.holder.surfaceFrame
                    publishSurface(view.holder, frame.width(), frame.height())
                }
                Lifecycle.Event.ON_STOP -> currentDestroyed()
                else -> Unit
            }
        }
        view.holder.addCallback(callback)
        lifecycle.addObserver(observer)
        val frame = view.holder.surfaceFrame
        publishSurface(view.holder, frame.width(), frame.height())
        onDispose {
            lifecycle.removeObserver(observer)
            view.holder.removeCallback(callback)
            currentDestroyed()
        }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
