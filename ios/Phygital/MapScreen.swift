import SwiftUI

// Locate, look v2 (Figma slide 2026-11-22): the room map (docs/MAP.md, Aaron) on top,
// the walk guide in the design's guide card, and the v1 hot/cold dial kept below them
// (the design drops it; it's what finds the last metre). Port of app/…/MapScreen.kt +
// the Locate screen of Screens.kt. Logic in Walk.swift, phone sensors in Motion.swift;
// nothing here changes what counts as a suspect.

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
    let onTarget: (String) -> Void
    let onSave: () -> Void
    let onSound: (Bool) -> Void
    let onAuto: () -> Void
    let onLog: () -> Void                      // "Open Log" after Found it
    let onInfo: (Cand) -> Void                 // "What is this?" for the target
    let motionStart: () -> Void
    let motionStop: () -> Void
    @State private var scanning = false        // LiDAR room scan (RoomScan.swift) on screen

    var body: some View {
        let wk = Walk.shared, s = AppState.shared
        let w = wk.roomW, h = wk.roomH, step = wk.stepLen
        let spots = wk.spots, you = wk.you, heading = wk.heading, c = wk.capture, rotation = wk.hasRotation
        // leads shown like Sweep: below weight 30 only in debug
        let cands = s.debug ? s.cands : s.cands.filter { $0.weight >= EvidenceLog.SUSPECT }
        let target = s.status.flatMap { $0.mac.isEmpty || $0.mac == "-" ? nil : $0.mac }
        let sel = cands.first { target != nil && $0.mac.caseInsensitiveCompare(target!) == .orderedSame }
        let verdict = target.map { wk.analyse(spots, $0, sel?.radio ?? "W") }
        let guide = target.map { wk.guide(spots, $0) }
        let name = s.status.flatMap { $0.name.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0.name }
        let signals = s.cands.filter { $0.weight >= EvidenceLog.SUSPECT }.count
        let plan = wk.plan, ar = ARTracker.shared

        Backdrop(alert: verdict?.hot == true) {
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 14) {
                        Header(name.map { "Targeting \($0)" } ?? (target == nil ? "Pick a lead to follow" : "Targeting a device"), "Locate",
                               onBack: onBack) { CompanionPill(onPair: onPair, onOpen: onCompanion) }

                        // ring first, like the board's Locate page (2026-11-30); the lead picker and the
                        // room map follow below for the walk
                        FindCard(onSound: onSound, onAuto: onAuto, onTarget: onTarget, onLog: onLog, onInfo: onInfo).id("find")

                        // which lead to map: choosing one makes it the locator target (fine readings)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                if cands.isEmpty { Text("No leads yet.").ts(.bodySmall, HeadInkSoft) }
                                ForEach(cands, id: \.self) { cd in
                                    Chip(cd.name, target.map { cd.mac.caseInsensitiveCompare($0) == .orderedSame } ?? false,
                                         { onTarget(cd.mac) }, icon: cd.radio == "W" ? .wifi : .bt, enabled: c == nil)
                                }
                            }
                        }

                        GlassCard(fill: Color.white.opacity(0.16), pad: 16) {
                            HStack(spacing: 6) {
                                Eyebrow(plan == nil ? "Room map" : "Room map · LiDAR", TextHi); Spacer()
                                Ico(.wifi, TextHi, 16); Ico(.bt, TextHi, 16)
                                Text(signals == 1 ? "1 signal nearby" : "\(signals) signals nearby").ts(.bodySmall, TextHi)
                            }
                            // Pro iPhones: scan the room instead of sketching it (prototype)
                            if ARTracker.supported && c == nil {
                                VGap(10)
                                HStack(spacing: 8) {
                                    Chip(plan == nil ? "Scan the room" : "Scan again", false, { scanning = true }, icon: .scan)
                                    if plan != nil { Chip("Use the sketch", false, { ar.drop() }) }
                                    Spacer()
                                }
                            }
                            VGap(12)
                            GeometryReader { g in
                                Canvas { ctx, size in
                                    let geo = Geo(size, w, h)
                                    drawMap(&ctx, geo, spots, verdict, target, wk.yaw0, plan)
                                    // you: facing cone, error circle, dot (the design's dark dot with a sage halo)
                                    if let p = you {
                                        let ctr = geo.px(p.x, p.y)
                                        if let hd = heading {
                                            let a = Double(hd) * .pi / 180
                                            let dir = CGPoint(x: sin(a), y: -cos(a)), side = CGPoint(x: -dir.y, y: dir.x)
                                            let tip = CGPoint(x: ctr.x + dir.x * 1.4 * geo.k, y: ctr.y + dir.y * 1.4 * geo.k)
                                            var cone = Path(); cone.move(to: ctr)
                                            cone.addLine(to: CGPoint(x: tip.x + side.x * 0.6 * geo.k, y: tip.y + side.y * 0.6 * geo.k))
                                            cone.addLine(to: CGPoint(x: tip.x - side.x * 0.6 * geo.k, y: tip.y - side.y * 0.6 * geo.k))
                                            cone.closeSubpath()
                                            ctx.fill(cone, with: .color(CocoBlack.opacity(0.16)))
                                        }
                                        ctx.stroke(disc(ctr, CGFloat(p.err) * geo.k), with: .color(CocoBlack.opacity(0.35)), style: StrokeStyle(lineWidth: 1, dash: [3, 2.5]))
                                        ctx.fill(disc(ctr, 12), with: .color(SilverFern.opacity(0.75)))
                                        ctx.fill(disc(ctr, 8), with: .color(c != nil ? Accent : CocoBlack))
                                        ctx.stroke(disc(ctr, 6), with: .color(.white), lineWidth: 2)
                                    }
                                    for sp in spots {
                                        let p = geo.px(sp.x, sp.y)
                                        ctx.draw(Text("\(sp.n)").font(.system(size: 11, weight: .medium)).foregroundColor(CocoBlack.opacity(0.7)),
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
                            .background(Color.white.opacity(0.6), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                            VGap(10)
                            HStack(spacing: 6) {
                                Dot(CocoBlack, 7); Text("you").ts(.label, TextHi)
                                HGap(6); Dot(Accent, 7); Text("stronger").ts(.label, TextHi)
                                Spacer()
                                Text("\(spots.count) spot\(spots.count == 1 ? "" : "s") measured").ts(.label, TextHi)
                            }
                        }

                        // what to do now, in the design's guide card
                        GlassCard(pad: 18) {
                            HStack { Eyebrow("Walk guide", TextHi); Spacer(); if wk.started { Text("\(spots.count) measured").ts(.bodySmall) } }
                            VGap(12)
                            if let c {
                                let pct = rotation ? min(1, max(0, c.turned / TURN_DEG)) : 0
                                StepLine(n: spots.count + 1, title: rotation ? "Turn slowly, all the way round" : "Turn slowly once, about 8 s",
                                         detail: rotation ? "\(Int(c.turned))° of 360° · \(c.tooFast ? "slower" : "\(c.readings) readings")" : "\(c.readings) readings",
                                         bodyColor: c.tooFast ? AccentText : TextMid)
                                if rotation { VGap(12); Progress(pct: CGFloat(pct), color: c.tooFast ? Accent : TextHi) }
                                VGap(14)
                                HStack(spacing: 10) {
                                    PillButton("Stop here", { wk.finish(nowMs()) }, wide: true, style: .light)
                                    PillButton("Cancel", { wk.cancel() }, wide: true, style: .ghost)
                                }
                            } else if !wk.started && plan != nil {
                                // LiDAR walk: ARKit already knows where you are and which way you face
                                StepLine(n: 1, title: "Stand near the middle of the room",
                                         detail: ar.tracking == "good" ? "Your dot moves with you. Hold the companion with the phone, camera facing out."
                                         : "Point the phone around the room so it can find itself.", bodyColor: ar.tracking == "good" ? TextMid : AccentText)
                                VGap(14)
                                PillButton("Start the walk", { wk.start() }, wide: true, style: .light, trailing: .arrow, enabled: ar.tracking == "good")
                            } else if !wk.started {
                                // guided walk (Walk.guide, 2026-11-20): start in the middle; no tap needed
                                StepLine(n: 1, title: "Stand in the middle, face the far wall",
                                         detail: you == nil ? "The far wall is the top of the map. Not in the middle? Tap where you are."
                                         : rotation ? "Turns and steps are tracked from here." : "No rotation sensor: tap each spot.")
                                VGap(14)
                                PillButton(rotation ? "Start the walk" : "Tap-only walk", { wk.start() }, wide: true, style: .light, trailing: .arrow)
                            } else {
                                StepLine(n: spots.count + 1, title: guide?.head ?? "Pick a lead above",
                                         detail: guide?.body ?? "Choosing one makes Iris follow it.", accent: guide?.close == true)
                                // live direction: the arrow's bearing against where the phone faces now (same frame, both from yaw0),
                                // shown only near the spot the arrow belongs to, since it was measured there
                                if let g = guide, let at = g.at, let b = g.bearing, let hd = heading, let y = you, !g.close,
                                   hypotf(y.x - at.x, y.y - at.y) < GUIDE_STEP_M + 0.5 {
                                    let d = norm180(b - hd)
                                    VGap(8)
                                    Text(abs(d) < AHEAD_DEG ? "Straight ahead" : d < 0 ? "Turn left \(Int(-d))°" : "Turn right \(Int(d))°")
                                        .ts(.titleLarge, AccentText).padding(.leading, 40)
                                }
                                VGap(14)
                                if guide?.close == true {
                                    PillButton("Find", { withAnimation { proxy.scrollTo("find", anchor: .top) } }, wide: true, style: .accent, icon: .locate)
                                    VGap(8)
                                }
                                PillButton("Measure here", { if let t = target { wk.beginCapture(t, nowMs()) } }, wide: true, style: .light,
                                           icon: .locate, enabled: target != nil && you != nil)
                                VGap(8)
                                HStack(spacing: 10) {
                                    PillButton("Undo", { wk.undo() }, wide: true, style: .ghost, enabled: !spots.isEmpty)
                                    PillButton("Clear", { wk.clear() }, wide: true, style: .ghost)
                                }
                            }
                        }

                        // the answer, for the selected lead
                        if let v = verdict, let t = target, wk.started {
                            GlassCard(pad: 18) {
                                Text(v.head.capitalizingFirst()).ts(.titleLarge, v.hot ? AccentText : TextHi)
                                VGap(6)
                                Text(v.body).ts(.body, TextMid)
                                VGap(12)
                                HStack {
                                    let fine = spots.filter { $0.value(t)?.fine == true }.count
                                    Text("\(spots.count) spots" + (v.spread.map { " · spread \($0) dB" } ?? "") + " · \(fine) fine").ts(.label)
                                    Spacer()
                                    if v.best != nil { PillButton("Find", { withAnimation { proxy.scrollTo("find", anchor: .top) } }, style: .accent, icon: .locate) }
                                }
                                VGap(6)
                                Text("A lead, not a verdict.").ts(.label)
                            }
                        }

                        if plan != nil {
                            Text(ar.tracking == "good" ? "Tracking with LiDAR: the dot is where the phone is."
                                 : ar.tracking == "off" ? "Tracking starts when Locate is open."
                                 : "Tracking lost: point the phone at the walls for a moment.")
                                .ts(.bodySmall, ar.tracking == "good" ? TextMid : AccentText).padding(.leading, 8)
                        }
                        // room size and step length: rough is fine, the map is relative (not needed with a scan)
                        if plan == nil { HStack(spacing: 8) {
                            Stepper2(label: "\(f1(w)) m wide", minus: { wk.roomW = max(2, w - 0.5) }, plus: { wk.roomW = min(15, w + 0.5) })
                            Stepper2(label: "\(f1(h)) m deep", minus: { wk.roomH = max(2, h - 0.5) }, plus: { wk.roomH = min(15, h + 0.5) })
                            Stepper2(label: "\(String(format: "%.2f", step)) m step", minus: { wk.stepLen = max(0.4, step - 0.05) },
                                     plus: { wk.stepLen = min(1.0, step + 0.05) })
                        } }
                        if !spots.isEmpty {
                            HStack(spacing: 10) {
                                PillButton("Save walk", onSave, style: .ghost, icon: .download)
                                Text("Stays on the phone (Files › Iris).").ts(.label, TextMid)
                            }
                        }
                    }
                    .padding(.horizontal, 16).padding(.top, 14).padding(.bottom, 20)
                }
            }
        }
        // sensors only while this screen is open
        .onAppear { motionStart(); ARTracker.shared.resume() }
        .onDisappear { motionStop(); ARTracker.shared.pause() }     // camera off when Locate closes
        .fullScreenCover(isPresented: $scanning) {
            RoomScanView(onDone: { plan, f in ARTracker.shared.begin(plan, f); scanning = false },
                         onCancel: { scanning = false; ARTracker.shared.resume() })
        }
        .task {
            while !Task.isCancelled {
                wk.tick(nowMs())
                try? await Task.sleep(nanoseconds: 100_000_000)
            }
        }
    }
}

