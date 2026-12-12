package app.phygital

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.concurrent.thread
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// The weather behind discreet mode's disguise (2026-11-24, split out of Discreet.kt).
// Port of ios/…/Weather.swift: same table, same rules.
//
// Two sources, so the disguise matches the sky outside without giving anything away:
//  - Built in (offline): 71 big cities with their own time zone, coordinates and typical climate
//    (mean daily high per month, day-night range, how often it rains per month). Every city shows
//    its own local time, day or night, sunrise/sunset (from its latitude) and weather that fits
//    its season. Made up but steady (seeded by city + local date). A city that isn't in the table
//    gets a generic temperate climate on the phone's own clock.
//  - Live (optional, Profile → Live weather, on by default): real weather from Open-Meteo
//    (api.open-meteo.com, free, no account) for SAVED cities that are in the table. Only their
//    coordinates are sent, never a city name or anything typed in the search, so the unlock code
//    and the help city can't leak. Fetched when the weather screen shows (at most every 30 min per
//    city) or on pull to refresh, cached on the phone, used for 6 hours, then the built-in model
//    takes over again. No signal or an error: the built-in model, silently.
// Climate figures are rounded typical values from memory, not a dataset: plausible, not exact.

class City(val name: String, val aliases: List<String>, val tz: String, val lat: Double, val lon: Double,
           val highs: IntArray, val range: Int, val wet: String) {
    val zone: TimeZone get() = TimeZone.getTimeZone(tz)
    fun wetness(month: Int) = (wet[month].digitToIntOrNull() ?: 3) / 10.0

    companion object {
        fun key(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
            .lowercase(Locale.ROOT).filter { it.isLetter() || it == ' ' }.trim()
        /** A table city by name or other name ("NYC", "São Paulo"), or null. */
        fun find(name: String): City? { val k = key(name); return ALL.firstOrNull { key(it.name) == k || it.aliases.any { a -> key(a) == k } } }

        val ALL = listOf(
            // name, other names, time zone, lat, lon, mean daily high °C Jan…Dec, day–night range °C, rain-day tenths Jan…Dec
            City("New York", listOf("nyc", "new york city", "manhattan", "brooklyn"), "America/New_York", 40.71, -74.01, intArrayOf(4, 6, 10, 17, 22, 27, 29, 29, 25, 18, 12, 7), 8, "333333333333"),
            City("Boston", listOf("cambridge", "somerville"), "America/New_York", 42.36, -71.06, intArrayOf(2, 4, 8, 14, 20, 25, 28, 27, 23, 17, 11, 5), 9, "333333333333"),
            City("Washington", listOf("washington dc", "dc"), "America/New_York", 38.91, -77.04, intArrayOf(7, 9, 14, 20, 25, 30, 32, 31, 27, 21, 14, 9), 9, "333333333333"),
            City("Philadelphia", listOf("philly"), "America/New_York", 39.95, -75.17, intArrayOf(5, 7, 12, 18, 24, 29, 31, 30, 26, 19, 13, 7), 9, "333333333333"),
            City("Atlanta", listOf(), "America/New_York", 33.75, -84.39, intArrayOf(12, 15, 19, 23, 27, 31, 32, 32, 29, 23, 18, 13), 10, "444333433333"),
            City("Miami", listOf(), "America/New_York", 25.76, -80.19, intArrayOf(24, 25, 26, 28, 30, 31, 32, 32, 31, 29, 27, 25), 7, "222335666532"),
            City("Chicago", listOf(), "America/Chicago", 41.88, -87.63, intArrayOf(0, 2, 8, 15, 21, 27, 29, 28, 24, 17, 9, 2), 8, "333444333333"),
            City("Houston", listOf(), "America/Chicago", 29.76, -95.37, intArrayOf(17, 19, 23, 26, 30, 33, 34, 35, 32, 28, 22, 18), 10, "333333333333"),
            City("Dallas", listOf(), "America/Chicago", 32.78, -96.8, intArrayOf(14, 16, 21, 25, 29, 33, 36, 36, 32, 26, 19, 14), 11, "333443323333"),
            City("Austin", listOf(), "America/Chicago", 30.27, -97.74, intArrayOf(17, 19, 23, 27, 30, 34, 36, 36, 33, 28, 22, 17), 11, "333433223333"),
            City("San Antonio", listOf(), "America/Chicago", 29.42, -98.49, intArrayOf(17, 20, 24, 28, 31, 34, 35, 36, 33, 28, 22, 18), 11, "333333223333"),
            City("New Orleans", listOf(), "America/Chicago", 29.95, -90.07, intArrayOf(17, 19, 22, 26, 29, 32, 33, 33, 31, 27, 22, 18), 9, "333334544233"),
            City("Nashville", listOf(), "America/Chicago", 36.16, -86.78, intArrayOf(8, 11, 16, 22, 26, 31, 32, 32, 28, 22, 15, 10), 10, "444443333333"),
            City("Minneapolis", listOf(), "America/Chicago", 44.98, -93.27, intArrayOf(-5, -2, 5, 14, 21, 26, 28, 27, 22, 14, 5, -3), 9, "222344433322"),
            City("Detroit", listOf(), "America/Detroit", 42.33, -83.05, intArrayOf(0, 2, 8, 15, 22, 27, 29, 28, 24, 17, 9, 3), 8, "444444333344"),
            City("Denver", listOf(), "America/Denver", 39.74, -104.99, intArrayOf(7, 8, 12, 16, 21, 28, 31, 30, 26, 19, 12, 7), 15, "222233332222"),
            City("Phoenix", listOf(), "America/Phoenix", 33.45, -112.07, intArrayOf(19, 21, 25, 29, 35, 40, 41, 40, 38, 31, 24, 19), 13, "111100211111"),
            City("Las Vegas", listOf("vegas"), "America/Los_Angeles", 36.17, -115.14, intArrayOf(14, 17, 21, 26, 31, 37, 40, 39, 34, 27, 19, 14), 13, "111100111111"),
            City("Los Angeles", listOf("la"), "America/Los_Angeles", 34.05, -118.24, intArrayOf(20, 20, 21, 22, 23, 25, 28, 29, 28, 26, 23, 20), 9, "222100000112"),
            City("San Diego", listOf(), "America/Los_Angeles", 32.72, -117.16, intArrayOf(19, 19, 19, 20, 21, 22, 24, 25, 25, 23, 21, 19), 7, "222100000112"),
            City("San Francisco", listOf("sf"), "America/Los_Angeles", 37.77, -122.42, intArrayOf(14, 16, 17, 18, 19, 21, 21, 22, 23, 21, 17, 14), 7, "554200000245"),
            City("Seattle", listOf(), "America/Los_Angeles", 47.61, -122.33, intArrayOf(8, 9, 12, 15, 18, 21, 25, 25, 21, 15, 10, 7), 6, "766543223677"),
            City("Portland", listOf(), "America/Los_Angeles", 45.52, -122.68, intArrayOf(8, 10, 13, 16, 20, 23, 28, 28, 24, 17, 11, 8), 8, "766543123677"),
            City("Honolulu", listOf(), "Pacific/Honolulu", 21.31, -157.86, intArrayOf(27, 27, 27, 28, 29, 30, 31, 31, 31, 30, 29, 27), 7, "333222223334"),
            City("Anchorage", listOf(), "America/Anchorage", 61.22, -149.9, intArrayOf(-6, -4, 0, 6, 13, 17, 18, 17, 12, 4, -3, -5), 7, "333223454443"),
            City("Toronto", listOf(), "America/Toronto", 43.65, -79.38, intArrayOf(-1, 0, 5, 12, 19, 24, 27, 26, 22, 14, 7, 1), 8, "444444333444"),
            City("Montreal", listOf("montréal"), "America/Toronto", 45.5, -73.57, intArrayOf(-5, -3, 3, 11, 19, 24, 26, 25, 20, 13, 5, -2), 9, "444444444444"),
            City("Vancouver", listOf(), "America/Vancouver", 49.28, -123.12, intArrayOf(7, 8, 10, 13, 17, 20, 22, 22, 19, 14, 9, 6), 6, "766543223677"),
            City("Mexico City", listOf("cdmx", "ciudad de mexico"), "America/Mexico_City", 19.43, -99.13, intArrayOf(22, 24, 26, 27, 27, 25, 24, 24, 23, 23, 23, 22), 13, "111237776311"),
            City("Bogota", listOf("bogotá"), "America/Bogota", 4.71, -74.07, intArrayOf(20, 20, 20, 19, 19, 19, 19, 19, 19, 19, 19, 19), 11, "455776556775"),
            City("Lima", listOf(), "America/Lima", -12.05, -77.04, intArrayOf(26, 27, 26, 24, 22, 20, 19, 19, 19, 20, 22, 24), 6, "000000000000"),
            City("Sao Paulo", listOf("são paulo"), "America/Sao_Paulo", -23.55, -46.63, intArrayOf(28, 29, 28, 26, 24, 23, 23, 24, 25, 26, 27, 28), 9, "766433224566"),
            City("Rio de Janeiro", listOf("rio"), "America/Sao_Paulo", -22.91, -43.17, intArrayOf(30, 31, 30, 28, 26, 25, 25, 26, 26, 27, 28, 29), 7, "544433323445"),
            City("Buenos Aires", listOf(), "America/Argentina/Buenos_Aires", -34.6, -58.38, intArrayOf(30, 29, 26, 23, 19, 16, 15, 17, 19, 22, 25, 28), 9, "333333333333"),
            City("London", listOf(), "Europe/London", 51.51, -0.13, intArrayOf(8, 9, 12, 15, 18, 21, 23, 23, 20, 16, 11, 8), 6, "555444444555"),
            City("Dublin", listOf(), "Europe/Dublin", 53.35, -6.26, intArrayOf(8, 9, 10, 13, 15, 18, 20, 19, 17, 14, 10, 8), 6, "666555555666"),
            City("Paris", listOf(), "Europe/Paris", 48.86, 2.35, intArrayOf(7, 9, 13, 16, 20, 23, 25, 25, 21, 16, 10, 7), 7, "444444333444"),
            City("Amsterdam", listOf(), "Europe/Amsterdam", 52.37, 4.9, intArrayOf(6, 7, 10, 14, 18, 20, 22, 22, 19, 15, 10, 7), 6, "555444445555"),
            City("Berlin", listOf(), "Europe/Berlin", 52.52, 13.4, intArrayOf(3, 5, 9, 15, 19, 22, 24, 24, 19, 14, 8, 4), 7, "444444444444"),
            City("Vienna", listOf("wien"), "Europe/Vienna", 48.21, 16.37, intArrayOf(3, 5, 10, 16, 21, 24, 26, 26, 21, 15, 8, 4), 8, "444444444444"),
            City("Prague", listOf("praha"), "Europe/Prague", 50.08, 14.44, intArrayOf(2, 4, 9, 14, 19, 22, 24, 24, 19, 13, 7, 3), 8, "444444444444"),
            City("Copenhagen", listOf(), "Europe/Copenhagen", 55.68, 12.57, intArrayOf(3, 3, 6, 11, 16, 19, 22, 21, 18, 13, 8, 5), 6, "555444455555"),
            City("Stockholm", listOf(), "Europe/Stockholm", 59.33, 18.07, intArrayOf(0, 0, 4, 10, 16, 20, 23, 21, 16, 10, 5, 2), 6, "444333444555"),
            City("Oslo", listOf(), "Europe/Oslo", 59.91, 10.75, intArrayOf(-1, 0, 4, 10, 16, 20, 22, 21, 16, 9, 4, 0), 6, "444333445555"),
            City("Madrid", listOf(), "Europe/Madrid", 40.42, -3.7, intArrayOf(10, 12, 16, 18, 22, 28, 32, 31, 26, 19, 13, 10), 11, "222322011232"),
            City("Barcelona", listOf(), "Europe/Madrid", 41.39, 2.17, intArrayOf(14, 15, 17, 19, 22, 26, 29, 29, 26, 22, 17, 14), 7, "222322123322"),
            City("Lisbon", listOf("lisboa"), "Europe/Lisbon", 38.72, -9.14, intArrayOf(15, 16, 19, 20, 23, 26, 28, 29, 27, 23, 18, 15), 7, "443321002344"),
            City("Rome", listOf("roma"), "Europe/Rome", 41.9, 12.5, intArrayOf(12, 14, 16, 19, 24, 28, 31, 31, 27, 22, 17, 13), 10, "333322112344"),
            City("Athens", listOf(), "Europe/Athens", 37.98, 23.73, intArrayOf(13, 14, 16, 20, 25, 30, 33, 33, 29, 24, 19, 15), 8, "443221001234"),
            City("Istanbul", listOf(), "Europe/Istanbul", 41.01, 28.98, intArrayOf(9, 9, 12, 16, 21, 26, 28, 29, 25, 20, 15, 11), 6, "554332223455"),
            City("Moscow", listOf(), "Europe/Moscow", 55.76, 37.62, intArrayOf(-4, -3, 3, 11, 19, 22, 24, 22, 16, 9, 1, -3), 7, "555444455555"),
            City("Cairo", listOf(), "Africa/Cairo", 30.04, 31.24, intArrayOf(19, 21, 24, 28, 32, 34, 35, 35, 33, 30, 25, 21), 11, "000000000000"),
            City("Lagos", listOf(), "Africa/Lagos", 6.52, 3.38, intArrayOf(32, 33, 33, 32, 31, 29, 28, 28, 29, 30, 31, 32), 7, "112456756432"),
            City("Nairobi", listOf(), "Africa/Nairobi", -1.29, 36.82, intArrayOf(26, 27, 26, 24, 23, 22, 21, 22, 24, 25, 23, 24), 12, "224763222354"),
            City("Johannesburg", listOf(), "Africa/Johannesburg", -26.2, 28.05, intArrayOf(26, 25, 24, 21, 19, 16, 17, 19, 23, 24, 25, 26), 12, "665321001356"),
            City("Cape Town", listOf(), "Africa/Johannesburg", -33.92, 18.42, intArrayOf(27, 27, 26, 23, 20, 18, 17, 18, 19, 22, 24, 26), 10, "112355553221"),
            City("Dubai", listOf(), "Asia/Dubai", 25.2, 55.27, intArrayOf(24, 25, 28, 33, 38, 40, 41, 41, 39, 35, 30, 26), 9, "110000000001"),
            City("Mumbai", listOf("bombay"), "Asia/Kolkata", 19.08, 72.88, intArrayOf(31, 31, 32, 33, 33, 32, 30, 29, 30, 33, 33, 32), 7, "000008998200"),
            City("Delhi", listOf("new delhi"), "Asia/Kolkata", 28.61, 77.21, intArrayOf(20, 23, 29, 36, 40, 39, 35, 34, 34, 33, 28, 22), 11, "111112664100"),
            City("Bangkok", listOf(), "Asia/Bangkok", 13.76, 100.5, intArrayOf(32, 33, 34, 35, 34, 33, 33, 32, 32, 32, 32, 31), 8, "011246667641"),
            City("Singapore", listOf(), "Asia/Singapore", 1.35, 103.82, intArrayOf(30, 31, 32, 32, 32, 31, 31, 31, 31, 31, 31, 30), 7, "556566666666"),
            City("Jakarta", listOf(), "Asia/Jakarta", -6.21, 106.85, intArrayOf(30, 30, 31, 32, 32, 32, 32, 32, 33, 33, 32, 31), 7, "887654434567"),
            City("Manila", listOf(), "Asia/Manila", 14.6, 120.98, intArrayOf(30, 31, 32, 34, 34, 33, 31, 31, 31, 31, 31, 30), 7, "111124777643"),
            City("Hong Kong", listOf(), "Asia/Hong_Kong", 22.32, 114.17, intArrayOf(19, 19, 22, 25, 29, 30, 31, 31, 30, 28, 24, 20), 5, "233456766322"),
            City("Shanghai", listOf(), "Asia/Shanghai", 31.23, 121.47, intArrayOf(8, 10, 14, 20, 25, 28, 32, 32, 28, 23, 17, 11), 7, "444455544334"),
            City("Beijing", listOf(), "Asia/Shanghai", 39.9, 116.41, intArrayOf(2, 6, 13, 21, 27, 31, 31, 30, 26, 19, 10, 3), 11, "111122542111"),
            City("Seoul", listOf(), "Asia/Seoul", 37.57, 126.98, intArrayOf(2, 5, 11, 18, 23, 27, 29, 30, 26, 20, 12, 4), 9, "222333653322"),
            City("Tokyo", listOf(), "Asia/Tokyo", 35.68, 139.69, intArrayOf(10, 10, 14, 19, 23, 26, 30, 31, 27, 22, 17, 12), 8, "223444544432"),
            City("Sydney", listOf(), "Australia/Sydney", -33.87, 151.21, intArrayOf(26, 26, 25, 23, 20, 18, 17, 19, 21, 23, 24, 25), 8, "444444333444"),
            City("Melbourne", listOf(), "Australia/Melbourne", -37.81, 144.96, intArrayOf(26, 26, 24, 21, 17, 15, 14, 15, 17, 20, 22, 24), 11, "333344444443"),
            City("Auckland", listOf(), "Pacific/Auckland", -36.85, 174.76, intArrayOf(24, 24, 23, 21, 18, 16, 15, 15, 17, 18, 20, 22), 7, "333455555443"),        )
    }
}

// ---------------------------------------------------------------- sun
object Sun {
    /** Sunrise and sunset (ms) for the day containing `day` (NOAA approximation, −0.833°). Polar
     *  day/night is clamped to a 2-hour or 22-hour day so the screen never shows nonsense. */
    fun times(lat: Double, lon: Double, day: Long, zone: TimeZone): Pair<Long, Long> {
        val cal = Calendar.getInstance(zone).apply { timeInMillis = day }
        val n = cal.get(Calendar.DAY_OF_YEAR).toDouble()
        val rad = Math.PI / 180
        val decl = -23.44 * cos(2 * Math.PI / 365 * (n + 10)) * rad
        val b = 2 * Math.PI * (n - 81) / 364
        val eot = 9.87 * sin(2 * b) - 7.53 * cos(b) - 1.5 * sin(b)            // minutes
        val cosW = ((sin(-0.833 * rad) - sin(lat * rad) * sin(decl)) / (cos(lat * rad) * cos(decl))).coerceIn(-0.966, 0.966)
        val w = acos(cosW) / rad / 15                                          // hours
        val noonUTC = 12 - lon / 15 - eot / 60
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val midnight = cal.timeInMillis
        val off = zone.getOffset(day) / 3_600_000.0
        return (midnight + ((noonUTC - w + off) * 3_600_000).toLong()) to (midnight + ((noonUTC + w + off) * 3_600_000).toLong())
    }
}

// ---------------------------------------------------------------- forecast
/** What the weather screen shows for one city, from either source. */
class Forecast {
    data class Hour(val label: String, val icon: String, val temp: Int, val rain: Int)
    data class Day(val label: String, val icon: String, val lo: Int, val hi: Int, val rain: Int)
    enum class Sky { CLEAR, CLOUDY, WET }
    var temp = 0; var hi = 0; var lo = 0; var feels = 0; var humidity = 0; var wind = 0; var gust = 0
    var condition = ""; var icon = ""; var summary = ""; var uv = ""; var sunrise = ""; var sunset = ""; var pressure = ""; var visibility = ""
    var hours: List<Hour> = emptyList(); var days: List<Day> = emptyList()
    var weekLo = 0; var weekHi = 1
    var night = false; var sky = Forecast.Sky.CLEAR
    var localTime: String? = null                       // set when the city's clock differs from the phone's
    var live = false
    val unit = "°"
    val windUnit get() = if (US) "mph" else "km/h"

    companion object {
        val US get() = Locale.getDefault().country in setOf("US", "LR", "MM")
        fun temp(c: Double) = (if (US) c * 9 / 5 + 32 else c).roundToInt()
        fun speed(kmh: Double) = (if (US) kmh / 1.609 else kmh).roundToInt()
        fun pressure(hPa: Double) = if (US) String.format(Locale.US, "%.2f inHg", hPa * 0.02953) else String.format(Locale.US, "%.0f hPa", hPa)
        fun visibility(km: Double) = if (US) "${(km * 0.621).roundToInt()} mi" else "${km.roundToInt()} km"

        /** WMO weather code → words, emoji, sky. Night swaps the sun for the moon. */
        fun describe(code: Int, night: Boolean): Triple<String, String, Forecast.Sky> = when (code) {
            0 -> if (night) Triple("Clear", "🌙", Forecast.Sky.CLEAR) else Triple("Sunny", "☀️", Forecast.Sky.CLEAR)
            1 -> if (night) Triple("Mostly Clear", "🌙", Forecast.Sky.CLEAR) else Triple("Mostly Sunny", "🌤️", Forecast.Sky.CLEAR)
            2 -> Triple("Partly Cloudy", if (night) "☁️" else "⛅", Forecast.Sky.CLEAR)
            3 -> Triple("Cloudy", "☁️", Forecast.Sky.CLOUDY)
            45, 48 -> Triple("Fog", "🌫️", Forecast.Sky.CLOUDY)
            51, 53, 55 -> Triple("Drizzle", "🌦️", Forecast.Sky.WET)
            56, 57, 66, 67 -> Triple("Freezing Rain", "🌨️", Forecast.Sky.WET)
            61 -> Triple("Light Rain", "🌦️", Forecast.Sky.WET)
            63 -> Triple("Rain", "🌧️", Forecast.Sky.WET)
            65 -> Triple("Heavy Rain", "🌧️", Forecast.Sky.WET)
            71, 77 -> Triple("Light Snow", "🌨️", Forecast.Sky.WET)
            73, 75 -> Triple("Snow", "❄️", Forecast.Sky.WET)
            80, 81, 82 -> Triple("Showers", "🌧️", Forecast.Sky.WET)
            85, 86 -> Triple("Snow Showers", "🌨️", Forecast.Sky.WET)
            95, 96, 99 -> Triple("Thunderstorms", "⛈️", Forecast.Sky.WET)
            else -> Triple("Cloudy", "☁️", Forecast.Sky.CLOUDY)
        }

        private val GENERIC_HI = intArrayOf(3, 4, 9, 15, 21, 26, 29, 28, 24, 17, 11, 6)
        private fun fmt(pattern: String?, zone: TimeZone): DateFormat =
            (if (pattern == null) DateFormat.getTimeInstance(DateFormat.SHORT) else SimpleDateFormat(pattern, Locale.getDefault())).apply { timeZone = zone }

        /** The built-in model for any city name: the table's climate and clock if it knows the
         *  city, a generic temperate climate on the phone's clock if not. */
        fun offline(name: String, now: Long = System.currentTimeMillis()): Forecast {
            val city = City.find(name)
            val zone = city?.zone ?: TimeZone.getDefault()
            val lat = city?.lat ?: 42.0; val lon = city?.lon ?: (zone.getOffset(now) / 240_000.0)
            fun calAt(t: Long) = Calendar.getInstance(zone).apply { timeInMillis = t }
            fun dayAt(off: Int) = calAt(now).apply { add(Calendar.DAY_OF_YEAR, off) }
            fun seed(off: Int): Long {
                val d = dayAt(off)
                var h = -3750763034362895579L                      // FNV-1a over city + local date
                for (b in "${name.lowercase()}|${d.get(Calendar.YEAR)}-${d.get(Calendar.MONTH) + 1}-${d.get(Calendar.DAY_OF_MONTH)}".toByteArray())
                    h = (h xor (b.toLong() and 0xff)) * 1099511628211L
                return h
            }
            fun rnd(s: Long, k: Long) = (((s + k * -7046029254386353131L) ushr 11) % 1000).toDouble() / 1000
            fun month(off: Int) = dayAt(off).get(Calendar.MONTH)
            // a day: high, low and a WMO code drawn from the month's climate
            fun day(off: Int): Triple<Double, Double, Int> {
                val s = seed(off); val m = month(off)
                val hiC = (city?.highs?.get(m) ?: GENERIC_HI[m]) + (rnd(s, 1) - 0.5) * 6
                val loC = hiC - (city?.range ?: 8) - (rnd(s, 2) - 0.5) * 4
                val wet = city?.wetness(m) ?: 0.35
                val r = rnd(s, 3)
                val code = when {
                    r < wet * 0.85 -> if (hiC < 2) (if (r < wet * 0.3) 73 else 71) else if (r < wet * 0.25) 63 else if (r < wet * 0.5) 80 else 61
                    r < wet * 0.85 + 0.2 -> 3
                    r < wet * 0.85 + 0.45 -> 2
                    else -> if (r > 0.9) 0 else 1
                }
                return Triple(hiC, loC, code)
            }
            fun rain(code: Int, s: Long, k: Long): Int {
                val sky = describe(code, false).third
                val base = if (sky == Forecast.Sky.WET) 45.0 else if (code == 3) 10.0 else 0.0
                val spread = if (sky == Forecast.Sky.WET) 45.0 else if (code == 3) 20.0 else 0.0
                return ((base + rnd(s, k) * spread) / 10).toInt().coerceIn(0, 10) * 10
            }
            // daily curve: coldest around 5 am, warmest around 3 pm (city time)
            fun at(hour: Double, hiC: Double, loC: Double) = loC + (hiC - loC) * (cos((hour - 15) / 24 * 2 * Math.PI) + 1) / 2

            val f = Forecast()
            val (hiC, loC, code) = day(0)
            val c0 = calAt(now)
            val nowC = at(c0.get(Calendar.HOUR_OF_DAY) + c0.get(Calendar.MINUTE) / 60.0, hiC, loC)
            val (rise, set) = Sun.times(lat, lon, now, zone)
            f.night = now < rise || now >= set
            describe(code, f.night).let { f.condition = it.first; f.icon = it.second; f.sky = it.third }
            f.temp = temp(nowC); f.hi = temp(hiC); f.lo = temp(loC)
            val s0 = seed(0)
            f.feels = temp(nowC - 1 - rnd(s0, 4) * 2)
            f.humidity = min(45 + (rnd(s0, 5) * 40).toInt() + (if (f.sky == Forecast.Sky.WET) 10 else 0), 98)
            val windK = 5 + rnd(s0, 6) * 24
            f.wind = speed(windK); f.gust = speed(windK * 1.5)
            f.pressure = pressure(1004 + rnd(s0, 7) * 22 - (if (f.sky == Forecast.Sky.WET) 8 else 0))
            f.visibility = visibility(if (f.sky == Forecast.Sky.WET) 6 + rnd(s0, 8) * 8 else if (code == 3) 14.0 else 16.0)
            val tf = fmt(null, zone)
            f.sunrise = tf.format(Date(rise)); f.sunset = tf.format(Date(set))
            val sunUV = max(0.0, 10 * cos((lat - (if (month(0) in 3..8) 20 else -20)) * Math.PI / 180))
            f.uv = if (f.night) "0" else "${(sunUV * (if (f.sky == Forecast.Sky.CLEAR) 1.0 else 0.4)).roundToInt()}"
            val hf = fmt("ha", zone)
            f.hours = (0 until 12).map { i ->
                val t = now + i * 3_600_000L
                val (r2, s2) = Sun.times(lat, lon, t, zone)
                Hour(if (i == 0) "Now" else hf.format(Date(t)), describe(code, t < r2 || t >= s2).second,
                    if (i == 0) f.temp else temp(at(calAt(t).get(Calendar.HOUR_OF_DAY).toDouble(), hiC, loC)), rain(code, s0, 20L + i))
            }
            val df = fmt("EEE", zone)
            f.days = (0 until 10).map { i ->
                val (h2, l2, c2) = day(i)
                Day(if (i == 0) "Today" else df.format(dayAt(i).time), describe(c2, false).second, temp(l2), temp(h2), rain(c2, seed(i), 11))
            }
            f.finish(zone, now)
            return f
        }

        /** Open-Meteo (unixtime, °C, km/h) → a forecast, or null if it doesn't cover now. */
        fun live(json: String, city: City, now: Long = System.currentTimeMillis()): Forecast? = runCatching {
            val j = JSONObject(json); val cur = j.getJSONObject("current"); val hr = j.getJSONObject("hourly"); val dy = j.getJSONObject("daily")
            fun arr(o: JSONObject, k: String): DoubleArray { val a: JSONArray = o.optJSONArray(k) ?: JSONArray(); return DoubleArray(a.length()) { a.optDouble(it, 0.0) } }
            val t = now / 1000.0
            val ht = arr(hr, "time"); val dt = arr(dy, "time")
            val i0 = ht.indexOfLast { it <= t }; val d0 = dt.indexOfLast { it <= t }
            if (i0 < 0 || i0 + 12 > ht.size || d0 < 0) return null
            val zone = city.zone
            val hT = arr(hr, "temperature_2m"); val hP = arr(hr, "precipitation_probability"); val hC = arr(hr, "weather_code")
            val hD = arr(hr, "is_day"); val hV = arr(hr, "visibility")
            val dC = arr(dy, "weather_code"); val dHi = arr(dy, "temperature_2m_max"); val dLo = arr(dy, "temperature_2m_min")
            val dP = arr(dy, "precipitation_probability_max"); val dRise = arr(dy, "sunrise"); val dSet = arr(dy, "sunset"); val dUV = arr(dy, "uv_index_max")
            if (hT.size != ht.size || dHi.size != dt.size || dSet.size != dt.size) return null
            val f = Forecast(); f.live = true
            f.night = cur.optDouble("is_day", 1.0) < 0.5
            describe(cur.optInt("weather_code", 3), f.night).let { f.condition = it.first; f.icon = it.second; f.sky = it.third }
            f.temp = temp(cur.optDouble("temperature_2m")); f.feels = temp(cur.optDouble("apparent_temperature"))
            f.humidity = cur.optInt("relative_humidity_2m")
            val ws = cur.optDouble("wind_speed_10m", 0.0)
            f.wind = speed(ws); f.gust = speed(max(cur.optDouble("wind_gusts_10m", ws), ws))
            f.pressure = pressure(cur.optDouble("pressure_msl", 1013.0))
            f.visibility = visibility((hV.getOrNull(i0) ?: 16000.0) / 1000)
            f.hi = temp(dHi[d0]); f.lo = temp(dLo[d0])
            val tf = fmt(null, zone)
            f.sunrise = tf.format(Date((dRise[d0] * 1000).toLong())); f.sunset = tf.format(Date((dSet[d0] * 1000).toLong()))
            f.uv = if (f.night) "0" else "${(dUV.getOrNull(d0) ?: 0.0).roundToInt()}"
            val hf = fmt("ha", zone)
            f.hours = (0 until 12).map { k ->
                val i = i0 + k
                Hour(if (k == 0) "Now" else hf.format(Date((ht[i] * 1000).toLong())),
                    describe(hC[i].toInt(), (hD.getOrNull(i) ?: 1.0) < 0.5).second,
                    if (k == 0) f.temp else temp(hT[i]), (hP.getOrNull(i) ?: 0.0).toInt() / 10 * 10)
            }
            val df = fmt("EEE", zone)
            f.days = (d0 until dt.size).take(10).map { i ->
                Day(if (i == d0) "Today" else df.format(Date(((dt[i] + 43200) * 1000).toLong())),
                    describe(dC[i].toInt(), false).second, temp(dLo[i]), temp(dHi[i]), (dP.getOrNull(i) ?: 0.0).toInt() / 10 * 10)
            }
            f.finish(zone, now)
            f
        }.getOrNull()
    }

    fun finish(zone: TimeZone, now: Long) {
        weekLo = days.minOfOrNull { it.lo } ?: lo
        weekHi = max(days.maxOfOrNull { it.hi } ?: hi, weekLo + 1)
        val wet = hours.firstOrNull { it.rain >= 40 }
        summary = if (wet != null) "Rain likely around ${if (wet.label == "Now") "now" else wet.label}. Wind gusts up to $gust $windUnit."
                  else "$condition for the next few hours. Wind gusts up to $gust $windUnit."
        if (zone.getOffset(now) != TimeZone.getDefault().getOffset(now))
            localTime = DateFormat.getTimeInstance(DateFormat.SHORT).apply { timeZone = zone }.format(Date(now))
    }
}

// ---------------------------------------------------------------- live fetch + cache
object LiveWeather {
    val enabled = MutableStateFlow(true)
    val version = MutableStateFlow(0)                     // bumps when a fetch lands, so the screen redraws
    private val inFlight = mutableSetOf<String>()
    private var prefs: SharedPreferences? = null
    private const val REFRESH_MS = 30 * 60_000L; private const val MAX_AGE_MS = 6 * 3_600_000L

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("weather", Context.MODE_PRIVATE); prefs = p
        enabled.value = p.getBoolean("live", true)
    }
    fun setEnabled(on: Boolean) { enabled.value = on; prefs?.edit()?.putBoolean("live", on)?.apply() }

    private fun key(c: City) = "cache." + City.key(c.name)
    /** When this city was last fetched (ms), if it is cached. */
    fun fetchedAt(name: String): Long? { val c = City.find(name) ?: return null; return prefs?.getLong(key(c) + ".at", 0L)?.takeIf { it > 0 } }

    /** Live if allowed, cached and fresh enough; the built-in model otherwise. */
    fun forecast(name: String): Forecast {
        val c = City.find(name); val at = fetchedAt(name)
        if (enabled.value && c != null && at != null && System.currentTimeMillis() - at < MAX_AGE_MS) {
            prefs?.getString(key(c), null)?.let { Forecast.live(it, c) }?.let { return it }
        }
        return Forecast.offline(name)
    }

    /** Fetch the saved cities whose cache is older than REFRESH_MS (or all when forced). */
    fun refresh(names: List<String>, force: Boolean = false, done: (() -> Unit)? = null) {
        if (!enabled.value) { done?.invoke(); return }
        val now = System.currentTimeMillis()
        val todo = names.mapNotNull { City.find(it) }.filter { c -> force || (fetchedAt(c.name)?.let { now - it > REFRESH_MS } ?: true) }
            .filter { synchronized(inFlight) { inFlight.add(it.name) } }
        if (todo.isEmpty()) { done?.invoke(); return }
        thread(name = "weather") {
            for (c in todo) {
                val body = fetch(c)
                if (body != null && Forecast.live(body, c) != null)
                    prefs?.edit()?.putString(key(c), body)?.putLong(key(c) + ".at", System.currentTimeMillis())?.apply()
                synchronized(inFlight) { inFlight.remove(c.name) }
            }
            version.value += 1
            done?.invoke()
        }
    }

    /** Only the city's coordinates go out: no name, nothing typed, no identifiers. */
    private fun fetch(c: City): String? = runCatching {
        val q = "latitude=${String.format(Locale.US, "%.2f", c.lat)}&longitude=${String.format(Locale.US, "%.2f", c.lon)}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m,wind_gusts_10m,pressure_msl" +
            "&hourly=temperature_2m,precipitation_probability,weather_code,is_day,visibility" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max" +
            "&timezone=${c.tz}&timeformat=unixtime&forecast_days=11"
        val conn = URL("https://api.open-meteo.com/v1/forecast?$q").openConnection() as HttpURLConnection
        conn.connectTimeout = 12_000; conn.readTimeout = 12_000; conn.useCaches = false
        try { if (conn.responseCode == 200) conn.inputStream.bufferedReader().readText() else null } finally { conn.disconnect() }
    }.getOrNull()
}
