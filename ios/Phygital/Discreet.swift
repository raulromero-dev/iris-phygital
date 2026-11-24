import SwiftUI
import CryptoKit

// Discreet mode (2026-11-23, pinup feedback: "what if the person you're hiding from picks up
// your phone?"). When it's on, the app opens as an ordinary weather app and goes back to it
// every time it leaves the screen, so the app switcher shows weather too. The way back in is
// typing your code into the weather app's city search: anything else just "searches" for that
// city. Nothing on the decoy says Phygital/Iris, and the board link keeps running underneath.
// Port: app/…/Discreet.kt (same rules, same wording).
//
// Not a security boundary against someone with the phone's files or a debugger: the code is a
// salted SHA-256 in UserDefaults and a short PIN can be brute-forced offline. It is meant for a
// glance over the shoulder or a quick look through the phone. Forgotten code: reinstall the app
// (which also deletes the log), said in Profile.

@Observable
final class Discreet {
    static let shared = Discreet()
    private let d = UserDefaults.standard

    var enabled: Bool { didSet { d.set(enabled, forKey: "discreet.on") } }
    var hidden: Bool                                   // showing the decoy right now
    var city: String { didSet { d.set(city, forKey: "discreet.city") } }

    static let MIN_CODE = 4, MAX_CODE = 8              // digits

    private init() {
        enabled = d.bool(forKey: "discreet.on")
        city = d.string(forKey: "discreet.city") ?? "Boston"
        hidden = d.bool(forKey: "discreet.on")         // a fresh launch opens on the decoy
    }

    var hasCode: Bool { d.string(forKey: "discreet.hash") != nil }

    static func validCode(_ c: String) -> Bool { (MIN_CODE...MAX_CODE).contains(c.count) && c.allSatisfy(\.isNumber) }

    func setCode(_ code: String) {
        let salt = UUID().uuidString
        d.set(salt, forKey: "discreet.salt")
        d.set(Self.hash(code, salt), forKey: "discreet.hash")
    }

    /// From the decoy's search box: true (and unhide) only for the exact code.
    func unlock(_ text: String) -> Bool {
        let t = text.trimmingCharacters(in: .whitespaces)
        guard enabled, let h = d.string(forKey: "discreet.hash"), let salt = d.string(forKey: "discreet.salt"),
              Self.hash(t, salt) == h else { return false }
        hidden = false
        return true
    }

    func hide() { if enabled { hidden = true } }

