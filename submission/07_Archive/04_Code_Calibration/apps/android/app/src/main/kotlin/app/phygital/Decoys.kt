package app.phygital

import android.content.Context
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

// ---------------------------------------------------------------- the Notes and Calculator decoys
// Draft 4 (2026-12-06, Aaron): discreet mode can look like a notes app (frame f32) or a calculator
// as well as the weather app (Discreet.kt). Port of ios/…/Decoys.swift (same rules and wording).
// Like the weather decoy, they use their own plain look (light paper / graphite, plain type),
// nothing from Iris's palette or wording, and the board link keeps running underneath.
//  - Notes: the code typed in the search box, then Search, opens Iris; the help word opens a text to
//    the emergency contact (the user presses Send); any other search filters the notes. The notes
//    are a decoy's own: five everyday ones on first use, and the user can add or edit them so the
//    app looks used. They stay on the phone (SharedPreferences), never in the log or an export.
//  - Calculator: a working four-function calculator. The code typed as digits, then "=", opens Iris
//    (only a digits-only code can be typed here; Settings → Display asks for one). No help word.

/** Whichever disguise is picked. */
@Composable
fun DecoyView() {
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    when (g) {
        Disguise.NOTES -> NotesDecoy()
        Disguise.CALCULATOR -> CalculatorDecoy()
        Disguise.WEATHER -> WeatherDecoy()
    }
}

// ---- Notes

data class DecoyNote(val id: String = UUID.randomUUID().toString(), val title: String, val body: String, val at: Long)

object DecoyNotes {
    val list = MutableStateFlow<List<DecoyNote>>(emptyList())
    private var ctx: Context? = null

    fun init(c: Context) {
        ctx = c.applicationContext
        val raw = prefs()?.getString("notes", null)
        list.value = raw?.let { r -> runCatching {
            val a = JSONArray(r); (0 until a.length()).map { a.getJSONObject(it).let { o ->
                DecoyNote(o.getString("id"), o.getString("title"), o.getString("body"), o.getLong("at")) } }
        }.getOrNull() } ?: seed()
    }
    private fun prefs() = ctx?.getSharedPreferences("decoy", Context.MODE_PRIVATE)
    /** Five everyday notes (f32), dated back from the first time the decoy is set up. */
    private fun seed(): List<DecoyNote> {
        val now = System.currentTimeMillis(); val day = 86_400_000L
        return listOf(
            DecoyNote(title = "Groceries", body = "Eggs, spinach, oat milk, coffee filters", at = now - 3_600_000L),
            DecoyNote(title = "Book club", body = "Chapters 4–6 for Thursday", at = now - day),
            DecoyNote(title = "Dentist", body = "Tue 3:30 · bring insurance card", at = now - 22 * day),
            DecoyNote(title = "Gift ideas", body = "Scarf for Mom, puzzle for Sam", at = now - 27 * day),
            DecoyNote(title = "Recipes", body = "Lemon pasta, sheet-pan veggies", at = now - 34 * day),
        )
    }
    fun put(n: DecoyNote) {
        val empty = n.title.isBlank() && n.body.isBlank()
        list.value = (if (empty) emptyList() else listOf(n)) + list.value.filter { it.id != n.id }   // newest first
        val a = JSONArray()
        list.value.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("at", it.at)) }
        prefs()?.edit()?.putString("notes", a.toString())?.apply()
    }
    /** "Today", "Yesterday", or "Nov 14" (f32). */
    fun whenText(at: Long): String = when {
        DateUtils.isToday(at) -> "Today"
        DateUtils.isToday(at + 86_400_000L) -> "Yesterday"
        else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(at))
    }
}

private val NotePaper = Color(0xFFF5F2EB)
private val NotePaperField = Color(0xFFE3E0D9)
private val NoteInk = Color(0xFF212121)
private val NoteInkSoft = Color(0xFF737373)
private val PadYellow = Color(0xFFF5C33B)

