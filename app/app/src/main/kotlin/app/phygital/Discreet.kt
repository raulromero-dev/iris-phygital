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
// 2026-12-06 (Draft 4, Aaron): three disguises instead of one, picked in Settings → Display:
//  - Notes (NotesDecoy): a notes list; typing the code in its search and pressing Search opens Iris,
//    the help word opens the help text, anything else filters the notes like a real search.
//  - Calculator (CalculatorDecoy): a working calculator; the code typed as digits, then "=", opens
//    Iris. It needs a digits-only code (codeDigits), asked for when Calculator is picked. It has no
//    help word (a calculator has no text to type): the board's 911 button still works over it.
//  - Weather (WeatherDecoy): as before.
//  The launcher name and icon follow the disguise (LauncherNotes / LauncherCalculator /
//  LauncherWeather). Hide is a gesture now (hold the Sweep tab 2 s, or double-tap it; HideHold in
//  MainActivity.kt), and every alert the app shows while disguised is worded as that disguise.
//
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in SharedPreferences and a short PIN can be brute-forced offline. It is meant
// for a glance over the shoulder or a quick look through the phone. Forgotten code: clear the
// app's storage or reinstall (which also deletes the log), said in Profile.
/** What Iris looks like in discreet mode (Draft 4, 2026-12-06). Clock (in the frames) is not built. */
enum class Disguise(val title: String, val asApp: String, val alias: String, val ic: Ic) {
    NOTES("Notes", "a notes app", "LauncherNotes", Ic.DOC),
    CALCULATOR("Calculator", "a calculator", "LauncherCalculator", Ic.CALCULATOR),
    WEATHER("Weather", "a weather app", "LauncherWeather", Ic.SUN);
    /** An alert's title and body while disguised (tracker following, the board's SOS while away). */
    val alert get() = if (this == WEATHER) "Weather alert" to "Severe weather near you. Open the app for details."
                      else "Reminder" to "You have 1 new reminder."
    /** A quiet notification while disguised (a sweep finished): what the lock screen shows. */
    val quiet get() = when (this) { WEATHER -> "Weather" to "Forecast updated."; NOTES -> "Notes" to "You have 1 new reminder"
                                    CALCULATOR -> "Reminder" to "You have 1 new reminder" }
    /** How the code is typed in, for Settings. */
    val unlockHow get() = when (this) { NOTES -> "Type your code in the notes search, then Search."
                                        CALCULATOR -> "Type your code as digits, then =."
                                        WEATHER -> "Type your code in the city search." }
}

object Discreet {
    // The code: 4-20 letters and/or digits (a word since 2026-11-24: in a city search a word looks
    // like any other search). Compared without case or surrounding spaces; old digit codes hash
    // the same as before.
    const val MIN_CODE = 4; const val MAX_CODE = 20
    const val DEFAULT_MESSAGE = "I need help. Please call me or come find me."
    val enabled = MutableStateFlow(false)
    val disguise = MutableStateFlow(Disguise.NOTES)
    /** The code is digits only, so the calculator can take it (unknown for codes chosen before
     *  2026-12-06, which count as not digits and are asked for again). */
    val codeDigits = MutableStateFlow(false)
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
        // someone who set up the weather disguise before 2026-12-06 keeps it; new setups get Notes
        disguise.value = runCatching { Disguise.valueOf(p.getString("disguise", "") ?: "") }.getOrNull()
            ?: if (p.contains("on")) Disguise.WEATHER else Disguise.NOTES
        codeDigits.value = p.getBoolean("codeDigits", false)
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

