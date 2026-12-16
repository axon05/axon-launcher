package app.axon.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import app.axon.launcher.Axon
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Material 3's contained loading indicator (the morphing shape on a round background), drawn on its own surface
 * and thread: it keeps moving while the launcher's main
 * thread is busy (loading apps, search results, posters), where the indicator drawn by Compose stood still.
 * The surface is [MARGIN] larger than the indicator on every side, so the turning shapes are never cut off.
 * [covered]: something is drawn above the indicator (a panel or dialog); the surface would sit above it, so Compose
 * draws the indicator then.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SurfaceLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = LoadingIndicatorDefaults.IndicatorSize,
    color: Color = LoadingIndicatorDefaults.containedIndicatorColor,
    containerColor: Color = LoadingIndicatorDefaults.containedContainerColor,
    covered: Boolean = false,
) {
    if (covered) {
        ContainedLoadingIndicator(modifier = modifier.size(size), containerColor = containerColor, indicatorColor = color)
        return
    }
    val argb = color.toArgb()
    val containerArgb = containerColor.toArgb()
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { LoadingSurface(it) },
            update = { it.color = argb; it.containerColor = containerArgb },
            modifier = Modifier.requiredSize(size + MARGIN * 2),
        )
    }
}

private val MARGIN = 8.dp

/** Draws the round background and the indicator in the middle of the surface, [MARGIN] from every edge. */
private class LoadingSurface(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    @Volatile var color: Int = AndroidColor.WHITE
    @Volatile var containerColor: Int = AndroidColor.DKGRAY
    private val containerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val margin = MARGIN.value * resources.displayMetrics.density
    private val shape = MorphingShape()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var thread: HandlerThread? = null
    /** Render thread only. */
    private var choreographer: Choreographer? = null
    @Volatile private var running = false
    private var startNanos = 0L

    init {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val t = HandlerThread("axon-loading", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        thread = t
        Handler(t.looper).post {
            choreographer = Choreographer.getInstance()
            running = true
            startNanos = System.nanoTime()
            choreographer?.postFrameCallback(frame)
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        val t = thread ?: return
        val done = CountDownLatch(1)
        Handler(t.looper).post {
            running = false
            choreographer?.removeFrameCallback(frame)
            done.countDown()
        }
        // The surface is gone when this returns: stop drawing first.
        done.await(500, TimeUnit.MILLISECONDS)
        t.quitSafely()
        thread = null
    }

    private val frame: Choreographer.FrameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        if (!running) return@FrameCallback
        render((frameTimeNanos - startNanos).coerceAtLeast(0L) / 1_000_000L)
        choreographer?.postFrameCallback(frame)
    }

    private fun render(elapsedMs: Long) {
        val canvas: Canvas = try {
            holder.lockCanvas()
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Loading indicator: no canvas", e)
            null
        } ?: return
        try {
            canvas.drawColor(AndroidColor.TRANSPARENT, PorterDuff.Mode.CLEAR)
            paint.color = color
            containerPaint.color = containerColor
            val side = min(canvas.width, canvas.height) - 2 * margin
            if (side > 0f) {
                val cx = canvas.width / 2f
                val cy = canvas.height / 2f
                canvas.drawCircle(cx, cy, side / 2f, containerPaint)
                shape.draw(canvas, paint, cx, cy, side, elapsedMs)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }
}

/**
 * The same animation as Material 3's indeterminate LoadingIndicator: every [MORPH_INTERVAL_MS] the shape morphs
 * into the next one with a bouncy spring and turns a quarter, while the whole indicator turns once every
 * [ROTATION_MS].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphingShape {
    private val polygons: List<RoundedPolygon> = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons
    private val morphs = polygons.indices.map { i -> Morph(polygons[i].normalized(), polygons[(i + 1) % polygons.size].normalized()) }
    private val scaleFactor = scaleFactor(polygons) * ACTIVE_SCALE
    private val path = Path()
    private val matrix = Matrix()
    private val bounds = RectF()

    fun draw(canvas: Canvas, paint: Paint, cx: Float, cy: Float, side: Float, elapsedMs: Long) {
        val step = elapsedMs / MORPH_INTERVAL_MS
        val index = (step % morphs.size).toInt()
        val progress = spring((elapsedMs % MORPH_INTERVAL_MS) / 1000f)
        // A quarter turn per morph (starting at one quarter), plus the steady turn.
        val morphAngle = (((step + 1) % 4) * 90f) + progress * 90f
        val globalAngle = (elapsedMs % ROTATION_MS) / ROTATION_MS.toFloat() * 360f

        path.rewind()
        morphs[index].toPath(progress, path)
        matrix.setScale(side * scaleFactor, side * scaleFactor)
        path.transform(matrix)
        path.computeBounds(bounds, true)
        path.offset(cx - bounds.centerX(), cy - bounds.centerY())

        canvas.save()
        canvas.rotate(morphAngle + globalAngle, cx, cy)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private companion object {
        const val MORPH_INTERVAL_MS = 650L
        const val ROTATION_MS = 4666L
        /** The indicator's share of its size (38 of 48 dp), as in Material 3. */
        const val ACTIVE_SCALE = 38f / 48f

        /** Spring with damping 0.6 and stiffness 200, ending once within 0.1 of the target (Material 3's spec). */
        const val DAMPING = 0.6f
        val omega = sqrt(200f)
        val omegaD = omega * sqrt(1f - DAMPING * DAMPING)
        val springEnd = ln(1f / 0.1f) / (DAMPING * omega)

        fun spring(t: Float): Float {
            if (t >= springEnd) return 1f
            val decay = exp(-DAMPING * omega * t)
            return 1f - decay * (cos(omegaD * t) + DAMPING * omega / omegaD * sin(omegaD * t))
        }

        /** Scales all shapes so each fits inside the circle it sweeps when turning (as Material 3 does). */
        fun scaleFactor(polygons: List<RoundedPolygon>): Float {
            var factor = 1f
            val b = FloatArray(4)
            val m = FloatArray(4)
            for (p in polygons) {
                p.calculateBounds(b)
                p.calculateMaxBounds(m)
                val sx = (b[2] - b[0]) / (m[2] - m[0])
                val sy = (b[3] - b[1]) / (m[3] - m[1])
                factor = min(factor, max(sx, sy))
            }
            return factor
        }
    }
}
