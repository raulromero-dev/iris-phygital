package app.phygital

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

// Discreet mode (2026-11-23, pinup feedback: "what if the person you're hiding from picks up
// your phone?"). Port of ios/…/Discreet.swift: same rules, same wording. When it's on, the app
// opens as an ordinary weather app and goes back to it every time it leaves the screen (onStop),
// so the recent-apps view shows weather too. The way back in is typing your code into the
// weather app's city search; anything else just "searches" for that city. Nothing on the decoy
// says Phygital/Iris, and the board link keeps running underneath.
//
// 2026-11-24 additions (same as iOS):
//  - Hide (tab bar, Profile's Hide now, Save and hide) also sends DISCREET,1, so the board turns
//    into its power-bank decoy. Unlocking sends DISCREET,0, but only if Hide was what disguised
//    the board (boardHidden), so a board the user disguised by hand (three presses) stays that
//    way. onStop hides the app only: it also fires on every screen lock.
//  - Help city: an emergency contact, a message and a city name. Typing that city in the search
//    opens the Messages app with the text ready (plus the last known location if allowed); the
//    user still presses Send. The decoy then shows that city's weather like any search.
//  - Saved cities you swipe between, Cancel / Add on a searched city, pull to refresh, rain
//    chance per hour, sunrise/sunset, pressure, visibility, per-day temperature bars.
//  - While discreet mode is on, the launcher shows "Weather" with a weather icon: two
//    activity-aliases in the manifest (LauncherDefault, LauncherWeather), one enabled at a time.
//    Some launchers take a few seconds to update, and the old home-screen shortcut disappears
//    (the user re-adds the new one); said in Profile.
//
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in SharedPreferences and a short PIN can be brute-forced offline. It is meant
// for a glance over the shoulder or a quick look through the phone. Forgotten code: clear the
// app's storage or reinstall (which also deletes the log), said in Profile.
object Discreet {
    // The code: 4-20 letters and/or digits (a word since 2026-11-24: in a city search a word looks
    // like any other search). Compared without case or surrounding spaces; old digit codes hash
    // the same as before.
    const val MIN_CODE = 4; const val MAX_CODE = 20
    const val DEFAULT_MESSAGE = "I need help. Please call me or come find me."
    val enabled = MutableStateFlow(false)
    val hidden = MutableStateFlow(false)                        // showing the decoy right now
    /** The weather screen's saved cities, swiped between; the first is shown first. */
    val cities = MutableStateFlow(listOf("Boston"))
    val contactName = MutableStateFlow("")
    val contactPhone = MutableStateFlow("")
    val helpCity = MutableStateFlow("")
    val message = MutableStateFlow(DEFAULT_MESSAGE)
    val shareLocation = MutableStateFlow(false)
    /** Set by MainActivity: sends a line to the board when one is connected. */
    var sendToBoard: ((String) -> Unit)? = null
    /** Set by MainActivity: asks for location permission (from the emergency-contact dialog only). */
    var askLocation: (() -> Unit)? = null
    private var boardHidden = false                             // the app's Hide disguised the board
    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("discreet", Context.MODE_PRIVATE); prefs = p; app = ctx.applicationContext
        enabled.value = p.getBoolean("on", false)
        // one city before 2026-11-24 ("city"); two big cities after it so the list looks used
        val old = p.getString("city", "Boston") ?: "Boston"
        cities.value = (p.getString("cities", null)?.split("\n")?.filter { it.isNotBlank() } ?: listOf(old, "New York", "Los Angeles"))
            .distinctBy { it.lowercase() }
        contactName.value = p.getString("contactName", "") ?: ""
        contactPhone.value = p.getString("contactPhone", "") ?: ""
        helpCity.value = p.getString("helpCity", "") ?: ""
        message.value = p.getString("message", DEFAULT_MESSAGE) ?: DEFAULT_MESSAGE
        shareLocation.value = p.getBoolean("shareLocation", false)
        boardHidden = p.getBoolean("boardHidden", false)
        hidden.value = enabled.value                            // a fresh launch opens on the decoy
    }

    fun setEnabled(on: Boolean) { enabled.value = on; prefs?.edit()?.putBoolean("on", on)?.apply(); applyLauncher(on) }
    fun setCities(list: List<String>) {
        val l = list.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (l.isEmpty()) return
        cities.value = l; prefs?.edit()?.putString("cities", l.joinToString("\n"))?.apply()
    }
    fun addCity(c: String) { if (cities.value.none { it.equals(c.trim(), true) }) setCities(cities.value + c) }
    fun setContact(name: String, phone: String, city: String, msg: String, location: Boolean) {
        contactName.value = name.trim(); contactPhone.value = phone.trim(); helpCity.value = city.trim()
        message.value = msg.trim(); shareLocation.value = location
        prefs?.edit()?.putString("contactName", contactName.value)?.putString("contactPhone", contactPhone.value)
            ?.putString("helpCity", helpCity.value)?.putString("message", message.value)?.putBoolean("shareLocation", location)?.apply()
    }
    private fun setBoardHidden(v: Boolean) { boardHidden = v; prefs?.edit()?.putBoolean("boardHidden", v)?.apply() }

    fun validCode(c: String) = c.trim().let { t -> t.length in MIN_CODE..MAX_CODE && t.all { it.isLetterOrDigit() } }
    fun norm(c: String) = c.trim().lowercase()
    /** Why a code can't be used, or null: it would clash with what the same search already does. */
    fun codeClash(c: String): String? {
        val n = norm(c)
        if (helpCity.value.isNotEmpty() && n == norm(helpCity.value)) return "That's your help city. Pick a different code."
        if (cities.value.any { norm(it) == n }) return "That's one of your weather cities. Pick a different code."
        return null
    }
    /** True if this text is the current code (keeps the help city different from it). */
    fun matchesCode(text: String): Boolean {
        val p = prefs ?: return false
        val h = p.getString("hash", null) ?: return false
        val salt = p.getString("salt", null) ?: return false
        return hash(norm(text), salt) == h
    }
    /** A help city has to read like a city: letters (spaces, dots, dashes allowed), 3 or more. */
    fun validHelpCity(c: String) = c.trim().let { t -> t.length >= 3 && t.all { it.isLetter() || it in " .-'" } }
    fun hasContact() = contactPhone.value.any { it.isDigit() } && helpCity.value.isNotEmpty()

    fun setCode(code: String) {
        val salt = UUID.randomUUID().toString()
        prefs?.edit()?.putString("salt", salt)?.putString("hash", hash(norm(code), salt))?.apply()
    }

    /** From the decoy's search box: true (and unhide) only for the exact code. */
    fun unlock(text: String): Boolean {
        if (!enabled.value || !matchesCode(text)) return false
        hidden.value = false
        if (boardHidden) { sendToBoard?.invoke("DISCREET,0"); setBoardHidden(false) }
        return true
    }

    /** Back to the decoy (onStop). The board is left as it is. */
    fun hide() { if (enabled.value) hidden.value = true }

    /** The user's own Hide: the app and the board both. */
    fun hideAll() {
        if (!enabled.value) return
        hidden.value = true
        sendToBoard?.invoke("DISCREET,1"); setBoardHidden(true)
    }

    fun isHelpCity(q: String) = hasContact() && q.trim().equals(helpCity.value, ignoreCase = true)

    /** The text that goes to the contact: the user's message, then where they are if allowed. */
    fun helpText(): String {
        var t = message.value.trim().ifEmpty { DEFAULT_MESSAGE }
        lastLocation()?.takeIf { shareLocation.value && System.currentTimeMillis() - it.time < 3_600_000 }?.let { loc ->
            val at = DateFormat.getTimeInstance(DateFormat.SHORT).format(loc.time)
            t += String.format(Locale.US, "\nMy location (%s): https://maps.google.com/?q=%.5f,%.5f", at, loc.latitude, loc.longitude)
        }
        return t
    }

    /** Opens the Messages app with the help text to the contact. */
    fun openHelpText(ctx: Context) {
        val to = contactPhone.value.filter { it.isDigit() || it == '+' }
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$to")).putExtra("sms_body", helpText())
        try { ctx.startActivity(i) } catch (_: Exception) {}      // no messaging app: nothing visible happens
    }

    // ---- location for the help text: asked for once at setup, refreshed while the decoy shows
    private fun locationAllowed(): Boolean {
        val c = app ?: return false
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
    @SuppressLint("MissingPermission")
    private fun lastLocation(): Location? {
        val lm = app?.getSystemService(LocationManager::class.java) ?: return null
        if (!locationAllowed()) return null
        return lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    }
    /** One fresh fix in the background, so a help text has a recent location ready. Never asks. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun warmLocation() {
        val c = app ?: return
        if (!shareLocation.value || !locationAllowed()) return
        val lm = c.getSystemService(LocationManager::class.java) ?: return
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { lm.isProviderEnabled(it) } ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) lm.getCurrentLocation(provider, null, c.mainExecutor) {}
            else lm.requestSingleUpdate(provider, { _ -> }, Looper.getMainLooper())
        }
    }

    // ---- the launcher entry follows the switch (manifest activity-aliases)
    private fun applyLauncher(on: Boolean) {
        val c = app ?: return
        val pm = c.packageManager
        fun set(name: String, enable: Boolean) = runCatching {
            pm.setComponentEnabledSetting(ComponentName(c, "app.phygital.$name"),
                if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
        }
        set("LauncherWeather", on); set("LauncherDefault", !on)     // enable the new one first: never zero launchers
    }

    private fun hash(code: String, salt: String) =
        MessageDigest.getInstance("SHA-256").digest((salt + code).toByteArray()).joinToString("") { "%02x".format(it) }
}

// ---------------------------------------------------------------- the decoy
// The numbers come from Weather.kt: each city's own clock and climate built in, real weather for
// saved cities when Profile → Live weather is on.

private val RainBlue = Color(0xFF8CD9FF)

/** The weather app the user sees in discreet mode. Its own look (sky blue, plain type, emoji
 *  icons) and nothing from Phygital's palette or wording. */
@Composable
fun WeatherDecoy() {
    val cities by Discreet.cities.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf<String?>(null) }   // a searched city, shown with Cancel / Add
    var notFound by remember { mutableStateOf(false) }
    var updated by remember { mutableLongStateOf(System.currentTimeMillis() - 7 * 60_000) }   // "Updated 7 min ago" on open
    val pager = rememberPagerState { cities.size }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val ctx = LocalContext.current
    val white = Color.White; val dim = Color.White.copy(alpha = 0.7f)
    val liveVersion by LiveWeather.version.collectAsStateWithLifecycle()   // a fetch landed: redraw
    LaunchedEffect(Unit) { Discreet.warmLocation(); LiveWeather.refresh(cities) }
    BackHandler(enabled = searched != null) { searched = null }

    fun titled(q: String) = q.split(" ").joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    fun search() {
        val q = query.trim()
        if (Discreet.unlock(q)) { query = ""; searched = null; notFound = false; focus.clearFocus(); return }
        // the help city: a text to the emergency contact, then that city's weather like any search
        if (Discreet.isHelpCity(q)) {
            query = ""; notFound = false; focus.clearFocus(); searched = titled(q)
            Discreet.openHelpText(ctx)
            return
        }
        // anything else behaves like a real search: letters show that city, the rest finds nothing
        if (q.isNotEmpty() && q.any { it.isLetter() }) { searched = titled(q); notFound = false; query = ""; focus.clearFocus() }
        else notFound = q.isNotEmpty()
    }

    // the sky follows the city on screen: blue by day, grey when it rains, navy at night
    val shown = remember(searched, pager.currentPage, cities, liveVersion) {
        LiveWeather.forecast(searched ?: cities.getOrElse(pager.currentPage) { cities.first() })
    }
    val sky = when {
        shown.night && shown.sky == Forecast.Sky.CLEAR -> listOf(Color(0xFF0D1738), Color(0xFF2B3D6E))
        shown.night -> listOf(Color(0xFF212636), Color(0xFF454D5E))
        shown.sky == Forecast.Sky.CLEAR -> listOf(Color(0xFF4A87D6), Color(0xFF8CBDED))
        else -> listOf(Color(0xFF667A94), Color(0xFF9EADC2))
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(sky))) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            val s = searched
            if (s != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text("Cancel", color = white, fontSize = 17.sp, modifier = Modifier.clickable { searched = null })
                    Spacer(Modifier.weight(1f))
                    if (cities.none { it.equals(s, true) })
                        Text("Add", color = white, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                            Discreet.addCity(s); searched = null; LiveWeather.refresh(listOf(s))
                            scope.launch { delay(50); pager.scrollToPage(Discreet.cities.value.size - 1) }
                        })
                }
                CityWeather(s, updated, liveVersion) { updated = it }
            } else {
                Row(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp).fillMaxWidth()
                    .background(white.copy(alpha = 0.18f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("🔍", fontSize = 15.sp); Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search for a city", color = dim, fontSize = 17.sp)
                        BasicTextField(query, { query = it; notFound = false }, singleLine = true,
                            textStyle = TextStyle(color = white, fontSize = 17.sp), cursorBrush = SolidColor(white),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false,
                                capitalization = KeyboardCapitalization.Words),
                            keyboardActions = KeyboardActions(onSearch = { search() }), modifier = Modifier.fillMaxWidth())
                    }
                    if (query.isNotEmpty()) Text("✕", color = dim, modifier = Modifier.clickable { query = "" }.padding(start = 8.dp))
                }
                if (notFound) Text("No results", color = white.copy(alpha = 0.85f), fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                Box(Modifier.weight(1f)) {
                    HorizontalPager(pager, Modifier.fillMaxSize()) { i -> CityWeather(cities[i], updated, liveVersion) { updated = it } }
                    if (cities.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cities.indices.forEach { i ->
                            Box(Modifier.size(7.dp).background(if (i == pager.currentPage) white else white.copy(alpha = 0.4f), CircleShape))
                        }
                    }
                }
            }
        }
    }
}

