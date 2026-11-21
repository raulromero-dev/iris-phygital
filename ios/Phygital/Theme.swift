import SwiftUI

// Palette from the Figma "UI Iteration · Draft v1" screens (2026-11-19), same values as
// app/…/Theme.kt: navy ink on a warm-to-cool gradient (ember top-left, pale sky
// bottom-right), frosted white cards, ember for anything alarming, leaf green for "connected".
extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255, opacity: alpha)
    }
}

let Navy = Color(hex: 0x0E2A5A)
let NavyDeep = Color(hex: 0x0B2250)
let Ember = Color(hex: 0xE8431F)
let Peach = Color(hex: 0xF6A77B)
let Cream = Color(hex: 0xFDF3EA)
let Mist = Color(hex: 0xF2F7FD)
let SkyPale = Color(hex: 0xDCEBFB)
let Sky = Color(hex: 0x2E7BE6)
let Leaf = Color(hex: 0x2DA66B)
let Amber = Color(hex: 0xC98A1C)
let Slate = Color(hex: 0x5B6B85)
let Faint = Color(hex: 0x8A97AD)
let Line = Color(hex: 0xD9E2EF)
let Glass = Color.white.opacity(0.85)       // card fill: white at 85 %
let GlassEdge = Color.white.opacity(0.70)
let Paper = Color.white
let Tint = Color(hex: 0xE6EDF7)             // soft navy tile behind icons
let EmberSoft = Color(hex: 0xFFE0D9)

// Type scale of the Compose theme (sp → pt one to one).
enum TS {
    case display, headline, titleLarge, titleMedium, body, bodySmall, eyebrow, label

    var font: Font {
        switch self {
        case .display: return .system(size: 34, weight: .semibold)
        case .headline: return .system(size: 28, weight: .semibold)
        case .titleLarge: return .system(size: 22, weight: .semibold)
        case .titleMedium: return .system(size: 17, weight: .semibold)
        case .body: return .system(size: 15)
        case .bodySmall: return .system(size: 13)
        case .eyebrow: return .system(size: 12, weight: .semibold)
        case .label: return .system(size: 12, weight: .medium)
        }
    }

    var color: Color {
        switch self {
        case .bodySmall, .eyebrow: return Slate
        case .label: return Faint
        default: return Navy
        }
    }
}

extension View {
    /// Text style + colour in one call; pass a colour to override the style's default.
    func ts(_ s: TS, _ c: Color? = nil) -> some View { font(s.font).foregroundStyle(c ?? s.color) }
}

// The gradient page background: an ember glow top-left (stronger when something was
// found), a sky glow bottom-right, mist in between.
struct Backdrop<Content: View>: View {
    var alert = false
    let content: Content

    init(alert: Bool = false, @ViewBuilder content: () -> Content) { self.alert = alert; self.content = content() }

    var body: some View {
        ZStack {
            GeometryReader { g in
                let w = g.size.width
                ZStack {
                    LinearGradient(stops: [.init(color: Cream, location: 0), .init(color: Mist, location: 0.5), .init(color: SkyPale, location: 1)],
                                   startPoint: .top, endPoint: .bottom)
                    RadialGradient(colors: [Ember.opacity(alert ? 0.9 : 0.6), Peach.opacity(0.45), .clear],
                                   center: UnitPoint(x: 0.1, y: 0.02), startRadius: 0, endRadius: w * 1.05)
                    RadialGradient(colors: [Sky.opacity(0.35), .clear],
                                   center: UnitPoint(x: 0.95, y: 1.02), startRadius: 0, endRadius: w * 0.9)
                }
            }
            .ignoresSafeArea()
            content
        }
    }
}
