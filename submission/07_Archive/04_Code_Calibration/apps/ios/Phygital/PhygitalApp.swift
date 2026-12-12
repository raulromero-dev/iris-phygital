import SwiftUI
import UIKit
import UserNotifications

// iOS port of the Android app (app/). Its user-facing name is "Iris" for now (home screen and
// in-app text, 2026-11-22); code, bundle ID and docs still say Phygital. Same screens, same protocol (docs/PROTOCOL.md),
// same heat detector and room-map rules; differences are only where iOS differs:
//  - no USB-C serial link (iOS can't host the board's CDC-ACM port): Bluetooth or the laptop bridge;
//  - share sheet instead of Android intents; walks saved to Documents (Files app);
//  - device motion (CoreMotion) instead of Android's rotation vector.
// Scripted runs (simulator):  xcrun simctl launch booted app.phygital.ios -debug YES -transport bridge -autoconnect YES
// (-bridge host:port overrides 127.0.0.1:8766). Launch arguments land in UserDefaults.

@main
struct PhygitalApp: App {
    init() { _ = Controller.shared }
    @Environment(\.scenePhase) private var phase
    var body: some Scene {
        WindowGroup { RootView() }
            // Discreet mode (Discreet.swift): back to the weather decoy whenever Iris goes to the
            // background (home, app switch, lock). Not on .inactive: the Bluetooth pairing-code
            // prompt and permission alerts make the app inactive too, and hiding then would
            // throw the user out mid-pairing.
            .onChange(of: phase) { _, p in if p == .background { Discreet.shared.hide() } }
    }
}

/// The glue Android keeps in MainActivity: owns the link, feeds frames to the heat
/// detector off the main thread and answers the board with DET lines.
final class Controller: LinkListener {
    static let shared = Controller()

    private(set) var link: Link?
    private let thermal = HeatDetector()          // used only on `worker`
    let motion = Motion()                         // room map: steps + heading (Motion.swift)
    private let worker = DispatchQueue(label: "phygital.thermal", qos: .userInitiated)
    private var busy = false
    private var frames = 0
    private var fpsAt = nowMs()
    let scripted: Bool
    let hasSpire: Bool

    private init() {
        let d = UserDefaults.standard
        let s = AppState.shared
        hasSpire = thermal.hasSpire
        s.room = d.string(forKey: "room") ?? "This room"
        var scripted = false
        if d.object(forKey: "debug") != nil { s.debug = d.bool(forKey: "debug"); scripted = true }
        if let t = d.string(forKey: "transport") { s.transport = t; scripted = true }
        if let h = d.string(forKey: "bridge") { s.bridgeHost = h }
        self.scripted = scripted
        let haptic = UIImpactFeedbackGenerator(style: .medium)
        Walk.shared.onQuarter = { haptic.impactOccurred() }    // a tick every 90° of a room-map turn
        // discreet mode's Hide also disguises the board (DISCREET,1); unlocking turns it back
        Discreet.shared.sendToBoard = { [weak self] line in self?.send(line) }
        // the board's 911 pill (SOS line, 2026-12-05): the phone places the call or text (Sos in Discreet.swift)
        Sos.shared.sendToBoard = { [weak self] line in self?.send(line) }
        AppState.shared.onSos = { Sos.shared.arrived($0) }
        // Draft 3 (2026-12-01): Sweep/Notification settings reach the board (Sweep.swift), and a
        // sweep's notifications show while Iris is open too
        Prefs.shared.send = { [weak self] line in self?.send(line) }
        _ = SweepRun.shared
        FollowCheck.shared.resumeIfNeeded()   // a Normal follow check keeps its record across launches (Follow.swift)
        UNUserNotificationCenter.current().delegate = SweepNotifier.shared
        if d.bool(forKey: "autoconnect") { DispatchQueue.main.async { self.pair() } }
    }

    func send(_ line: String) { link?.send(line) }

    // Pair: reconnect to the companion this phone remembers, or let the user pick one first
    // (2026-11-23; was: the first board heard). iOS asks for Bluetooth permission itself the
    // first time a CBCentralManager starts.
    func pair() {
        stop()
        if AppState.shared.transport == "bridge" { startLink(nil) }
        else if let id = Companions.shared.chosen { startLink(id) }
        else { AppState.shared.picking = true }
    }

