import SwiftUI

// ---------------------------------------------------------------- locate (Draft 3, 2026-12-01)
// Frames 02.5-locate, -found-not-found, -mark-threat, -manual-check-start and 02.6-manual-check-step-*.
// One screen, as the iPhone has had it since look v2: the room map (Walk.swift, Aaron's walk; on Pro
// iPhones the LiDAR scan, RoomScan.swift) on top, the signal as a 10-step bar, then the Sweep guide
// (start in the middle, the corners, follow the signal, "Have you found it?"), or the manual check
// when the signal doesn't lead anywhere. The hot/cold ring, Next/Auto, the lead chips and the walk's
// Save/Undo/Clear buttons are gone, as on Android (Draft 3 picks the target on Sweep); the clicks
// switch moved to Sweep settings (Sound). Nothing here changes what counts as a suspect.
// Port of app/…/Locate.kt (screen) and MapScreen.kt (RoomMap); phone sensors in Motion.swift.

/// Where Locate is, kept while the user steps out to Thermal and back.
@Observable
final class LocateState {
    static let shared = LocateState()
    var step = 0                // Sweep guide: 0..3
    var manual = -1             // manual check step, -1 off, MANUAL.count = done
    var found = false           // "If you find something" card
    func reset() { step = 0; manual = -1; found = false }
}

/// Distance as words (UNCALIBRATED; −55 is the board's own "close" line).
func distanceWord(_ rssi: Int) -> String { rssi > -55 ? "Right here" : rssi > -65 ? "About 1 m away" : rssi > -75 ? "A few metres away" : "Far" }

/// The manual check (02.6): eleven places to look, each with a hint. Same text as Locate.kt.
let MANUAL: [(String, String, String)] = [
    ("Look where it can see you", "Facing the bed, the shower, the sofa or a desk. Start with what points at those.", "Think about where someone would want to watch."),
    ("Check shelves and decor", "Books, frames, plants, and soft toys. Look closely at items with many parts.", "Some lenses are as small as a screw head."),
    ("Check things that are always plugged in", "Phone chargers, USB plugs, clocks, speakers, TV boxes, air purifiers.", "A charger with no phone on it is worth a second look."),
    ("Check smoke detectors and vents", "Ceiling detectors, air vents, sprinklers: anything on the ceiling that faces down.", "Use a chair only if it's safe."),
    ("Check the bathroom", "Towel hooks, shelves, mirrors, and anything facing the shower or toilet.", "Start with what faces the shower."),
    ("Check TVs and screens", "TV frames, set-top boxes, game consoles, remotes.", "A tiny hole with no reason to be there is a lead."),
    ("Check small gaps and holes", "Picture frames, wall holes, tissue boxes, things that look out of place.", "Compare with rooms you know."),
    ("Look for a lens glint", "Lights off. Hold your phone's flashlight next to your eyes and sweep slowly.", "A lens shines back as a small blue or purple dot."),
    ("Look for small lights", "In the dark, look for tiny red or green lights on things that shouldn't have them.", "Many cameras hide their light: not seeing one proves nothing."),
    ("Feel for warmth", "Cameras run warm. Use Thermal near anything plugged in.", "Small warm spots in odd places can be electronics."),
    ("Check the Wi-Fi list", "Open your phone's Wi-Fi settings and look for names like CAM, IPC, HD or long codes.", "Don't join them. Just note the names."),
]

private let MARGIN: CGFloat = 14   // pt around the room in the sketch

/// Sketch geometry: metres → points.
private struct Geo {
    let w: Float, h: Float, k: CGFloat, ox: CGFloat, oy: CGFloat
    init(_ size: CGSize, _ w: Float, _ h: Float) {
        self.w = w; self.h = h
        k = min((size.width - 2 * MARGIN) / CGFloat(w), (size.height - 2 * MARGIN) / CGFloat(h))
        ox = (size.width - CGFloat(w) * k) / 2
        oy = (size.height - CGFloat(h) * k) / 2
    }
    func px(_ x: Float, _ y: Float) -> CGPoint { CGPoint(x: ox + CGFloat(x) * k, y: oy + CGFloat(y) * k) }
    func m(_ p: CGPoint) -> (Float, Float) { (Float((p.x - ox) / k), Float((p.y - oy) / k)) }
}

