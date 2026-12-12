import SwiftUI

// Building blocks shared by the screens, look v2 (Figma slide 2026-11-22): dark frosted
// cards, caps eyebrows, pills, risk badges, list rows. Same components as
// app/…/Ui.kt, restyled.

let CardShape = RoundedRectangle(cornerRadius: 26, style: .continuous)

/// Fixed gaps, like Compose's Spacer(Modifier.height/width): they don't stretch.
struct VGap: View { let h: CGFloat; init(_ h: CGFloat) { self.h = h }; var body: some View { Color.clear.frame(width: 0, height: h) } }
struct HGap: View { let w: CGFloat; init(_ w: CGFloat) { self.w = w }; var body: some View { Color.clear.frame(width: w, height: 0) } }

/// Press feedback for every button and tappable row (apple-design pass, 2026-12-04): the control
/// shrinks a little and dims the moment the finger lands, not on release, so a tap is felt before
/// anything else happens. Large rows shrink less (a 3 % squeeze on a full-width row looks like a
/// jump). With Reduce Motion on, only the dimming stays.
struct Press: ButtonStyle {
    var scale: CGFloat = 0.97
    @Environment(\.accessibilityReduceMotion) private var still
    func makeBody(configuration c: Configuration) -> some View {
        c.label
            .scaleEffect(c.isPressed && !still ? scale : 1)
            .opacity(c.isPressed ? 0.82 : 1)
            .animation(.easeOut(duration: c.isPressed ? 0.08 : 0.18), value: c.isPressed)
    }
}

extension View {
    /// Compose's `clickable`: a plain button around the view when there's an action.
    @ViewBuilder func tappable(_ action: (() -> Void)?, enabled: Bool = true) -> some View {
        if let action {
            Button(action: action) { self.contentShape(Rectangle()) }.buttonStyle(Press(scale: 0.985)).disabled(!enabled)
        } else { self }
    }
}

struct GlassCard<Content: View>: View {
    var fill: Color = Card
    var pad: CGFloat = 16
    let content: Content

    init(fill: Color = Card, pad: CGFloat = 16, @ViewBuilder content: () -> Content) {
        self.fill = fill; self.pad = pad; self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(pad)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: CardShape)
            .overlay(CardShape.stroke(CardEdge, lineWidth: 1))
    }
}

/// "SWEEP GUIDE", "SCANNING WI-FI + BLE": caps, −3 % like all text since 2026-12-01 (was +1.4 pt).
struct Eyebrow: View {
    let text: String; var color: Color = TextLo
    init(_ text: String, _ color: Color = TextLo) { self.text = text; self.color = color }
    var body: some View { Text(text.uppercased()).font(TS.eyebrow.font).tracking(TS.eyebrow.tracking).foregroundStyle(color) }
}

struct Dot: View {
    let color: Color; var size: CGFloat = 8
    init(_ color: Color, _ size: CGFloat = 8) { self.color = color; self.size = size }
    var body: some View { Circle().fill(color).frame(width: size, height: size) }
}

// "● Companion" / "● Searching": the dark header pill
struct StatusChip<Trailing: View>: View {
    let text: String; let color: Color; var onClick: (() -> Void)? = nil
    var fill: Color = Solid
    let trailing: Trailing

    init(_ text: String, _ color: Color, onClick: (() -> Void)? = nil, fill: Color = Solid, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.text = text; self.color = color; self.onClick = onClick; self.fill = fill; self.trailing = trailing()
    }

    var body: some View {
        HStack(spacing: 8) {
            Dot(color)
            // one line: the companion pill now carries the board's name (CompanionPill shortens it)
            Text(text).tf(14, .medium).foregroundStyle(TextHi).lineLimit(1)
            trailing
        }
        .padding(.horizontal, 14).padding(.vertical, 9)
        .background(fill, in: Capsule())
        .tappable(onClick)
    }
}

// A selectable pill: white when chosen, a faint tile otherwise
struct Chip: View {
    let text: String; let selected: Bool; let onClick: () -> Void
    var icon: Ic? = nil; var enabled = true

