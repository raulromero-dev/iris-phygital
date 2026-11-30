import SwiftUI

// Screens in look v2 (Figma slide, 2026-11-22), ported from app/…/Screens.kt: Sweep,
// Log, Help, Profile (with the companion device), Heat opened from Sweep, and the debug
// screen. Locate (room map + hot/cold) is in MapScreen.swift. Calm wording: a lead is
// "something to look at", never a verdict.

let PAGE_NAMES = ["HEAT", "WIFI", "LOCATOR", "TRACKERS"]   // the companion's own screen, PAGE,<0-3>

struct Page<Content: View>: View {
    var alert = false
    let content: Content
    init(alert: Bool = false, @ViewBuilder content: () -> Content) { self.alert = alert; self.content = content() }
    var body: some View {
        Backdrop(alert: alert) {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) { content }
                    .padding(.horizontal, 16).padding(.top, 14).padding(.bottom, 20)
            }
        }
    }
}

/// Page title on the pink top: caps eyebrow + big title in Coco's Black, a pill or button on the right.
struct Header<Right: View>: View {
    let eyebrow: String; let title: String
    var onTitle: (() -> Void)? = nil; var onBack: (() -> Void)? = nil
    let right: Right

    init(_ eyebrow: String, _ title: String, onTitle: (() -> Void)? = nil, onBack: (() -> Void)? = nil,
         @ViewBuilder right: () -> Right = { EmptyView() }) {
        self.eyebrow = eyebrow; self.title = title; self.onTitle = onTitle; self.onBack = onBack; self.right = right()
    }

    var body: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 4) {
                if !eyebrow.isEmpty { Eyebrow(eyebrow, HeadInkSoft).lineLimit(1) }
                HStack(spacing: 10) {
                    if let onBack { Ico(.back, HeadInk, 24).frame(width: 30, height: 40).tappable(onBack) }
                    Text(title).ts(.headline, HeadInk).lineLimit(1).minimumScaleFactor(0.7)
                    if onTitle != nil { Ico(.edit, HeadInkSoft, 16) }
                }
                .tappable(onTitle)
            }
            Spacer(minLength: 8)
            right
        }
        .padding(.top, 8).padding(.bottom, 4)
    }
}

/// Round light button in the header (the design's calendar / sign-out buttons).
struct HeaderButton: View {
    let ic: Ic; let action: () -> Void
    var body: some View {
        Ico(ic, CocoBlack, 22).frame(width: 46, height: 46).background(LightPill, in: Circle()).tappable(action)
    }
}

/// The companion's name as the user sees it: what the board reports while connected, else
/// what this phone remembers for the chosen board (Companions in Link.swift); nil if unnamed.
func companionName() -> String? {
    if let n = AppState.shared.device?.name.trimmingCharacters(in: .whitespaces), !n.isEmpty { return n }
    return Companions.shared.chosen.flatMap { Companions.shared.name($0) }
}

/// A name cut to fit the header pill beside the page title.
func short(_ s: String, _ max: Int = 14) -> String { s.count <= max ? s : String(s.prefix(max - 1)) + "…" }