/// Numbered step, as in the design's guide card: pink number, title, body.
private struct StepLine: View {
    let n: Int; let title: String; let detail: String; var bodyColor: Color = TextMid; var accent = false
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Text("\(n)").font(.system(size: 15, weight: .semibold)).foregroundStyle(TextHi)
                .frame(width: 28, height: 28).background(Accent, in: Circle())
            VStack(alignment: .leading, spacing: 4) {
                Text(title).ts(.titleMedium, accent ? AccentText : TextHi)
                Text(detail).ts(.body, bodyColor)
            }
        }
    }
}

private struct Progress: View {
    let pct: CGFloat; let color: Color
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.22))
                Capsule().fill(color).frame(width: g.size.width * min(1, max(0.02, pct)))
            }
        }
        .frame(height: 4)
    }
}

private struct Stepper2: View {
    let label: String; let minus: () -> Void; let plus: () -> Void
    var body: some View {
        HStack(spacing: 0) {
            Text("–").fontWeight(.bold).foregroundStyle(TextHi).frame(width: 28, height: 28).background(Tile, in: Circle()).tappable(minus)
            Text(label).ts(.label, TextHi).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity)
            Text("+").fontWeight(.bold).foregroundStyle(TextHi).frame(width: 28, height: 28).background(Tile, in: Circle()).tappable(plus)
        }
        .padding(5)
        .background(Card, in: Capsule())
    }
}

