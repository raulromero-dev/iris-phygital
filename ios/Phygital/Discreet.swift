import SwiftUI
import CryptoKit
import CoreLocation
import MessageUI
import UserNotifications

// Discreet mode (2026-11-23, pinup feedback: "what if the person you're hiding from picks up
// your phone?"). When it's on, the app opens as an ordinary weather app and goes back to it
// every time it leaves the screen, so the app switcher shows weather too. The way back in is
// typing your code into the weather app's city search: anything else just "searches" for that
// city. Nothing on the decoy says Phygital/Iris, and the board link keeps running underneath.
// Port: app/…/Discreet.kt (same rules, same wording).
//
// 2026-11-24 additions:
//  - Hide (tab bar, Profile's Hide now, Save and hide) also sends DISCREET,1, so the board turns
//    into its power-bank decoy. Unlocking sends DISCREET,0, but only if Hide was what disguised
//    the board (boardHidden), so a board the user disguised by hand (three presses) stays that
//    way. Going to the background hides the app only: that also happens on every screen lock,
//    and the board shouldn't flip each time.
//  - Help city: an emergency contact (name, number), a message, and a city name. Typing that city
//    in the search box opens a text to the contact with the message ready (plus the last known
//    location if the user allowed it); the user still presses Send. Then the screen shows that
//    city's weather like any search, so someone watching sees a weather search. iOS can't send
//    a text without the user pressing Send, and we wouldn't want it to.
//  - Saved cities you swipe between, Cancel / Add on a searched city, pull to refresh, rain
//    chance per hour, sunrise/sunset, pressure, visibility, per-day temperature bars.
//  - While discreet mode is on, the home-screen icon is a weather icon (alternate app icon
//    "WeatherIcon"). iOS can't change the name under it (it stays "Iris") and shows a system
//    alert naming the app when the icon changes, so the change only happens while Iris is
//    showing (Profile's switch, or the next unlock after a first Save and hide), never over the decoy.
//
// 2026-12-06 (Draft 4, Aaron): three disguises instead of one, picked in Settings → Display:
//  - Notes (NotesDecoy): a notes list; typing the code in its search and pressing Search opens Iris,
//    the help word opens the help text, anything else filters the notes like a real search.
//  - Calculator (CalculatorDecoy): a working calculator; the code typed as digits, then "=", opens
//    Iris. It needs a digits-only code (codeDigits), asked for when Calculator is picked. It has no
//    help word (a calculator has no text to type): the board's 911 button still works over it.
//  - Weather (WeatherDecoy): as before.
//  Hide is a gesture now (hold the Sweep tab 2 s, or double-tap it; HideHold in PhygitalApp.swift),
//  and every alert the app shows while disguised is worded as that disguise (Disguise.alert…).
//
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in UserDefaults and a short PIN can be brute-forced offline. It is meant for a
// glance over the shoulder or a quick look through the phone. Forgotten code: reinstall the app
// (which also deletes the log), said in Profile.

/// What Iris looks like in discreet mode (Draft 4, 2026-12-06). Clock (in the frames) is not built.
enum Disguise: String, CaseIterable {
    case notes, calculator, weather
    var title: String { switch self { case .notes: "Notes"; case .calculator: "Calculator"; case .weather: "Weather" } }
    /// "Iris will lock and look like a notes app."
    var asApp: String { switch self { case .notes: "a notes app"; case .calculator: "a calculator"; case .weather: "a weather app" } }
    /// The alternate home-screen icon (Assets.xcassets/<name>.appiconset).
    var icon: String { switch self { case .notes: "NotesIcon"; case .calculator: "CalculatorIcon"; case .weather: "WeatherIcon" } }
    var ic: Ic { switch self { case .notes: .doc; case .calculator: .calculator; case .weather: .sun } }
    /// An alert's title and body while disguised (tracker following, the board's SOS while away).
    var alert: (String, String) {
        switch self {
        case .weather: ("Weather alert", "Severe weather near you. Open the app for details.")
        default: ("Reminder", "You have 1 new reminder.")
        }
    }
    /// A quiet notification while disguised (a sweep finished): what the lock screen shows.
    var quiet: (String, String) {
        switch self {
        case .weather: ("Weather", "Forecast updated.")
        case .notes: ("Notes", "You have 1 new reminder")
        case .calculator: ("Reminder", "You have 1 new reminder")
        }
    }
    /// How the code is typed in, for Settings.
    var unlockHow: String {
        switch self {
        case .notes: "Type your code in the notes search, then Search."
        case .calculator: "Type your code as digits, then =."
        case .weather: "Type your code in the city search."
        }
    }
}

