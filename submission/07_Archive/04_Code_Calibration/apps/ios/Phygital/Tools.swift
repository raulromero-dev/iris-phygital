import SwiftUI
import ImageIO
import UniformTypeIdentifiers

// The device's thermal view (Draft 3 02.6-manual-check-thermal*, 2026-12-01). Full screen, dark, no tab
// bar. A warm spot is a lead, a place to look, never proof. IR glint (02.6-manual-check-ir*) was built the
// same day and removed at Raul's request (2026-12-01). Port of app/…/Tools.kt.

// ---------------------------------------------------------------- shared chrome
private struct ToolTop<Right: View>: View {
    let title: String; let onBack: () -> Void; let right: Right
    init(_ title: String, onBack: @escaping () -> Void, @ViewBuilder right: () -> Right) { self.title = title; self.onBack = onBack; self.right = right() }
    var body: some View {
        HStack {
            Ico(.backChev, TextHi, 22, stroke: 2.2).frame(width: 52, height: 52).background(Color.black.opacity(0.45), in: Circle()).tappable(onBack)
            Spacer()
            HStack(spacing: 10) {
                Dot(Accent, 9)
                Text(title).tf(19, .semibold).foregroundStyle(TextHi)
            }
            .padding(.horizontal, 18).padding(.vertical, 12).background(Color.black.opacity(0.45), in: Capsule())
            Spacer()
            right.frame(width: 52, height: 52)
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
    }
}

private struct Crosshair: View {
    var body: some View {
        Canvas { ctx, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2), l = size.width / 2
            ctx.fill(Path(ellipseIn: CGRect(x: c.x - 1.5, y: c.y - 1.5, width: 3, height: 3)), with: .color(.white))
            for (dx, dy) in [(1.0, 0.0), (-1.0, 0.0), (0.0, 1.0), (0.0, -1.0)] {
                var p = Path()
                p.move(to: CGPoint(x: c.x + dx * l * 0.35, y: c.y + dy * l * 0.35)); p.addLine(to: CGPoint(x: c.x + dx * l, y: c.y + dy * l))
                ctx.stroke(p, with: .color(.white), lineWidth: 1.2)
            }
        }
        .frame(width: 64, height: 64)
        .allowsHitTesting(false)
    }
}

private struct ToolPanel: View {
    let ic: Ic; let title: String; let text: String; let primary: String
    let onPrimary: () -> Void; let onOff: () -> Void; var primaryEnabled = true
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(alignment: .top, spacing: 14) {
                Ico(ic, TextHi, 24).frame(width: 48, height: 48).background(Accent, in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).tf(20, .medium).foregroundStyle(TextHi)
                    Text(text).ts(.body, TextMid).fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 12) {
                ActionButton("Turn off", onOff, .ghost)
                ActionButton(primary, onPrimary, .light, icon: .camera, enabled: primaryEnabled)
            }
        }
        .padding(18)
        .background(Color(hex: 0x1B1D1A, alpha: 0.9), in: CardShape)
        .padding(16)
    }
}

// ---------------------------------------------------------------- thermal
/// Dark → wine → rose → white, as the frame draws warmth. RGBA bytes.
private func thermalColor(_ t: Float) -> (UInt8, UInt8, UInt8) {
    // the board's ramp, cold end a visible dark green, not black (Raul, 2026-12-01); same as Tools.kt
    let stops: [(Float, UInt32)] = [(0, 0x12301F), (0.35, 0x3C5548), (0.62, 0x8F2A48), (0.84, 0xE4557D), (1, 0xFFE6EE)]
    let x = min(1, max(0, t))
    for i in 1..<stops.count where x <= stops[i].0 {
        let (a, ca) = stops[i - 1], (b, cb) = stops[i], f = (x - a) / (b - a)
        func mix(_ s: UInt32) -> UInt8 {
            let p = Float((ca >> s) & 0xFF), q = Float((cb >> s) & 0xFF)
            return UInt8(max(0, min(255, p + (q - p) * f)))
        }
        return (mix(16), mix(8), mix(0))
    }
    return (255, 255, 255)
}

