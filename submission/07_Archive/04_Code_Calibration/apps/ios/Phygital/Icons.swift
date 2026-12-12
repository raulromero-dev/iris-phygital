import SwiftUI

// Line icons drawn on a 24-unit grid (Lucide-style, like the Figma component sheet), the
// same shapes as app/…/Icons.kt, so the app needs no icon font or SF Symbols lookalikes.
enum Ic { case sweep, log, help, profile, wifi, bt, thermo, camera, phone, device, arrow, back, locate, alert,
          check, download, lock, info, x, vibrate, shield, sound, edit, link, calendar, pin, heat, chevron, logout, users, scan,
          // Draft 3 (2026-12-01), same shapes as Icons.kt
          backChev, glint, share, flag, message, external, bell, plus, flip, doc, target,
          // Draft 4 (2026-12-06): Display's disguise tiles
          calculator, sun }

/// Collects stroked and filled shapes in 24-unit grid coordinates.
private struct Pen {
    let u: CGFloat
    var s = Path()
    var f = Path()

    func p(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: x * u, y: y * u) }
    mutating func line(_ x1: CGFloat, _ y1: CGFloat, _ x2: CGFloat, _ y2: CGFloat) { s.move(to: p(x1, y1)); s.addLine(to: p(x2, y2)) }
    mutating func poly(_ v: CGFloat..., close: Bool = false) {
        s.move(to: p(v[0], v[1]))
        var i = 2
        while i + 1 < v.count { s.addLine(to: p(v[i], v[i + 1])); i += 2 }
        if close { s.closeSubpath() }
    }
    mutating func circle(_ cx: CGFloat, _ cy: CGFloat, _ r: CGFloat, fill: Bool = false) {
        let rect = CGRect(x: (cx - r) * u, y: (cy - r) * u, width: 2 * r * u, height: 2 * r * u)
        if fill { f.addEllipse(in: rect) } else { s.addEllipse(in: rect) }
    }
    mutating func rrect(_ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat, _ r: CGFloat) {
        s.addRoundedRect(in: CGRect(x: x * u, y: y * u, width: w * u, height: h * u), cornerSize: CGSize(width: r * u, height: r * u))
    }
    /// Compose drawArc semantics: degrees clockwise from 3 o'clock. Drawn as a polyline so
    /// there's no doubt about SwiftUI's flipped `clockwise` flag.
    mutating func arc(_ cx: CGFloat, _ cy: CGFloat, _ r: CGFloat, _ start: CGFloat, _ sweep: CGFloat) {
        let n = max(6, Int(abs(sweep) / 8))
        for i in 0...n {
            let a = (start + sweep * CGFloat(i) / CGFloat(n)) * .pi / 180
            let pt = p(cx + r * cos(a), cy + r * sin(a))
            if i == 0 { s.move(to: pt) } else { s.addLine(to: pt) }
        }
    }
}

struct Ico: View {
    let ic: Ic
    var tint: Color = TextHi
    var size: CGFloat = 22
    var stroke: CGFloat = 1.8

    init(_ ic: Ic, _ tint: Color = TextHi, _ size: CGFloat = 22, stroke: CGFloat = 1.8) {
        self.ic = ic; self.tint = tint; self.size = size; self.stroke = stroke
    }

    var body: some View {
        Canvas { ctx, sz in
            var d = Pen(u: sz.width / 24)
            Ico.draw(ic, &d)
            ctx.stroke(d.s, with: .color(tint), style: StrokeStyle(lineWidth: stroke * d.u, lineCap: .round, lineJoin: .round))
            ctx.fill(d.f, with: .color(tint))
        }
        .frame(width: size, height: size)
    }