private func disc(_ c: CGPoint, _ r: CGFloat) -> Path { Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r)) }
private func seg(_ a: CGPoint, _ b: CGPoint) -> Path { var p = Path(); p.move(to: a); p.addLine(to: b); return p }

struct LocateScreen: View {
    let onBack: () -> Void
    let onPair: () -> Void
    let onCompanion: () -> Void
    let onTool: (String) -> Void               // "heat"
    let onInfo: (Cand) -> Void                 // "What is this?" for the target (DeviceScreen)
    let onLog: () -> Void                      // manual check done: View log
    let onPhoto: (Entry?) -> Void              // "If you find something": Take photo
    let onDone: () -> Void                     // marked or dismissed: back to Sweep (and its toast)
    let motionStart: () -> Void
    let motionStop: () -> Void
    @State private var sheet: String?          // "threat" or "manual"
    @State private var now = nowMs()
    @State private var lastHeard = nowMs()
    @State private var offeredManual = false

    var body: some View {
        let s = AppState.shared, wk = Walk.shared, ls = LocateState.shared
        let loc = s.loc, st = s.status
        let fused = loc?.fused
        let hasTarget = st.map { !$0.mac.isEmpty && $0.mac != "-" } ?? false
        let mac = hasTarget ? st?.mac : nil
        let target: Cand? = mac.map { m in s.cands.first { $0.mac.caseInsensitiveCompare(m) == .orderedSame }
            ?? Cand(mac: m, radio: loc?.wifi != nil ? "W" : "B", rssi: fused ?? -100, weight: 0, age: 0,
                    name: st.flatMap { $0.name.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0.name } ?? "Device") }
        let lostS = Int((now - lastHeard) / 1000)
        let lost = hasTarget && lostS >= 30
        let w = wk.roomW, h = wk.roomH, spots = wk.spots
        let corners = [(Float(0), Float(0)), (w, 0), (0, h), (w, h)].filter { c in spots.contains { hypotf($0.x - c.0, $0.y - c.1) < 1 } }.count
        let leads = s.cands.filter { $0.weight >= EvidenceLog.SUSPECT }.count

        Page(alert: (fused ?? -100) > -55) {
            Header(hasTarget ? "Targeting \(target?.name ?? "a device")" : "Pick a lead on Sweep", "Locate", onBack: onBack) {
                DevicePill(onPair: onPair, onOpen: onCompanion)
            }
            // room map: tap where you are; spots and the shading come from the walk
            GlassCard(pad: 16) {
                HStack(spacing: 4) {
                    Eyebrow(wk.plan == nil ? "Room map" : "Room map · LiDAR", TextHi); Spacer()
                    Ico(.wifi, TextHi, 16); Ico(.bt, TextHi, 16); HGap(2)
                    Text(leads == 1 ? "1 signal nearby" : "\(leads) signals nearby").ts(.bodySmall, TextHi)
                }
                VGap(12)
                RoomMap(mac: mac)
            }
            // the signal, as the frame's bar: Far … Right here
            GlassCard(fill: Dark, pad: 18) {
                // the header's "Targeting …" eyebrow cuts a long name; the full name is here
                if let t = target { Text(displayName(t.name)).tf(19, .medium).foregroundStyle(TextHi).lineLimit(2); VGap(6) }
                Text(!hasTarget ? "No target yet"
                     : lost ? "Signal lost · \(target?.radio == "W" ? "Wi-Fi" : "Bluetooth") signal lost for \(lostS)s"
                     : fused == nil ? "Listening…"
                     : "\(distanceWord(fused!)) · \(loc?.wifi != nil ? "Wi-Fi" : "Bluetooth") signal \(fused!) dBm").tf(18).foregroundStyle(TextMid)
                VGap(14)
                SignalSegments(pct: lost || fused == nil ? 0 : Double(rssiPct(fused!)))
                VGap(10)
                HStack { Text("Far").ts(.bodySmall); Spacer(); Text("Right here").ts(.bodySmall) }
                if let t = target {
                    Text("What is this?").tf(15, .semibold).foregroundStyle(AccentText).padding(.top, 10).tappable { onInfo(t) }
                }
            }

            if ls.manual >= 0 && ls.found {
                FoundSomethingCard(onPhoto: { onPhoto(target.flatMap { EvidenceLog.shared.latestFor($0.mac) }) },
                                   onThreat: { sheet = "threat" }, onBack: { ls.found = false })
            } else if ls.manual >= 0 {
                ManualCheckCard(i: ls.manual, onFlag: { ls.found = true }, onNext: {
                    ls.manual += 1
                    if ls.manual == MANUAL.count { EvidenceLog.shared.addFinding(kind: "check", name: "Manual check · nothing found", photo: nil, room: s.room) }
                }, onLog: onLog)
            } else {
                guideCard(mac: mac, hasTarget: hasTarget, corners: corners)
            }
            Tools(onThermal: { onTool("heat") }, heat: s.det?.heat ?? 0)
        }
        .d3Sheet(isPresented: Binding(get: { sheet == "threat" }, set: { if !$0 { sheet = nil } })) {
            SheetTitle("Mark it as a threat?")
            SheetBody("Iris saves it to your Log with the time, place, and signal data, so you can use it as evidence.")
            Text("Don't touch or unplug it. It may have fingerprints on it.").tf(16).foregroundStyle(Warn)
            HStack(spacing: 12) {
                ActionButton("Dismiss signal", { sheet = nil; if let t = target { SweepRun.shared.dismiss(t) }; onDone() }, .ghost)
                ActionButton("Mark as threat", { sheet = nil; if let t = target { SweepRun.shared.markThreat(t, rssi: fused ?? t.rssi) }; onDone() }, .accent, icon: .alert)
            }
        }
        .d3Sheet(isPresented: Binding(get: { sheet == "manual" }, set: { if !$0 { sheet = nil } })) {
            SheetTitle("Try a manual check.")
            SheetBody("Some cameras only record and send no signal. A 10-minute check by hand covers what scans can miss.")
            HStack(spacing: 12) {
                ActionButton("Not now", { sheet = nil }, .ghost)
                ActionButton("Start check", { sheet = nil; ls.manual = 0; ls.found = false }, .light, icon: .shield)
            }
        }
        // signal lost for 30 s: offer the manual check once (02.5-locate-manual-check-start)
        .onChange(of: lost) { _, l in if l && !offeredManual && ls.manual < 0 { offeredManual = true; sheet = "manual" } }
        // close enough: the guide moves on to "Have you found it?"
        .onChange(of: fused) { _, f in if let f, f > -55, ls.step == 2 { ls.step = 3 } }
        .onChange(of: corners) { _, n in if n >= 4 && ls.step == 1 { ls.step = 2 } }
        // sensors (and the LiDAR camera) only while Locate is open
        .onAppear { motionStart(); ARTracker.shared.resume() }
        .onDisappear { motionStop(); ARTracker.shared.pause() }
        .task {
            while !Task.isCancelled {
                let t = nowMs()
                now = t
                if AppState.shared.loc?.fused != nil { lastHeard = t }
                wk.tick(t)
                try? await Task.sleep(nanoseconds: 100_000_000)
            }
        }
    }

