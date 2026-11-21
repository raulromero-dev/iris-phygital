import SwiftUI

// Screens after the Figma "UI Iteration · Draft v1" set (2026-11-19), ported from
// app/…/Screens.kt: Sweep, Log, Help, Profile (with the companion device), plus Heat and
// Locate opened from Sweep and the debug screen. Calm wording: a lead is "something to
// look at", never a verdict.

let PAGE_NAMES = ["HEAT", "WIFI", "LOCATOR", "TRACKERS"]   // the companion's own screen, PAGE,<0-3>

struct Page<Content: View>: View {
    var alert = false
    let content: Content
    init(alert: Bool = false, @ViewBuilder content: () -> Content) { self.alert = alert; self.content = content() }
    var body: some View {
        Backdrop(alert: alert) {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) { content }
                    .padding(.horizontal, 18).padding(.vertical, 16)
            }
        }
    }
}

struct Header<Right: View>: View {
    let eyebrow: String; let title: String
    var eyebrowColor: Color = Slate; var onTitle: (() -> Void)? = nil
    let right: Right

    init(_ eyebrow: String, _ title: String, eyebrowColor: Color = Slate, onTitle: (() -> Void)? = nil,
         @ViewBuilder right: () -> Right = { EmptyView() }) {
        self.eyebrow = eyebrow; self.title = title; self.eyebrowColor = eyebrowColor; self.onTitle = onTitle; self.right = right()
    }

    var body: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Eyebrow(eyebrow, eyebrowColor)
                HStack(spacing: 8) {
                    Text(title).ts(.headline).lineLimit(1)
                    if onTitle != nil { Ico(.edit, Faint, 16) }
                }
                .tappable(onTitle)
            }
            Spacer(minLength: 8)
            right
        }
    }
}

struct SubHeader: View {
    let title: String; let onBack: () -> Void
    init(_ title: String, _ onBack: @escaping () -> Void) { self.title = title; self.onBack = onBack }
    var body: some View {
        HStack(spacing: 12) {
            BackButton(onBack)
            Text(title).ts(.headline)
        }
    }
}

struct BackButton: View {
    let onBack: () -> Void
    init(_ onBack: @escaping () -> Void) { self.onBack = onBack }
    var body: some View {
        Ico(.back, Navy, 20)
            .frame(width: 40, height: 40)
            .background(Glass, in: Circle()).overlay(Circle().stroke(GlassEdge, lineWidth: 1))
            .tappable(onBack)
    }
}

/// "Where are you?": the room name that goes into the log.
struct RenameAlert: ViewModifier {
    @Binding var shown: Bool
    let current: String
    let onDone: (String) -> Void
    @State private var draft = ""

    func body(content: Content) -> some View {
        content
            .onChange(of: shown) { _, on in if on { draft = current } }
            .alert("Where are you?", isPresented: $shown) {
                TextField("Room", text: $draft)
                Button("Save") {
                    let v = draft.trimmingCharacters(in: .whitespaces)
                    onDone(v.isEmpty ? "This room" : v)
                }
                Button("Cancel", role: .cancel) {}
            }
    }
}

// ---------------------------------------------------------------- welcome
struct WelcomeScreen: View {
    let onContinue: () -> Void
    var body: some View {
        Backdrop {
            VStack {
                Spacer()
                ZStack {
                    Path { p in
                        let c = CGPoint(x: 75, y: 75), r: CGFloat = 75
                        p.move(to: CGPoint(x: c.x, y: c.y - r)); p.addLine(to: CGPoint(x: c.x + r, y: c.y))
                        p.addLine(to: CGPoint(x: c.x, y: c.y + r)); p.addLine(to: CGPoint(x: c.x - r, y: c.y)); p.closeSubpath()
                    }
                    .stroke(Navy, lineWidth: 2.5)
                    Text("phygital").font(.system(size: 26, weight: .medium)).foregroundStyle(Navy)
                }
                .frame(width: 150, height: 150)
                Spacer()
                GlassCard(pad: 22) {
                    Text("Feel safe in any room again.").ts(.headline)
                    VGap(8)
                    Text("Check for hidden cameras and trackers with your phone and a small companion. Nothing joins a network.").ts(.bodySmall)
                    VGap(18)
                    PillButton("Continue", onContinue, wide: true, trailing: .arrow)
                    VGap(12)
                    HStack(spacing: 8) {
                        Ico(.lock, Slate, 14)
                        Text("Your log stays on this phone unless you export it.").ts(.label)
                    }
                }
                VGap(16)
            }
            .padding(24)
        }
    }
}

