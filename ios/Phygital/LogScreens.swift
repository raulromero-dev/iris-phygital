import SwiftUI

// ---------------------------------------------------------------- log (Draft 3, 2026-12-01)
// Frames 03-log-7d and 03b-log-entry-signal-bars (option E1 of three). Everything stays on the phone.
// Port of app/…/LogScreens.kt. Since 2026-12-04 the follow check's record (Follow.swift; 60 days
// since 2026-12-06, was 14) feeds the Log on the iPhone too: the "Often seen with you" summary for
// the chosen window, and its trackers join "Seen with you" with their time with you.
// Draft 4 (2026-12-06, frames f19–f22 in docs/design/draft4-2026-12-05/): each window has its own
// view: 24 h a time-of-day strip, 7 days the day dots, 30 days a tick per day and the usual times,
// All the top tracker's days per week and its stops.

private let WINDOWS: [(String, Int64)] = [("24 h", 1), ("7 days", 7), ("30 days", 30), ("All", 0)]

func fmtTime(_ pattern: String, _ ms: Int64) -> String {
    let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = pattern
    return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
}
private func time(_ ms: Int64) -> String { fmtTime("h:mm a", ms) }
private func day(_ ms: Int64) -> String { fmtTime("EEE, MMM d", ms) }

func entryIcon(_ e: Entry) -> Ic {
    switch e.kind {
    case "wifi": return DeviceGuide.of(Cand(mac: e.mac, radio: "W", rssi: e.rssi, weight: e.weight, age: 0, name: e.name))?.camera == true || e.weight >= 70 ? .camera : .wifi
    case "ble": return .bt
    case "heat": return .thermo
    case "glint", "photo": return .glint
    case "check": return .shield
    default: return .device
    }
}
func entryRadio(_ e: Entry) -> String {
    switch e.kind { case "wifi": "Wi-Fi"; case "ble": "BLE"; case "heat": "Thermal"; case "glint": "IR glint"; case "check": "Manual check"; default: "Photo" }
}
func foundWord(_ f: String?) -> String? {
    switch f { case "threat": "Marked as threat"; case "dismissed": "Dismissed"; case "found", "locate", "hand": "Found by you"; default: nil }
}
private func hm(_ s: Double) -> String { let m = Int(s / 60); return m >= 60 ? "\(m / 60)h \(m % 60)m" : "\(m)m" }
private func maskMac(_ m: String) -> String { m.count >= 17 ? m.prefix(5) + ":••:" + m.suffix(5) : m }

/// A follow-record tracker inside the Log's window [from, to] (seconds): its spans clipped to it.
/// `days` are the local midnights it touched (Draft 4, 2026-12-06: was a day id per span end, which
/// missed the middle days of a span over two midnights; the per-window views count days from these).
struct FollowInWindow {
    let t: FollowTrack; let timeS: Double; let stops: Int; let days: Set<Double>; let spans: [FollowSpan]
    init(_ t: FollowTrack, from: Double, to: Double) {
        self.t = t
        let clipped = LogStats.clip(t.spans, from: from, to: to)
        spans = clipped
        timeS = clipped.reduce(0) { $0 + $1.end - $1.start }
        stops = Set(clipped.compactMap(\.stop)).count
        days = LogStats.days(clipped)
    }
}

/// Draft 4 (2026-12-06): the numbers behind the Log's per-window views (frames f19–f22), from the
/// follow record's spans only. No views here, so the Kotlin twin (LogStats in LogScreens.kt) runs in
/// JVM tests (LogStatsTest). Each piece that summarises a habit or a trend is shown only when there
/// is enough data for it to mean something; otherwise the view leaves it out rather than guess.
enum LogStats {
    static func clip(_ spans: [FollowSpan], from: Double, to: Double) -> [FollowSpan] {
        spans.compactMap { s in s.end >= from && s.start <= to ? FollowSpan(start: max(s.start, from), end: min(s.end, to), stop: s.stop) : nil }
    }

    /// Local midnights (seconds) of every day a span touches.
    static func days(_ spans: [FollowSpan], _ cal: Calendar = .current) -> Set<Double> {
        var out = Set<Double>()
        for s in spans {
            var d = cal.startOfDay(for: Date(timeIntervalSince1970: s.start))
            let end = Date(timeIntervalSince1970: s.end)
            while d <= end { out.insert(d.timeIntervalSince1970); d = cal.date(byAdding: .day, value: 1, to: d)! }
        }
        return out
    }

