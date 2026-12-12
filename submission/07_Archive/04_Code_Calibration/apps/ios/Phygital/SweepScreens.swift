import SwiftUI

// ---------------------------------------------------------------- sweep (Draft 3, 2026-12-01)
// Frames 01b-pair-no-device, 02-sweep-pair / -scanning / -high-risk / -swipe-dismiss / -dismissed /
// -marked. The flower is the Start button; the list under it is this sweep's devices (or the last
// sweep's while idle). Port of app/…/SweepScreens.kt. Replaces the look-v2 Sweep (Around you / Mine
// chips, the guide card): Mine moved to Settings › My devices, the guide to Locate.

private func sweepDate(_ ms: Int64) -> String {
    let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = "MMM d · h:mm a"
    return f.string(from: Date(timeIntervalSince1970: Double(ms) / 1000))
}

extension Cand {
    /// One lead per address and radio (a board can hear the same address on both).
    var sweepKey: String { mac + String(radio) }
}

/// "Very close" / "Nearby" / "Farther away", then the radio.
/// A device's name for display: the board sends an empty name when it has none (no vendor match).
func displayName(_ s: String) -> String { s.trimmingCharacters(in: .whitespaces).isEmpty ? "Unnamed device" : s }

func leadLine(_ c: Cand) -> String { "\(signalWord(c.rssi)) · \(c.radio == "W" ? "Wi-Fi" : "Bluetooth")" }

/// Where the strongest reading came from, relative to where the phone faces now: 0 ahead, 1 right,
/// 2 behind, 3 left. Only when the room-map walk measured a bearing for this lead (Walk.swift).
func petalFor(_ mac: String?) -> Int? {
    guard let mac, let b = Walk.shared.guide(Walk.shared.spots, mac).bearing, let h = Walk.shared.heading else { return nil }
    let d = norm180(b - h)
    return abs(d) < 45 ? 0 : (45...135).contains(d) ? 1 : (-135 ... -45).contains(d) ? 3 : 2
}

private let PETAL_WORDS = ["Strongest signal is ahead", "Strongest signal is to your right", "Strongest signal is behind you", "Strongest signal is to your left"]

struct SweepScreen: View {
    let onPair: () -> Void
    let onCompanion: () -> Void
    let onLocate: (Cand) -> Void
    let onOpen: (String) -> Void
    let onEntry: (Entry) -> Void
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var marking: Cand?
    @State private var draft = ""

    var body: some View {
        let s = AppState.shared, run = SweepRun.shared
        let connected = s.link == .connected
        let phase = run.phase, found = run.found, alwaysOn = Prefs.shared.alwaysOn
        let heat = s.det?.heat ?? 0
        let live = phase == .done || (phase == .scanning && alwaysOn)
        let risks = found.map { riskOf($0.weight) }
        let top: Risk? = risks.contains(.high) ? .high : risks.contains(.medium) ? .medium : risks.isEmpty ? nil : .low
        let mode: Flower = !connected ? .noDevice
            : phase == .scanning && !alwaysOn ? .scanning(run.progress)
            : live ? .result(top, found.count) : .ready
        let petal = live && Walk.shared.heading != nil ? petalFor(found.first?.mac) : nil
        // this sweep's devices, or the last sweep's while idle (frames: "Found in this room" / "Your last sweep")
        let shown = live ? found : run.last?.found ?? []

        Page(alert: live && top == .high) {
            Header(!connected ? "Welcome to Iris" : phase == .idle ? "Ready · Wi-Fi + BLE on" : "Scanning Wi-Fi + BLE", "Sweep") {
                DevicePill(onPair: onPair, onOpen: onCompanion)
            }
            GlassCard(pad: 14) {
                PetalFlower(mode: mode, petal: petal)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()   // the tap is felt (2026-12-04)
                        if !connected { onPair() } else if phase != .scanning { run.start() }
                    }
                    .accessibilityAddTraits(.isButton)
                if !connected { EmptyView() }
                else if let petal { HintLine(PETAL_WORDS[petal], .arrow) }
                else if case .scanning = mode { HintLine("From your current position") }
                else if case .result = mode { HintLine(alwaysOn ? "Always on · listening" : "Tap the flower to sweep again") }
                else { HintLine("Hold your phone at chest height") }
                VGap(4)
            }

            if connected && (live || run.last != nil) {
                GlassCard(fill: Dark, pad: 16) {
                    CardHead(live ? "Found in this room" : "Your last sweep",
                             live ? sweepDate(phase == .done ? run.doneAt : nowMs()) : run.last.map { sweepDate($0.at) })
                    VGap(4)
                    if shown.isEmpty {
                        Text(live ? "Nothing to look at in this room." : "Nothing was found last time.").ts(.bodySmall).padding(.vertical, 12)
                    }
                    ForEach(Array(shown.enumerated()), id: \.element.sweepKey) { i, c in
                        if i > 0 { HLine() }
                        if live {
                            SwipeRow(onDismiss: { run.dismiss(c) }) { LeadRow(c: c, onClick: { onLocate(c) }, onMine: { draft = c.name; marking = c }) }
                        } else {
                            LeadRow(c: c, onClick: { onLocate(c) }, onMine: { draft = c.name; marking = c })
                        }
                    }
                    if live && !shown.isEmpty {
                        Text("Tap one to find it. Swipe left to dismiss it.").ts(.label).padding(.top, 8)
                    }
                }
            }

            Tools(onThermal: { onOpen("heat") }, heat: heat)
            // Not in Draft 3, kept: the follow check's walk test depends on it
            FollowCard(onOpen: { onOpen("follow") })
        }
        .overlay(alignment: .bottom) {
            // in (0.25 s) and out (0.2 s) along the same edge; animated here, as the toast is set
            // outside any animation and used to pop in; Reduce Motion: a fade only
            ZStack {
                if let t = run.toast {
                    SaveToast(t: t, onView: { run.toast = nil; if let e = t.entry { onEntry(e) } })
                        .padding(.horizontal, 18).padding(.bottom, 8)
                        .transition(still ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                }
            }
            .animation(.easeOut(duration: run.toast == nil ? 0.2 : 0.25), value: run.toast)
        }
        // the toast stays 4 s, as a snackbar would
        .task(id: run.toast) {
            guard run.toast != nil else { return }
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            if !Task.isCancelled { run.toast = nil }
        }
        .alert("This is mine", isPresented: Binding(get: { marking != nil }, set: { if !$0 { marking = nil } }), presenting: marking) { c in
            TextField("Name", text: $draft)
            Button("Mark as mine") { KnownDevices.shared.add(c, label: draft.trimmingCharacters(in: .whitespaces)) }
            Button("Cancel", role: .cancel) {}
        } message: { c in
            Text("It stays listed under My devices and no longer raises an alert. The companion still hears it." +
                 (Known.rotating(String(c.radio), c.name) ? " This tag changes its address about every 15 minutes, so it may show up again." : ""))
        }
    }
}