@Observable
final class Discreet: NSObject, CLLocationManagerDelegate {
    static let shared = Discreet()
    @ObservationIgnored private let d = UserDefaults.standard

    var enabled: Bool { didSet { d.set(enabled, forKey: "discreet.on"); applyIcon() } }
    var disguise: Disguise { didSet { d.set(disguise.rawValue, forKey: "discreet.disguise"); applyIcon() } }
    /// The code is digits only, so the calculator can take it (set with the code; unknown for codes
    /// chosen before 2026-12-06, which count as not digits and are asked for again).
    var codeDigits: Bool { didSet { d.set(codeDigits, forKey: "discreet.codeDigits") } }
    var hidden: Bool                                   // showing the decoy right now
    /// The weather screen's saved cities, swiped between; the first is shown first.
    var cities: [String] { didSet { d.set(cities, forKey: "discreet.cities") } }
    var city: String { cities.first ?? "Boston" }
    // emergency contact for the help city
    var contactName: String { didSet { d.set(contactName, forKey: "discreet.contactName") } }
    var contactPhone: String { didSet { d.set(contactPhone, forKey: "discreet.contactPhone") } }
    var helpCity: String { didSet { d.set(helpCity, forKey: "discreet.helpCity") } }
    var message: String { didSet { d.set(message, forKey: "discreet.message") } }
    var shareLocation: Bool { didSet { d.set(shareLocation, forKey: "discreet.shareLocation") } }
    /// The app's Hide disguised the board (DISCREET,1); unlocking undoes only that.
    private var boardHidden: Bool { didSet { d.set(boardHidden, forKey: "discreet.boardHidden") } }
    /// Set by the Controller: sends a line to the board when one is connected.
    @ObservationIgnored var sendToBoard: ((String) -> Void)?
    @ObservationIgnored private let lm = CLLocationManager()

    // The code: 4-20 letters and/or digits (a word since 2026-11-24: in a city search a word looks
    // like any other search, digits look a little odd). Compared without case or surrounding
    // spaces, because the search box capitalises words; old digit codes hash the same as before.
    static let MIN_CODE = 4, MAX_CODE = 20
    static let DEFAULT_MESSAGE = "I need help. Please call me or come find me."

    private override init() {
        enabled = d.bool(forKey: "discreet.on")
        // someone who set up the weather disguise before 2026-12-06 keeps it; new setups get Notes,
        // Draft 4's default
        disguise = Disguise(rawValue: d.string(forKey: "discreet.disguise") ?? "")
            ?? (d.object(forKey: "discreet.on") != nil ? .weather : .notes)
        codeDigits = d.bool(forKey: "discreet.codeDigits")
        // one city before 2026-11-24 ("discreet.city"); two big cities after it so the list looks used
        let old = d.string(forKey: "discreet.city") ?? "Boston"
        var list = d.stringArray(forKey: "discreet.cities") ?? [old, "New York", "Los Angeles"]
        list = list.reduce(into: []) { acc, c in if !acc.contains(where: { $0.caseInsensitiveCompare(c) == .orderedSame }) { acc.append(c) } }
        cities = list
        contactName = d.string(forKey: "discreet.contactName") ?? ""
        contactPhone = d.string(forKey: "discreet.contactPhone") ?? ""
        helpCity = d.string(forKey: "discreet.helpCity") ?? ""
        message = d.string(forKey: "discreet.message") ?? Self.DEFAULT_MESSAGE
        shareLocation = d.bool(forKey: "discreet.shareLocation")
        boardHidden = d.bool(forKey: "discreet.boardHidden")
        hidden = d.bool(forKey: "discreet.on")         // a fresh launch opens on the decoy
        super.init()
        lm.delegate = self
        lm.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
    }

    var hasCode: Bool { d.string(forKey: "discreet.hash") != nil }
    var hasContact: Bool { !contactPhone.filter(\.isNumber).isEmpty && !helpCity.isEmpty }

