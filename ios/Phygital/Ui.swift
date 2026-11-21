import SwiftUI

// Building blocks shared by the screens, matching the Figma component sheet and
// app/…/Ui.kt: frosted cards, eyebrow labels, pills, risk badges, list rows.

let CardShape = RoundedRectangle(cornerRadius: 22, style: .continuous)

/// Fixed gaps, like Compose's Spacer(Modifier.height/width): they don't stretch.
struct VGap: View { let h: CGFloat; init(_ h: CGFloat) { self.h = h }; var body: some View { Color.clear.frame(width: 0, height: h) } }
struct HGap: View { let w: CGFloat; init(_ w: CGFloat) { self.w = w }; var body: some View { Color.clear.frame(width: w, height: 0) } }

extension View {
    /// Compose's `clickable`: a plain button around the view when there's an action.
    @ViewBuilder func tappable(_ action: (() -> Void)?, enabled: Bool = true) -> some View {
        if let action {
            Button(action: action) { self.contentShape(Rectangle()) }.buttonStyle(.plain).disabled(!enabled)
        } else { self }
    }
}

struct GlassCard<Content: View>: View {
    var fill: Color = Glass
    var pad: CGFloat = 16
    let content: Content

    init(fill: Color = Glass, pad: CGFloat = 16, @ViewBuilder content: () -> Content) {
        self.fill = fill; self.pad = pad; self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .padding(pad)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(fill, in: CardShape)
            .overlay(CardShape.stroke(GlassEdge, lineWidth: 1))
    }
}

struct Eyebrow: View {
    let text: String; var color: Color = Slate
    init(_ text: String, _ color: Color = Slate) { self.text = text; self.color = color }
    var body: some View { Text(text).font(TS.eyebrow.font).tracking(0.2).foregroundStyle(color) }
}

struct Dot: View {
    let color: Color; var size: CGFloat = 8
    init(_ color: Color, _ size: CGFloat = 8) { self.color = color; self.size = size }
    var body: some View { Circle().fill(color).frame(width: size, height: size) }
}

// "● Connected" / "● Searching…": a status pill
struct StatusChip<Trailing: View>: View {
    let text: String; let color: Color; var onClick: (() -> Void)? = nil
    let trailing: Trailing

    init(_ text: String, _ color: Color, onClick: (() -> Void)? = nil, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.text = text; self.color = color; self.onClick = onClick; self.trailing = trailing()
    }

    var body: some View {
        HStack(spacing: 7) {
            Dot(color)
            Text(text).font(.system(size: 13, weight: .medium)).foregroundStyle(Navy)
            trailing
        }
        .padding(.horizontal, 12).padding(.vertical, 7)
        .background(Glass, in: Capsule()).overlay(Capsule().stroke(GlassEdge, lineWidth: 1))
        .tappable(onClick)
    }
}

// A selectable pill: filled navy when chosen
struct Chip: View {
    let text: String; let selected: Bool; let onClick: () -> Void
    var icon: Ic? = nil; var enabled = true

    init(_ text: String, _ selected: Bool, _ onClick: @escaping () -> Void, icon: Ic? = nil, enabled: Bool = true) {
        self.text = text; self.selected = selected; self.onClick = onClick; self.icon = icon; self.enabled = enabled
    }

    var body: some View {
        let fg = selected ? Paper : enabled ? Navy : Faint
        Button(action: onClick) {
            HStack(spacing: 6) {
                if let icon { Ico(icon, fg, 16) }
                Text(text).font(.system(size: 13, weight: .semibold)).foregroundStyle(fg).lineLimit(1)
            }
            .padding(.horizontal, 14).padding(.vertical, 9)
            .background(selected ? Navy : Glass, in: Capsule())
            .overlay(Capsule().stroke(selected ? Navy : GlassEdge, lineWidth: 1))
        }
        .buttonStyle(.plain).disabled(!enabled)
    }
}

// 24 h · 7 days · 30 days · All
struct Segmented: View {
    let options: [String]; let selected: Int; let onSelect: (Int) -> Void
    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { i, o in
                let on = i == selected
                Text(o).font(.system(size: 13, weight: on ? .bold : .medium)).foregroundStyle(on ? Paper : Slate)
                    .frame(maxWidth: .infinity).padding(.vertical, 9)
                    .background(on ? Navy : .clear, in: Capsule())
                    .tappable { onSelect(i) }
            }
        }
        .padding(4).background(Glass, in: Capsule()).overlay(Capsule().stroke(GlassEdge, lineWidth: 1))
    }
}

enum Risk {
    case high, medium, low
    var label: String { switch self { case .high: "High"; case .medium: "Medium"; case .low: "Low" } }
    var fg: Color { switch self { case .high: Ember; case .medium: Amber; case .low: Slate } }
    var bg: Color { switch self { case .high: EmberSoft; case .medium: Color(hex: 0xFFF0CC); case .low: Tint } }
}

