import Foundation
import Observation

// Detection history, kept on the phone only (Application Support, one JSON object per
// line, not visible in Files). Port of app/…/Log.kt; named EvidenceLog because `Log`
// reads like os.Logger in Swift. A "sweep" is one tap of Start on Sweep (Draft 3, 2026-12-01;
// was: one connected session). A device is logged once per sweep, the first time it is heard at
// or above the suspect threshold; a strong heat verdict is logged once per minute. Nothing leaves
// the phone unless the user exports it.
// found: the user's own word, nil for the automatic entries:
//   "locate" / "hand"  found it (Locate, or the manual check) - entries from before Draft 3
//   "threat"           marked as a threat (Locate's Found it → Mark as threat, or the entry's Mark as found)
//   "dismissed"        dismissed (Sweep's swipe, Locate's Dismiss signal, the entry's Not a threat)
// Draft 3 also gives an entry the user's notes, photos (photos/ next to the log: IR glint, thermal
// spot, Take photo) and whether it goes into the evidence report. All optional in the JSON, so
// older lines decode, and written only when set, as Log.kt does.
struct Note: Codable, Equatable { let at: Int64; let text: String }

struct Entry: Codable, Equatable {
    let at: Int64; let kind: String; let name: String; let mac: String; let weight: Int; let rssi: Int
    let room: String; let sweep: Int64
    var found: String? = nil
    var notes: [Note] = []
    var photos: [String] = []
    var include = true
    var risk: Risk { riskOf(weight) }
    var id: String { "\(at)|\(mac)|\(kind)" }

    init(at: Int64, kind: String, name: String, mac: String, weight: Int, rssi: Int, room: String, sweep: Int64,
         found: String? = nil, notes: [Note] = [], photos: [String] = [], include: Bool = true) {
        self.at = at; self.kind = kind; self.name = name; self.mac = mac; self.weight = weight; self.rssi = rssi
        self.room = room; self.sweep = sweep; self.found = found; self.notes = notes; self.photos = photos; self.include = include
    }

    private enum K: String, CodingKey { case at, kind, name, mac, weight, rssi, room, sweep, found, notes, photos, include }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: K.self)
        at = try c.decode(Int64.self, forKey: .at); kind = try c.decode(String.self, forKey: .kind)
        name = try c.decode(String.self, forKey: .name); mac = try c.decode(String.self, forKey: .mac)
        weight = try c.decode(Int.self, forKey: .weight); rssi = try c.decode(Int.self, forKey: .rssi)
        room = try c.decodeIfPresent(String.self, forKey: .room) ?? ""; sweep = try c.decode(Int64.self, forKey: .sweep)
        found = try c.decodeIfPresent(String.self, forKey: .found).flatMap { $0.isEmpty ? nil : $0 }
        notes = try c.decodeIfPresent([Note].self, forKey: .notes) ?? []
        photos = try c.decodeIfPresent([String].self, forKey: .photos) ?? []
        include = try c.decodeIfPresent(Bool.self, forKey: .include) ?? true
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: K.self)
        try c.encode(at, forKey: .at); try c.encode(kind, forKey: .kind); try c.encode(name, forKey: .name)
        try c.encode(mac, forKey: .mac); try c.encode(weight, forKey: .weight); try c.encode(rssi, forKey: .rssi)
        try c.encode(room, forKey: .room); try c.encode(sweep, forKey: .sweep)
        try c.encodeIfPresent(found, forKey: .found)
        if !notes.isEmpty { try c.encode(notes, forKey: .notes) }
        if !photos.isEmpty { try c.encode(photos, forKey: .photos) }
        if !include { try c.encode(false, forKey: .include) }
    }
}

/// Application Support, excluded from iCloud/computer backups (2026-11-22): the
/// detection log and the "Mine" list (Known.swift) say where the user has been and
/// what they own, so they stay on this phone. Set on the folder, so it also covers
/// files rewritten atomically (a new file would lose a per-file flag).
func privateDataDir() -> URL {
    guard var dir = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
    else { return FileManager.default.temporaryDirectory }
    var v = URLResourceValues(); v.isExcludedFromBackup = true
    try? dir.setResourceValues(v)
    return dir
}

@Observable
final class EvidenceLog {
    static let shared = EvidenceLog()
    static let SUSPECT = 30                     // same as VENDOR_ALERT_PCT on the board

    var entries: [Entry] = []
    var sweeps: [Int64] = []
    @ObservationIgnored private let dir: URL
    @ObservationIgnored private var current: Int64 = 0
    @ObservationIgnored private var seen = Set<String>()
    @ObservationIgnored private var lastHeat: Int64 = 0

    private var logURL: URL { dir.appendingPathComponent("log.jsonl") }
    private var sweepsURL: URL { dir.appendingPathComponent("sweeps.txt") }

    init() {
        dir = privateDataDir()
        let dec = JSONDecoder()
        if let s = try? String(contentsOf: logURL, encoding: .utf8) {
            entries = s.split(separator: "\n").compactMap { try? dec.decode(Entry.self, from: Data($0.utf8)) }
        }
        if let s = try? String(contentsOf: sweepsURL, encoding: .utf8) {
            sweeps = s.split(separator: "\n").compactMap { Int64($0) }
        }
    }

    func startSweep() {
        current = nowMs(); seen.removeAll(); lastHeat = 0
        sweeps.append(current)
        append(sweepsURL, "\(current)\n")
    }