    static func validCode(_ c: String) -> Bool {
        let t = c.trimmingCharacters(in: .whitespaces)
        return (MIN_CODE...MAX_CODE).contains(t.count) && t.allSatisfy { $0.isLetter || $0.isNumber }
    }
    static func norm(_ c: String) -> String { c.trimmingCharacters(in: .whitespaces).lowercased() }
    /// Why a code can't be used, or nil: it would clash with what the same search already does.
    func codeClash(_ c: String) -> String? {
        let n = Self.norm(c)
        if !helpCity.isEmpty && n == Self.norm(helpCity) { return "That's your help city. Pick a different code." }
        if cities.contains(where: { Self.norm($0) == n }) { return "That's one of your weather cities. Pick a different code." }
        return nil
    }
    /// True if this text is the current code (used to keep the help city different from it).
    func matchesCode(_ text: String) -> Bool {
        guard let h = d.string(forKey: "discreet.hash"), let salt = d.string(forKey: "discreet.salt") else { return false }
        return Self.hash(Self.norm(text), salt) == h
    }
    /// A help city has to read like a city: letters (spaces, dots, dashes allowed), 3 or more.
    static func validHelpCity(_ c: String) -> Bool {
        let t = c.trimmingCharacters(in: .whitespaces)
        return t.count >= 3 && t.allSatisfy { $0.isLetter || $0 == " " || $0 == "." || $0 == "-" || $0 == "'" }
    }

    func setCode(_ code: String) {
        let salt = UUID().uuidString
        d.set(salt, forKey: "discreet.salt")
        d.set(Self.hash(Self.norm(code), salt), forKey: "discreet.hash")
        codeDigits = Self.norm(code).allSatisfy(\.isNumber)
    }

    /// From the decoy's search box: true (and unhide) only for the exact code.
    func unlock(_ text: String) -> Bool {
        guard enabled, matchesCode(text) else { return false }
        hidden = false
        if boardHidden { sendToBoard?("DISCREET,0"); boardHidden = false }
        applyIcon()                                    // catches up if it changed while hidden
        return true
    }

    /// Back to the decoy (going to the background). The board is left as it is.
    func hide() { if enabled { hidden = true } }

    /// The user's own Hide: the app and the board both.
    func hideAll() {
        guard enabled else { return }
        hidden = true
        sendToBoard?("DISCREET,1"); boardHidden = true
    }

    func addCity(_ c: String) {
        let t = c.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty, !cities.contains(where: { $0.caseInsensitiveCompare(t) == .orderedSame }) else { return }
        cities.append(t)
    }

    func isHelpCity(_ q: String) -> Bool {
        hasContact && q.trimmingCharacters(in: .whitespaces).caseInsensitiveCompare(helpCity) == .orderedSame
    }

    /// The text that goes to the contact: the user's message, then where they are if allowed.
    func helpText() -> String {
        var t = message.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty { t = Self.DEFAULT_MESSAGE }
        if shareLocation, let loc = lm.location, Date().timeIntervalSince(loc.timestamp) < 3600 {
            let f = DateFormatter(); f.timeStyle = .short
            t += String(format: "\nMy location (%@): https://maps.google.com/?q=%.5f,%.5f",
                        f.string(from: loc.timestamp), loc.coordinate.latitude, loc.coordinate.longitude)
        }
        return t
    }

    // ---- location for the help text: asked for once at setup, refreshed while the decoy shows
    func askLocation() { lm.requestWhenInUseAuthorization() }
    var locationAllowed: Bool { [.authorizedWhenInUse, .authorizedAlways].contains(lm.authorizationStatus) }
    /// One fresh fix in the background, so a help text has a recent location ready. Never asks.
    func warmLocation() { if shareLocation && locationAllowed { lm.requestLocation() } }
    func locationManager(_ m: CLLocationManager, didUpdateLocations locs: [CLLocation]) {}
    func locationManager(_ m: CLLocationManager, didFailWithError error: Error) {}

    // ---- the home-screen icon follows the switch
    // Only while Iris is showing, never over the decoy: iOS answers every icon change with its own
    // alert naming the app ("You have changed the icon for Iris"). So after Save and hide (from the
    // tab bar, first time) the icon changes at the next unlock, inside Iris.
    func applyIcon() {
        DispatchQueue.main.async {
            let app = UIApplication.shared
            guard app.supportsAlternateIcons, !self.hidden, app.applicationState == .active else { return }
            let want: String? = self.enabled ? self.disguise.icon : nil
            if app.alternateIconName != want { app.setAlternateIconName(want) { _ in } }
        }
    }

