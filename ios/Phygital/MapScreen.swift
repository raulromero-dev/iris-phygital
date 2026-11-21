import SwiftUI

// Room map (docs/MAP.md, Aaron): sketch the room, walk, measure a few spots by turning
// once at each, read where the signal was strongest. Port of app/…/MapScreen.kt, opened
// from Sweep's "Room map" card. Logic in Walk.swift, phone sensors in Motion.swift;
// nothing here changes what counts as a suspect. Android's sketch sizes were raw pixels
// (~2.75 px per dp); here they're points, so they're scaled down to look the same.

private let MARGIN: CGFloat = 11   // pt around the room in the sketch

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

struct MapScreen: View {
    let onBack: () -> Void
    let onTarget: (String) -> Void
    let onFind: () -> Void
    let onSave: () -> Void
    let motionStart: () -> Void
    let motionStop: () -> Void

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
        let connected = s.link == .connected

        Backdrop(alert: verdict?.hot == true) {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        BackButton(onBack)
                        VStack(alignment: .leading, spacing: 2) {
                            Eyebrow(connected ? "Walk the room" : "Pair the companion first", connected ? Slate : Amber)
                            Text("Room map").ts(.headline)
                        }
                    }

                    // which lead to map: choosing one makes it the locator target (fine readings)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            if cands.isEmpty { Text("No leads yet.").ts(.bodySmall) }
                            ForEach(cands, id: \.self) { cd in
                                Chip(cd.name, target.map { cd.mac.caseInsensitiveCompare($0) == .orderedSame } ?? false,
                                     { onTarget(cd.mac) }, icon: cd.radio == "W" ? .wifi : .bt, enabled: c == nil)
                            }
                        }
                    }

                    GlassCard {
                        HStack { Eyebrow("Room map"); Spacer(); Text("\(spots.count) spot\(spots.count == 1 ? "" : "s") measured").ts(.label) }
                        VGap(10)
                        GeometryReader { g in
                            Canvas { ctx, size in
                                let geo = Geo(size, w, h)
                                drawMap(&ctx, geo, spots, verdict, target, wk.yaw0)
                                // you: facing cone, error circle, dot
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
                                        ctx.fill(cone, with: .color(Sky.opacity(0.25)))
                                    }
                                    ctx.stroke(disc(ctr, CGFloat(p.err) * geo.k), with: .color(Faint), style: StrokeStyle(lineWidth: 1, dash: [3, 2.5]))
                                    ctx.fill(disc(ctr, 5.5), with: .color(Paper)); ctx.fill(disc(ctr, 4), with: .color(c != nil ? Ember : Sky))
                                }
                                for sp in spots {
                                    let p = geo.px(sp.x, sp.y)
                                    ctx.draw(Text("\(sp.n)").font(.system(size: 11)).foregroundColor(Slate),
                                             at: CGPoint(x: p.x - 10, y: p.y - 13), anchor: .topLeading)
                                }
                            }
                            .contentShape(Rectangle())
                            .onTapGesture(coordinateSpace: .local) { pt in
                                let (x, y) = Geo(g.size, w, h).m(pt)
                                if x >= -0.2 && x <= w + 0.2 && y >= -0.2 && y <= h + 0.2 { wk.tapAt(x, y) }
                            }
                        }
                        .aspectRatio(CGFloat((w + 0.6) / (h + 0.6)), contentMode: .fit)
                        .background(Paper.opacity(0.6), in: RoundedRectangle(cornerRadius: 16))
                        VGap(8)
                        HStack(spacing: 6) {
                            Dot(Sky, 7); Text("you + facing").ts(.label)
                            HGap(6); Dot(Ember, 7); Text("signal strength").ts(.label)
                            HGap(6); Dot(Navy, 7); Text("spot measured").ts(.label)
                        }
                    }

                    // room size and step length: rough is fine, the map is relative
                    HStack(spacing: 8) {
                        Stepper2(label: "\(f1(w)) m wide", minus: { wk.roomW = max(2, w - 0.5) }, plus: { wk.roomW = min(15, w + 0.5) })
                        Stepper2(label: "\(f1(h)) m deep", minus: { wk.roomH = max(2, h - 0.5) }, plus: { wk.roomH = min(15, h + 0.5) })
                        Stepper2(label: "\(String(format: "%.2f", step)) m step", minus: { wk.stepLen = max(0.4, step - 0.05) },
                                 plus: { wk.stepLen = min(1.0, step + 0.05) })
                    }

                    // what to do now, as the Sweep guide card
                    GlassCard {
                        Eyebrow("Walk guide")
                        VGap(8)
                        if let c {
                            let pct = rotation ? min(1, max(0, c.turned / TURN_DEG)) : 0
                            Text(rotation ? "Turn slowly, all the way round" : "Turn slowly once, about 8 s").ts(.titleMedium)
                            Text(rotation ? "\(Int(c.turned))° of 360° · \(c.tooFast ? "slower" : "\(c.readings) readings")" : "\(c.readings) readings")
                                .ts(.bodySmall, c.tooFast ? Ember : Slate)
                            if rotation { VGap(8); Progress(pct: CGFloat(pct), color: c.tooFast ? Ember : Navy) }
                            VGap(12)
                            HStack(spacing: 10) {
                                PillButton("Stop here", { wk.finish(nowMs()) }, wide: true, filled: false)
                                PillButton("Cancel", { wk.cancel() }, wide: true, filled: false, color: Slate)
                            }
                        } else if !wk.started {
                            // guided walk (Walk.guide, 2026-11-20): start in the middle; no tap needed
                            Text("Stand in the middle, face the far wall").ts(.titleMedium)
                            Text(you == nil ? "The far wall is the top of the sketch. Not in the middle? Tap where you are."
                                 : rotation ? "Turns and steps are tracked from here." : "No rotation sensor: tap each spot.").ts(.bodySmall)
                            VGap(12)
                            PillButton(rotation ? "Start the walk" : "Tap-only walk", { wk.start() }, wide: true, trailing: .arrow)
                        } else {
                            Text(guide?.head ?? "Pick a lead above").ts(.titleMedium, guide?.close == true ? Ember : Navy)
                            Text(guide?.body ?? "Choosing one makes Phygital follow it.").ts(.bodySmall)
                            // live direction: the arrow's bearing against where the phone faces now (same frame, both from yaw0),
                            // shown only near the spot the arrow belongs to, since it was measured there
                            if let g = guide, let at = g.at, let b = g.bearing, let hd = heading, let y = you, !g.close,
                               hypotf(y.x - at.x, y.y - at.y) < GUIDE_STEP_M + 0.5 {
                                let d = norm180(b - hd)
                                VGap(6)
                                Text(abs(d) < AHEAD_DEG ? "Straight ahead" : d < 0 ? "Turn left \(Int(-d))°" : "Turn right \(Int(d))°").ts(.titleLarge, Ember)
                            }
                            VGap(12)
                            if guide?.close == true { PillButton("Find", onFind, wide: true, icon: .locate); VGap(8) }
                            PillButton("Measure here", { if let t = target { wk.beginCapture(t, nowMs()) } }, wide: true,
                                       icon: .locate, enabled: target != nil && you != nil)
                            VGap(8)
                            HStack(spacing: 10) {
                                PillButton("Undo", { wk.undo() }, wide: true, filled: false, enabled: !spots.isEmpty)
                                PillButton("Clear", { wk.clear() }, wide: true, filled: false, color: Slate)
                            }
                        }
                    }

                    // the answer, for the selected lead
                    if let v = verdict, let t = target, wk.started {
                        GlassCard {
                            Text(v.head.capitalizingFirst()).ts(.titleLarge, v.hot ? Ember : Navy)
                            VGap(4)
                            Text(v.body).ts(.bodySmall)
                            VGap(10)
                            HStack {
                                let fine = spots.filter { $0.value(t)?.fine == true }.count
                                Text("\(spots.count) spots" + (v.spread.map { " · spread \($0) dB" } ?? "") + " · \(fine) fine").ts(.label)
                                Spacer()
                                if v.best != nil { PillButton("Find", onFind, icon: .locate) }
                            }
                            VGap(6)
                            Text("A lead, not a verdict.").ts(.label)
                        }
                    }
                    if !spots.isEmpty {
                        HStack(spacing: 10) {
                            PillButton("Save walk", onSave, filled: false, icon: .download)
                            Text("Stays on the phone (Files › Phygital).").ts(.label)
                        }
                    }
                    VGap(4)
                }
                .padding(.horizontal, 18).padding(.vertical, 16)
            }
        }
        // sensors only while this screen is open
        .onAppear(perform: motionStart)
        .onDisappear(perform: motionStop)
        .task {
            while !Task.isCancelled {
                wk.tick(nowMs())
                try? await Task.sleep(nanoseconds: 100_000_000)
            }
        }
    }
}