/// The companion's state as the header pill: "● Aaron's" (its name, 2026-11-23; "Companion"
/// if it has none), "● Searching", "○ Pair".
struct CompanionPill: View {
    let onPair: () -> Void; let onOpen: () -> Void
    var body: some View {
        let link = AppState.shared.link
        StatusChip(link == .connected ? short(companionName() ?? "Companion") : link == .searching ? "Searching" : "Pair",
                   link == .connected ? Good : link == .searching ? Warn : TextLo,
                   onClick: { if link == .off { onPair() } else { onOpen() } }) {
            Ico(.device, TextHi, 15)
        }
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
// The design's landing screen is a sign-in; the app has no accounts (the log stays on
// the phone), so this keeps the v1 welcome words in the v2 look.
struct WelcomeScreen: View {
    let onContinue: () -> Void
    var body: some View {
        Backdrop {
            VStack(alignment: .leading) {
                Spacer()
                ZStack {
                    Path { p in
                        let c = CGPoint(x: 75, y: 75), r: CGFloat = 75
                        p.move(to: CGPoint(x: c.x, y: c.y - r)); p.addLine(to: CGPoint(x: c.x + r, y: c.y))
                        p.addLine(to: CGPoint(x: c.x, y: c.y + r)); p.addLine(to: CGPoint(x: c.x - r, y: c.y)); p.closeSubpath()
                    }
                    .stroke(CocoBlack, lineWidth: 2)
                    Text("iris").font(.system(size: 26, weight: .medium)).foregroundStyle(CocoBlack)
                }
                .frame(width: 150, height: 150).frame(maxWidth: .infinity)
                Spacer()
                GlassCard(pad: 24) {
                    Text("Feel safe in any room again.").ts(.headline)
                    VGap(10)
                    Text("Check for hidden cameras and trackers with your phone and a small companion. Nothing joins a network.").ts(.body, TextMid)
                    VGap(22)
                    PillButton("Continue", onContinue, wide: true, trailing: .arrow, caps: true)
                    VGap(14)
                    HStack(spacing: 8) {
                        Ico(.lock, TextLo, 14)
                        Text("Your log stays on this phone unless you export it.").ts(.label)
                    }
                }
                VGap(8)
            }
            .padding(16)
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

/// What the flower in the middle of Sweep says.
enum FlowerMode {
    case idle(String, String)           // not paired
    case progress(CGFloat)              // nothing found yet: share of the sweep guide done
    case risk(Risk, Int)                // something to look at: the highest risk and how many leads
}

struct SweepScreen: View {
    let onPair: () -> Void
    let onCompanion: () -> Void
    let onPick: (Cand) -> Void
    let onOpen: (String) -> Void
    let onRoom: (String) -> Void
    @State private var rename = false
    @State private var tab = 0                       // 0 Around you, 1 Mine (Known.swift)
    @State private var marking: Cand?
    @State private var editing: Known?
    @State private var draft = ""

    var body: some View {
        let s = AppState.shared
        let known = KnownDevices.shared.list
        let link = s.link, st = s.status
        let connected = link == .connected
        // The user's own devices leave "Around you", the flower and the count;
        // the board still hears them and they stay listed under Mine.
        let mineKeys = Set(known.map(\.key))
        let around = s.cands.filter { !mineKeys.contains(KnownDevices.key($0)) }
        let cands = (s.debug ? around : around.filter { $0.weight >= EvidenceLog.SUSPECT })
            .sorted { $0.weight != $1.weight ? $0.weight > $1.weight : $0.rssi > $1.rssi }
        let suspects = around.filter { $0.weight >= EvidenceLog.SUSPECT }
        let heat = s.det?.heat ?? 0
        // Flower: a strong heat verdict counts as a high lead, a single-method one as medium
        // (the log already files a strong heat verdict at weight 70). Display only.
        let risks = suspects.map { riskOf($0.weight) } + (heat >= 2 ? [.high] : heat == 1 ? [.medium] : [])
        let top: Risk? = risks.contains(.high) ? .high : risks.contains(.medium) ? .medium : risks.isEmpty ? nil : .low
        // Bluetooth alert: every tracker is in the DEV list, so if all Bluetooth leads are the
        // user's own they explain it. The Wi-Fi alert stays as the board sends it: it can also
        // come from streaming or camera-like network names that DEV doesn't list.
        let btOwnOnly = s.cands.contains { $0.radio == "B" && $0.weight >= EvidenceLog.SUSPECT }
            && !around.contains { $0.radio == "B" && $0.weight >= EvidenceLog.SUSPECT }
        let alert = st?.wifiAlert == true || (st?.tagAlert == true && !btOwnOnly) || heat >= 1
        let step = s.sweepStep
        // Not connected, the flower itself is the pair button (2026-11-23; was "Tap Pair to start",
        // pointing at the small header pill)
        let mode: FlowerMode = !connected
            ? .idle(link == .searching ? "Searching" : "Not paired",
                    link == .searching ? "for " + (companionName() ?? "the companion") : "Tap here to pair")
            : top.map { .risk($0, risks.count) } ?? .progress(CGFloat(step) / CGFloat(GUIDE.count))

        Page(alert: alert) {
            Header("Scanning Wi-Fi + BLE", "Sweep", right: {
                CompanionPill(onPair: onPair, onOpen: onCompanion)
            })

            Flower(mode: mode)
                .padding(.horizontal, 2)
                .contentShape(Circle())
                .onTapGesture { if link == .off { onPair() } }
                .accessibilityAddTraits(link == .off ? .isButton : [])

            // Date and room above the list, as in the design; the room name stays editable
            HStack(spacing: 6) {
                TimelineView(.periodic(from: .now, by: 30)) { ctx in
                    Text(ctx.date.formatted(.dateTime.month(.abbreviated).day().year()) + " · " + ctx.date.formatted(date: .omitted, time: .shortened))
                }
                Text("·")
                Text(s.room).underline().tappable { rename = true }
            }
            .font(.system(size: 14)).foregroundStyle(TextMid)
            .padding(.leading, 8)

            // Around you / Mine (Known.swift)
            if connected || !known.isEmpty {
                HStack(spacing: 8) {
                    Chip("Around you · \(cands.count)", tab == 0, { tab = 0 })
                    Chip("Mine · \(known.count)", tab == 1, { tab = 1 })
                }
            }

            if tab == 0 && !cands.isEmpty {
                GlassCard(pad: 14) {
                    ForEach(Array(cands.enumerated()), id: \.element) { i, c in
                        if i > 0 { HLine() }
                        let lead = c.weight >= EvidenceLog.SUSPECT
                        let r = riskOf(c.weight)
                        RowItem(c.radio == "W" ? .wifi : .bt, c.name,
                                "\(c.radio == "W" ? "Wi-Fi" : "Bluetooth") · \(c.rssi) dBm\(c.age > 10 ? " · \(c.age) s ago" : "")",
                                onClick: { onPick(c) }, titleColor: lead ? TextHi : TextLo,
                                iconBg: lead && r == .high ? Accent : lead && r == .medium ? Warn.opacity(0.25) : Color.black.opacity(0.35),
                                iconTint: lead && r == .medium ? Warn : TextHi,
                                onLongClick: { draft = c.name; marking = c },
                                onConfirm: c.radio == "W" ? { ConfirmRun.shared.start(mac: c.mac, name: c.name); onOpen("confirm") } : nil) {
                            if !lead { Text("\(c.weight)").ts(.label) }     // debug only: below the suspect line
                            else if r != .high { RiskBadge(r) }
                            HGap(6); Chevron()
                        }
                    }
                    VGap(6)
                    Text("Hold a device to mark it as yours.").ts(.label)
                }
            } else if tab == 0 && connected {
                GlassCard {
                    Text("Nothing to look at yet").ts(.titleMedium)
                    VGap(4)
                    Text("Keep sweeping. Anything that looks like a camera or tracker shows up here.").ts(.bodySmall)
                }
            }

            if tab == 1 {
                GlassCard(pad: 14) {
                    if known.isEmpty {
                        Text("Nothing marked yet").ts(.titleMedium)
                        VGap(4)
                        Text("Under Around you, hold one of your own devices (your Tile, your AirTag) to mark it as yours.").ts(.bodySmall)
                    }
                    ForEach(Array(known.sorted { $0.lastSeen > $1.lastSeen }.enumerated()), id: \.element) { i, k in
                        if i > 0 { HLine() }
                        let now = s.cands.first { KnownDevices.key($0) == k.key }
                        RowItem(k.radio == "W" ? .wifi : .bt, k.label,
                                "\(k.kind)\(now.map { " · \($0.rssi) dBm now" } ?? " · not heard")\(k.rotates ? " · changes address" : "")",
                                onClick: { draft = k.label; editing = k }) { Chevron() }
                    }
                    if !known.isEmpty {
                        VGap(6)
                        Text("Still heard, just no alerts. Tap one to rename it or put it back.").ts(.label)
                    }
                }
            }

            // Follow check (Follow.swift): has an unknown tracker stayed with you across places?
            FollowCard(onOpen: { onOpen("follow") })

            // The companion's tools (the design's IR glint card is not built: Locate takes its place)
            HStack(alignment: .top, spacing: 12) {
                let named = st.map { $0.mac != "-" && !$0.mac.isEmpty && !$0.name.trimmingCharacters(in: .whitespaces).isEmpty } ?? false
                ToolCard(ic: .locate, tag: "Device", title: "Locate", sub: named ? st!.name : "Room map, hot or cold",
                         enabled: connected) { onOpen("locate") }
                ToolCard(ic: .thermo, tag: "Device", title: "Thermal",
                         sub: st?.thermal == false ? "No camera" : heat >= 2 ? "Warm spot · strong" : heat == 1 ? "Warm spot" : "See warm electronics",
                         enabled: connected, hot: heat >= 1) { onOpen("heat") }
            }

            SweepGuideCard(step: step) { s.sweepStep = step >= GUIDE.count ? 0 : step + 1 }
        }
        .modifier(RenameAlert(shown: $rename, current: s.room, onDone: onRoom))
        .alert("This is mine", isPresented: Binding(get: { marking != nil }, set: { if !$0 { marking = nil } }), presenting: marking) { c in
            TextField("Name", text: $draft)
            Button("Mark as mine") { KnownDevices.shared.add(c, label: draft.trimmingCharacters(in: .whitespaces)) }
            Button("Cancel", role: .cancel) {}
        } message: { c in
            Text("It stays listed under Mine and no longer raises an alert. The companion still hears it." +
                 (Known.rotating(String(c.radio), c.name) ? " This tag changes its address about every 15 minutes, so it may show up again." : ""))
        }
        .alert("Your device", isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } }), presenting: editing) { k in
            TextField("Name", text: $draft)
            Button("Save") { KnownDevices.shared.rename(k, draft.trimmingCharacters(in: .whitespaces)) }
            Button("Not mine", role: .destructive) { KnownDevices.shared.remove(k) }
            Button("Cancel", role: .cancel) {}
        } message: { k in Text("\(k.kind) · \(k.mac)") }
    }
}

/// The four petals and the disc in the middle (the design's main Sweep layout): dark
/// translucent petals straight on the backdrop, so they pick up its pink and green.
struct Flower: View {
    let mode: FlowerMode

    var body: some View {
        GeometryReader { g in
            let u = min(g.size.width, g.size.height) / 380        // design units: the flower is 380 pt wide at 412 pt
            let c = CGPoint(x: g.size.width / 2, y: g.size.height / 2)
            ZStack {
                Canvas { ctx, _ in
                    var petals = Path()
                    for (dx, dy) in [(0.0, -1.0), (-1.0, 0.0), (1.0, 0.0), (0.0, 1.0)] {
                        let pc = CGPoint(x: c.x + dx * 125 * u, y: c.y + dy * 125 * u)
                        petals.addEllipse(in: CGRect(x: pc.x - 65 * u, y: pc.y - 65 * u, width: 130 * u, height: 130 * u))
                    }
                    petals.addEllipse(in: CGRect(x: c.x - 118 * u, y: c.y - 118 * u, width: 236 * u, height: 236 * u))
                    ctx.fill(petals, with: .color(Color(hex: 0x1B1416).opacity(0.6)))   // one union: overlaps don't darken
                    let core = CGRect(x: c.x - 110 * u, y: c.y - 110 * u, width: 220 * u, height: 220 * u)
                    ctx.fill(Path(ellipseIn: core), with: .color(Solid))
                    switch mode {
                    case .risk(let r, _):
                        let col = r == .high ? Accent : r == .medium ? Warn : SilverFern
                        ctx.stroke(Path(ellipseIn: core.insetBy(dx: 10 * u, dy: 10 * u)), with: .color(col), lineWidth: 3.5 * u)
                        ctx.stroke(Path(ellipseIn: core.insetBy(dx: -16 * u, dy: -16 * u)), with: .color(col.opacity(0.45)), lineWidth: 1.5 * u)
                    case .progress(let pct):
                        var arc = Path()
                        arc.addArc(center: c, radius: 100 * u, startAngle: .degrees(-90), endAngle: .degrees(-90 + 360 * Double(max(0.001, pct))), clockwise: false)
                        ctx.stroke(arc, with: .color(TextHi), style: StrokeStyle(lineWidth: 3 * u, lineCap: .round))
                    case .idle: break
                    }
                }
                VStack(spacing: 6 * u) {
                    switch mode {
                    case .risk(let r, let n):
                        Text("\(r.label) risk").font(.system(size: 34 * u, weight: .medium))
                        Text(n == 1 ? "1 lead to check" : "\(n) leads to check").font(.system(size: 18 * u))
                    case .progress(let pct):
                        Text("\(Int((pct * 100).rounded()))%").font(.system(size: 40 * u, weight: .medium))
                        Text(pct >= 1 ? "swept · nothing found" : "complete").font(.system(size: 18 * u))
                    case .idle(let a, let b):
                        Text(a).font(.system(size: 28 * u, weight: .medium))
                        Text(b).font(.system(size: 16 * u)).foregroundStyle(TextMid)
                    }
                }
                .foregroundStyle(TextHi).multilineTextAlignment(.center)
                .frame(width: 190 * u)
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityElement(children: .combine)
    }
}

/// Sweep guide in the design's card: progress bars, the numbered step, "NEXT".
/// Step 4 (past the last) is "done": the flower then reads 100 %.
struct SweepGuideCard: View {
    let step: Int; let onNext: () -> Void
    var body: some View {
        GlassCard(pad: 18) {
            HStack {
                Eyebrow("Sweep guide", TextHi)
                Spacer()
                Text(step >= GUIDE.count ? "Done" : "Step \(step + 1) of \(GUIDE.count)").ts(.bodySmall)
            }
            VGap(12)
            HStack(spacing: 6) {
                ForEach(0..<GUIDE.count, id: \.self) { i in Capsule().fill(i < step || (i == step && step < GUIDE.count) ? TextHi : Color.white.opacity(0.22)).frame(height: 3) }
            }
            VGap(16)
            if step < GUIDE.count {
                let (title, body, next) = GUIDE[step]
                HStack(alignment: .top, spacing: 12) {
                    Text("\(step + 1)").font(.system(size: 15, weight: .semibold)).foregroundStyle(TextHi)
                        .frame(width: 28, height: 28).background(Accent, in: Circle())
                    VStack(alignment: .leading, spacing: 4) {
                        Text(title).ts(.titleMedium)
                        Text(body).ts(.body, TextMid)
                    }
                }
                VGap(16)
                HStack(spacing: 10) {
                    Eyebrow("Next", AccentText)
                    Text(next).ts(.body, TextMid)
                    Spacer()
                    Ico(.arrow, TextHi, 16)
                }
                .tappable(onNext)
            } else {
                HStack(alignment: .top, spacing: 12) {
                    Ico(.check, TextHi, 16).frame(width: 28, height: 28).background(Good, in: Circle())
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Sweep done").ts(.titleMedium)
                        Text("Anything flagged is in the log.").ts(.body, TextMid)
                    }
                }
                VGap(16)
                HStack { Eyebrow("Start again", AccentText); Spacer(); Ico(.arrow, TextHi, 16) }.tappable(onNext)
            }
        }
    }
}

private struct ToolCard: View {
    let ic: Ic; let tag: String; let title: String; let sub: String; let enabled: Bool; var hot = false; let onClick: () -> Void

    init(ic: Ic, tag: String, title: String, sub: String, enabled: Bool, hot: Bool = false, onClick: @escaping () -> Void) {
        self.ic = ic; self.tag = tag; self.title = title; self.sub = sub; self.enabled = enabled; self.hot = hot; self.onClick = onClick
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                IconCircle(ic, hot ? Accent : Color.black.opacity(0.4), TextHi, 36)
                Spacer()
                Text(tag.uppercased()).font(.system(size: 11, weight: .semibold)).tracking(1.4).foregroundStyle(TextMid)
                    .padding(.horizontal, 9).padding(.vertical, 4).background(Color.black.opacity(0.35), in: Capsule())
            }
            VGap(18)
            Text(title).ts(.titleMedium, enabled ? TextHi : TextLo)
            VGap(2)
            Text(sub).ts(.bodySmall, hot ? AccentText : TextMid).lineLimit(2, reservesSpace: true)
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Card, in: CardShape).overlay(CardShape.stroke(CardEdge, lineWidth: 1))
        .opacity(enabled ? 1 : 0.7)
        .tappable(onClick, enabled: enabled)
    }
}

// ---------------------------------------------------------------- find (hot or cold), inside Locate
// 2026-11-30: laid out like the touch screen's Locate page (tft_ui.h renderLocate), so the board
// and the phone look the same: the target's name, a big ring with a glow that warms as you get
// closer (leaf green, rose within arm's reach), the number, the distance word, Next and Auto.
// Same scale as the board (-90 empty .. -30 full) and the same -55 dBm "close" line.
// The phone keeps what its bigger screen can afford: Warmer/Colder, the two radios, the sound switch.
// Then the ending the team's flow chart asks for: Found it (logged as found by you) or Not found
// (check by hand, mark it as yours, or keep looking). Port: Screens.kt LocateScreen.
struct FindCard: View {
    let onSound: (Bool) -> Void
    let onAuto: () -> Void
    let onTarget: (String) -> Void
    let onLog: () -> Void
    let onInfo: (Cand) -> Void                 // "What is this?" for the target (DeviceScreen)
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hist: [Int] = []
    @State private var saved = false           // "Saved to your Log"
    @State private var lastSaved: Entry?       // for Undo
    @State private var savedCount = 0          // drives the success haptic
    @State private var notFound = false        // the Not found choices
    @State private var manual = false          // the check-by-hand sheet