    /// "Usually weekdays, 8–9 AM and 5–7 PM" (f21). Simple counting, no model:
    /// - at least 5 days seen, else nothing (two or three days are a coincidence, not a habit);
    /// - "weekdays" / "weekends" when 80 % or more of those days fall on them;
    /// - an hour counts as usual when the tracker was near in it on at least half of the days seen
    ///   (and on 3 or more); consecutive usual hours merge into ranges. More than two ranges, or more
    ///   than 8 hours in all, is no pattern, so the hours are left out.
    static func usual(_ spans: [FollowSpan], _ cal: Calendar = .current) -> String? {
        let seen = days(spans, cal)
        guard seen.count >= 5 else { return nil }
        let wk = Double(seen.filter { !cal.isDateInWeekend(Date(timeIntervalSince1970: $0)) }.count) / Double(seen.count)
        let when: String? = wk >= 0.8 ? "weekdays" : wk <= 0.2 ? "weekends" : nil
        var hourDays = [Set<Double>](repeating: [], count: 24)
        for s in spans {
            var t = s.start
            repeat {
                let d = Date(timeIntervalSince1970: t)
                hourDays[cal.component(.hour, from: d)].insert(cal.startOfDay(for: d).timeIntervalSince1970)
                guard let next = cal.dateInterval(of: .hour, for: d)?.end else { break }
                t = next.timeIntervalSince1970
            } while t < s.end
        }
        let need = max(3, (seen.count + 1) / 2)
        var ranges: [(Int, Int)] = []
        for h in 0..<24 where hourDays[h].count >= need {
            if let l = ranges.last, l.1 == h { ranges[ranges.count - 1].1 = h + 1 } else { ranges.append((h, h + 1)) }
        }
        let width = ranges.reduce(0) { $0 + $1.1 - $1.0 }
        let hours = ranges.isEmpty || ranges.count > 2 || width > 8 ? nil : ranges.map { hourRange($0.0, $0.1) }.joined(separator: " and ")
        let parts = [when, hours].compactMap { $0 }
        return parts.isEmpty ? nil : "Usually " + parts.joined(separator: ", ")
    }

    /// 8, 9 -> "8–9 AM"; 11, 13 -> "11 AM–1 PM".
    static func hourRange(_ a: Int, _ b: Int) -> String {
        func h12(_ h: Int) -> Int { h % 12 == 0 ? 12 : h % 12 }
        func ap(_ h: Int) -> String { h % 24 < 12 ? "AM" : "PM" }
        return ap(a) == ap(b) ? "\(h12(a))–\(h12(b)) \(ap(a))" : "\(h12(a)) \(ap(a))–\(h12(b)) \(ap(b))"
    }

    /// Days seen in each week (local calendar weeks), oldest first, from the week of the first sighting
    /// to this week; the last `n` of them (8 bars fit the card).
    static func weeks(_ spans: [FollowSpan], now: Double, n: Int = 8, _ cal: Calendar = .current) -> [(start: Double, days: Int)] {
        let seen = days(spans, cal)
        guard let first = seen.min() else { return [] }
        func wk(_ t: Double) -> Date { cal.dateInterval(of: .weekOfYear, for: Date(timeIntervalSince1970: t))!.start }
        var out: [(start: Double, days: Int)] = []
        var w = wk(first); let last = wk(now)
        while w <= last {
            let next = cal.date(byAdding: .weekOfYear, value: 1, to: w)!
            let a = w.timeIntervalSince1970, b = next.timeIntervalSince1970
            out.append((a, seen.filter { $0 >= a && $0 < b }.count))
            w = next
        }
        return Array(out.suffix(n))
    }

    /// "4× more often" (f22): the mean days per week of the later half of the full weeks against the
    /// earlier half. Callers pass full weeks only (not the first week, which the record or the 60-day
    /// limit cuts short, nor this week). Needs 4 full weeks and a nonzero earlier half, and only says
    /// something when it is at least double. Caveat: weeks when the follow check was off count as
    /// unseen, so the card keeps its "a lead, not proof" line.
    static func moreOften(_ full: [Int]) -> Int? {
        guard full.count >= 4 else { return nil }
        let h = full.count / 2
        let early = Double(full.prefix(h).reduce(0, +)) / Double(h)
        let late = Double(full.suffix(full.count - h).reduce(0, +)) / Double(full.count - h)
        guard early > 0, late / early >= 2 else { return nil }
        return Int(late / early)
    }

    /// Days seen at each stop, most first (f22's "Home 7 · Car 5"; stops have numbers, not names).
    static func stopDays(_ spans: [FollowSpan], _ cal: Calendar = .current) -> [(stop: Int, days: Int)] {
        Dictionary(grouping: spans.filter { $0.stop != nil }, by: { $0.stop! })
            .map { (stop: $0.key, days: days($0.value, cal).count) }
            .sorted { $0.days != $1.days ? $0.days > $1.days : $0.stop < $1.stop }
    }

    /// How long between two times, in words: "5 days", "over 3 weeks", "almost 6 weeks".
    static func duration(_ s: Double) -> String {
        let d = s / 86400
        if d < 13.5 { let n = max(1, Int(d.rounded())); return "\(n) day\(n == 1 ? "" : "s")" }
        let w = d / 7, whole = Int(w), frac = w - Double(whole)
        return frac >= 0.7 ? "almost \(whole + 1) weeks" : frac >= 0.3 ? "over \(whole) weeks" : "\(whole) weeks"
    }
}

struct LogScreen: View {
    let onExport: () -> Void
    let onEntry: (Entry) -> Void
    @State private var win = 1
    @State private var expanded = false