    /// From the picker: remember this board and connect to it.
    func choose(_ id: UUID) {
        AppState.shared.picking = false
        Companions.shared.chosen = id
        stop()
        startLink(id)
    }

    /// Profile → "Forget this companion": drop the link and stop remembering the board, so the
    /// next Pair opens the picker. The pairing keys live in iOS and on the board; the app can't
    /// remove them (Profile tells the user how: Settings, and the board's 5 s button hold).
    func forgetCompanion() {
        stop()
        Companions.shared.chosen = nil
    }

    /// Profile → "Switch companion": drop the link (so that board advertises again) and open the picker.
    func switchCompanion() {
        stop()
        AppState.shared.picking = true
    }

    private var current: UUID?                    // the board the BLE link is for, to file its name

    private func startLink(_ id: UUID?) {
        AppState.shared.clear()
        current = id
        if let id { link = BleLink(listener: self, target: id) }
        else { link = BridgeLink(hostPort: AppState.shared.bridgeHost, listener: self) }
        link?.connect()
    }

    func stop() { link?.disconnect(); link = nil }

    func setRoom(_ r: String) { AppState.shared.room = r; UserDefaults.standard.set(r, forKey: "room") }

    // Opens the phone app with the number filled in; iOS still asks before calling.
    func dial(_ number: String) {
        let digits = number.filter { $0.isNumber }
        if let u = URL(string: "tel:\(digits)") { UIApplication.shared.open(u) }
    }

    // Text 911 (Draft 3 help): the Messages app with the number filled in; the user writes and sends.
    func sms(_ number: String) {
        if let u = URL(string: "sms:\(number.filter { $0.isNumber })") { UIApplication.shared.open(u) }
    }

    /// Help's links (safety plan, protective orders): in the browser, outside the app.
    func openURL(_ url: String) { if let u = URL(string: url) { UIApplication.shared.open(u) } }

    /// Notifications settings → Allow: iOS asks once; after that only Settings can change it.
    func askNotify() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    /// One Log entry for the share sheet: what it is, when and where, the notes, and its photos.
    func shareItems(_ e: Entry) -> [Any] {
        let text = "\(e.name) (\(entryRadio(e))) · \(e.risk.label) risk\n\(Exporter.ts(e.at)) · \(e.room)"
            + (e.mac.isEmpty ? "" : "\n\(e.mac)\(e.rssi != 0 ? " · \(e.rssi) dBm" : "")")
            + (foundWord(e.found).map { "\n\($0)" } ?? "") + e.notes.map { "\nNote: \($0.text)" }.joined() + "\nA lead from Iris, not proof."
        return [text] + photoFiles(e)
    }

    // Take photo (entry, "If you find something"): the JPEG from the camera goes to the log's
    // photos/ folder and is attached to the entry, or becomes its own entry (Tools.swift attachPhoto).
    func savePhoto(_ data: Data?, for e: Entry?) {
        guard let data else { return }
        let name = "photo-\(nowMs()).jpg"
        guard (try? data.write(to: EvidenceLog.shared.photoFile(name), options: .atomic)) != nil else { toast("couldn't save the photo"); return }
        if let e { EvidenceLog.shared.update(e) { $0.photos.append(name) } } else { attachPhoto(name, "Photo") }
    }

    // The walk log stays on the phone (it holds other people's addresses): Documents/walks,
    // visible in Files › On My iPhone › Phygital, or AirDrop it to the laptop from there.
    func saveWalk() {
        let fm = FileManager.default
        guard let docs = fm.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
        let dir = docs.appendingPathComponent("walks")
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyyMMdd_HHmmss"
        let url = dir.appendingPathComponent("walk_\(f.string(from: Date())).json")
        do {
            try fm.createDirectory(at: dir, withIntermediateDirectories: true)
            try Walk.shared.toJson().write(to: url, atomically: true, encoding: .utf8)
            toast("saved \(url.lastPathComponent)")
        } catch { toast("couldn't save: \(error.localizedDescription)") }
    }