    /// The board's Next (cycleTarget in Phygital.ino), done from the phone: the candidate after
    /// the current one in the board's own order, and AUTO after the last, as the board does.
    private func next(_ s: AppState) {
        let cands = s.cands
        let i = s.status.flatMap { st in st.mode == "fixed" ? cands.firstIndex { $0.mac.caseInsensitiveCompare(st.mac) == .orderedSame } : nil }
        let n = i.map { $0 + 1 } ?? 0
        if n >= cands.count { onAuto() } else { onTarget(cands[n].mac) }
    }

    /// The target as a candidate, for the log and "It's mine". It may have dropped off the
    /// board's list (not heard for a while), so fall back to what STATUS and LOC say.
    private func targetCand(_ s: AppState) -> Cand? {
        guard let st = s.status, !st.mac.isEmpty, st.mac != "-" else { return nil }
        if let c = s.cands.first(where: { $0.mac.caseInsensitiveCompare(st.mac) == .orderedSame }) { return c }
        return Cand(mac: st.mac, radio: s.loc?.wifi != nil ? "W" : "B", rssi: s.loc?.fused ?? -100, weight: 0, age: 0,
                    name: st.name.isEmpty ? "Device" : st.name)
    }

    private func markFound(_ s: AppState, how: String) {
        guard let c = targetCand(s) else { return }
        lastSaved = EvidenceLog.shared.markFound(mac: c.mac, radio: c.radio, name: c.name, weight: c.weight,
                                                 rssi: s.loc?.fused ?? c.rssi, room: s.room, how: how)
        savedCount += 1
        saved = true
    }