    var body: some View {
        let all = EvidenceLog.shared.entries
        let now = nowMs()
        let days = WINDOWS[win].1
        let since: Int64 = days == 0 ? 0 : now - days * 86_400_000
        let entries = all.filter { $0.at >= since }.sorted { $0.at > $1.at }
        let groups = seenGroups(entries)
        // the follow record's trackers in this window (not the user's own devices)
        let follow = FollowCheck.shared.history
            .filter { t in !KnownDevices.shared.list.contains { $0.key == KnownDevices.key(t.mac, "B") } }
            .map { FollowInWindow($0, from: Double(since) / 1000, to: Double(now) / 1000) }
            .filter { $0.timeS > 0 }
        let top = oftenPick(follow, win)

        Page {
            Header("Detection history", "Log")   // the design's calendar button is not built: no date picker yet
            Segmented(options: WINDOWS.map(\.0), selected: win) { win = $0 }

            // Draft 4 (2026-12-06): each window has its own view (f19–f22). 24 h: when it was near
            // through the day; 7 days: a dot per day (as before); 30 days: a tick per day and the usual
            // times; All: the top tracker's whole record, week by week, and where.
            if let top { OftenSeen(f: top, win: win) }
            let rows = seenRows(groups, follow)
            switch win {
            case 0: if !rows.isEmpty { NearToday(rows: rows, now: Double(now) / 1000) }
            case 1: if !rows.isEmpty { SeenWithYou(rows: rows) }
            case 2: if !rows.isEmpty { SeenMonth(rows: rows) }
            default: if let top { WeeksCard(f: top, now: Double(now) / 1000) }
            }

            if entries.isEmpty {
                GlassCard {
                    Text(all.isEmpty ? "No sweeps yet" : "Nothing in this window").ts(.titleMedium)
                    VGap(4)
                    Text("Anything flagged is listed here, on this phone only.").ts(.bodySmall)
                }
            } else {
                GlassCard(fill: Dark, pad: 16) {
                    HStack {
                        // the frames' names for the windows ("Today", "This month", "Full record")
                        Eyebrow("\(["Today", "This week", "This month", "Full record"][win]) (\(entries.count)) · \(day(entries[0].at))", TextHi)
                        Spacer()
                        if entries.count > 5 {
                            Ico(expanded ? .x : .plus, TextHi, 14).frame(width: 30, height: 30).background(Color.white.opacity(0.15), in: Circle())
                                .tappable { expanded.toggle() }
                        }
                    }
                    ForEach(Array((expanded ? entries : Array(entries.prefix(5))).enumerated()), id: \.element.id) { i, e in
                        if i > 0 { HLine() }
                        EntryRow(e: e) { onEntry(e) }
                    }
                }
            }
            ActionButton(win == 1 ? "Export weekly report" : "Export report", onExport, .dark, icon: .download, enabled: !all.isEmpty)
        }
    }
}

/// "Seen with you" (03-log-7d): the devices in this window, most notable first.
private func seenGroups(_ entries: [Entry]) -> [[Entry]] {
    func score(_ l: [Entry]) -> Int { (l.map(\.weight).max() ?? 0) * 1000 + l.count }
    let byMac = Dictionary(grouping: entries.filter { !$0.mac.isEmpty }, by: \.mac)
    return Array(byMac.values.sorted { score($0) > score($1) })
}

/// "Often seen with you" (03-log, Android's card): the follow record's tracker seen on the most days
/// and at the most places in the window. Only when it is more than one day or one place: a single
/// sighting is what Sweep already shows. In 24 h, days mean nothing, so it needs two places.
private func oftenPick(_ follow: [FollowInWindow], _ win: Int) -> FollowInWindow? {
    let need = { (f: FollowInWindow) in win == 0 ? f.stops >= 2 : f.days.count >= 2 || f.stops >= 2 }
    return follow.filter(need).max(by: { ($0.days.count * 100 + $0.stops, $0.timeS) < ($1.days.count * 100 + $1.stops, $1.timeS) })
}

