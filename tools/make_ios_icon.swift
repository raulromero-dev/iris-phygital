// Renders the Phygital iOS app icon (look v2): the Sweep flower on the pink-to-green backdrop.
// Usage: swift tools/make_ios_icon.swift ios/Phygital/Assets.xcassets/AppIcon.appiconset/AppIcon.png
import AppKit
import CoreGraphics

let N = 1024
let cs = CGColorSpace(name: CGColorSpace.sRGB)!
let ctx = CGContext(data: nil, width: N, height: N, bitsPerComponent: 8, bytesPerRow: 0, space: cs,
                    bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
// CoreGraphics is y-up: flip so (0,0) is top-left like the app
ctx.translateBy(x: 0, y: CGFloat(N)); ctx.scaleBy(x: 1, y: -1)
func c(_ hex: UInt32, _ a: CGFloat = 1) -> CGColor {
    CGColor(srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: a)
}
let W = CGFloat(N)
// backdrop: same stops as Theme.swift Backdrop
let lin = CGGradient(colorsSpace: cs, colors: [c(0xEBA9C7), c(0x8C7880), c(0x2C5442), c(0x0C2418)] as CFArray, locations: [0, 0.42, 0.68, 1])!
ctx.drawLinearGradient(lin, start: .zero, end: CGPoint(x: 0, y: W), options: [])
func glow(_ hex: UInt32, _ a: CGFloat, _ x: CGFloat, _ y: CGFloat, _ r: CGFloat) {
    let g = CGGradient(colorsSpace: cs, colors: [c(hex, a), c(hex, 0)] as CFArray, locations: [0, 1])!
    ctx.drawRadialGradient(g, startCenter: CGPoint(x: x * W, y: y * W), startRadius: 0, endCenter: CGPoint(x: x * W, y: y * W), endRadius: r * W, options: [])
}
glow(0xFFC9E0, 0.95, 0.30, 0.0, 0.85)
glow(0xC8447F, 0.85, 0.0, 0.45, 0.7)
glow(0x86C6A4, 0.75, 1.0, 0.5, 0.65)
glow(0x0E3523, 0.9, 0.3, 1.0, 0.8)
// flower, same proportions as the Sweep flower (380 units across), a little smaller than the icon
let u = W * 0.80 / 380, cx = W / 2, cy = W / 2
let petals = CGMutablePath()
for (dx, dy) in [(0.0, -1.0), (-1.0, 0.0), (1.0, 0.0), (0.0, 1.0)] as [(CGFloat, CGFloat)] {
    petals.addEllipse(in: CGRect(x: cx + dx * 125 * u - 65 * u, y: cy + dy * 125 * u - 65 * u, width: 130 * u, height: 130 * u))
}
petals.addEllipse(in: CGRect(x: cx - 118 * u, y: cy - 118 * u, width: 236 * u, height: 236 * u))
ctx.addPath(petals); ctx.setFillColor(c(0x1B1416, 0.6)); ctx.fillPath()
let core = CGRect(x: cx - 110 * u, y: cy - 110 * u, width: 220 * u, height: 220 * u)
ctx.setFillColor(c(0x231D20)); ctx.fillEllipse(in: core)
ctx.setStrokeColor(c(0xE4557E)); ctx.setLineWidth(9 * u); ctx.strokeEllipse(in: core.insetBy(dx: 26 * u, dy: 26 * u))
ctx.setStrokeColor(c(0xE4557E, 0.5)); ctx.setLineWidth(3 * u); ctx.strokeEllipse(in: core.insetBy(dx: -16 * u, dy: -16 * u))
// centre dot: the "you" of the radar
ctx.setFillColor(c(0xFFFFFF)); ctx.fillEllipse(in: CGRect(x: cx - 16 * u, y: cy - 16 * u, width: 32 * u, height: 32 * u))
let img = ctx.makeImage()!
let rep = NSBitmapImageRep(cgImage: img)
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: CommandLine.arguments[1]))
print("ok")
