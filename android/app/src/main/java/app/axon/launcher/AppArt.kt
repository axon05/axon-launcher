package app.axon.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.content.pm.ApplicationInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.util.DisplayMetrics
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

/**
 * Square tile artwork for every app, plus profile avatars.
 *
 * Adaptive icons are drawn with both layers and no mask, legacy icons are trimmed and scaled to fill the square,
 * and apps without an icon use their cropped TV banner. Each tile is rendered once per app version into
 * filesDir/icons at tile size and decoded as RGB_565 (~240 KB), so nothing is scaled while scrolling.
 */
class AppArt(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    private val dir = File(context.filesDir, "icons").apply {
        mkdirs()
        // Old artwork formats (centred icons, banners) are no longer used.
        listFiles { f -> f.name.contains("-tile@") || f.name.endsWith("-icon@2.png") || f.name.endsWith("-banner@2.png") || f.name.contains("@3.") }
            ?.forEach { it.delete() }
    }

    /** Up to 12 MB of decoded tiles (~37 apps at 400x400 RGB_565), LRU. */
    private val tileCache = object : LruCache<String, TileArt>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: TileArt) = value.bytes.coerceAtLeast(1)
    }
    private val avatarCache = LruCache<String, ImageBitmap>(8)

    data class TileArt(val image: ImageBitmap?, val accentColor: Int, val bytes: Int = 0)

    fun cached(appId: String): TileArt? = tileCache.get(appId)

    /** Loads the tile for [appId], rendering it on first use. Don't call on the main thread. */
    @Synchronized
    fun load(appId: String): TileArt {
        tileCache.get(appId)?.let { return it }
        val updated = try { pm.getPackageInfo(appId, 0).lastUpdateTime } catch (_: Exception) { 0L }
        val file = ensureFile("$appId-tile2@$TILE_PX.png", updated) { renderTile(appId) }
        val bmp = file?.let { decode(it, Bitmap.Config.RGB_565) }
        bmp?.prepareToDraw()
        val art = TileArt(image = bmp?.asImageBitmap(), accentColor = computeAccent(bmp), bytes = bmp?.allocationByteCount ?: 0)
        tileCache.put(appId, art)
        return art
    }

    fun loadProfileAvatar(avatarPath: String): ImageBitmap? {
        if (avatarPath.isBlank()) return null
        avatarCache.get(avatarPath)?.let { return it }
        val fileName = avatarPath.substringAfter("/icons/").substringBefore("?")
        if (fileName.isBlank() || fileName.contains('/') || fileName.contains("..")) return null
        val file = File(dir, fileName)
        if (!file.isFile) return null
        val img = decode(file, Bitmap.Config.ARGB_8888)?.asImageBitmap() ?: return null
        avatarCache.put(avatarPath, img)
        return img
    }

    /** Incremented when an app icon may have changed, so visible tiles reload. */
    val generation = androidx.compose.runtime.mutableIntStateOf(0)

    fun invalidate(appId: String) {
        tileCache.remove(appId)
        generation.intValue++
    }

    /** Memory pressure: drop cached tiles when the launcher is in the background. */
    fun trim(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> { tileCache.evictAll(); avatarCache.evictAll() }
            // Hidden: drop the cache. Tiles on screen are still referenced by the UI; everything else is
            // reloaded from disk when needed.
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> tileCache.evictAll()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> tileCache.trimToSize(CACHE_BYTES / 2)
        }
    }

    private fun renderTile(appId: String): Bitmap? {
        val launch = pm.getLeanbackLaunchIntentForPackage(appId) ?: pm.getLaunchIntentForPackage(appId)
        val activity = launch?.let { pm.resolveActivity(it, 0)?.activityInfo }
        val app = activity?.applicationInfo ?: safe { pm.getApplicationInfo(appId, 0) }
        val icon = sharpest(app, activity?.iconResource ?: 0, app?.icon ?: 0)
            ?: activity?.loadIcon(pm) ?: safe { pm.getApplicationIcon(appId) }
        if (icon != null && icon !is ColorDrawable) {
            return if (icon is AdaptiveIconDrawable) fullBleedAdaptive(icon) else coverLegacy(icon)
        }
        val banner = sharpest(app, activity?.bannerResource ?: 0, app?.banner ?: 0)
            ?: activity?.loadBanner(pm) ?: safe { pm.getApplicationBanner(appId) } ?: return null
        return coverLegacy(banner)
    }

    /**
     * The app's drawable at the highest density it ships (xxxhdpi). The Streamer runs at xhdpi, where most icons
     * are only 96 px, but apps usually include 192 px or larger.
     */
    private fun sharpest(app: ApplicationInfo?, vararg ids: Int): Drawable? {
        app ?: return null
        val res = safe { pm.getResourcesForApplication(app) } ?: return null
        val id = ids.firstOrNull { it != 0 } ?: return null
        return safe { res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null) }
    }

    /** Draws both layers of an adaptive icon so the safe zone fills the tile. Small bitmap layers are upscaled with [Resampler]. */
    private fun fullBleedAdaptive(icon: AdaptiveIconDrawable): Bitmap {
        val s = TILE_PX
        // Layers are 108 units with a 72-unit safe zone; extend ~18 units past each edge (slightly less so wide
        // foreground logos aren't clipped).
        val ext = (s * 18f / 72f).toInt() - (s * 0.06f).toInt()
        val needed = s + 2 * ext
        val native = listOfNotNull(icon.foreground, icon.background)
            .filter { it is BitmapDrawable }
            .maxOfOrNull { maxOf(it.intrinsicWidth, it.intrinsicHeight) } ?: 0
        // Render small bitmap layers at their own size, everything else at tile size.
        val factor = if (native in 1 until needed) native.toFloat() / needed else 1f
        val rs = (s * factor).toInt().coerceAtLeast(16)
        val re = (ext * factor).toInt()
        val bitmap = Bitmap.createBitmap(rs, rs, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        icon.background?.let { it.setBounds(-re, -re, rs + re, rs + re); it.draw(canvas) }
        icon.foreground?.let { it.setBounds(-re, -re, rs + re, rs + re); it.draw(canvas) }
        return toTile(bitmap, Rect(0, 0, rs, rs), Color.WHITE)
    }

    /** Any other drawable: trim transparent margins and scale the rest to cover the square. */
    private fun coverLegacy(d: Drawable): Bitmap {
        val raw: Bitmap = if (d is BitmapDrawable && d.bitmap != null) {
            // Keep the bitmap's own resolution; it's upscaled once with Resampler.
            d.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            // Vectors scale cleanly, so draw them at tile size.
            val w = d.intrinsicWidth.takeIf { it > 0 } ?: TILE_PX
            val h = d.intrinsicHeight.takeIf { it > 0 } ?: TILE_PX
            val scale = maxOf(1f, TILE_PX.toFloat() / minOf(w, h))
            val rw = (w * scale).toInt().coerceAtLeast(1)
            val rh = (h * scale).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888).also { b ->
                d.setBounds(0, 0, rw, rh)
                d.draw(Canvas(b))
            }
        }
        val box = opaqueBounds(raw) ?: Rect(0, 0, raw.width, raw.height)
        val side = minOf(box.width(), box.height())
        val left = box.left + (box.width() - side) / 2
        val top = box.top + (box.height() - side) / 2
        return toTile(raw, Rect(left, top, left + side, top + side), edgeColor(raw, box))
    }

    /** Crops [src], flattens it onto [background] and scales it to tile size (Lanczos-3, plus sharpening when enlarging). */
    private fun toTile(bmp: Bitmap, src: Rect, background: Int): Bitmap {
        // Pre-shrink very large sources (xxxhdpi banners can be 2560 px wide) to 2x tile size to keep the arrays small.
        val limit = TILE_PX * 2
        val shrink = minOf(1f, limit.toFloat() / maxOf(src.width(), src.height()))
        val w = (src.width() * shrink).toInt().coerceAtLeast(1)
        val h = (src.height() * shrink).toInt().coerceAtLeast(1)
        val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(background)
            drawBitmap(bmp, src, Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        if (bmp !== flat) bmp.recycle()
        val px = IntArray(w * h)
        flat.getPixels(px, 0, w, 0, 0, w, h)
        flat.recycle()
        val upscale = TILE_PX.toDouble() / minOf(w, h)
        var out = Resampler.resize(px, w, h, TILE_PX, TILE_PX)
        out = Resampler.sharpen(out, TILE_PX, TILE_PX, Resampler.sharpenFor(upscale))
        return Bitmap.createBitmap(out, TILE_PX, TILE_PX, Bitmap.Config.ARGB_8888)
    }

    /** Bounding box of non-transparent pixels, or null if the image is (almost) empty. */
    private fun opaqueBounds(b: Bitmap): Rect? {
        val w = b.width
        val h = b.height
        val row = IntArray(w)
        var top = -1; var bottom = -1; var left = w; var right = -1
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            var found = false
            for (x in 0 until w) {
                if (Color.alpha(row[x]) > 24) {
                    found = true
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
            if (found) { if (top < 0) top = y; bottom = y }
        }
        if (top < 0 || right < left) return null
        val r = Rect(left, top, right + 1, bottom + 1)
        return if (r.width() < 8 || r.height() < 8) null else r
    }

    /** Colour along the visible edge, used as background so trimmed rounded corners blend in. */
    private fun edgeColor(b: Bitmap, box: Rect): Int {
        val y = (box.top + box.height() / 2).coerceIn(0, b.height - 1)
        val x = (box.left + 2).coerceIn(0, b.width - 1)
        val px = b.getPixel(x, y)
        return if (Color.alpha(px) > 200) px or 0xFF000000.toInt() else Color.WHITE
    }

    private fun ensureFile(name: String, updated: Long, draw: () -> Bitmap?): File? {
        val file = File(dir, name)
        val none = File(dir, "$name.none")
        if (file.isFile && file.lastModified() >= updated) return file
        if (none.isFile && none.lastModified() >= updated) return null
        val bitmap = try { draw() } catch (e: Exception) {
            Log.w(Axon.TAG, "No artwork $name", e)
            null
        }
        if (bitmap == null) {
            try { none.writeText("") } catch (_: Exception) {}
            return null
        }
        val tmp = File(dir, "$name.tmp")
        return try {
            FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            tmp.renameTo(file)
            file
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Failed saving artwork $name", e)
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun decode(file: File, config: Bitmap.Config): Bitmap? = try {
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = config })
    } catch (_: Exception) {
        null
    }

    /** Softened average colour of the tile, shown while loading and for apps without artwork. */
    private fun computeAccent(bmp: Bitmap?): Int {
        if (bmp == null) return DEFAULT_ACCENT
        return try {
            val px = Bitmap.createScaledBitmap(bmp, 1, 1, true).let { s -> s.getPixel(0, 0).also { if (s !== bmp) s.recycle() } }
            val hsv = FloatArray(3)
            Color.colorToHSV(px, hsv)
            hsv[1] = hsv[1].coerceIn(0.12f, 0.6f)
            hsv[2] = hsv[2].coerceIn(0.3f, 0.85f)
            Color.HSVToColor(hsv)
        } catch (_: Exception) {
            DEFAULT_ACCENT
        }
    }

    private fun <T> safe(block: () -> T): T? = try { block() } catch (_: Exception) { null }

    companion object {
        /** Tiles are 200 dp; the Streamer renders at 2x (xhdpi), so 400 px is pixel-exact. */
        const val TILE_PX = 400
        private const val CACHE_BYTES = 12 * 1024 * 1024
        private const val DEFAULT_ACCENT = 0xFF3E4C5E.toInt()
    }
}
