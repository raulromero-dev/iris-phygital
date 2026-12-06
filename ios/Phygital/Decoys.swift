import SwiftUI
import MessageUI

// ---------------------------------------------------------------- the Notes and Calculator decoys
// Draft 4 (2026-12-06, Aaron): discreet mode can look like a notes app (frame f32) or a calculator
// as well as the weather app (Discreet.swift). Port of app/…/Decoys.kt (same rules and wording).
// Like the weather decoy, they use their own plain look (system font, light paper / graphite),
// nothing from Iris's palette or wording, and the board link keeps running underneath.
//  - Notes: the code typed in the search box, then Search, opens Iris; the help word opens a text to
//    the emergency contact (the user presses Send); any other search filters the notes. The notes
//    are a decoy's own: five everyday ones on first use, and the user can add or edit them so the
//    app looks used. They stay on the phone (UserDefaults), never in the log or an export.
//  - Calculator: a working four-function calculator. The code typed as digits, then "=", opens Iris
//    (only a digits-only code can be typed here; Settings → Display asks for one). No help word.

/// Whichever disguise is picked.
struct DecoyView: View {
    var body: some View {
        switch Discreet.shared.disguise {
        case .notes: NotesDecoy()
        case .calculator: CalculatorDecoy()
        case .weather: WeatherDecoy()
        }
    }
}

// ---- Notes

struct DecoyNote: Codable, Identifiable, Equatable {
    var id = UUID()
    var title: String
    var body: String
    var at: Double                       // seconds since 1970
}

@Observable
final class DecoyNotes {
    static let shared = DecoyNotes()
    @ObservationIgnored private let key = "decoy.notes"
    var list: [DecoyNote] { didSet { save() } }

    private init() {
        if let data = UserDefaults.standard.data(forKey: key), let l = try? JSONDecoder().decode([DecoyNote].self, from: data) {
            list = l
        } else {
            // five everyday notes (f32), dated back from the first time the decoy is set up
            let now = Date().timeIntervalSince1970, day = 86400.0
            list = [
                DecoyNote(title: "Groceries", body: "Eggs, spinach, oat milk, coffee filters", at: now - 3600),
                DecoyNote(title: "Book club", body: "Chapters 4–6 for Thursday", at: now - day),
                DecoyNote(title: "Dentist", body: "Tue 3:30 · bring insurance card", at: now - 22 * day),
                DecoyNote(title: "Gift ideas", body: "Scarf for Mom, puzzle for Sam", at: now - 27 * day),
                DecoyNote(title: "Recipes", body: "Lemon pasta, sheet-pan veggies", at: now - 34 * day),
            ]
        }
    }
    private func save() { if let data = try? JSONEncoder().encode(list) { UserDefaults.standard.set(data, forKey: key) } }

    func put(_ n: DecoyNote) {
        let empty = n.title.trimmingCharacters(in: .whitespaces).isEmpty && n.body.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        list.removeAll { $0.id == n.id }
        if !empty { list.insert(n, at: 0) }            // newest first, as a notes app sorts
    }

    /// "Today", "Yesterday", or "Nov 14" (f32).
    static func when(_ at: Double) -> String {
        let d = Date(timeIntervalSince1970: at), cal = Calendar.current
        if cal.isDateInToday(d) { return "Today" }
        if cal.isDateInYesterday(d) { return "Yesterday" }
        let f = DateFormatter(); f.setLocalizedDateFormatFromTemplate("MMM d"); return f.string(from: d)
    }
}

private let Paper = Color(red: 0.96, green: 0.95, blue: 0.92)
private let PaperField = Color(red: 0.89, green: 0.88, blue: 0.85)
private let Ink = Color(red: 0.13, green: 0.13, blue: 0.13)
private let InkSoft = Color(red: 0.45, green: 0.45, blue: 0.45)
private let Pad = Color(red: 0.96, green: 0.76, blue: 0.23)

struct NotesDecoy: View {
    let d = Discreet.shared
    let notes = DecoyNotes.shared
    @State private var query = ""
    @State private var open: DecoyNote?
    @State private var sms: SmsDraft?