    private static func draw(_ ic: Ic, _ d: inout Pen) {
        switch ic {
        case .sweep: d.circle(12, 12, 9); d.circle(12, 12, 4.5); d.line(12, 12, 18.3, 5.7); d.circle(12, 12, 1.2, fill: true)
        case .log: d.poly(14, 3, 6, 3, 6, 21, 18, 21, 18, 7, 14, 3, close: true); d.line(14, 3, 14, 7); d.line(18, 7, 14, 7)
            d.line(9, 12, 15, 12); d.line(9, 16, 15, 16)
        case .help: d.circle(12, 12, 9); d.circle(12, 12, 4); d.line(5.6, 5.6, 9.2, 9.2); d.line(14.8, 14.8, 18.4, 18.4)
            d.line(18.4, 5.6, 14.8, 9.2); d.line(9.2, 14.8, 5.6, 18.4)
        case .profile: d.circle(12, 8, 4); d.arc(12, 22, 8, 200, 140)
        case .wifi: d.arc(12, 16, 10, 220, 100); d.arc(12, 16, 6, 220, 100); d.circle(12, 17, 1.2, fill: true)
        case .bt: d.poly(6, 7, 18, 17, 12, 22, 12, 2, 18, 7, 6, 17)
        case .thermo: d.rrect(9.5, 2, 5, 13, 2.5); d.circle(12, 18, 3.5); d.circle(12, 18, 1.2, fill: true); d.line(12, 10, 12, 15)
        case .camera: d.poly(3, 8, 8, 8, 10, 5, 14, 5, 16, 8, 21, 8, 21, 19, 3, 19, close: true); d.circle(12, 13, 3.5)
        case .phone: d.poly(5, 4, 8.5, 4, 10, 8.5, 8, 10.5, 13.5, 16, 15.5, 14, 20, 15.5, 20, 19, 17.5, 20.5, 10, 17.5, 5.5, 11, 3.5, 6.5, close: true)
        case .device: d.rrect(5, 2, 14, 20, 3); d.circle(12, 11, 3.2); d.circle(12, 11, 1, fill: true); d.line(10, 18.5, 14, 18.5)
        case .arrow: d.line(5, 12, 19, 12); d.poly(13, 6, 19, 12, 13, 18)
        case .back: d.line(19, 12, 5, 12); d.poly(11, 6, 5, 12, 11, 18)
        case .locate: d.circle(12, 12, 7); d.line(12, 2, 12, 6); d.line(12, 18, 12, 22); d.line(2, 12, 6, 12); d.line(18, 12, 22, 12); d.circle(12, 12, 1.3, fill: true)
        case .alert: d.poly(12, 3, 21, 20, 3, 20, close: true); d.line(12, 9.5, 12, 14); d.circle(12, 17, 0.9, fill: true)
        case .check: d.poly(5, 12.5, 10, 17.5, 19, 7)
        case .download: d.line(12, 3, 12, 15); d.poly(7, 10.5, 12, 15.5, 17, 10.5); d.poly(4, 16, 4, 20, 20, 20, 20, 16)
        case .lock: d.rrect(5, 11, 14, 10, 2); d.arc(12, 11, 4, 180, 180); d.circle(12, 16, 1, fill: true)
        case .info: d.circle(12, 12, 9); d.line(12, 11, 12, 16.5); d.circle(12, 8, 0.9, fill: true)
        case .x: d.line(6, 6, 18, 18); d.line(18, 6, 6, 18)
        case .vibrate: d.rrect(8, 3, 8, 18, 2); d.line(4, 8, 4, 16); d.line(20, 8, 20, 16); d.line(1.5, 10, 1.5, 14); d.line(22.5, 10, 22.5, 14)
        case .shield: d.poly(12, 2.5, 5, 5.5, 5, 12, 12, 21.5, 19, 12, 19, 5.5, close: true); d.poly(9, 12, 11.5, 14.5, 15.5, 9.5)
        case .sound: d.poly(4, 9, 8, 9, 13, 5, 13, 19, 8, 15, 4, 15, close: true); d.arc(13, 12, 5, -45, 90); d.arc(13, 12, 8.5, -45, 90)
        case .edit: d.poly(4, 20, 4, 16, 16, 4, 20, 8, 8, 20, close: true); d.line(13.5, 6.5, 17.5, 10.5)
        case .link: d.arc(9, 12, 4.5, 60, 240); d.arc(15, 12, 4.5, 240, 240); d.line(9, 12, 15, 12)
        case .calendar: d.rrect(4, 5, 16, 16, 2); d.line(4, 10, 20, 10); d.line(8, 3, 8, 7); d.line(16, 3, 16, 7)
        case .pin: d.arc(12, 9.5, 6.5, 150, 240); d.line(6.4, 12.8, 12, 22); d.line(17.6, 12.8, 12, 22); d.circle(12, 9.5, 2.2)
        case .heat: d.poly(12, 2.5, 7, 9, 7, 15, 12, 21.5, 17, 15, 17, 9, close: true); d.poly(12, 10, 10, 13.5, 12, 17, 14, 13.5, close: true)
        case .chevron: d.poly(9, 6, 15, 12, 9, 18)
        case .logout: d.poly(9, 4, 4, 4, 4, 20, 9, 20); d.line(10, 12, 21, 12); d.poly(16, 7, 21, 12, 16, 17)
        case .users: d.circle(9, 8, 3.5); d.arc(9, 20, 6.5, 200, 140); d.arc(16, 8, 3.5, -80, 200); d.arc(17, 20, 5, 260, 90)
        case .scan: d.arc(7, 7, 4, 180, 90); d.arc(17, 7, 4, 270, 90); d.arc(17, 17, 4, 0, 90); d.arc(7, 17, 4, 90, 90); d.circle(12, 12, 3)
        case .backChev: d.poly(15, 5, 8, 12, 15, 19)
        // an eye inside scan corners: the IR glint tool
        case .glint: d.poly(3, 7, 3, 3, 7, 3); d.poly(17, 3, 21, 3, 21, 7); d.poly(21, 17, 21, 21, 17, 21); d.poly(7, 21, 3, 21, 3, 17)
            d.arc(12, 16, 7, 225, 90); d.arc(12, 8, 7, 45, 90); d.circle(12, 12, 2)
        case .share: d.line(12, 3, 12, 15); d.poly(7, 8, 12, 3, 17, 8); d.poly(5, 12, 5, 21, 19, 21, 19, 12)
        case .flag: d.line(6, 3, 6, 21); d.poly(6, 4, 18, 4, 15, 8.5, 18, 13, 6, 13)
        case .message: d.arc(12, 11, 8, 120, 330); d.poly(7.5, 17.8, 4, 21, 4.6, 15.6)
        case .external: d.poly(11, 5, 5, 5, 5, 19, 19, 19, 19, 13); d.line(12, 12, 20, 4); d.poly(14, 4, 20, 4, 20, 10)
        case .bell: d.poly(6, 17, 6, 11); d.arc(12, 11, 6, 180, 180); d.poly(18, 11, 18, 17); d.line(4, 17, 20, 17); d.arc(12, 19, 2, 0, 180)
        case .plus: d.line(12, 5, 12, 19); d.line(5, 12, 19, 12)
        case .flip: d.rrect(3, 6, 18, 14, 3); d.line(9, 6, 10.5, 3.5); d.line(15, 6, 13.5, 3.5); d.arc(12, 13, 3.5, 200, 250); d.poly(15.3, 9.6, 15.5, 12, 13.3, 11.6)
        case .doc: d.poly(14, 3, 6, 3, 6, 21, 18, 21, 18, 7, 14, 3, close: true); d.line(9, 13, 15, 13); d.line(9, 17, 13, 17)
        case .target: d.circle(12, 12, 8.5); d.circle(12, 12, 4); d.circle(12, 12, 1.3, fill: true)
        case .calculator: d.rrect(5, 3, 14, 18, 2); d.rrect(8, 6, 8, 4, 1)
            for (x, y) in [(9.0, 13.0), (12.0, 13.0), (15.0, 13.0), (9.0, 17.0), (12.0, 17.0), (15.0, 17.0)] { d.circle(CGFloat(x), CGFloat(y), 0.9, fill: true) }
        case .sun: d.circle(12, 12, 4)
            d.line(12, 2.5, 12, 5); d.line(12, 19, 12, 21.5); d.line(2.5, 12, 5, 12); d.line(19, 12, 21.5, 12)
            d.line(5.3, 5.3, 7, 7); d.line(17, 17, 18.7, 18.7); d.line(5.3, 18.7, 7, 17); d.line(17, 7, 18.7, 5.3)
        }
    }
}