/// The top card. 24 h / 7 / 30 days: how many days and places (f19–f21), and in 30 days the usual
/// times when there is a pattern (LogStats.usual). All (f22): since when, for how long, how many days
/// and places. Worded as a lead (CLAUDE.md rules): "seen", "near you", never "followed".
private struct OftenSeen: View {
    let f: FollowInWindow; let win: Int
    var body: some View {
        let places = f.stops == 0 ? "" : " in \(f.stops) place\(f.stops == 1 ? "" : "s")"
        let first = f.spans.first?.start ?? 0, last = f.spans.last?.end ?? 0
        let head = switch win {
        case 0: "Seen\(places) today"
        case 1: "Seen \(f.days.count) of 7 days\(places)"
        case 2: "Seen \(f.days.count) of 30 days\(places)"
        default: "Near you on and off for \(LogStats.duration(last - first))"
        }
        let sub = win == 3
            ? "\(displayName(f.t.name)) · ID \(maskMac(f.t.mac)) · \(f.days.count) day\(f.days.count == 1 ? "" : "s") · \(f.stops) place\(f.stops == 1 ? "" : "s")"
            : "\(displayName(f.t.name)) · ID \(maskMac(f.t.mac)) · \(hm(f.timeS)) with you"
        GlassCard(fill: Dark, pad: 18) {
            HStack(spacing: 12) {
                Ico(.pin, TextHi, 18).frame(width: 36, height: 36).background(Accent, in: Circle())
                Eyebrow(win == 3 ? "Seen with you since \(fmtTime("MMM d", Int64(first * 1000)))" : "Often seen with you", AccentText)
            }
            VGap(12)
            Text(head).ts(.titleLarge).fixedSize(horizontal: false, vertical: true)
            VGap(2)
            Text(sub).ts(.bodySmall).lineLimit(2)
            if win == 2, let u = LogStats.usual(f.spans) {
                VGap(10)
                HStack(spacing: 8) {
                    ClockGlyph(color: TextHi).frame(width: 16, height: 16)
                    Text(u).tf(16, .medium).foregroundStyle(TextHi).lineLimit(2)
                }
            }
            VGap(6)
            Text("A lead, not proof: find it and look before you decide.").ts(.bodySmall, TextMid)
        }
    }
}

/// f21's clock (Icons.swift has none; drawn here so the icon sheet stays as it is).
private struct ClockGlyph: View {
    let color: Color
    var body: some View {
        GeometryReader { g in
            let s = min(g.size.width, g.size.height), c = CGPoint(x: g.size.width / 2, y: g.size.height / 2)
            Path { p in
                p.addEllipse(in: CGRect(x: c.x - s * 0.42, y: c.y - s * 0.42, width: s * 0.84, height: s * 0.84))
                p.move(to: c); p.addLine(to: CGPoint(x: c.x, y: c.y - s * 0.26))
                p.move(to: c); p.addLine(to: CGPoint(x: c.x + s * 0.2, y: c.y + s * 0.1))
            }
            .stroke(color, style: StrokeStyle(lineWidth: 1.6, lineCap: .round))
        }
    }
}

/// One "Seen with you" row: a sweep find, a follow-record tracker, or both (same address).
/// Since 2026-12-06 it carries the times themselves (sweep finds as instants, follow spans clipped to
/// the window) so each window can draw them its own way.
struct SeenItem: Identifiable {
    let id: String; let name: String; let icon: Ic; let hot: Bool
    let times: [Double]                  // sweep finds (s)
    let spans: [FollowSpan]              // follow record, clipped to the window
    let nearby: String; let score: Int
    /// Near at any time in [a, b) (seconds)?
    func seen(_ a: Double, _ b: Double) -> Bool {
        times.contains { $0 >= a && $0 < b } || spans.contains { $0.end >= a && $0.start < b }
    }
}

/// The sweep finds and the follow record, merged by address; most notable first, five at most.
private func seenRows(_ groups: [[Entry]], _ follow: [FollowInWindow]) -> [SeenItem] {
    let byMac = Dictionary(follow.map { ($0.t.mac.uppercased(), $0) }, uniquingKeysWith: { a, _ in a })
    var items: [SeenItem] = groups.map { l in
        let e = l.max { $0.weight < $1.weight }!
        let f = byMac[e.mac.uppercased()]
        let rooms = Set(l.map(\.room)).count
        return SeenItem(id: e.mac.uppercased(), name: e.name, icon: entryIcon(e), hot: e.risk == .high || f?.t.level == .warning,
                        times: l.map { Double($0.at) / 1000 }, spans: f?.spans ?? [],
                        nearby: f.map { hm($0.timeS) } ?? (rooms <= 1 ? "Fixed" : "\(rooms) rooms"),
                        score: (l.map(\.weight).max() ?? 0) * 1000 + l.count)
    }
    let have = Set(items.map(\.id))
    for f in follow where !have.contains(f.t.mac.uppercased()) {
        // a tag away from its owner on several days or at several places is what "Often seen with you"
        // points at: it ranks and shows as high (the same test as that card); others as medium or low
        let often = f.t.kind == "away" && (f.days.count >= 2 || f.stops >= 2)
        let hot = f.t.level == .warning || often
        let w = hot ? 95 : f.t.kind == "away" ? 80 : 50
        items.append(SeenItem(id: f.t.mac.uppercased(), name: f.t.name, icon: .bt, hot: hot,
                              times: [], spans: f.spans, nearby: hm(f.timeS), score: w * 1000 + f.days.count * 10 + f.stops))
    }
    return Array(items.sorted { $0.score > $1.score }.prefix(5))
}