    var body: some View {
        let q = query.trimmingCharacters(in: .whitespaces)
        let shown = q.isEmpty ? notes.list : notes.list.filter { ($0.title + " " + $0.body).localizedCaseInsensitiveContains(q) }
        ZStack(alignment: .bottomTrailing) {
            Paper.ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Notes").font(.system(size: 34, weight: .bold)).foregroundStyle(Ink).padding(.top, 8)
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").foregroundStyle(InkSoft)
                        TextField("", text: $query, prompt: Text("Search").foregroundStyle(InkSoft))
                            .foregroundStyle(Ink).tint(Ink).submitLabel(.search)
                            .autocorrectionDisabled().textInputAutocapitalization(.never)
                            .onSubmit(search)
                        if !query.isEmpty { Image(systemName: "xmark.circle.fill").foregroundStyle(InkSoft).onTapGesture { query = "" } }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 9)
                    .background(PaperField, in: RoundedRectangle(cornerRadius: 10))
                    if shown.isEmpty {
                        Text(q.isEmpty ? "No Notes" : "No Results").font(.subheadline).foregroundStyle(InkSoft)
                            .frame(maxWidth: .infinity).padding(.top, 40)
                    } else {
                        VStack(spacing: 0) {
                            ForEach(Array(shown.enumerated()), id: \.element.id) { i, n in
                                if i > 0 { Rectangle().fill(Color.black.opacity(0.08)).frame(height: 1).padding(.leading, 16) }
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(n.title.isEmpty ? "New Note" : n.title).font(.system(size: 17, weight: .semibold)).foregroundStyle(Ink).lineLimit(1)
                                    HStack(spacing: 8) {
                                        Text(DecoyNotes.when(n.at))
                                        Text(n.body.split(separator: "\n").first.map(String.init) ?? "No additional text").lineLimit(1)
                                    }
                                    .font(.system(size: 14)).foregroundStyle(InkSoft)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.horizontal, 16).padding(.vertical, 11)
                                .contentShape(Rectangle())
                                .onTapGesture { open = n }
                            }
                        }
                        .background(.white, in: RoundedRectangle(cornerRadius: 12))
                    }
                }
                .padding(.horizontal, 16).padding(.bottom, 100)
            }
            Image(systemName: "plus").font(.system(size: 24, weight: .medium)).foregroundStyle(Ink)
                .frame(width: 56, height: 56).background(Pad, in: RoundedRectangle(cornerRadius: 16))
                .padding(16)
                .onTapGesture { open = DecoyNote(title: "", body: "", at: Date().timeIntervalSince1970) }
        }
        .preferredColorScheme(.light)
        .onAppear { d.warmLocation() }
        .fullScreenCover(item: $open) { n in NoteEditor(start: n) { notes.put($0); open = nil } }
        .sheet(item: $sms) { s in MessageComposer(draft: s).ignoresSafeArea() }
    }

    private func search() {
        let q = query.trimmingCharacters(in: .whitespaces)
        if d.unlock(q) { query = ""; return }
        // the help word: a text to the emergency contact; the search then shows "No Results" like any other
        if d.isHelpCity(q) {
            let draft = SmsDraft(to: d.contactPhone, body: d.helpText())
            if MFMessageComposeViewController.canSendText() { sms = draft; return }
            var c = URLComponents(); c.scheme = "sms"; c.path = draft.to.filter { $0.isNumber || $0 == "+" }
            c.queryItems = [URLQueryItem(name: "body", value: draft.body)]
            if let u = c.url { UIApplication.shared.open(u) }
        }
    }
}

/// One note: title line, then the text. Done (or back) saves it.
private struct NoteEditor: View {
    let start: DecoyNote
    let onDone: (DecoyNote) -> Void
    @State private var title = ""
    @State private var text = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Button { done() } label: { HStack(spacing: 4) { Image(systemName: "chevron.left"); Text("Notes") } }
                Spacer()
                Button("Done") { done() }.fontWeight(.semibold)
            }
            .foregroundStyle(Ink).padding(.vertical, 8)
            TextField("Title", text: $title).font(.system(size: 26, weight: .bold)).foregroundStyle(Ink)
            Text(DecoyNotes.when(start.at)).font(.footnote).foregroundStyle(InkSoft)
            TextEditor(text: $text).font(.system(size: 17)).foregroundStyle(Ink).scrollContentBackground(.hidden)
        }
        .padding(.horizontal, 16)
        .background(Paper.ignoresSafeArea())
        .preferredColorScheme(.light)
        .onAppear { title = start.title; text = start.body }
    }

    private func done() {
        var n = start
        let changed = n.title != title || n.body != text
        n.title = title; n.body = text
        if changed { n.at = Date().timeIntervalSince1970 }
        onDone(n)
    }
}

// ---- Calculator

/// The calculator's arithmetic, kept apart from the view so it can be reasoned about (and tested on
/// Android, CalcTest). `typed` is the digits pressed since the last operator, "=" or AC: the only
/// thing compared with the code, so "12+34=" never unlocks a code 1234.
struct Calc {
    var display = "0"
    var acc: Double?
    var op: String?
    var fresh = true                      // the next digit starts a new number
    var typed = ""

