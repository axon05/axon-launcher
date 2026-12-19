package app.axon.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** How a title can be watched in an app, best first. */
enum class OfferKind(@androidx.annotation.StringRes val label: Int) {
    FREE(R.string.offer_free),
    FLATRATE(R.string.offer_flatrate),
    ADS(R.string.offer_ads),
    RENT(R.string.offer_rent),
    BUY(R.string.offer_buy),
}

/** An installed app that has the title. [url] opens it directly, or "" if only the app's search can find it. */
data class ContentOffer(val appId: String, val service: String, val kind: OfferKind, val url: String)

/** A movie or show from the search, with where it can be watched. */
data class ContentTitle(
    val id: String,
    val title: String,
    val year: Int,
    val show: Boolean,
    /** Poster URL on TMDB's image server, or "". */
    val posterUrl: String,
    val description: String,
    /** Installed apps that have it, best offer first. */
    val offers: List<ContentOffer>,
    /** Services that have it but aren't installed on the TV (names only). */
    val elsewhere: List<String>,
)

/**
 * Movie and show search across streaming services, with TMDB's catalogue (themoviedb.org) for the TV's region and
 * where to watch from TMDB's watch providers (data by JustWatch, licensed through TMDB). Needs the user's own,
 * free TMDB key, set over adb and stored only on this TV; without it the search shows a banner instead. Offers are
 * mapped to the apps installed on this TV. All calls block, so run them off the main thread.
 */
