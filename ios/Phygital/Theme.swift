import SwiftUI
import UIKit

// Look v2 (Figma slide, 2026-11-22; exports in "Studio/Phygital/Design"): a grainy
// pink-to-bottle-green backdrop, dark frosted cards with white text, Heather Berry pink
// for anything that needs a look. Android has the same look since 2026-11-30 (app/…/Theme.kt,
// same palette names and values): change a colour in both.
extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255, opacity: alpha)
    }
}

// ---- palette slide (names as on the slide)
let CocoBlack = Color(hex: 0x1B1E18)
let BottleGreen = Color(hex: 0x343D37)
let SiberianGreen = Color(hex: 0x505E57)
let MummysTomb = Color(hex: 0x828E84)
let HeatherBerry = Color(hex: 0xE4557E)
let Wineberry = Color(hex: 0x7E1836)
let SilverFern = Color(hex: 0x889483)
let DeepPine = Color(hex: 0x404C36)
let VintageOrchid = Color(hex: 0xB65784)

// ---- roles. Text on the dark cards is white; text on the pink top of the page is Coco's Black.
let TextHi = Color.white
let TextMid = Color.white.opacity(0.72)
let TextLo = Color.white.opacity(0.50)
let HeadInk = CocoBlack                       // page titles and eyebrows (on the light pink top)
let HeadInkSoft = CocoBlack.opacity(0.72)
let Accent = HeatherBerry                     // risk, the active step, rings
let AccentText = Color(hex: 0xFF8DAE)         // pink text on dark cards: Heather Berry is too dark for small text there
let Card = Color.black.opacity(0.34)          // dark frosted card
let CardEdge = Color.white.opacity(0.07)
let Tile = Color.white.opacity(0.10)          // icon circles, unselected pills
let Rule = Color.white.opacity(0.14)
let Solid = Color(hex: 0x231D20)              // flower centre, "CALL 911", "EXPORT REPORT", header pill
let Good = Color(hex: 0x4CC38A)               // connected
let Warn = Color(hex: 0xE9B44C)               // medium risk, searching
let TabBg = Color(hex: 0x060A08)
let LightPill = Color.white.opacity(0.92)     // "Find device" / "Unpair" style buttons

/// Letter spacing as a share of the font size. Raul set −3 % on all text, caps included, on
/// 2026-12-01; on the iPhone Aaron preferred the old look (2026-12-04), so here regular text has
/// the system font's own spacing again and caps are spaced out (~8 %, as the 1.2–1.4 pt before).
/// Android (Theme.kt) keeps −3 %. Use `.tracking(TIGHT * size)` / `.tracking(CAPS * size)`, or
/// `.ts()` / `.tf()`, which apply it.
let TIGHT: CGFloat = 0
let CAPS: CGFloat = 0.08

// Type scale (pt). The design's titles are a medium-weight geometric sans; SF at .medium is close.
enum TS {
    case display, headline, titleLarge, titleMedium, body, bodySmall, eyebrow, label

    var font: Font {
        switch self {
        case .display: return .system(size: 40, weight: .medium)
        case .headline: return .system(size: 34, weight: .medium)
        case .titleLarge: return .system(size: 22, weight: .medium)
        case .titleMedium: return .system(size: 17, weight: .medium)
        case .body: return .system(size: 15)
        case .bodySmall: return .system(size: 14)
        case .eyebrow: return .system(size: 12, weight: .semibold)
        case .label: return .system(size: 12, weight: .medium)
        }
    }

    var color: Color {
        switch self {
        case .bodySmall: return TextMid
        case .label, .eyebrow: return TextLo
        default: return TextHi
        }
    }

    var size: CGFloat {
        switch self {
        case .display: return 40
        case .headline: return 34
        case .titleLarge: return 22
        case .titleMedium: return 17
        case .body: return 15
        case .bodySmall: return 14
        case .eyebrow, .label: return 12
        }
    }

    // The caps eyebrow is spaced out (1.4 pt, as before 2026-12-01); other styles use TIGHT.
    var tracking: CGFloat { self == .eyebrow ? 1.4 : TIGHT * size }
}

extension View {
    /// Text style + colour in one call; pass a colour to override the style's default.
    func ts(_ s: TS, _ c: Color? = nil) -> some View { font(s.font).tracking(s.tracking).foregroundStyle(c ?? s.color) }

    /// A one-off size outside the type scale, with the same TIGHT tracking (Draft 3, 2026-12-01):
    /// Compose gives every Text the theme's tight spacing, so sizes set by hand get it there too.
    func tf(_ size: CGFloat, _ weight: Font.Weight = .regular) -> some View {
        font(.system(size: size, weight: weight)).tracking(TIGHT * size)
    }
}

/// Film grain over the gradient, as in the design. Made once (a 160 px tile of random
/// grey), then tiled; costs nothing per frame.
private let grainTile: UIImage = {
    let n = 160
    var px = [UInt8](repeating: 0, count: n * n * 4)
    var seed: UInt32 = 0x9E3779B9
    for i in 0..<(n * n) {
        seed = seed &* 1664525 &+ 1013904223          // tiny LCG: same grain every launch
        let v = UInt8(truncatingIfNeeded: seed >> 24)
        px[i * 4] = v; px[i * 4 + 1] = v; px[i * 4 + 2] = v; px[i * 4 + 3] = 255
    }
    let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                        space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    return UIImage(cgImage: ctx.makeImage()!, scale: 2, orientation: .up)
}()

// The page background: light pink at the top, a magenta glow on the left, mint on the
// right, falling to deep bottle green at the bottom, with grain. `alert` warms the
// pink glow when something was found.
struct Backdrop<Content: View>: View {
    var alert = false
    let content: Content

    init(alert: Bool = false, @ViewBuilder content: () -> Content) { self.alert = alert; self.content = content() }

    var body: some View {
        ZStack {
            GeometryReader { g in
                let w = g.size.width
                ZStack {
                    LinearGradient(stops: [.init(color: Color(hex: 0xEBA9C7), location: 0),
                                           .init(color: Color(hex: 0x8C7880), location: 0.42),
                                           .init(color: Color(hex: 0x2C5442), location: 0.68),
                                           .init(color: Color(hex: 0x0C2418), location: 1)],
                                   startPoint: .top, endPoint: .bottom)
                    RadialGradient(colors: [Color(hex: 0xFFC9E0).opacity(0.95), .clear],
                                   center: UnitPoint(x: 0.35, y: 0.0), startRadius: 0, endRadius: w * 0.95)
                    RadialGradient(colors: [Color(hex: 0xC8447F).opacity(alert ? 0.95 : 0.8), .clear],
                                   center: UnitPoint(x: 0.0, y: 0.42), startRadius: 0, endRadius: w * 0.75)
                    RadialGradient(colors: [Color(hex: 0x86C6A4).opacity(0.75), .clear],
                                   center: UnitPoint(x: 1.0, y: 0.45), startRadius: 0, endRadius: w * 0.7)
                    RadialGradient(colors: [Color(hex: 0x0E3523).opacity(0.9), .clear],
                                   center: UnitPoint(x: 0.3, y: 1.0), startRadius: 0, endRadius: w * 1.0)
                    Image(uiImage: grainTile).resizable(resizingMode: .tile)
                        .blendMode(.overlay).opacity(0.16)
                }
            }
            .ignoresSafeArea()
            content
        }
    }
}