    /// The Sweep guide (02.5-locate): four steps, the last one "Have you found it?".
    @ViewBuilder private func guideCard(mac: String?, hasTarget: Bool, corners: Int) -> some View {
        let wk = Walk.shared, ls = LocateState.shared, ar = ARTracker.shared
        let step = ls.step, you = wk.you, rotation = wk.hasRotation
        GlassCard(fill: Dark, pad: 18) {
            CardHead("Sweep guide", "Step \(step + 1) of 4")
            VGap(12); StepDashes(total: 4, done: step + 1); VGap(18)
            switch step {
            case 0:
                if wk.plan != nil {
                    // LiDAR walk: ARKit already knows where you are and which way you face
                    StepRow(n: "1", title: "Start in the middle of the room",
                            detail: ar.tracking == "good" ? "Your dot moves with you. Hold the companion with the phone, camera facing out."
                            : "Point the phone around the room so it can find itself.")
                    VGap(16)
                    ActionButton("Start the walk", { wk.start(); ls.step = 1 }, icon: .arrow, enabled: ar.tracking == "good")
                } else {
                    StepRow(n: "1", title: "Start in the middle of the room",
                            detail: you == nil ? "Face the far wall: it's the top of the map. Not in the middle? Tap where you are."
                            : rotation ? "Turns and steps are tracked from here." : "No rotation sensor: tap each spot you stand on.")
                    VGap(16)
                    ActionButton(rotation ? "Start the walk" : "Tap-only walk", { wk.start(); ls.step = 1 }, icon: .arrow)
                }
            case 1, 2:
                let g = mac.map { wk.guide(wk.spots, $0) }
                if step == 1 {
                    StepRow(n: "2", title: "Stand in each corner of the room",
                            detail: "Hold your phone at chest height and turn slowly in place. \(corners) of 4 corners mapped.")
                } else {
                    StepRow(n: "3", title: g?.head.capitalizingFirst() ?? "Follow the signal", detail: g?.body ?? "Walk toward where the bar fills up.",
                            titleColor: g?.close == true ? AccentText : TextHi)
                }
                // live direction near the spot the arrow belongs to (same rule as before)
                if step == 2, let g, let b = g.bearing, let hd = wk.heading, let at = g.at, let y = you, !g.close,
                   hypotf(y.x - at.x, y.y - at.y) < GUIDE_STEP_M + 0.5 {
                    let d = norm180(b - hd)
                    Text(abs(d) < AHEAD_DEG ? "Straight ahead" : d < 0 ? "Turn left \(Int(-d))°" : "Turn right \(Int(d))°")
                        .ts(.titleLarge, AccentText).padding(.leading, 46).padding(.top, 8)
                }
                VGap(16)
                if let c = wk.capture {
                    Text(rotation ? "\(Int(c.turned))° of 360° · \(c.tooFast ? "slower" : "\(c.readings) readings")" : "\(c.readings) readings")
                        .tf(15).foregroundStyle(c.tooFast ? AccentText : TextMid)
                    VGap(10)
                    ActionButton("Stop here", { wk.finish(nowMs()) }, .ghost)
                } else {
                    HStack(spacing: 12) {
                        ActionButton("Measure here", { if let m = mac { wk.beginCapture(m, nowMs()) } }, .light, icon: .locate, enabled: mac != nil && you != nil)
                        ActionButton("Next", { ls.step = step + 1 }, .ghost).frame(width: 118)
                    }
                }
            default:
                StepRow(n: "4", title: "Have you found it?")
                VGap(16)
                HStack(spacing: 12) {
                    ActionButton("Can't find it", { sheet = "manual" }, .ghost)
                    ActionButton("Found it", { sheet = "threat" }, .light, icon: .check, enabled: hasTarget)
                }
            }
        }
    }
}