/// A dot per day of the last week for each device, and how long it was nearby. Columns a little
/// narrower than Android's (20/80 pt, not 22/92) so more of the name fits on a 402 pt phone.
private struct SeenWithYou: View {
    let rows: [SeenItem]
    var body: some View {
        let cal = Calendar.current, today = cal.startOfDay(for: Date())
        let dayStarts: [Int64] = (0...6).reversed().map { Int64(cal.date(byAdding: .day, value: -$0, to: today)!.timeIntervalSince1970 * 1000) }
        GlassCard(fill: Dark, pad: 16) {
            Eyebrow("Seen with you", TextHi)
            VGap(12)
            HStack(spacing: 0) {
                Spacer()
                ForEach(Array(dayStarts.enumerated()), id: \.offset) { i, d in
                    Text(fmtTime("EEEEE", d)).tf(13, i == 6 ? .bold : .regular).foregroundStyle(i == 6 ? TextHi : TextLo).frame(width: 20)
                }
                Text("Time nearby").ts(.bodySmall, TextMid).lineLimit(1).frame(width: 80, alignment: .trailing)
            }
            ForEach(rows) { r in
                HLine()
                SeenRow(r: r, dayStarts: dayStarts)
            }
        }
    }
}

private struct SeenRow: View {
    let r: SeenItem; let dayStarts: [Int64]
    var body: some View {
        // the name gets its own line: beside the 7 day dots it had ~5 characters, so two AirTags both
        // read "AirTag…" (break-ui, 2026-12-04). The dots and time stay under the header's columns.
        VStack(alignment: .leading, spacing: 6) {
            SeenName(r: r)
            HStack(spacing: 0) {
                Spacer(minLength: 0)
                ForEach(dayStarts, id: \.self) { d in
                    let seen = r.seen(Double(d) / 1000, Double(d) / 1000 + 86400)
                    Circle().fill(!seen ? TextLo : r.hot ? Accent : TextHi).frame(width: seen ? 14 : 4, height: seen ? 14 : 4).frame(width: 20)
                }
                Nearby(r: r)
            }
        }
        .padding(.vertical, 8)
    }
}

private struct SeenName: View {
    let r: SeenItem
    var body: some View {
        HStack(spacing: 10) {
            Ico(r.icon, TextHi, 16).frame(width: 30, height: 30).background(r.hot ? Accent : Color.white.opacity(0.12), in: Circle())
            Text(displayName(r.name)).ts(.titleMedium).lineLimit(1).truncationMode(.middle)
        }
    }
}

private struct Nearby: View {
    let r: SeenItem
    var body: some View {
        Text(r.nearby).tf(17, .medium).foregroundStyle(r.hot ? AccentText : TextHi).lineLimit(1).frame(width: 80, alignment: .trailing)
    }
}

/// A strip's marks as fractions of its width: a tick (one day) or a bar from a to b (a span; a sweep
/// find is a = b and shows as a dot).
private struct Mark { let a: Double; let b: Double }

/// The strip cards (f20, f21): axis labels over a dotted line per device, marks where it was near,
/// time nearby on the right. Names keep their own line, as in the 7-day view (break-ui, 2026-12-04).
private struct StripCard: View {
    let title: String; let rows: [SeenItem]; let labels: [(Double, String)]; let ticks: Bool
    let marks: (SeenItem) -> [Mark]
    var body: some View {
        GlassCard(fill: Dark, pad: 16) {
            Eyebrow(title, TextHi)
            VGap(12)
            HStack(spacing: 0) {
                GeometryReader { g in
                    ForEach(Array(labels.enumerated()), id: \.offset) { i, l in
                        Text(l.1).tf(13, i == labels.count - 1 ? .bold : .regular).foregroundStyle(i == labels.count - 1 ? TextHi : TextLo)
                            .lineLimit(1).fixedSize()
                            .position(x: min(max(l.0 * g.size.width, 22), g.size.width - 22), y: 9)
                    }
                }
                .frame(height: 18)
                Text("Time nearby").ts(.bodySmall, TextMid).lineLimit(1).frame(width: 80, alignment: .trailing)
            }
            ForEach(rows) { r in
                HLine()
                VStack(alignment: .leading, spacing: 6) {
                    SeenName(r: r)
                    HStack(spacing: 0) {
                        Strip(marks: marks(r), ticks: ticks, color: r.hot ? Accent : TextHi).frame(height: 20)
                        Nearby(r: r)
                    }
                }
                .padding(.vertical, 8)
            }
        }
    }
}

private struct Strip: View {
    let marks: [Mark]; let ticks: Bool; let color: Color
    var body: some View {
        GeometryReader { g in
            let w = g.size.width, h = g.size.height
            Path { p in p.move(to: CGPoint(x: 0, y: h / 2)); p.addLine(to: CGPoint(x: w, y: h / 2)) }
                .stroke(TextLo, style: StrokeStyle(lineWidth: 1, dash: [2, 4]))
            ForEach(Array(marks.enumerated()), id: \.offset) { _, m in
                if ticks {
                    Capsule().fill(color).frame(width: 3, height: 18).position(x: m.a * w, y: h / 2)
                } else {
                    let len = max(10, (m.b - m.a) * w)
                    Capsule().fill(color).frame(width: len, height: 10)
                        .position(x: min(max((m.a + m.b) / 2 * w, len / 2), w - len / 2), y: h / 2)
                }
            }
        }
        .padding(.trailing, 8)
    }
}