/// Grid, room outline with corner marks, shading, spots, bearing arrows (the design's ROOM MAP card).
private func drawMap(_ ctx: inout GraphicsContext, _ g: Geo, _ spots: [WalkSpot], _ v: Verdict?, _ mac: String?, _ yaw0: Float, _ plan: FloorPlan?) {
    // faint grid every half metre
    var gx: Float = 0
    while gx <= g.w + 0.01 { ctx.stroke(seg(g.px(gx, 0), g.px(gx, g.h)), with: .color(CocoBlack.opacity(0.08)), lineWidth: 0.5); gx += 0.5 }
    var gy: Float = 0
    while gy <= g.h + 0.01 { ctx.stroke(seg(g.px(0, gy), g.px(g.w, gy)), with: .color(CocoBlack.opacity(0.08)), lineWidth: 0.5); gy += 0.5 }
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
                    let col: Color = v.rough || (v.spread ?? 0) < SAME_DB ? CocoBlack.opacity(0.05)
                        : v.hot ? Accent.opacity(0.06 + 0.6 * a * a)
                        : CocoBlack.opacity(0.03 + 0.2 * a)          // "maybe not in this room": no alarm colour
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
    ctx.stroke(Path(CGRect(x: o.x, y: o.y, width: CGFloat(g.w) * g.k, height: CGFloat(g.h) * g.k)), with: .color(CocoBlack), lineWidth: 1.6)
    // corner marks: dark with a tick when a spot was measured within 1 m of that corner, else dashed pink
    for (cxm, cym) in [(Float(0), Float(0)), (g.w, 0), (0, g.h), (g.w, g.h)] {
        let done = spots.contains { hypotf($0.x - cxm, $0.y - cym) < 1 }
        let p = g.px(cxm, cym)
        ctx.fill(disc(p, 8), with: .color(done ? CocoBlack : Color.white.opacity(0.9)))
        if done {
            var tick = Path()
            tick.move(to: CGPoint(x: p.x - 3.5, y: p.y)); tick.addLine(to: CGPoint(x: p.x - 1, y: p.y + 2.5)); tick.addLine(to: CGPoint(x: p.x + 3.5, y: p.y - 2.5))
            ctx.stroke(tick, with: .color(.white), style: StrokeStyle(lineWidth: 1.4, lineCap: .round, lineJoin: .round))
        } else {
            ctx.stroke(disc(p, 8), with: .color(Accent), style: StrokeStyle(lineWidth: 1.2, dash: [2, 2]))
        }
    }
    }
    for s in spots {
        let ctr = g.px(s.x, s.y)
        let sv = mac.flatMap { s.value($0) }
        let isBest = v?.best?.n == s.n
        if isBest { ctx.stroke(disc(ctr, 10), with: .color(v?.hot == true ? Wineberry : CocoBlack), lineWidth: 1.4) }
        if let sv {
            if sv.fine { ctx.fill(disc(ctr, 4.5), with: .color(isBest && v?.hot == true ? Wineberry : CocoBlack)) }
            else { ctx.stroke(disc(ctr, 4.5), with: .color(CocoBlack), lineWidth: 1.2) }     // hollow: coarse DEV value
        } else {
            ctx.stroke(disc(ctr, 4.5), with: .color(MummysTomb), style: StrokeStyle(lineWidth: 1, dash: [1.6, 1.6]))
        }
        // bearing arrow: which way the strongest reading came from (fine readings only)
        if let mac, s.target.caseInsensitiveCompare(mac) == .orderedSame, let b = s.bearing(yaw0) {
            let a = Double(b) * .pi / 180
            let dir = CGPoint(x: sin(a), y: -cos(a)), back = CGPoint(x: -dir.y, y: dir.x)
            let tip = CGPoint(x: ctr.x + dir.x * 0.7 * g.k, y: ctr.y + dir.y * 0.7 * g.k)
            ctx.stroke(seg(CGPoint(x: ctr.x + dir.x * 6, y: ctr.y + dir.y * 6), tip), with: .color(Wineberry), lineWidth: 1.6)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 + back.x * 3, y: tip.y - dir.y * 5 + back.y * 3)), with: .color(Wineberry), lineWidth: 1.6)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 - back.x * 3, y: tip.y - dir.y * 5 - back.y * 3)), with: .color(Wineberry), lineWidth: 1.6)
        }
    }
}