    func toast(_ msg: String) {
        AppState.shared.toast = msg
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) {
            if AppState.shared.toast == msg { AppState.shared.toast = nil }
        }
    }

    // ---- LinkListener (main thread)
    // Draft 3 (2026-12-01): a sweep is a tap of Start (SweepRun), not a connection. On connecting the
    // companion gets this phone's haptics/sound settings; Always on starts a rolling sweep.
    func onState(_ s: LinkState) {
        // Sweep hand-over (Sweep.swift SweepRun.handoff): the board dropped the link on purpose to scan
        // alone. Keep showing "connected" while Link.swift searches for it, and treat its return as
        // the sweep's end, not a new connection. Only a real give-up (.off) reaches the user.
        let run = SweepRun.shared
        if run.handoff {
            switch s {
            case .connected: run.onLinkBack(); Prefs.shared.applyToBoard(); return
            case .off: run.onLinkLost()
            default: return
            }
        }
        let st = AppState.shared
        let was = st.link
        if st.link != s { st.link = s }
        if s == .connected && was != .connected {
            Prefs.shared.applyToBoard()
            if Prefs.shared.alwaysOn { SweepRun.shared.start() }
        }
        if s == .off && was == .connected { SweepRun.shared.stop() }
    }

    func onLine(_ line: String) {
        AppState.shared.onLine(line)
        // the board's name (INFO, after HELLO and after every NAME) is filed under its identifier,
        // so the picker and Profile can show it while the board is away
        if line.hasPrefix("INFO,"), let id = current, let d = AppState.shared.device { Companions.shared.setName(id, d.name) }
    }

    // Each frame: show it, run the detectors off the main thread, answer the board with DET.
    func onFrame(_ frame: [Float]) {
        let st = AppState.shared
        if let prev = st.frame, prev.count == frame.count { st.shown = zip(prev, frame).map { ($0 + $1) / 2 } } else { st.shown = frame }
        st.frame = frame
        frames += 1
        if frames >= 10 {
            let now = nowMs()
            st.fps = Float(frames) * 1000 / Float(max(1, now - fpsAt)); frames = 0; fpsAt = now
        }
        if !Prefs.shared.thermal { return }    // Sweep settings: Thermal off, the frames are only shown (Draft 3)
        if busy { return }                     // still on the previous frame: skip
        busy = true
        let spire = st.debug && st.runSpire
        worker.async { [thermal] in
            let d = thermal.process(nowMs(), frame, runSpire: spire)
            DispatchQueue.main.async {
                st.det = d
                EvidenceLog.shared.noteHeat(d, room: st.room)
                self.link?.send(d.line)
                self.busy = false
            }
        }
    }
}

private struct ShareItem: Identifiable { let id = UUID(); let items: [Any] }
private struct PhotoFor: Identifiable { let id = UUID(); let entry: Entry? }