// ---------------------------------------------------------------- sweep
private let GUIDE: [(String, String, String)] = [
    ("Start in the middle", "Hold the companion at chest height. Give it a few seconds.", "Stand in each corner"),
    ("Stand in each corner", "Turn slowly in place at each one.", "Walk along each wall"),
    ("Walk along each wall", "Watch for a signal that grows near clocks, chargers, vents.", "Check warm spots"),
    ("Check warm spots", "Open Heat. Point it at anything that could hide a lens.", "Done, read the log"),
]

struct SweepScreen: View {
    let onPair: () -> Void
    let onCompanion: () -> Void
    let onPick: (Cand) -> Void
    let onOpen: (String) -> Void
    let onRoom: (String) -> Void
    @State private var rename = false

    var body: some View {
        let s = AppState.shared
        let link = s.link, st = s.status
        let connected = link == .connected
        let cands = (s.debug ? s.cands : s.cands.filter { $0.weight >= EvidenceLog.SUSPECT })
            .sorted { $0.weight != $1.weight ? $0.weight > $1.weight : $0.rssi > $1.rssi }
        let heat = s.det?.heat ?? 0
        let alert = st?.wifiAlert == true || st?.tagAlert == true || heat >= 1
        let signals = s.cands.filter { $0.weight >= EvidenceLog.SUSPECT }.count
        let step = s.sweepStep

        Page(alert: alert) {
            Header(link == .connected ? "● Scanning" : link == .searching ? "● Looking for companion" : "○ Not connected", s.room,
                   eyebrowColor: link == .connected ? Sky : link == .searching ? Amber : Slate, onTitle: { rename = true }) {
                StatusChip(link == .connected ? "Companion" : link == .searching ? "Searching" : "Pair",
                           link == .connected ? Leaf : link == .searching ? Amber : Faint,
                           onClick: { if link == .off { onPair() } else { onCompanion() } }) {
                    Ico(.device, Navy, 14)
                }
            }

            // What the companion hears, as a radar: closeness, not direction.
            GlassCard {
                HStack(spacing: 0) {
                    Eyebrow("Nearby")
                    Spacer()
                    Ico(.wifi, st?.wifiAlert == true ? Ember : Slate, 14); HGap(4)
                    Ico(.bt, st?.tagAlert == true ? Ember : Slate, 14); HGap(6)
                    Text(!connected ? "—" : signals == 1 ? "1 signal nearby" : "\(signals) signals nearby")
                        .font(.system(size: 13, weight: .semibold)).foregroundStyle(alert ? Ember : Slate)
                }
                VGap(10)
                Text(!connected ? "Pair the companion to start" : alert ? "Something is here" : "Looks quiet so far").ts(.titleLarge, alert ? Ember : Navy)
                Text(!connected ? "Listens for cameras, trackers and warm electronics." : alert ? "A place to look, not proof." : "Keep sweeping.").ts(.bodySmall)
                VGap(10)
                Radar(cands: Array(cands.prefix(8)), alert: alert, live: connected)
                VGap(8)
                HStack(spacing: 6) {
                    Circle().fill(Paper).overlay(Circle().stroke(Navy, lineWidth: 1.5)).frame(width: 9, height: 9); Text("you").ts(.label)
                    HGap(6); Dot(Ember, 7); Text("strong lead").ts(.label)
                    HGap(6); Dot(Amber, 7); Text("lead").ts(.label)
                    Spacer(minLength: 4)
                    Text("closer in = stronger").ts(.label)
                }
            }

            if !cands.isEmpty {
                GlassCard(pad: 12) {
                    ForEach(Array(cands.enumerated()), id: \.element) { i, c in
                        if i > 0 { HLine() }
                        let lead = c.weight >= EvidenceLog.SUSPECT
                        let strong = lead && c.weight >= 70
                        RowItem(c.radio == "W" ? .wifi : .bt, c.name,
                                "\(c.radio == "W" ? "Wi-Fi" : "Bluetooth") · \(c.rssi) dBm\(c.age > 10 ? " · \(c.age) s ago" : "")",
                                onClick: { onPick(c) }, titleColor: lead ? Navy : Faint,
                                iconBg: strong ? EmberSoft : Tint, iconTint: strong ? Ember : Navy) {
                            if lead { RiskBadge(riskOf(c.weight)) } else { Text("\(c.weight)").ts(.label) }
                            HGap(8); Chevron()
                        }
                    }
                }
            }

            // Room map (Aaron's walk, docs/MAP.md): the design's ROOM MAP card, opened full screen
            GlassCard(pad: 14) {
                HStack(spacing: 12) {
                    IconCircle(.pin, Navy, Paper, 40, square: true)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Room map").ts(.titleMedium, connected ? Navy : Faint)
                        Text("Find where a lead is strongest").ts(.label)
                    }
                    Spacer()
                    Ico(.chevron, connected ? Navy : Faint, 18)
                }
                .tappable({ onOpen("map") }, enabled: connected)
            }

            // The two companion tools, as in the design's IR glint / Thermal cards
            HStack(spacing: 12) {
                let named = st.map { $0.mac != "-" && !$0.mac.isEmpty && !$0.name.trimmingCharacters(in: .whitespaces).isEmpty } ?? false
                ToolCard(ic: .locate, title: "Locate", sub: named ? st!.name : "Hot or cold", enabled: connected) { onOpen("locate") }
                ToolCard(ic: .thermo, title: "Heat",
                         sub: st?.thermal == false ? "No camera" : heat >= 2 ? "Warm spot · strong" : heat == 1 ? "Warm spot" : "Warm electronics",
                         enabled: connected, hot: heat >= 1) { onOpen("heat") }
            }

            // Sweep guide: one step at a time; "next" advances (no sensors drive it here)
            GlassCard {
                HStack { Eyebrow("Sweep guide"); Spacer(); Text("Step \(step + 1) of \(GUIDE.count)").ts(.label) }
                VGap(8)
                HStack(spacing: 5) {
                    ForEach(0..<GUIDE.count, id: \.self) { i in Capsule().fill(i <= step ? Navy : Line).frame(height: 3) }
                }
                VGap(14)
                let (title, body, next) = GUIDE[step]
                HStack(alignment: .top, spacing: 12) {
                    Text("\(step + 1)").font(.system(size: 13, weight: .bold)).foregroundStyle(Paper)
                        .frame(width: 28, height: 28).background(Navy, in: Circle())
                    VStack(alignment: .leading, spacing: 4) {
                        Text(title).ts(.titleMedium)
                        Text(body).ts(.bodySmall)
                    }
                }
                VGap(12)
                HStack(spacing: 10) {
                    Eyebrow("Next")
                    Text(next).ts(.bodySmall, Navy)
                    Spacer()
                    Ico(.arrow, Navy, 16)
                }
                .tappable { s.sweepStep = (step + 1) % GUIDE.count }
            }
            VGap(4)
        }
        .modifier(RenameAlert(shown: $rename, current: s.room, onDone: onRoom))
    }
}