/** One city's page: the big number, hourly, 10-day, and the tiles. Pull down to "refresh". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CityWeather(city: String, updated: Long, liveVersion: Int, onRefreshed: (Long) -> Unit) {
    val w = remember(city, liveVersion, updated) { LiveWeather.forecast(city) }
    val white = Color.White; val dim = Color.White.copy(alpha = 0.7f)
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(refreshing, onRefresh = {
        refreshing = true
        // live: fetch this city now; built in: just look like a refresh
        LiveWeather.refresh(listOf(city), force = true) { scope.launch { delay(400); onRefreshed(System.currentTimeMillis()); refreshing = false } }
    }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(city, color = white, fontSize = 32.sp)
                w.localTime?.let { Text(it, color = white.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                Text("${w.temp}${w.unit}", color = white, fontSize = 96.sp, fontWeight = FontWeight.Thin)
                Text(w.condition, color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Text("H:${w.hi}${w.unit}  L:${w.lo}${w.unit}", color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }

            DecoyCard {
                Text(w.summary, color = white, fontSize = 15.sp)
                Box(Modifier.fillMaxWidth().height(1.dp).background(white.copy(alpha = 0.3f)))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    w.hours.forEach { h ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(h.label, color = white, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(h.icon, fontSize = 22.sp)
                            Text(if (h.rain >= 20) "${h.rain}%" else " ", color = RainBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("${h.temp}${w.unit}", color = white, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            DecoyCard {
                Text("📅  10-DAY FORECAST", color = dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                w.days.forEachIndexed { i, d ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(white.copy(alpha = 0.3f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(d.label, color = white, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(56.dp))
                        Column(Modifier.width(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(d.icon, fontSize = 18.sp)
                            if (d.rain >= 30) Text("${d.rain}%", color = RainBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.weight(1f))
                        Text("${d.lo}${w.unit}", color = dim, fontSize = 17.sp, modifier = Modifier.width(40.dp))
                        RangeBar(d, w)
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
                DecoyTile("☀️  UV INDEX", w.uv, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DecoyTile("🌅  SUNRISE", w.sunrise, Modifier.weight(1f), foot = "Sunset: ${w.sunset}")
                DecoyTile("🧭  PRESSURE", w.pressure, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DecoyTile("👁️  VISIBILITY", w.visibility, Modifier.weight(1f))
                DecoyTile("☔  PRECIPITATION", "${w.days.firstOrNull()?.rain ?: 0}%", Modifier.weight(1f), foot = "Chance today")
            }
            val at = LiveWeather.fetchedAt(city)?.takeIf { w.live } ?: updated
            val mins = ((System.currentTimeMillis() - at) / 60_000).toInt()
            Text(if (mins < 1) "Updated just now" else "Updated $mins min ago", color = dim, fontSize = 12.sp)
        }
    }
}

/** The day's low-to-high span on a track that runs from the week's coldest to its warmest. */
@Composable
private fun RangeBar(d: Forecast.Day, w: Forecast) {
    val span = (w.weekHi - w.weekLo).toFloat()
    val a = (d.lo - w.weekLo) / span; val b = (d.hi - w.weekLo) / span
    BoxWithConstraints(Modifier.width(96.dp).height(5.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(3.dp))) {
        Box(Modifier.offset(x = maxWidth * a).width(maxOf(maxWidth * (b - a), 6.dp)).height(5.dp)
            .background(Brush.horizontalGradient(listOf(Color.Cyan, Color.Yellow, Color(0xFFFF9800))), RoundedCornerShape(3.dp)))
    }
}

@Composable
private fun DecoyCard(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
}

@Composable
private fun DecoyTile(title: String, value: String, modifier: Modifier, foot: String? = null) {
    Column(modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(value, color = Color.White, fontSize = 26.sp, maxLines = 1)
        if (foot != null) Text(foot, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}
