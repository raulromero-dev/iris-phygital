package app.phygital

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.cos
import kotlin.math.roundToInt

// Discreet mode (2026-11-23, pinup feedback: "what if the person you're hiding from picks up
// your phone?"). Port of ios/…/Discreet.swift: same rules, same wording. When it's on, the app
// opens as an ordinary weather app and goes back to it every time it leaves the screen (onStop),
// so the recent-apps view shows weather too. The way back in is typing your code into the
// weather app's city search; anything else just "searches" for that city. Nothing on the decoy
// says Phygital/Iris, and the board link keeps running underneath.
//
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in SharedPreferences and a short PIN can be brute-forced offline. It is meant
// for a glance over the shoulder or a quick look through the phone. Forgotten code: clear the
// app's storage or reinstall (which also deletes the log), said in Profile.
object Discreet {
    const val MIN_CODE = 4; const val MAX_CODE = 8              // digits
    val enabled = MutableStateFlow(false)
    val hidden = MutableStateFlow(false)                        // showing the decoy right now
    val city = MutableStateFlow("Boston")
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("discreet", Context.MODE_PRIVATE); prefs = p
        enabled.value = p.getBoolean("on", false)
        city.value = p.getString("city", "Boston") ?: "Boston"
        hidden.value = enabled.value                            // a fresh launch opens on the decoy
    }

    fun setEnabled(on: Boolean) { enabled.value = on; prefs?.edit()?.putBoolean("on", on)?.apply() }
    fun setCity(c: String) { city.value = c; prefs?.edit()?.putString("city", c)?.apply() }
    fun validCode(c: String) = c.length in MIN_CODE..MAX_CODE && c.all { it.isDigit() }

    fun setCode(code: String) {
        val salt = UUID.randomUUID().toString()
        prefs?.edit()?.putString("salt", salt)?.putString("hash", hash(code, salt))?.apply()
    }

    /** From the decoy's search box: true (and unhide) only for the exact code. */
    fun unlock(text: String): Boolean {
        val p = prefs ?: return false
        val h = p.getString("hash", null) ?: return false
        val salt = p.getString("salt", null) ?: return false
        if (!enabled.value || hash(text.trim(), salt) != h) return false
        hidden.value = false
        return true
    }

    fun hide() { if (enabled.value) hidden.value = true }

    private fun hash(code: String, salt: String) =
        MessageDigest.getInstance("SHA-256").digest((salt + code).toByteArray()).joinToString("") { "%02x".format(it) }
}

// ---------------------------------------------------------------- the decoy
// Fake but steady weather: the numbers come from the date, the hour and the city name, so the
// screen looks the same if it's opened twice in a row, changes through the day, and is roughly
// right for the season in the northern hemisphere. No network: the app still never goes online.
class FakeWeather(city: String, now: Calendar = Calendar.getInstance()) {
    data class Hour(val label: String, val icon: String, val temp: Int)
    data class Day(val label: String, val icon: String, val lo: Int, val hi: Int)
    val unit = "°"
    private val fahrenheit = Locale.getDefault().country in setOf("US", "LR", "MM")
    val windUnit = if (fahrenheit) "mph" else "km/h"
    val temp: Int; val hi: Int; val lo: Int; val condition: String; val icon: String
    val feels: Int; val humidity: Int; val wind: Int
    val hours: List<Hour>; val days: List<Day>

    private companion object {
        val CONDITIONS = listOf("Sunny" to "☀️", "Mostly Sunny" to "🌤️", "Partly Cloudy" to "⛅",
            "Cloudy" to "☁️", "Light Rain" to "🌦️", "Showers" to "🌧️")
        // typical daily high by month, °C (a temperate city; the decoy only has to look plausible)
        val MONTH_HI = doubleArrayOf(3.0, 4.0, 9.0, 15.0, 21.0, 26.0, 29.0, 28.0, 24.0, 17.0, 11.0, 6.0)
    }