private struct Progress: View {
    let pct: CGFloat; let color: Color
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Line)
                Capsule().fill(color).frame(width: g.size.width * min(1, max(0.02, pct)))
            }
        }
        .frame(height: 6)
    }
}

private struct Stepper2: View {
    let label: String; let minus: () -> Void; let plus: () -> Void
    var body: some View {
        HStack(spacing: 0) {
            Text("–").fontWeight(.bold).foregroundStyle(Navy).frame(width: 26, height: 26).background(Tint, in: Circle()).tappable(minus)
            Text(label).ts(.label, Navy).lineLimit(1).minimumScaleFactor(0.7).frame(maxWidth: .infinity)
            Text("+").fontWeight(.bold).foregroundStyle(Navy).frame(width: 26, height: 26).background(Tint, in: Circle()).tappable(plus)
        }
        .padding(4)
        .background(Glass, in: Capsule()).overlay(Capsule().stroke(GlassEdge, lineWidth: 1))
    }
}

/// Grid, room outline with corner marks, shading, spots, bearing arrows (the Figma ROOM MAP card).
private func drawMap(_ ctx: inout GraphicsContext, _ g: Geo, _ spots: [WalkSpot], _ v: Verdict?, _ mac: String?, _ yaw0: Float) {
    // faint grid every half metre
    var gx: Float = 0
    while gx <= g.w + 0.01 { ctx.stroke(seg(g.px(gx, 0), g.px(gx, g.h)), with: .color(Line), lineWidth: 0.5); gx += 0.5 }
    var gy: Float = 0
    while gy <= g.h + 0.01 { ctx.stroke(seg(g.px(0, gy), g.px(g.w, gy)), with: .color(Line), lineWidth: 0.5); gy += 0.5 }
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
                    let col: Color = v.rough || (v.spread ?? 0) < SAME_DB ? Navy.opacity(0.05)
                        : v.hot ? Ember.opacity(0.08 + 0.55 * a)
                        : Navy.opacity(0.03 + 0.22 * a)          // "maybe not in this room": no alarm colour
                    let o = g.px(cx - cell / 2, cy - cell / 2)
                    ctx.fill(Path(CGRect(x: o.x, y: o.y, width: CGFloat(cell) * g.k + 0.5, height: CGFloat(cell) * g.k + 0.5)), with: .color(col))
                }
                cy += cell
            }
            cx += cell
        }
    }
    let o = g.px(0, 0)
    ctx.stroke(Path(CGRect(x: o.x, y: o.y, width: CGFloat(g.w) * g.k, height: CGFloat(g.h) * g.k)), with: .color(Navy), lineWidth: 1.6)
    // corner marks: filled when a spot was measured within 1 m of that corner
    for (cxm, cym) in [(Float(0), Float(0)), (g.w, 0), (0, g.h), (g.w, g.h)] {
        let done = spots.contains { hypotf($0.x - cxm, $0.y - cym) < 1 }
        let p = g.px(cxm, cym)
        ctx.fill(disc(p, 4.5), with: .color(done ? Navy : Paper))
        ctx.stroke(disc(p, 4.5), with: .color(done ? Navy : Faint), style: StrokeStyle(lineWidth: 0.8, dash: done ? [] : [1.6, 1.6]))
        if done {
            var tick = Path()
            tick.move(to: CGPoint(x: p.x - 2, y: p.y)); tick.addLine(to: CGPoint(x: p.x - 0.4, y: p.y + 1.6)); tick.addLine(to: CGPoint(x: p.x + 2.4, y: p.y - 1.6))
            ctx.stroke(tick, with: .color(Paper), lineWidth: 1)
        }
    }
    for s in spots {
        let ctr = g.px(s.x, s.y)
        let sv = mac.flatMap { s.value($0) }
        let isBest = v?.best?.n == s.n
        if isBest { ctx.stroke(disc(ctr, 9), with: .color(v?.hot == true ? Ember : Navy), lineWidth: 1.2) }
        if let sv {
            if sv.fine { ctx.fill(disc(ctr, 4), with: .color(isBest && v?.hot == true ? Ember : Navy)) }
            else { ctx.stroke(disc(ctr, 4), with: .color(Navy), lineWidth: 1) }     // hollow: coarse DEV value
        } else {
            ctx.stroke(disc(ctr, 4), with: .color(Faint), style: StrokeStyle(lineWidth: 0.8, dash: [1.6, 1.6]))
        }
        // bearing arrow: which way the strongest reading came from (fine readings only)
        if let mac, s.target.caseInsensitiveCompare(mac) == .orderedSame, let b = s.bearing(yaw0) {
            let a = Double(b) * .pi / 180
            let dir = CGPoint(x: sin(a), y: -cos(a)), back = CGPoint(x: -dir.y, y: dir.x)
            let tip = CGPoint(x: ctr.x + dir.x * 0.7 * g.k, y: ctr.y + dir.y * 0.7 * g.k)
            ctx.stroke(seg(CGPoint(x: ctr.x + dir.x * 5.5, y: ctr.y + dir.y * 5.5), tip), with: .color(Ember), lineWidth: 1.2)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 + back.x * 3, y: tip.y - dir.y * 5 + back.y * 3)), with: .color(Ember), lineWidth: 1.2)
            ctx.stroke(seg(tip, CGPoint(x: tip.x - dir.x * 5 - back.x * 3, y: tip.y - dir.y * 5 - back.y * 3)), with: .color(Ember), lineWidth: 1.2)
        }
    }
}