@Composable
fun NotesDecoy() {
    val notes by DecoyNotes.list.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<DecoyNote?>(null) }
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    open?.let { n -> NoteEditor(n) { DecoyNotes.put(it); open = null }; return }
    val q = query.trim()
    val shown = if (q.isEmpty()) notes else notes.filter { (it.title + " " + it.body).contains(q, ignoreCase = true) }
    fun search() {
        if (Discreet.unlock(q)) { query = ""; focus.clearFocus(); return }
        // the help word: a text to the emergency contact; the search then shows "No results" like any other
        if (Discreet.isHelpCity(q)) Discreet.openHelpText(ctx)
        focus.clearFocus()
    }
    Box(Modifier.fillMaxSize().background(NotePaper)) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
            item {
                Text("Notes", color = NoteInk, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
                Row(Modifier.fillMaxWidth().background(NotePaperField, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("⌕", color = NoteInkSoft, fontSize = 18.sp); Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search", color = NoteInkSoft, fontSize = 17.sp)
                        BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = NoteInk, fontSize = 17.sp),
                            cursorBrush = SolidColor(NoteInk), modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                            keyboardActions = KeyboardActions(onSearch = { search() }))
                    }
                    if (query.isNotEmpty()) Text("✕", color = NoteInkSoft, fontSize = 15.sp, modifier = Modifier.clickable { query = "" })
                }
                Spacer(Modifier.height(14.dp))
                if (shown.isEmpty()) Text(if (q.isEmpty()) "No notes" else "No results", color = NoteInkSoft, fontSize = 15.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 40.dp))
            }
            itemsIndexed(shown, key = { _, n -> n.id }) { i, n ->
                val shape = when {
                    shown.size == 1 -> RoundedCornerShape(12.dp)
                    i == 0 -> RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                    i == shown.size - 1 -> RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
                    else -> RoundedCornerShape(0.dp)
                }
                Column(Modifier.fillMaxWidth().background(Color.White, shape).clickable { open = n }) {
                    if (i > 0) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.08f)))
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                        Text(n.title.ifBlank { "New note" }, color = NoteInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(DecoyNotes.whenText(n.at), color = NoteInkSoft, fontSize = 14.sp)
                            Text(n.body.lineSequence().firstOrNull()?.ifBlank { null } ?: "No additional text", color = NoteInkSoft, fontSize = 14.sp, maxLines = 1)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(100.dp)) }
        }
        Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).size(56.dp).background(PadYellow, RoundedCornerShape(16.dp))
            .clickable { open = DecoyNote(title = "", body = "", at = System.currentTimeMillis()) }, contentAlignment = Alignment.Center) {
            Text("+", color = NoteInk, fontSize = 28.sp)
        }
    }
}