/// The companion's 32×24 heat frame as an image, upscaled 8× the way the board's screen does it
/// (`renderHeatImage` in tft_ui.h): the temperatures are blended (bilinear), then coloured.
/// Until 2026-12-04 the 32×24 colours were drawn and iOS smoothed the picture, about 12× on a
/// phone: very blurry, and blending green with rose made browns that are not on the ramp.
func thermalImage(_ f: [Float]) -> CGImage? {
    guard f.count == W * H, let lo = f.min(), let hi = f.max() else { return nil }
    let span = max(hi - lo, 6)                       // 6 °C at least, as on the board: a flat room stays in the greens
    let k = 8, ow = W * k, oh = H * k
    var px = [UInt8](repeating: 255, count: ow * oh * 4)
    for oy in 0..<oh {
        let v = min(max((Float(oy) + 0.5) / Float(k) - 0.5, 0), Float(H - 1))
        let y0 = Int(v), y1 = min(y0 + 1, H - 1), fy = v - Float(y0)
        for ox in 0..<ow {
            let u = min(max((Float(ox) + 0.5) / Float(k) - 0.5, 0), Float(W - 1))
            let x0 = Int(u), x1 = min(x0 + 1, W - 1), fx = u - Float(x0)
            let t = (f[y0 * W + x0] * (1 - fx) + f[y0 * W + x1] * fx) * (1 - fy)
                  + (f[y1 * W + x0] * (1 - fx) + f[y1 * W + x1] * fx) * fy
            let (r, g, b) = thermalColor((t - lo) / span)
            let i = (oy * ow + ox) * 4
            px[i] = r; px[i + 1] = g; px[i + 2] = b
        }
    }
    guard let ctx = CGContext(data: &px, width: ow, height: oh, bitsPerComponent: 8, bytesPerRow: ow * 4,
                              space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
    return ctx.makeImage()
}

/// Scales an image and writes it as a JPEG (ImageIO: no UIKit, so the render harness runs it too).
@discardableResult
func writeJPEG(_ img: CGImage, to url: URL, width: Int, height: Int) -> Bool {
    guard let ctx = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                              space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
    ctx.interpolationQuality = .high
    ctx.draw(img, in: CGRect(x: 0, y: 0, width: width, height: height))
    guard let scaled = ctx.makeImage(),
          let dest = CGImageDestinationCreateWithURL(url as CFURL, UTType.jpeg.identifier as CFString, 1, nil) else { return false }
    CGImageDestinationAddImage(dest, scaled, [kCGImageDestinationLossyCompressionQuality: 0.9] as CFDictionary)
    return CGImageDestinationFinalize(dest)
}

struct HeatScreen: View {
    let onBack: () -> Void
    var onPair: () -> Void = {}
    var onCompanion: () -> Void = {}
    @State private var saved = false

    // A normal page again (2026-12-04, port of Android 89d8ab1): the immersive full-screen view of
    // 2026-12-01 cropped the frame and blurred it into a green wash on the phone ("it's a mess").
    // The whole 4:3 frame sits in a card, as the detectors see it, with the detector's spot circled.
    var body: some View {
        let s = AppState.shared, det = s.det
        let level = det?.heat ?? 0
        Page(alert: level >= 1) {
            Header("Companion · thermal", "Thermal", onBack: onBack) {
                DevicePill(onPair: onPair, onOpen: onCompanion)
            }
            GlassCard(pad: 16) {
                CardHead("Heat", level == 2 ? "Warm spot · strong" : level == 1 ? "Warm spot" : (s.frame == nil ? nil : "Nothing warm"),
                         level >= 1 ? AccentText : TextMid)
                VGap(12)
                if let f = s.shown, let img = thermalImage(f) {
                    GeometryReader { g in
                        let scale = g.size.width / CGFloat(W)
                        ZStack(alignment: .topLeading) {
                            Image(decorative: img, scale: 1).resizable().interpolation(.high)
                                .frame(width: g.size.width, height: g.size.height)
                            if let d = det, d.x >= 0, nowMs() - d.at < 3000 {
                                let r = scale * 2.2
                                Circle().stroke(Color.white, lineWidth: 2.5).frame(width: 2 * r, height: 2 * r)
                                    .offset(x: (CGFloat(d.x) + 0.5) * scale - r, y: (CGFloat(d.y) + 0.5) * scale - r)
                            }
                        }
                    }
                    .aspectRatio(CGFloat(W) / CGFloat(H), contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    VGap(10)
                    HStack {
                        if let d = det, d.x >= 0 { Text("+\(f1(d.dc)) °C").ts(.body) }
                        Spacer()
                        Text("\(f1(f.min() ?? 0))° – \(f1(f.max() ?? 0))°").ts(.label)
                    }
                    if s.debug {
                        HStack(spacing: 14) {
                            Flag("R", det?.r); Flag("A", det?.a); Flag("S", det.flatMap { $0.s })
                            Text("\(f1(s.fps)) fps").ts(.label)
                        }
                        .padding(.top, 6)
                    }
                } else {
                    Text(s.status?.thermal == false ? "The device has no thermal camera." : "Waiting for the device's heat camera…")
                        .ts(.bodySmall).padding(.vertical, 24)
                }
            }
            PillButton(saved ? "Saved to your Log" : "Save spot", save, wide: true, style: .light, icon: .camera,
                       enabled: s.frame != nil)
            Text("A warm spot is a place to look, not proof. Small warm spots in odd places can be electronics.")
                .ts(.label).padding(.horizontal, 6)
        }
    }

    /// Save spot: a 640×480 snapshot of the frame into the Log (photos/), as its own entry.
    private func save() {
        let s = AppState.shared
        guard let f = s.shown, let img = thermalImage(f) else { return }
        let name = "thermal-\(nowMs()).jpg"
        let level = s.det?.heat ?? 0
        writeJPEG(img, to: EvidenceLog.shared.photoFile(name), width: 640, height: 480)
        EvidenceLog.shared.addFinding(kind: "heat", name: level >= 1 ? "Warm spot · +\(f1(s.det?.dc ?? 0)) °C" : "Thermal snapshot",
                                      photo: name, room: s.room)
        saved = true
    }
}

/// A photo goes to the Locate target's latest Log entry when there is one, else to its own entry.
func attachPhoto(_ name: String, _ findingName: String) {
    let s = AppState.shared
    let mac = s.status.flatMap { $0.mac.isEmpty || $0.mac == "-" ? nil : $0.mac }
    if let mac, let e = EvidenceLog.shared.latestFor(mac) { EvidenceLog.shared.update(e) { $0.photos.append(name) } }
    else { EvidenceLog.shared.addFinding(kind: "photo", name: findingName, photo: name, room: s.room) }
}

/// The photo files of an entry, for display and export.
func photoFiles(_ e: Entry) -> [URL] {
    e.photos.map { EvidenceLog.shared.photoFile($0) }.filter { FileManager.default.fileExists(atPath: $0.path) }
}

/// A downsampled image of a saved photo (ImageIO, so it works the same in the render harness).
func photoThumb(_ url: URL, _ maxPx: Int) -> CGImage? {
    guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
    return CGImageSourceCreateThumbnailAtIndex(src, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true,
        kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: maxPx] as CFDictionary)
}
