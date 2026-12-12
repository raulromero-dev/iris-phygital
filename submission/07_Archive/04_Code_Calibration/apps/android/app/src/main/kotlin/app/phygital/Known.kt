package app.phygital

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// "My devices": addresses the user has marked as their own (Aaron, 2026-11-22).
// App only, on purpose: the list lives in the phone's files dir and is never sent
// to the board, because the Bluetooth link has no pairing yet and anyone could
// otherwise add their own tracker to the board's list and hide it.
// The board still hears and reports these devices; the app only moves them out of
// "Around you", out of the alert and out of the evidence log. They stay visible in
// the "Mine" list (never hidden silently), so a tracker someone added there by
// hand can still be seen.
// Trackers that change their address (AirTag, SmartTag, Find Hub tags: about every
// 15 min) cannot be remembered for good: the entry matches until the address
// rotates, then the tag shows up again (its owner state usually keeps it quiet
// while the owner's phone is near). Such entries are dropped after a day unheard.
data class Known(val mac: String, val radio: Char, val label: String, val kind: String, val added: Long, val lastSeen: Long) {
    val rotates get() = rotating(radio, kind)
    fun json(): JSONObject = JSONObject().put("mac", mac).put("radio", radio.toString()).put("label", label)
        .put("kind", kind).put("added", added).put("lastSeen", lastSeen)
    companion object {
        fun parse(o: JSONObject): Known? = runCatching {
            Known(o.getString("mac"), o.getString("radio").first(), o.getString("label"), o.optString("kind"),
                o.getLong("added"), o.optLong("lastSeen", o.getLong("added")))
        }.getOrNull()
        // tracker types whose Bluetooth address rotates (names come from the board's classifyTag())
        fun rotating(radio: Char, kind: String) = radio == 'B' &&
            listOf("airtag", "find my", "smarttag", "find hub").any { kind.lowercase().contains(it) }
    }
}

object KnownDevices {
    private const val FORGET_MS = 24 * 3600_000L   // rotating tags: drop an entry not heard for a day
    val list = MutableStateFlow<List<Known>>(emptyList())
    private var file: File? = null

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "known.json")
        list.value = file?.takeIf { it.exists() }?.readText()?.let { t ->
            runCatching { JSONArray(t).let { a -> (0 until a.length()).mapNotNull { Known.parse(a.getJSONObject(it)) } } }.getOrNull()
        } ?: emptyList()
        prune()
    }

    fun key(mac: String, radio: Char) = "$radio$mac".uppercase()
    fun isKnown(c: Cand) = list.value.any { key(it.mac, it.radio) == key(c.mac, c.radio) }
    fun labelOf(c: Cand) = list.value.firstOrNull { key(it.mac, it.radio) == key(c.mac, c.radio) }?.label

    fun add(c: Cand, label: String) {
        val now = System.currentTimeMillis()
        list.value = list.value.filterNot { key(it.mac, it.radio) == key(c.mac, c.radio) } +
            Known(c.mac, c.radio, label.ifBlank { c.name }, c.name, now, now)
        save()
    }

    // by key, not identity: onBatch() replaces entries (lastSeen), so the copy a dialog holds goes stale
    fun rename(k: Known, label: String) {
        list.value = list.value.map { if (key(it.mac, it.radio) == key(k.mac, k.radio)) it.copy(label = label.ifBlank { it.kind }) else it }; save()
    }
    fun remove(k: Known) { list.value = list.value.filterNot { key(it.mac, it.radio) == key(k.mac, k.radio) }; save() }

    // each DEV batch: refresh lastSeen so rotating entries are only forgotten once really gone
    fun onBatch(cands: List<Cand>) {
        val now = System.currentTimeMillis()
        val heard = cands.map { key(it.mac, it.radio) }.toSet()
        if (list.value.none { key(it.mac, it.radio) in heard }) return
        list.value = list.value.map { if (key(it.mac, it.radio) in heard) it.copy(lastSeen = now) else it }
        save()
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        val keep = list.value.filter { !it.rotates || now - it.lastSeen < FORGET_MS }
        if (keep.size != list.value.size) { list.value = keep; save() }
    }

    private fun save() { file?.writeText(JSONArray(list.value.map { it.json() }).toString()) }
}