    init(_ text: String, _ selected: Bool, _ onClick: @escaping () -> Void, icon: Ic? = nil, enabled: Bool = true) {
        self.text = text; self.selected = selected; self.onClick = onClick; self.icon = icon; self.enabled = enabled
    }

    var body: some View {
        let fg = selected ? CocoBlack : enabled ? TextHi : TextLo
        Button(action: onClick) {
            HStack(spacing: 6) {
                if let icon { Ico(icon, fg, 16) }
                Text(text).tf(13, .semibold).foregroundStyle(fg).lineLimit(1)
            }
            .padding(.horizontal, 14).padding(.vertical, 9)
            .background(selected ? LightPill : Tile, in: Capsule())
        }
        .buttonStyle(Press()).disabled(!enabled)
    }
}

// 24 h · 7 days · 30 days · All
struct Segmented: View {
    let options: [String]; let selected: Int; let onSelect: (Int) -> Void
    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { i, o in
                let on = i == selected
                Text(o).tf(15, on ? .semibold : .regular).foregroundStyle(on ? TextHi : TextMid)
                    .frame(maxWidth: .infinity).padding(.vertical, 11)
                    .background(on ? Solid : .clear, in: Capsule())
                    .tappable { onSelect(i) }
            }
        }
        .padding(5).background(Card, in: Capsule())
    }
}

enum Risk {
    case high, medium, low
    var label: String { switch self { case .high: "High"; case .medium: "Medium"; case .low: "Low" } }
    var fg: Color { switch self { case .high: AccentText; case .medium: Warn; case .low: SilverFern } }
    var bg: Color { switch self { case .high: Accent.opacity(0.22); case .medium: Warn.opacity(0.18); case .low: Color.white.opacity(0.08) } }
}

// Rule weight → badge. 70+ is a known camera or a tracker away from its owner,
// 50–69 a camera/tracker maker, 30–49 a weaker lead (placeholder addresses, tags of unknown state).
// Below 30 nothing is shown outside debug (same threshold as VENDOR_ALERT_PCT on the board).
func riskOf(_ weight: Int) -> Risk { weight >= 70 ? .high : weight >= 50 ? .medium : .low }

struct RiskBadge: View {
    let r: Risk
    init(_ r: Risk) { self.r = r }
    var body: some View {
        // never shrinks: next to a long name it was squeezed into one letter per line (break-ui, 2026-12-04)
        Text(r.label.uppercased()).font(.system(size: 11, weight: .bold)).tracking(CAPS * 11).foregroundStyle(r.fg)
            .lineLimit(1).fixedSize()
            .padding(.horizontal, 10).padding(.vertical, 5).background(r.bg, in: Capsule())
    }
}

enum PillStyle { case solid, light, accent, ghost }

struct PillButton: View {
    let text: String; let onClick: () -> Void
    var wide = false; var style: PillStyle = .solid
    var icon: Ic? = nil; var trailing: Ic? = nil; var enabled = true; var caps = false

    init(_ text: String, _ onClick: @escaping () -> Void, wide: Bool = false, style: PillStyle = .solid,
         icon: Ic? = nil, trailing: Ic? = nil, enabled: Bool = true, caps: Bool = false) {
        self.text = text; self.onClick = onClick; self.wide = wide; self.style = style
        self.icon = icon; self.trailing = trailing; self.enabled = enabled; self.caps = caps
    }

    var body: some View {
        let fg: Color = style == .light ? CocoBlack : TextHi
        let bg: Color = switch style { case .solid: Solid; case .light: LightPill; case .accent: Accent; case .ghost: Tile }
        Button(action: onClick) {
            HStack(spacing: 0) {
                if let icon { Ico(icon, fg, 18); HGap(10) }
                Text(caps ? text.uppercased() : text).font(.system(size: 16, weight: .semibold)).tracking(caps ? CAPS * 16 : TIGHT * 16)   // caps spaced out (2026-12-04)
                    .foregroundStyle(fg).lineLimit(1).minimumScaleFactor(0.8)
                if let trailing { if wide { Spacer(minLength: 8) } else { HGap(10) }; Ico(trailing, fg, 18) }
            }
            .padding(.horizontal, 22)
            .frame(maxWidth: wide ? .infinity : nil, minHeight: 50, maxHeight: 50)
            .background(bg, in: Capsule())
            .contentShape(Capsule())
        }
        .buttonStyle(Press()).disabled(!enabled).opacity(enabled ? 1 : 0.45)
    }
}

