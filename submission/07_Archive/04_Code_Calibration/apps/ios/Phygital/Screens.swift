import SwiftUI

// Screens ported from app/…/Screens.kt: Welcome, What is this?, Help (Draft 3), Debug, Confirm,
// the follow check's card and screen, Discreet mode's card and dialogs. Since Draft 3 (2026-12-01)
// Sweep is in SweepScreens.swift, Locate in MapScreen.swift, Thermal in Tools.swift,
// the Log in LogScreens.swift and Profile in Settings.swift. Calm wording: a lead is "something to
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
                    .padding(.horizontal, 16).padding(.top, 14).padding(.bottom, 20)
            }
        }
    }
}

// Header (Draft 3 style) moved to Draft3Ui.swift (2026-12-01).

/// The companion's name as the user sees it: what the board reports while connected, else
/// what this phone remembers for the chosen board (Companions in Link.swift); nil if unnamed.
func companionName() -> String? {
    if let n = AppState.shared.device?.name.trimmingCharacters(in: .whitespaces), !n.isEmpty { return n }
    return Companions.shared.chosen.flatMap { Companions.shared.name($0) }
}

/// A name cut to fit the header pill beside the page title.
func short(_ s: String, _ max: Int = 14) -> String { s.count <= max ? s : String(s.prefix(max - 1)) + "…" }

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

// Sweep, the pairing screen (SweepScreens.swift) and Locate with the manual check (MapScreen.swift)
// replaced the look-v2 Sweep, its guide card, the hot/cold FindCard and the check-by-hand sheet (Draft 3, 2026-12-01).

extension String {
    func capitalizingFirst() -> String { prefix(1).uppercased() + dropFirst() }
}

// HeatScreen moved to Tools.swift (Draft 3 thermal view, 2026-12-01).

struct Flag: View {
    let name: String; let on: Bool?
    init(_ name: String, _ on: Bool?) { self.name = name; self.on = on }
    var body: some View {
        HStack(spacing: 5) { Dot(on == true ? Accent : on == nil ? Rule : Good); Text(name).ts(.label) }
    }
}

// The log moved to LogScreens.swift (Draft 3, 2026-12-01).

// ---------------------------------------------------------------- help (Draft 3 04-help, 2026-12-01)
// Numbers checked against the official sites by the design team on 2026-12-01 (draft3 README).
private let LINES: [(String, String, String)] = [
    ("National Domestic Violence Hotline", "24/7 · or text START to 88788", "1-800-799-7233"),
    ("SafeLink · Massachusetts", "Statewide DV hotline · 24/7 · or dial 711", "1-877-785-2020"),
    ("VictimConnect Resource Center", "Stalking & crime victims · call or text", "1-855-484-2846"),
    // Draft 4 (2026-12-06, f23): RAINN added (Aaron); 1-800-656-HOPE, the number on rainn.org
    ("RAINN Sexual Assault Hotline", "24/7 · Confidential", "1-800-656-4673"),
]
private let SAFETY_PLAN = "https://www.thehotline.org/plan-for-safety/"
private let PROTECTIVE_ORDERS = "https://www.mass.gov/how-to/request-an-abuse-prevention-order"

struct HelpScreen: View {
    let onDial: (String) -> Void
    let onText: (String) -> Void                 // Text 911: the Messages app with the number filled in
    let onLink: (String) -> Void                 // safety plan / protective orders, in the browser
    var body: some View {
        Page {
            Header("", "Get Help")
            GlassCard(pad: 18) {
                HStack(alignment: .top, spacing: 14) {
                    Ico(.alert, TextHi, 24).frame(width: 52, height: 52).background(Color.white.opacity(0.14), in: Circle())
                    VStack(alignment: .leading, spacing: 4) {
                        Text("In immediate danger?").ts(.titleLarge)
                        Text("Call 911 now. If you can't talk safely, text 911 instead, and send your address first.").ts(.bodySmall)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                VGap(16)
                HStack(spacing: 12) {
                    ActionButton("Call 911", { onDial("911") }, .accent, icon: .phone)
                    Button { onText("911") } label: {
                        HStack(spacing: 10) {
                            Ico(.message, TextHi, 20)
                            Text("TEXT 911").font(.system(size: 16, weight: .semibold)).tracking(CAPS * 16).foregroundStyle(TextHi)
                        }
                        .frame(maxWidth: .infinity, minHeight: 58, maxHeight: 58)
                        .overlay(Capsule().strokeBorder(Accent, lineWidth: 2))
                        .contentShape(Capsule())
                    }
                    .buttonStyle(Press())
                }
            }
            GlassCard(pad: 18) {
                Eyebrow("Support lines", TextHi)
                ForEach(Array(LINES.enumerated()), id: \.offset) { i, l in
                    if i > 0 { HLine() }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(l.0).tf(19, .medium).foregroundStyle(TextHi)
                            Text(l.1).ts(.bodySmall, TextHi)
                            VGap(4)
                            Text(l.2).tf(19, .semibold).foregroundStyle(TextHi)
                        }
                        Spacer()
                        Ico(.phone, TextHi, 22).frame(width: 58, height: 58).background(Accent, in: Circle()).tappable { onDial(l.2) }
                    }
                    .padding(.vertical, 14)
                }
            }
            HStack(spacing: 12) {
                ForEach([(Ic.shield, "Make a safety plan", SAFETY_PLAN), (.doc, "Protective orders", PROTECTIVE_ORDERS)], id: \.1) { ic, t, url in
                    VStack(alignment: .leading, spacing: 16) {
                        HStack {
                            Ico(ic, TextHi, 20).frame(width: 40, height: 40).background(Color.white.opacity(0.14), in: Circle())
                            Spacer()
                            Ico(.external, TextMid, 20)
                        }
                        Text(t).tf(19, .medium).foregroundStyle(TextHi).lineLimit(2, reservesSpace: true)
                    }
                    .padding(16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Dark, in: CardShape).overlay(CardShape.stroke(CardEdge, lineWidth: 1))
                    .tappable { onLink(url) }
                }
            }
            // Draft 4 (f23): a call from Iris is an ordinary phone call, so it is in the call history
            HStack(alignment: .top, spacing: 10) {
                Ico(.info, TextMid, 16)
                Text("Calls show up in your phone's call history. Clear it if someone else might check your phone.").ts(.bodySmall, TextMid)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 8)
        }
    }
}