/// The room sketch inside Locate's ROOM MAP card (was its own card and guide in look v2): the walk's
/// spots and shading for `mac`, "you" with your facing cone; tap where you are. Under it, the room's
/// size and the step length (rough is fine: the map is relative), or the LiDAR scan's controls on
/// Pro iPhones (iOS only: RoomScan.swift). Dark style of the 02.5-locate frame, as MapScreen.kt.
struct RoomMap: View {
    let mac: String?
    @State private var scanning = false        // LiDAR room scan (RoomScan.swift) on screen

    var body: some View {
        let wk = Walk.shared, s = AppState.shared, ar = ARTracker.shared
        let w = wk.roomW, h = wk.roomH, step = wk.stepLen, spots = wk.spots, plan = wk.plan
        let sel = s.cands.first { mac != nil && $0.mac.caseInsensitiveCompare(mac!) == .orderedSame }
        let verdict = mac.map { wk.analyse(spots, $0, sel?.radio ?? "W") }
        VStack(alignment: .leading, spacing: 10) {
            // Pro iPhones: scan the room instead of sketching it (prototype)
            if ARTracker.supported && wk.capture == nil {
                HStack(spacing: 8) {
                    Chip(plan == nil ? "Scan the room" : "Scan again", false, { scanning = true }, icon: .scan)
                    if plan != nil { Chip("Use the sketch", false, { ar.drop() }) }
                    Spacer()
                }
            }
            GeometryReader { g in
                Canvas { ctx, size in
                    let geo = Geo(size, w, h)
                    drawMap(&ctx, geo, spots, verdict, mac, wk.yaw0, plan)
                    // you: facing cone, error circle, dot (the frame's white dot with a dark centre)
                    if let p = wk.you {
                        let ctr = geo.px(p.x, p.y)
                        if let hd = wk.heading {
                            let a = Double(hd) * .pi / 180
                            let dir = CGPoint(x: sin(a), y: -cos(a)), side = CGPoint(x: -dir.y, y: dir.x)
                            let tip = CGPoint(x: ctr.x + dir.x * 1.4 * geo.k, y: ctr.y + dir.y * 1.4 * geo.k)
                            var cone = Path(); cone.move(to: ctr)
                            cone.addLine(to: CGPoint(x: tip.x + side.x * 0.6 * geo.k, y: tip.y + side.y * 0.6 * geo.k))
                            cone.addLine(to: CGPoint(x: tip.x - side.x * 0.6 * geo.k, y: tip.y - side.y * 0.6 * geo.k))
                            cone.closeSubpath()
                            ctx.fill(cone, with: .color(.white.opacity(0.22)))
                        }
                        ctx.stroke(disc(ctr, CGFloat(p.err) * geo.k), with: .color(.white.opacity(0.5)), style: StrokeStyle(lineWidth: 1, dash: [3, 2.5]))
                        ctx.fill(disc(ctr, 13), with: .color(.white.opacity(0.25)))
                        ctx.fill(disc(ctr, 7.5), with: .color(wk.capture != nil ? Accent : .white))
                        ctx.fill(disc(ctr, 4.5), with: .color(CocoBlack))
                    }
                    for sp in spots {
                        let p = geo.px(sp.x, sp.y)
                        ctx.draw(Text("\(sp.n)").font(.system(size: 11, weight: .medium)).foregroundColor(TextMid),
                                 at: CGPoint(x: p.x - 13, y: p.y - 16), anchor: .topLeading)
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture(coordinateSpace: .local) { pt in
                    let (x, y) = Geo(g.size, w, h).m(pt)
                    if x >= -0.2 && x <= w + 0.2 && y >= -0.2 && y <= h + 0.2 { wk.tapAt(x, y) }
                }
            }
            .aspectRatio(CGFloat((w + 0.6) / (h + 0.6)), contentMode: .fit)
            .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(Color.white.opacity(0.12), lineWidth: 1))
            if plan != nil {
                Text(ar.tracking == "good" ? "Tracking with LiDAR: the dot is where the phone is."
                     : ar.tracking == "off" ? "Tracking starts when Locate is open."
                     : "Tracking lost: point the phone at the walls for a moment.")
                    .ts(.bodySmall, ar.tracking == "good" ? TextMid : AccentText)
            } else {
                HStack(spacing: 8) {
                    Stepper2(label: "\(f1(w)) m wide", minus: { wk.roomW = max(2, w - 0.5) }, plus: { wk.roomW = min(15, w + 0.5) })
                    Stepper2(label: "\(f1(h)) m deep", minus: { wk.roomH = max(2, h - 0.5) }, plus: { wk.roomH = min(15, h + 0.5) })
                    Stepper2(label: "\(String(format: "%.2f", step)) m step", minus: { wk.stepLen = max(0.4, step - 0.05) },
                             plus: { wk.stepLen = min(1.0, step + 0.05) })
                }
            }
        }
        .fullScreenCover(isPresented: $scanning) {
            RoomScanView(onDone: { plan, f in ARTracker.shared.begin(plan, f); scanning = false },
                         onCancel: { scanning = false; ARTracker.shared.resume() })
        }
    }
}

/// Ten segments: three sage, three amber, four pink as they light up; dark when not reached.
struct SignalSegments: View {
    let pct: Double
    var body: some View {
        let lit = min(10, max(0, Int(pct * 10)))
        HStack(spacing: 6) {
            ForEach(0..<10, id: \.self) { i in
                Capsule().fill(i >= lit ? Color.white.opacity(0.10) : i < 3 ? SilverFern : i < 6 ? Warn : Accent).frame(height: 10)
            }
        }
    }
}

private struct ManualCheckCard: View {
    let i: Int; let onFlag: () -> Void; let onNext: () -> Void; let onLog: () -> Void
    var body: some View {
        GlassCard(fill: Dark, pad: 18) {
            CardHead("Manual check", i >= MANUAL.count ? "Done" : "Step \(i + 1) of \(MANUAL.count)")
            VGap(12); StepDashes(total: MANUAL.count, done: min(i + 1, MANUAL.count)); VGap(18)
            if i >= MANUAL.count {
                HStack(alignment: .top, spacing: 14) {
                    Ico(.check, CocoBlack, 16).frame(width: 32, height: 32).background(LightPill, in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Nothing suspicious found").tf(19, .medium).foregroundStyle(TextHi)
                        Text("You finished all \(MANUAL.count) checks. Your results are saved to the Log.").ts(.body, TextMid)
                    }
                }
                VGap(16)
                HStack { Italic("Re-check if the room changes."); Spacer(); SmallPill("View log", .arrow, onLog) }
            } else {
                let (title, body, hint) = MANUAL[i]
                StepRow(n: "\(i + 1)", title: title, detail: body, disc: Solid).tappable(onNext)
                VGap(16)
                HStack(spacing: 10) {
                    Italic(hint)
                    Spacer(minLength: 0)
                    Ico(.flag, TextHi, 18).frame(width: 40, height: 40).background(Color.white.opacity(0.12), in: Circle()).tappable(onFlag)
                }
                VGap(12)
                ActionButton(i + 1 == MANUAL.count ? "Finish" : "Next", onNext, .ghost)
            }
        }
    }
}

/// "If you find something" (02.6-manual-check-step-2): don't touch it, take photos, then mark it.
private struct FoundSomethingCard: View {
    let onPhoto: () -> Void; let onThreat: () -> Void; let onBack: () -> Void
    @State private var part = 0
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            CardHead("If you find something", "\(part + 1) of 2")
            VGap(12); StepDashes(total: 2, done: part + 1, color: Accent); VGap(18)
            if part == 0 {
                HStack(alignment: .top, spacing: 14) {
                    Ico(.camera, TextHi, 16).frame(width: 32, height: 32).background(Accent, in: Circle())
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Don't touch or unplug it").tf(19, .medium).foregroundStyle(TextHi)
                        Text("Take photos first. Then cover it with a towel, or move out of its view.").ts(.body, TextMid)
                    }
                }
                VGap(16)
                HStack { Italic("Fingerprints may be on it."); Spacer(); SmallPill("Take photo", .camera, onPhoto) }
                VGap(12)
                HStack(spacing: 12) {
                    ActionButton("Back", onBack, .ghost)
                    ActionButton("Next", { part = 1 }, .light)
                }
            } else {
                StepRow(n: "2", title: "Save it as evidence", detail: "Iris logs it with the time, room and signal. Then leave, and get help if you feel unsafe.")
                VGap(16)
                HStack(spacing: 12) {
                    ActionButton("Back", { part = 0 }, .ghost)
                    ActionButton("Mark as threat", onThreat, .accent, icon: .alert)
                }
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Dark, in: CardShape)
        .overlay(CardShape.stroke(Accent, lineWidth: 1.5))
    }
}

