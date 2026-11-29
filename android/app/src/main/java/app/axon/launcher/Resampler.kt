package app.axon.launcher

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Image scaling for tile artwork on opaque ARGB pixel arrays (no Android types, so it's unit tested).
 * Runs once per app when its tile is rendered. Lanczos-3 keeps edges and text sharp; a light unsharp mask
 * compensates for the softness of upscaling.
 */
object Resampler {
    private const val A = 3.0

    private fun lanczos(x: Double): Double {
        val ax = abs(x)
        if (ax < 1e-9) return 1.0
        if (ax >= A) return 0.0
        val px = PI * x
        return A * sin(px) * sin(px / A) / (px * px)
    }

    /** Resizes opaque [src] ([sw]×[sh]) to [dw]×[dh] with Lanczos-3 (wider support when shrinking). */
    fun resize(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        require(src.size == sw * sh && dw > 0 && dh > 0)
        if (sw == dw && sh == dh) return src.copyOf()
        // Horizontal pass: sh rows × dw columns, three float channels.
        val tmp = FloatArray(dw * sh * 3)
        pass(sw, dw) { x, taps ->
            for (y in 0 until sh) {
                var r = 0.0; var g = 0.0; var b = 0.0
                val row = y * sw
                for ((i, w) in taps) {
                    val p = src[row + i]
                    r += w * (p shr 16 and 0xFF); g += w * (p shr 8 and 0xFF); b += w * (p and 0xFF)
                }
                val o = (y * dw + x) * 3
                tmp[o] = r.toFloat(); tmp[o + 1] = g.toFloat(); tmp[o + 2] = b.toFloat()
            }
        }
        // Vertical pass.
        val out = IntArray(dw * dh)
        pass(sh, dh) { y, taps ->
            for (x in 0 until dw) {
                var r = 0.0; var g = 0.0; var b = 0.0
                for ((i, w) in taps) {
                    val o = (i * dw + x) * 3
                    r += w * tmp[o]; g += w * tmp[o + 1]; b += w * tmp[o + 2]
                }
                out[y * dw + x] = pack(r, g, b)
            }
        }
        return out
    }

    /** For each output index along one axis, the normalised source taps (index, weight). */
    private inline fun pass(srcLen: Int, dstLen: Int, body: (Int, List<Pair<Int, Double>>) -> Unit) {
        val scale = srcLen.toDouble() / dstLen
        val support = max(1.0, scale) // widen the filter when shrinking, to avoid aliasing
        val radius = A * support
        for (d in 0 until dstLen) {
            val center = (d + 0.5) * scale - 0.5
            val lo = floor(center - radius).toInt()
            val hi = ceil(center + radius).toInt()
            val taps = ArrayList<Pair<Int, Double>>(hi - lo + 1)
            var sum = 0.0
            for (s in lo..hi) {
                val w = lanczos((s - center) / support)
                if (w == 0.0) continue
                taps.add(s.coerceIn(0, srcLen - 1) to w)
                sum += w
            }
            body(d, if (sum == 0.0) taps else taps.map { it.first to it.second / sum })
        }
    }

    /** Unsharp mask with a 3×3 blur; [amount] 0 leaves the image unchanged. */
    fun sharpen(px: IntArray, w: Int, h: Int, amount: Double): IntArray {
        if (amount <= 0.0 || w < 3 || h < 3) return px.copyOf()
        val out = IntArray(px.size)
        for (y in 0 until h) for (x in 0 until w) {
            var br = 0; var bg = 0; var bb = 0
            for (dy in -1..1) for (dx in -1..1) {
                val p = px[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                br += p shr 16 and 0xFF; bg += p shr 8 and 0xFF; bb += p and 0xFF
            }
            val p = px[y * w + x]
            val r = p shr 16 and 0xFF; val g = p shr 8 and 0xFF; val b = p and 0xFF
            out[y * w + x] = pack(
                r + amount * (r - br / 9.0),
                g + amount * (g - bg / 9.0),
                b + amount * (b - bb / 9.0),
            )
        }
        return out
    }

    /** Sharpening for a given enlargement: none for downscaling, gentle for 1.3×, stronger up to 4×. */
    fun sharpenFor(upscale: Double): Double = when {
        upscale <= 1.3 -> 0.0
        else -> ((upscale - 1.3) * 0.22).coerceIn(0.15, 0.6)
    }

    private fun pack(r: Double, g: Double, b: Double): Int =
        (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)

    private fun c(v: Double): Int = v.roundToInt().coerceIn(0, 255)
}