/// One device of the sweep: tap to Locate it; hold for "This is mine" (iOS's own long-press menu,
/// as the rows had before Draft 3).
private struct LeadRow: View {
    let c: Cand; let onClick: () -> Void; let onMine: () -> Void
    var body: some View {
        let r = riskOf(c.weight)
        HStack(spacing: 16) {
            Ico(c.radio == "W" ? .wifi : .bt, TextHi, 24).frame(width: 52, height: 52)
                .background(r == .high ? Accent : Color.white.opacity(0.12), in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                // the name is how a device is told apart: two lines before it truncates (vendor names reach 32 characters)
                Text(displayName(c.name)).tf(19, .medium).foregroundStyle(TextHi).lineLimit(2)
                Text(leadLine(c)).ts(.bodySmall).lineLimit(1)
            }
            .layoutPriority(1)
            Spacer(minLength: 0)
            if r == .medium { RiskBadge(.medium) }
            SignalBars(c.rssi)
        }
        .padding(.vertical, 12)
        .tappable(onClick)
        .contextMenu { Button("This is mine", systemImage: "person.crop.circle.badge.checkmark", action: onMine) }
    }
}

/// Swipe left to dismiss (02-sweep-swipe-dismiss): the row slides away over the frame's white wipe.
/// A horizontal drag only, so the page still scrolls.
private struct SwipeRow<Content: View>: View {
    let onDismiss: () -> Void
    let content: Content
    @State private var dx: CGFloat = 0
    init(onDismiss: @escaping () -> Void, @ViewBuilder content: () -> Content) { self.onDismiss = onDismiss; self.content = content() }

    var body: some View {
        content
            .offset(x: dx)
            .background {
                if dx < 0 { LinearGradient(colors: [.clear, .white.opacity(0.85)], startPoint: .leading, endPoint: .trailing) }
            }
            .clipped()
            .simultaneousGesture(
                DragGesture(minimumDistance: 16)
                    .onChanged { v in if abs(v.translation.width) > abs(v.translation.height) { dx = min(0, v.translation.width) } }
                    .onEnded { v in
                        if v.translation.width < -110 || v.predictedEndTranslation.width < -240 {
                            withAnimation(.easeOut(duration: 0.2)) { dx = -600 }
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { onDismiss() }
                        } else { withAnimation(.spring(duration: 0.3)) { dx = 0 } }
                    })
    }
}