private struct ToolCard: View {
    let ic: Ic; let title: String; let sub: String; let enabled: Bool; var hot = false; let onClick: () -> Void

    init(ic: Ic, title: String, sub: String, enabled: Bool, hot: Bool = false, onClick: @escaping () -> Void) {
        self.ic = ic; self.title = title; self.sub = sub; self.enabled = enabled; self.hot = hot; self.onClick = onClick
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                IconCircle(ic, hot ? Ember : Navy, Paper, 36, square: true)
                Spacer()
                Text("COMPANION").font(.system(size: 9, weight: .bold)).tracking(1).foregroundStyle(Slate)
                    .padding(.horizontal, 8).padding(.vertical, 3).background(Tint, in: Capsule())
            }
            VGap(12)
            HStack {
                Text(title).ts(.titleMedium, enabled ? Navy : Faint)
                Spacer()
                Ico(.arrow, enabled ? Navy : Faint, 16)
            }
            Text(sub).ts(.label, hot ? Ember : Faint).lineLimit(2)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Glass, in: CardShape).overlay(CardShape.stroke(GlassEdge, lineWidth: 1))
        .tappable(onClick, enabled: enabled)
    }
}

// Dark disc, rings, a facing cone and the "you" arrow; each signal is a dot whose
// distance from the centre follows its RSSI. Angles are spread evenly and mean nothing:
// the board has no bearing. Strong leads are ember, leads amber, the rest grey.
struct Radar: View {
    let cands: [Cand]; let alert: Bool; let live: Bool

