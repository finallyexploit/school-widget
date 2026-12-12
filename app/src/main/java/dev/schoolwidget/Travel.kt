package dev.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

data class Weather(
    val tempC: Int,
    val precip: Int,
    val code: Int,
    val snowfallCm: Double,
    val snowDepthCm: Double,
    val isDay: Boolean,
    val at: Long
) {
    fun penaltyMinutes(): Int = when {
        precip >= 75 -> 12
        precip >= 45 -> 7
        precip >= 25 -> 3
        else -> 0
    }

    fun isSnowing(): Boolean =
        code in 71..77 || code in 85..86 || snowfallCm > 0.05

    fun isRaining(): Boolean =
        code in 51..67 || code in 80..82

    fun sceneRes(): Int = when {
        code in 95..99 -> R.drawable.wx_storm
        isSnowing() -> R.drawable.wx_snow
        isRaining() -> R.drawable.wx_rain
        snowDepthCm >= 1.0 -> R.drawable.wx_snow_ground
        code == 45 || code == 48 -> R.drawable.wx_fog
        code == 0 || code == 1 -> if (isDay) R.drawable.wx_clear_day else R.drawable.wx_clear_night
        code == 2 -> R.drawable.wx_partly
        else -> R.drawable.wx_cloudy
    }

    fun descriptionRes(): Int = when {
        code in 95..99 -> R.string.wx_storm
        isSnowing() -> R.string.wx_snow
        code in 80..82 -> R.string.wx_showers
        code in 51..67 -> R.string.wx_rain
        snowDepthCm >= 1.0 -> R.string.wx_snow_ground
        code == 45 || code == 48 -> R.string.wx_fog
        code == 0 || code == 1 -> R.string.wx_clear
        code == 2 -> R.string.wx_partly
        else -> R.string.wx_cloudy
    }

    fun icon(): String = when {
        code in 71..77 || code in 85..86 -> "\u2744"
        code in 95..99 -> "\u26C8"
        precip >= 45 -> "\u2614"
        code in 1..3 || code == 45 || code == 48 -> "\u2601"
        else -> "\u2600"
    }

    /** Короткая строка для виджета: «+2° · Ясно». */
    fun summary(context: Context): String {
        val degrees = if (tempC > 0) "+$tempC\u00B0" else "$tempC\u00B0"
        return degrees + " \u00B7 " + context.getString(descriptionRes())
    }

    fun hintRes(): Int? = when {
        code in 95..99 || isRaining() -> R.string.wx_umbrella
        isSnowing() -> R.string.wx_snow_hint
        tempC <= -15 -> R.string.wx_cold
        else -> null
    }

    fun toJson(): JSONObject = JSONObject()
        .put("t", tempC)
        .put("p", precip)
        .put("c", code)
        .put("sf", snowfallCm)
        .put("sd", snowDepthCm)
        .put("d", if (isDay) 1 else 0)
        .put("ts", at)

    companion object {
        fun fromJson(raw: String?): Weather? {
            if (raw.isNullOrBlank()) return null
            return try {
                val o = JSONObject(raw)
                Weather(
                    tempC = o.getInt("t"),
                    precip = o.getInt("p"),
                    code = o.getInt("c"),
                    snowfallCm = o.optDouble("sf", 0.0),
                    snowDepthCm = o.optDouble("sd", 0.0),
                    isDay = o.optInt("d", 1) == 1,
                    at = o.getLong("ts")
                )
            } catch (t: Throwable) {
                null
            }
        }
    }
}

object WeatherStore {
    fun get(context: Context): Weather? =
        Weather.fromJson(Prefs.sp(context).getString(Prefs.WEATHER_JSON, null))

    fun isStale(context: Context): Boolean {
        val at = Prefs.sp(context).getLong(Prefs.WEATHER_TS, 0L)
        return System.currentTimeMillis() - at > 30 * 60 * 1000L
    }
}

object Travel {
    private const val UA = "SchoolWidget/1.0 (personal school widget; Android)"