    mutating func digit(_ c: String) {
        if c == "." {
            if fresh { display = "0."; fresh = false } else if !display.contains(".") { display += "." }
            typed = ""; return                       // a code is digits only
        }
        typed += c
        if fresh || display == "0" { display = c; fresh = false } else if display.count < 9 { display += c }
    }
    mutating func clear() { self = Calc() }
    mutating func sign() { if display != "0" { display = display.hasPrefix("-") ? String(display.dropFirst()) : "-" + display } }
    mutating func percent() { display = Calc.fmt((Double(display) ?? 0) / 100); fresh = true; typed = "" }
    mutating func operate(_ o: String) {
        if !fresh || acc == nil { apply() }
        acc = Double(display); op = o; fresh = true; typed = ""
    }
    /// "=": the caller checks `typed` against the code first.
    mutating func equals() { apply(); op = nil; acc = nil; fresh = true; typed = "" }
    private mutating func apply() {
        guard let a = acc, let o = op, let b = Double(display) else { return }
        let r: Double = switch o { case "+": a + b; case "−": a - b; case "×": a * b; default: b == 0 ? .nan : a / b }
        display = Calc.fmt(r)
    }
    static func fmt(_ v: Double) -> String {
        if !v.isFinite { return "Error" }
        if v == v.rounded() && abs(v) < 1e9 { return String(Int(v)) }
        let s = String(format: "%.8g", v)
        return s.contains("e") ? s : s.replacingOccurrences(of: #"\.?0+$"#, with: "", options: .regularExpression)
    }
}

struct CalculatorDecoy: View {
    @State private var c = Calc()
    private let rows: [[String]] = [["AC", "±", "%", "÷"], ["7", "8", "9", "×"], ["4", "5", "6", "−"], ["1", "2", "3", "+"], ["0", ".", "="]]

    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Text(c.display).font(.system(size: 76, weight: .light)).foregroundStyle(.white)
                .lineLimit(1).minimumScaleFactor(0.4).frame(maxWidth: .infinity, alignment: .trailing).padding(.horizontal, 8)
            ForEach(rows, id: \.self) { row in
                HStack(spacing: 12) {
                    ForEach(row, id: \.self) { k in key(k).frame(maxWidth: k == "0" ? .infinity : nil) }
                }
            }
        }
        .padding(16)
        .background(Color(red: 0.11, green: 0.11, blue: 0.12).ignoresSafeArea())
        .preferredColorScheme(.dark)
    }

    @ViewBuilder private func key(_ k: String) -> some View {
        let isOp = ["÷", "×", "−", "+", "="].contains(k), isFn = ["AC", "±", "%"].contains(k)
        let bg = isOp ? Color(red: 0.95, green: 0.64, blue: 0.23) : isFn ? Color(white: 0.62) : Color(white: 0.22)
        Text(k).font(.system(size: 30, weight: isFn ? .medium : .regular)).foregroundStyle(isFn ? .black : .white)
            .frame(minWidth: 76, maxWidth: k == "0" ? .infinity : 76, minHeight: 76)
            .background(bg, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .contentShape(Rectangle())
            .onTapGesture { press(k) }
    }

    private func press(_ k: String) {
        switch k {
        case "AC": c.clear()
        case "±": c.sign()
        case "%": c.percent()
        case "÷", "×", "−", "+": c.operate(k)
        case "=":
            if !c.typed.isEmpty && Discreet.shared.unlock(c.typed) { c.clear(); return }
            c.equals()
        default: c.digit(k)
        }
    }
}

// ---------------------------------------------------------------- SOS in disguise (2026-12-06)
/// The board's SOS countdown while discreet mode is on (Aaron, 2026-12-06): someone looking at the
/// phone sees the disguise's own alert, not "Your board asked for help". Same countdown and the
/// same outcome as SosOverlay: Dismiss = Cancel, Open = go now, and at 0 the call or text opens.
struct DisguisedSos: View {
    let left: Int
    let hasNumber: Bool
    let onCancel: () -> Void
    let onGo: () -> Void

    var body: some View {
        let g = Discreet.shared.disguise
        let (title, _) = g.alert
        let line = !hasNumber ? "Nothing new."
            : g == .weather ? "Severe weather near you. Updating in \(left) s." : "Due in \(left) s."
        VStack {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Ico(g.ic, .black, 14).frame(width: 22, height: 22).background(Color(white: 0.92), in: RoundedRectangle(cornerRadius: 5))
                    Text(g.title.uppercased()).font(.system(size: 13, weight: .semibold)).foregroundStyle(.secondary)
                    Spacer()
                    Text("now").font(.system(size: 13)).foregroundStyle(.secondary)
                }
                Text(title).font(.system(size: 17, weight: .semibold))
                Text(line).font(.system(size: 15)).monospacedDigit()
                HStack(spacing: 10) {
                    Button(action: onCancel) { Text("Dismiss").frame(maxWidth: .infinity).padding(.vertical, 10) }
                        .background(Color(white: 0.9), in: RoundedRectangle(cornerRadius: 12))
                    if hasNumber {
                        Button(action: onGo) { Text("Open").fontWeight(.semibold).frame(maxWidth: .infinity).padding(.vertical, 10) }
                            .background(Color(white: 0.9), in: RoundedRectangle(cornerRadius: 12))
                    }
                }
                .foregroundStyle(.black)
            }
            .foregroundStyle(.black)
            .padding(16)
            .background(.white, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .shadow(color: .black.opacity(0.25), radius: 20, y: 8)
            .padding(.horizontal, 10).padding(.top, 8)
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black.opacity(0.15).ignoresSafeArea())
    }
}