    var body: some View {
        Canvas { ctx, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2)
            let r = min(size.width, size.height) / 2 * 0.95
            func pt(_ deg: Double, _ d: CGFloat) -> CGPoint {
                CGPoint(x: c.x + d * CGFloat(cos(deg * .pi / 180)), y: c.y + d * CGFloat(sin(deg * .pi / 180)))
            }
            func disc(_ center: CGPoint, _ rad: CGFloat) -> Path { Path(ellipseIn: CGRect(x: center.x - rad, y: center.y - rad, width: 2 * rad, height: 2 * rad)) }

            ctx.fill(disc(c, r), with: .radialGradient(Gradient(colors: [Color(hex: 0x5A4745), Color(hex: 0x2E2626)]),
                                                       center: c, startRadius: 0, endRadius: r))
            var cone = Path(); cone.move(to: c)
            for k in 0...12 { cone.addLine(to: pt(-120 + 60 * Double(k) / 12, r)) }
            cone.closeSubpath()
            ctx.fill(cone, with: .color(Paper.opacity(0.16)))
            for k in 1...3 { ctx.stroke(disc(c, r * CGFloat(k) / 3), with: .color(Paper.opacity(k == 3 ? 0.6 : 0.35)), lineWidth: 1.2) }
            for i in 0..<12 {
                var l = Path(); l.move(to: c); l.addLine(to: pt(Double(i) * 30, r))
                ctx.stroke(l, with: .color(Paper.opacity(0.14)), lineWidth: 1)
            }
            if alert {
                ctx.fill(disc(c, r), with: .radialGradient(Gradient(colors: [Ember.opacity(0.45), .clear]), center: c, startRadius: 0, endRadius: r))
            }
            let n = cands.count
            for (i, d) in cands.enumerated() {
                let a = -90 + 360 * Double(i) / Double(n) + (n > 1 ? 17 : 0)
                let p = pt(a, r * (0.18 + 0.76 * (1 - rssiPct(d.rssi))))
                let col = d.weight >= 70 ? Ember : d.weight >= EvidenceLog.SUSPECT ? Amber : Color(hex: 0xBFC7D5)
                if d.weight >= 70 { ctx.fill(disc(p, 11), with: .color(col.opacity(0.3))) }
                ctx.fill(disc(p, d.weight >= EvidenceLog.SUSPECT ? 5.5 : 4), with: .color(col))
            }
            let s: CGFloat = 13
            var arrow = Path()
            arrow.move(to: CGPoint(x: c.x, y: c.y - s * 1.4)); arrow.addLine(to: CGPoint(x: c.x + s, y: c.y + s))
            arrow.addLine(to: CGPoint(x: c.x, y: c.y + s * 0.45)); arrow.addLine(to: CGPoint(x: c.x - s, y: c.y + s)); arrow.closeSubpath()
            ctx.fill(arrow, with: .color(live ? Paper : Paper.opacity(0.4)))
        }
        .aspectRatio(1.25, contentMode: .fit)
        .frame(maxWidth: .infinity)
    }
}

// ---------------------------------------------------------------- locate (from sweep)
struct LocateScreen: View {
    let onBack: () -> Void
    let onSound: (Bool) -> Void
    let onAuto: () -> Void
    @State private var hist: [Int] = []

