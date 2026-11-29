package app.axon.launcher

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** What the top bar shows: rounded temperature in the TV's unit and the kind of weather. */
data class WeatherNow(val degrees: Int, val kind: WeatherKind, val day: Boolean, val fahrenheit: Boolean = false) {
    /** "21°C" or "70°F", depending on the TV's region. */
    val label: String get() = "$degrees${if (fahrenheit) "°F" else "°C"}"
}

enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, THUNDER }

/** WMO weather codes (as Open-Meteo returns them) and units. No Android types, so it's unit tested. */
object WeatherCodes {
    fun kind(code: Int): WeatherKind = when (code) {
        0, 1 -> WeatherKind.CLEAR
        2 -> WeatherKind.PARTLY_CLOUDY
        3 -> WeatherKind.CLOUDY
        45, 48 -> WeatherKind.FOG
        in 51..57 -> WeatherKind.DRIZZLE
        in 61..67, in 80..82 -> WeatherKind.RAIN
        in 71..77, 85, 86 -> WeatherKind.SNOW
        in 95..99 -> WeatherKind.THUNDER
        else -> WeatherKind.CLOUDY
    }

    /** Countries that use Fahrenheit. */
    private val FAHRENHEIT = setOf("US", "LR", "MM", "BS", "KY", "PW", "FM", "MH")

    fun usesFahrenheit(country: String): Boolean = country.uppercase(Locale.ROOT) in FAHRENHEIT

    fun degrees(celsius: Double, fahrenheit: Boolean): Int =
        Math.round(if (fahrenheit) celsius * 9 / 5 + 32 else celsius).toInt()
}

/**
 * Current weather for the location of the TV's internet connection. The location comes only from the public IP
 * address (ipwho.is); no GPS and no location permission. Weather from Open-Meteo. Both are free and need no key.
 * All calls block, so run them off the main thread.
 */
class Weather(context: Context) {
    private val prefs = context.getSharedPreferences(Axon.PREFS, Context.MODE_PRIVATE)
    @Volatile private var last: WeatherNow? = null
    @Volatile private var lastAt = 0L

    /** The current weather, at most [maxAgeMs] old; null when offline or a lookup failed. */
    fun current(maxAgeMs: Long = REFRESH_MS): WeatherNow? {
        val now = System.currentTimeMillis()
        last?.let { if (now - lastAt < maxAgeMs) return it }
        return try {
            val (lat, lon) = location(now)
            val json = JSONObject(get("$FORECAST?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day").decodeToString())
            val current = json.getJSONObject("current")
            // The TV's region (system setting), not the launcher's own language, decides the unit.
            val region = android.content.res.Resources.getSystem().configuration.locales[0].country
            val fahrenheit = WeatherCodes.usesFahrenheit(region)
            WeatherNow(
                degrees = WeatherCodes.degrees(current.getDouble("temperature_2m"), fahrenheit),
                kind = WeatherCodes.kind(current.getInt("weather_code")),
                day = current.optInt("is_day", 1) == 1,
                fahrenheit = fahrenheit,
            ).also { last = it; lastAt = now }
        } catch (e: Exception) {
            Log.w(Axon.TAG, "Weather: lookup failed (${e.message})")
            null
        }
    }

    /** Forgets the location and the weather, e.g. after the network changed. */
    fun forget() {
        last = null
        prefs.edit().remove(LOC_AT).apply()
    }

    /** Latitude and longitude of the public IP address, cached for [LOCATION_MS]. */
    private fun location(now: Long): Pair<String, String> {
        val lat = prefs.getString(LOC_LAT, null)
        val lon = prefs.getString(LOC_LON, null)
        if (lat != null && lon != null && now - prefs.getLong(LOC_AT, 0L) < LOCATION_MS) return lat to lon
        val json = JSONObject(get(GEO_IP).decodeToString())
        if (!json.optBoolean("success", false)) error("no location for this IP")
        val newLat = "%.3f".format(Locale.ROOT, json.getDouble("latitude"))
        val newLon = "%.3f".format(Locale.ROOT, json.getDouble("longitude"))
        prefs.edit().putString(LOC_LAT, newLat).putString(LOC_LON, newLon).putLong(LOC_AT, now).apply()
        if (DEBUG) Log.i(Axon.TAG, "Weather: location from IP: ${json.optString("city")}")
        return newLat to newLon
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 6000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "AxonLauncher/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Logs the city found from the IP (developer debug). */
        @Volatile var DEBUG = false
        const val REFRESH_MS = 30 * 60 * 1000L
        private const val LOCATION_MS = 6 * 60 * 60 * 1000L
        private const val GEO_IP = "https://ipwho.is/?fields=success,latitude,longitude,city"
        private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
        private const val LOC_LAT = "weatherLat"
        private const val LOC_LON = "weatherLon"
        private const val LOC_AT = "weatherLocationAt"
    }
}
