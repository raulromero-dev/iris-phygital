package app.phygital

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Detection history, kept on the phone only (files dir, one JSON object per line).
// A "sweep" is one connected session with the companion. A device is logged once per
// sweep, the first time it is heard at or above the suspect threshold; a strong heat
// verdict is logged once per minute. Nothing leaves the phone unless the user exports it.
// found (2026-11-30, the team's flow chart: Locate → Signal found → Mark as threat → recorded in
// the log): "locate" or "hand" when the user said they found it; null for the automatic entries.
// Optional in the JSON, so older log lines still parse.
data class Entry(val at: Long, val kind: String, val name: String, val mac: String, val weight: Int, val rssi: Int,
                 val room: String, val sweep: Long, val found: String? = null) {
    val risk get() = riskOf(weight)
    fun json(): String = JSONObject().put("at", at).put("kind", kind).put("name", name).put("mac", mac)
        .put("weight", weight).put("rssi", rssi).put("room", room).put("sweep", sweep)
        .apply { if (found != null) put("found", found) }.toString()
    companion object {
        fun parse(s: String): Entry? = runCatching {
            val o = JSONObject(s)
            Entry(o.getLong("at"), o.getString("kind"), o.getString("name"), o.getString("mac"), o.getInt("weight"),
                o.getInt("rssi"), o.optString("room"), o.getLong("sweep"), o.optString("found").ifBlank { null })
        }.getOrNull()
    }
}

object Log {
    const val SUSPECT = 30                      // same as VENDOR_ALERT_PCT on the board
    val entries = MutableStateFlow<List<Entry>>(emptyList())
    val sweeps = MutableStateFlow<List<Long>>(emptyList())
    private var dir: File? = null
    private var current = 0L
    private val seen = HashSet<String>()
    private var lastHeat = 0L

    fun init(ctx: Context) {
        dir = ctx.filesDir
        entries.value = File(ctx.filesDir, "log.jsonl").takeIf { it.exists() }?.readLines()?.mapNotNull(Entry::parse) ?: emptyList()
        sweeps.value = File(ctx.filesDir, "sweeps.txt").takeIf { it.exists() }?.readLines()?.mapNotNull { it.toLongOrNull() } ?: emptyList()
    }

    fun startSweep() {
        current = System.currentTimeMillis(); seen.clear(); lastHeat = 0
        sweeps.value = sweeps.value + current
        dir?.let { File(it, "sweeps.txt").appendText("$current\n") }
    }

    fun note(cands: List<Cand>, room: String) {
        if (current == 0L) return
        for (c in cands) {
            // devices the user marked as their own are not evidence (Known.kt)
            if (c.weight < SUSPECT || KnownDevices.isKnown(c) || !seen.add(c.mac + c.radio)) continue
            add(Entry(System.currentTimeMillis(), if (c.radio == 'W') "wifi" else "ble", c.name, c.mac, c.weight, c.rssi, room, current))
        }
    }

    fun noteHeat(d: Det, room: String) {
        if (current == 0L || d.heat < 2) return
        val now = System.currentTimeMillis()
        if (now - lastHeat < 60_000) return
        lastHeat = now
        add(Entry(now, "heat", "Warm spot · +${"%.1f".format(d.dc)} °C", "", 70, 0, room, current))
    }

    /** The user says they found this device (Locate's "Found it", or the manual check). Always
     *  logged, even if the automatic entry is already there: this one is the user's own word.
     *  The rule weight is the board's, unchanged. */
    fun markFound(mac: String, radio: Char, name: String, weight: Int, rssi: Int, room: String, how: String): Entry {
        val e = Entry(System.currentTimeMillis(), if (radio == 'W') "wifi" else "ble", name, mac, weight, rssi, room, current, how)
        add(e)
        return e
    }

    /** Undo for "Found it": removes that one entry and rewrites the file. */
    fun remove(e: Entry) {
        val i = entries.value.lastIndexOf(e)
        if (i < 0) return
        entries.value = entries.value.toMutableList().also { it.removeAt(i) }
        dir?.let { File(it, "log.jsonl").writeText(entries.value.joinToString("") { x -> x.json() + "\n" }) }
    }

    private fun add(e: Entry) {
        entries.value = entries.value + e
        dir?.let { File(it, "log.jsonl").appendText(e.json() + "\n") }
    }

    fun clear() {
        entries.value = emptyList(); sweeps.value = emptyList(); seen.clear()
        dir?.let { File(it, "log.jsonl").delete(); File(it, "sweeps.txt").delete() }
    }

    // Evidence export: one CSV with every logged reading, oldest first.
    fun csv(): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder("time,sweep_started,room,kind,name,address,rule_weight,risk,rssi_dbm,found_by_you\n")
        for (e in entries.value.sortedBy { it.at })
            sb.append(f.format(Date(e.at))).append(',').append(f.format(Date(e.sweep))).append(',').append(q(e.room)).append(',')
                .append(e.kind).append(',').append(q(e.name)).append(',').append(e.mac).append(',').append(e.weight).append(',')
                .append(e.risk.label).append(',').append(if (e.kind == "heat") "" else e.rssi.toString()).append(',')
                .append(e.found ?: "").append('\n')
        return sb.toString()
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
}