    var body: some View {
        let s = AppState.shared
        let loc = s.loc, st = s.status
        let fused = loc?.fused
        let trend: Double = hist.count >= 6
            ? Double(hist.suffix(3).reduce(0, +)) / 3 - Double(hist.dropLast(3).suffix(3).reduce(0, +)) / 3 : 0
        let close = fused.map { $0 > -55 } ?? false
        let hasTarget = st.map { !$0.mac.isEmpty && $0.mac != "-" } ?? false
        let pct = fused.map { rssiPct($0) } ?? 0
        let tint = close ? Accent : Good                      // the board's C_ROSE / C_LEAF
        let name = st.flatMap { $0.name.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0.name }
        let title = hasTarget ? (name ?? "Device") : st?.mode == "none" ? "No target" : "No lead yet"
        let word: String = !hasTarget ? "Pick a lead on Sweep"
            : fused == nil ? "Not heard, move slowly"
            : trend > 1.5 ? "Warmer ↑" : trend < -1.5 ? "Colder ↓"
            : (loc.map { $0.label.lowercased().capitalizingFirst() } ?? "")

        GlassCard(pad: 18) {
            Text(title).ts(.titleLarge).lineLimit(1).truncationMode(.tail).frame(maxWidth: .infinity)
            // the item's info stays one tap away (the "What is this?" card it was opened from)
            if hasTarget, let c = targetCand(s) {
                VGap(2)
                Text("What is this?").font(.system(size: 14, weight: .semibold)).foregroundStyle(AccentText)
                    .frame(maxWidth: .infinity).tappable { onInfo(c) }
            }
            VGap(14)
            ZStack {
                // the glow inside the ring: faint when far, warmer as you close in (board: 0.05 + 0.35 × pct)
                Circle().fill(RadialGradient(colors: [tint.opacity(0.05 + 0.35 * pct), .clear], center: .center, startRadius: 0, endRadius: 100))
                Circle().stroke(Color.white.opacity(0.14), lineWidth: 12)
                Circle().trim(from: 0, to: pct).stroke(tint, style: StrokeStyle(lineWidth: 12, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    // Smooth the ring between LOC lines (2026-11-29): the board sends one every 250 ms
                    // (LOC_MS in Phygital.ino), so a linear glide of the same length keeps it moving
                    // without lagging behind, and "warmer" reads as a trend instead of flicker.
                    // The number stays instant on purpose: rolling digits at 4 Hz never settle.
                    // Reduce Motion: the ring steps instead of gliding (it's information, not decoration)
                    .animation(reduceMotion ? nil : .linear(duration: 0.25), value: pct)
                VStack(spacing: 0) {
                    Text(fused.map { "\($0)" } ?? "…").font(.system(size: 56, weight: .semibold)).tracking(-1.5).monospacedDigit().foregroundStyle(TextHi)
                    Text("dBm").ts(.label)
                }
            }
            .animation(.easeOut(duration: 0.2), value: close)   // the colour change at arm's reach fades
            .frame(width: 200, height: 200).frame(maxWidth: .infinity)
            VGap(12)
            Text(word).ts(.titleLarge, hasTarget && (close || trend > 1.5) ? AccentText : TextHi).frame(maxWidth: .infinity)
            VGap(4)
            Text("Wi-Fi \(loc?.wifi.map(String.init) ?? "–") · Bluetooth \(loc?.ble.map(String.init) ?? "–")")
                .ts(.label, TextMid).frame(maxWidth: .infinity)
            VGap(14)
            // the board's two buttons: Next (rose, wide) and Auto (dark, dim while already on auto)
            HStack(spacing: 10) {
                PillButton("Next", { next(s) }, wide: true, style: .accent, enabled: st != nil)
                PillButton("Auto", onAuto, style: .ghost, enabled: st != nil && st?.mode != "auto")
            }
            if hasTarget {
                VGap(14); HLine(); VGap(12)
                Text("Did you find it?").ts(.titleMedium)
                VGap(10)
                HStack(spacing: 10) {
                    PillButton("Found it", { markFound(s, how: "locate") }, wide: true, style: .light, icon: .check)
                    PillButton("Not found", { notFound = true }, wide: true, style: .ghost)
                        // anchored to the button, so the choices come out of what was tapped
                        .confirmationDialog("Not found yet?", isPresented: $notFound, titleVisibility: .visible) {
                            Button("Check by hand") { manual = true }
                            if let c = targetCand(s) { Button("It's mine") { KnownDevices.shared.add(c, label: "") } }
                            Button("Keep looking", role: .cancel) {}
                        } message: {
                            Text("Signals bounce off walls and furniture, so the strongest spot isn't always where the device is.")
                        }
                }
            }
            VGap(10)
            HLine()
            RowItem(.sound, "Companion clicks", "Faster as you get closer", square: true) {
                PToggle(st?.sound ?? true, onSound, enabled: st != nil)
            }
        }
        .onChange(of: fused) { _, f in if let f, hist.last != f { hist = Array((hist + [f]).suffix(8)) } }
        .sensoryFeedback(.success, trigger: savedCount)   // fires with the alert, the moment it's logged
        .alert("Saved to your Log", isPresented: $saved) {
            Button("Open Log", action: onLog)
            Button("Undo", role: .destructive) { if let e = lastSaved { EvidenceLog.shared.remove(e) }; lastSaved = nil }
            Button("OK", role: .cancel) {}
        } message: {
            Text("Marked as found by you, with the time, room and signal. Take a photo of it where it is before you touch it.")
        }
        .sheet(isPresented: $manual) {
            ManualCheckSheet(onFound: { manual = false; markFound(s, how: "hand") }, onDone: { manual = false })
        }
    }
}

// ---------------------------------------------------------------- manual check (from Not found)
// The flow chart's "Suggest manual check → Manual sweep guide" (2026-11-30). The places small
// cameras are usually hidden, and a flashlight check for a lens glint until the board can look
// for one itself (IR glint isn't built). Found something → logged as found by hand.
private let MANUAL_STEPS: [(Ic, String, String)] = [
    (.camera, "Look where it can see you", "Facing the bed, the shower, the sofa or a desk. Start with what points at those."),
    (.device, "Check things that are always plugged in", "Phone chargers, USB plugs, clocks, smoke detectors, speakers, TV boxes, air purifiers."),
    (.scan, "Check small gaps", "Picture frames, plants, shelves, vents, books, tissue boxes, holes that look out of place."),
    (.locate, "Look for a lens glint", "Turn the lights off. Hold your phone's flashlight next to your eyes and sweep slowly: a lens shines back as a small blue or purple dot."),
    (.heat, "Feel for warmth", "Cameras run warm. The Heat view on Sweep can help when the companion has its thermal camera."),
]

struct ManualCheckSheet: View {
    let onFound: () -> Void
    let onDone: () -> Void
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Check by hand").ts(.headline)
                Text("Go slowly, one wall at a time. Don't unplug or break anything you don't own: take photos instead.").ts(.body, TextMid)
                GlassCard(pad: 16) {
                    ForEach(Array(MANUAL_STEPS.enumerated()), id: \.offset) { i, st in
                        if i > 0 { HLine() }
                        RowItem(st.0, st.1, st.2) { EmptyView() }
                    }
                }
                PillButton("I found something", onFound, wide: true, style: .accent, icon: .check)
                PillButton("Nothing found", onDone, wide: true, style: .ghost)
                Text("A lead, not a verdict. If you feel unsafe, leave and get help first.").ts(.bodySmall, TextMid)
            }
            .padding(20)
        }
        .background(CocoBlack.ignoresSafeArea())
        .presentationDetents([.large])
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
    let onPair: () -> Void
    let onCompanion: () -> Void

    var body: some View {
        let s = AppState.shared
        let det = s.det, st = s.status
        let level = det?.heat ?? 0
        Page(alert: level >= 1) {
            Header("Companion · thermal", "Thermal", onBack: onBack) { CompanionPill(onPair: onPair, onOpen: onCompanion) }
            GlassCard(pad: 16) {
                HStack {
                    Eyebrow("Heat", TextHi); Spacer()
                    Text(level == 2 ? "Warm spot · strong" : level == 1 ? "Warm spot" : s.frame == nil ? "" : "Nothing warm")
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(level >= 1 ? AccentText : TextMid)
                }
                VGap(12)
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
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    VGap(12)
                    HStack {
                        if let d = det, d.x >= 0 { Text("+\(f1(d.dc)) °C").ts(.bodySmall, TextHi) }
                        Spacer()
                        Text("\(f1(lo))° – \(f1(hi))°").ts(.label, TextMid)
                    }
                    if s.debug {
                        VGap(6)
                        HStack(spacing: 16) {
                            Flag("R", det?.r); Flag("A", det?.a); Flag("S", det.flatMap { $0.s })
                            Text("\(f1(s.fps)) fps").ts(.label)
                        }
                    }
                } else {
                    Text(st?.thermal == false ? "No thermal camera on the companion." : "Waiting for the first frame…").ts(.bodySmall)
                }
            }
            Text("A warm spot is a place to look, not proof.").ts(.bodySmall, TextMid).padding(.leading, 8)
        }
    }
}

struct Flag: View {
    let name: String; let on: Bool?
    init(_ name: String, _ on: Bool?) { self.name = name; self.on = on }
    var body: some View {
        HStack(spacing: 5) { Dot(on == true ? Accent : on == nil ? Rule : Good); Text(name).ts(.label) }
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
            GlassCard(pad: 18) {
                HStack(alignment: .top, spacing: 22) {
                    BigStat(n: nSweeps, label: "Sweeps"); BigStat(n: flagged, label: "Devices flagged")
                    BigStat(n: high, label: "High risk", color: high > 0 ? AccentText : TextHi)
                    Spacer(minLength: 0)
                }
                VGap(18)
                WeekBars(all: all)
            }
            GlassCard(pad: 18) {
                if entries.isEmpty {
                    Text(all.isEmpty ? "No sweeps yet" : "Nothing in this window").ts(.titleMedium)
                    VGap(4)
                    Text("Anything flagged is listed here, on this phone only.").ts(.bodySmall)
                }
                ForEach(Array(groups.enumerated()), id: \.offset) { gi, g in
                    if gi > 0 { VGap(10) }
                    Eyebrow(g.0, TextHi)
                    VGap(4)
                    ForEach(Array(g.1.enumerated()), id: \.offset) { i, e in
                        if i > 0 { HLine() }
                        RowItem(e.kind == "wifi" ? .camera : e.kind == "ble" ? .bt : .thermo,
                                "\(e.name) · \(e.kind == "wifi" ? "Wi-Fi" : e.kind == "ble" ? "BLE" : "Heat")",
                                // "Found by you" first: the user's own word outranks the automatic entries
                                (e.found != nil ? "Found by you · " : "") +
                                "\(e.room) · \(fmt("h:mm a", e.at))\(e.kind != "heat" ? " · \(e.rssi) dBm" : "")", trailing: {
                            RiskBadge(e.risk)   // rows open nothing yet, so no chevron
                        })
                    }
                }
            }
            PillButton("Export report", onExport, wide: true, icon: .download, enabled: !all.isEmpty, caps: true)
            Text("CSV with times, rooms, addresses and signal readings.").ts(.bodySmall, TextMid)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.horizontal, 8)
        }
    }
}

private struct BigStat: View {
    let n: Int; let label: String; var color: Color = TextHi
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("\(n)").font(.system(size: 40, weight: .medium)).foregroundStyle(color)
            Text(label).ts(.bodySmall, color == TextHi ? TextMid : color)
        }
    }
}