// ---------------------------------------------------------------- pair (01b-pair-searching)
/// "Pair device": every companion advertising nearby, closest first, with a Pair button. The code is
/// typed in the phone's own Bluetooth dialog (apps can't type it), as before: the BLE link
/// (Controller.choose → BleLink) is unchanged. Replaces the picker sheet (2026-11-23). Boards
/// advertise no name: one paired before shows its remembered name (Companions).
struct PairScreen: View {
    let onPick: (UUID) -> Void
    let onBack: () -> Void
    @State private var scanner = BoardScanner()
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        let chosen = Companions.shared.chosen
        // 10 dB steps, then first seen: closest first without rows trading places every second
        let boards = scanner.found.sorted { ($0.rssi / 10, -$0.first) > ($1.rssi / 10, -$1.first) }
        Page {
            Header("Sweep", "Pair device", onBack: onBack)
            GlassCard(pad: 18) {
                // the search ring grows out every 1.8 s; with Reduce Motion it stays as one still ring
                TimelineView(.animation(minimumInterval: 1.0 / 30, paused: still)) { tl in
                    let p = still ? 0.5 : tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1.8) / 1.8
                    ZStack {
                        Canvas { ctx, size in
                            let r = min(size.width, size.height) / 2, c = CGPoint(x: size.width / 2, y: size.height / 2)
                            func ring(_ rr: CGFloat) -> Path { Path(ellipseIn: CGRect(x: c.x - rr, y: c.y - rr, width: 2 * rr, height: 2 * rr)) }
                            ctx.stroke(ring(r * 0.95), with: .color(.white.opacity(0.25)), lineWidth: 1)
                            ctx.stroke(ring(r * 0.68), with: .color(.white.opacity(0.45)), lineWidth: 1.2)
                            ctx.stroke(ring(r * (0.35 + 0.6 * p)), with: .color(Accent.opacity(0.6 * (1 - p))), lineWidth: 1)
                        }
                        FlowerGlyph().frame(width: 70, height: 70)
                    }
                }
                .aspectRatio(1.6, contentMode: .fit).frame(maxWidth: .infinity)
                HStack(spacing: 12) {
                    ProgressView().tint(Accent).controlSize(.small)
                    Text(boards.isEmpty ? "Looking for your device…" : "Found \(boards.count) nearby").tf(18, .medium).foregroundStyle(TextHi)
                }
                .frame(maxWidth: .infinity)
            }
            GlassCard(fill: Dark, pad: 18) {
                VStack(alignment: .leading, spacing: 16) {
                    StepRow(n: "1", title: "Turn it on", detail: "Switch it on until its screen lights up.", disc: .white.opacity(0.18))
                    StepRow(n: "2", title: "Hold it near your phone", detail: "Keep them within about 1 m.", disc: .white.opacity(0.18))
                    StepRow(n: "3", title: "Enter the code it shows", detail: "Your phone asks for the code on the device's screen.", disc: .white.opacity(0.18))
                }
            }
            ForEach(boards) { b in
                let name = Companions.shared.name(b.id)
                HStack(spacing: 16) {
                    Ico(.target, CocoBlack, 28).frame(width: 58, height: 58).background(LightPill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(name ?? "Iris companion · \(b.id.uuidString.suffix(4))").tf(19, .medium).foregroundStyle(TextHi).lineLimit(1)
                        Text("Found nearby · \(b.rssi > -60 ? "strong signal" : b.rssi > -75 ? "good signal" : "weak signal")" +
                             (b.id == chosen ? " · last used" : "")).ts(.bodySmall)
                    }
                    Spacer(minLength: 0)
                    Text("PAIR").font(.system(size: 17, weight: .semibold)).tracking(CAPS * 17).foregroundStyle(CocoBlack)
                        .padding(.horizontal, 22).padding(.vertical, 12).background(LightPill, in: Capsule())
                        .tappable { onPick(b.id) }
                }
                .padding(.horizontal, 6)
            }
            // the usual cause of "it connects, then drops": iOS still holds a pairing the board
            // has forgotten (reflashed, or PAIR,FORGET), and only Settings can remove it
            Text("Pairing keeps failing? In Settings → Bluetooth, tap ⓘ next to Phygital, choose Forget This Device, then try again.")
                .ts(.label).padding(.horizontal, 6)
        }
        .onAppear { scanner.start() }
        .onDisappear { scanner.stop() }
    }
}

/// The four-petal mark from the pairing frame.
private struct FlowerGlyph: View {
    var body: some View {
        Canvas { ctx, size in
            let r = min(size.width, size.height) * 0.2, c = CGPoint(x: size.width / 2, y: size.height / 2)
            for (dx, dy) in [(0.0, -1.0), (1.0, 0.0), (0.0, 1.0), (-1.0, 0.0)] {
                let pc = CGPoint(x: c.x + dx * r * 1.1, y: c.y + dy * r * 1.1)
                ctx.stroke(Path(ellipseIn: CGRect(x: pc.x - r, y: pc.y - r, width: 2 * r, height: 2 * r)), with: .color(.white), lineWidth: 2)
            }
            let rc = r * 1.05
            ctx.fill(Path(ellipseIn: CGRect(x: c.x - rc, y: c.y - rc, width: 2 * rc, height: 2 * rc)), with: .color(.white))
        }
    }
}
