package app.axon.launcher

import org.json.JSONObject

/** Home row order: by last use, or a custom list ("classic"). */
enum class HomeMode {
    RECENT,
    CLASSIC,
}

/** Sort mode for the all apps grid. */
enum class AllAppsSort {
    RECENT,
    NAME,
}

/** Ordering rules for the home row and the all apps grid. No Android types, so it's unit tested. */
object AppOrder {
    const val MAX_HOME_TILES = 12

    /**
     * Popular streaming and media apps (Android TV packages). Without any usage history these come first,
     * so a fresh install starts with apps people know.
     */
    val POPULAR = listOf(
        "com.google.android.youtube.tv",          // YouTube
        "com.netflix.ninja",                      // Netflix
        "com.disney.disneyplus",                  // Disney+
        "com.amazon.amazonvideo.livingroom",      // Prime Video
        "com.apple.atve.androidtv.appletv",       // Apple TV
        "com.spotify.tv.android",                 // Spotify
        "com.wbd.stream",                         // Max
        "com.hulu.livingroomplus",                // Hulu
        "com.cbs.ott",                            // Paramount+
        "com.peacocktv.peacockandroid",           // Peacock
        "com.crunchyroll.crunchyroid",            // Crunchyroll
        "com.dazn",                               // DAZN
        "tv.twitch.android.app",                  // Twitch
        "com.plexapp.android",                    // Plex
        "com.google.android.youtube.tvmusic",     // YouTube Music
        "com.google.android.youtube.tvkids",      // YouTube Kids
        "org.videolan.vlc",                       // VLC
    )

    private fun popularity(appId: String): Int = POPULAR.indexOf(appId).let { if (it < 0) POPULAR.size else it }

    /** Most recently used first; unused apps follow, popular ones first, then by name. */
    fun sortRecent(entries: List<CatalogEntry>, lastUsed: Map<String, Long>): List<CatalogEntry> =
        entries.sortedWith(
            compareByDescending<CatalogEntry> { lastUsed[it.appId] ?: 0L }
                .thenBy { popularity(it.appId) }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )

    /** Alphabetical by display name, ignoring case. */
    fun sortByName(entries: List<CatalogEntry>): List<CatalogEntry> =
        entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /**
     * Never shown in the home row or the all apps grid: Google Play and TV settings have their own buttons,
     * and Google Play Movies isn't wanted.
     */
    val HIDDEN = setOf(
        "com.android.vending",          // Google Play (has its own button)
        "com.google.android.videos",    // Google Play Movies
        "com.android.tv.settings",      // TV settings (has its own button)
    )

    private fun visible(entries: List<CatalogEntry>) = entries.filter { it.appId !in HIDDEN }

    /** The first [maxTiles] entries for the home row, most recently used first. */
    fun homeEntries(
        entries: List<CatalogEntry>,
        lastUsed: Map<String, Long>,
        maxTiles: Int = MAX_HOME_TILES,
    ): List<CatalogEntry> = sortRecent(visible(entries), lastUsed).take(maxTiles)

    /** Classic home row: the [pinned] apps in that order, skipping removed or hidden ones. */
    fun classicEntries(entries: List<CatalogEntry>, pinned: List<String>): List<CatalogEntry> {
        val byId = visible(entries).associateBy { it.appId }
        return pinned.mapNotNull { byId[it] }
    }

    /** Appends [appId] to [pinned] unless it's already there. */
    fun pin(pinned: List<String>, appId: String): List<String> = if (appId in pinned) pinned else pinned + appId

    fun unpin(pinned: List<String>, appId: String): List<String> = pinned - appId

    /** Moves [appId] by [delta] positions within [pinned], clamped at both ends. */
    fun move(pinned: List<String>, appId: String, delta: Int): List<String> {
        val from = pinned.indexOf(appId)
        if (from < 0) return pinned
        val to = (from + delta).coerceIn(0, pinned.lastIndex)
        if (to == from) return pinned
        return pinned.toMutableList().apply { removeAt(from); add(to, appId) }
    }

    /** [entries] without the hidden apps. HDMI inputs can't be hidden. */
    fun withoutHidden(entries: List<CatalogEntry>, hidden: Collection<String>): List<CatalogEntry> =
        if (hidden.isEmpty()) entries else entries.filter { it.kind != CatalogEntry.KIND_APP || it.appId !in hidden }

    /** Only the hidden apps of [entries], in the same order. */
    fun onlyHidden(entries: List<CatalogEntry>, hidden: Collection<String>): List<CatalogEntry> =
        if (hidden.isEmpty()) emptyList() else entries.filter { it.kind == CatalogEntry.KIND_APP && it.appId in hidden }

    /** Hides or shows [appId] again. */
    fun toggleHidden(hidden: List<String>, appId: String): List<String> =
        if (appId in hidden) hidden - appId else hidden + appId

    fun parseIds(json: String?): List<String> = try {
        if (json.isNullOrBlank()) emptyList()
        else org.json.JSONArray(json).let { a -> (0 until a.length()).map { a.getString(it) }.filter { it.isNotBlank() }.distinct() }
    } catch (_: Exception) { emptyList() }

    fun idsToJson(ids: List<String>): String = org.json.JSONArray(ids).toString()

    fun sortAllApps(
        entries: List<CatalogEntry>,
        lastUsed: Map<String, Long>,
        sort: AllAppsSort,
    ): List<CatalogEntry> = when (sort) {
        AllAppsSort.RECENT -> sortRecent(visible(entries), lastUsed)
        AllAppsSort.NAME -> sortByName(visible(entries))
    }

    /** Records a launch (or "move to front") so [appId] is always the newest entry, even if the clock didn't advance. */
    fun recordLaunch(lastUsed: Map<String, Long>, appId: String, nowMs: Long): Map<String, Long> {
        val next = LinkedHashMap(lastUsed)
        val floor = (lastUsed.values.maxOrNull() ?: 0L) + 1L
        next[appId] = maxOf(nowMs, floor)
        return next
    }

    fun parseTimestamps(json: String?): Map<String, Long> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val out = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optLong(key, 0L)
                if (value > 0L) out[key] = value
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun toJson(timestamps: Map<String, Long>): String {
        val obj = JSONObject()
        timestamps.forEach { (id, ts) ->
            if (ts > 0L) obj.put(id, ts)
        }
        return obj.toString()
    }
}
