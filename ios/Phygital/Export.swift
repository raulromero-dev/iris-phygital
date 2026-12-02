import Foundation

// Exports (Draft 3 05-profile-export-sheet, 2026-12-01): a PDF evidence report, the CSV, or all the
// data as a ZIP. Files are made in tmp/exports/ and handed to the share sheet; nothing is uploaded.
// Only entries the user left "Include in evidence report" on go into the PDF and CSV. Port of
// app/…/Export.kt; the PDF drawing (UIKit) is in ExportPDF.swift.

enum Exporter {
    private static func stamp(_ pattern: String) -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = pattern
        return f.string(from: Date())
    }
    static func ts(_ ms: Int64) -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd HH:mm"
        return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
    }

    /// A fresh folder for this export (the last one's files are gone once shared).
    private static func out() -> URL {
        let d = FileManager.default.temporaryDirectory.appendingPathComponent("exports")
        try? FileManager.default.removeItem(at: d)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    static func entries(since: Int64) -> [Entry] {
        EvidenceLog.shared.entries.filter { $0.at >= since && $0.include }.sorted { $0.at < $1.at }
    }

    /// The files to share. days: how far back, 0 = all.
    static func build(days: Int64, pdf: Bool, csv: Bool, photos: Bool, notes: Bool) -> [URL] {
        let dir = out()
        let list = entries(since: days == 0 ? 0 : nowMs() - days * 86_400_000)
        let st = stamp("yyyyMMdd-HHmm")
        var files: [URL] = []
        if csv {
            let u = dir.appendingPathComponent("iris-log-\(st).csv")
            if (try? self.csv(list, notes: notes, photos: photos).write(to: u, atomically: true, encoding: .utf8)) != nil { files.append(u) }
        }
        if pdf {
            let u = dir.appendingPathComponent("iris-evidence-\(st).pdf")
            if evidencePDF(to: u, list: list, days: days, notes: notes, photos: photos) { files.append(u) }
        }
        return files
    }

    static func csv(_ list: [Entry], notes: Bool, photos: Bool) -> String {
        func q(_ s: String) -> String { "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" }
        var sb = "time,sweep_started,room,kind,name,address,rule_weight,risk,rssi_dbm,status" + (notes ? ",notes" : "") + (photos ? ",photos" : "") + "\n"
        for e in list {
            sb += "\(ts(e.at)),\(e.sweep > 0 ? ts(e.sweep) : ""),\(q(e.room)),\(e.kind),\(q(e.name)),\(e.mac),\(e.weight),\(e.risk.label),"
            sb += "\(e.rssi != 0 ? String(e.rssi) : ""),\(foundWord(e.found) ?? "")"
            if notes { sb += "," + q(e.notes.map(\.text).joined(separator: " | ")) }
            if photos { sb += "," + q(e.photos.joined(separator: " ")) }
            sb += "\n"
        }
        return sb
    }

    /// Everything Iris keeps on this phone about what it found: the log, the sweep list, the photos.
    /// (Android also adds its follow record, which the iPhone doesn't keep.) Zipped by Foundation's
    /// file coordinator, the one ZIP writer iOS ships.
    static func zip() -> URL? {
        let fm = FileManager.default
        let dir = out(), stage = dir.appendingPathComponent("iris-data")
        try? fm.createDirectory(at: stage, withIntermediateDirectories: true)
        for f in EvidenceLog.shared.files where fm.fileExists(atPath: f.path) {
            try? fm.copyItem(at: f, to: stage.appendingPathComponent(f.lastPathComponent))
        }
        let dest = dir.appendingPathComponent("iris-data-\(stamp("yyyyMMdd-HHmm")).zip")
        var err: NSError?
        var ok = false
        NSFileCoordinator().coordinate(readingItemAt: stage, options: .forUploading, error: &err) { tmp in
            ok = (try? fm.copyItem(at: tmp, to: dest)) != nil         // tmp is deleted when this returns
        }
        return ok ? dest : nil
    }
}