class ContentSearch(private val context: Context) {
    private val results = object : LinkedHashMap<String, List<ContentTitle>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ContentTitle>>?) = size > 20
    }
    private val posters = object : LruCache<String, Bitmap>(POSTER_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val keyStore = context.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)

    /** The TMDB key (a v4 read access token or a v3 API key), or "". Kept out of backups and the developer tools. */
    var key: String
        get() = keyStore.getString(KEY, "").orEmpty()
        set(value) {
            keyStore.edit().putString(KEY, value.trim()).apply()
            synchronized(results) { results.clear() }
        }

    /** Whether the search has titles to show: with a key, or with the developer tools' test data. */
    val available: Boolean get() = key.isNotEmpty() || testTitles || simulateOffline

    /**
     * Titles for [query], most relevant first, in the TV's region and the app's language, each with the installed
     * apps that have it. Throws [KeyRejected] if TMDB doesn't accept the key, or another exception if it's unreachable.
     */
    fun search(query: String): List<ContentTitle> {
        val q = query.trim().take(100)
        if (q.isEmpty()) return emptyList()
        if (simulateOffline) throw java.io.IOException("Simulated offline (developer tools)")
        if (testTitles) return testTitles(q)
        val k = key.ifEmpty { return emptyList() }
        val (country, language) = market()
        val cacheKey = "$country|$language|${q.lowercase()}"
        synchronized(results) { results[cacheKey]?.let { return it } }
        val url = "$API/search/multi?include_adult=false&page=1&language=$language-$country&region=$country&query=" +
            java.net.URLEncoder.encode(q, "UTF-8")
        val hits = JSONObject(fetch(url, k).decodeToString()).getJSONArray("results")
        val found = (0 until hits.length()).map { hits.getJSONObject(it) }
            .filter { it.optString("media_type") == "movie" || it.optString("media_type") == "tv" }
            .take(MAX_TITLES)
        // Where to watch: one request per title, a few at a time.
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        val out = try {
            found.map { hit -> pool.submit<ContentTitle?> { parseTitle(hit, country, k) } }.mapNotNull { it.get() }
        } finally {
            pool.shutdownNow()
        }
        synchronized(results) { results[cacheKey] = out }
        return out
    }

    /** Developer tools: what kind of key is stored, never the key itself. */
    val keyKind: String get() = when {
        key.isEmpty() -> "no key"
        V3_KEY.matches(key) -> "API key"
        else -> "read access token"
    }

    /** Developer tools: one request to TMDB with the key; the time it took in ms. Throws like [search]. */
    fun check(): Long {
        val k = key.ifEmpty { throw IllegalStateException("no key") }
        val start = System.nanoTime()
        fetch("$API/configuration", k)
        return (System.nanoTime() - start) / 1_000_000
    }

    /** TMDB answered 401: the key is wrong or was revoked. */
    class KeyRejected : Exception("TMDB didn't accept the key")

    /** The TV's region (system setting, not the app language) and the app's display language. */
    private fun market(): Pair<String, String> {
        val country = android.content.res.Resources.getSystem().configuration.locales[0].country.uppercase().ifBlank { "US" }
        val language = context.resources.configuration.locales[0].language.lowercase().ifBlank { "en" }
        return country to language
    }

    /** Poster scaled for a card (RGB_565, LRU cache by bytes). */
    fun poster(url: String): Bitmap? {
        if (url.isEmpty()) return null
        posters.get(url)?.let { return it }
        if (url.startsWith(TEST_POSTER)) return testPoster(url).also { posters.put(url, it) }
        if (!url.startsWith(IMAGES)) return null
        val bytes = runCatching { fetch(url, null) }.getOrNull() ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= POSTER_PX) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }) ?: return null
        posters.put(url, bmp)
        return bmp
    }

    /** Developer tools: a placeholder poster drawn on the TV (colour gradient and title), no network request. */
    private fun testPoster(url: String): Bitmap {
        val index = url.removePrefix(TEST_POSTER).toIntOrNull() ?: 0
        val title = TEST_TITLES.getOrNull(index)
        val w = POSTER_PX
        val h = POSTER_PX * 3 / 2
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val (top, bottom) = testPosterColors(index)
        canvas.drawPaint(android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP)
        })
        if (title != null) {
            val pad = w * 0.1f
            val paint = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = w * 0.13f
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            }
            val layout = android.text.StaticLayout.Builder.obtain(title.title, 0, title.title.length, paint, (w - 2 * pad).toInt())
                .setMaxLines(4).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            canvas.save()
            canvas.translate(pad, h - pad - layout.height - paint.textSize)
            layout.draw(canvas)
            canvas.restore()
            paint.apply { textSize = w * 0.08f; typeface = android.graphics.Typeface.SANS_SERIF; alpha = 200 }
            canvas.drawText(title.year.toString(), pad, h - pad, paint)
        }
        return bmp
    }

    /** Apps were installed, updated or removed: clear caches so offers are mapped again. */
    fun packagesChanged() {
        synchronized(installedCache) { installedCache.clear() }
        synchronized(results) { results.clear() }
    }

    fun trim(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) posters.evictAll()
    }

    private fun parseTitle(hit: JSONObject, country: String, key: String): ContentTitle? {
        val show = hit.optString("media_type") == "tv"
        val title = hit.optString(if (show) "name" else "title").ifBlank { return null }
        val id = hit.optLong("id").takeIf { it > 0 } ?: return null
        val poster = hit.optString("poster_path").takeIf { it.startsWith("/") }?.let { "$IMAGES/w342$it" }.orEmpty()
        val year = hit.optString(if (show) "first_air_date" else "release_date").take(4).toIntOrNull() ?: 0

        // Best offer per installed app; services without an app are listed by name. A title without providers
        // (or when they can't be loaded) still shows, with the search in an app.
        val best = LinkedHashMap<String, ContentOffer>()
        val elsewhere = LinkedHashSet<String>()
        val providers = runCatching {
            JSONObject(fetch("$API/${if (show) "tv" else "movie"}/$id/watch/providers", key).decodeToString())
                .getJSONObject("results").optJSONObject(country)
        }.getOrNull()
        if (providers != null) {
            for ((field, kind) in OFFER_FIELDS) {
                val list = providers.optJSONArray(field) ?: continue
                for (i in 0 until list.length()) {
                    val name = list.getJSONObject(i).optString("provider_name").trim()
                    val app = appFor(name)
                    if (app == null || !installed(app)) {
                        if (kind <= OfferKind.ADS && name.isNotBlank()) elsewhere += name
                        continue
                    }
                    val current = best[app]
                    if (current == null || kind < current.kind) best[app] = ContentOffer(app, serviceName(app, name), kind, "")
                }
            }
        }
        return ContentTitle(
            id = "${if (show) "tv" else "movie"}:$id",
            title = title,
            year = year,
            show = show,
            posterUrl = poster,
            description = hit.optString("overview").takeIf { it != "null" }.orEmpty(),
            offers = best.values.sortedBy { it.kind },
            elsewhere = elsewhere.take(4),
        )
    }

    private val installedCache = HashMap<String, Boolean>()
    private fun installed(pkg: String): Boolean = synchronized(installedCache) {
        installedCache.getOrPut(pkg) {
            try { context.packageManager.getPackageInfo(pkg, 0); true } catch (_: PackageManager.NameNotFoundException) { false }
        }
    }

    /** The app's own name for merged services (e.g. all Amazon channels open in Prime Video). */
    private fun serviceName(app: String, fallback: String): String = APP_NAMES[app] ?: fallback

    /** GET [url]; with [key], authorized for TMDB's API (Bearer for a read access token, api_key for a v3 key). */
    private fun fetch(url: String, key: String?): ByteArray {
        val full = if (key != null && V3_KEY.matches(key)) "$url${if ('?' in url) '&' else '?'}api_key=$key" else url
        val c = (URL(full).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("User-Agent", "AxonLauncher/${BuildConfig.VERSION_NAME} (+https://github.com/axon05/axon-launcher)")
            if (key != null && !V3_KEY.matches(key)) setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (c.responseCode == 401) throw KeyRejected()
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Developer tools: behave as if the catalogue can't be reached. */
        @Volatile var simulateOffline = false
        /** Developer tools: answer every search with [TEST_TITLES] instead of asking TMDB. */
        @Volatile var testTitles = false

        /** Poster "URL" of a test title: this prefix and its index in [TEST_TITLES], drawn on the TV. */
        const val TEST_POSTER = "test-poster:"

        /**
         * Public domain films (in the EU and the US) for screenshots and tests, so no real catalogue data, poster
         * or service shows up. No offers: they aren't tied to any app.
         */
        val TEST_TITLES: List<ContentTitle> = listOf(
            Triple("Nosferatu", 1922, "An estate agent travels to the castle of Count Orlok and brings the plague home."),
            Triple("The Cabinet of Dr. Caligari", 1920, "A fairground hypnotist and his sleepwalker, told in painted, crooked streets."),
            Triple("A Trip to the Moon", 1902, "Astronomers fire a capsule at the Moon and meet its inhabitants."),
            Triple("Battleship Potemkin", 1925, "Sailors rise up against their officers, and the city of Odessa joins them."),
            Triple("Les Vampires", 1915, "A reporter hunts a gang of thieves through Paris in ten episodes."),
            Triple("The Great Train Robbery", 1903, "Bandits hold up a train and a posse rides after them."),
            Triple("The Student of Prague", 1913, "A poor student sells his mirror image and it starts a life of its own."),
            Triple("Frankenstein", 1910, "A young scientist creates a creature and has to face it."),
            Triple("Alice in Wonderland", 1903, "Alice follows the White Rabbit down the hole."),
            Triple("Intolerance", 1916, "Four stories from four eras about how people turn against each other."),
        ).mapIndexed { i, (title, year, description) ->
            ContentTitle(
                id = "test:$i", title = title, year = year, show = title == "Les Vampires",
                posterUrl = "$TEST_POSTER$i", description = description, offers = emptyList(), elsewhere = emptyList(),
            )
        }

        /** Test results for [query]: titles that contain it first, then the rest, so the row is always full. */
        internal fun testTitles(query: String): List<ContentTitle> {
            val q = query.trim()
            return TEST_TITLES.sortedByDescending { q.isNotEmpty() && it.title.contains(q, ignoreCase = true) }
        }

        /** Top and bottom colour (ARGB) of a test poster's gradient. */
        internal fun testPosterColors(index: Int): Pair<Int, Int> {
            val pairs = listOf(
                0xFF3B4A6B to 0xFF121826, 0xFF6B3B4A to 0xFF26121A, 0xFF2F5E55 to 0xFF0F2420, 0xFF6B5A2F to 0xFF261F0F,
                0xFF4A3B6B to 0xFF181226,
            )
            val (top, bottom) = pairs[Math.floorMod(index, pairs.size)]
            return top.toInt() to bottom.toInt()
        }

        private const val API = "https://api.themoviedb.org/3"
        private const val IMAGES = "https://image.tmdb.org/t/p"
        private const val KEY_PREFS = "tmdb"
        private const val KEY = "key"
        private val V3_KEY = Regex("^[0-9a-f]{32}$")
        private const val MAX_TITLES = 16
        private const val POSTER_PX = 200
        private const val POSTER_CACHE_BYTES = 6 * 1024 * 1024

        /** TMDB's offer lists, best kind first. */
        private val OFFER_FIELDS = listOf(
            "free" to OfferKind.FREE, "flatrate" to OfferKind.FLATRATE, "ads" to OfferKind.ADS,
            "rent" to OfferKind.RENT, "buy" to OfferKind.BUY,
        )

        private val APP_NAMES = mapOf(
            "com.netflix.ninja" to "Netflix",
            "com.amazon.amazonvideo.livingroom" to "Prime Video",
            "com.disney.disneyplus" to "Disney+",
            "com.apple.atve.androidtv.appletv" to "Apple TV",
            "com.google.android.youtube.tv" to "YouTube",
        )

        /** TMDB provider name -> Android TV app that plays it, or null if there's none. */
        internal fun appFor(provider: String): String? {
            val n = provider.trim().lowercase()
            return when {
                // Channels play inside the app that sells them.
                n.endsWith("amazon channel") || n.startsWith("amazon") -> "com.amazon.amazonvideo.livingroom"
                n.endsWith("apple tv channel") || n.startsWith("apple tv") -> "com.apple.atve.androidtv.appletv"
                n.startsWith("netflix") -> "com.netflix.ninja"
                n == "disney plus" -> "com.disney.disneyplus"
                n.startsWith("youtube") -> "com.google.android.youtube.tv"
                n == "zdf" -> "com.zdf.android.mediathek"
                n == "ard mediathek" -> "de.swr.avp.ard.tv"
                n == "arte" -> "tv.arte.plus7"
                n.startsWith("joyn") -> "de.prosiebensat1digital.seventv"
                n.startsWith("magentatv") || n.startsWith("magenta tv") -> "de.telekom.magentatv.tv"
                n == "hbo max" || n == "max" -> "com.wbd.stream"
                n == "rtl+" -> "de.cbc.vp2gen.rtlplus.tv"
                n == "plex" -> "com.plexapp.android"
                n == "wow" -> "de.sky.online"
                else -> null
            }
        }
    }
}