    var body: some View {
        let s = AppState.shared
        let loc = s.loc, st = s.status
        let fused = loc?.fused
        let trend: Double = hist.count >= 6
            ? Double(hist.suffix(3).reduce(0, +)) / 3 - Double(hist.dropLast(3).suffix(3).reduce(0, +)) / 3 : 0
        let close = fused.map { $0 > -55 } ?? false
        let hasTarget = st.map { !$0.mac.isEmpty && $0.mac != "-" } ?? false
        let pct = fused.map { rssiPct($0) } ?? 0

        Page(alert: close) {
            SubHeader("Locate", onBack)
            GlassCard {
                HStack {
                    Eyebrow("Companion · \(st?.mode ?? "auto") target"); Spacer()
                    if st?.mode == "fixed" { Chip("Auto", false, onAuto) }
                }
                VGap(6)
                Text(st.flatMap { $0.name.isEmpty ? nil : $0.name } ?? (hasTarget ? "Device" : "Pick a signal on Sweep")).ts(.titleLarge)
                VGap(14)
                ZStack {
                    Circle().fill(RadialGradient(colors: [(close ? Ember : Sky).opacity(0.25 * pct + 0.05), .clear],
                                                 center: .center, startRadius: 0, endRadius: 105))
                    Circle().stroke(Line, lineWidth: 10)
                    Circle().trim(from: 0, to: pct).stroke(close ? Ember : Navy, style: StrokeStyle(lineWidth: 10, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    VStack(spacing: 0) {
                        Text(fused.map { "\($0)" } ?? "…").font(.system(size: 64, weight: .semibold)).foregroundStyle(close ? Ember : Navy)
                        Text("dBm").ts(.label)
                    }
                }
                .padding(10)
                .frame(width: 230, height: 230)
                .frame(maxWidth: .infinity)
                VGap(8)
                Text(fused == nil ? (hasTarget ? "Not heard. Move slowly." : "")
                     : trend > 1.5 ? "Warmer ↑" : trend < -1.5 ? "Colder ↓" : (loc.map { $0.label.lowercased().capitalizingFirst() } ?? ""))
                    .ts(.titleMedium, trend > 1.5 || close ? Ember : Navy)
                    .multilineTextAlignment(.center).frame(maxWidth: .infinity)
                VGap(12)
                HStack(spacing: 10) {
                    Chip("Wi-Fi \(loc?.wifi.map(String.init) ?? "–")", false, {}, icon: .wifi)
                    Chip("Bluetooth \(loc?.ble.map(String.init) ?? "–")", false, {}, icon: .bt)
                }
            }
            GlassCard(pad: 12) {
                RowItem(.sound, "Companion clicks", "Faster as you get closer", square: true) {
                    PToggle(st?.sound ?? true, onSound, enabled: st != nil)
                }
            }
            Text("Above −55 dBm: within arm's reach.").ts(.label)
        }
        .onChange(of: fused) { _, f in if let f, hist.last != f { hist = Array((hist + [f]).suffix(8)) } }
    }
}

extension String {
    func capitalizingFirst() -> String { prefix(1).uppercased() + dropFirst() }
}

// ---------------------------------------------------------------- heat (from sweep)
private let STOPS: [(Double, (Double, Double, Double))] = [
    (0, (0x1B, 0x0C, 0x41)), (0.25, (0x78, 0x1C, 0x6D)), (0.5, (0xCF, 0x44, 0x46)),
    (0.75, (0xF9, 0x9E, 0x1B)), (1, (0xFC, 0xFF, 0xA4)),
]

/// Inferno-like ramp, same stops as the Android heat view.
func heatColor(_ v: Float) -> Color {
    let x = min(1, max(0, Double(v)))
    for i in 1..<STOPS.count where x <= STOPS[i].0 {
        let (a, ca) = STOPS[i - 1], (b, cb) = STOPS[i]
        let t = (x - a) / (b - a)
        return Color(.sRGB, red: (ca.0 + (cb.0 - ca.0) * t) / 255, green: (ca.1 + (cb.1 - ca.1) * t) / 255,
                     blue: (ca.2 + (cb.2 - ca.2) * t) / 255)
    }
    let l = STOPS.last!.1
    return Color(.sRGB, red: l.0 / 255, green: l.1 / 255, blue: l.2 / 255)
}

struct HeatScreen: View {
    let onBack: () -> Void

    var body: some View {
        let s = AppState.shared
        let det = s.det, st = s.status
        let level = det?.heat ?? 0
        Page(alert: level >= 1) {
            SubHeader("Heat", onBack)
            GlassCard {
                HStack {
                    Eyebrow("Companion · thermal"); Spacer()
                    Text(level == 2 ? "Warm spot · strong" : level == 1 ? "Warm spot" : s.frame == nil ? "" : "Nothing warm")
                        .font(.system(size: 13, weight: .semibold)).foregroundStyle(level >= 1 ? Ember : Slate)
                }
                VGap(10)
                if let f = s.frame, f.count == W * H {
                    let lo = f.min()!, hi = f.max()!, span = max(hi - lo, 0.5)
                    Canvas { ctx, size in
                        let cw = size.width / CGFloat(W), ch = size.height / CGFloat(H)
                        for y in 0..<H { for x in 0..<W {
                            ctx.fill(Path(CGRect(x: CGFloat(x) * cw, y: CGFloat(y) * ch, width: cw + 0.5, height: ch + 0.5)),
                                     with: .color(heatColor((f[y * W + x] - lo) / span)))
                        } }
                        if let d = det, d.x >= 0, nowMs() - d.at < 3000 {
                            let r = cw * 2.5
                            let cx = (CGFloat(d.x) + 0.5) * cw, cy = (CGFloat(d.y) + 0.5) * ch
                            ctx.stroke(Path(ellipseIn: CGRect(x: cx - r, y: cy - r, width: 2 * r, height: 2 * r)), with: .color(.white), lineWidth: 1.5)
                        }
                    }
                    .aspectRatio(CGFloat(W) / CGFloat(H), contentMode: .fit)
                    .background(Color.black)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    VGap(10)
                    HStack {
                        if let d = det, d.x >= 0 { Text("+\(f1(d.dc)) °C").ts(.bodySmall, Navy) }
                        Spacer()
                        Text("\(f1(lo))° – \(f1(hi))°").ts(.label)
                    }
                    if s.debug {
                        HStack(spacing: 16) {
                            Flag("R", det?.r); Flag("A", det?.a); Flag("S", det.flatMap { $0.s })
                            Text("\(f1(s.fps)) fps").ts(.label)
                        }
                    }
                } else {
                    Text(st?.thermal == false ? "No camera" : "Waiting…").ts(.bodySmall)
                }
            }
            Text("A warm spot is a place to look, not proof.").ts(.label)
        }
    }
}

struct Flag: View {
    let name: String; let on: Bool?
    init(_ name: String, _ on: Bool?) { self.name = name; self.on = on }
    var body: some View {
        HStack(spacing: 5) { Dot(on == true ? Ember : on == nil ? Line : Leaf); Text(name).ts(.label) }
    }
}

// ---------------------------------------------------------------- log
private let WINDOWS: [(String, Int64)] = [("24 h", 1), ("7 days", 7), ("30 days", 30), ("All", 0)]

private func fmt(_ pattern: String, _ ms: Int64) -> String {
    let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = pattern
    return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
}

struct LogScreen: View {
    let onExport: () -> Void
    @State private var win = 1

    var body: some View {
        let log = EvidenceLog.shared
        let all = log.entries
        let now = nowMs()
        let days = WINDOWS[win].1
        let since: Int64 = days == 0 ? 0 : now - days * 86_400_000
        let entries = all.filter { $0.at >= since }.sorted { $0.at > $1.at }
        let nSweeps = log.sweeps.filter { $0 >= since }.count
        let flagged = Set(entries.map { $0.mac + $0.kind }).count
        let high = entries.filter { $0.risk == .high }.count
        // group by day, newest day first, keeping the entries' order
        var groups: [(String, [Entry])] = []
        for e in entries {
            let d = fmt("EEE, MMM d", e.at)
            if groups.last?.0 == d { groups[groups.count - 1].1.append(e) } else { groups.append((d, [e])) }
        }

        return Page {
            Header("Detection history", "Log")   // the design's calendar button is not built: no date picker yet
            Segmented(options: WINDOWS.map(\.0), selected: win) { win = $0 }
            GlassCard {
                HStack(alignment: .top) {
                    BigStat(n: nSweeps, label: "Sweeps"); BigStat(n: flagged, label: "Devices flagged"); BigStat(n: high, label: "High risk", color: Ember)
                }
                VGap(14)
                WeekBars(all: all)
            }
            if entries.isEmpty {
                GlassCard {
                    Text(all.isEmpty ? "No sweeps yet" : "Nothing in this window").ts(.titleMedium)
                    Text("Anything flagged is listed here, on this phone only.").ts(.bodySmall)
                }
            }
            ForEach(groups, id: \.0) { day, list in
                VStack(alignment: .leading, spacing: 8) {
                    Eyebrow(day)
                    GlassCard(pad: 12) {
                        ForEach(Array(list.enumerated()), id: \.offset) { i, e in
                            if i > 0 { HLine() }
                            RowItem(e.kind == "wifi" ? .camera : e.kind == "ble" ? .bt : .thermo,
                                    "\(e.name) · \(e.kind == "wifi" ? "Wi-Fi" : e.kind == "ble" ? "BLE" : "Heat")",
                                    "\(e.room) · \(fmt("h:mm a", e.at))\(e.kind != "heat" ? " · \(e.rssi) dBm" : "")", trailing: {
                                RiskBadge(e.risk)   // rows open nothing yet, so no chevron
                            })
                        }
                    }
                }
            }
            PillButton("Export evidence report", onExport, wide: true, icon: .download, enabled: !all.isEmpty)
            Text("CSV with times, rooms, addresses and signal readings.").ts(.label)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.horizontal, 8)
            VGap(4)
        }
    }
}

private struct BigStat: View {
    let n: Int; let label: String; var color: Color = Navy
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("\(n)").font(.system(size: 30, weight: .semibold)).foregroundStyle(color)
            Text(label).ts(.label)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// Entries per day for the last seven days, today on the right
private struct WeekBars: View {
    let all: [Entry]
    var body: some View {
        let cal = Calendar.current
        let today = cal.startOfDay(for: Date())
        let days: [(String, Int)] = (0...6).reversed().map { back in
            let start = cal.date(byAdding: .day, value: -back, to: today)!
            let ms = Int64(start.timeIntervalSince1970 * 1000)
            return (fmt("EEEEE", ms), all.filter { $0.at >= ms && $0.at < ms + 86_400_000 }.count)
        }
        let mx = max(1, days.map(\.1).max() ?? 1)
        return HStack(alignment: .bottom, spacing: 10) {
            ForEach(Array(days.enumerated()), id: \.offset) { i, d in
                VStack(spacing: 6) {
                    RoundedRectangle(cornerRadius: 5).fill(d.1 == 0 ? Line : i == 6 ? Navy : Color(hex: 0xB7C3D6))
                        .frame(height: 6 + 30 * CGFloat(d.1) / CGFloat(mx))
                    Text(d.0).ts(.label, i == 6 ? Navy : Faint)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }
}

// ---------------------------------------------------------------- help
private let LINES: [(String, String, String)] = [
    ("National Domestic Violence Hotline", "24/7 · or text START to 88788", "1-800-799-7233"),
    ("VictimConnect Resource Center", "Stalking & crime victim support", "1-855-484-2846"),
    ("SafeLink · Massachusetts", "Statewide DV hotline · 24/7", "1-877-785-2020"),
    ("RAINN Sexual Assault Hotline", "24/7 · Confidential", "1-800-656-4673"),
]

struct HelpScreen: View {
    let onDial: (String) -> Void
    var body: some View {
        Page {
            Header("You are not alone", "Help")
            GlassCard(fill: Paper.opacity(0.92)) {
                HStack(alignment: .top, spacing: 12) {
                    IconCircle(.alert, EmberSoft, Ember)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("In immediate danger?").ts(.titleMedium)
                        Text("Call emergency services now. Say your address first if you can.").ts(.bodySmall)
                    }
                }
                VGap(14)
                PillButton("Call 911", { onDial("911") }, wide: true, color: Ember, icon: .phone)
            }
            GlassCard {
                HStack { Eyebrow("Support lines"); Spacer(); Text("Free · Confidential").ts(.label) }
                VGap(4)
                ForEach(Array(LINES.enumerated()), id: \.offset) { i, l in
                    if i > 0 { HLine() }
                    HStack {
                        VStack(alignment: .leading, spacing: 0) {
                            Text(l.0).font(.system(size: 15, weight: .semibold)).foregroundStyle(Navy)
                            Text(l.1).ts(.label)
                            VGap(3)
                            Text(l.2).font(.system(size: 15, weight: .bold)).foregroundStyle(Navy)
                        }
                        Spacer()
                        Ico(.phone, Paper, 18).frame(width: 44, height: 44).background(Navy, in: Circle()).tappable { onDial(l.2) }
                    }
                    .padding(.vertical, 12)
                }
            }
            GlassCard(fill: Tint.opacity(0.7)) {
                HStack(spacing: 10) {
                    Ico(.info, Slate, 18)
                    Text("Calls show up in your phone's call history. Clear it if someone else might check your phone.").ts(.bodySmall)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- profile + companion device
struct ProfileScreen: View {
    let onPair: () -> Void
    let onStop: () -> Void
    let onSend: (String) -> Void
    let onClearLog: () -> Void
    let onRoom: (String) -> Void
    @State private var rename = false
    @State private var confirmClear = false

    var body: some View {
        let s = AppState.shared
        let link = s.link, st = s.status, dev = s.device
        let connected = link == .connected
        let transportName = s.transport == "bridge" ? "Laptop bridge" : "Bluetooth"
        let nEntries = EvidenceLog.shared.entries.count

        Page {
            Header("Settings", "Profile")

            // The companion's "connected screen": its state, and its own screen mirrored
            GlassCard {
                HStack {
                    Eyebrow("Companion device"); Spacer()
                    StatusChip(link == .connected ? "Connected" : link == .searching ? "Searching…" : "Not connected",
                               link == .connected ? Leaf : link == .searching ? Amber : Faint)
                }
                VGap(12)
                HStack(spacing: 12) {
                    IconCircle(.device, Navy, Paper, 44)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Phygital companion").ts(.titleMedium)
                        // TimelineView: "synced 2 s ago" keeps ticking between lines
                        TimelineView(.periodic(from: .now, by: 1)) { _ in
                            Text(connected ? "\(transportName) · synced \(ago(s.lastLineAt))" : s.lastLineAt > 0 ? "Last seen \(ago(s.lastLineAt))" : "Pair to start a sweep").ts(.bodySmall)
                        }
                    }
                }
                VGap(14)
                HStack(alignment: .top) { Spec("Model", "XIAO ESP32-S3 · Rev A"); Spec("Firmware", dev.map { "v\($0.fw)" } ?? "—") }
                VGap(10)
                HStack(alignment: .top) {
                    Spec("Sensors", st == nil ? "Wi-Fi · BLE · Thermal" : "Wi-Fi · BLE" + (st?.thermal == true ? " · Thermal" : " · no camera"))
                    Spec("Link", connected ? transportName + ((s.transport == "ble" ? dev?.mtu : nil).map { " · MTU \($0)" } ?? "") : "—")
                }
                VGap(16)
                Eyebrow("Its own screen")
                VGap(8)
                HStack(spacing: 6) {
                    ForEach(Array(PAGE_NAMES.enumerated()), id: \.offset) { i, n in
                        Chip(n.lowercased().capitalizingFirst(), st?.page == i, { onSend("PAGE,\(i)") }, enabled: connected)
                    }
                }
                VGap(6)
                Text(connected ? "What it shows on its own screen. Tap to switch." : "Four pages, one button.").ts(.label)
                VGap(14)
                HStack(spacing: 10) {
                    if connected {
                        PillButton("Find device", { onSend("PING") }, wide: true, filled: false, icon: .vibrate)
                        PillButton("Unpair", onStop, wide: true, filled: false, icon: .link)
                    } else {
                        PillButton(link == .searching ? "Searching…" : "Pair companion", onPair, wide: true, icon: .device, enabled: link == .off)
                    }
                }
            }

            GlassCard(pad: 12) {
                RowItem(.vibrate, "Discreet mode", "No chirps or clicks", square: true) {
                    PToggle(st?.sound == false, { onSend("SOUND,\($0 ? 0 : 1)") }, enabled: connected)
                }
                HLine()
                RowItem(.pin, "Room", s.room, onClick: { rename = true }, square: true) { Chevron() }
                HLine()
                RowItem(.shield, "Data & privacy", "\(nEntries) readings, on this phone only",
                        onClick: { if nEntries > 0 { confirmClear = true } }, square: true, trailing: {
                    Text(nEntries == 0 ? "" : "Clear").font(.system(size: 13, weight: .semibold)).foregroundStyle(Ember)
                })
                HLine()
                RowItem(.info, "Debug", "Raw lines and transport", square: true) {
                    PToggle(s.debug, { s.debug = $0 })
                }
            }
            Text("Listens only. A lead is a place to look, not proof.").ts(.label)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.horizontal, 8)
            VGap(4)
        }
        .modifier(RenameAlert(shown: $rename, current: s.room, onDone: onRoom))
        .alert("Clear the log?", isPresented: $confirmClear) {
            Button("Clear", role: .destructive) { onClearLog() }
            Button("Keep", role: .cancel) {}
        } message: {
            Text("Every sweep and reading on this phone is deleted. This cannot be undone.")
        }
    }
}

private struct Spec: View {
    let label: String; let value: String
    init(_ label: String, _ value: String) { self.label = label; self.value = value }
    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label).ts(.label)
            Text(value).font(.system(size: 15, weight: .semibold)).foregroundStyle(Navy)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// ---------------------------------------------------------------- debug
struct DebugScreen: View {
    let onConnect: () -> Void
    let onSend: (String) -> Void
    let hasSpire: Bool
    @State private var cmd = ""

    var body: some View {
        @Bindable var s = AppState.shared
        Backdrop {
            VStack(alignment: .leading, spacing: 10) {
                Header("Internal", "Debug")
                HStack(spacing: 8) {
                    // no "usb" on iOS: the phone can't host the board's USB serial
                    ForEach(["ble", "bridge"], id: \.self) { t in Chip(t, s.transport == t, { s.transport = t }) }
                    Button("connect", action: onConnect).foregroundStyle(Navy)
                        .padding(.horizontal, 14).padding(.vertical, 8).overlay(Capsule().stroke(Line))
                }
                if s.transport == "bridge" {
                    TextField("laptop host:port", text: $s.bridgeHost)
                        .textFieldStyle(.roundedBorder).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .keyboardType(.numbersAndPunctuation)
                }
                HStack {
                    Text(hasSpire ? "S model (internal only)" : "S model (spire.onnx not bundled)").ts(.bodySmall)
                    HGap(8); PToggle(s.runSpire, { s.runSpire = $0 }, enabled: hasSpire)
                }
                Text(s.info).ts(.label)
                HStack(spacing: 8) {
                    TextField("command", text: $cmd)
                        .textFieldStyle(.roundedBorder).textInputAutocapitalization(.characters).autocorrectionDisabled()
                        .onSubmit(sendCmd)
                    Button("send", action: sendCmd).foregroundStyle(Navy)
                        .padding(.horizontal, 14).padding(.vertical, 8).overlay(Capsule().stroke(Line))
                }
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 1) {
                            ForEach(Array(s.lines.enumerated()), id: \.offset) { i, l in
                                Text(l).font(.system(size: 11, design: .monospaced)).foregroundStyle(Slate).id(i)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).padding(8)
                    }
                    .onChange(of: s.lines.count) { _, n in if n > 0 { proxy.scrollTo(n - 1, anchor: .bottom) } }
                }
                .background(Glass, in: RoundedRectangle(cornerRadius: 14))
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(GlassEdge, lineWidth: 1))
            }
            .padding(18)
        }
    }

    private func sendCmd() {
        let c = cmd.trimmingCharacters(in: .whitespaces)
        if !c.isEmpty { onSend(c); cmd = "" }
    }
}
