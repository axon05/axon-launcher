package app.axon.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.withTimeoutOrNull

/** A clip that contains no point: whatever is clipped to it gets no touches (it isn't drawn either). */
val NoTouchShape: Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(Rect.Zero)
}

/** What a tap beside a panel or dialog does: the same as Back. Provided by LauncherApp. */
val LocalDismiss = compositionLocalOf<() -> Unit> { {} }

/**
 * Touch, on a phone used as a devkit (or a mouse): [onTap] on a short tap, [onHold] after holding still for the
 * long-press time. It never takes focus, so the remote's selection stays where it is. A swipe does neither and is
 * left to scrolling. On an element that is clickable itself, pass no [onTap]: its own click handles the tap, and a
 * hold keeps the release from also clicking it.
 */
@Composable
fun Modifier.tapOrHold(onTap: (() -> Unit)?, onHold: (() -> Unit)? = null): Modifier {
    if (!LocalTouch.current) return this
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    // A block written here (not a stored function value) is kept by Compose across recompositions; a new one
    // would make the modifier unequal, recompose every element that uses it and restart its gesture.
    return pointerInput(Unit) {
        awaitEachGesture {
            // The initial pass sees the touch before anything inside (a click) or outside (scrolling) handles it.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // true: released in time (a tap), false: moved or cancelled (a swipe), null: held (a long press).
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        ?: return@withTimeoutOrNull false
                    if (change.changedToUp()) return@withTimeoutOrNull !change.isConsumed
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull false
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            app.axon.launcher.DevTrace.log("touch: released=$released tap=${tap != null} hold=${hold != null}")
            when (released) {
                true -> tap?.let { it(); currentEvent.changes.forEach { c -> c.consume() } }
                false -> Unit
                null -> hold?.let {
                    it()
                    // The rest of this touch belongs to the hold: nothing below clicks or scrolls.
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { c -> c.consume() }
                    } while (event.changes.any { c -> c.pressed })
                }
            }
        }
    }
}

/** Logs each recomposition of the caller while the diagnostic log is on (see [app.axon.launcher.DevTrace]). */
@Composable
@androidx.compose.runtime.NonRestartableComposable // never skipped: it runs whenever its caller recomposes
fun TraceRecompose(name: String) {
    androidx.compose.runtime.SideEffect { app.axon.launcher.DevTrace.log("recompose: $name") }
}

/** Touch input is on (developer menu "Touch"). */
val LocalTouch = androidx.compose.runtime.staticCompositionLocalOf { true }
