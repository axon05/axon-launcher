package app.axon.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sin

/** What the player's progress bar shows: the track's position, extrapolated from when it was read. */
data class ProgressTrack(
    val positionMs: Long,
    val durationMs: Long,
    /** SystemClock.elapsedRealtime() when [positionMs] was read. */
    val readAt: Long,
    val speed: Float,
    val playing: Boolean,
    val activeColor: Int,
    val trackColor: Int,
    /** Right-to-left layout: the bar fills from the right and the wave travels to the left. */
    val rtl: Boolean = false,
) {
    fun progress(now: Long): Float {
        if (durationMs <= 0) return 0f
        val elapsed = if (playing) (now - readAt) * speed else 0f
        return ((positionMs + elapsed) / durationMs).coerceIn(0f, 1f)
    }
}

/**
 * A frame's time as SystemClock.elapsedRealtime() (what [ProgressTrack.readAt] uses), from Choreographer's frame time
 * (System.nanoTime()). The launcher and the bar's surface draw the same vsync with the same time, so the wave is in
 * the same place in both.
 */
fun frameClockMs(frameTimeNanos: Long): Long =
    (frameTimeNanos + SystemClock.elapsedRealtimeNanos() - System.nanoTime()) / 1_000_000L

/**
 * Draws the player's wavy progress bar on any canvas: the launcher's own (while it draws the bar itself) and the
 * bar's own surface. One drawing for both, so switching between them can't be seen.
 */
class WavyBar(density: Float) {
    private val stroke = 4f * density
    private val amplitude = 3f * density
    private val wavelength = 18f * density
    private val gap = 4f * density
    /** How fast the wave travels while playing, in px per second. */
    private val waveSpeed = 14f * density
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = stroke
    }

    fun draw(canvas: Canvas, width: Float, height: Float, track: ProgressTrack, now: Long) {
        if (!track.rtl) return drawLtr(canvas, width, height, track, now)
        // Right to left: the same bar, mirrored.
        canvas.save()
        canvas.scale(-1f, 1f, width / 2f, 0f)
        drawLtr(canvas, width, height, track, now)
        canvas.restore()
    }

    private fun drawLtr(canvas: Canvas, width: Float, height: Float, track: ProgressTrack, now: Long) {
        val cy = height / 2f
        val start = stroke / 2f
        val end = width - stroke / 2f
        if (end <= start) return
        val activeEnd = start + (end - start) * track.progress(now)
        // The flat track after a small gap.
        val trackStart = activeEnd + gap + stroke
        if (trackStart < end) {
            paint.color = track.trackColor
            canvas.drawLine(trackStart, cy, end, cy, paint)
        }
        if (activeEnd <= start) return
        paint.color = track.activeColor
        if (!track.playing) {
            canvas.drawLine(start, cy, activeEnd, cy, paint)
            return
        }
        // The wave travels to the right while playing.
        val phase = (now % 1_000_000L) / 1000f * waveSpeed
        path.rewind()
        var x = start
        val step = 2f
        path.moveTo(x, cy + wave(x, phase))
        while (x < activeEnd) {
            x = minOf(x + step, activeEnd)
            path.lineTo(x, cy + wave(x, phase))
        }
        canvas.drawPath(path, paint)
    }

    private fun wave(x: Float, phase: Float): Float = amplitude * sin(((x - phase) / wavelength * 2f * PI).toFloat())
}

/**
 * The player's progress bar on its own surface, drawn on its own thread. While music plays the bar moves every
 * frame; here that redraws only the bar, and the launcher's window (its UI thread, its render thread, everything
 * else on screen) stays idle. By default it draws in software: the bar is small, and the launcher's render thread,
 * which a hardware canvas would share, stays free for the remote. [hardware] (developer menu) draws with the GPU.
 *
 * The surface stays alive and is only shown or hidden, in the same frame in which the launcher stops or starts
 * drawing the bar itself (see [attach] and [detach]), so the switch can't be seen.
 */