struct RootView: View {
    @AppStorage("welcomed") private var welcomed = false
    @State private var tab = 0
    @State private var sub: String?            // a screen opened from Sweep ("locate", "heat", "entry", "device", ...)
    @State private var toolFrom: String?       // where Thermal goes back to (Sweep or Locate)
    @State private var picked: Cand?           // the lead shown on "device" (What is this?)
    @State private var entry: Entry?           // the Log entry shown on "entry" or the Log tab
    @State private var exporting = false       // the Log's export sheet
    @State private var share: ShareItem?
    @State private var photo: PhotoFor?        // Take photo, for this entry (nil: a new one)
    @State private var setupDiscreet = false   // Hide tapped before a discreet-mode code exists
    @State private var holding = false         // the Sweep tab is being held (Draft 4 hide gesture): ring shown
    @State private var pressing = false
    @State private var holdProgress = 0.0
    @State private var lastSweepTap = Date.distantPast
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        ZStack {
            // discreet mode: the decoy covers everything, welcome screen included (Notes, Calculator
            // or Weather since 2026-12-06, Decoys.swift)
            if Discreet.shared.hidden {
                DecoyView()
            } else if !welcomed && !Controller.shared.scripted {
                WelcomeScreen { welcomed = true }
            } else {
                main
            }
            // the board's 911 countdown (Discreet.swift) covers everything, the decoy included
            SosLayer()
        }
    }

    private var actions: ProfileActions {
        let ctl = Controller.shared
        return ProfileActions(onPair: { ctl.pair() }, onForget: { ctl.forgetCompanion() }, onSwitch: { ctl.switchCompanion() },
                              onSend: { ctl.send($0) }, onRoom: { ctl.setRoom($0) },
                              onExport: { files in if !files.isEmpty { share = ShareItem(items: files) } },
                              askNotify: { ctl.askNotify() })
    }

    private func openTool(_ t: String, from: String?) { toolFrom = from; sub = t }

    /// Discreet mode's Hide: the app and the board, or a code first if none is set.
    private func hide() { if Discreet.shared.enabled { Discreet.shared.hideAll() } else { setupDiscreet = true } }

    @ViewBuilder private func entryScreen(_ e: Entry, onBack: @escaping () -> Void) -> some View {
        let ctl = Controller.shared
        EntryScreen(start: e, onBack: onBack, onPhoto: { photo = PhotoFor(entry: $0) },
                    onShare: { share = ShareItem(items: ctl.shareItems($0)) })
    }

    private var main: some View {
        let s = AppState.shared, ctl = Controller.shared, run = SweepRun.shared
        // Draft 4 (2026-12-06): the fourth tab is called Settings (was Profile)
        let tabs: [(String, Ic)] = [("Sweep", .sweep), ("Log", .log), ("Help", .help), ("Settings", .profile)]
            + (s.debug ? [("Debug", .info)] : [])
        // Discreet mode's Hide was the tab bar's last item (2026-11-23). Draft 4 (2026-12-06, Aaron)
        // makes it a gesture on the Sweep tab instead, one press from anywhere like the item was:
        // hold it 2 s (a ring fills, "Keep holding…") or double-tap it. Settings → Display says so.
        let bar = tabs
        let current = tab < tabs.count ? tab : 0
        // Thermal was full screen without the tab bar for a while (2026-12-01); it is a normal page
        // again (2026-12-04, as Android), so no screen hides the bar now.
        let tool = false
        // The tab bar floats over the pages (2026-11-22, Liquid Glass): pages scroll underneath
        // it, so the glass shows them through; the clear inset keeps their last row reachable.
        return ZStack(alignment: .bottom) {
            ZStack(alignment: .bottom) {
                Group {
                    switch tabs[current].0 {
                    case "Sweep":
                        switch sub {
                        case "heat": HeatScreen(onBack: { sub = toolFrom }, onPair: { ctl.pair() }, onCompanion: { tab = 3; sub = nil })
                        case "entry" where entry != nil: entryScreen(entry!, onBack: { sub = nil })
                        case "confirm": ConfirmScreen(onBack: { sub = nil })
                        // "What is this?" is opened from Locate now (Draft 3), and goes back there
                        case "device" where picked != nil:
                            DeviceScreen(c: picked!, onBack: { sub = "locate" },
                                         onLocate: { ctl.send("TARGET,\(picked!.mac)"); sub = "locate" },
                                         onConfirm: { ConfirmRun.shared.start(mac: picked!.mac, name: picked!.name); sub = "confirm" })
                        case "follow": FollowScreen(onBack: { sub = nil }, onFind: { mac in ctl.send("TARGET,\(mac)"); sub = "locate" })
                        // Draft 3 Locate: room map, signal bar, Sweep guide or manual check (MapScreen.swift)
                        case "locate": LocateScreen(onBack: { sub = nil }, onPair: { ctl.pair() }, onCompanion: { tab = 3; sub = nil },
                                                    onTool: { openTool($0, from: "locate") }, onInfo: { picked = $0; sub = "device" },
                                                    onLog: { tab = 1; sub = nil }, onPhoto: { photo = PhotoFor(entry: $0) }, onDone: { sub = nil },
                                                    motionStart: { ctl.motion.start() }, motionStop: { ctl.motion.stop() })
                        default: SweepScreen(onPair: { ctl.pair() }, onCompanion: { tab = 3 },
                                             onLocate: { c in ctl.send("TARGET,\(c.mac)"); LocateState.shared.reset(); sub = "locate" },
                                             onOpen: { t in if t == "heat" { openTool(t, from: nil) } else { sub = t } },
                                             onEntry: { entry = $0; sub = "entry" })
                        }
                    case "Log":
                        if let e = entry { entryScreen(e, onBack: { entry = nil }) }
                        else { LogScreen(onExport: { exporting = true }, onEntry: { entry = $0 }) }
                    case "Help": HelpScreen(onDial: { ctl.dial($0) }, onText: { ctl.sms($0) }, onLink: { ctl.openURL($0) })
                    case "Settings": ProfileScreen(a: actions)
                    default: DebugScreen(onConnect: { ctl.pair() }, onSend: { ctl.send($0) }, hasSpire: ctl.hasSpire)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: tool ? 0 : TabBar.height) }
                if let t = s.toast {
                    Text(t).tf(14, .medium).foregroundStyle(TextHi)
                        .padding(.horizontal, 16).padding(.vertical, 10).background(Solid.opacity(0.95), in: Capsule())
                        .padding(.bottom, (tool ? 0 : TabBar.height) + 12).transition(.opacity)
                        // the transition only plays inside an animation: toasts used to pop in and out
                        .animation(.easeOut(duration: 0.2), value: s.toast)
                }
            }
            if !tool {
                // Draft 3: the Sweep tab shows how many devices this sweep found (was: every lead heard)
                TabBar(tabs: bar, selected: current, badge: run.phase != .idle ? run.found.count : 0,
                       onHolding: { on in
                           pressing = on
                           if on {
                               // shown after 0.2 s, so a plain tap on Sweep doesn't flash it; the ring
                               // fills over what is left of the 2 s
                               DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) {
                                   guard pressing else { return }
                                   withAnimation(.easeOut(duration: 0.15)) { holding = true }
                                   withAnimation(.linear(duration: HideHold.HOLD_S - 0.2)) { holdProgress = 1 }
                               }
                           } else { holding = false; holdProgress = 0 }
                       },
                       onHeld: { pressing = false; holding = false; holdProgress = 0; hide() }) { i in
                    // a second tap on Sweep within 0.35 s hides; the first one still acts at once
                    if i == 0 {
                        if Date().timeIntervalSince(lastSweepTap) < 0.35 { lastSweepTap = .distantPast; hide(); return }
                        lastSweepTap = Date()
                    }
                    tab = i; sub = nil; entry = nil
                }
            }
            if holding { HideHold(progress: holdProgress, tabs: bar.count).allowsHitTesting(false).transition(.opacity) }
            // pairing (Draft 3 01b-pair-searching): a full screen over everything, as the picker was a sheet
            if s.picking {
                PairScreen(onPick: { ctl.choose($0) }, onBack: { s.picking = false })
                    .transition(still ? .opacity : .move(edge: .bottom))
            }
        }
        // the pair screen rises from the bottom and goes back down the same way (it used to appear
        // with no motion: `picking` is set outside any animation); no bounce, it is not thrown
        .animation(still ? .easeOut(duration: 0.2) : .spring(duration: 0.4, bounce: 0), value: s.picking)
        .animation(.easeOut(duration: 0.2), value: s.toast)
        .background(TabBg)
        // Light: the page tops are pale pink, so the status bar needs dark text; the dark full-screen
        // the thermal view needs light text
        .preferredColorScheme(tool ? .dark : .light)
        .sheet(item: $share) { ActivityView(items: $0.items) }
        .d3Sheet(isPresented: $exporting) { ExportSheet(a: actions) { exporting = false } }
        .fullScreenCover(item: $photo) { p in
            PhotoTaker { data in photo = nil; ctl.savePhoto(data, for: p.entry) }.ignoresSafeArea()
        }
        .modifier(DiscreetCodeAlert(shown: $setupDiscreet, hideAfter: true))
    }
}