// Entries per day for the last seven days, today on the right (in pink)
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
        return HStack(alignment: .bottom, spacing: 14) {
            ForEach(Array(days.enumerated()), id: \.offset) { i, d in
                VStack(spacing: 8) {
                    RoundedRectangle(cornerRadius: 5).fill(i == 6 && d.1 > 0 ? Accent : d.1 == 0 ? Color.white.opacity(0.25) : Color.white.opacity(0.7))
                        .frame(height: d.1 == 0 ? 4 : 10 + 28 * CGFloat(d.1) / CGFloat(mx))
                    Text(d.0).ts(.bodySmall, i == 6 ? AccentText : TextMid)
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
            Header("You are not alone", "Get Help")
            GlassCard(pad: 18) {
                HStack(alignment: .top, spacing: 14) {
                    IconCircle(.alert, Accent, TextHi, 44)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("In immediate danger?").ts(.titleMedium)
                        Text("Call emergency services now. Say your address first if you can.").ts(.body, TextMid)
                    }
                }
                VGap(16)
                PillButton("Call 911", { onDial("911") }, wide: true, icon: .phone, caps: true)
            }
            GlassCard(pad: 18) {
                HStack { Eyebrow("Support lines", TextHi); Spacer(); Text("Free · Confidential").ts(.label, TextMid) }
                VGap(6)
                ForEach(Array(LINES.enumerated()), id: \.offset) { i, l in
                    if i > 0 { HLine() }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(l.0).font(.system(size: 17, weight: .medium)).foregroundStyle(TextHi)
                            Text(l.1).ts(.bodySmall)
                            VGap(2)
                            Text(l.2).font(.system(size: 17, weight: .semibold)).foregroundStyle(TextHi)
                        }
                        Spacer()
                        Ico(.phone, CocoBlack, 20).frame(width: 46, height: 46).background(LightPill, in: Circle()).tappable { onDial(l.2) }
                    }
                    .padding(.vertical, 12)
                }
            }
            GlassCard(fill: VintageOrchid.opacity(0.85), pad: 16) {
                HStack(alignment: .top, spacing: 10) {
                    Ico(.info, TextHi, 18)
                    Text("Calls show up in your phone's call history. Clear it if someone else might check your phone.").ts(.body, TextHi)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- profile + companion device
struct ProfileScreen: View {
    let onPair: () -> Void
    let onStop: () -> Void
    let onSwitch: () -> Void                     // "Switch companion": the picker (2026-11-23)
    let onForget: () -> Void                     // "Forget this companion" (2026-11-23)
    let onSend: (String) -> Void
    let onClearLog: () -> Void
    let onRoom: (String) -> Void
    @State private var rename = false
    @State private var confirmClear = false
    @State private var nameBoard = false
    @State private var confirmForget = false
    @State private var forgotten = false         // then: how to clear the pairing on both sides
    @State private var nameDraft = ""

    var body: some View {
        let s = AppState.shared
        let link = s.link, st = s.status, dev = s.device
        let connected = link == .connected
        // its own name while connected, the remembered one while it's away (Companions)
        let boardName = connected ? (dev?.name).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } : companionName()
        let transportName = s.transport == "bridge" ? "Laptop bridge" : "Bluetooth"
        let nEntries = EvidenceLog.shared.entries.count

        Page {
            Header("Settings", "Profile")

            // The companion's "connected screen": its state, and its own screen mirrored
            GlassCard(pad: 18) {
                HStack {
                    Eyebrow("Companion device", TextHi); Spacer()
                    StatusChip(link == .connected ? "Connected" : link == .searching ? "Searching…" : "Not connected",
                               link == .connected ? Good : link == .searching ? Warn : TextLo, fill: Tile)
                }
                VGap(14)
                HStack(spacing: 14) {
                    IconCircle(.device, Solid, TextHi, 48, square: true)
                    VStack(alignment: .leading, spacing: 2) {
                        // the board's own name (NAME command); tap to rename while connected. The
                        // pencil (2026-11-23) shows that it can be renamed: it used to be a hidden tap.
                        HStack(spacing: 8) {
                            Text(boardName ?? "Iris companion").ts(.titleMedium).lineLimit(1)
                            if connected { Ico(.edit, TextMid, 16).accessibilityLabel("Rename") }
                        }
                        // TimelineView: "synced 2 s ago" keeps ticking between lines
                        TimelineView(.periodic(from: .now, by: 1)) { _ in
                            Text(connected ? "\(transportName) · synced \(ago(s.lastLineAt))" : s.lastLineAt > 0 ? "Last seen \(ago(s.lastLineAt))" : "Pair to start a sweep").ts(.bodySmall)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
                .onTapGesture { if connected { nameDraft = boardName ?? ""; nameBoard = true } }
                VGap(16)
                HStack(alignment: .top) { Spec("Model", "XIAO ESP32-S3 · Rev A"); Spec("Firmware", dev.map { "v\($0.fw)" } ?? "—") }
                VGap(12)
                HStack(alignment: .top) {
                    Spec("Sensors", st == nil ? "Wi-Fi · BLE · Thermal" : "Wi-Fi · BLE" + (st?.thermal == true ? " · Thermal" : " · no camera"))
                    Spec("Link", connected ? transportName + ((s.transport == "ble" ? dev?.mtu : nil).map { " · MTU \($0)" } ?? "")
                         + (dev?.link == "dev" ? " · dev access" : dev?.link == "paired" ? " · paired" : "") : "—")
                }
                VGap(18)
                Eyebrow("Its own screen")
                VGap(8)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(Array(PAGE_NAMES.enumerated()), id: \.offset) { i, n in
                            Chip(n.lowercased().capitalizingFirst(), st?.page == i, { onSend("PAGE,\(i)") }, enabled: connected)
                        }
                    }
                }
                VGap(6)
                Text(connected ? "What it shows on its own screen. Tap to switch." : "Four pages, one button.").ts(.label, TextMid)
                VGap(16)
                HStack(spacing: 10) {
                    if connected {
                        PillButton("Find device", { onSend("PING") }, wide: true, style: .light, icon: .vibrate)
                        PillButton("Unpair", onStop, wide: true, style: .light, icon: .link)
                    } else {
                        PillButton(link == .searching ? "Searching…" : "Pair companion", onPair, wide: true, style: .light, icon: .device, enabled: link == .off)
                    }
                }
                // another board (a teammate's, a spare): the picker lists every companion in range
                if s.transport == "ble" {
                    VGap(10)
                    PillButton("Switch companion", onSwitch, wide: true, style: .ghost, icon: .scan)
                    if Companions.shared.chosen != nil {
                        VGap(4)
                        Text("Forget this companion").font(.system(size: 14, weight: .semibold)).foregroundStyle(AccentText)
                            .frame(maxWidth: .infinity).padding(.vertical, 8)
                            .tappable { confirmForget = true }
                    }
                }
            }

            GlassCard(pad: 14) {
                // was called "Discreet mode" until 2026-11-23; that name now means the app disguise below
                RowItem(.vibrate, "Silent companion", "No chirps or clicks from the companion", square: true) {
                    PToggle(st?.sound == false, { onSend("SOUND,\($0 ? 0 : 1)") }, enabled: connected)
                }
                HLine()
                RowItem(.pin, "Room", s.room, onClick: { rename = true }, square: true) { Chevron() }
                HLine()
                RowItem(.shield, "Data & privacy", "\(nEntries) readings, stored only on this phone",
                        onClick: { if nEntries > 0 { confirmClear = true } }, square: true, trailing: {
                    Text(nEntries == 0 ? "" : "Clear").font(.system(size: 14, weight: .semibold)).foregroundStyle(AccentText)
                })
                HLine()
                RowItem(.info, "Debug", "Raw lines and transport", square: true) {
                    PToggle(s.debug, { s.debug = $0 })
                }
            }
            DiscreetCard()
            Text("Listens only. A lead is a place to look, not proof.").ts(.bodySmall, TextMid)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity).padding(.horizontal, 8)
        }
        .modifier(RenameAlert(shown: $rename, current: s.room, onDone: onRoom))
        .alert("Forget \(boardName ?? "this companion")?", isPresented: $confirmForget) {
            Button("Forget", role: .destructive) { onForget(); forgotten = true }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Iris stops connecting to it. Your log stays.")
        }
        // The pairing itself is kept by iOS and by the board, out of the app's reach: to show
        // the whole pairing again (a demo), both sides have to drop it.
        .alert("To pair from scratch", isPresented: $forgotten) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("1. Hold the companion's button for 5 seconds until it says Phones forgotten.\n2. In Settings → Bluetooth, tap ⓘ next to Phygital and choose Forget This Device.\nThen tap the flower on Sweep: it will ask for a new code.")
        }
        .alert("Name this companion", isPresented: $nameBoard) {
            TextField("Name", text: $nameDraft)
            Button("Save") { onSend("NAME," + boardNameOf(nameDraft)) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Saved on the companion itself, so every paired phone sees it. It is not broadcast: nearby phones still see only a generic name.")
        }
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
        VStack(alignment: .leading, spacing: 2) {
            Text(label).ts(.bodySmall, TextLo)
            Text(value).font(.system(size: 16, weight: .semibold)).foregroundStyle(TextHi)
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
                    PillButton("Connect", onConnect, style: .light)
                }
                if s.transport == "bridge" {
                    TextField("laptop host:port", text: $s.bridgeHost)
                        .textFieldStyle(.roundedBorder).textInputAutocapitalization(.never).autocorrectionDisabled()
                        .keyboardType(.numbersAndPunctuation)
                }
                HStack {
                    Text(hasSpire ? "S model (internal only)" : "S model (spire.onnx not bundled)").ts(.bodySmall, HeadInk)
                    HGap(8); PToggle(s.runSpire, { s.runSpire = $0 }, enabled: hasSpire)
                }
                Text(s.info).ts(.label, HeadInkSoft)
                HStack(spacing: 8) {
                    TextField("command", text: $cmd)
                        .textFieldStyle(.roundedBorder).textInputAutocapitalization(.characters).autocorrectionDisabled()
                        .onSubmit(sendCmd)
                    PillButton("Send", sendCmd, style: .light)
                }
                // Traffic per busy transmitter (FEAT), per second of listening on its channel
                if !s.feats.isEmpty {
                    VStack(alignment: .leading, spacing: 1) {
                        Text("addr      ch  dBm  fr/s null/s rcpt/s kB/s").font(.system(size: 11, design: .monospaced)).foregroundStyle(TextHi)
                        ForEach(s.feats, id: \.self) { t in
                            Text(String(format: "%@ %3d %4d %5.0f %6.0f %6.0f %4.1f", String(t.mac.suffix(8)), t.ch, t.rssi,
                                        t.perS(t.frames), t.perS(t.nulls), t.perS(t.receipts), t.perS(t.bytes) / 1000))
                                .font(.system(size: 11, design: .monospaced)).foregroundStyle(TextMid)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading).padding(10)
                    .background(Card, in: RoundedRectangle(cornerRadius: 18))
                }
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 1) {
                            ForEach(Array(s.lines.enumerated()), id: \.offset) { i, l in
                                Text(l).font(.system(size: 11, design: .monospaced)).foregroundStyle(TextMid).id(i)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading).padding(10)
                    }
                    .onChange(of: s.lines.count) { _, n in if n > 0 { proxy.scrollTo(n - 1, anchor: .bottom) } }
                }
                .background(Card, in: RoundedRectangle(cornerRadius: 18))
            }
            .padding(16)
        }
    }

    private func sendCmd() {
        let c = cmd.trimmingCharacters(in: .whitespaces)
        if !c.isEmpty { onSend(c); cmd = "" }
    }
}