    private static func hash(_ code: String, _ salt: String) -> String {
        SHA256.hash(data: Data((salt + code).utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

// ---------------------------------------------------------------- the decoy
// The numbers come from Weather.swift: each city's own clock and climate built in, real weather
// for saved cities when Profile → Live weather is on.

/// The weather app the user sees in discreet mode. Its own look (sky blue, system font, SF
/// Symbols) and nothing from Phygital's palette or wording.
struct WeatherDecoy: View {
    let d = Discreet.shared
    @State private var query = ""
    @State private var searched: String?                    // a searched city, shown with Cancel / Add
    @State private var notFound = false
    @State private var page = 0
    @State private var updated = Date().addingTimeInterval(-7 * 60)   // built-in only: "Updated 7 min ago" on open
    let live = LiveWeather.shared
    @State private var sms: SmsDraft?
    @FocusState private var searching: Bool

    var body: some View {
        ZStack {
            // the sky follows the city on screen: blue by day, grey when it rains, navy at night
            let shown = live.forecast(searched ?? (d.cities.indices.contains(page) ? d.cities[page] : d.city))
            LinearGradient(colors: skyColors(shown), startPoint: .top, endPoint: .bottom).ignoresSafeArea()
                .animation(.easeInOut(duration: 0.4), value: page)
            VStack(spacing: 0) {
                if let s = searched {
                    HStack {
                        Button("Cancel") { searched = nil }
                        Spacer()
                        if !d.cities.contains(where: { $0.caseInsensitiveCompare(s) == .orderedSame }) {
                            Button("Add") { d.addCity(s); page = d.cities.count - 1; searched = nil; live.refresh([s]) }.fontWeight(.semibold)
                        }
                    }
                    .foregroundStyle(.white).font(.body).padding(.horizontal, 20).padding(.vertical, 12)
                    CityWeather(city: s, updated: $updated)
                } else {
                    searchBar.padding(.horizontal, 16).padding(.top, 4)
                    if notFound { Text("No results").font(.subheadline).foregroundStyle(.white.opacity(0.85)).padding(.top, 8) }
                    TabView(selection: $page) {
                        ForEach(Array(d.cities.enumerated()), id: \.offset) { i, c in
                            CityWeather(city: c, updated: $updated).tag(i)
                        }
                    }
                    .tabViewStyle(.page(indexDisplayMode: d.cities.count > 1 ? .always : .never))
                }
            }
        }
        .preferredColorScheme(.dark)
        .onAppear { d.warmLocation(); live.refresh(d.cities) }
        .sheet(item: $sms) { s in MessageComposer(draft: s).ignoresSafeArea() }
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(.white.opacity(0.7))
            TextField("", text: $query, prompt: Text("Search for a city").foregroundStyle(.white.opacity(0.7)))
                .foregroundStyle(.white).tint(.white).focused($searching)
                .submitLabel(.search).autocorrectionDisabled().textInputAutocapitalization(.words)
                .onSubmit(search)
                .onChange(of: query) { _, _ in notFound = false }
            if !query.isEmpty {
                Image(systemName: "xmark.circle.fill").foregroundStyle(.white.opacity(0.7)).onTapGesture { query = "" }
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 10)
        .background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 12))
    }

    private func skyColors(_ f: Forecast) -> [Color] {
        switch (f.night, f.sky) {
        case (true, .clear): return [Color(red: 0.05, green: 0.09, blue: 0.22), Color(red: 0.17, green: 0.24, blue: 0.43)]
        case (true, _): return [Color(red: 0.13, green: 0.15, blue: 0.21), Color(red: 0.27, green: 0.30, blue: 0.37)]
        case (false, .clear): return [Color(red: 0.29, green: 0.53, blue: 0.84), Color(red: 0.55, green: 0.74, blue: 0.93)]
        case (false, _): return [Color(red: 0.40, green: 0.48, blue: 0.58), Color(red: 0.62, green: 0.68, blue: 0.76)]
        }
    }

    private func search() {
        let q = query.trimmingCharacters(in: .whitespaces)
        if d.unlock(q) { query = ""; searched = nil; notFound = false; return }
        // the help city: a text to the emergency contact, then that city's weather like any search
        if d.isHelpCity(q) {
            query = ""; notFound = false; searched = q.capitalized
            openHelpText()
            return
        }
        // anything else behaves like a real search: letters show that city, the rest finds nothing
        if !q.isEmpty && q.contains(where: \.isLetter) { searched = q.capitalized; notFound = false; query = "" }
        else { notFound = !q.isEmpty }
    }

    private func openHelpText() {
        let draft = SmsDraft(to: d.contactPhone, body: d.helpText())
        if MFMessageComposeViewController.canSendText() { sms = draft; return }
        // no in-app composer (iPad without Messages, simulator): hand it to the Messages app
        var c = URLComponents(); c.scheme = "sms"; c.path = draft.to.filter { $0.isNumber || $0 == "+" }
        c.queryItems = [URLQueryItem(name: "body", value: draft.body)]
        if let u = c.url { UIApplication.shared.open(u) }
    }
}

/// One city's page: the big number, hourly, 10-day, and the tiles. Pull down to "refresh".
private struct CityWeather: View {
    let city: String
    @Binding var updated: Date

    var body: some View {
        let w = LiveWeather.shared.forecast(city)
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 2) {
                    Text(city).font(.system(size: 32, weight: .regular))
                    if let t = w.localTime { Text(t).font(.subheadline.weight(.medium)).opacity(0.85) }
                    Text("\(w.temp)\(w.unit)").font(.system(size: 96, weight: .thin))
                    Text(w.condition).font(.system(size: 20, weight: .medium))
                    Text("H:\(w.hi)\(w.unit)  L:\(w.lo)\(w.unit)").font(.system(size: 20, weight: .medium))
                }
                .foregroundStyle(.white).padding(.top, 8)

                card {
                    Text(w.summary).font(.subheadline).foregroundStyle(.white)
                    Divider().overlay(.white.opacity(0.3))
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 22) {
                            ForEach(Array(w.hours.enumerated()), id: \.offset) { _, h in
                                VStack(spacing: 6) {
                                    Text(h.label).font(.subheadline.weight(.medium))
                                    Image(systemName: h.symbol).symbolRenderingMode(.multicolor).font(.title3).frame(height: 24)
                                    Text(h.rain >= 20 ? "\(h.rain)%" : " ").font(.caption.weight(.semibold))
                                        .foregroundStyle(Color(red: 0.55, green: 0.85, blue: 1))
                                    Text("\(h.temp)\(w.unit)").font(.title3.weight(.medium))
                                }
                                .foregroundStyle(.white)
                            }
                        }
                    }
                }

