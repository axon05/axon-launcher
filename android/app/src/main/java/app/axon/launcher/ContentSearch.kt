package app.axon.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONArray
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
    /** Poster URL on JustWatch's image server, or "". */
    val posterUrl: String,
    val description: String,
    /** Installed apps that have it, best offer first. */
    val offers: List<ContentOffer>,
    /** Services that have it but aren't installed on the TV (names only). */
    val elsewhere: List<String>,
)

/**
 * Movie and show search across streaming services, using JustWatch's catalogue for the TV's region. Offers are
 * mapped to the apps installed on this TV. All calls block, so run them off the main thread.
 */
class ContentSearch(private val context: Context) {
    private val results = object : LinkedHashMap<String, List<ContentTitle>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ContentTitle>>?) = size > 20
    }
    private val posters = object : LruCache<String, Bitmap>(POSTER_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /**
     * Titles for [query], most popular first, in the TV's region and the app's language. Falls back to English
     * and then to the US catalogue for unsupported regions or languages. Throws if the catalogue is unreachable.
     */
    fun search(query: String): List<ContentTitle> {
        val q = query.trim().take(100)
        if (q.isEmpty()) return emptyList()
        if (simulateOffline) throw java.io.IOException("Simulated offline (developer tools)")
        if (testTitles) return testTitles(q)
        val (country, language) = market()
        val key = "$country|$language|${q.lowercase()}"
        synchronized(results) { results[key]?.let { return it } }
        var failure: Exception? = null
        for ((c, l) in listOf(country to language, country to "en", "US" to "en").distinct()) {
            try {
                val out = request(q, c, l)
                synchronized(results) { results[key] = out }
                return out
            } catch (e: CatalogueError) {
                failure = e   // unsupported region or language, try the next
            }
        }
        throw failure ?: IllegalStateException("search failed")
    }

    private class CatalogueError(message: String) : Exception(message)

    private fun request(q: String, country: String, language: String): List<ContentTitle> {
        val body = JSONObject()
            .put("operationName", "Search")
            .put("variables", JSONObject()
                .put("country", country).put("language", language).put("first", MAX_TITLES)
                .put("filter", JSONObject().put("searchQuery", q).put("includeTitlesWithoutUrl", true)))
            .put("query", QUERY)
        val json = JSONObject(post(API, body.toString()))
        json.optJSONArray("errors")?.let { if (it.length() > 0) throw CatalogueError(it.getJSONObject(0).optString("message")) }
        val edges = json.getJSONObject("data").getJSONObject("popularTitles").getJSONArray("edges")
        val out = ArrayList<ContentTitle>(edges.length())
        for (i in 0 until edges.length()) parseTitle(edges.getJSONObject(i).getJSONObject("node"))?.let(out::add)
        return out
    }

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
        val bytes = runCatching { get(url) }.getOrNull() ?: return null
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

    private fun parseTitle(node: JSONObject): ContentTitle? {
        val content = node.optJSONObject("content") ?: return null
        val title = content.optString("title").ifBlank { return null }
        val poster = content.optString("posterUrl").takeIf { it.isNotBlank() && it != "null" }
            ?.let { IMAGES + it.replace("{profile}", "s332").replace("{format}", "webp") }.orEmpty()

        // Best offer per installed app; services without an app are listed by name.
        val best = LinkedHashMap<String, ContentOffer>()
        val elsewhere = LinkedHashSet<String>()
        val offers: JSONArray = node.optJSONArray("offers") ?: JSONArray()
        for (i in 0 until offers.length()) {
            val o = offers.getJSONObject(i)
            val kind = when (o.optString("monetizationType")) {
                "FREE" -> OfferKind.FREE
                "FLATRATE", "FLATRATE_AND_BUY" -> OfferKind.FLATRATE
                "ADS" -> OfferKind.ADS
                "RENT" -> OfferKind.RENT
                "BUY" -> OfferKind.BUY
                else -> continue
            }
            val pkg = o.optJSONObject("package") ?: continue
            val technical = pkg.optString("technicalName")
            val name = pkg.optString("clearName")
            val app = appFor(technical)
            if (app == null || !installed(app)) {
                if (kind <= OfferKind.ADS && name.isNotBlank()) elsewhere += name
                continue
            }
            val current = best[app]
            if (current == null || kind < current.kind) {
                best[app] = ContentOffer(app, serviceName(app, name), kind, o.optString("standardWebURL").takeIf { it.startsWith("https://") }.orEmpty())
            }
        }
        return ContentTitle(
            id = node.optString("id"),
            title = title,
            year = content.optInt("originalReleaseYear"),
            show = node.optString("objectType") == "SHOW",
            posterUrl = poster,
            description = content.optString("shortDescription").takeIf { it != "null" }.orEmpty(),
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

    /** The app's own name for merged services (e.g. all Amazon offers open in Prime Video). */
    private fun serviceName(app: String, fallback: String): String = APP_NAMES[app] ?: fallback

    private fun post(url: String, body: String): String = open(url).run {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        outputStream.use { it.write(body.toByteArray()) }
        read(this).decodeToString()
    }

    private fun get(url: String): ByteArray = read(open(url))

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6000
        readTimeout = 8000
        // Says openly who is asking, with a way to get in touch.
        setRequestProperty("User-Agent", "AxonLauncher/${BuildConfig.VERSION_NAME} (+https://github.com/axon05/axon-launcher)")
    }

    private fun read(c: HttpURLConnection): ByteArray = try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        c.inputStream.use { it.readBytes() }
    } finally {
        c.disconnect()
    }

    companion object {
        /** Developer tools: behave as if the catalogue can't be reached. */
        @Volatile var simulateOffline = false
        /** Developer tools: answer every search with [TEST_TITLES] instead of asking JustWatch. */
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

        private const val API = "https://apis.justwatch.com/graphql"
        private const val IMAGES = "https://images.justwatch.com"
        private const val MAX_TITLES = 16
        private const val POSTER_PX = 200
        private const val POSTER_CACHE_BYTES = 6 * 1024 * 1024

        private const val QUERY = "query Search(\$country: Country!, \$language: Language!, \$first: Int!, \$filter: TitleFilter) { " +
            "popularTitles(country: \$country, first: \$first, filter: \$filter) { edges { node { id objectType " +
            "content(country: \$country, language: \$language) { title originalReleaseYear posterUrl shortDescription } " +
            "offers(country: \$country, platform: WEB) { monetizationType standardWebURL package { technicalName clearName } } } } } }"

        private val APP_NAMES = mapOf(
            "com.netflix.ninja" to "Netflix",
            "com.amazon.amazonvideo.livingroom" to "Prime Video",
            "com.disney.disneyplus" to "Disney+",
            "com.apple.atve.androidtv.appletv" to "Apple TV",
            "com.google.android.youtube.tv" to "YouTube",
        )

        /** JustWatch service -> Android TV app that plays it, or null if there's none. */
        internal fun appFor(technical: String): String? = when {
            technical.startsWith("netflix") -> "com.netflix.ninja"
            technical == "amazondvdbr" -> null
            technical.startsWith("amazon") -> "com.amazon.amazonvideo.livingroom"
            technical == "disneyplus" -> "com.disney.disneyplus"
            technical == "itunes" || technical == "appletvplus" || technical.startsWith("appletv") -> "com.apple.atve.androidtv.appletv"
            technical.startsWith("youtube") -> "com.google.android.youtube.tv"
            technical == "zdf" || technical == "zdffast" -> "com.zdf.android.mediathek"
            technical.startsWith("ardmediathek") || technical == "ardfast" -> "de.swr.avp.ard.tv"
            technical == "arte" || technical == "artefast" -> "tv.arte.plus7"
            technical.startsWith("joyn") -> "de.prosiebensat1digital.seventv"
            technical == "entertaintv" || technical.startsWith("magentatv") -> "de.telekom.magentatv.tv"
            technical == "max" -> "com.wbd.stream"
            technical == "rtlplus" || technical == "rtlplusfast" -> "de.cbc.vp2gen.rtlplus.tv"
            technical == "plex" -> "com.plexapp.android"
            technical == "twitch" -> "tv.twitch.android.app"
            technical == "skyticket" -> "de.sky.online"
            technical == "dazn" -> "com.dazn"
            else -> null
        }
    }
}