    init {
        fun dayAt(off: Int) = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, off) }
        fun seed(off: Int): Long {
            val d = dayAt(off)
            var h = -3750763034362895579L                          // FNV-1a over city + date
            for (b in "${city.lowercase()}|${d.get(Calendar.YEAR)}-${d.get(Calendar.MONTH) + 1}-${d.get(Calendar.DAY_OF_MONTH)}".toByteArray())
                h = (h xor (b.toLong() and 0xff)) * 1099511628211L
            return h
        }
        fun rnd(s: Long, k: Long) = (((s + k * -7046029254386353131L) ushr 11) % 1000).toDouble() / 1000
        fun conv(c: Double) = (if (fahrenheit) c * 9 / 5 + 32 else c).roundToInt()
        fun dayHiLo(off: Int): Triple<Double, Double, Int> {
            val s = seed(off)
            val hiC = MONTH_HI[dayAt(off).get(Calendar.MONTH)] + (rnd(s, 1) - 0.5) * 8
            val loC = hiC - 6 - rnd(s, 2) * 5
            return Triple(hiC, loC, (rnd(s, 3) * CONDITIONS.size).toInt() % CONDITIONS.size)
        }
        // daily curve: coldest around 5 am, warmest around 3 pm
        fun at(hour: Double, hiC: Double, loC: Double) = loC + (hiC - loC) * (cos((hour - 15) / 24 * 2 * Math.PI) + 1) / 2
        val (hiC, loC, ci) = dayHiLo(0)
        val h = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0
        val nowC = at(h, hiC, loC)
        temp = conv(nowC); hi = conv(hiC); lo = conv(loC)
        condition = CONDITIONS[ci].first; icon = CONDITIONS[ci].second
        val s0 = seed(0)
        feels = conv(nowC - 1 - rnd(s0, 4) * 2); humidity = 45 + (rnd(s0, 5) * 40).toInt()
        wind = ((3 + (rnd(s0, 6) * 15).toInt()) * (if (fahrenheit) 1.0 else 1.6)).toInt()
        val hf = SimpleDateFormat("ha", Locale.US)
        hours = (0 until 12).map { i ->
            val t = (now.clone() as Calendar).apply { add(Calendar.HOUR_OF_DAY, i) }
            val hr = t.get(Calendar.HOUR_OF_DAY).toDouble()
            val night = hr < 6 || hr >= 18
            val ic = if (night && ci <= 1) "🌙" else if (night && ci == 2) "☁️" else icon
            // "Now" repeats the big number (it uses the minutes too), so the two never disagree
            Hour(if (i == 0) "Now" else hf.format(t.time), ic, if (i == 0) temp else conv(at(hr, hiC, loC)))
        }
        val df = SimpleDateFormat("EEE", Locale.getDefault())
        days = (0 until 7).map { i ->
            val (h2, l2, c2) = dayHiLo(i)
            Day(if (i == 0) "Today" else df.format(dayAt(i).time), CONDITIONS[c2].second, conv(l2), conv(h2))
        }
    }
}

/** The weather app the user sees in discreet mode. Its own look (sky blue, plain type, emoji
 *  icons) and nothing from Phygital's palette or wording. */
@Composable
fun WeatherDecoy() {
    val savedCity by Discreet.city.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var shownCity by remember { mutableStateOf<String?>(null) }   // a searched city, until the app hides again
    var notFound by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val city = shownCity ?: savedCity
    val w = remember(city) { FakeWeather(city) }
    val white = Color.White; val dim = Color.White.copy(alpha = 0.7f)

    fun search() {
        val q = query.trim()
        if (Discreet.unlock(q)) { query = ""; shownCity = null; notFound = false; focus.clearFocus(); return }
        // anything else behaves like a real search: letters show that city, the rest finds nothing
        if (q.isNotEmpty() && q.any { it.isLetter() }) {
            shownCity = q.split(" ").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }; notFound = false; query = ""; focus.clearFocus()
        } else notFound = q.isNotEmpty()
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF4A87D6), Color(0xFF8CBDED))))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().background(white.copy(alpha = 0.18f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("🔍", fontSize = 15.sp); Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search for a city", color = dim, fontSize = 17.sp)
                    BasicTextField(query, { query = it; notFound = false }, singleLine = true,
                        textStyle = TextStyle(color = white, fontSize = 17.sp), cursorBrush = SolidColor(white),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onSearch = { search() }), modifier = Modifier.fillMaxWidth())
                }
                if (query.isNotEmpty()) Text("✕", color = dim, modifier = Modifier.clickable { query = "" }.padding(start = 8.dp))
            }
            if (notFound) Text("No results", color = white.copy(alpha = 0.85f), fontSize = 15.sp)

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(city, color = white, fontSize = 32.sp)
                Text("${w.temp}${w.unit}", color = white, fontSize = 96.sp, fontWeight = FontWeight.Thin)
                Text(w.condition, color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Text("H:${w.hi}${w.unit}  L:${w.lo}${w.unit}", color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }

            DecoyCard {
                Text("${w.condition} for the next few hours. Wind gusts up to ${w.wind * 3 / 2} ${w.windUnit}.", color = white, fontSize = 15.sp)
                Box(Modifier.fillMaxWidth().height(1.dp).background(white.copy(alpha = 0.3f)))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    w.hours.forEach { h ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(h.label, color = white, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(h.icon, fontSize = 22.sp)
                            Text("${h.temp}${w.unit}", color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            DecoyCard {
                Text("📅  7-DAY FORECAST", color = dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                w.days.forEachIndexed { i, d ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(white.copy(alpha = 0.3f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label, color = white, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(64.dp))
                        Text(d.icon, fontSize = 18.sp, modifier = Modifier.width(30.dp))
                        Spacer(Modifier.weight(1f))
                        Text("${d.lo}${w.unit}", color = dim, fontSize = 17.sp, modifier = Modifier.width(40.dp))
                        Box(Modifier.width(90.dp).height(5.dp).background(Brush.horizontalGradient(listOf(Color.Cyan, Color.Yellow, Color(0xFFFF9800))), RoundedCornerShape(3.dp)))
                        Text("${d.hi}${w.unit}", color = white, fontSize = 17.sp, modifier = Modifier.width(44.dp).padding(start = 8.dp))
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DecoyTile("🌡️  FEELS LIKE", "${w.feels}${w.unit}", Modifier.weight(1f))
                DecoyTile("💧  HUMIDITY", "${w.humidity}%", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DecoyTile("💨  WIND", "${w.wind} ${w.windUnit}", Modifier.weight(1f))
                DecoyTile("☀️  UV INDEX", if (w.icon == "☀️" || w.icon == "🌤️") "3" else "1", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DecoyCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

@Composable
private fun DecoyTile(title: String, value: String, modifier: Modifier) {
    Column(modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = Color.White, fontSize = 30.sp)
    }
}