// Rule weight → badge. 70+ is a known camera or a tracker away from its owner,
// 50–69 a camera/tracker maker, 30–49 a weaker lead (placeholder addresses, tags of unknown state).
// Below 30 nothing is shown outside debug (same threshold as VENDOR_ALERT_PCT on the board).
func riskOf(_ weight: Int) -> Risk { weight >= 70 ? .high : weight >= 50 ? .medium : .low }

struct RiskBadge: View {
    let r: Risk
    init(_ r: Risk) { self.r = r }
    var body: some View {
        Text(r.label).font(.system(size: 11, weight: .bold)).tracking(0.2).foregroundStyle(r.fg)
            .padding(.horizontal, 9).padding(.vertical, 4).background(r.bg, in: Capsule())
    }
}

struct PillButton: View {
    let text: String; let onClick: () -> Void
    var wide = false; var filled = true; var color: Color = NavyDeep
    var icon: Ic? = nil; var trailing: Ic? = nil; var enabled = true

    init(_ text: String, _ onClick: @escaping () -> Void, wide: Bool = false, filled: Bool = true, color: Color = NavyDeep,
         icon: Ic? = nil, trailing: Ic? = nil, enabled: Bool = true) {
        self.text = text; self.onClick = onClick; self.wide = wide; self.filled = filled; self.color = color
        self.icon = icon; self.trailing = trailing; self.enabled = enabled
    }

    var body: some View {
        let fg = filled ? Paper : color
        Button(action: onClick) {
            HStack(spacing: 0) {
                if let icon { Ico(icon, fg, 18); HGap(10) }
                Text(text).font(.system(size: 15, weight: .bold)).tracking(0.2).foregroundStyle(fg).lineLimit(1).minimumScaleFactor(0.8)
                if let trailing { Spacer(minLength: 8); Ico(trailing, fg, 18) }
            }
            .padding(.horizontal, 22)
            .frame(maxWidth: wide ? .infinity : nil, minHeight: 52, maxHeight: 52)
            .background(filled ? color : Glass, in: Capsule())
            .overlay(Capsule().stroke(filled ? color : GlassEdge, lineWidth: 1))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain).disabled(!enabled).opacity(enabled ? 1 : 0.5)
    }
}

// Icon tile: a circle on log rows, a rounded square on settings rows and tool cards
struct IconCircle: View {
    let ic: Ic; var bg: Color = Tint; var tint: Color = Navy; var size: CGFloat = 40; var square = false
    init(_ ic: Ic, _ bg: Color = Tint, _ tint: Color = Navy, _ size: CGFloat = 40, square: Bool = false) {
        self.ic = ic; self.bg = bg; self.tint = tint; self.size = size; self.square = square
    }
    var body: some View {
        ZStack {
            if square { RoundedRectangle(cornerRadius: size * 0.3, style: .continuous).fill(bg) } else { Circle().fill(bg) }
            Ico(ic, tint, size * 0.5)
        }
        .frame(width: size, height: size)
    }
}

// Log / contact / settings row: icon · title + subtitle · something on the right
struct RowItem<Trailing: View>: View {
    let ic: Ic; let title: String; let subtitle: String
    var onClick: (() -> Void)? = nil; var titleColor: Color = Navy
    var iconBg: Color = Tint; var iconTint: Color = Navy; var square = false
    let trailing: Trailing

    init(_ ic: Ic, _ title: String, _ subtitle: String, onClick: (() -> Void)? = nil, titleColor: Color = Navy,
         iconBg: Color = Tint, iconTint: Color = Navy, square: Bool = false, @ViewBuilder trailing: () -> Trailing = { EmptyView() }) {
        self.ic = ic; self.title = title; self.subtitle = subtitle; self.onClick = onClick; self.titleColor = titleColor
        self.iconBg = iconBg; self.iconTint = iconTint; self.square = square; self.trailing = trailing()
    }

    var body: some View {
        HStack(spacing: 12) {
            IconCircle(ic, iconBg, iconTint, square: square)
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.system(size: 15, weight: .semibold)).foregroundStyle(titleColor)
                Text(subtitle).ts(.bodySmall)
            }
            Spacer(minLength: 0)
            trailing
        }
        .padding(.vertical, 10)
        .tappable(onClick)
    }
}

/// SwiftUI's Toggle in the app's colours (named apart from SwiftUI.Toggle).
struct PToggle: View {
    let on: Bool; let onChange: (Bool) -> Void; var enabled = true
    init(_ on: Bool, _ onChange: @escaping (Bool) -> Void, enabled: Bool = true) { self.on = on; self.onChange = onChange; self.enabled = enabled }
    var body: some View {
        Toggle("", isOn: Binding(get: { on }, set: onChange)).labelsHidden().tint(Navy).disabled(!enabled)
    }
}

/// 1 pt rule between rows (SwiftUI.Divider has the system grey).
struct HLine: View { var body: some View { Rectangle().fill(Line).frame(height: 1) } }

struct Chevron: View { var body: some View { Ico(.chevron, Faint, 16) } }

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