// ---------------------------------------------------------------- follow check (Follow.swift)

/// Sweep's card for the follow check: start it (Normal or Demo), or see how it's going.
struct FollowCard: View {
    let onOpen: () -> Void
    var body: some View {
        let f = FollowCheck.shared
        let warnings = f.tracks.filter { $0.level == .warning }.count
        GlassCard(pad: 16) {
            HStack {
                Eyebrow("Follow check", TextHi); Spacer()
                if f.running { Text(f.preset.name).ts(.label, TextMid) }
            }
            VGap(8)
            if f.running {
                Text(warnings > 0 ? "Something may be following you" : f.tracks.isEmpty ? "Nothing with you so far" : "Watching \(f.tracks.count) tracker\(f.tracks.count == 1 ? "" : "s")")
                    .ts(.titleMedium, warnings > 0 ? AccentText : TextHi)
                Text("\(f.stopCount) stop\(f.stopCount == 1 ? "" : "s") · \(f.atStop == nil ? "moving" : "stopped")" +
                     (f.locationDenied ? " · location off, using Wi-Fi places" : "")).ts(.bodySmall)
                VGap(10)
                HStack(spacing: 10) {
                    PillButton("Details", onOpen, wide: true, style: .light)
                    PillButton("Stop", { f.stop() }, wide: true, style: .light)
                }
            } else {
                Text("Checks whether an unknown tracker stays with you as you move between places.").ts(.bodySmall)
                VGap(10)
                HStack(spacing: 10) {
                    PillButton("Start", { f.start(.normal); onOpen() }, wide: true, style: .light, icon: .locate)
                    PillButton("Demo", { f.start(.demo); onOpen() }, wide: true, style: .light)
                }
            }
        }
    }
}

/// The follow check's details: every tracker that has been with the user, with its time and stops.
struct FollowScreen: View {
    let onBack: () -> Void
    let onFind: (String) -> Void
    @State private var picked: FollowTrack?

    var body: some View {
        let f = FollowCheck.shared, p = f.preset
        Page(alert: f.tracks.contains { $0.level == .warning }) {
            Header("Follow check · \(p.name)", "Following", onBack: onBack)
            GlassCard(pad: 16) {
                Text(f.running ? "\(f.stopCount) stop\(f.stopCount == 1 ? "" : "s") so far · \(f.atStop == nil ? "moving" : "stopped")" : "Not running").ts(.titleMedium)
                VGap(4)
                Text("A tag away from its owner is flagged after \(Int(p.awayTimeS / 60)) min with you across \(p.awayStops) stops; other trackers get a note after \(Int(p.tagTimeS / 60)) min across \(p.tagStops) stops. A stop is \(Int(p.stopDwellS / 60) > 0 ? "\(Int(p.stopDwellS / 60)) min" : "\(Int(p.stopDwellS)) s") in one place. Tags with their owner nearby never count.")
                    .ts(.bodySmall)
            }
            if f.tracks.isEmpty {
                GlassCard { Text(f.running ? "No unknown tracker with you yet. Keep the app open and carry the companion." : "Start a check from Sweep.").ts(.bodySmall) }
            } else {
                GlassCard(pad: 14) {
                    ForEach(Array(f.tracks.enumerated()), id: \.element.id) { i, t in
                        if i > 0 { HLine() }
                        RowItem(.bt, t.name, "\(Int(t.timeWithS / 60)) min with you · \(t.stops) stop\(t.stops == 1 ? "" : "s") · \(t.rssi) dBm",
                                onClick: { picked = t },
                                iconBg: t.level == .warning ? Accent : t.level == .note ? Warn.opacity(0.25) : Color.black.opacity(0.35),
                                iconTint: t.level == .note ? Warn : TextHi) {
                            if t.level == .warning { Text("FOLLOWING?").font(.system(size: 11, weight: .bold)).foregroundStyle(AccentText) }
                            else if t.level == .note { Text("NOTE").font(.system(size: 11, weight: .bold)).foregroundStyle(Warn) }
                            HGap(6); Chevron()
                        }
                    }
                }
            }
            Text("A lead, not proof: find it and look before you decide.").ts(.bodySmall, TextMid)
                .multilineTextAlignment(.center).frame(maxWidth: .infinity)
        }
        .confirmationDialog(picked?.name ?? "", isPresented: Binding(get: { picked != nil }, set: { if !$0 { picked = nil } }), presenting: picked) { t in
            Button("Find it") { onFind(t.mac) }
            Button(t.kind == "away" ? "It's mine" : "It's mine or a friend's") {
                KnownDevices.shared.add(Cand(mac: t.mac, radio: "B", rssi: t.rssi, weight: 0, age: 0, name: t.name), label: t.name)
            }
            Button("Cancel", role: .cancel) {}
        } message: { t in Text("Seen with you for \(Int(t.timeWithS / 60)) min at \(t.stops) stops.") }
    }
}

// ---------------------------------------------------------------- confirm this camera (Confirm.swift)

struct ConfirmScreen: View {
    let onBack: () -> Void
    var body: some View {
        let r = ConfirmRun.shared
        Page(alert: r.verdict == .reacts) {
            Header("Confirm · light test", "Confirm", onBack: { r.cancel(); onBack() })
            GlassCard(pad: 16) {
                Text(r.name.isEmpty ? "Wi-Fi device" : r.name).ts(.titleMedium)
                Text(r.mac).ts(.label, TextMid)
                VGap(10)
                Text("Point your phone's light at where you think the camera is, from 1 to 3 m, and hold still. The light blinks slowly for about 40 s; a camera that sees it sends more data when it's on. Works best in a dim room.")
                    .ts(.bodySmall)
            }
            GlassCard(pad: 16) {
                switch r.phase {
                case .idle, .starting:
                    Text(r.phase == .starting ? "Asking the companion to listen to this device…" : "Ready").ts(.titleMedium)
                case .running:
                    let left = max(0, r.totalS - r.elapsed)
                    Text(r.elapsed < ConfirmRun.BASE_S ? "Measuring the quiet level…" : r.lightOn ? "Light ON" : "Light off")
                        .ts(.titleLarge, r.lightOn ? AccentText : TextHi)
                    Text("\(left) s left · hold still").ts(.bodySmall)
                case .done:
                    switch r.verdict {
                    case .reacts?: Text("It reacts to your light").ts(.titleLarge, AccentText)
                        Text("Its traffic rose and fell with the light. That suggests it can see where you pointed. A strong lead, not proof: look there.").ts(.bodySmall)
                    case .noReaction?: Text("No clear reaction").ts(.titleLarge)
                        Text("Its traffic didn't follow the light. It may face elsewhere, be recording to a card, or not be a camera. Try another direction.").ts(.bodySmall)
                    default: Text("Too quiet to tell").ts(.titleLarge)
                        Text("It sent almost nothing during the test (idle, asleep, or on another channel). Try again later, or move closer.").ts(.bodySmall)
                    }
                    VGap(6)
                    Text(String(format: "best match: %@ · r %.2f · on/off ×%.1f", r.bestMetric.isEmpty ? "-" : r.bestMetric, r.bestR, r.bestRatio)).ts(.label, TextMid)
                case .failed(let why):
                    Text("Couldn't start").ts(.titleMedium); Text(why).ts(.bodySmall)
                }
                if !r.samples.isEmpty {
                    VGap(12)
                    // one bar per second: height = activity (frames + receipts), pink = light was on
                    let vals = r.samples.map { Double($0.frames + $0.receipts) }
                    let top = max(1, vals.max() ?? 1)
                    HStack(alignment: .bottom, spacing: 2) {
                        ForEach(Array(r.samples.enumerated()), id: \.offset) { i, s in
                            RoundedRectangle(cornerRadius: 2).fill(s.on ? Accent : Color.white.opacity(0.35))
                                .frame(height: max(3, 70 * vals[i] / top))
                        }
                    }
                    .frame(height: 72, alignment: .bottom)
                }
            }
            if r.phase == .done || { if case .failed = r.phase { return true }; return false }() {
                PillButton("Run again", { r.start(mac: r.mac, name: r.name) }, wide: true, style: .light)
            }
        }
    }
}