    private static func hash(_ code: String, _ salt: String) -> String {
        SHA256.hash(data: Data((salt + code).utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

// ---------------------------------------------------------------- the decoy
// Fake but steady weather: the numbers come from the date, the hour and the city name, so the
// screen looks the same if it's opened twice in a row, changes through the day, and is roughly
// right for the season in the northern hemisphere. No network: the app still never goes online.
struct FakeWeather {
    struct Hour { let label: String; let symbol: String; let temp: Int }
    struct Day { let label: String; let symbol: String; let lo: Int; let hi: Int }
    let temp: Int, hi: Int, lo: Int, condition: String, symbol: String, feels: Int, humidity: Int, wind: Int
    let hours: [Hour], days: [Day]
    let unit = "°"
    let windUnit: String

    private static let CONDITIONS = [("Sunny", "sun.max.fill"), ("Mostly Sunny", "sun.max.fill"), ("Partly Cloudy", "cloud.sun.fill"),
                                     ("Cloudy", "cloud.fill"), ("Light Rain", "cloud.drizzle.fill"), ("Showers", "cloud.rain.fill")]
    // typical daily high by month, °C (a temperate city; the decoy only has to look plausible)
    private static let MONTH_HI: [Double] = [3, 4, 9, 15, 21, 26, 29, 28, 24, 17, 11, 6]

    init(city: String, now: Date = .now) {
        let cal = Calendar.current
        let fahrenheit = Locale.current.measurementSystem == .us
        windUnit = fahrenheit ? "mph" : "km/h"
        func seed(_ dayOffset: Int) -> UInt64 {
            let day = cal.date(byAdding: .day, value: dayOffset, to: now)!
            let c = cal.dateComponents([.year, .month, .day], from: day)
            var h: UInt64 = 1469598103934665603                    // FNV-1a over city + date
            for b in "\(city.lowercased())|\(c.year!)-\(c.month!)-\(c.day!)".utf8 { h = (h ^ UInt64(b)) &* 1099511628211 }
            return h
        }
        func rnd(_ s: UInt64, _ k: UInt64) -> Double { Double((s &+ k &* 0x9E3779B97F4A7C15) >> 11 % 1000) / 1000 }
        func conv(_ c: Double) -> Int { Int((fahrenheit ? c * 9 / 5 + 32 : c).rounded()) }
        func dayHiLo(_ off: Int) -> (Double, Double, Int) {
            let s = seed(off)
            let m = cal.component(.month, from: cal.date(byAdding: .day, value: off, to: now)!) - 1
            let hiC = Self.MONTH_HI[m] + (rnd(s, 1) - 0.5) * 8
            let loC = hiC - 6 - rnd(s, 2) * 5
            return (hiC, loC, Int(rnd(s, 3) * Double(Self.CONDITIONS.count)) % Self.CONDITIONS.count)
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
        feels = conv(nowC - 1 - rnd(s0, 4) * 2); humidity = 45 + Int(rnd(s0, 5) * 40)
        wind = Int(Double(3 + Int(rnd(s0, 6) * 15)) * (fahrenheit ? 1 : 1.6))
        let hf = DateFormatter(); hf.dateFormat = "ha"
        hours = (0..<12).map { i in
            let t = cal.date(byAdding: .hour, value: i, to: now)!
            let hr = Double(cal.component(.hour, from: t))
            let night = hr < 6 || hr >= 18
            let sym = night && Self.CONDITIONS[ci].1.hasPrefix("sun") ? "moon.stars.fill"
                    : night && Self.CONDITIONS[ci].1 == "cloud.sun.fill" ? "cloud.moon.fill" : Self.CONDITIONS[ci].1
            // "Now" repeats the big number (it uses the minutes too), so the two never disagree
            return Hour(label: i == 0 ? "Now" : hf.string(from: t), symbol: sym, temp: i == 0 ? conv(nowC) : conv(at(hr, hiC, loC)))
        }
        let df = DateFormatter(); df.dateFormat = "EEE"
        days = (0..<7).map { i in
            let (h2, l2, c2) = dayHiLo(i)
            return Day(label: i == 0 ? "Today" : df.string(from: cal.date(byAdding: .day, value: i, to: now)!),
                       symbol: Self.CONDITIONS[c2].1, lo: conv(l2), hi: conv(h2))
        }
    }
}

/// The weather app the user sees in discreet mode. Its own look (sky blue, system font, SF
/// Symbols) and nothing from Phygital's palette or wording.
struct WeatherDecoy: View {
    let d = Discreet.shared
    @State private var query = ""
    @State private var shownCity: String?                   // a searched city, until the app hides again
    @State private var notFound = false
    @FocusState private var searching: Bool

    var body: some View {
        let city = shownCity ?? d.city
        let w = FakeWeather(city: city)
        ZStack {
            LinearGradient(colors: [Color(red: 0.29, green: 0.53, blue: 0.84), Color(red: 0.55, green: 0.74, blue: 0.93)],
                           startPoint: .top, endPoint: .bottom).ignoresSafeArea()
            ScrollView {
                VStack(spacing: 18) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").foregroundStyle(.white.opacity(0.7))
                        TextField("", text: $query, prompt: Text("Search for a city").foregroundStyle(.white.opacity(0.7)))
                            .foregroundStyle(.white).tint(.white).focused($searching)
                            .submitLabel(.search).autocorrectionDisabled().textInputAutocapitalization(.words)
                            .onSubmit(search)
                        if !query.isEmpty {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(.white.opacity(0.7)).onTapGesture { query = "" }
                        }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 10)
                    .background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 12))
                    if notFound {
                        Text("No results").font(.subheadline).foregroundStyle(.white.opacity(0.85))
                    }

                    VStack(spacing: 2) {
                        Text(city).font(.system(size: 32, weight: .regular))
                        Text("\(w.temp)\(w.unit)").font(.system(size: 96, weight: .thin))
                        Text(w.condition).font(.system(size: 20, weight: .medium))
                        Text("H:\(w.hi)\(w.unit)  L:\(w.lo)\(w.unit)").font(.system(size: 20, weight: .medium))
                    }
                    .foregroundStyle(.white).padding(.top, 8)

                    card {
                        Text("\(w.condition) for the next few hours. Wind gusts up to \(w.wind * 3 / 2) \(w.windUnit).")
                            .font(.subheadline).foregroundStyle(.white)
                        Divider().overlay(.white.opacity(0.3))
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 22) {
                                ForEach(Array(w.hours.enumerated()), id: \.offset) { _, h in
                                    VStack(spacing: 10) {
                                        Text(h.label).font(.subheadline.weight(.medium))
                                        Image(systemName: h.symbol).symbolRenderingMode(.multicolor).font(.title3).frame(height: 24)
                                        Text("\(h.temp)\(w.unit)").font(.title3.weight(.medium))
                                    }
                                    .foregroundStyle(.white)
                                }
                            }
                        }
                    }

                    card {
                        Label("7-DAY FORECAST", systemImage: "calendar").font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.7))
                        ForEach(Array(w.days.enumerated()), id: \.offset) { i, day in
                            if i > 0 { Divider().overlay(.white.opacity(0.3)) }
                            HStack {
                                Text(day.label).font(.body.weight(.medium)).frame(width: 64, alignment: .leading)
                                Image(systemName: day.symbol).symbolRenderingMode(.multicolor).frame(width: 30)
                                Spacer()
                                Text("\(day.lo)\(w.unit)").foregroundStyle(.white.opacity(0.7)).frame(width: 40, alignment: .trailing)
                                Capsule().fill(LinearGradient(colors: [.cyan, .yellow, .orange], startPoint: .leading, endPoint: .trailing))
                                    .frame(width: 90, height: 5)
                                Text("\(day.hi)\(w.unit)").frame(width: 40, alignment: .trailing)
                            }
                            .foregroundStyle(.white).padding(.vertical, 4)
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
                }
                .padding(.horizontal, 16).padding(.bottom, 30)
            }
            .scrollDismissesKeyboard(.immediately)
        }
        .preferredColorScheme(.dark)
    }

    private func search() {
        let q = query.trimmingCharacters(in: .whitespaces)
        if d.unlock(q) { query = ""; shownCity = nil; notFound = false; return }
        // anything else behaves like a real search: letters show that city, the rest finds nothing
        if !q.isEmpty && q.contains(where: \.isLetter) { shownCity = q.capitalized; notFound = false; query = "" }
        else { notFound = !q.isEmpty }
    }

    private func card<C: View>(@ViewBuilder _ c: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 12) { c() }
            .padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(.white.opacity(0.16), in: RoundedRectangle(cornerRadius: 16))
    }

    private func tile(_ sym: String, _ title: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Label(title, systemImage: sym).font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.7))
            Text(value).font(.system(size: 30, weight: .regular)).foregroundStyle(.white)
        }
    }
}