// Icon tile: a circle on rows, a rounded square on settings rows
struct IconCircle: View {
    let ic: Ic; var bg: Color = Tile; var tint: Color = TextHi; var size: CGFloat = 40; var square = false
    init(_ ic: Ic, _ bg: Color = Tile, _ tint: Color = TextHi, _ size: CGFloat = 40, square: Bool = false) {
        self.ic = ic; self.bg = bg; self.tint = tint; self.size = size; self.square = square
    }
    var body: some View {
        ZStack {
            if square { RoundedRectangle(cornerRadius: size * 0.28, style: .continuous).fill(bg) } else { Circle().fill(bg) }
            Ico(ic, tint, size * 0.5)
        }
        .frame(width: size, height: size)
    }
}

// Log / contact / settings row: icon · title + subtitle · something on the right
struct RowItem<Trailing: View>: View {
    let ic: Ic; let title: String; let subtitle: String
    var onClick: (() -> Void)? = nil; var titleColor: Color = TextHi
    var iconBg: Color = Tile; var iconTint: Color = TextHi; var square = false
    var onLongClick: (() -> Void)? = nil        // e.g. "this is mine" on the Sweep list
    var onConfirm: (() -> Void)? = nil          // "Confirm it's a camera" (Wi-Fi leads)
    let trailing: Trailing

    init(_ ic: Ic, _ title: String, _ subtitle: String, onClick: (() -> Void)? = nil, titleColor: Color = TextHi,
         iconBg: Color = Tile, iconTint: Color = TextHi, square: Bool = false, onLongClick: (() -> Void)? = nil,
         onConfirm: (() -> Void)? = nil, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.ic = ic; self.title = title; self.subtitle = subtitle; self.onClick = onClick; self.titleColor = titleColor
        self.iconBg = iconBg; self.iconTint = iconTint; self.square = square; self.onLongClick = onLongClick
        self.onConfirm = onConfirm; self.trailing = trailing()
    }

    var body: some View {
        HStack(spacing: 12) {
            IconCircle(ic, iconBg, iconTint, square: square)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).tf(17, .medium).foregroundStyle(titleColor)
                Text(subtitle).ts(.bodySmall)
            }
            Spacer(minLength: 0)
            trailing
        }
        .padding(.vertical, 11)
        .tappable(onClick)
        // iOS's own long-press pattern (a plain gesture would also fire the tap)
        .contextMenu {
            if let onConfirm { Button("Confirm it's a camera", systemImage: "flashlight.on.fill", action: onConfirm) }
            if let onLongClick { Button("This is mine", systemImage: "person.crop.circle.badge.checkmark", action: onLongClick) }
        }
    }
}

/// SwiftUI's Toggle in the app's colours (named apart from SwiftUI.Toggle).
struct PToggle: View {
    let on: Bool; let onChange: (Bool) -> Void; var enabled = true
    init(_ on: Bool, _ onChange: @escaping (Bool) -> Void, enabled: Bool = true) { self.on = on; self.onChange = onChange; self.enabled = enabled }
    var body: some View {
        Toggle("", isOn: Binding(get: { on }, set: onChange)).labelsHidden().tint(Accent).disabled(!enabled)
    }
}

/// 1 pt rule between rows.
struct HLine: View { var body: some View { Rectangle().fill(Rule).frame(height: 1) } }

struct Chevron: View { var body: some View { Ico(.chevron, TextMid, 18) } }

func rssiPct(_ r: Int) -> CGFloat { min(1, max(0, CGFloat(r + 90) / 60)) }   // -90 empty .. -30 full, as on the board

func ago(_ ms: Int64) -> String {
    if ms <= 0 { return "never" }
    let s = (nowMs() - ms) / 1000
    switch s {
    case ..<3: return "just now"
    case ..<60: return "\(s) s ago"
    case ..<3600: return "\(s / 60) min ago"
    default: return "\(s / 3600) h ago"
    }
}

func f1(_ v: Float) -> String { String(format: "%.1f", v) }