// ---------------------------------------------------------------- companion picker (2026-11-23)
/// Every companion advertising nearby, closest first; tap one to pair with it and make it this
/// phone's companion (Controller.choose). Boards advertise no name, so a board this phone has
/// paired before shows its remembered name and the rest "Iris companion" plus a short tag from
/// the identifier, to tell two apart. Port of CompanionPicker in Screens.kt.
struct CompanionPicker: View {
    let onPick: (UUID) -> Void
    @State private var scanner = BoardScanner()

    var body: some View {
        let chosen = Companions.shared.chosen
        // 10 dB steps, then first seen: closest first without rows trading places every second
        let boards = scanner.found.sorted { ($0.rssi / 10, -$0.first) > ($1.rssi / 10, -$1.first) }
        VStack(alignment: .leading, spacing: 0) {
            Eyebrow("Companions near you")
            VGap(6)
            Text("Choose your companion").ts(.titleLarge)
            VGap(6)
            Text("Turn it on and keep it close. You'll type the code its screen shows.").ts(.bodySmall, TextMid)
            VGap(18)
            if boards.isEmpty {
                HStack(spacing: 12) {
                    ProgressView().tint(TextHi)
                    Text("Looking for companions…").ts(.body, TextMid)
                }
                .padding(.vertical, 14)
            }
            ScrollView {
                VStack(spacing: 0) {
                    ForEach(boards) { b in
                        let tag = String(b.id.uuidString.suffix(4))
                        let name = Companions.shared.name(b.id)
                        RowItem(.device, name ?? "Iris companion · \(tag)",
                                signalWord(b.rssi) + (b.id == chosen ? " · last used" : name != nil ? " · paired before" : ""),
                                onClick: { onPick(b.id) }, square: true) { Chevron() }
                        HLine()
                    }
                }
            }
            Spacer(minLength: 12)
            // the usual cause of "it connects, then drops": iOS still holds a pairing the board
            // has forgotten (reflashed, or PAIR,FORGET), and only Settings can remove it
            Text("Pairing keeps failing? In Settings → Bluetooth, tap ⓘ next to Phygital, choose Forget This Device, then try again.")
                .ts(.label, TextMid)
        }
        .padding(.horizontal, 22).padding(.top, 28).padding(.bottom, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .presentationDetents([.medium, .large])
        .presentationBackground(TabBg)
        .preferredColorScheme(.dark)
        .onAppear { scanner.start() }
        .onDisappear { scanner.stop() }
    }
}

/// Signal as words, for people rather than dBm.
func signalWord(_ rssi: Int) -> String { rssi > -60 ? "Very close" : rssi > -75 ? "Nearby" : "Farther away" }

// ---------------------------------------------------------------- device info (from Sweep)
/// "What is this?" (2026-11-23, pinup feedback): tap a lead on Sweep to see what that kind of
/// device can see, hear and send (DeviceGuide.swift), whether it is sending right now (our FEAT
/// measurement), and what to do. Find / Confirm / Mine are buttons here. Port of DeviceScreen
/// in Screens.kt.
struct DeviceScreen: View {
    let c: Cand
    let onBack: () -> Void
    let onLocate: () -> Void
    let onConfirm: () -> Void
    @State private var marking = false
    @State private var draft = ""

    var body: some View {
        let s = AppState.shared
        let live = s.cands.first { $0.mac.caseInsensitiveCompare(c.mac) == .orderedSame && $0.radio == c.radio } ?? c  // fresh RSSI
        let p = DeviceGuide.of(c)
        let (sending, kbps) = DeviceGuide.sending(s.feats.first { $0.mac.caseInsensitiveCompare(c.mac) == .orderedSame })
        let high = c.weight >= 70

        Page(alert: high) {
            Header("", "What is this?", onBack: onBack)
            GlassCard {
                HStack(spacing: 12) {
                    IconCircle(p?.camera == true ? .camera : c.radio == "B" ? .bt : .wifi, high ? Accent : Tile, TextHi, 46, square: true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(p?.title ?? c.name).ts(.titleLarge)
                        Text(p?.kind ?? (c.radio == "B" ? "Bluetooth device" : "Wi-Fi device")).ts(.bodySmall)
                    }
                    Spacer(minLength: 0)
                    if c.weight >= EvidenceLog.SUSPECT { RiskBadge(riskOf(c.weight)) }
                }
                VGap(12)
                Text("\(signalWord(live.rssi)) · \(live.rssi) dBm · \(c.radio == "W" ? "Wi-Fi" : "Bluetooth")").ts(.label, TextMid)
                Text("\(c.name) · \(c.mac)").ts(.label)
                VGap(8)
                Text((p?.basis ?? "We only know who made its radio.")).ts(.bodySmall)
            }

            // Sending now: our own measurement, the most concrete thing we can say
            if c.radio == "W" {
                GlassCard {
                    Eyebrow("Sending now")
                    VGap(8)
                    HStack(spacing: 10) {
                        Dot(sending == .heavy ? Accent : sending == .some ? Warn : sending == .quiet ? Good : Rule, 10)
                        Text(sending.words).ts(.titleMedium, sending == .heavy ? AccentText : TextHi)
                    }
                    if sending != .unknown {
                        VGap(4)
                        Text("About \(kbps >= 10 ? String(format: "%.0f", kbps) : f1(kbps)) kB/s over the last 5 s").ts(.label)
                    }
                    if sending == .heavy && p?.camera == true {
                        VGap(6)
                        Text("If this is a camera, someone may be watching live or it is uploading a clip.").ts(.bodySmall)
                    }
                }
            }

            if let p {
                if p.camera {
                    GlassCard {
                        Eyebrow("What it can see")
                        VGap(8)
                        FovFan(minDeg: p.fovMin, maxDeg: p.fovMax).frame(height: 130)
                        VGap(8)
                        Text(p.fovMin == p.fovMax ? "About \(p.fovMin)° wide" : "About \(p.fovMin)–\(p.fovMax)° wide").ts(.titleMedium)
                        Text("Typical for this maker; it sees whatever it faces. We can't tell which way it points.").ts(.label)
                        VGap(10)
                        Fact(ic: .camera, title: "Picture", text: p.sees)
                    }
                }
                GlassCard {
                    Eyebrow("What it does")
                    VGap(8)
                    if !p.camera { Fact(ic: .camera, title: "Picture", text: p.sees) }
                    Fact(ic: .sound, title: "Sound", text: p.hears)
                    Fact(ic: .link, title: "Where its data goes", text: p.sends)
                    Fact(ic: .scan, title: "What it looks like", text: p.spot)
                }
                GlassCard {
                    Eyebrow("What you can do")
                    VGap(8)
                    ForEach(Array(p.steps.enumerated()), id: \.offset) { i, step in
                        HStack(alignment: .top, spacing: 10) {
                            Text("\(i + 1)").font(.system(size: 12, weight: .bold)).foregroundStyle(CocoBlack)
                                .frame(width: 22, height: 22).background(LightPill, in: Circle())
                            Text(step).ts(.bodySmall, TextHi).fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, 4)
                    }
                }
            } else {
                GlassCard {
                    Text("We don't have a card for this maker yet.").ts(.titleMedium)
                    Text("Use Find it to locate it and see what it is.").ts(.bodySmall)
                }
            }

            PillButton("Find it", onLocate, wide: true, style: .light, trailing: .locate)
            HStack(spacing: 10) {
                if c.radio == "W" { PillButton("Confirm camera", onConfirm, wide: true, style: .ghost) }
                PillButton("This is mine", { draft = p?.title ?? c.name; marking = true }, wide: true, style: .ghost)
            }
        }
        .alert("This is mine", isPresented: $marking) {
            TextField("Name", text: $draft)
            Button("Mark as mine") { KnownDevices.shared.add(c, label: draft.trimmingCharacters(in: .whitespaces)); onBack() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("It stays listed under Mine and no longer raises an alert. The companion still hears it.")
        }
    }
}

private struct Fact: View {
    let ic: Ic; let title: String; let text: String
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Ico(ic, TextMid, 18)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).ts(.label)
                Text(text).ts(.bodySmall, TextHi).fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.vertical, 5)
    }
}

