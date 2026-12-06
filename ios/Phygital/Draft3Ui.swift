import SwiftUI

// Draft 3 pieces (docs/design/draft3-2026-12-02, 2026-12-01), shared by the redesigned screens.
// Port of app/…/Draft3Ui.kt. Colours come from Theme.swift; the frames' darker "list" cards are Dark.

let Dark = Color.black.opacity(0.42)                      // "Found in this room", sheets' cards
let SheetBg = Color(hex: 0x1B1D1A)

/// Page title on the pink top: caps eyebrow, then a back chevron and the big title; something on
/// the right. Draft 3 style since 2026-12-01 (was an arrow), so every screen with a Header has it.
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
            VStack(alignment: .leading, spacing: 2) {
                if !eyebrow.isEmpty { Eyebrow(eyebrow, HeadInkSoft).lineLimit(1).truncationMode(.tail) }
                HStack(spacing: 8) {
                    if let onBack { Ico(.backChev, HeadInk, 26, stroke: 2.2).frame(width: 32, height: 44, alignment: .leading).tappable(onBack) }
                    Text(title).ts(.headline, HeadInk).lineLimit(1).minimumScaleFactor(0.7)
                    if onTitle != nil { Ico(.edit, HeadInkSoft, 16) }
                }
                .tappable(onTitle)
            }
            Spacer(minLength: 8)
            right
        }
        .padding(.top, 4)
    }
}