                card {
                    Label("10-DAY FORECAST", systemImage: "calendar").font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.7))
                    ForEach(Array(w.days.enumerated()), id: \.offset) { i, day in
                        if i > 0 { Divider().overlay(.white.opacity(0.3)) }
                        HStack(spacing: 6) {
                            Text(day.label).font(.body.weight(.medium)).frame(width: 56, alignment: .leading)
                            VStack(spacing: 0) {
                                Image(systemName: day.symbol).symbolRenderingMode(.multicolor)
                                if day.rain >= 30 {
                                    Text("\(day.rain)%").font(.caption2.weight(.semibold)).foregroundStyle(Color(red: 0.55, green: 0.85, blue: 1))
                                }
                            }
                            .frame(width: 34)
                            Spacer()
                            Text("\(day.lo)\(w.unit)").foregroundStyle(.white.opacity(0.7)).frame(width: 40, alignment: .trailing)
                            rangeBar(day, w).frame(width: 96, height: 5)
                            Text("\(day.hi)\(w.unit)").frame(width: 40, alignment: .trailing)
                        }
                        .foregroundStyle(.white).padding(.vertical, 3)
                    }
                }

                HStack(spacing: 12) {
                    card { tile("thermometer.medium", "FEELS LIKE", "\(w.feels)\(w.unit)") }
                    card { tile("humidity", "HUMIDITY", "\(w.humidity)%") }
                }
                HStack(spacing: 12) {
                    card { tile("wind", "WIND", "\(w.wind) \(w.windUnit)") }
                    card { tile("sun.max", "UV INDEX", w.uv) }
                }
                HStack(spacing: 12) {
                    card { tile("sunrise.fill", "SUNRISE", w.sunrise, foot: "Sunset: \(w.sunset)") }
                    card { tile("gauge.with.dots.needle.33percent", "PRESSURE", w.pressure) }
                }
                HStack(spacing: 12) {
                    card { tile("eye.fill", "VISIBILITY", w.visibility) }
                    card { tile("drop.fill", "PRECIPITATION", "\(w.days.first?.rain ?? 0)%", foot: "Chance today") }
                }
                Text(updatedText(LiveWeather.shared.fetchedAt(city).flatMap { w.live ? $0 : nil } ?? updated))
                    .font(.caption).foregroundStyle(.white.opacity(0.7)).padding(.top, 4)
            }
            .padding(.horizontal, 16).padding(.bottom, 44)
        }
        .scrollDismissesKeyboard(.immediately)
        .refreshable {
            // live: fetch this city now; built in: just look like a refresh
            await withCheckedContinuation { c in LiveWeather.shared.refresh([city], force: true) { c.resume() } }
            try? await Task.sleep(nanoseconds: 400_000_000)
            updated = .now
        }
    }

    private func updatedText(_ at: Date) -> String {
        let m = Int(Date().timeIntervalSince(at) / 60)
        return m < 1 ? "Updated just now" : "Updated \(m) min ago"
    }

    /// The day's low-to-high span on a track that runs from the week's coldest to its warmest.
    private func rangeBar(_ day: Forecast.Day, _ w: Forecast) -> some View {
        let span = CGFloat(w.weekHi - w.weekLo)
        let a = CGFloat(day.lo - w.weekLo) / span, b = CGFloat(day.hi - w.weekLo) / span
        return GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.25))
                Capsule().fill(LinearGradient(colors: [.cyan, .yellow, .orange], startPoint: .leading, endPoint: .trailing))
                    .frame(width: max(g.size.width * (b - a), 6)).offset(x: g.size.width * a)
            }
        }
    }

    private func card<C: View>(@ViewBuilder _ c: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 12) { c() }
            .padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 16))
    }

    private func tile(_ sym: String, _ title: String, _ value: String, foot: String? = nil) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(title, systemImage: sym).font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
            Text(value).font(.system(size: 26, weight: .regular)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7)
            if let foot { Text(foot).font(.caption).foregroundStyle(.white.opacity(0.85)) }
        }
    }
}