/// A camera at the bottom and its view fanning out: the narrow edge of the typical range solid,
/// the wide edge faint. Illustration only: no direction, no distance.
private struct FovFan: View {
    let minDeg: Int; let maxDeg: Int
    var body: some View {
        Canvas { ctx, size in
            let o = CGPoint(x: size.width / 2, y: size.height - 6), r = size.height - 14
            func wedge(_ deg: Int, _ rr: CGFloat) -> Path {
                var p = Path(); p.move(to: o)
                p.addArc(center: o, radius: rr, startAngle: .degrees(-90 - Double(deg) / 2), endAngle: .degrees(-90 + Double(deg) / 2), clockwise: false)
                p.closeSubpath(); return p
            }
            ctx.fill(wedge(maxDeg, r), with: .color(Accent.opacity(0.18)))
            ctx.fill(wedge(minDeg, r), with: .color(Accent.opacity(0.32)))
            ctx.stroke(wedge(minDeg, r), with: .color(AccentText.opacity(0.8)), lineWidth: 1.5)
            for k in 1...2 {
                var a = Path()
                a.addArc(center: o, radius: r * CGFloat(k) / 3, startAngle: .degrees(-90 - Double(maxDeg) / 2), endAngle: .degrees(-90 + Double(maxDeg) / 2), clockwise: false)
                ctx.stroke(a, with: .color(Rule), lineWidth: 1)
            }
            ctx.fill(Path(ellipseIn: CGRect(x: o.x - 7, y: o.y - 7, width: 14, height: 14)), with: .color(LightPill))
            ctx.fill(Path(ellipseIn: CGRect(x: o.x - 3, y: o.y - 3, width: 6, height: 6)), with: .color(CocoBlack))
        }
    }
}

// ---------------------------------------------------------------- discreet mode (Profile)
/// Turn the weather disguise on (choosing a code first), change the code, edit the decoy's
/// cities, set the emergency contact and help city, or hide right now. See Discreet.swift for
/// how it works and what it doesn't protect.
struct DiscreetCard: View {
    @State private var askCode = false
    @State private var askCities = false
    @State private var citiesDraft = ""
    @State private var editContact = false

    var body: some View {
        let d = Discreet.shared
        GlassCard(pad: 14) {
            RowItem(.lock, "Discreet mode", d.enabled ? "Opens as a weather app" : "Disguise Iris as a weather app", square: true) {
                PToggle(d.enabled, { on in
                    if on { askCode = true } else { d.enabled = false }
                })
            }
            if d.enabled {
                HLine()
                RowItem(.pin, "Weather cities", d.cities.joined(separator: ", "),
                        onClick: { citiesDraft = d.cities.joined(separator: ", "); askCities = true }, square: true) { Chevron() }
                HLine()
                // Weather.swift: real weather for saved cities (coordinates only go to Open-Meteo), or built in only
                RowItem(.link, "Live weather", LiveWeather.shared.enabled ? "Real weather for saved cities. Goes online" : "Built-in weather only. Never goes online",
                        square: true) {
                    PToggle(LiveWeather.shared.enabled, { LiveWeather.shared.enabled = $0 })
                }
                HLine()
                RowItem(.phone, "Emergency contact",
                        d.hasContact ? "\(d.contactName.isEmpty ? d.contactPhone : d.contactName) · search \(d.helpCity)" : "Text someone from the weather app",
                        onClick: { editContact = true }, square: true) { Chevron() }
                HLine()
                RowItem(.edit, "Change code", "Type it in the weather search to get back in",
                        onClick: { askCode = true }, square: true) { Chevron() }
                VGap(10)
                PillButton("Hide now", { d.hideAll() }, wide: true, style: .light, icon: .lock)
            }
            VGap(8)
            Text(d.enabled
                 ? "Iris goes back to the weather screen every time you leave it. To get back in, search for your code. Hide also turns the companion into a power bank; your code turns it back. The companion keeps listening underneath. Forgot the code? Reinstalling Iris clears it, and your log with it."
                 : "For when someone might look at your phone. Iris opens as a weather app; searching for your code brings it back.")
                .ts(.label, TextMid).fixedSize(horizontal: false, vertical: true)
        }
        .modifier(DiscreetCodeAlert(shown: $askCode, hideAfter: false))
        .alert("Weather cities", isPresented: $askCities) {
            TextField("Cities, separated by commas", text: $citiesDraft)
            Button("Save") {
                let list = citiesDraft.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
                if !list.isEmpty { d.cities = []; list.forEach(d.addCity) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The weather screen shows these, first one first. You can also add one from its search.")
        }
        .sheet(isPresented: $editContact) { EmergencyContactSheet() }
    }
}

/// Emergency contact for discreet mode: who gets the help text, what it says, whether it carries
/// the phone's location, and the "help city" that opens it from the weather search.
struct EmergencyContactSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var name = Discreet.shared.contactName
    @State private var phone = Discreet.shared.contactPhone
    @State private var city = Discreet.shared.helpCity
    @State private var message = Discreet.shared.message
    @State private var location = Discreet.shared.shareLocation

    var body: some View {
        let d = Discreet.shared
        let cityOk = city.isEmpty || Discreet.validHelpCity(city)
        let clash = d.cities.contains { $0.caseInsensitiveCompare(city.trimmingCharacters(in: .whitespaces)) == .orderedSame }
        let isCode = !city.isEmpty && d.matchesCode(city)
        NavigationStack {
            Form {
                Section {
                    TextField("Name", text: $name).textContentType(.name)
                    TextField("Phone number", text: $phone).keyboardType(.phonePad).textContentType(.telephoneNumber)
                } header: { Text("Who to text") }
                Section {
                    TextField("A city name, e.g. Lisbon", text: $city).autocorrectionDisabled().textInputAutocapitalization(.words)
                } header: { Text("Help city") } footer: {
                    Text(!cityOk ? "Use letters only, 3 or more."
                         : clash ? "Pick a city that isn't in your weather list."
                         : isCode ? "That's your unlock code. Pick a different city."
                         : "Search for this city in the weather app to open a text to your contact with the message below. You still press Send. Afterwards the screen shows that city's weather, like any search.")
                }
                Section {
                    TextField("Message", text: $message, axis: .vertical).lineLimit(2...5)
                    Toggle("Add my location", isOn: $location)
                } header: { Text("Message") } footer: {
                    Text("With location on, the text ends with a map link to where your phone last was. It stays on this phone until you send it.")
                }
                if d.hasContact {
                    Section {
                        Button("Remove emergency contact", role: .destructive) {
                            d.contactName = ""; d.contactPhone = ""; d.helpCity = ""; d.shareLocation = false; dismiss()
                        }
                    }
                }
            }
            .navigationTitle("Emergency contact").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        d.contactName = name.trimmingCharacters(in: .whitespaces)
                        d.contactPhone = phone.trimmingCharacters(in: .whitespaces)
                        d.helpCity = city.trimmingCharacters(in: .whitespaces)
                        d.message = message.trimmingCharacters(in: .whitespacesAndNewlines)
                        d.shareLocation = location
                        if location { d.askLocation() }      // asked here, never from the weather screen
                        dismiss()
                    }
                    .disabled(phone.filter(\.isNumber).count < 3 || !Discreet.validHelpCity(city) || clash || isCode)
                }
            }
        }
    }
}

/// "Choose a code" (twice, 4-20 letters or digits), shared by Profile's Discreet mode switch and the tab
/// bar's Hide item. hideAfter: the Hide item turns discreet mode on and hides at once.
struct DiscreetCodeAlert: ViewModifier {
    @Binding var shown: Bool
    let hideAfter: Bool
    @State private var code = ""
    @State private var again = ""
    @State private var error = false
    @State private var errorText = ""

    func body(content: Content) -> some View {
        let d = Discreet.shared
        content
            .onChange(of: shown) { _, on in if on { code = ""; again = "" } }
            .alert("Choose a code", isPresented: $shown) {
                SecureField("A word or number", text: $code).textInputAutocapitalization(.never).autocorrectionDisabled()
                SecureField("Same code again", text: $again).textInputAutocapitalization(.never).autocorrectionDisabled()
                Button(hideAfter ? "Save and hide" : "Save") {
                    if let clash = d.codeClash(code) { errorText = clash; error = true }
                    else if Discreet.validCode(code) && Discreet.norm(code) == Discreet.norm(again) {
                        d.setCode(code); d.enabled = true
                        if hideAfter { d.hideAll() }
                    } else { errorText = "Use 4 to 20 letters or numbers, the same in both boxes."; error = true }
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(hideAfter
                     ? "Iris will turn into a weather app. To get back in, type this code in its search box."
                     : "You'll type it into the weather app's search box to open Iris.")
            }
            .alert("Can't use that code", isPresented: $error) {
                Button("Try again") { shown = true }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(errorText)
            }
    }
}
