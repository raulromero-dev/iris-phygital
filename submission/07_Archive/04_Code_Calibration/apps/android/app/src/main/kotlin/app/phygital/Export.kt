package app.phygital

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Exports (Draft 3 05-profile-export-sheet, 2026-12-01): a PDF evidence report, the CSV, or all the
// data as a ZIP. Files are made in cache/exports/ and handed to the share sheet; nothing is uploaded.
// Only entries the user left "Include in evidence report" on go into the PDF and CSV. Port: Export.swift.

object Exporter {
    private val TS = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    private val FILE_TS = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)

    private fun out(ctx: Context): File = File(ctx.cacheDir, "exports").apply { deleteRecursively(); mkdirs() }

    fun entries(sinceMs: Long): List<Entry> = Log.entries.value.filter { it.at >= sinceMs && it.include }.sortedBy { it.at }

    /** The files to share. range: days back, 0 = all. */
    fun build(ctx: Context, days: Long, pdf: Boolean, csv: Boolean, photos: Boolean, notes: Boolean): List<File> {
        val dir = out(ctx)
        val since = if (days == 0L) 0L else System.currentTimeMillis() - days * 86_400_000L
        val list = entries(since)
        val stamp = FILE_TS.format(Date())
        val files = ArrayList<File>()
        if (csv) files += File(dir, "iris-log-$stamp.csv").apply { writeText(csv(list, notes, photos)) }
        if (pdf) files += File(dir, "iris-evidence-$stamp.pdf").also { pdf(it, list, days, notes, photos) }
        return files
    }

    fun csv(list: List<Entry>, notes: Boolean, photos: Boolean): String {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("time,sweep_started,room,kind,name,address,rule_weight,risk,rssi_dbm,status" +
            (if (notes) ",notes" else "") + (if (photos) ",photos" else "") + "\n")
        for (e in list) {
            sb.append(TS.format(Date(e.at))).append(',').append(if (e.sweep > 0) TS.format(Date(e.sweep)) else "").append(',').append(q(e.room)).append(',')
                .append(e.kind).append(',').append(q(e.name)).append(',').append(e.mac).append(',').append(e.weight).append(',')
                .append(e.risk.label).append(',').append(if (e.rssi != 0) e.rssi.toString() else "").append(',').append(foundWord(e.found) ?: "")
            if (notes) sb.append(',').append(q(e.notes.joinToString(" | ") { it.text }))
            if (photos) sb.append(',').append(q(e.photos.joinToString(" ")))
            sb.append('\n')
        }
        return sb.toString()
    }

    /** A4 pages: summary, timeline (with notes), then one photo per half page. Plain and printable. */
    private fun pdf(f: File, list: List<Entry>, days: Long, notes: Boolean, photos: Boolean) {
        val doc = PdfDocument()
        val W = 595; val H = 842; val M = 48
        val title = Paint().apply { textSize = 22f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val head = Paint().apply { textSize = 12f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val body = Paint().apply { textSize = 10.5f }
        val small = Paint().apply { textSize = 9f; color = 0xFF555555.toInt() }
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create())
        var y = M.toFloat()
        fun newPage() { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create()); y = M.toFloat() }
        fun line(t: String, p: Paint, gap: Float = 6f) {
            if (y > H - M) newPage()
            page.canvas.drawText(t, M.toFloat(), y + p.textSize, p); y += p.textSize + gap
        }
        fun wrap(t: String, p: Paint) {
            val words = t.split(' '); var cur = ""
            for (w in words) { val nx = if (cur.isEmpty()) w else "$cur $w"; if (p.measureText(nx) > W - 2 * M) { line(cur, p, 3f); cur = w } else cur = nx }
            if (cur.isNotEmpty()) line(cur, p, 3f)
        }
        line("Iris evidence report", title, 10f)
        line("Made ${TS.format(Date())} on this phone · ${if (days == 0L) "all entries" else "last $days day${if (days == 1L) "" else "s"}"}", small, 14f)
        line("Summary", head)
        line("${list.size} entries · ${list.count { it.risk == Risk.HIGH }} high risk · ${list.count { it.found == "threat" }} marked as threat · " +
            "${list.sumOf { it.photos.size }} photos", body, 4f)
        wrap("Each entry is a lead: a device whose radio, name or heat looked like a camera or tracker, at the time and place shown. " +
            "It is not proof by itself. Photos and notes are the user's own.", small)
        y += 10
        line("Timeline", head)
        for (e in list) {
            line("${TS.format(Date(e.at))} · ${e.room} · ${e.risk.label} risk", small, 2f)
            line("${e.name} (${entryRadio(e)})${if (e.mac.isNotBlank()) " · ${e.mac}" else ""}${if (e.rssi != 0) " · ${e.rssi} dBm" else ""}" +
                (foundWord(e.found)?.let { " · $it" } ?: ""), body, 2f)
            if (notes) e.notes.forEach { wrap("Note (${TS.format(Date(it.at))}): ${it.text}", small) }
            y += 6
        }
        if (photos) for (e in list) for (pf in photoFiles(e)) {
            val bmp = BitmapFactory.decodeFile(pf.path, BitmapFactory.Options().apply { inSampleSize = 2 }) ?: continue
            val maxW = W - 2 * M; val maxH = (H - 2 * M) / 2 - 30
            val s = minOf(maxW / bmp.width.toFloat(), maxH / bmp.height.toFloat())
            val dw = (bmp.width * s).toInt(); val dh = (bmp.height * s).toInt()
            if (y + dh + 30 > H - M) newPage()
            page.canvas.drawBitmap(bmp, null, Rect(M, y.toInt(), M + dw, y.toInt() + dh), null)
            y += dh + 4
            line("${e.name} · photo ${TS.format(Date(pf.lastModified()))} · ${e.room}", small, 16f)
        }
        doc.finishPage(page)
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    /** Everything Iris keeps on this phone: the log, its photos, the follow record. */
    fun zip(ctx: Context): File {
        val z = File(out(ctx), "iris-data-${FILE_TS.format(Date())}.zip")
        ZipOutputStream(z.outputStream()).use { zo ->
            fun add(f: File, name: String) { if (f.isFile) { zo.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(zo) }; zo.closeEntry() } }
            add(File(ctx.filesDir, "log.jsonl"), "log.jsonl")
            add(File(ctx.filesDir, "sweeps.txt"), "sweeps.txt")
            File(ctx.filesDir, "photos").listFiles()?.forEach { add(it, "photos/${it.name}") }
            File(ctx.filesDir, "follow").listFiles()?.forEach { add(it, "follow/${it.name}") }
        }
        return z
    }
}