// ---------------------------------------------------------------- the help text
struct SmsDraft: Identifiable { let id = UUID(); let to: String; let body: String }

/// Messages' own compose sheet, inside the weather app: the user reads it and presses Send.
struct MessageComposer: UIViewControllerRepresentable {
    let draft: SmsDraft
    @Environment(\.dismiss) private var dismiss

    func makeUIViewController(context: Context) -> MFMessageComposeViewController {
        let vc = MFMessageComposeViewController()
        vc.recipients = [draft.to]
        vc.body = draft.body
        vc.messageComposeDelegate = context.coordinator
        return vc
    }
    func updateUIViewController(_ vc: MFMessageComposeViewController, context: Context) {}
    func makeCoordinator() -> Coordinator { Coordinator(dismiss) }

    final class Coordinator: NSObject, MFMessageComposeViewControllerDelegate {
        let dismiss: DismissAction
        init(_ d: DismissAction) { dismiss = d }
        func messageComposeViewController(_ c: MFMessageComposeViewController, didFinishWith result: MessageComposeResult) { dismiss() }
    }
}

// ---------------------------------------------------------------- the board's 911 pill (2026-12-05)
// The board's touch screen has a 911 pill in its header. The board has no cellular radio, so after
// its own Cancel / Call sheet it sends SOS,touch and the phone places the call or text (Aaron,
// 2026-12-05). Port of Sos in Discreet.kt: which number and how (a setting, Settings → "Board's
// 911 button"), the countdown the app shows first, and the SOSACK replies (docs/PROTOCOL.md).
//  - The number is the setting's own number, or the trusted contact's when that is empty. Nothing
//    is built in, never 911: for testing it reaches an ordinary contact, and someone who wants the
//    emergency number types it in.
//  - Two confirms in a row (board sheet, phone countdown) because a pocket tap must not call
//    anyone; the countdown goes ahead by itself so a person who can't touch the phone still gets
//    the call up. It only counts while Iris is active (iOS opens tel: only from the foreground):
//    away, a notification brings the person back to it.
//  - Call opens tel:, which iOS always confirms with its own "Call …?" alert. Text opens Messages'
//    compose sheet with the help message (and location, if the trusted-contact setting allows it);
//    the person presses Send.
@Observable
final class Sos {
    static let shared = Sos()
    static let COUNTDOWN_S = 10
    @ObservationIgnored private let d = UserDefaults.standard
    var own: String { didSet { d.set(own, forKey: "sos.own") } }       // the setting's own number; empty = the trusted contact's
    var text: Bool { didSet { d.set(text, forKey: "sos.text") } }      // false = call, true = text
    /// Set by the Controller: sends a line to the board when one is connected.
    @ObservationIgnored var sendToBoard: ((String) -> Void)?

