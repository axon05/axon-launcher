package app.axon.launcher

import android.content.Context
import android.graphics.Rect
import android.widget.FrameLayout

/**
 * Holds the launcher's Compose view and lets Android hand focus back to it one frame late.
 *
 * When the focused element disappears in the same frame in which a text field gets new text at once (a recent
 * search picked, a spoken query, the keyboard's speech to text), Android gives the focus back to the views right
 * away. Compose then focuses the search field while its layout still holds the old text and crashes
 * ("offset is out of bounds"). Waiting until the frame is laid out avoids that. Focus that Compose asks for
 * itself doesn't pass through here and isn't delayed.
 */
class FocusDeferringLayout(context: Context) : FrameLayout(context) {
    private var pending = false

    override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        if (!pending) {
            pending = true
            val rect = previouslyFocusedRect?.let(::Rect)
            // After this frame's layout: the runnable runs once the current frame (with its layout pass) is done.
            post {
                pending = false
                if (!hasFocus()) super.onRequestFocusInDescendants(direction, rect)
            }
        }
        return false
    }
}