private struct Stepper2: View {
    let label: String; let minus: () -> Void; let plus: () -> Void
    var body: some View {
        HStack(spacing: 0) {
            // 24 pt buttons (were 28): inside Locate's ROOM MAP card three steppers share less width (Draft 3)
            Text("–").fontWeight(.bold).foregroundStyle(TextHi).frame(width: 24, height: 24).background(Tile, in: Circle()).tappable(minus)
            Text(label).ts(.label, TextHi).lineLimit(1).minimumScaleFactor(0.75).frame(maxWidth: .infinity)
            Text("+").fontWeight(.bold).foregroundStyle(TextHi).frame(width: 24, height: 24).background(Tile, in: Circle()).tappable(plus)
        }
        .padding(3)
        .background(Card, in: Capsule())
    }
}

/// Grid, room outline with corner marks, shading, spots, bearing arrows (the design's ROOM MAP card;
/// white on the dark card since Draft 3, 2026-12-01, as MapScreen.kt).
private func drawMap(_ ctx: inout GraphicsContext, _ g: Geo, _ spots: [WalkSpot], _ v: Verdict?, _ mac: String?, _ yaw0: Float, _ plan: FloorPlan?) {
    // faint grid every half metre
    var gx: Float = 0
    while gx <= g.w + 0.01 { ctx.stroke(seg(g.px(gx, 0), g.px(gx, g.h)), with: .color(.white.opacity(0.10)), lineWidth: 0.5); gx += 0.5 }
    var gy: Float = 0
    while gy <= g.h + 0.01 { ctx.stroke(seg(g.px(0, gy), g.px(g.w, gy)), with: .color(.white.opacity(0.10)), lineWidth: 0.5); gy += 0.5 }
    // shading: inverse-distance weighting of the spot readings, only near measured spots
    if let v, !v.points.isEmpty, let vmax = v.max {
        let cell: Float = 0.15
        var cx = cell / 2
        while cx < g.w {
            var cy = cell / 2
            while cy < g.h {
                var num = 0.0, den = 0.0, near = false
                for (s, sv) in v.points {
                    let d = hypotf(cx - s.x, cy - s.y)
                    if d < REACH_M { near = true }
                    let wt = 1.0 / pow(Double(max(d, 0.1)), 2)
                    num += wt * Double(sv.v); den += wt
                }
                if near {
                    let rel = Float(num / den - Double(vmax))
                    let a = Double(max(0, 1 + rel / 12))
                    let col: Color = v.rough || (v.spread ?? 0) < SAME_DB ? Color.white.opacity(0.05)
                        : v.hot ? Accent.opacity(0.06 + 0.6 * a * a)
                        : Color.white.opacity(0.03 + 0.2 * a)          // "maybe not in this room": no alarm colour
                    let o = g.px(cx - cell / 2, cy - cell / 2)
                    ctx.fill(Path(CGRect(x: o.x, y: o.y, width: CGFloat(cell) * g.k + 0.5, height: CGFloat(cell) * g.k + 0.5)), with: .color(col))
                }
                cy += cell
            }
            cx += cell
        }
    }
    if let plan {
        drawPlan(&ctx, g, plan)
    } else {
    let o = g.px(0, 0)
    ctx.stroke(Path(CGRect(x: o.x, y: o.y, width: CGFloat(g.w) * g.k, height: CGFloat(g.h) * g.k)), with: .color(.white.opacity(0.9)), lineWidth: 1.6)
    // corner marks (Draft 3 frame): a white disc with a dark tick once a spot was measured within
    // 1 m of that corner, else an open white ring
    for (cxm, cym) in [(Float(0), Float(0)), (g.w, 0), (0, g.h), (g.w, g.h)] {
        let done = spots.contains { hypotf($0.x - cxm, $0.y - cym) < 1 }
        let p = g.px(cxm, cym)
        if done {
            ctx.fill(disc(p, 9), with: .color(.white))
            var tick = Path()
            tick.move(to: CGPoint(x: p.x - 3.8, y: p.y)); tick.addLine(to: CGPoint(x: p.x - 1, y: p.y + 2.8)); tick.addLine(to: CGPoint(x: p.x + 4, y: p.y - 2.8))
            ctx.stroke(tick, with: .color(CocoBlack), style: StrokeStyle(lineWidth: 1.6, lineCap: .round, lineJoin: .round))
        } else {
            ctx.stroke(disc(p, 8), with: .color(.white), lineWidth: 1.6)
        }
    }
    }
    for s in spots {
        let ctr = g.px(s.x, s.y)
        let sv = mac.flatMap { s.value($0) }
        let isBest = v?.best?.n == s.n
        if isBest { ctx.stroke(disc(ctr, 10), with: .color(v?.hot == true ? Accent : .white), lineWidth: 1.4) }
        if let sv {
            if sv.fine { ctx.fill(disc(ctr, 4.5), with: .color(isBest && v?.hot == true ? Accent : .white)) }
            else { ctx.stroke(disc(ctr, 4.5), with: .color(.white), lineWidth: 1.2) }     // hollow: coarse DEV value
        } else {
            ctx.stroke(disc(ctr, 4.5), with: .color(TextLo), style: StrokeStyle(lineWidth: 1, dash: [1.6, 1.6]))
        }
        // bearing arrow: which way the strongest reading came from (fine readings only)
        if let mac, s.target.caseInsensitiveCompare(mac) == .orderedSame, let b = s.bearing(yaw0) {
            let a = Double(b) * .pi / 180
            let dir = CGPoint(x: sin(a), y: -cos(a)), back = CGPoint(x: -dir.y, y: dir.x)
            let tip = CGPoint(x: ctr.x + dir.x * 0.7 * g.k, y: ctr.y + dir.y * 0.7 * g.k)
            ctx.stroke(seg(CGPoint(x: ctr.x + dir.x * 6, y: ctr.y + dir.y * 6), tip), with: .color(Accent), lineWidth: 1.6)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 + back.x * 3, y: tip.y - dir.y * 5 + back.y * 3)), with: .color(Accent), lineWidth: 1.6)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 - back.x * 3, y: tip.y - dir.y * 5 - back.y * 3)), with: .color(Accent), lineWidth: 1.6)
        }
    }
}