/// The companion as the header pill: "● Device" (its name), "● Searching", "● No device".
/// The frames add the battery ("▭ 72 %"); the board doesn't report one yet, so it is left out.
struct DevicePill: View {
    let onPair: () -> Void; let onOpen: () -> Void
    var body: some View {
        let link = AppState.shared.link
        let (text, dot): (String, Color) = switch link {
        case .connected: (short(companionName() ?? "Device"), Good)
        case .searching: ("Searching", Warn)
        case .off: ("No device", Warn)
        }
        HStack(spacing: 8) {
            Dot(dot, 8)
            Text(text).tf(16).foregroundStyle(TextHi).lineLimit(1)
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
        .background(Solid, in: Capsule())
        .tappable { if link == .off { onPair() } else { onOpen() } }
    }
}

/// Four signal bars, filled by RSSI (the board's −90…−30 scale).
struct SignalBars: View {
    let rssi: Int; var color: Color = TextHi; var height: CGFloat = 18
    init(_ rssi: Int, _ color: Color = TextHi, _ height: CGFloat = 18) { self.rssi = rssi; self.color = color; self.height = height }
    var body: some View {
        let n = rssi > -55 ? 4 : rssi > -65 ? 3 : rssi > -75 ? 2 : 1
        HStack(alignment: .bottom, spacing: 2.5) {
            ForEach(1...4, id: \.self) { i in
                RoundedRectangle(cornerRadius: 1.5).fill(i <= n ? color : color.opacity(0.25))
                    .frame(width: 4.5, height: height * (0.35 + 0.65 * CGFloat(i) / 4))
            }
        }
    }
}

/// What the four-petal hero says (Sweep's flower).
enum Flower: Equatable {
    case noDevice, ready
    case scanning(Double)
    case result(Risk?, Int)
}

/// The Draft 3 flower: four outlined petals, a disc in the middle; `petal` (0 ahead, 1 right,
/// 2 behind, 3 left) is drawn in pink when the walk knows where the strongest signal is.
struct PetalFlower: View {
    let mode: Flower; var petal: Int? = nil
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        // the scan's sweeping wedge turns once every 2.4 s, only while scanning; with Reduce Motion
        // it stays still, pointing up (the "Scanning" label already says what is happening)
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: { if case .scanning = mode, !still { return false }; return true }())) { tl in
            let turn = still ? -110 : (tl.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 2.4)) / 2.4 * 360
            ZStack {
                Canvas { ctx, size in draw(&ctx, size, turn) }
                labels
            }
        }
        .aspectRatio(1.18, contentMode: .fit)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    private func draw(_ ctx: inout GraphicsContext, _ size: CGSize, _ turn: Double) {
        let u = size.height / 380, c = CGPoint(x: size.width / 2, y: size.height / 2)
        func disc(_ p: CGPoint, _ r: CGFloat) -> Path { Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: 2 * r, height: 2 * r)) }
        let dashed = mode == .noDevice
        for (i, d) in [(0.0, -1.0), (1.0, 0.0), (0.0, 1.0), (-1.0, 0.0)].enumerated() {
            let pc = CGPoint(x: c.x + d.0 * 112 * u, y: c.y + d.1 * 112 * u)
            ctx.fill(disc(pc, 78 * u), with: .color(.white.opacity(0.10)))
            ctx.stroke(disc(pc, 78 * u), with: .color(petal == i ? Accent : .white.opacity(0.32)),
                       style: StrokeStyle(lineWidth: (petal == i ? 3 : 1.2) * u * 2, dash: dashed ? [4, 3] : []))
        }
        let r = 120 * u
        switch mode {
        case .result(let risk, _):
            if let risk {
                let col = risk == .high ? Accent : risk == .medium ? Warn : SilverFern
                ctx.stroke(disc(c, r + 18 * u), with: .color(col.opacity(0.35)), lineWidth: 3 * u)
                ctx.fill(disc(c, r), with: .color(col))
            } else { ctx.fill(disc(c, r), with: .color(Color(hex: 0x2F4A3E))) }
        case .scanning(let pct):
            ctx.fill(disc(c, r), with: .color(Solid))
            ctx.stroke(disc(c, r - 14 * u), with: .color(.white.opacity(0.10)), lineWidth: 7 * u)
            var arc = Path()
            arc.addArc(center: c, radius: r - 14 * u, startAngle: .degrees(-90), endAngle: .degrees(-90 + 360 * max(0.01, pct)), clockwise: false)
            ctx.stroke(arc, with: .color(Accent), style: StrokeStyle(lineWidth: 7 * u, lineCap: .round))
            var wedge = Path(); wedge.move(to: c)
            wedge.addArc(center: c, radius: r, startAngle: .degrees(turn), endAngle: .degrees(turn + 40), clockwise: false)
            wedge.closeSubpath()
            ctx.fill(wedge, with: .color(.white.opacity(0.08)))
        case .ready:
            ctx.fill(disc(c, r), with: .color(Solid))
            ctx.stroke(disc(c, r - 14 * u), with: .color(.white.opacity(0.12)), lineWidth: 5 * u)
        case .noDevice:
            ctx.fill(disc(c, r * 0.92), with: .color(Solid))
        }
    }

    private var labels: some View {
        let (big, small, size): (String, String, CGFloat) = switch mode {
        // while the phone looks for the remembered device the flower says so: tapping it used to
        // change nothing on screen, so it seemed dead (Aaron, 2026-12-04)
        case .noDevice: AppState.shared.link == .searching ? ("Connecting…", "keep it close", 26)
                                                           : ("Pair a device", "to start scanning", 26)
        case .ready: ("Start", "Tap to sweep", 44)
        case .scanning(let p): ("\(Int(p * 100))%", "Scanning room", 46)
        case .result(nil, _): ("All clear", "Nothing found", 34)
        case .result(let r?, let n): ("\(r.label) risk", "\(n) device\(n == 1 ? "" : "s") found", 34)
        }
        return VStack(spacing: 2) {
            Text(big).tf(size, .medium).foregroundStyle(TextHi).lineLimit(1).minimumScaleFactor(0.6)
            Text(small).tf(17).foregroundStyle(TextHi.opacity(0.85)).lineLimit(1).minimumScaleFactor(0.6)
        }
        .multilineTextAlignment(.center)
        .frame(maxWidth: 150)   // inside the ~165 pt dark disc: a longer label shrinks instead of spilling out
    }
}

/// The line under the flower: an icon and a short hint ("Hold your phone at chest height").
struct HintLine: View {
    let text: String; var ic: Ic = .sweep; var color: Color = Accent
    init(_ text: String, _ ic: Ic = .sweep, _ color: Color = Accent) { self.text = text; self.ic = ic; self.color = color }
    var body: some View {
        HStack(spacing: 10) {
            Ico(ic, color, 18)
            Text(text).tf(17, .medium).foregroundStyle(TextHi)
        }
        .frame(maxWidth: .infinity)
    }
}

