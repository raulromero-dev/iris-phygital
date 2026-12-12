import UIKit

// The PDF evidence report (Draft 3 export sheet, 2026-12-01), drawn with UIGraphicsPDFRenderer;
// Android draws the same pages with PdfDocument (Export.kt). A4 pages: summary, timeline (with
// notes), then one photo per half page. Plain and printable. iPhone only: the macOS render
// harness replaces this file with a stub, so its whole API is evidencePDF(to:…).

/// Writes the report to `url`; false if it couldn't.
func evidencePDF(to url: URL, list: [Entry], days: Int64, notes: Bool, photos: Bool) -> Bool {
    let W: CGFloat = 595, H: CGFloat = 842, M: CGFloat = 48
    let title: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 22)]
    let head: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 12)]
    let body: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 10.5)]
    let small: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 9), .foregroundColor: UIColor(white: 0.33, alpha: 1)]
    let r = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: W, height: H))
    do {
        try r.writePDF(to: url) { ctx in
            var y = M
            ctx.beginPage()
            func newPage() { ctx.beginPage(); y = M }
            func size(_ a: [NSAttributedString.Key: Any]) -> CGFloat { (a[.font] as? UIFont)?.pointSize ?? 10 }
            func line(_ t: String, _ a: [NSAttributedString.Key: Any], _ gap: CGFloat = 6) {
                if y > H - M { newPage() }
                (t as NSString).draw(at: CGPoint(x: M, y: y), withAttributes: a)
                y += size(a) + gap
            }
            func wrap(_ t: String, _ a: [NSAttributedString.Key: Any]) {
                var cur = ""
                for w in t.split(separator: " ").map(String.init) {
                    let nx = cur.isEmpty ? w : cur + " " + w
                    if (nx as NSString).size(withAttributes: a).width > W - 2 * M { line(cur, a, 3); cur = w } else { cur = nx }
                }
                if !cur.isEmpty { line(cur, a, 3) }
            }
            line("Iris evidence report", title, 10)
            line("Made \(Exporter.ts(nowMs())) on this phone · \(days == 0 ? "all entries" : "last \(days) day\(days == 1 ? "" : "s")")", small, 14)
            line("Summary", head)
            line("\(list.count) entries · \(list.filter { $0.risk == .high }.count) high risk · \(list.filter { $0.found == "threat" }.count) marked as threat · "
                 + "\(list.reduce(0) { $0 + $1.photos.count }) photos", body, 4)
            wrap("Each entry is a lead: a device whose radio, name or heat looked like a camera or tracker, at the time and place shown. "
                 + "It is not proof by itself. Photos and notes are the user's own.", small)
            y += 10
            line("Timeline", head)
            for e in list {
                line("\(Exporter.ts(e.at)) · \(e.room) · \(e.risk.label) risk", small, 2)
                line("\(e.name) (\(entryRadio(e)))\(e.mac.isEmpty ? "" : " · \(e.mac)")\(e.rssi != 0 ? " · \(e.rssi) dBm" : "")"
                     + (foundWord(e.found).map { " · \($0)" } ?? ""), body, 2)
                if notes { for n in e.notes { wrap("Note (\(Exporter.ts(n.at))): \(n.text)", small) } }
                y += 6
            }
            if photos {
                for e in list { for pf in photoFiles(e) {
                    guard let img = UIImage(contentsOfFile: pf.path) else { continue }
                    let maxW = W - 2 * M, maxH = (H - 2 * M) / 2 - 30
                    let s = min(maxW / img.size.width, maxH / img.size.height)
                    let dw = img.size.width * s, dh = img.size.height * s
                    if y + dh + 30 > H - M { newPage() }
                    img.draw(in: CGRect(x: M, y: y, width: dw, height: dh))
                    y += dh + 4
                    line("\(e.name) · photo \(Exporter.ts(modifiedMs(pf))) · \(e.room)", small, 16)
                } }
            }
        }
        return true
    } catch { return false }
}