/// 24 h (f20): when each device was near over the last 24 hours. Labels at the midnight and noon
/// inside the window (the frame's "10 PM / 10 AM" are its mock clock), then "Now".
private struct NearToday: View {
    let rows: [SeenItem]; let now: Double
    var body: some View {
        let from = now - 86400, cal = Calendar.current
        let f = { (t: Double) in (t - from) / 86400 }
        let start = cal.startOfDay(for: Date(timeIntervalSince1970: from)).timeIntervalSince1970
        let labels: [(Double, String)] = [start + 43200, start + 86400, start + 129600]
            .filter { f($0) >= 0.1 && f($0) <= 0.82 }.map { (f($0), fmtTime("h a", Int64($0 * 1000))) } + [(1, "Now")]
        StripCard(title: "Near you today", rows: rows, labels: labels, ticks: false) { r in
            r.spans.map { Mark(a: f($0.start), b: f($0.end)) } + r.times.map { Mark(a: f($0), b: f($0)) }
        }
    }
}

/// 30 days (f21): a tick for each day a device was near, day 1 on the left, today on the right.
private struct SeenMonth: View {
    let rows: [SeenItem]
    var body: some View {
        let cal = Calendar.current, today = cal.startOfDay(for: Date())
        let dayStarts: [Double] = (0..<30).reversed().map { cal.date(byAdding: .day, value: -$0, to: today)!.timeIntervalSince1970 }
        let x = { (i: Int) in (Double(i) + 0.5) / 30 }
        let labels = [0, 14, 29].map { (x($0), fmtTime("MMM d", Int64(dayStarts[$0] * 1000))) }
        StripCard(title: "Seen with you", rows: rows, labels: labels, ticks: true) { r in
            dayStarts.indices.filter { i in r.seen(dayStarts[i], i == 29 ? .infinity : dayStarts[i + 1]) }.map { Mark(a: x($0), b: x($0)) }
        }
    }
}

