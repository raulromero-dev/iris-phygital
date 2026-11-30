import SwiftUI
import UIKit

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

    // Evidence export: the CSV goes to whatever the user picks in the share sheet (mail, notes, files).
    func exportURL() -> URL? {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("iris_evidence_log.csv")
        do { try EvidenceLog.shared.csv().write(to: u, atomically: true, encoding: .utf8); return u } catch { return nil }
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
    // A connected session is one sweep in the log.
    func onState(_ s: LinkState) {
        let st = AppState.shared
        if s == .connected && st.link != .connected { EvidenceLog.shared.startSweep() }
        if st.link != s { st.link = s }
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
        st.frame = frame
        frames += 1
        if frames >= 10 {
            let now = nowMs()
            st.fps = Float(frames) * 1000 / Float(max(1, now - fpsAt)); frames = 0; fpsAt = now
        }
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

private struct ShareItem: Identifiable { let id = UUID(); let url: URL }

struct RootView: View {
    @AppStorage("welcomed") private var welcomed = false
    @State private var tab = 0
    @State private var sub: String?            // "heat", "locate", "map" or "device", opened from Sweep
    @State private var picked: Cand?           // the lead shown on "device" (What is this?)
    @State private var share: ShareItem?
    @State private var setupDiscreet = false   // Hide tapped before a discreet-mode code exists

    var body: some View {
        // discreet mode: the weather decoy covers everything, welcome screen included
        if Discreet.shared.hidden {
            WeatherDecoy()
        } else if !welcomed && !Controller.shared.scripted {
            WelcomeScreen { welcomed = true }
        } else {
            main
        }
    }

    private var main: some View {
        let s = AppState.shared, ctl = Controller.shared
        let tabs: [(String, Ic)] = [("Sweep", .sweep), ("Log", .log), ("Help", .help), ("Profile", .profile)]
            + (s.debug ? [("Debug", .info)] : [])
        // Discreet mode's Hide (2026-11-23): last item of the tab bar, which floats over every
        // screen, so it is one tap from anywhere. Not a page: it turns Iris into the weather
        // decoy (Discreet.swift), or asks for a code first if none is set.
        let bar = tabs + [("Hide", .lock)]
        let current = tab < tabs.count ? tab : 0
        // the user's own devices (Known.swift) don't count as leads
        let leads = s.cands.filter { $0.weight >= EvidenceLog.SUSPECT && !KnownDevices.shared.isKnown($0) }.count
        // The tab bar floats over the pages (2026-11-22, Liquid Glass): pages scroll underneath
        // it, so the glass shows them through; the clear inset keeps their last row reachable.
        return ZStack(alignment: .bottom) {
            ZStack(alignment: .bottom) {
                Group {
                    switch tabs[current].0 {
                    case "Sweep":
                        switch sub {
                        case "heat": HeatScreen(onBack: { sub = nil }, onPair: { ctl.pair() }, onCompanion: { tab = 3; sub = nil })
                        case "confirm": ConfirmScreen(onBack: { sub = nil })
                        // tapping a lead opens its card first (2026-11-23); Find it is one button away
                        case "device" where picked != nil:
                            DeviceScreen(c: picked!, onBack: { sub = nil },
                                         onLocate: { ctl.send("TARGET,\(picked!.mac)"); sub = "locate" },
                                         onConfirm: { ConfirmRun.shared.start(mac: picked!.mac, name: picked!.name); sub = "confirm" })
                        case "follow": FollowScreen(onBack: { sub = nil }, onFind: { mac in ctl.send("TARGET,\(mac)"); sub = "locate" })
                        // v2: Locate is the room map + walk guide, with the hot/cold dial below (was two screens in v1)
                        case "locate": LocateScreen(onBack: { sub = nil }, onPair: { ctl.pair() }, onCompanion: { tab = 3; sub = nil },
                                                    onTarget: { ctl.send("TARGET,\($0)") }, onSave: { ctl.saveWalk() },
                                                    onSound: { ctl.send("SOUND,\($0 ? 1 : 0)") }, onAuto: { ctl.send("TARGET,AUTO") },
                                                    onLog: { tab = 1; sub = nil },
                                                    onInfo: { picked = $0; sub = "device" },
                                                    motionStart: { ctl.motion.start() }, motionStop: { ctl.motion.stop() })
                        default: SweepScreen(onPair: { ctl.pair() }, onCompanion: { tab = 3 },
                                             onPick: { c in picked = c; sub = "device" }, onOpen: { sub = $0 },
                                             onRoom: { ctl.setRoom($0) })
                        }
                    case "Log": LogScreen(onExport: { if let u = ctl.exportURL() { share = ShareItem(url: u) } })
                    case "Help": HelpScreen(onDial: { ctl.dial($0) })
                    case "Profile": ProfileScreen(onPair: { ctl.pair() }, onStop: { ctl.stop() }, onSwitch: { ctl.switchCompanion() },
                                                  onForget: { ctl.forgetCompanion() },
                                                  onSend: { ctl.send($0) },
                                                  onClearLog: { EvidenceLog.shared.clear() }, onRoom: { ctl.setRoom($0) })
                    default: DebugScreen(onConnect: { ctl.pair() }, onSend: { ctl.send($0) }, hasSpire: ctl.hasSpire)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: TabBar.height) }
                if let t = s.toast {
                    Text(t).font(.system(size: 14, weight: .medium)).foregroundStyle(TextHi)
                        .padding(.horizontal, 16).padding(.vertical, 10).background(Solid.opacity(0.95), in: Capsule())
                        .padding(.bottom, TabBar.height + 12).transition(.opacity)
                }
            }
            TabBar(tabs: bar, selected: current, badge: leads) { i in
                if i == tabs.count {
                    if Discreet.shared.enabled { Discreet.shared.hideAll() } else { setupDiscreet = true }
                } else { tab = i; sub = nil }
            }
        }
        .background(TabBg)
        // Light: the page tops are pale pink, so the status bar needs dark text
        .preferredColorScheme(.light)
        .sheet(item: $share) { ActivityView(items: [$0.url]) }
        .modifier(DiscreetCodeAlert(shown: $setupDiscreet, hideAfter: true))
        .sheet(isPresented: Binding(get: { s.picking }, set: { s.picking = $0 })) {
            CompanionPicker(onPick: { ctl.choose($0) })
        }
    }
}

// Bottom tab bar: a floating capsule of Liquid Glass (iOS 26 `.glassEffect`, tinted dark so the
// white icons stay readable over the pink/green pages; frosted material before iOS 26). White
// icons, the selected one in a pill, and the number of leads on Sweep. (Was a solid near-black
// bar with rounded top corners, look v2.)
struct TabBar: View {
    static let height: CGFloat = 84                    // capsule + its margin: the pages' bottom inset
    let tabs: [(String, Ic)]; let selected: Int; var badge = 0; let onSelect: (Int) -> Void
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
                .tappable { onSelect(i) }
            }
        }
        .padding(.horizontal, 6).padding(.vertical, 8)
        .modifier(GlassCapsule())
        .padding(.horizontal, 12).padding(.bottom, 2)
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

/// UIActivityViewController for the evidence CSV.
struct ActivityView: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ vc: UIActivityViewController, context: Context) {}
}
