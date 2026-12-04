import SwiftUI

// ---------------------------------------------------------------- log (Draft 3, 2026-12-01)
// Frames 03-log-7d and 03b-log-entry-signal-bars (option E1 of three). Everything stays on the phone.
// Port of app/…/LogScreens.kt. Not here: Android's "Often seen with you" card, which reads the
// follow check's 14-day record (Android only); "Time nearby" uses the running follow check instead.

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

        Page {
            Header("Detection history", "Log")   // the design's calendar button is not built: no date picker yet
            Segmented(options: WINDOWS.map(\.0), selected: win) { win = $0 }

            if !groups.isEmpty { SeenWithYou(groups: groups) }

            if entries.isEmpty {
                GlassCard {
                    Text(all.isEmpty ? "No sweeps yet" : "Nothing in this window").ts(.titleMedium)
                    VGap(4)
                    Text("Anything flagged is listed here, on this phone only.").ts(.bodySmall)
                }
            } else {
                GlassCard(fill: Dark, pad: 16) {
                    HStack {
                        Eyebrow("\(WINDOWS[win].0 == "7 days" ? "This week" : WINDOWS[win].0) (\(entries.count)) · \(day(entries[0].at))", TextHi)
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
    return Array(byMac.values.sorted { score($0) > score($1) }.prefix(5))
}

/// A dot per day of the last week for each device, and how long it was nearby. Columns a little
/// narrower than Android's (20/80 pt, not 22/92) so more of the name fits on a 402 pt phone.
private struct SeenWithYou: View {
    let groups: [[Entry]]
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
            ForEach(Array(groups.enumerated()), id: \.offset) { _, l in
                HLine()
                SeenRow(l: l, dayStarts: dayStarts)
            }
        }
    }
}

private struct SeenRow: View {
    let l: [Entry]; let dayStarts: [Int64]
    var body: some View {
        let e = l.max { $0.weight < $1.weight }!
        let hot = e.risk == .high
        let rooms = Set(l.map(\.room)).count
        // Android shows the follow record's time with you here; the iPhone has only the running follow check
        let t = FollowCheck.shared.tracks.first { $0.mac.caseInsensitiveCompare(e.mac) == .orderedSame }
        let nearby = t.map { hm($0.timeWithS) } ?? (rooms <= 1 ? "Fixed" : "\(rooms) rooms")
        // the name gets its own line: beside the 7 day dots it had ~5 characters, so two AirTags both
        // read "AirTag…" (break-ui, 2026-12-04). The dots and time stay under the header's columns.
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 10) {
                Ico(entryIcon(e), TextHi, 16).frame(width: 30, height: 30).background(hot ? Accent : Color.white.opacity(0.12), in: Circle())
                Text(displayName(e.name)).ts(.titleMedium).lineLimit(1).truncationMode(.middle)
            }
            HStack(spacing: 0) {
                Spacer(minLength: 0)
                ForEach(dayStarts, id: \.self) { d in
                    let seen = l.contains { $0.at >= d && $0.at < d + 86_400_000 }
                    Circle().fill(!seen ? TextLo : hot ? Accent : TextHi).frame(width: seen ? 14 : 4, height: seen ? 14 : 4).frame(width: 20)
                }
                Text(nearby).tf(17, .medium).foregroundStyle(hot ? AccentText : TextHi).lineLimit(1).frame(width: 80, alignment: .trailing)
            }
        }
        .padding(.vertical, 8)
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
