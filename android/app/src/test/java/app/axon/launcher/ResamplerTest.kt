package app.axon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResamplerTest {
    private fun solid(w: Int, h: Int, argb: Int) = IntArray(w * h) { argb }
    private fun red(p: Int) = p shr 16 and 0xFF

    @Test
    fun upscalesToRequestedSizeAndKeepsFlatColour() {
        val out = Resampler.resize(solid(96, 96, 0xFF3366CC.toInt()), 96, 96, 352, 352)
        assertEquals(352 * 352, out.size)
        assertTrue(out.all { it == 0xFF3366CC.toInt() })
    }

    @Test
    fun downscalesWithoutChangingFlatColour() {
        val out = Resampler.resize(solid(432, 432, 0xFFFFFFFF.toInt()), 432, 432, 352, 352)
        assertTrue(out.all { it == 0xFFFFFFFF.toInt() })
    }

    @Test
    fun enlargedEdgeStaysCompactWithExactEndpoints() {
        // Left half black, right half white, 16 px wide; enlarged 8×.
        val w = 16; val h = 4
        val src = IntArray(w * h) { if (it % w < 8) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val out = Resampler.resize(src, w, h, 128, 4)
        val row = (0 until 128).map { red(out[it]) }
        val transition = row.count { it in 26..229 }
        // Bilinear spreads the step over ~7 px at 8×; Lanczos stays within that and keeps the endpoints exact.
        assertTrue("transition $transition px", transition <= 7)
        assertEquals(0, row.first()); assertEquals(255, row.last())
    }

    @Test
    fun sharpenWithZeroAmountChangesNothing() {
        val px = IntArray(25) { 0xFF000000.toInt() or (it * 10 shl 8) }
        assertTrue(px.contentEquals(Resampler.sharpen(px, 5, 5, 0.0)))
    }

    @Test
    fun noSharpeningWhenShrinkingOrBarelyEnlarging() {
        assertEquals(0.0, Resampler.sharpenFor(0.8), 0.0)
        assertEquals(0.0, Resampler.sharpenFor(1.2), 0.0)
        assertTrue(Resampler.sharpenFor(3.7) > 0.3)
    }
}
