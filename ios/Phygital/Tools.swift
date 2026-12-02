import SwiftUI
import ImageIO
import UniformTypeIdentifiers

// The phone and device tools of Draft 3 (2026-12-01): Thermal (02.6-manual-check-thermal*) and IR glint
// (02.6-manual-check-ir*). Full screen, dark, no tab bar. Both are leads: a warm spot or a bright
// pinpoint is a place to look, never proof. Port of app/…/Tools.kt; the camera itself (AVFoundation)
// is in GlintCamera.swift.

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
    let stops: [(Float, UInt32)] = [(0, 0x0B0D0C), (0.45, 0x3A1020), (0.72, 0xB8355C), (0.9, 0xF29AB5), (1, 0xFFFFFF)]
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

/// The companion's 32×24 heat frame as a small image; drawn smoothed, as the frame shows it.
func thermalImage(_ f: [Float]) -> CGImage? {
    guard f.count == W * H, let lo = f.min(), let hi = f.max() else { return nil }
    let span = max(hi - lo, 4)                       // 4 °C at least: a flat room stays dark
    var px = [UInt8](repeating: 255, count: W * H * 4)
    for i in 0..<(W * H) {
        let (r, g, b) = thermalColor((f[i] - lo) / span)
        px[i * 4] = r; px[i * 4 + 1] = g; px[i * 4 + 2] = b
    }
    guard let ctx = CGContext(data: &px, width: W, height: H, bitsPerComponent: 8, bytesPerRow: W * 4,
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
    @State private var saved: String?

    var body: some View {
        let s = AppState.shared, det = s.det
        let level = det?.heat ?? 0
        ZStack {
            Color(hex: 0x0B0D0C).ignoresSafeArea()
            if let f = s.frame, let img = thermalImage(f) {
                GeometryReader { g in
                    // fill the screen, centred, keeping the 4:3 frame
                    let scale = max(g.size.width / CGFloat(W), g.size.height / CGFloat(H))
                    let dw = CGFloat(W) * scale, dh = CGFloat(H) * scale
                    let ox = (g.size.width - dw) / 2, oy = (g.size.height - dh) / 2
                    ZStack(alignment: .topLeading) {
                        Image(decorative: img, scale: 1).resizable().interpolation(.high).frame(width: dw, height: dh).offset(x: ox, y: oy)
                        if let d = det, d.x >= 0, nowMs() - d.at < 3000 {
                            let r = scale * 2.2
                            Circle().stroke(Accent, lineWidth: 2.5).frame(width: 2 * r, height: 2 * r)
                                .offset(x: ox + (CGFloat(d.x) + 0.5) * scale - r, y: oy + (CGFloat(d.y) + 0.5) * scale - r)
                        }
                    }
                }
                .ignoresSafeArea()
            } else {
                Text(s.status?.thermal == false ? "The device has no thermal camera." : "Waiting for the device's heat camera…")
                    .tf(17).foregroundStyle(TextMid)
            }
            Crosshair()
            VStack(spacing: 0) {
                ToolTop("Thermal · live", onBack: onBack) { Ico(.thermo, TextHi, 24) }
                if s.debug {
                    HStack(spacing: 14) {
                        Flag("R", det?.r); Flag("A", det?.a); Flag("S", det.flatMap { $0.s })
                        Text("\(f1(s.fps)) fps").ts(.label)
                    }
                    .padding(.horizontal, 20)
                }
                Spacer()
                ToolPanel(ic: .thermo, title: level >= 1 ? "Warm spot · +\(f1(det?.dc ?? 0)) °C" : "Sweep guidance",
                          text: saved ?? (level >= 1 ? "A place to look, not proof. Check what's there before you touch it."
                                          : "Sweep slowly. Small warm spots in odd places can be electronics."),
                          primary: "Save spot", onPrimary: save, onOff: onBack, primaryEnabled: s.frame != nil)
            }
        }
        .environment(\.colorScheme, .dark)
    }

    /// Save spot: a 640×480 snapshot of the frame into the Log (photos/), as its own entry.
    private func save() {
        let s = AppState.shared
        guard let f = s.frame, let img = thermalImage(f) else { return }
        let name = "thermal-\(nowMs()).jpg"
        let level = s.det?.heat ?? 0
        writeJPEG(img, to: EvidenceLog.shared.photoFile(name), width: 640, height: 480)
        EvidenceLog.shared.addFinding(kind: "heat", name: level >= 1 ? "Warm spot · +\(f1(s.det?.dc ?? 0)) °C" : "Thermal snapshot",
                                      photo: name, room: s.room)
        saved = "Saved to your Log."
    }
}

// ---------------------------------------------------------------- IR glint
/// Bright pinpoints that stay put while the phone moves slowly: a camera lens reflects the flash
/// straight back, and a camera's IR LEDs show on the front camera (most have no IR filter). Works on
/// the Y (brightness) plane only. Thresholds UNCALIBRATED: shiny screws and water drops glint too,
/// which is why it says "Possible lens". Same algorithm as Tools.kt's GlintDetector.
final class GlintDetector {
    private struct Track { var x: Float; var y: Float; var hits: Int; var last: Int }
    private var tracks: [Track] = []
    private var frame = 0

    /// Returns glints as (x, y) in 0..1 of the upright image. `rotation`: degrees clockwise that turn
    /// the buffer upright (90 for a portrait phone's camera).
    func process(_ y: UnsafePointer<UInt8>, w: Int, h: Int, stride: Int, rotation: Int) -> [(Float, Float)] {
        frame += 1
        let cell = 4, gw = w / cell, gh = h / cell
        guard gw > 6, gh > 6 else { return [] }
        var peak = [Int](repeating: 0, count: gw * gh)
        var sum = 0
        for gy in 0..<gh { for gx in 0..<gw {
            var m = 0
            for dy in 0..<cell {
                let row = (gy * cell + dy) * stride + gx * cell
                for dx in 0..<cell { let v = Int(y[row + dx]); if v > m { m = v } }
            }
            peak[gy * gw + gx] = m; sum += m
        } }
        let mean = Float(sum) / Float(gw * gh)
        var hits: [(Int, Int)] = []
        for gy in 3..<(gh - 3) { for gx in 3..<(gw - 3) {
            let v = peak[gy * gw + gx]
            if v < 235 { continue }
            var ring = 0, n = 0, bright = 0
            for dy in -3...3 { for dx in -3...3 {
                let p = peak[(gy + dy) * gw + gx + dx]
                if p >= 220 { bright += 1 }
                if abs(dx) == 3 || abs(dy) == 3 { ring += p; n += 1 }
            } }
            // small (a few cells), much brighter than its surroundings, and a local maximum
            if bright <= 4 && v - ring / n >= 90 && Float(v) >= mean + 80 {
                var isMax = true
                for dy in -1...1 { for dx in -1...1 where peak[(gy + dy) * gw + gx + dx] > v { isMax = false } }
                if isMax { hits.append((gx, gy)) }
            }
        } }
        for (gx, gy) in hits.prefix(12) {
            if let i = tracks.firstIndex(where: { abs($0.x - Float(gx)) <= 3 && abs($0.y - Float(gy)) <= 3 }) {
                tracks[i].x = (tracks[i].x + Float(gx)) / 2; tracks[i].y = (tracks[i].y + Float(gy)) / 2
                tracks[i].hits += 1; tracks[i].last = frame
            } else { tracks.append(Track(x: Float(gx), y: Float(gy), hits: 1, last: frame)) }
        }
        tracks.removeAll { frame - $0.last > 6 }
        return tracks.filter { $0.hits >= 4 && frame - $0.last <= 2 }.sorted { $0.hits > $1.hits }.prefix(3).map { t in
            let nx = (t.x + 0.5) / Float(gw), ny = (t.y + 0.5) / Float(gh)
            switch rotation {
            case 90: return (1 - ny, nx)
            case 180: return (1 - nx, 1 - ny)
            case 270: return (ny, 1 - nx)
            default: return (nx, ny)
            }
        }
    }
}

struct GlintScreen: View {
    let onBack: () -> Void
    @State private var cam = GlintCamera()
    @State private var front = false              // "IR LEDs · front cam"
    @State private var saved: String?

    var body: some View {
        // the front preview is mirrored, its glints too
        let glints = front ? cam.glints.map { CGPoint(x: 1 - $0.x, y: $0.y) } : cam.glints
        let n = glints.count
        ZStack {
            Color.black.ignoresSafeArea()
            if cam.authorized {
                GlintPreview(camera: cam).ignoresSafeArea()
                // glints, mapped from the image into the aspect-fill preview
                GeometryReader { g in
                    let vw = g.size.width, vh = g.size.height
                    let ih = max(vw / cam.aspect, vh), iw = cam.aspect * ih
                    let ox = (vw - iw) / 2, oy = (vh - ih) / 2
                    ForEach(Array(glints.enumerated()), id: \.offset) { _, p in
                        let px = ox + p.x * iw, py = oy + p.y * ih
                        Circle().stroke(Accent, lineWidth: 2.7).frame(width: 72, height: 72).position(x: px, y: py)
                        Text("Possible lens").tf(16).foregroundStyle(TextHi)
                            .padding(.horizontal, 10).padding(.vertical, 4).background(Accent, in: RoundedRectangle(cornerRadius: 10))
                            .position(x: px, y: py - 58)
                    }
                }
                .ignoresSafeArea()
            } else {
                VStack(spacing: 16) {
                    Text("IR glint uses your camera and its flash to look for lens reflections. Nothing is recorded unless you save it.")
                        .tf(17).foregroundStyle(TextMid).multilineTextAlignment(.center)
                    ActionButton("Allow camera", { cam.requestAccess { ok in if ok { cam.start(front: front) } } }).frame(width: 220)
                }
                .padding(32)
            }
            Crosshair()
            VStack(spacing: 8) {
                ToolTop("IR glint · on", onBack: onBack) {
                    Ico(.flip, TextHi, 24).frame(width: 52, height: 52).background(Color.black.opacity(0.45), in: Circle()).tappable { front.toggle() }
                }
                HStack(spacing: 0) {
                    ForEach([("Lens glint · flash", false), ("IR LEDs · front cam", true)], id: \.1) { label, f in
                        Text(label).tf(16).foregroundStyle(front == f ? CocoBlack : TextHi)
                            .padding(.horizontal, 16).padding(.vertical, 9)
                            .background(front == f ? LightPill : .clear, in: Capsule())
                            .tappable { front = f }
                    }
                }
                .padding(5).background(Color.black.opacity(0.45), in: Capsule())
                Spacer()
                ToolPanel(ic: .glint, title: n == 0 ? "Looking for lenses" : "\(n) possible lens\(n == 1 ? "" : "es")",
                          text: saved ?? (front ? "Lights off. IR lights show as purple dots on the front camera." : "Keep the room dark. Sweep slowly at eye level."),
                          primary: "Save glint", onPrimary: {
                              let name = "glint-\(nowMs()).jpg"
                              cam.capture(to: EvidenceLog.shared.photoFile(name)) { ok in
                                  if ok { attachPhoto(name, n > 0 ? "Possible lens (IR glint)" : "IR glint photo"); saved = "Saved to your Log." }
                                  else { saved = "Couldn't save the photo." }
                              }
                          }, onOff: onBack, primaryEnabled: cam.authorized)
            }
        }
        .environment(\.colorScheme, .dark)
        .onAppear { cam.start(front: front) }
        .onDisappear { cam.stop() }
        .onChange(of: front) { _, f in cam.start(front: f) }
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