    fun setEnabled(on: Boolean) { enabled.value = on; prefs?.edit()?.putBoolean("on", on)?.apply(); applyLauncher() }
    fun setDisguise(d: Disguise) { disguise.value = d; prefs?.edit()?.putString("disguise", d.name)?.apply(); applyLauncher() }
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
        codeDigits.value = norm(code).all { it.isDigit() }
        prefs?.edit()?.putString("salt", salt)?.putString("hash", hash(norm(code), salt))?.putBoolean("codeDigits", codeDigits.value)?.apply()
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
    private fun applyLauncher() {
        val on = enabled.value
        val c = app ?: return
        val pm = c.packageManager
        fun set(name: String, enable: Boolean) = runCatching {
            pm.setComponentEnabledSetting(ComponentName(c, "app.phygital.$name"),
                if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
        }
        // enable the new one first: never zero launchers
        val want = if (on) disguise.value.alias else "LauncherDefault"
        set(want, true)
        (Disguise.entries.map { it.alias } + "LauncherDefault").filter { it != want }.forEach { set(it, false) }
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

// ---------------------------------------------------------------- the board's 911 pill (2026-12-05)
// The board's touch screen has a 911 pill in its header. The board has no cellular radio, so after
// its own Cancel / Call sheet it sends SOS,touch and the phone places the call or text (Aaron,
// 2026-12-05). Here: which number and how (a setting, Settings → "Board's 911 button"), the
// countdown the app shows first, and the SOSACK replies to the board (docs/PROTOCOL.md).
//  - The number is the setting's own number, or the trusted contact's when that is empty. Nothing
//    is built in, never 911: for testing it reaches an ordinary contact, and someone who wants the
//    emergency number types it in.
//  - Two confirms in a row (board sheet, phone countdown) because a pocket tap must not call
//    anyone; the countdown goes ahead by itself so a person who can't touch the phone still gets
//    the dialer up. It only counts while Iris is on screen (a dialer can't open from the
//    background on Android 10+): away, a notification brings the person back to it.
//  - Call opens the dialer with the number filled in (ACTION_DIAL, no CALL_PHONE permission): one
//    more tap on the phone's own Call button. Text opens Messages with the help message (and
//    location, if the trusted-contact setting allows it); the person presses Send.
object Sos {
    const val COUNTDOWN_S = 10
    private const val CHANNEL = "sos"
    val own = MutableStateFlow("")                // the setting's own number; empty = the trusted contact's
    val text = MutableStateFlow(false)            // false = call, true = text
    /** Set by MainActivity: sends a line to the board when one is connected. */
    var sendToBoard: ((String) -> Unit)? = null
    /** Set by MainActivity: true while Iris is on screen (onStart … onStop). */
    @Volatile var onScreen = false
    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    fun init(ctx: Context) {
        val p = ctx.getSharedPreferences("sos", Context.MODE_PRIVATE); prefs = p; app = ctx.applicationContext
        own.value = p.getString("own", "") ?: ""
        text.value = p.getBoolean("text", false)
        ctx.getSystemService(android.app.NotificationManager::class.java)?.createNotificationChannel(
            android.app.NotificationChannel(CHANNEL, "Board help button", android.app.NotificationManager.IMPORTANCE_HIGH))
    }

    fun set(number: String, asText: Boolean) {
        own.value = number.trim(); text.value = asText
        prefs?.edit()?.putString("own", own.value)?.putBoolean("text", asText)?.apply()
    }

    fun number() = sosNumberOf(own.value, Discreet.contactPhone.value)
    /** Who the countdown names: the contact's name when the number is theirs, else the number. */
    fun who(): String = if (own.value.isBlank() && Discreet.contactName.value.isNotBlank()) Discreet.contactName.value else number()

    /** AppState.onSos: tell the board the phone has it, and call the person back if Iris is away. */
    fun arrived(a: SosAsk) {
        sendToBoard?.invoke(if (number().isEmpty()) "SOSACK,nonumber" else "SOSACK,ask")
        if (!onScreen) notifyAway()
    }

    fun cancel() { AppState.sos.value = null; sendToBoard?.invoke("SOSACK,cancel") }

    /** The countdown ran out or the person pressed Call now / Text now. */
    fun go(ctx: Context) {
        val n = number()
        AppState.sos.value = null
        if (n.isEmpty()) return
        val i = if (text.value) Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$n")).putExtra("sms_body", Discreet.helpText())
                else Intent(Intent.ACTION_DIAL, Uri.parse("tel:$n"))
        val ok = runCatching { ctx.startActivity(i) }.isSuccess
        sendToBoard?.invoke(if (!ok) "SOSACK,failed" else if (text.value) "SOSACK,text" else "SOSACK,call")
    }

    private fun notifyAway() {
        val c = app ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        // discreet mode: worded like the decoy's other alerts (Follow.kt), so a glance shows weather
        val (dt, db) = Discreet.disguise.value.alert           // worded as the disguise (2026-12-06)
        val title = if (Discreet.enabled.value) dt else "Your board asked for help"
        val body = if (Discreet.enabled.value) db
                   else "Open Iris to ${if (text.value) "text" else "call"} ${who().ifEmpty { "your contact" }}."
        val open = android.app.PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title).setContentText(body).setContentIntent(open).setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_CALL).build()
        c.getSystemService(android.app.NotificationManager::class.java)?.notify(CHANNEL.hashCode(), n)
    }
}

/** Over everything (the weather decoy too): the board asked for help. A countdown, then the
 *  dialer or Messages; Cancel stops it. Without a number it says so and offers the setting. */
@Composable
fun SosOverlay() {
    val ask by AppState.sos.collectAsStateWithLifecycle()
    if (ask == null) return
    val ctx = LocalContext.current
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    val asText by Sos.text.collectAsStateWithLifecycle()
    val number = Sos.number()
    var left by remember(ask) { mutableStateOf(Sos.COUNTDOWN_S) }
    var setup by remember { mutableStateOf(false) }
    BackHandler { Sos.cancel() }
    // counts only while Iris is resumed: a dialer can't open from the background, and the person
    // should see the number it is about to reach
    if (number.isNotEmpty()) LaunchedEffect(ask) {
        while (left > 0) {
            delay(1000)
            if (life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) left--
        }
        Sos.go(ctx)
    }
    if (setup) SosDialog { setup = false }
    // discreet mode (2026-12-06): the disguise's own alert, same countdown (Decoys.kt)
    val discreet by Discreet.enabled.collectAsStateWithLifecycle()
    if (discreet) { DisguisedSos(left, number.isNotEmpty(), onCancel = { Sos.cancel() }, onGo = { Sos.go(ctx) }); return }
    Box(Modifier.fillMaxSize().background(Solid.copy(alpha = 0.97f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(28.dp).statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("YOUR BOARD ASKED FOR HELP", color = AccentText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(24.dp))
            if (number.isEmpty()) {
                Text("No number is set for the board's 911 button.", color = TextHi, fontSize = 22.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Add a trusted contact or a number, then press the button on the board again.", color = TextMid, fontSize = 15.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(32.dp))
                ActionButton("Set a number", { setup = true }, Modifier.fillMaxWidth(), Btn.ACCENT, Ic.PHONE)
                Spacer(Modifier.height(12.dp))
                ActionButton("Close", { Sos.cancel() }, Modifier.fillMaxWidth(), Btn.GHOST)
            } else {
                Box(Modifier.size(132.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text("$left", color = TextHi, fontSize = 56.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(24.dp))
                Text("${if (asText) "Texting" else "Calling"} ${Sos.who()}", color = TextHi, fontSize = 24.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (Sos.who() != number) Text(number, color = TextMid, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Text(if (asText) "Messages opens with your help message. You press Send." else "The phone app opens with the number. You press Call.",
                    color = TextMid, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(32.dp))
                ActionButton(if (asText) "Text now" else "Call now", { Sos.go(ctx) }, Modifier.fillMaxWidth(), Btn.ACCENT,
                    if (asText) Ic.MESSAGE else Ic.PHONE)
                Spacer(Modifier.height(12.dp))
                ActionButton("Cancel", { Sos.cancel() }, Modifier.fillMaxWidth(), Btn.GHOST)
            }
        }
    }
}

/** Settings → "Board's 911 button": call or text, and which number (empty = the trusted contact). */
@Composable
fun SosDialog(askNotify: () -> Unit = {}, onClose: () -> Unit) {
    var number by remember { mutableStateOf(Sos.own.value) }
    var asText by remember { mutableStateOf(Sos.text.value) }
    val contact = Discreet.contactPhone.value
    val ok = number.isBlank() || number.count { it.isDigit() } >= 3
    androidx.compose.material3.AlertDialog(onDismissRequest = onClose, containerColor = Solid,
        title = { Text("Board's 911 button", style = androidx.compose.material3.MaterialTheme.typography.titleLarge) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("The board can't call. When you press 911 on its screen and confirm, this phone counts down from ${Sos.COUNTDOWN_S} and then opens the call or text below.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Send a text instead of calling", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Toggle(asText, { asText = it })
            }
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedTextField(number, { number = it }, singleLine = true, label = { Text("Number") },
                placeholder = { Text(if (contact.isNotBlank()) "Trusted contact: $contact" else "e.g. a friend's number") },
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            Text(if (!ok) "Use at least 3 digits."
                 else if (number.isBlank() && contact.isBlank()) "Empty uses your trusted contact, and none is set yet."
                 else if (number.isBlank()) "Empty uses your trusted contact."
                 else "Only this number. Type your local emergency number here if that is who it should reach.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = if (!ok) Ember else Slate)
        } },
        confirmButton = { androidx.compose.material3.TextButton(enabled = ok, onClick = {
            Sos.set(number, asText)
            askNotify()       // the "asked for help" notification is the way back to the countdown when Iris is off screen
            onClose() }) {
            Text("Save", color = if (ok) Navy else Slate) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Cancel", color = Slate) } })
}
