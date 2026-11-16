package app.phygital

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

// As little text as possible: a number, a word, a bar.

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .background(Color.White, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) { content() }
}

@Composable
fun Dot(color: Color, size: Int = 10) = Box(Modifier.size(size.dp).background(color, CircleShape))

@Composable
fun Bar(pct: Float, color: Color = Ink) {
    Box(Modifier.fillMaxWidth().height(10.dp).border(1.dp, Line, RoundedCornerShape(5.dp))) {
        Box(Modifier.fillMaxWidth(pct.coerceIn(0.02f, 1f)).height(10.dp).background(color, RoundedCornerShape(5.dp)))
    }
}

fun rssiPct(r: Int) = (r + 90) / 60f   // -90 empty .. -30 full, as on the board

// ---------------------------------------------------------------- home
@Composable
fun HomeScreen(onPair: () -> Unit, onStop: () -> Unit) {
    val link by AppState.link.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val cands by AppState.cands.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val alert = st?.wifiAlert == true || st?.tagAlert == true || (det?.heat ?: 0) >= 1

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("phygital", style = MaterialTheme.typography.displayLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(when (link) { LinkState.CONNECTED -> Mint; LinkState.SEARCHING -> Soft; else -> Line })
            Text(when (link) { LinkState.CONNECTED -> "paired"; LinkState.SEARCHING -> "looking…"; else -> "not paired" },
                style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.weight(1f))
            if (link == LinkState.OFF) OutlinedButton(onClick = onPair) { Text("pair") }
            else OutlinedButton(onClick = onStop) { Text("stop") }
        }
        Card {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (alert) "something's here" else if (link == LinkState.CONNECTED) "looks quiet" else "—",
                    style = MaterialTheme.typography.titleLarge, color = if (alert) Alert else Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Stat("wifi", cands.count { it.radio == 'W' && it.weight >= 30 }, st?.wifiAlert == true)
                    Stat("tags", cands.count { it.radio == 'B' && it.weight >= 30 }, st?.tagAlert == true)
                    Stat("heat", if ((det?.heat ?: 0) >= 1) 1 else 0, (det?.heat ?: 0) >= 1, st?.thermal == false)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("debug", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(8.dp))
            Switch(checked = debug, onCheckedChange = { AppState.debug.value = it })
        }
    }
}

@Composable
fun Stat(label: String, n: Int, hot: Boolean, missing: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (missing) "·" else "$n", fontSize = 30.sp, color = if (hot) Alert else Ink, fontFamily = FontFamily.Cursive)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

