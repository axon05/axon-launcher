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
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) TV")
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