// Profile moved to Settings.swift (Draft 3, 2026-12-01).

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

// The companion picker sheet became the full-screen PairScreen (SweepScreens.swift, Draft 3 01b-pair-searching, 2026-12-01).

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

// ---------------------------------------------------------------- discreet mode (Settings → Display)
/// The rows under Display's disguise picker while discreet mode is on (Draft 4, 2026-12-06; was the
/// Discreet mode card on Profile): the weather decoy's cities, the emergency contact and help word,
/// the code, and Hide now. See Discreet.swift for how it works and what it doesn't protect.
struct DiscreetCard: View {
    @State private var askCode = false
    @State private var askCities = false
    @State private var citiesDraft = ""
    @State private var editContact = false

    var body: some View {
        let d = Discreet.shared, g = d.disguise
        GlassCard(pad: 14) {
            if g == .weather {
                RowItem(.pin, "Weather cities", d.cities.joined(separator: ", "),
                        onClick: { citiesDraft = d.cities.joined(separator: ", "); askCities = true }, square: true) { Chevron() }
                HLine()
                // Weather.swift: real weather for saved cities (coordinates only go to Open-Meteo), or built in only
                RowItem(.link, "Live weather", LiveWeather.shared.enabled ? "Real weather for saved cities. Goes online" : "Built-in weather only. Never goes online",
                        square: true) {
                    PToggle(LiveWeather.shared.enabled, { LiveWeather.shared.enabled = $0 })
                }
                HLine()
            }
            // the calculator has no text box, so no help word (the board's 911 button still works)
            if g != .calculator {
                RowItem(.phone, "Emergency contact",
                        d.hasContact ? "\(d.contactName.isEmpty ? d.contactPhone : d.contactName) · search \(d.helpCity)"
                                     : "Text someone from the \(g.title.lowercased()) search",
                        onClick: { editContact = true }, square: true) { Chevron() }
                HLine()
            }
            RowItem(.edit, "Change code", g.unlockHow, onClick: { askCode = true }, square: true) { Chevron() }
            VGap(10)
            PillButton("Hide now", { d.hideAll() }, wide: true, style: .light, icon: .lock)
            VGap(8)
            Text("To hide from anywhere: hold Sweep 2 s, or double-tap it. Iris goes back to \(g.asApp) every time you leave it. Hide also turns the companion into a power bank; your code turns it back. The companion keeps listening underneath. Forgot the code? Reinstalling Iris clears it, and your log with it.")
                .ts(.label, TextMid).fixedSize(horizontal: false, vertical: true)
        }
        .modifier(DiscreetCodeAlert(shown: $askCode, hideAfter: false, digits: g == .calculator))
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
                } header: { Text("Help word") } footer: {
                    Text(!cityOk ? "Use letters only, 3 or more."
                         : clash ? "Pick a city that isn't in your weather list."
                         : isCode ? "That's your unlock code. Pick a different city."
                         : "Search for this word in the notes or weather app to open a text to your contact with the message below. You still press Send. Afterwards the search looks like any other.")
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

/// "Choose a code" (twice), shared by Display's switch and disguise picker and the Sweep tab's hide
/// gesture. hideAfter: the gesture turns discreet mode on and hides at once. digits: for the
/// calculator, digits only (2026-12-06); `then` runs after a good code is saved (picking Calculator).
struct DiscreetCodeAlert: ViewModifier {
    @Binding var shown: Bool
    let hideAfter: Bool
    var digits = false
    var then: (() -> Void)? = nil
    @State private var code = ""
    @State private var again = ""
    @State private var error = false
    @State private var errorText = ""

    func body(content: Content) -> some View {
        let d = Discreet.shared
        let how = digits ? Disguise.calculator.unlockHow : d.disguise.unlockHow
        content
            .onChange(of: shown) { _, on in if on { code = ""; again = "" } }
            .alert("Choose a code", isPresented: $shown) {
                SecureField(digits ? "4 to 20 digits" : "A word or number", text: $code).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .keyboardType(digits ? .numberPad : .default)
                SecureField("Same code again", text: $again).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .keyboardType(digits ? .numberPad : .default)
                Button(hideAfter ? "Save and hide" : "Save") {
                    if let clash = d.codeClash(code) { errorText = clash; error = true }
                    else if digits && !Discreet.norm(code).allSatisfy(\.isNumber) { errorText = "The calculator can only take digits."; error = true }
                    else if Discreet.validCode(code) && Discreet.norm(code) == Discreet.norm(again) {
                        d.setCode(code); d.enabled = true
                        then?()
                        if hideAfter { d.hideAll() }
                    } else { errorText = "Use 4 to 20 \(digits ? "digits" : "letters or numbers"), the same in both boxes."; error = true }
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(hideAfter
                     ? "Iris will look like \(d.disguise.asApp). To get back in: \(how.prefix(1).lowercased() + how.dropFirst())"
                     : "To open Iris: \(how.prefix(1).lowercased() + how.dropFirst())")
            }
            .alert("Can't use that code", isPresented: $error) {
                Button("Try again") { shown = true }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text(errorText)
            }
    }
}