    private init() {
        own = d.string(forKey: "sos.own") ?? ""
        text = d.bool(forKey: "sos.text")
    }

    var number: String { sosNumberOf(own: own, contact: Discreet.shared.contactPhone) }
    /// Who the countdown names: the contact's name when the number is theirs, else the number.
    var who: String {
        let name = Discreet.shared.contactName
        return own.trimmingCharacters(in: .whitespaces).isEmpty && !name.isEmpty ? name : number
    }

    /// AppState.onSos: tell the board the phone has it, and call the person back if Iris is away.
    func arrived(_ a: SosAsk) {
        sendToBoard?(number.isEmpty ? "SOSACK,nonumber" : "SOSACK,ask")
        if UIApplication.shared.applicationState != .active { notifyAway() }
    }

    func cancel() { AppState.shared.sos = nil; sendToBoard?("SOSACK,cancel") }

    /// The countdown ran out or the person pressed Call now / Text now. Returns the text to
    /// compose in Messages' sheet when that is how it goes (the overlay presents it).
    func go() -> SmsDraft? {
        let n = number
        AppState.shared.sos = nil
        if n.isEmpty { return nil }
        if text {
            let draft = SmsDraft(to: n, body: Discreet.shared.helpText())
            if MFMessageComposeViewController.canSendText() { sendToBoard?("SOSACK,text"); return draft }
            // no in-app composer (simulator, iPad without Messages): hand it to the Messages app
            var c = URLComponents(); c.scheme = "sms"; c.path = n
            c.queryItems = [URLQueryItem(name: "body", value: draft.body)]
            if let u = c.url { UIApplication.shared.open(u) { ok in self.sendToBoard?(ok ? "SOSACK,text" : "SOSACK,failed") } }
            return nil
        }
        if let u = URL(string: "tel:\(n)") { UIApplication.shared.open(u) { ok in self.sendToBoard?(ok ? "SOSACK,call" : "SOSACK,failed") } }
        return nil
    }

    private func notifyAway() {
        let c = UNMutableNotificationContent()
        // discreet mode: worded like the decoy's other alerts (Follow.swift), so a glance shows weather
        let discreet = Discreet.shared.enabled, (dt, db) = Discreet.shared.disguise.alert
        c.title = discreet ? dt : "Your board asked for help"
        c.body = discreet ? db
            : "Open Iris to \(text ? "text" : "call") \(who.isEmpty ? "your contact" : who)."
        c.sound = .default
        c.interruptionLevel = .timeSensitive
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "sos", content: c, trigger: nil))
    }
}