class ProgressSurface(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    private val bar = WavyBar(resources.displayMetrics.density)
    /**
     * Free space around the bar on every side: the surface is this much larger than the bar, so the wave, its
     * round caps and any rounding of the position are never cut off at the surface's edge.
     */
    val margin = (6f * resources.displayMetrics.density).toInt()

    /** Draw with the GPU (a hardware canvas on the launcher's render thread) instead of in software. */
    @Volatile var hardware = false
    /** Tints the whole surface, margin included (developer menu). */
    @Volatile var outline = false
    @Volatile private var track: ProgressTrack? = null
    /** Where the bar sits inside the surface (sub-pixel offset plus [margin]) and its exact size. */
    @Volatile private var inner = RectF()

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    /** Render thread only. */
    private var choreographer: Choreographer? = null
    private var frameQueued = false
    private var ready = false
    /** Render thread only: the surface is on screen and keeps drawing. */
    private var live = false

    /** Main thread: what the launcher wants; [pendingShown] runs once the first frame is drawn. */
    private var wanted = false
    private var pendingShown: (() -> Unit)? = null
    private var created = false

    /** Main thread: the surface is on screen. */
    val shown: Boolean get() = wanted && pendingShown == null && created

    private val outlinePaint = Paint().apply { color = 0x55FF00FF }

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        // Touches go to the launcher below.
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /**
     * The surface's layout frame for a bar at [bounds] (window pixels), relative to [originX]/[originY]: whole
     * pixels around the bar plus [margin]. The bar's sub-pixel position is kept for drawing.
     */
    fun frameFor(bounds: RectF, originX: Int, originY: Int, out: android.graphics.Rect) {
        val left = floor(bounds.left).toInt() - margin
        val top = floor(bounds.top).toInt() - margin
        val right = ceil(bounds.right).toInt() + margin
        val bottom = ceil(bounds.bottom).toInt() + margin
        out.set(left - originX, top - originY, right - originX, bottom - originY)
        val dx = bounds.left - left
        val dy = bounds.top - top
        val next = RectF(dx, dy, dx + bounds.width(), dy + bounds.height())
        if (next != inner) {
            inner = next
            handler?.post { if (live) requestFrame() }
        }
    }

    fun update(next: ProgressTrack) {
        val previous = track
        track = next
        if (previous != next) handler?.post { if (live) requestFrame() }
    }

    /** Redraws once, e.g. after [outline] changed. */
    fun redraw() {
        handler?.post { if (live) requestFrame() }
    }

    /**
     * Main thread. Draws the bar (still hidden), then shows the surface together with the launcher's next frame
     * and calls [onShown] right before that frame, which is where the launcher stops drawing the bar itself.
     */
    fun attach(onShown: () -> Unit) {
        wanted = true
        pendingShown = onShown
        trace("attach")
        if (created) handler?.post { startDrawing() }
    }

    /** Main thread. Hides the surface together with the launcher's next frame, the one that draws the bar again. */
    fun detach() {
        if (!wanted) return
        wanted = false
        pendingShown = null
        trace("detach")
        setLayerVisible(false, synced = true)
        handler?.post {
            live = false
            choreographer?.removeFrameCallback(frame)
            frameQueued = false
            // Leaves an empty buffer, in case the system shows the surface again on its own (e.g. a resize).
            render(null)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        created = true
        // Hidden until the launcher hands the bar over.
        setLayerVisible(false, synced = false)
        val t = HandlerThread("axon-progress", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        thread = t
        handler = Handler(t.looper).apply {
            post {
                choreographer = Choreographer.getInstance()
                ready = true
                render(null)
            }
            if (wanted) post { startDrawing() }
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        // A resize may show the surface again: keep it as the launcher wants it.
        if (!wanted) setLayerVisible(false, synced = false)
        handler?.post { if (live) requestFrame() else render(null) }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        created = false
        val h = handler ?: return
        val done = CountDownLatch(1)
        h.post {
            ready = false
            live = false
            choreographer?.removeFrameCallback(frame)
            frameQueued = false
            done.countDown()
        }
        // The surface is gone when this returns: stop drawing first.
        done.await(500, TimeUnit.MILLISECONDS)
        thread?.quitSafely()
        thread = null
        handler = null
        // Shown again only after a new hand-over.
        pendingShown?.let { } ?: run { if (wanted) pendingShown = {} }
    }

    /** Render thread: first frame, then show it in sync with the launcher. */
    private fun startDrawing() {
        if (!ready) return
        val t = track ?: return
        render(t, frameClockMs(System.nanoTime()))
        live = true
        post {
            if (!wanted) return@post
            val shown = pendingShown ?: return@post
            pendingShown = null
            setLayerVisible(true, synced = true)
            shown()
            trace("shown")
        }
        if (t.playing) requestFrame()
    }

    private val frame = Choreographer.FrameCallback { frameTimeNanos ->
        frameQueued = false
        if (!ready || !live) return@FrameCallback
        val t = track ?: return@FrameCallback
        render(t, frameClockMs(frameTimeNanos))
        // Keep moving while playing; a paused bar is drawn once and the thread sleeps.
        if (t.playing) requestFrame()
    }

    private fun requestFrame() {
        if (!ready || frameQueued) return
        frameQueued = true
        choreographer?.postFrameCallback(frame)
    }

    /** Render thread. [t] null leaves the surface empty. */
    private fun render(t: ProgressTrack?, now: Long = 0L) {
        if (!ready) return
        val canvas = try {
            if (hardware) holder.lockHardwareCanvas() else holder.lockCanvas()
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Progress bar: no canvas", e)
            null
        } ?: return
        try {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            if (t != null) {
                if (outline) canvas.drawPaint(outlinePaint)
                val r = inner
                canvas.translate(r.left, r.top)
                bar.draw(canvas, r.width(), r.height(), t, now)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    /**
     * Main thread. Shows or hides the surface's layer; [synced] applies it with the window's next frame, so it
     * changes together with what the launcher draws.
     */
    private fun setLayerVisible(visible: Boolean, synced: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            alpha = if (visible) 1f else 0f
            return
        }
        val sc = surfaceControl ?: return
        if (!sc.isValid) return
        val t = SurfaceControl.Transaction().setVisibility(sc, visible)
        if (synced && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val root = rootSurfaceControl
            if (root != null) {
                root.applyTransactionOnDraw(t)
                // Makes sure the window draws that frame.
                (parent as? android.view.View)?.invalidate()
                return
            }
        }
        t.apply()
    }

    companion object {
        /**
         * Android 10 (API 29) and later: the surface's layer can be shown and hidden without the view. Before that
         * (Fire TV Stick Lite, Android 9) a hidden SurfaceView would cover dialogs, so the launcher draws the bar.
         */
        val SUPPORTED = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }

    private fun trace(what: String) {
        if (DevTrace.enabled) Log.d(DevTrace.TAG, "progress bar: $what (hardware=$hardware)")
    }
}