// Bottom tab bar: a floating capsule of Liquid Glass (iOS 26 `.glassEffect`, tinted dark so the
// white icons stay readable over the pink/green pages; frosted material before iOS 26). White
// icons, the selected one in a pill, and the number of devices this sweep found on Sweep (Draft 3;
// was every lead heard). (Was a solid near-black
// bar with rounded top corners, look v2.)
struct TabBar: View {
    static let height: CGFloat = 84                    // capsule + its margin: the pages' bottom inset
    let tabs: [(String, Ic)]; let selected: Int; var badge = 0
    var onHolding: (Bool) -> Void = { _ in }; var onHeld: () -> Void = {}   // the Sweep tab's hide hold
    let onSelect: (Int) -> Void
    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(tabs.enumerated()), id: \.offset) { i, t in
                let on = i == selected
                VStack(spacing: 6) {
                    // Narrower selection pill when Debug adds a sixth tab (2026-11-30): six tabs at 22 pt
                    // need ~444 pt and a 402 pt iPhone pushed every page off both edges.
                    Ico(t.1, on ? TextHi : TextMid, 24)
                        .padding(.horizontal, tabs.count > 5 ? 12 : 22).padding(.vertical, 7)
                        .background(on ? Color.white.opacity(0.12) : .clear, in: Capsule())
                        .overlay(alignment: .topTrailing) {
                            if t.0 == "Sweep" && badge > 0 {
                                Text("\(badge)").font(.system(size: 12, weight: .semibold)).foregroundStyle(TextHi)
                                    .frame(minWidth: 20, minHeight: 20).background(Accent, in: Circle()).offset(x: 4, y: -6)
                            }
                        }
                    Text(t.0).font(.system(size: 12, weight: on ? .medium : .regular)).foregroundStyle(on ? TextHi : TextMid)
                }
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .onTapGesture { onSelect(i) }
                .modifier(SweepHold(on: i == 0, onHolding: onHolding, onHeld: onHeld))
            }
        }
        .padding(.horizontal, 6).padding(.vertical, 8)
        .modifier(GlassCapsule())
        .padding(.horizontal, 12).padding(.bottom, 2)
    }
}