/** One note: title line, then the text. Done (or back) saves it. */
@Composable
private fun NoteEditor(start: DecoyNote, onDone: (DecoyNote) -> Unit) {
    var title by remember { mutableStateOf(start.title) }
    var text by remember { mutableStateOf(start.body) }
    fun done() {
        val changed = title != start.title || text != start.body
        onDone(start.copy(title = title, body = text, at = if (changed) System.currentTimeMillis() else start.at))
    }
    BackHandler { done() }
    Column(Modifier.fillMaxSize().background(NotePaper).statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Text("‹ Notes", color = NoteInk, fontSize = 17.sp, modifier = Modifier.clickable { done() })
            Spacer(Modifier.weight(1f))
            Text("Done", color = NoteInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { done() })
        }
        Box {
            if (title.isEmpty()) Text("Title", color = NoteInkSoft, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            BasicTextField(title, { title = it }, singleLine = true, cursorBrush = SolidColor(NoteInk),
                textStyle = TextStyle(color = NoteInk, fontSize = 26.sp, fontWeight = FontWeight.Bold), modifier = Modifier.fillMaxWidth())
        }
        Text(DecoyNotes.whenText(start.at), color = NoteInkSoft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
        BasicTextField(text, { text = it }, cursorBrush = SolidColor(NoteInk), textStyle = TextStyle(color = NoteInk, fontSize = 17.sp),
            modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

// ---- Calculator

/** The calculator's arithmetic, kept apart from the view (CalcTest). `typed` is the digits pressed
 *  since the last operator, "=" or AC: the only thing compared with the code, so "12+34=" never
 *  unlocks a code 1234. Same as Calc in Decoys.swift. */
data class Calc(val display: String = "0", val acc: Double? = null, val op: String? = null, val fresh: Boolean = true, val typed: String = "") {
    fun digit(c: String): Calc {
        if (c == ".") {
            val d = if (fresh) "0." else if (!display.contains('.')) "$display." else display
            return copy(display = d, fresh = false, typed = "")                // a code is digits only
        }
        val d = if (fresh || display == "0") c else if (display.length < 9) display + c else display
        return copy(display = d, fresh = false, typed = typed + c)
    }
    fun sign() = if (display == "0") this else copy(display = if (display.startsWith("-")) display.drop(1) else "-$display")
    fun percent() = copy(display = fmt((display.toDoubleOrNull() ?: 0.0) / 100), fresh = true, typed = "")
    fun operate(o: String): Calc {
        val base = if (!fresh || acc == null) apply() else this
        return base.copy(acc = base.display.toDoubleOrNull(), op = o, fresh = true, typed = "")
    }
    /** "=": the caller checks `typed` against the code first. */
    fun equals() = apply().copy(op = null, acc = null, fresh = true, typed = "")
    private fun apply(): Calc {
        val a = acc ?: return this; val o = op ?: return this; val b = display.toDoubleOrNull() ?: return this
        val r = when (o) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> if (b == 0.0) Double.NaN else a / b }
        return copy(display = fmt(r))
    }
    companion object {
        fun fmt(v: Double): String {
            if (!v.isFinite()) return "Error"
            if (v == Math.rint(v) && abs(v) < 1e9) return v.roundToLong().toString()
            val s = String.format(java.util.Locale.US, "%.8g", v)
            return if (s.contains('e')) s else s.trimEnd('0').trimEnd('.')
        }
    }
}

@Composable
fun CalculatorDecoy() {
    var c by remember { mutableStateOf(Calc()) }
    val rows = listOf(listOf("AC", "±", "%", "÷"), listOf("7", "8", "9", "×"), listOf("4", "5", "6", "−"), listOf("1", "2", "3", "+"), listOf("0", ".", "="))
    fun press(k: String) {
        c = when (k) {
            "AC" -> Calc()
            "±" -> c.sign()
            "%" -> c.percent()
            "÷", "×", "−", "+" -> c.operate(k)
            "=" -> if (c.typed.isNotEmpty() && Discreet.unlock(c.typed)) Calc() else c.equals()
            else -> c.digit(k)
        }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF1C1C1E)).statusBarsPadding().navigationBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.weight(1f))
        Text(c.display, color = Color.White, fontSize = if (c.display.length > 7) 52.sp else 76.sp, fontWeight = FontWeight.Light,
            maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { k ->
                    val isOp = k in listOf("÷", "×", "−", "+", "="); val isFn = k in listOf("AC", "±", "%")
                    val bg = if (isOp) Color(0xFFF2A33A) else if (isFn) Color(0xFF9E9E9E) else Color(0xFF383838)
                    Box(Modifier.weight(if (k == "0") 2.15f else 1f).aspectRatio(if (k == "0") 2.15f else 1f)
                        .background(bg, RoundedCornerShape(22.dp)).clickable { press(k) }, contentAlignment = Alignment.Center) {
                        Text(k, color = if (isFn) Color.Black else Color.White, fontSize = 30.sp, fontWeight = if (isFn) FontWeight.Medium else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- SOS in disguise (2026-12-06)
/** The board's SOS countdown while discreet mode is on (Aaron, 2026-12-06): someone looking at the
 *  phone sees the disguise's own alert, not "Your board asked for help". Same countdown and the
 *  same outcome as SosOverlay: Dismiss = Cancel, Open = go now, and at 0 the call or text opens. */
@Composable
fun DisguisedSos(left: Int, hasNumber: Boolean, onCancel: () -> Unit, onGo: () -> Unit) {
    val g by Discreet.disguise.collectAsStateWithLifecycle()
    val line = if (!hasNumber) "Nothing new." else if (g == Disguise.WEATHER) "Severe weather near you. Updating in $left s." else "Due in $left s."
    BackHandler { onCancel() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f)).clickable(enabled = false) {}) {
        Column(Modifier.statusBarsPadding().padding(10.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(20.dp))
            .background(Color.White, RoundedCornerShape(20.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).background(Color(0xFFEBEBEB), RoundedCornerShape(5.dp)), contentAlignment = Alignment.Center) { Ico(g.ic, Color.Black, 14.dp) }
                Spacer(Modifier.width(8.dp))
                Text(g.title.uppercase(), color = Color.Gray, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("now", color = Color.Gray, fontSize = 13.sp)
            }
            Text(g.alert.first, color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(line, color = Color.Black, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Dismiss", color = Color.Black, fontSize = 16.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).background(Color(0xFFE6E6E6), RoundedCornerShape(12.dp)).clickable { onCancel() }.padding(vertical = 10.dp))
                if (hasNumber) Text("Open", color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).background(Color(0xFFE6E6E6), RoundedCornerShape(12.dp)).clickable { onGo() }.padding(vertical = 10.dp))
            }
        }
    }
}