    fun haversineKm(a: GeoPoint, b: GeoPoint): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val la1 = Math.toRadians(a.lat)
        val la2 = Math.toRadians(b.lat)
        val h = sin(dLat / 2).pow(2) + cos(la1) * cos(la2) * sin(dLon / 2).pow(2)
        return 2 * r * asin(min(1.0, sqrt(h)))
    }

    fun estimate(mode: String, km: Double): Int {
        val speed = when (mode) {
            "bike" -> 14.0
            "car" -> 26.0
            "transit" -> 18.0
            else -> 4.7
        }
        var minutes = km * 1.35 / speed * 60.0
        if (mode == "transit") minutes += 7
        if (mode == "car") minutes += 4
        val rounded = ((minutes.toInt() + 4) / 5) * 5
        return rounded.coerceIn(5, 180)
    }

    /** Реальный маршрут с публичного OSRM (пешком/велик/машина); null — если сервер недоступен. */
    fun routeMinutes(from: GeoPoint, to: GeoPoint, mode: String): Int? {
        val profile = when (mode) {
            "bike" -> "bike"
            "car" -> "car"
            else -> "foot"
        }
        val url = "https://routing.openstreetmap.de/routed-$profile/route/v1/$profile/" +
            "${from.lon},${from.lat};${to.lon},${to.lat}?overview=false"
        val body = httpGet(url) ?: return null
        val routes = JSONObject(body).optJSONArray("routes") ?: return null
        if (routes.length() == 0) return null
        val seconds = routes.getJSONObject(0).optDouble("duration", 0.0)
        if (seconds <= 0.0) return null
        return Math.ceil(seconds / 60.0).toInt().coerceIn(1, 240)
    }

    fun geocode(query: String): GeoPoint? {
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&accept-language=uk&q=" +
            URLEncoder.encode(query, "UTF-8")
        val body = httpGet(url) ?: return null
        val arr = JSONArray(body)
        if (arr.length() == 0) return null
        val first = arr.getJSONObject(0)
        val lat = first.optString("lat").toDoubleOrNull() ?: return null
        val lon = first.optString("lon").toDoubleOrNull() ?: return null
        return GeoPoint(lat, lon)
    }

    fun fetchWeather(context: Context): Weather? {
        val prefs = Prefs.sp(context)
        val lat = prefs.getString(Prefs.HOME_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(Prefs.HOME_LON, null)?.toDoubleOrNull() ?: return null
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code,precipitation,snowfall,is_day" +
            "&hourly=precipitation_probability,snow_depth&forecast_days=2&timezone=auto"
        val body = httpGet(url) ?: return null
        val root = JSONObject(body)
        val current = root.getJSONObject("current")
        val temp = Math.round(current.optDouble("temperature_2m", 0.0)).toInt()
        val code = current.optInt("weather_code", 0)
        val snowfall = current.optDouble("snowfall", 0.0)
        val isDay = current.optInt("is_day", 1) == 1

        var precip = 0
        var snowDepth = 0.0
        val hourly = root.optJSONObject("hourly")
        if (hourly != null) {
            val times = hourly.optJSONArray("time")
            val probs = hourly.optJSONArray("precipitation_probability")
            val depths = hourly.optJSONArray("snow_depth")
            if (times != null) {
                val nowIso = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:00"))
                var start = 0
                for (i in 0 until times.length()) {
                    start = i
                    if (times.optString(i) >= nowIso) break
                }
                if (probs != null) {
                    for (i in start until min(start + 3, probs.length())) {
                        precip = max(precip, probs.optInt(i, 0))
                    }
                }
                if (depths != null) {
                    for (i in start until min(start + 6, depths.length())) {
                        snowDepth = max(snowDepth, depths.optDouble(i, 0.0))
                    }
                }
            }
        }

        val weather = Weather(
            tempC = temp,
            precip = precip,
            code = code,
            snowfallCm = snowfall,
            snowDepthCm = snowDepth * 100.0,
            isDay = isDay,
            at = System.currentTimeMillis()
        )
        prefs.edit()
            .putString(Prefs.WEATHER_JSON, weather.toJson().toString())
            .putLong(Prefs.WEATHER_TS, weather.at)
            .apply()
        return weather
    }

    fun storedHome(context: Context): GeoPoint? = storedPoint(context, Prefs.HOME_LAT, Prefs.HOME_LON)

    fun storedSchool(context: Context): GeoPoint? = storedPoint(context, Prefs.SCHOOL_LAT, Prefs.SCHOOL_LON)

    private fun storedPoint(context: Context, latKey: String, lonKey: String): GeoPoint? {
        val prefs = Prefs.sp(context)
        val lat = prefs.getString(latKey, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(lonKey, null)?.toDoubleOrNull() ?: return null
        return GeoPoint(lat, lon)
    }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) {
                null
            } else {
                conn.inputStream.bufferedReader().use { it.readText() }
            }
        } catch (t: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

object Background {
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "school-widget-net").apply { isDaemon = true }
    }

    fun refreshIfStale(context: Context, force: Boolean = false) {
        val app = context.applicationContext
        if (Prefs.sp(app).getString(Prefs.HOME_LAT, null) == null) return
        if (!force && !WeatherStore.isStale(app)) return
        executor.execute {
            try {
                Travel.fetchWeather(app)
                Alarms.rescheduleDeparture(app)
                WidgetUi.refreshAll(app)
            } catch (_: Throwable) {
            }
        }
    }

    fun recomputeRoute(context: Context): Int? {
        val home = Travel.storedHome(context) ?: return null
        val school = Travel.storedSchool(context) ?: return null
        val mode = Prefs.transport(context)
        val minutes = Travel.routeMinutes(home, school, mode)
            ?: Travel.estimate(mode, Travel.haversineKm(home, school))
        Prefs.sp(context).edit().putInt(Prefs.TRAVEL_MINUTES, minutes).apply()
        return minutes
    }
}
