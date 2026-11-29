package app.axon.launcher

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** UI sounds synthesised in code, rendered once to small WAV files in cacheDir and played via SoundPool. */
class UiSounds(context: Context, initialEnabled: Boolean) {
    @Volatile var enabled: Boolean = initialEnabled

    private val soundPool: SoundPool
    private var idMove = 0
    private var idSelect = 0
    private var idBack = 0
    private var idEdge = 0
    private var idMenu = 0
    private var moveStep = 0

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        val dir = File(context.cacheDir, "ui_sounds_v1").apply { mkdirs() }
        idMove = loadWav(File(dir, "move.wav")) { synthMove() }
        idSelect = loadWav(File(dir, "select.wav")) { synthSelect() }
        idBack = loadWav(File(dir, "back.wav")) { synthBack() }
        idEdge = loadWav(File(dir, "edge.wav")) { synthEdge() }
        idMenu = loadWav(File(dir, "menu.wav")) { synthMenu() }
    }

    fun playMove() {
        if (!enabled || idMove == 0) return
        val rate = MOVE_PITCHES[moveStep++ % MOVE_PITCHES.size]
        soundPool.play(idMove, VOLUME_MOVE, VOLUME_MOVE, 1, 0, rate)
    }

    fun playSelect() {
        if (!enabled || idSelect == 0) return
        soundPool.play(idSelect, VOLUME_NORMAL, VOLUME_NORMAL, 1, 0, 1.0f)
    }

    fun playBack() {
        if (!enabled || idBack == 0) return
        soundPool.play(idBack, VOLUME_NORMAL, VOLUME_NORMAL, 1, 0, 1.0f)
    }

    fun playEdge() {
        if (!enabled || idEdge == 0) return
        soundPool.play(idEdge, VOLUME_NORMAL, VOLUME_NORMAL, 1, 0, 1.0f)
    }

    fun playMenu() {
        if (!enabled || idMenu == 0) return
        soundPool.play(idMenu, VOLUME_NORMAL, VOLUME_NORMAL, 1, 0, 1.0f)
    }

    fun release() {
        soundPool.release()
    }

    private fun loadWav(file: File, synth: () -> ShortArray): Int {
        return try {
            if (!file.isFile || file.length() < 44L) {
                val samples = synth()
                FileOutputStream(file).use { it.write(encodeWav(samples)) }
            }
            soundPool.load(file.absolutePath, 1)
        } catch (_: Exception) {
            0
        }
    }

    /** Soft woody tick (~32 ms). */
    private fun synthMove(): ShortArray {
        val count = (SAMPLE_RATE * 0.032).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = i.toDouble() / count
            val freq = 520.0 + 160.0 * (1.0 - progress)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.002)).coerceAtMost(1.0)
            val env = attack * exp(-progress * 6.5)
            val wave = sin(phase) * 0.8 + sin(phase * 2.0) * 0.2
            out[i] = (wave * env * 18000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Warm ascending two-step chime (~85 ms). */
    private fun synthSelect(): ShortArray {
        val count = (SAMPLE_RATE * 0.085).toInt()
        val out = ShortArray(count)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val f1 = 587.33 // D5
            val f2 = 880.00 // A5
            phase1 += 2.0 * PI * f1 / SAMPLE_RATE
            phase2 += 2.0 * PI * f2 / SAMPLE_RATE
            val env1 = exp(-progress * 5.0) * (1.0 - progress)
            val secondStart = 0.22
            val env2 = if (progress > secondStart) {
                val p2 = (progress - secondStart) / (1.0 - secondStart)
                val att = (p2 / 0.08).coerceAtMost(1.0)
                att * exp(-p2 * 4.2)
            } else 0.0
            val wave = sin(phase1) * env1 * 0.55 + sin(phase2) * env2 * 0.65
            out[i] = (wave * 20000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Gentle descending soft tone (~70 ms). */
    private fun synthBack(): ShortArray {
        val count = (SAMPLE_RATE * 0.070).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val freq = 510.0 - 150.0 * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.003)).coerceAtMost(1.0)
            val env = attack * exp(-progress * 4.8)
            val wave = sin(phase) * 0.85 + sin(phase * 1.5) * 0.15
            out[i] = (wave * env * 18000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Soft low thud for end-of-row bump (~48 ms). */
    private fun synthEdge(): ShortArray {
        val count = (SAMPLE_RATE * 0.048).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            val freq = 175.0 - 55.0 * progress
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.002)).coerceAtMost(1.0)
            val env = attack * exp(-progress * 7.0)
            val wave = sin(phase) * 0.9 + sin(phase * 2.0) * 0.1
            out[i] = (wave * env * 22000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /** Light chord for opening the options panel (~95 ms). */
    private fun synthMenu(): ShortArray {
        val count = (SAMPLE_RATE * 0.095).toInt()
        val out = ShortArray(count)
        var p1 = 0.0
        var p2 = 0.0
        var p3 = 0.0
        for (i in 0 until count) {
            val progress = i.toDouble() / count
            p1 += 2.0 * PI * 440.0 / SAMPLE_RATE
            p2 += 2.0 * PI * 659.25 / SAMPLE_RATE
            p3 += 2.0 * PI * 880.0 / SAMPLE_RATE
            val attack = (i / (SAMPLE_RATE * 0.005)).coerceAtMost(1.0)
            val tail = 0.5 * (1.0 + cos(PI * progress))
            val env = attack * tail * exp(-progress * 2.8)
            val wave = sin(p1) * 0.45 + sin(p2) * 0.35 + sin(p3) * 0.20
            out[i] = (wave * env * 19000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun encodeWav(samples: ShortArray): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteArrayOutputStream(44 + dataSize)
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(36 + dataSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM chunk size
        writeShortLE(1) // PCM format
        writeShortLE(1) // mono
        writeIntLE(SAMPLE_RATE)
        writeIntLE(SAMPLE_RATE * 2) // byte rate
        writeShortLE(2) // block align
        writeShortLE(16) // bits per sample
        writeAscii("data")
        writeIntLE(dataSize)
        for (s in samples) writeShortLE(s.toInt())
        return out.toByteArray()
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val VOLUME_MOVE = 0.24f
        private const val VOLUME_NORMAL = 0.30f
        private val MOVE_PITCHES = floatArrayOf(0.97f, 1.00f, 1.04f, 1.01f, 0.98f)
    }
}