/// All (f22): days seen per week for the top tracker, a "× more often" pill when the trend is clear
/// (LogStats.moreOften), and the stops it was seen at.
private struct WeeksCard: View {
    let f: FollowInWindow; let now: Double
    var body: some View {
        let weeks = LogStats.weeks(f.spans, now: now)
        let more = weeks.count >= 3 ? LogStats.moreOften(weeks.dropFirst().dropLast().map(\.days)) : nil
        let top = CGFloat(max(weeks.map(\.days).max() ?? 1, 1))
        let places = LogStats.stopDays(f.spans)
        GlassCard(fill: Dark, pad: 16) {
            HStack {
                Eyebrow("Days seen per week", TextHi)
                Spacer()
                if let more {
                    Text("\(more)× more often").tf(13, .medium).foregroundStyle(AccentText)
                        .padding(.horizontal, 10).padding(.vertical, 4).background(Accent.opacity(0.22), in: Capsule())
                }
            }
            VGap(16)
            HStack(alignment: .bottom, spacing: 6) {
                ForEach(Array(weeks.enumerated()), id: \.offset) { i, w in
                    let current = i == weeks.count - 1
                    VStack(spacing: 6) {
                        Text("\(w.days)").tf(14, .medium).foregroundStyle(TextMid)
                        RoundedRectangle(cornerRadius: 6, style: .continuous)
                            .fill(current ? Accent.opacity(0.18) : w.days == 0 ? Color.white.opacity(0.12) : Accent)
                            .overlay(current ? RoundedRectangle(cornerRadius: 6, style: .continuous)
                                .strokeBorder(Accent, style: StrokeStyle(lineWidth: 1.5, dash: [4, 3])) : nil)
                            .frame(height: max(6, 84 * CGFloat(w.days) / top))
                        Text(current ? "This wk" : fmtTime("MMM d", Int64(w.start * 1000))).tf(12).foregroundStyle(TextMid)
                            .lineLimit(1).minimumScaleFactor(0.7)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            if !places.isEmpty {
                VGap(14); HLine(); VGap(14)
                HStack(spacing: 12) {
                    Ico(.pin, TextHi, 16).frame(width: 36, height: 36).background(Color.white.opacity(0.12), in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Seen in \(places.count) place\(places.count == 1 ? "" : "s")").ts(.titleMedium)
                        // stops are numbered, not named (Follow.swift); "Stop 2" is the same stop as in History
                        Text(places.prefix(4).map { "Stop \($0.stop): \($0.days)" }.joined(separator: " · ")
                             + " day\(places.count == 1 && places[0].days == 1 ? "" : "s")").ts(.bodySmall).lineLimit(2)
                    }
                }
            }
        }
    }
}

private struct EntryRow: View {
    let e: Entry; let onClick: () -> Void
    var body: some View {
        let hot = e.risk == .high && e.found != "dismissed"
        HStack(spacing: 16) {
            Ico(entryIcon(e), TextHi, 24).frame(width: 52, height: 52).background(hot ? Accent : Color.white.opacity(0.12), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                // name alone on two lines; the radio moved to the second line, where truncation hid it
                Text(displayName(e.name)).tf(18, .medium).foregroundStyle(TextHi).lineLimit(2)
                Text([entryRadio(e), foundWord(e.found), e.room, time(e.at)].compactMap { $0 }.joined(separator: " · ")).ts(.bodySmall).lineLimit(1)
            }
            Spacer(minLength: 0)
            if e.kind == "wifi" || e.kind == "ble" { SignalBars(e.rssi) }
        }
        .padding(.vertical, 12)
        .tappable(onClick)
    }
}

// ---------------------------------------------------------------- one entry (03b, option E1)
struct EntryScreen: View {
    let start: Entry
    let onBack: () -> Void
    let onPhoto: (Entry) -> Void
    let onShare: (Entry) -> Void
    @State private var page = 0
    @State private var draft = ""

    var body: some View {
        let log = EvidenceLog.shared
        let e = log.entries.first { $0.id == start.id } ?? start          // live: notes and photos added here show at once
        let guide = e.mac.isEmpty ? nil : DeviceGuide.of(Cand(mac: e.mac, radio: e.kind == "wifi" ? "W" : "B", rssi: e.rssi, weight: e.weight, age: 0, name: e.name))
        let title = e.kind == "heat" ? "Warm spot" : e.kind == "glint" || e.kind == "photo" ? "Possible lens" : e.kind == "check" ? "Manual check"
            : guide?.camera == true ? "Likely a camera" : e.kind == "ble" ? "Likely a tracker" : "Unknown device"
        let files = photoFiles(e)
        let sweepsAll = e.mac.isEmpty ? [] : log.sweepsFor(e.mac)
        let sweeps = Array(sweepsAll.suffix(3))

        Page(alert: e.risk == .high && e.found != "dismissed") {
            HStack(spacing: 14) {
                Ico(.backChev, TextHi, 22, stroke: 2.2).frame(width: 52, height: 52).background(Solid, in: Circle()).tappable(onBack)
                VStack(alignment: .leading, spacing: 2) {
                    Eyebrow("\(day(e.at)) · \(time(e.at))", HeadInkSoft)
                    Text(title).ts(.headline, HeadInk).lineLimit(1).minimumScaleFactor(0.7)
                }
                Spacer(minLength: 0)
                Ico(.share, TextHi, 22).frame(width: 52, height: 52).background(Solid, in: Circle()).tappable { onShare(e) }
            }
            if !files.isEmpty {
                let f = files[min(max(page, 0), files.count - 1)]
                ZStack {
                    if let img = photoThumb(f, 1600) { Image(decorative: img, scale: 1).resizable().scaledToFill() }
                }
                .frame(maxWidth: .infinity).aspectRatio(1.5, contentMode: .fit)
                .background(Solid).clipShape(CardShape)
                .overlay(alignment: .topLeading) {
                    HStack(spacing: 6) {
                        Ico(.camera, TextHi, 14)
                        Text("Your photo · \(time(modifiedMs(f)))").tf(14).foregroundStyle(TextHi)
                    }
                    .padding(.horizontal, 12).padding(.vertical, 6).background(Color.black.opacity(0.55), in: Capsule()).padding(12)
                }
                .overlay(alignment: .bottomTrailing) {
                    Text("\(page + 1) / \(files.count)").tf(15).foregroundStyle(TextHi)
                        .padding(.horizontal, 12).padding(.vertical, 5).background(Color.black.opacity(0.55), in: Capsule()).padding(12)
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(Array(files.enumerated()), id: \.offset) { i, f in
                        ZStack { if let img = photoThumb(f, 200) { Image(decorative: img, scale: 1).resizable().scaledToFill() } }
                            .frame(width: 64, height: 64).clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(TextHi, lineWidth: i == page ? 2 : 0))
                            .tappable { page = i }
                    }
                    Ico(.plus, TextHi, 20).frame(width: 64, height: 64)
                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Color.white.opacity(0.35), lineWidth: 1.5))
                        .tappable { onPhoto(e) }
                    VStack(alignment: .leading, spacing: 2) {
                        Text(files.isEmpty ? "No photos yet" : "\(files.count) photo\(files.count == 1 ? "" : "s")").ts(.titleMedium)
                        Text("Stored only on this phone").ts(.bodySmall)
                    }
                    .padding(.leading, 6)
                }
                .padding(2)
            }

            // what it is (the network/maker match, from DeviceGuide), and how close it was
            GlassCard(pad: 18) {
                HStack(spacing: 10) {
                    HStack(spacing: 6) {
                        Dot(e.risk.fg, 7)
                        Text(e.risk.label.uppercased()).font(.system(size: 13, weight: .bold)).tracking(CAPS * 13).foregroundStyle(e.risk.fg)
                    }
                    .padding(.horizontal, 10).padding(.vertical, 4).background(e.risk.bg, in: Capsule())
                    if e.rssi != 0 { Text(signalWord(e.rssi)).ts(.bodySmall) }
                    Spacer()
                    if e.rssi != 0 { SignalBars(e.rssi) }
                }
                VGap(10)
                Text(guide.map { "\($0.kind) (\(e.kind == "wifi" ? "network match" : "maker match"))" } ?? e.name).ts(.titleLarge)
                VGap(6)
                Text(guide?.basis ?? {
                    switch e.kind {
                    case "heat": return "The device's thermal camera saw a small warm spot here."
                    case "glint", "photo": return "A bright pinpoint that stayed put under the flash. Lenses reflect light straight back; so do some shiny things."
                    case "check": return "You went through the manual check."
                    default: return "\(e.name) · \(e.mac)"
                    }
                }()).ts(.body, TextMid).fixedSize(horizontal: false, vertical: true)
                if sweeps.count >= 2 {
                    VGap(14); HLine(); VGap(14)
                    Eyebrow("Signal over sweeps", TextHi)
                    VGap(10)
                    let first = sweepsAll.count - sweeps.count
                    let top = sweeps.map(\.rssi).max() ?? 0
                    HStack(spacing: 8) {
                        ForEach(Array(sweeps.enumerated()), id: \.offset) { i, s in
                            let best = s.rssi == top && i == sweeps.count - 1
                            VStack(spacing: 0) {
                                SignalBars(s.rssi, best ? Accent : TextHi, 24)
                                VGap(8)
                                Text(s.rssi > -60 ? "Very close" : s.rssi > -75 ? "Close" : "Weak").tf(16, .medium).foregroundStyle(best ? AccentText : TextHi)
                                Text("Sweep \(first + i + 1) · \(time(s.at))").ts(.label).lineLimit(1).minimumScaleFactor(0.8)
                            }
                            .frame(maxWidth: .infinity).padding(.vertical, 12)
                            .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }
                }
            }
            GlassCard(fill: Dark, pad: 18) {
                Eyebrow("Details", TextHi)
                VGap(10)
                Detail(k: "Detected", v: "\(day(e.at)) · \(time(e.at))")
                Detail(k: "Room", v: e.room)
                if let f = foundWord(e.found) { Detail(k: "Status", v: f) }
                if !e.mac.isEmpty { Detail(k: "Address", v: e.mac) }
            }
            GlassCard(fill: Dark, pad: 18) {
                HStack(spacing: 6) {
                    Eyebrow("Your notes", TextHi); Spacer()
                    Ico(.lock, TextMid, 14); Text("Only on this phone").ts(.bodySmall)
                }
                ForEach(Array(e.notes.enumerated()), id: \.offset) { _, n in
                    VGap(12)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(n.text).tf(17).foregroundStyle(TextHi).fixedSize(horizontal: false, vertical: true)
                        Text("\(day(n.at)) · \(time(n.at))").ts(.bodySmall, TextLo)
                    }
                    .padding(16).frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
                VGap(12)
                HStack(spacing: 4) {
                    TextField("", text: $draft, prompt: Text("Add a note…").foregroundStyle(TextLo))
                        .textFieldStyle(.plain).tf(17).foregroundStyle(TextHi).tint(Accent)
                        .submitLabel(.done).onSubmit { save(e) }
                    if !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        Ico(.check, TextHi, 20).frame(width: 40, height: 40).tappable { save(e) }
                    }
                    Ico(.camera, TextHi, 20).frame(width: 40, height: 40).tappable { onPhoto(e) }
                }
                .padding(.leading, 16).padding(.trailing, 6).padding(.vertical, 6)
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Color.white.opacity(0.15), lineWidth: 1))
            }
            GlassCard(fill: Dark, pad: 14) {
                RowItem(.shield, "Include in evidence report", "Adds photos, notes, and signal data to your export", square: true) {
                    PToggle(e.include, { v in log.update(e) { $0.include = v } })
                }
            }
            HStack(spacing: 12) {
                ActionButton(e.found == "found" || e.found == "threat" ? "Found" : "Mark as found", { log.update(e) { $0.found = "found" } }, .light, icon: .check)
                ActionButton(e.found == "dismissed" ? "Not a threat ✓" : "Not a threat", { log.update(e) { $0.found = "dismissed" } }, .ghost)
            }
        }
        .onChange(of: start.id) { _, _ in page = 0 }
    }

    private func save(_ e: Entry) {
        let t = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        EvidenceLog.shared.update(e) { $0.notes.append(Note(at: nowMs(), text: t)) }
        draft = ""
    }
}

/// When a photo file was written (its "Your photo · 9:41 PM").
func modifiedMs(_ u: URL) -> Int64 {
    let d = (try? FileManager.default.attributesOfItem(atPath: u.path)[.modificationDate]) as? Date
    return Int64((d ?? Date()).timeIntervalSince1970 * 1000)
}

private struct Detail: View {
    let k: String; let v: String
    var body: some View {
        HStack {
            Text(k).ts(.body, TextMid)
            Spacer()
            Text(v).tf(17, .medium).foregroundStyle(TextHi).lineLimit(1).minimumScaleFactor(0.8)
        }
        .padding(.vertical, 6)
    }
}