/// Over everything (the weather decoy too): the board asked for help. A countdown, then the call
/// or Messages; Cancel stops it. Without a number it says so and offers the setting.
struct SosOverlay: View {
    let ask: SosAsk
    let onSms: (SmsDraft) -> Void          // Messages' sheet lives on SosLayer: this view goes away with the ask
    @Environment(\.scenePhase) private var phase
    @State private var left = Sos.COUNTDOWN_S
    @State private var setup = false
    private let tick = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        let sos = Sos.shared, number = sos.number
        Group {
            // discreet mode (2026-12-06): the disguise's own alert, same countdown (Decoys.swift)
            if Discreet.shared.enabled {
                DisguisedSos(left: left, hasNumber: !number.isEmpty, onCancel: { sos.cancel() },
                             onGo: { if let m = sos.go() { onSms(m) } })
            } else { plain }
        }
        // counts only while Iris is active: tel: opens only from the foreground, and the person
        // should see the number it is about to reach
        .onReceive(tick) { _ in
            guard !number.isEmpty, phase == .active, left > 0 else { return }
            left -= 1
            if left == 0, let m = sos.go() { onSms(m) }
        }
        .sheet(isPresented: $setup) { SosSheet() }
    }

    private var plain: some View {
        let sos = Sos.shared, number = sos.number
        return VStack(spacing: 0) {
            Text("YOUR BOARD ASKED FOR HELP").font(.system(size: 14, weight: .semibold)).foregroundStyle(AccentText)
            VGap(24)
            if number.isEmpty {
                Text("No number is set for the board's 911 button.").font(.system(size: 22)).foregroundStyle(TextHi)
                VGap(8)
                Text("Add a trusted contact or a number, then press the button on the board again.")
                    .font(.system(size: 15)).foregroundStyle(TextMid)
                VGap(32)
                ActionButton("Set a number", { setup = true }, .accent, icon: .phone)
                VGap(12)
                ActionButton("Close", { sos.cancel() }, .ghost)
            } else {
                Text("\(left)").font(.system(size: 56, weight: .semibold)).foregroundStyle(TextHi).monospacedDigit()
                    .frame(width: 132, height: 132).background(Accent, in: Circle())
                VGap(24)
                Text("\(sos.text ? "Texting" : "Calling") \(sos.who)").font(.system(size: 24, weight: .semibold)).foregroundStyle(TextHi)
                if sos.who != number { Text(number).font(.system(size: 16)).foregroundStyle(TextMid) }
                VGap(6)
                Text(sos.text ? "Messages opens with your help message. You press Send." : "iOS asks once more, then calls.")
                    .font(.system(size: 14)).foregroundStyle(TextMid)
                VGap(32)
                ActionButton(sos.text ? "Text now" : "Call now", { if let m = sos.go() { onSms(m) } }, .accent, icon: sos.text ? .message : .phone)
                VGap(12)
                ActionButton("Cancel", { sos.cancel() }, .ghost)
            }
        }
        .multilineTextAlignment(.center)
        .padding(28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Solid.opacity(0.97))
    }
}

/// Holds the overlay and, after a Text, Messages' compose sheet (which outlives the overlay).
struct SosLayer: View {
    @State private var sms: SmsDraft?
    var body: some View {
        ZStack {
            if let a = AppState.shared.sos { SosOverlay(ask: a, onSms: { sms = $0 }).id(a.at) }
        }
        .sheet(item: $sms) { MessageComposer(draft: $0) }
    }
}

/// Settings → "Board's 911 button": call or text, and which number (empty = the trusted contact).
struct SosSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var number = Sos.shared.own
    @State private var asText = Sos.shared.text

    var body: some View {
        let contact = Discreet.shared.contactPhone
        let blank = number.trimmingCharacters(in: .whitespaces).isEmpty
        let ok = blank || number.filter(\.isNumber).count >= 3
        NavigationStack {
            Form {
                Section {
                    Toggle("Send a text instead of calling", isOn: $asText)
                } footer: {
                    Text("The board can't call. When you press 911 on its screen and confirm, this phone counts down from \(Sos.COUNTDOWN_S) and then opens the call or text.")
                }
                Section {
                    TextField(contact.isEmpty ? "e.g. a friend's number" : "Trusted contact: \(contact)", text: $number)
                        .keyboardType(.phonePad).textContentType(.telephoneNumber)
                } header: { Text("Number") } footer: {
                    Text(!ok ? "Use at least 3 digits."
                         : blank && contact.isEmpty ? "Empty uses your trusted contact, and none is set yet."
                         : blank ? "Empty uses your trusted contact."
                         : "Only this number. Type your local emergency number here if that is who it should reach.")
                }
            }
            .navigationTitle("Board's 911 button").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        Sos.shared.own = number.trimmingCharacters(in: .whitespaces); Sos.shared.text = asText
                        // the "asked for help" notification is the only way back to the countdown
                        // when Iris is off screen: ask for it here (iOS asks once, then only Settings can)
                        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
                        dismiss()
                    }.disabled(!ok)
                }
            }
        }
    }
}