/// The tool card under Sweep and Locate (Thermal; IR glint was removed 2026-12-01).
/// Draft 4 (2026-12-06, frames f05/f09): one wide row, as a list row ("Thermal / See warm
/// electronics", DEVICE chip, arrow) instead of Draft 3's square tile, since IR glint left the pair.
struct ToolTile: View {
    let ic: Ic; let tag: String; let title: String; let sub: String
    var enabled = true; var hot = false; let onClick: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            Ico(ic, TextHi, 22).frame(width: 44, height: 44).background(hot ? Accent : Color.white.opacity(0.12), in: Circle())
            HGap(14)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).tf(19, .medium).foregroundStyle(TextHi).lineLimit(1)
                Text(sub).ts(.bodySmall, hot ? AccentText : TextMid).lineLimit(1)
            }
            Spacer(minLength: 8)
            Text(tag.uppercased()).font(.system(size: 12, weight: .semibold)).tracking(CAPS * 12).foregroundStyle(TextMid)
                .padding(.horizontal, 10).padding(.vertical, 4).background(Color.white.opacity(0.10), in: Capsule())
            HGap(12)
            Ico(.arrow, TextHi, 18)
        }
        .padding(.horizontal, 16).padding(.vertical, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Dark, in: CardShape).overlay(CardShape.stroke(CardEdge, lineWidth: 1))
        .opacity(enabled ? 1 : 0.6)
        .tappable(onClick, enabled: enabled)
    }
}

/// Thermal (IR glint was removed 2026-12-01).
struct Tools: View {
    let onThermal: () -> Void; var heat = 0
    var body: some View {
        let st = AppState.shared.status
        ToolTile(ic: .thermo, tag: "Device", title: "Thermal",
                 sub: st?.thermal == false ? "No camera on the device" : heat >= 1 ? "Warm spot" : "See warm electronics",
                 hot: heat >= 1, onClick: onThermal)
    }
}

/// "Dismissed signal · saved to your Log   View" (white) / "Located threat · …" (pink).
struct SaveToast: View {
    let t: SweepRun.Toast; let onView: () -> Void
    var body: some View {
        let fg = t.threat ? TextHi : CocoBlack
        HStack(spacing: 0) {
            Ico(.check, fg, 18); HGap(12)
            Text(t.text).tf(16, .medium).foregroundStyle(fg).lineLimit(1).minimumScaleFactor(0.85)
            Spacer(minLength: 8)
            Text("View").tf(17, .semibold).foregroundStyle(t.threat ? CocoBlack : Wineberry).tappable(onView)
        }
        .padding(.horizontal, 20).padding(.vertical, 16)
        .background(t.threat ? Accent : LightPill, in: Capsule())
    }
}

enum Btn { case light, accent, ghost, dark }

/// The frames' big uppercase buttons: FOUND IT (light), MARK AS THREAT (pink), NOT NOW (outlined).
struct ActionButton: View {
    let text: String; let onClick: () -> Void
    var style: Btn = .light; var icon: Ic? = nil; var enabled = true

    init(_ text: String, _ onClick: @escaping () -> Void, _ style: Btn = .light, icon: Ic? = nil, enabled: Bool = true) {
        self.text = text; self.onClick = onClick; self.style = style; self.icon = icon; self.enabled = enabled
    }

    var body: some View {
        let (bg, fg): (Color, Color) = switch style {
        case .light: (LightPill, CocoBlack); case .accent: (Accent, TextHi); case .ghost: (.clear, TextHi); case .dark: (Solid, TextHi)
        }
        Button(action: onClick) {
            HStack(spacing: 8) {
                if let icon { Ico(icon, fg, 17) }
                // the frames' caps at 15 pt, −3 % like all text: "MARK AS THREAT" fits in half the width
                Text(text.uppercased()).font(.system(size: 15, weight: .semibold)).tracking(CAPS * 15).foregroundStyle(fg)
                    .lineLimit(1).minimumScaleFactor(0.8)
            }
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, minHeight: 58, maxHeight: 58)
            .background(bg, in: Capsule())
            .overlay { if style == .ghost { Capsule().strokeBorder(Color.white.opacity(0.35), lineWidth: 1.5) } }
            .contentShape(Capsule())
        }
        .buttonStyle(Press()).disabled(!enabled).opacity(enabled ? 1 : 0.45)
    }
}