// ---------------------------------------------------------------- devices
@Composable
fun DevicesScreen(onPick: (Cand?) -> Unit) {
    val all by AppState.cands.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    // below the suspect threshold (30: generic chips, tags next to their owner) only in debug
    val cands = if (debug) all else all.filter { it.weight >= 30 }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("around you", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            if (st?.mode == "fixed") OutlinedButton(onClick = { onPick(null) }) { Text("auto") }
        }
        if (cands.isEmpty()) Text("nothing yet", style = MaterialTheme.typography.labelSmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cands, key = { it.mac + it.radio }) { c ->
                val selected = st?.mac == c.mac
                Box(Modifier.clickable { onPick(c) }) {
                    Card(Modifier.then(if (selected) Modifier.border(2.dp, Ink, RoundedCornerShape(16.dp)) else Modifier)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (c.radio == 'W') "wifi" else "bt", style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.border(1.dp, Line, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
                                Text(c.name, style = MaterialTheme.typography.bodyMedium, color = if (c.weight >= 30) Ink else Faint)
                                Spacer(Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    repeat(5) { i -> Dot(if (c.weight > i * 20) Ink else Line, 7) }
                                }
                            }
                            Bar(rssiPct(c.rssi), if (c.weight >= 30) Ink else Soft)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- locate
@Composable
fun LocateScreen(onSound: (Boolean) -> Unit) {
    val loc by AppState.loc.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    var hist by remember { mutableStateOf(listOf<Int>()) }
    val fused = loc?.fused
    if (fused != null && (hist.lastOrNull() != fused)) hist = (hist + fused).takeLast(8)
    val trend = if (hist.size >= 6) hist.takeLast(3).average() - hist.dropLast(3).takeLast(3).average() else 0.0

    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(st?.name?.ifBlank { null } ?: "pick a device", style = MaterialTheme.typography.titleLarge)
        Text(st?.mode ?: "", style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(10.dp))
        Text(if (fused != null) "$fused" else "…", fontSize = 96.sp, fontFamily = FontFamily.Cursive,
            color = if (fused != null && fused > -55) Alert else Ink)
        Text(when {
            fused == null -> if (st?.mac?.isNotBlank() == true && st?.mac != "-") "lost" else ""
            trend > 1.5 -> "warmer ↑"
            trend < -1.5 -> "colder ↓"
            else -> loc?.label?.lowercase() ?: ""
        }, style = MaterialTheme.typography.titleMedium, color = if (trend > 1.5) Alert else Ink)
        Bar(fused?.let { rssiPct(it) } ?: 0f, if (fused != null && fused > -55) Alert else Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text("wifi ${loc?.wifi ?: "–"}", style = MaterialTheme.typography.labelSmall)
            Text("bt ${loc?.ble ?: "–"}", style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("sound", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(8.dp))
            Switch(checked = st?.sound ?: true, onCheckedChange = onSound)
        }
    }
}

// ---------------------------------------------------------------- heat
private val STOPS = listOf(
    0f to Color(0xFF1B0C41), 0.25f to Color(0xFF781C6D), 0.5f to Color(0xFFCF4446),
    0.75f to Color(0xFFF99E1B), 1f to Color(0xFFFCFFA4),
)

fun heat(v: Float): Color {
    val x = v.coerceIn(0f, 1f)
    for (i in 1 until STOPS.size) if (x <= STOPS[i].first) {
        val (a, ca) = STOPS[i - 1]; val (b, cb) = STOPS[i]
        val t = (x - a) / (b - a)
        return Color(ca.red + (cb.red - ca.red) * t, ca.green + (cb.green - ca.green) * t, ca.blue + (cb.blue - ca.blue) * t)
    }
    return STOPS.last().second
}

@Composable
fun HeatScreen() {
    val frame by AppState.frame.collectAsStateWithLifecycle()
    val det by AppState.det.collectAsStateWithLifecycle()
    val st by AppState.status.collectAsStateWithLifecycle()
    val debug by AppState.debug.collectAsStateWithLifecycle()
    val fps by AppState.fps.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("heat", style = MaterialTheme.typography.titleLarge)
        val f = frame
        if (f == null) {
            Text(if (st?.thermal == false) "no camera" else "…", style = MaterialTheme.typography.labelSmall)
        } else {
            val lo = f.min(); val hi = f.max(); val span = maxOf(hi - lo, 0.5f)
            Canvas(Modifier.fillMaxWidth().aspectRatio(W / H.toFloat()).border(1.dp, Line, RoundedCornerShape(12.dp))) {
                val cw = size.width / W; val ch = size.height / H
                for (y in 0 until H) for (x in 0 until W)
                    drawRect(heat((f[y * W + x] - lo) / span), Offset(x * cw, y * ch), Size(cw + 1, ch + 1))
                val d = det
                if (d != null && d.x >= 0 && System.currentTimeMillis() - d.at < 3000)
                    drawCircle(Color.White, cw * 2.5f, Offset((d.x + 0.5f) * cw, (d.y + 0.5f) * ch), style = Stroke(3f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                // one verdict for the user; the three methods behind it only in debug
                Flag(if ((det?.heat ?: 0) >= 2) "heat · strong" else "heat", (det?.heat ?: 0) >= 1)
                if (debug) { Flag("R", det?.r); Flag("A", det?.a); Flag("S", det?.s) }
                Spacer(Modifier.weight(1f))
                Text("${"%.1f".format(lo)}°  ${"%.1f".format(hi)}°", style = MaterialTheme.typography.labelSmall)
            }
            if (det?.x != null && det!!.x >= 0) Text("+${"%.1f".format(det!!.dc)}°", style = MaterialTheme.typography.titleMedium)
            if (debug) Text("${"%.1f".format(fps)} fps", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun Flag(name: String, on: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Dot(if (on == true) Alert else if (on == null) Line else Mint)
        Text(name, style = MaterialTheme.typography.labelSmall)
    }
}

// ---------------------------------------------------------------- debug
@Composable
fun DebugScreen(onConnect: () -> Unit, onSend: (String) -> Unit) {
    val lines by AppState.lines.collectAsStateWithLifecycle()
    val transport by AppState.transport.collectAsStateWithLifecycle()
    val host by AppState.bridgeHost.collectAsStateWithLifecycle()
    val runSpire by AppState.runSpire.collectAsStateWithLifecycle()
    val info by AppState.info.collectAsStateWithLifecycle()
    var cmd by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("debug", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("ble", "usb", "bridge").forEach { t ->
                OutlinedButton(onClick = { AppState.transport.value = t },
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (transport == t) Ink else Line)) { Text(t) }
            }
            OutlinedButton(onClick = onConnect) { Text("connect") }
        }
        if (transport == "bridge") OutlinedTextField(host, { AppState.bridgeHost.value = it }, label = { Text("laptop host:port") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("S model (internal only)", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(8.dp)); Switch(checked = runSpire, onCheckedChange = { AppState.runSpire.value = it })
        }
        Text(info, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(cmd, { cmd = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("command") })
            OutlinedButton(onClick = { if (cmd.isNotBlank()) { onSend(cmd.trim()); cmd = "" } }) { Text("send") }
        }
        LazyColumn(Modifier.weight(1f).border(1.dp, Line, RoundedCornerShape(12.dp)).padding(8.dp), reverseLayout = true) {
            items(lines.asReversed()) { Text(it, fontSize = 11.sp, color = Faint, fontFamily = FontFamily.Monospace) }
        }
    }
}
