import Foundation

// The follow check's memory: port of app/…/FollowBook.kt (Android 2026-12-01, iPhone 2026-12-04).
// No UIKit or CoreLocation here, like the Kotlin file (which runs in JVM unit tests).
//
// A tracker's sightings (one every 5 s) are folded into spans: a span grows while sightings keep
// coming within 60 s at the same stop, and a new one starts when the gap is longer or the stop
// changes. A stop change within 60 s starts the new span where the old one ended, so no time is
// lost. Time with you is the sum of span lengths, stops are the distinct stop ids of its spans:
// the same numbers the old in-memory hit list gave, from a few rows per tracker per place, so a
// 60-day record (14 until 2026-12-06) fits on disk.

struct FollowSpan: Equatable { var start: Double; var end: Double; var stop: Int? }

enum FollowLevel: Int, Comparable { case none, note, warning
    static func < (a: Self, b: Self) -> Bool { a.rawValue < b.rawValue } }

struct FollowPreset: Equatable {
    let name: String
    let stopDwellS: Double, stopRadiusM: Double, windowS: Double
    let awayTimeS: Double, awayStops: Int        // warning
    let tagTimeS: Double, tagStops: Int          // note
    // Numbers unchanged from Aaron's decisions (docs/FUSION.md §5b, 2026-11-22).
    static let normal = FollowPreset(name: "Normal", stopDwellS: 180, stopRadiusM: 100, windowS: 3 * 3600,
                                     awayTimeS: 30 * 60, awayStops: 3, tagTimeS: 60 * 60, tagStops: 4)
    static let demo = FollowPreset(name: "Demo", stopDwellS: 20, stopRadiusM: 15, windowS: 600,
                                   awayTimeS: 120, awayStops: 3, tagTimeS: 120, tagStops: 3)
}

struct FollowTrack: Identifiable {
    let mac: String, kind: String, name: String, rssi: Int, lastSeen: Double
    // inside the preset's window: what the rule looks at
    var timeWithS: Double = 0, stops = 0, level = FollowLevel.none
    // over the whole record (Normal keeps 60 days since 2026-12-06): History and the Log, not part of the rule
    var totalS: Double = 0, totalStops = 0, days = 0
    var spans: [FollowSpan] = []                 // the record's spans, oldest first (the Log's day dots)
    var id: String { mac }
}

final class FollowBook {
    final class Entry { var kind: String, name: String, rssi: Int, lastSeen: Double; var spans: [FollowSpan] = []
        init(_ kind: String, _ name: String, _ rssi: Int, _ lastSeen: Double) { self.kind = kind; self.name = name; self.rssi = rssi; self.lastSeen = lastSeen } }

    let gapS: Double
    private(set) var entries: [String: Entry] = [:]
    init(gapS: Double = 60) { self.gapS = gapS }

    /// One sighting. Returns the span this sighting closed, if any, so the caller can save it.
    @discardableResult
    func hit(mac: String, kind: String, name: String, rssi: Int, t: Double, stop: Int?) -> FollowSpan? {
        let e = entries[mac] ?? { let n = Entry(kind, name, rssi, t); entries[mac] = n; return n }()
        e.kind = kind; e.name = name; e.rssi = rssi; e.lastSeen = t
        guard let last = e.spans.last else { e.spans.append(FollowSpan(start: t, end: t, stop: stop)); return nil }
        let gap = t - last.end
        if gap <= gapS && last.stop == stop { e.spans[e.spans.count - 1].end = t; return nil }
        if gap <= gapS { e.spans.append(FollowSpan(start: last.end, end: t, stop: stop)); return last }   // contiguous: keep the time
        e.spans.append(FollowSpan(start: t, end: t, stop: stop)); return last
    }

    /// Loads a saved span (closed or the last open one). Overlapping copies of the same span, which a
    /// crash between appending a closed span and rewriting the open ones can leave, merge by start.
    func load(mac: String, kind: String, name: String, rssi: Int, _ s: FollowSpan) {
        let e = entries[mac] ?? { let n = Entry(kind, name, rssi, s.end); entries[mac] = n; return n }()
        if s.end >= e.lastSeen { e.kind = kind; e.name = name; e.rssi = rssi; e.lastSeen = s.end }
        if let i = e.spans.firstIndex(where: { $0.start == s.start }) { if s.end > e.spans[i].end { e.spans[i] = s } }
        else { e.spans.append(s) }
        e.spans.sort { $0.start < $1.start }
    }

    /// The open (latest) span of every tracker, for the periodic save.
    func openSpans() -> [(String, FollowSpan)] { entries.compactMap { m, e in e.spans.last.map { (m, $0) } } }

    /// Drops everything that ended before `from` (the record keeps 60 days since 2026-12-06).
    func prune(_ from: Double) {
        for (m, e) in entries { e.spans.removeAll { $0.end < from }; if e.spans.isEmpty { entries[m] = nil } }
    }

    /// Applies the rule in the window [now - windowS, now]. `day` maps a time to a calendar day id
    /// (local time zone, from the caller), so the record can say "seen on 3 days".
    func evaluate(now: Double, _ p: FollowPreset, day: (Double) -> Int = { Int($0 / 86400) }) -> [FollowTrack] {
        let from = now - p.windowS
        return entries.compactMap { mac, e in
            guard !e.spans.isEmpty else { return nil }
            var time = 0.0, stops = Set<Int>(), total = 0.0, allStops = Set<Int>(), days = Set<Int>()
            for s in e.spans {
                total += s.end - s.start; if let st = s.stop { allStops.insert(st) }; days.insert(day(s.start)); days.insert(day(s.end))
                if s.end < from { continue }
                time += s.end - max(s.start, from); if let st = s.stop { stops.insert(st) }
            }
            let away = e.kind == "away"
            let (needT, needS) = away ? (p.awayTimeS, p.awayStops) : (p.tagTimeS, p.tagStops)
            let level: FollowLevel = time >= needT && stops.count >= needS ? (away ? .warning : .note) : .none
            return FollowTrack(mac: mac, kind: e.kind, name: e.name, rssi: e.rssi, lastSeen: e.lastSeen,
                               timeWithS: time, stops: stops.count, level: level,
                               totalS: total, totalStops: allStops.count, days: days.count, spans: e.spans)
        }
    }
}