/// Sweep only: held 2 s, Iris hides (Draft 4 f31); onPressingChanged drives the ring.
private struct SweepHold: ViewModifier {
    let on: Bool; let onHolding: (Bool) -> Void; let onHeld: () -> Void
    func body(content: Content) -> some View {
        if on {
            content.onLongPressGesture(minimumDuration: HideHold.HOLD_S, maximumDistance: 40, perform: onHeld, onPressingChanged: onHolding)
        } else { content }
    }
}

/// Draft 4 f31: while the Sweep tab is held, the page dims and a ring fills over 2 s; "Keep holding…"
/// says what letting it fill does. Shown 0.2 s into the press (RootView), so a tap doesn't flash it.
struct HideHold: View {
    static let HOLD_S = 2.0
    let progress: Double; let tabs: Int
    var body: some View {
        let d = Discreet.shared
        GeometryReader { g in
            ZStack(alignment: .bottomLeading) {
                Color.black.opacity(0.6).ignoresSafeArea()
                VStack(spacing: 14) {
                    ZStack {
                        Circle().stroke(Color.white.opacity(0.15), lineWidth: 6)
                        Circle().trim(from: 0, to: progress).stroke(Accent, style: StrokeStyle(lineWidth: 6, lineCap: .round)).rotationEffect(.degrees(-90))
                        Ico(.shield, TextHi, 34)
                    }
                    .frame(width: 112, height: 112)
                    Text("Keep holding…").tf(22, .semibold).foregroundStyle(TextHi)
                    Text(d.enabled ? "Iris will lock and look like \(d.disguise.asApp). Logs stay hidden until you unlock."
                         : "Then choose a code: Iris will look like \(d.disguise.asApp) until you type it.")
                        .ts(.body, TextHi).multilineTextAlignment(.center).padding(.horizontal, 32)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                // the ring around the Sweep tab and the hint above it, where the finger is
                let w = (g.size.width - 36) / CGFloat(max(tabs, 1))
                VStack(alignment: .leading, spacing: 10) {
                    Text("Hold Sweep 2 s, or double-tap").tf(14, .medium).foregroundStyle(TextHi)
                        .padding(.horizontal, 12).padding(.vertical, 7).background(Accent, in: Capsule())
                    Circle().stroke(Accent, lineWidth: 2).frame(width: 84, height: 84)
                        .padding(.leading, 18 + w / 2 - 42)
                }
                .padding(.leading, 12).padding(.bottom, -6)
            }
        }
    }
}

/// Liquid Glass where the system has it (iOS 26+), a frosted dark capsule before that.
struct GlassCapsule: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular.tint(Color.black.opacity(0.35)).interactive(), in: Capsule())
        } else {
            content.background(Capsule().fill(.ultraThinMaterial).environment(\.colorScheme, .dark))
                .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
        }
    }
}

/// UIActivityViewController for exports and shared Log entries.
struct ActivityView: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}
