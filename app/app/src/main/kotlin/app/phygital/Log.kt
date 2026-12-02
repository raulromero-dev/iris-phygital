package app.phygital

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Detection history, kept on the phone only (files dir, one JSON object per line).
// A "sweep" is one tap of Start on Sweep (Draft 3, 2026-12-01; was: one connected session). A device
// is logged once per sweep, the first time it is heard at or above the suspect threshold; a strong
// heat verdict is logged once per minute. Nothing leaves the phone unless the user exports it.
// found: the user's own word, null for the automatic entries:
//   "locate" / "hand"  found it (Locate, or the manual check) - entries from before Draft 3
//   "threat"           marked as a threat (Locate's Found it → Mark as threat, or the entry's Mark as found)
//   "dismissed"        dismissed (Sweep's swipe, Locate's Dismiss signal, the entry's Not a threat)
// Draft 3 also gives an entry the user's notes, photos (files/photos/, IR glint, thermal spot, Take
// photo) and whether it goes into the evidence report. All optional in the JSON, so older lines parse.
data class Note(val at: Long, val text: String)

data class Entry(val at: Long, val kind: String, val name: String, val mac: String, val weight: Int, val rssi: Int,
                 val room: String, val sweep: Long, val found: String? = null,
                 val notes: List<Note> = emptyList(), val photos: List<String> = emptyList(), val include: Boolean = true) {
    val risk get() = riskOf(weight)
    val id get() = "$at|$mac|$kind"
    fun json(): String = JSONObject().put("at", at).put("kind", kind).put("name", name).put("mac", mac)
        .put("weight", weight).put("rssi", rssi).put("room", room).put("sweep", sweep)
        .apply {
            if (found != null) put("found", found)
            if (notes.isNotEmpty()) put("notes", JSONArray(notes.map { JSONObject().put("at", it.at).put("text", it.text) }))
            if (photos.isNotEmpty()) put("photos", JSONArray(photos))
            if (!include) put("include", false)
        }.toString()
    companion object {
        fun parse(s: String): Entry? = runCatching {
            val o = JSONObject(s)
            Entry(o.getLong("at"), o.getString("kind"), o.getString("name"), o.getString("mac"), o.getInt("weight"),
                o.getInt("rssi"), o.optString("room"), o.getLong("sweep"), o.optString("found").ifBlank { null },
                o.optJSONArray("notes")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Note(it.getLong("at"), it.getString("text")) } } } ?: emptyList(),
                o.optJSONArray("photos")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                o.optBoolean("include", true))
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

    /** The sweep ended: nothing more is filed automatically until the next Start. */
    fun endSweep() { current = 0L }

    /** The latest entry for a device (its card on Locate, glint photos, Sweep's "View"). */
    fun latestFor(mac: String): Entry? = entries.value.filter { it.mac.equals(mac, true) }.maxByOrNull { it.at }

    /** This device in each sweep it was heard in, oldest first: the entry screen's "Signal over sweeps". */
    fun sweepsFor(mac: String): List<Entry> = entries.value.filter { it.mac.equals(mac, true) && it.kind != "heat" }
        .groupBy { it.sweep }.map { (_, l) -> l.maxBy { it.rssi } }.sortedBy { it.at }

    /** Replaces one entry (notes, photos, include, found) and rewrites the file. */
    fun update(e: Entry, change: (Entry) -> Entry): Entry {
        val i = entries.value.indexOfFirst { it.id == e.id }
        val n = change(if (i >= 0) entries.value[i] else e)
        entries.value = entries.value.toMutableList().also { if (i >= 0) it[i] = n else it.add(n) }
        rewrite()
        return n
    }

    /** A photo file (files/photos/) the user took or saved from IR glint / thermal. */
    fun photoFile(name: String): File? = dir?.let { File(File(it, "photos").apply { mkdirs() }, name) }

    /** Something the phone itself found (an IR glint, a thermal spot): its own entry with the photo. */
    fun addFinding(kind: String, name: String, photo: String?, room: String): Entry {
        val e = Entry(System.currentTimeMillis(), kind, name, "", 50, 0, room, current, null, emptyList(), listOfNotNull(photo))
        add(e)
        return e
    }

    private fun rewrite() { dir?.let { File(it, "log.jsonl").writeText(entries.value.joinToString("") { x -> x.json() + "\n" }) } }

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
        rewrite()
    }

    private fun add(e: Entry) {
        entries.value = entries.value + e
        dir?.let { File(it, "log.jsonl").appendText(e.json() + "\n") }
    }

    fun clear() {
        entries.value = emptyList(); sweeps.value = emptyList(); seen.clear()
        dir?.let { File(it, "log.jsonl").delete(); File(it, "sweeps.txt").delete(); File(it, "photos").deleteRecursively() }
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
