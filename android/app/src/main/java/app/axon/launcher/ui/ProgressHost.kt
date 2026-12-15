package app.axon.launcher.ui

import android.graphics.RectF
import androidx.compose.runtime.staticCompositionLocalOf
import app.axon.launcher.ProgressTrack

/** Puts the player's progress bar on its own surface (see [app.axon.launcher.ProgressSurface]). */
interface ProgressHost {
    /** Where the bar is, in window pixels. */
    fun place(bounds: RectF)

    fun update(track: ProgressTrack)

    /** Hands the bar to the surface; [onShown] runs right before the frame in which the surface appears. */
    fun attach(onShown: () -> Unit)

    /** Takes the bar back: the surface disappears with the launcher's next frame. */
    fun detach()
}

/** The activity's [ProgressHost], or null where the bar can't have its own surface (it's drawn in place then). */
val LocalProgressHost = staticCompositionLocalOf<ProgressHost?> { null }
