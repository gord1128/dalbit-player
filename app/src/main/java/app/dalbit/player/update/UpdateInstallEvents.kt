package app.dalbit.player.update

import android.content.Intent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Installer session outcomes, delivered from [UpdateInstallReceiver] to the view model. */
object UpdateInstallEvents {
    /** Failure messages; one slot so a fast session cannot drop its result. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** The user backed out of the system install confirmation. */
    val cancelled = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * System confirmation screen waiting to be shown. The foreground activity starts it, since a
     * receiver may not start activities while the app is in the background (Android 14+).
     */
    val confirmation = MutableStateFlow<Intent?>(null)
}
