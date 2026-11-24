import SwiftUI
import CryptoKit
import CoreLocation
import MessageUI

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
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in UserDefaults and a short PIN can be brute-forced offline. It is meant for a
// glance over the shoulder or a quick look through the phone. Forgotten code: reinstall the app
// (which also deletes the log), said in Profile.

@Observable
final class Discreet: NSObject, CLLocationManagerDelegate {
    static let shared = Discreet()
    @ObservationIgnored private let d = UserDefaults.standard

    var enabled: Bool { didSet { d.set(enabled, forKey: "discreet.on"); applyIcon() } }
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
    static let ICON = "WeatherIcon"                    // Assets.xcassets/WeatherIcon.appiconset

    private override init() {
        enabled = d.bool(forKey: "discreet.on")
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
            let want: String? = self.enabled ? Self.ICON : nil
            if app.alternateIconName != want { app.setAlternateIconName(want) { _ in } }
        }
    }

    private static func hash(_ code: String, _ salt: String) -> String {
        SHA256.hash(data: Data((salt + code).utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

// ---------------------------------------------------------------- the decoy
// Fake but steady weather: the numbers come from the date, the hour and the city name, so the
// screen looks the same if it's opened twice in a row, changes through the day, and is roughly
// right for the season in the northern hemisphere. No network: the app still never goes online.
struct FakeWeather {
    struct Hour { let label: String; let symbol: String; let temp: Int; let rain: Int }
    struct Day { let label: String; let symbol: String; let lo: Int; let hi: Int; let rain: Int }
    let temp: Int, hi: Int, lo: Int, condition: String, symbol: String, feels: Int, humidity: Int, wind: Int
    let hours: [Hour], days: [Day]
    let weekLo: Int, weekHi: Int                         // ends of the per-day bars
    let sunrise: String, sunset: String, pressure: String, visibility: String, summary: String
    let unit = "°"
    let windUnit: String

    private static let CONDITIONS = [("Sunny", "sun.max.fill"), ("Mostly Sunny", "sun.max.fill"), ("Partly Cloudy", "cloud.sun.fill"),
                                     ("Cloudy", "cloud.fill"), ("Light Rain", "cloud.drizzle.fill"), ("Showers", "cloud.rain.fill")]
    // typical daily high by month, °C (a temperate city; the decoy only has to look plausible)
    private static let MONTH_HI: [Double] = [3, 4, 9, 15, 21, 26, 29, 28, 24, 17, 11, 6]
    // sunrise / sunset by month around 42° N, local clock time in minutes (DST from March to October)
    private static let SUNRISE = [430, 410, 370, 375, 335, 310, 320, 350, 385, 420, 395, 425]
    private static let SUNSET = [1000, 1040, 1075, 1165, 1195, 1220, 1215, 1185, 1135, 1085, 995, 975]

    init(city: String, now: Date = .now) {
        let cal = Calendar.current
        let us = Locale.current.measurementSystem == .us
        windUnit = us ? "mph" : "km/h"
        func seed(_ dayOffset: Int) -> UInt64 {
            let day = cal.date(byAdding: .day, value: dayOffset, to: now)!
            let c = cal.dateComponents([.year, .month, .day], from: day)
            var h: UInt64 = 1469598103934665603                    // FNV-1a over city + date
            for b in "\(city.lowercased())|\(c.year!)-\(c.month!)-\(c.day!)".utf8 { h = (h ^ UInt64(b)) &* 1099511628211 }
            return h
        }
        func rnd(_ s: UInt64, _ k: UInt64) -> Double { Double((s &+ k &* 0x9E3779B97F4A7C15) >> 11 % 1000) / 1000 }
        func conv(_ c: Double) -> Int { Int((us ? c * 9 / 5 + 32 : c).rounded()) }
        func dayHiLo(_ off: Int) -> (Double, Double, Int) {
            let s = seed(off)
            let m = cal.component(.month, from: cal.date(byAdding: .day, value: off, to: now)!) - 1
            let hiC = Self.MONTH_HI[m] + (rnd(s, 1) - 0.5) * 8
            let loC = hiC - 6 - rnd(s, 2) * 5
            return (hiC, loC, Int(rnd(s, 3) * Double(Self.CONDITIONS.count)) % Self.CONDITIONS.count)
        }
        // chance of rain: high on rain days, a little on cloudy ones, none when sunny
        func rainChance(_ ci: Int, _ s: UInt64, _ k: UInt64) -> Int {
            let base = ci >= 4 ? 45.0 : ci == 3 ? 10.0 : 0.0
            let spread = ci >= 4 ? 45.0 : ci == 3 ? 20.0 : 0.0
            return Int((base + rnd(s, k) * spread) / 10).clamped(0, 10) * 10
        }
        // daily curve: coldest around 5 am, warmest around 3 pm
        func at(_ hour: Double, _ hiC: Double, _ loC: Double) -> Double {
            let x = cos((hour - 15) / 24 * 2 * .pi)
            return loC + (hiC - loC) * (x + 1) / 2
        }
        let (hiC, loC, ci) = dayHiLo(0)
        let h = Double(cal.component(.hour, from: now)) + Double(cal.component(.minute, from: now)) / 60
        let nowC = at(h, hiC, loC)
        temp = conv(nowC); hi = conv(hiC); lo = conv(loC)
        (condition, symbol) = Self.CONDITIONS[ci]
        let s0 = seed(0)
        feels = conv(nowC - 1 - rnd(s0, 4) * 2); humidity = 45 + Int(rnd(s0, 5) * 40) + (ci >= 4 ? 10 : 0)
        wind = Int(Double(3 + Int(rnd(s0, 6) * 15)) * (us ? 1 : 1.6))
        let hPa = 1004 + rnd(s0, 7) * 22 - (ci >= 4 ? 8 : 0)
        pressure = us ? String(format: "%.2f inHg", hPa * 0.02953) : String(format: "%.0f hPa", hPa)
        let visKm = ci >= 4 ? 6 + rnd(s0, 8) * 8 : 16.0
        visibility = us ? "\(Int((visKm * 0.621).rounded())) mi" : "\(Int(visKm.rounded())) km"
        let m = cal.component(.month, from: now) - 1
        let tf = DateFormatter(); tf.timeStyle = .short
        func clock(_ mins: Int) -> String { tf.string(from: cal.date(bySettingHour: mins / 60, minute: mins % 60, second: 0, of: now)!) }
        let rise = Self.SUNRISE[m] + Int(rnd(s0, 9) * 4), set = Self.SUNSET[m] - Int(rnd(s0, 10) * 4)
        sunrise = clock(rise); sunset = clock(set)
        let hf = DateFormatter(); hf.dateFormat = "ha"
        hours = (0..<12).map { i in
            let t = cal.date(byAdding: .hour, value: i, to: now)!
            let hr = Double(cal.component(.hour, from: t))
            let mins = Int(hr) * 60
            let night = mins < rise || mins >= set
            let sym = night && Self.CONDITIONS[ci].1.hasPrefix("sun") ? "moon.stars.fill"
                    : night && Self.CONDITIONS[ci].1 == "cloud.sun.fill" ? "cloud.moon.fill" : Self.CONDITIONS[ci].1
            // "Now" repeats the big number (it uses the minutes too), so the two never disagree
            return Hour(label: i == 0 ? "Now" : hf.string(from: t), symbol: sym,
                        temp: i == 0 ? conv(nowC) : conv(at(hr, hiC, loC)), rain: rainChance(ci, s0, 20 + UInt64(i)))
        }
        let df = DateFormatter(); df.dateFormat = "EEE"
        days = (0..<10).map { i in
            let (h2, l2, c2) = dayHiLo(i)
            return Day(label: i == 0 ? "Today" : df.string(from: cal.date(byAdding: .day, value: i, to: now)!),
                       symbol: Self.CONDITIONS[c2].1, lo: conv(l2), hi: conv(h2), rain: rainChance(c2, seed(i), 11))
        }
        weekLo = days.map(\.lo).min() ?? lo; weekHi = max(days.map(\.hi).max() ?? hi, (days.map(\.lo).min() ?? lo) + 1)
        let wet = hours.first(where: { $0.rain >= 40 })
        summary = wet != nil ? "Rain likely around \(wet!.label == "Now" ? "now" : wet!.label). Wind gusts up to \(wind * 3 / 2) \(windUnit)."
                             : "\(condition) for the next few hours. Wind gusts up to \(wind * 3 / 2) \(windUnit)."
    }
}

private extension Int { func clamped(_ a: Int, _ b: Int) -> Int { Swift.min(Swift.max(self, a), b) } }

/// The weather app the user sees in discreet mode. Its own look (sky blue, system font, SF
/// Symbols) and nothing from Phygital's palette or wording.
struct WeatherDecoy: View {
    let d = Discreet.shared
    @State private var query = ""
    @State private var searched: String?                    // a searched city, shown with Cancel / Add
    @State private var notFound = false
    @State private var page = 0
    @State private var updated = Date().addingTimeInterval(-7 * 60)   // "Updated 7 min ago" on open
    @State private var sms: SmsDraft?
    @FocusState private var searching: Bool

    var body: some View {
        ZStack {
            LinearGradient(colors: [Color(red: 0.29, green: 0.53, blue: 0.84), Color(red: 0.55, green: 0.74, blue: 0.93)],
                           startPoint: .top, endPoint: .bottom).ignoresSafeArea()
            VStack(spacing: 0) {
                if let s = searched {
                    HStack {
                        Button("Cancel") { searched = nil }
                        Spacer()
                        if !d.cities.contains(where: { $0.caseInsensitiveCompare(s) == .orderedSame }) {
                            Button("Add") { d.addCity(s); page = d.cities.count - 1; searched = nil }.fontWeight(.semibold)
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
        .onAppear { d.warmLocation() }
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
        let w = FakeWeather(city: city)
        ScrollView {
            VStack(spacing: 18) {
                VStack(spacing: 2) {
                    Text(city).font(.system(size: 32, weight: .regular))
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
                    card { tile("sun.max", "UV INDEX", w.symbol.hasPrefix("sun") ? "3" : "1") }
                }
                HStack(spacing: 12) {
                    card { tile("sunrise.fill", "SUNRISE", w.sunrise, foot: "Sunset: \(w.sunset)") }
                    card { tile("gauge.with.dots.needle.33percent", "PRESSURE", w.pressure) }
                }
                HStack(spacing: 12) {
                    card { tile("eye.fill", "VISIBILITY", w.visibility) }
                    card { tile("drop.fill", "PRECIPITATION", w.days[0].rain >= 30 ? "\(w.days[0].rain)%" : "0%", foot: "Chance today") }
                }
                Text(updatedText).font(.caption).foregroundStyle(.white.opacity(0.7)).padding(.top, 4)
            }
            .padding(.horizontal, 16).padding(.bottom, 44)
        }
        .scrollDismissesKeyboard(.immediately)
        .refreshable {
            try? await Task.sleep(nanoseconds: 900_000_000)   // a real app would be fetching
            updated = .now
        }
    }

    private var updatedText: String {
        let m = Int(Date().timeIntervalSince(updated) / 60)
        return m < 1 ? "Updated just now" : "Updated \(m) min ago"
    }

    /// The day's low-to-high span on a track that runs from the week's coldest to its warmest.
    private func rangeBar(_ day: FakeWeather.Day, _ w: FakeWeather) -> some View {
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