/// The scanned room, as in the design's ROOM MAP card: furniture as soft outlines with a small
/// name, windows as a double line, doors as a gap with a dashed swing, walls on top.
private func drawPlan(_ ctx: inout GraphicsContext, _ g: Geo, _ plan: FloorPlan) {
    for o in plan.objects where o.corners.count == 4 {
        var p = Path()
        p.move(to: g.px(o.corners[0].0, o.corners[0].1))
        for c in o.corners.dropFirst() { p.addLine(to: g.px(c.0, c.1)) }
        p.closeSubpath()
        ctx.fill(p, with: .color(CocoBlack.opacity(0.05)))
        ctx.stroke(p, with: .color(CocoBlack.opacity(0.45)), style: StrokeStyle(lineWidth: 1, lineJoin: .round))
        ctx.draw(Text(o.label).font(.system(size: 9, weight: .medium)).foregroundColor(CocoBlack.opacity(0.55)), at: g.px(o.cx, o.cy))
    }
    for wl in plan.walls { ctx.stroke(seg(g.px(wl.x1, wl.y1), g.px(wl.x2, wl.y2)), with: .color(CocoBlack), style: StrokeStyle(lineWidth: 2, lineCap: .round)) }
    for wn in plan.windows {
        // a window: light gap in the wall with a thin double line
        let a = g.px(wn.x1, wn.y1), b = g.px(wn.x2, wn.y2)
        ctx.stroke(seg(a, b), with: .color(Color.white), lineWidth: 3)
        ctx.stroke(seg(a, b), with: .color(CocoBlack.opacity(0.6)), lineWidth: 0.6)
    }
    for d in plan.doors {
        let a = g.px(d.x1, d.y1), b = g.px(d.x2, d.y2)
        ctx.stroke(seg(a, b), with: .color(Color.white), lineWidth: 3.5)            // the opening
        let r = hypot(b.x - a.x, b.y - a.y), start = atan2(b.y - a.y, b.x - a.x)
        var swing = Path()
        swing.move(to: b)
        for i in 0...12 {
            let t = start + CGFloat(i) / 12 * (.pi / 2)                       // quarter swing into the room side
            swing.addLine(to: CGPoint(x: a.x + r * cos(t), y: a.y + r * sin(t)))
        }
        ctx.stroke(swing, with: .color(CocoBlack.opacity(0.4)), style: StrokeStyle(lineWidth: 0.8, dash: [2, 2]))
    }
}