/// A numbered step: pink disc, title, body (Sweep guide, pairing).
struct StepRow: View {
    let n: String; let title: String; var detail: String? = nil; var disc: Color = Accent; var titleColor: Color = TextHi
    var body: some View {
        HStack(alignment: .top, spacing: 14) {
            Text(n).font(.system(size: 15, weight: .semibold)).foregroundStyle(TextHi)
                .frame(width: 32, height: 32).background(disc, in: Circle())
            VStack(alignment: .leading, spacing: 2) {
                Text(title).tf(19, .medium).foregroundStyle(titleColor).fixedSize(horizontal: false, vertical: true)
                if let detail { Text(detail).ts(.body, TextMid).fixedSize(horizontal: false, vertical: true) }
            }
            Spacer(minLength: 0)
        }
    }
}

/// Dashes for a step count: done white, current white, the rest faint (Sweep guide, Manual check).
struct StepDashes: View {
    let total: Int; let done: Int; var color: Color = TextHi
    var body: some View {
        HStack(spacing: 6) {
            ForEach(0..<total, id: \.self) { i in
                RoundedRectangle(cornerRadius: 2).fill(i < done ? color : Color.white.opacity(0.18)).frame(height: 4)
            }
        }
    }
}

struct Italic: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(text).ts(.bodySmall, TextMid).italic() }
}

/// The frames' bottom sheets: dark, a grab bar, a title, the body, two buttons. Presented with
/// `.d3Sheet` (SheetHost.swift); this is what goes inside.
struct SheetCard<Content: View>: View {
    let content: Content
    init(@ViewBuilder content: () -> Content) { self.content = content() }
    var body: some View {
        VStack(alignment: .leading, spacing: 14) { content }
            .padding(.horizontal, 24).padding(.top, 30).padding(.bottom, 24)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SheetTitle: View {
    let t: String
    init(_ t: String) { self.t = t }
    var body: some View { Text(t).tf(26, .semibold).foregroundStyle(TextHi) }
}

struct SheetBody: View {
    let t: String; var color: Color = TextMid
    init(_ t: String, _ color: Color = TextMid) { self.t = t; self.color = color }
    var body: some View { Text(t).tf(17).foregroundStyle(color).lineSpacing(5).fixedSize(horizontal: false, vertical: true) }
}

/// Caps title, something small on the right (a date, "Step 2 of 4").
struct CardHead: View {
    let left: String; var right: String? = nil; var rightColor: Color = TextMid
    init(_ left: String, _ right: String? = nil, _ rightColor: Color = TextMid) { self.left = left; self.right = right; self.rightColor = rightColor }
    var body: some View {
        HStack {
            Eyebrow(left, TextHi)
            Spacer()
            if let right { Text(right).ts(.bodySmall, rightColor).multilineTextAlignment(.trailing) }
        }
    }
}

/// A small light pill with an icon: "View log →", "Take photo".
struct SmallPill: View {
    let text: String; let ic: Ic; let onClick: () -> Void
    init(_ text: String, _ ic: Ic, _ onClick: @escaping () -> Void) { self.text = text; self.ic = ic; self.onClick = onClick }
    var body: some View {
        HStack(spacing: 8) {
            if ic != .arrow { Ico(ic, TextHi, 16) }
            Text(text).tf(16, .semibold).foregroundStyle(TextHi)
            if ic == .arrow { Ico(ic, TextHi, 16) }
        }
        .padding(.horizontal, 14).padding(.vertical, 8)
        .background(Color.white.opacity(0.14), in: Capsule())
        .tappable(onClick)
    }
}