    func note(_ cands: [Cand], room: String) {
        if current == 0 { return }
        for c in cands {
            // devices the user marked as their own are not evidence (Known.swift)
            if c.weight < Self.SUSPECT || KnownDevices.shared.isKnown(c) || !seen.insert(c.mac + String(c.radio)).inserted { continue }
            add(Entry(at: nowMs(), kind: c.radio == "W" ? "wifi" : "ble", name: c.name, mac: c.mac, weight: c.weight,
                      rssi: c.rssi, room: room, sweep: current))
        }
    }

    func noteHeat(_ d: Det, room: String) {
        if current == 0 || d.heat < 2 { return }
        let now = nowMs()
        if now - lastHeat < 60_000 { return }
        lastHeat = now
        add(Entry(at: now, kind: "heat", name: "Warm spot · +\(String(format: "%.1f", d.dc)) °C", mac: "", weight: 70, rssi: 0,
                  room: room, sweep: current))
    }

    /// The user says they found this device (Locate's "Found it", or the manual check). Always
    /// logged, even if the automatic entry for it is already there: this one is the user's own
    /// word, and it carries where they were. The rule weight is the board's, unchanged.
    @discardableResult
    func markFound(mac: String, radio: Character, name: String, weight: Int, rssi: Int, room: String, how: String) -> Entry {
        let e = Entry(at: nowMs(), kind: radio == "W" ? "wifi" : "ble", name: name, mac: mac, weight: weight,
                      rssi: rssi, room: room, sweep: current, found: how)
        add(e)
        return e
    }

    /// Undo for "Found it" (2026-11-30): a slip is one tap to take back, so the log stays the
    /// user's own word. Removes that one entry and rewrites the file.
    func remove(_ e: Entry) {
        guard let i = entries.lastIndex(of: e) else { return }
        entries.remove(at: i)
        rewrite()
    }

    // ---- Draft 3 (2026-12-01), as Log.kt
    /// The sweep ended: nothing more is filed automatically until the next Start.
    func endSweep() { current = 0 }

    /// The latest entry for a device (its card on Locate, glint photos, Sweep's "View").
    func latestFor(_ mac: String) -> Entry? {
        entries.filter { $0.mac.caseInsensitiveCompare(mac) == .orderedSame }.max { $0.at < $1.at }
    }

    /// This device in each sweep it was heard in, oldest first: the entry screen's "Signal over sweeps".
    func sweepsFor(_ mac: String) -> [Entry] {
        let mine = entries.filter { $0.mac.caseInsensitiveCompare(mac) == .orderedSame && $0.kind != "heat" }
        return Dictionary(grouping: mine, by: \.sweep).values.compactMap { l in l.max { $0.rssi < $1.rssi } }.sorted { $0.at < $1.at }
    }

    /// Replaces one entry (notes, photos, include, found) and rewrites the file.
    @discardableResult
    func update(_ e: Entry, _ change: (inout Entry) -> Void) -> Entry {
        let i = entries.firstIndex { $0.id == e.id }
        var n = i.map { entries[$0] } ?? e
        change(&n)
        if let i { entries[i] = n } else { entries.append(n) }
        rewrite()
        return n
    }

    /// A photo file (photos/ beside the log, so kept out of backups and never in the photo
    /// library) the user took or saved from IR glint / thermal.
    func photoFile(_ name: String) -> URL {
        let d = dir.appendingPathComponent("photos")
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d.appendingPathComponent(name)
    }

    /// Something the phone itself found (an IR glint, a thermal spot): its own entry with the photo.
    @discardableResult
    func addFinding(kind: String, name: String, photo: String?, room: String) -> Entry {
        let e = Entry(at: nowMs(), kind: kind, name: name, mac: "", weight: 50, rssi: 0, room: room, sweep: current,
                      photos: photo.map { [$0] } ?? [])
        add(e)
        return e
    }

    /// The files Exporter's "Download my data" bundles: the log, the sweep list, the photo folder.
    var files: [URL] { [logURL, sweepsURL, dir.appendingPathComponent("photos")] }

    private func rewrite() {
        let enc = JSONEncoder()
        let body = entries.compactMap { try? enc.encode($0) }.map { String(decoding: $0, as: UTF8.self) + "\n" }.joined()
        try? body.write(to: logURL, atomically: true, encoding: .utf8)
    }

    private func add(_ e: Entry) {
        entries.append(e)
        if let d = try? JSONEncoder().encode(e) { append(logURL, String(decoding: d, as: UTF8.self) + "\n") }
    }

    private func append(_ url: URL, _ s: String) {
        if let h = try? FileHandle(forWritingTo: url) {
            h.seekToEndOfFile(); h.write(Data(s.utf8)); try? h.close()
        } else {
            try? s.write(to: url, atomically: true, encoding: .utf8)
        }
    }

    func clear() {
        entries = []; sweeps = []; seen.removeAll()
        try? FileManager.default.removeItem(at: logURL)
        try? FileManager.default.removeItem(at: sweepsURL)
        try? FileManager.default.removeItem(at: dir.appendingPathComponent("photos"))
    }

    // Evidence export: one CSV with every logged reading, oldest first.
    func csv() -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd HH:mm:ss"
        func t(_ ms: Int64) -> String { f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000)) }
        func q(_ s: String) -> String { "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" }
        var sb = "time,sweep_started,room,kind,name,address,rule_weight,risk,rssi_dbm,found_by_you\n"
        for e in entries.sorted(by: { $0.at < $1.at }) {
            sb += "\(t(e.at)),\(t(e.sweep)),\(q(e.room)),\(e.kind),\(q(e.name)),\(e.mac),\(e.weight),\(e.risk.label),\(e.kind == "heat" ? "" : String(e.rssi)),\(e.found ?? "")\n"
        }
        return sb
    }
}