/// The scanned room, as in the design's ROOM MAP card (dark style since Draft 3, 2026-12-01): furniture as soft outlines with a small
/// name, windows as a double line, doors as a gap with a dashed swing, walls on top.
private func drawPlan(_ ctx: inout GraphicsContext, _ g: Geo, _ plan: FloorPlan) {
    for o in plan.objects where o.corners.count == 4 {
        var p = Path()
        p.move(to: g.px(o.corners[0].0, o.corners[0].1))
        for c in o.corners.dropFirst() { p.addLine(to: g.px(c.0, c.1)) }
        p.closeSubpath()
        ctx.fill(p, with: .color(.white.opacity(0.05)))
        ctx.stroke(p, with: .color(.white.opacity(0.45)), style: StrokeStyle(lineWidth: 1, lineJoin: .round))
        ctx.draw(Text(o.label).font(.system(size: 9, weight: .medium)).foregroundColor(TextMid), at: g.px(o.cx, o.cy))
    }
    for wl in plan.walls { ctx.stroke(seg(g.px(wl.x1, wl.y1), g.px(wl.x2, wl.y2)), with: .color(.white.opacity(0.9)), style: StrokeStyle(lineWidth: 2, lineCap: .round)) }
    for wn in plan.windows {
        // a window: light gap in the wall with a thin double line
        let a = g.px(wn.x1, wn.y1), b = g.px(wn.x2, wn.y2)
        ctx.stroke(seg(a, b), with: .color(SheetBg), lineWidth: 3)
        ctx.stroke(seg(a, b), with: .color(.white.opacity(0.6)), lineWidth: 0.6)
    }
    for d in plan.doors {
        let a = g.px(d.x1, d.y1), b = g.px(d.x2, d.y2)
        ctx.stroke(seg(a, b), with: .color(SheetBg), lineWidth: 3.5)            // the opening
        let r = hypot(b.x - a.x, b.y - a.y), start = atan2(b.y - a.y, b.x - a.x)
        var swing = Path()
        swing.move(to: b)
        for i in 0...12 {
            let t = start + CGFloat(i) / 12 * (.pi / 2)                       // quarter swing into the room side
            swing.addLine(to: CGPoint(x: a.x + r * cos(t), y: a.y + r * sin(t)))
        }
        ctx.stroke(swing, with: .color(.white.opacity(0.4)), style: StrokeStyle(lineWidth: 0.8, dash: [2, 2]))
    }
}
