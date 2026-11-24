import Foundation
import Observation

// The weather behind discreet mode's disguise (2026-11-24, split out of Discreet.swift).
// Port: app/…/Weather.kt (same table, same rules).
//
// Two sources, so the disguise matches the sky outside without giving anything away:
//  - Built in (offline): 71 big cities with their own time zone, coordinates and typical climate
//    (mean daily high per month, day-night range, how often it rains per month). Every city shows
//    its own local time, day or night, sunrise/sunset (from its latitude) and weather that fits
//    its season. The numbers are made up but steady (seeded by city + local date). A city that
//    isn't in the table gets a generic temperate climate on the phone's own clock.
//  - Live (optional, Profile → Live weather, on by default): real weather from Open-Meteo
//    (api.open-meteo.com, free, no account) for SAVED cities that are in the table. Only their
//    coordinates are sent, never a city name or anything typed in the search, so the unlock code
//    and the help city can't leak. Fetched when the weather screen shows (at most every 30 min per
//    city) or on pull to refresh, cached on the phone, used for 6 hours, then the built-in model
//    takes over again. No signal or an error: the built-in model, silently.
// Climate figures are rounded typical values from memory, not a dataset: plausible, not exact.

struct City {
    let name: String, aliases: [String], tz: String, lat: Double, lon: Double
    let highs: [Int], range: Int, wet: String
    init(_ n: String, _ a: [String], _ tz: String, _ lat: Double, _ lon: Double, _ hi: [Int], _ r: Int, _ w: String) {
        name = n; aliases = a; self.tz = tz; self.lat = lat; self.lon = lon; highs = hi; range = r; wet = w
    }
    var zone: TimeZone { TimeZone(identifier: tz) ?? .current }
    func wetness(_ month: Int) -> Double { Double(Array(wet)[month].wholeNumberValue ?? 3) / 10 }

    static func key(_ s: String) -> String {
        s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .init(identifier: "en_US"))
            .filter { $0.isLetter || $0 == " " }.trimmingCharacters(in: .whitespaces)
    }
    /// A table city by name or other name ("NYC", "São Paulo"), or nil.
    static func find(_ name: String) -> City? {
        let k = key(name)
        return ALL.first { key($0.name) == k || $0.aliases.contains(where: { key($0) == k }) }
    }

    static let ALL: [City] = [
    // name, other names, time zone, lat, lon, mean daily high °C Jan…Dec, day–night range °C, rain-day tenths Jan…Dec
    City("New York", ["nyc", "new york city", "manhattan", "brooklyn"], "America/New_York", 40.71, -74.01, [4, 6, 10, 17, 22, 27, 29, 29, 25, 18, 12, 7], 8, "333333333333"),
    City("Boston", ["cambridge", "somerville"], "America/New_York", 42.36, -71.06, [2, 4, 8, 14, 20, 25, 28, 27, 23, 17, 11, 5], 9, "333333333333"),
    City("Washington", ["washington dc", "dc"], "America/New_York", 38.91, -77.04, [7, 9, 14, 20, 25, 30, 32, 31, 27, 21, 14, 9], 9, "333333333333"),
    City("Philadelphia", ["philly"], "America/New_York", 39.95, -75.17, [5, 7, 12, 18, 24, 29, 31, 30, 26, 19, 13, 7], 9, "333333333333"),
    City("Atlanta", [], "America/New_York", 33.75, -84.39, [12, 15, 19, 23, 27, 31, 32, 32, 29, 23, 18, 13], 10, "444333433333"),
    City("Miami", [], "America/New_York", 25.76, -80.19, [24, 25, 26, 28, 30, 31, 32, 32, 31, 29, 27, 25], 7, "222335666532"),
    City("Chicago", [], "America/Chicago", 41.88, -87.63, [0, 2, 8, 15, 21, 27, 29, 28, 24, 17, 9, 2], 8, "333444333333"),
    City("Houston", [], "America/Chicago", 29.76, -95.37, [17, 19, 23, 26, 30, 33, 34, 35, 32, 28, 22, 18], 10, "333333333333"),
    City("Dallas", [], "America/Chicago", 32.78, -96.8, [14, 16, 21, 25, 29, 33, 36, 36, 32, 26, 19, 14], 11, "333443323333"),
    City("Austin", [], "America/Chicago", 30.27, -97.74, [17, 19, 23, 27, 30, 34, 36, 36, 33, 28, 22, 17], 11, "333433223333"),
    City("San Antonio", [], "America/Chicago", 29.42, -98.49, [17, 20, 24, 28, 31, 34, 35, 36, 33, 28, 22, 18], 11, "333333223333"),
    City("New Orleans", [], "America/Chicago", 29.95, -90.07, [17, 19, 22, 26, 29, 32, 33, 33, 31, 27, 22, 18], 9, "333334544233"),
    City("Nashville", [], "America/Chicago", 36.16, -86.78, [8, 11, 16, 22, 26, 31, 32, 32, 28, 22, 15, 10], 10, "444443333333"),
    City("Minneapolis", [], "America/Chicago", 44.98, -93.27, [-5, -2, 5, 14, 21, 26, 28, 27, 22, 14, 5, -3], 9, "222344433322"),
    City("Detroit", [], "America/Detroit", 42.33, -83.05, [0, 2, 8, 15, 22, 27, 29, 28, 24, 17, 9, 3], 8, "444444333344"),
    City("Denver", [], "America/Denver", 39.74, -104.99, [7, 8, 12, 16, 21, 28, 31, 30, 26, 19, 12, 7], 15, "222233332222"),
    City("Phoenix", [], "America/Phoenix", 33.45, -112.07, [19, 21, 25, 29, 35, 40, 41, 40, 38, 31, 24, 19], 13, "111100211111"),
    City("Las Vegas", ["vegas"], "America/Los_Angeles", 36.17, -115.14, [14, 17, 21, 26, 31, 37, 40, 39, 34, 27, 19, 14], 13, "111100111111"),
    City("Los Angeles", ["la"], "America/Los_Angeles", 34.05, -118.24, [20, 20, 21, 22, 23, 25, 28, 29, 28, 26, 23, 20], 9, "222100000112"),
    City("San Diego", [], "America/Los_Angeles", 32.72, -117.16, [19, 19, 19, 20, 21, 22, 24, 25, 25, 23, 21, 19], 7, "222100000112"),
    City("San Francisco", ["sf"], "America/Los_Angeles", 37.77, -122.42, [14, 16, 17, 18, 19, 21, 21, 22, 23, 21, 17, 14], 7, "554200000245"),
    City("Seattle", [], "America/Los_Angeles", 47.61, -122.33, [8, 9, 12, 15, 18, 21, 25, 25, 21, 15, 10, 7], 6, "766543223677"),
    City("Portland", [], "America/Los_Angeles", 45.52, -122.68, [8, 10, 13, 16, 20, 23, 28, 28, 24, 17, 11, 8], 8, "766543123677"),
    City("Honolulu", [], "Pacific/Honolulu", 21.31, -157.86, [27, 27, 27, 28, 29, 30, 31, 31, 31, 30, 29, 27], 7, "333222223334"),
    City("Anchorage", [], "America/Anchorage", 61.22, -149.9, [-6, -4, 0, 6, 13, 17, 18, 17, 12, 4, -3, -5], 7, "333223454443"),
    City("Toronto", [], "America/Toronto", 43.65, -79.38, [-1, 0, 5, 12, 19, 24, 27, 26, 22, 14, 7, 1], 8, "444444333444"),
    City("Montreal", ["montréal"], "America/Toronto", 45.5, -73.57, [-5, -3, 3, 11, 19, 24, 26, 25, 20, 13, 5, -2], 9, "444444444444"),
    City("Vancouver", [], "America/Vancouver", 49.28, -123.12, [7, 8, 10, 13, 17, 20, 22, 22, 19, 14, 9, 6], 6, "766543223677"),
    City("Mexico City", ["cdmx", "ciudad de mexico"], "America/Mexico_City", 19.43, -99.13, [22, 24, 26, 27, 27, 25, 24, 24, 23, 23, 23, 22], 13, "111237776311"),
    City("Bogota", ["bogotá"], "America/Bogota", 4.71, -74.07, [20, 20, 20, 19, 19, 19, 19, 19, 19, 19, 19, 19], 11, "455776556775"),
    City("Lima", [], "America/Lima", -12.05, -77.04, [26, 27, 26, 24, 22, 20, 19, 19, 19, 20, 22, 24], 6, "000000000000"),
    City("Sao Paulo", ["são paulo"], "America/Sao_Paulo", -23.55, -46.63, [28, 29, 28, 26, 24, 23, 23, 24, 25, 26, 27, 28], 9, "766433224566"),
    City("Rio de Janeiro", ["rio"], "America/Sao_Paulo", -22.91, -43.17, [30, 31, 30, 28, 26, 25, 25, 26, 26, 27, 28, 29], 7, "544433323445"),
    City("Buenos Aires", [], "America/Argentina/Buenos_Aires", -34.6, -58.38, [30, 29, 26, 23, 19, 16, 15, 17, 19, 22, 25, 28], 9, "333333333333"),
    City("London", [], "Europe/London", 51.51, -0.13, [8, 9, 12, 15, 18, 21, 23, 23, 20, 16, 11, 8], 6, "555444444555"),
    City("Dublin", [], "Europe/Dublin", 53.35, -6.26, [8, 9, 10, 13, 15, 18, 20, 19, 17, 14, 10, 8], 6, "666555555666"),
    City("Paris", [], "Europe/Paris", 48.86, 2.35, [7, 9, 13, 16, 20, 23, 25, 25, 21, 16, 10, 7], 7, "444444333444"),
    City("Amsterdam", [], "Europe/Amsterdam", 52.37, 4.9, [6, 7, 10, 14, 18, 20, 22, 22, 19, 15, 10, 7], 6, "555444445555"),
    City("Berlin", [], "Europe/Berlin", 52.52, 13.4, [3, 5, 9, 15, 19, 22, 24, 24, 19, 14, 8, 4], 7, "444444444444"),
    City("Vienna", ["wien"], "Europe/Vienna", 48.21, 16.37, [3, 5, 10, 16, 21, 24, 26, 26, 21, 15, 8, 4], 8, "444444444444"),
    City("Prague", ["praha"], "Europe/Prague", 50.08, 14.44, [2, 4, 9, 14, 19, 22, 24, 24, 19, 13, 7, 3], 8, "444444444444"),
    City("Copenhagen", [], "Europe/Copenhagen", 55.68, 12.57, [3, 3, 6, 11, 16, 19, 22, 21, 18, 13, 8, 5], 6, "555444455555"),
    City("Stockholm", [], "Europe/Stockholm", 59.33, 18.07, [0, 0, 4, 10, 16, 20, 23, 21, 16, 10, 5, 2], 6, "444333444555"),
    City("Oslo", [], "Europe/Oslo", 59.91, 10.75, [-1, 0, 4, 10, 16, 20, 22, 21, 16, 9, 4, 0], 6, "444333445555"),
    City("Madrid", [], "Europe/Madrid", 40.42, -3.7, [10, 12, 16, 18, 22, 28, 32, 31, 26, 19, 13, 10], 11, "222322011232"),
    City("Barcelona", [], "Europe/Madrid", 41.39, 2.17, [14, 15, 17, 19, 22, 26, 29, 29, 26, 22, 17, 14], 7, "222322123322"),
    City("Lisbon", ["lisboa"], "Europe/Lisbon", 38.72, -9.14, [15, 16, 19, 20, 23, 26, 28, 29, 27, 23, 18, 15], 7, "443321002344"),
    City("Rome", ["roma"], "Europe/Rome", 41.9, 12.5, [12, 14, 16, 19, 24, 28, 31, 31, 27, 22, 17, 13], 10, "333322112344"),
    City("Athens", [], "Europe/Athens", 37.98, 23.73, [13, 14, 16, 20, 25, 30, 33, 33, 29, 24, 19, 15], 8, "443221001234"),
    City("Istanbul", [], "Europe/Istanbul", 41.01, 28.98, [9, 9, 12, 16, 21, 26, 28, 29, 25, 20, 15, 11], 6, "554332223455"),
    City("Moscow", [], "Europe/Moscow", 55.76, 37.62, [-4, -3, 3, 11, 19, 22, 24, 22, 16, 9, 1, -3], 7, "555444455555"),
    City("Cairo", [], "Africa/Cairo", 30.04, 31.24, [19, 21, 24, 28, 32, 34, 35, 35, 33, 30, 25, 21], 11, "000000000000"),
    City("Lagos", [], "Africa/Lagos", 6.52, 3.38, [32, 33, 33, 32, 31, 29, 28, 28, 29, 30, 31, 32], 7, "112456756432"),
    City("Nairobi", [], "Africa/Nairobi", -1.29, 36.82, [26, 27, 26, 24, 23, 22, 21, 22, 24, 25, 23, 24], 12, "224763222354"),
    City("Johannesburg", [], "Africa/Johannesburg", -26.2, 28.05, [26, 25, 24, 21, 19, 16, 17, 19, 23, 24, 25, 26], 12, "665321001356"),
    City("Cape Town", [], "Africa/Johannesburg", -33.92, 18.42, [27, 27, 26, 23, 20, 18, 17, 18, 19, 22, 24, 26], 10, "112355553221"),
    City("Dubai", [], "Asia/Dubai", 25.2, 55.27, [24, 25, 28, 33, 38, 40, 41, 41, 39, 35, 30, 26], 9, "110000000001"),
    City("Mumbai", ["bombay"], "Asia/Kolkata", 19.08, 72.88, [31, 31, 32, 33, 33, 32, 30, 29, 30, 33, 33, 32], 7, "000008998200"),
    City("Delhi", ["new delhi"], "Asia/Kolkata", 28.61, 77.21, [20, 23, 29, 36, 40, 39, 35, 34, 34, 33, 28, 22], 11, "111112664100"),
    City("Bangkok", [], "Asia/Bangkok", 13.76, 100.5, [32, 33, 34, 35, 34, 33, 33, 32, 32, 32, 32, 31], 8, "011246667641"),
    City("Singapore", [], "Asia/Singapore", 1.35, 103.82, [30, 31, 32, 32, 32, 31, 31, 31, 31, 31, 31, 30], 7, "556566666666"),
    City("Jakarta", [], "Asia/Jakarta", -6.21, 106.85, [30, 30, 31, 32, 32, 32, 32, 32, 33, 33, 32, 31], 7, "887654434567"),
    City("Manila", [], "Asia/Manila", 14.6, 120.98, [30, 31, 32, 34, 34, 33, 31, 31, 31, 31, 31, 30], 7, "111124777643"),
    City("Hong Kong", [], "Asia/Hong_Kong", 22.32, 114.17, [19, 19, 22, 25, 29, 30, 31, 31, 30, 28, 24, 20], 5, "233456766322"),
    City("Shanghai", [], "Asia/Shanghai", 31.23, 121.47, [8, 10, 14, 20, 25, 28, 32, 32, 28, 23, 17, 11], 7, "444455544334"),
    City("Beijing", [], "Asia/Shanghai", 39.9, 116.41, [2, 6, 13, 21, 27, 31, 31, 30, 26, 19, 10, 3], 11, "111122542111"),
    City("Seoul", [], "Asia/Seoul", 37.57, 126.98, [2, 5, 11, 18, 23, 27, 29, 30, 26, 20, 12, 4], 9, "222333653322"),
    City("Tokyo", [], "Asia/Tokyo", 35.68, 139.69, [10, 10, 14, 19, 23, 26, 30, 31, 27, 22, 17, 12], 8, "223444544432"),
    City("Sydney", [], "Australia/Sydney", -33.87, 151.21, [26, 26, 25, 23, 20, 18, 17, 19, 21, 23, 24, 25], 8, "444444333444"),
    City("Melbourne", [], "Australia/Melbourne", -37.81, 144.96, [26, 26, 24, 21, 17, 15, 14, 15, 17, 20, 22, 24], 11, "333344444443"),
    City("Auckland", [], "Pacific/Auckland", -36.85, 174.76, [24, 24, 23, 21, 18, 16, 15, 15, 17, 18, 20, 22], 7, "333455555443"),
    ]
}

// ---------------------------------------------------------------- sun
enum Sun {
    /// Sunrise and sunset for a day (NOAA approximation, −0.833° for refraction). Polar day/night
    /// is clamped to a 2-hour or 22-hour day so the screen never shows nonsense.
    static func times(lat: Double, lon: Double, day: Date, zone: TimeZone) -> (Date, Date) {
        var cal = Calendar(identifier: .gregorian); cal.timeZone = zone
        let n = Double(cal.ordinality(of: .day, in: .year, for: day) ?? 1)
        let rad = Double.pi / 180
        let decl = -23.44 * cos(2 * .pi / 365 * (n + 10)) * rad
        let b = 2 * Double.pi * (n - 81) / 364
        let eot = 9.87 * sin(2 * b) - 7.53 * cos(b) - 1.5 * sin(b)          // minutes
        var cosW = (sin(-0.833 * rad) - sin(lat * rad) * sin(decl)) / (cos(lat * rad) * cos(decl))
        cosW = min(max(cosW, -0.966), 0.966)                                 // 2 h … 22 h of daylight
        let w = acos(cosW) / rad / 15                                         // hours
        let noonUTC = 12 - lon / 15 - eot / 60
        let midnight = cal.startOfDay(for: day)
        let off = Double(zone.secondsFromGMT(for: day)) / 3600
        let rise = midnight.addingTimeInterval((noonUTC - w + off) * 3600)
        let set = midnight.addingTimeInterval((noonUTC + w + off) * 3600)
        return (rise, set)
    }
}

// ---------------------------------------------------------------- forecast
/// What the weather screen shows for one city, from either source.
struct Forecast {
    struct Hour { let label: String; let symbol: String; let temp: Int; let rain: Int }
    struct Day { let label: String; let symbol: String; let lo: Int; let hi: Int; let rain: Int }
    enum Sky { case clear, cloudy, wet }
    var temp = 0, hi = 0, lo = 0, feels = 0, humidity = 0, wind = 0, gust = 0
    var condition = "", symbol = "", summary = "", uv = "", sunrise = "", sunset = "", pressure = "", visibility = ""
    var hours: [Hour] = [], days: [Day] = []
    var weekLo = 0, weekHi = 1
    var night = false, sky = Sky.clear
    var localTime: String?                               // set when the city's clock differs from the phone's
    var live = false
    let unit = "°"
    static var us: Bool { Locale.current.measurementSystem == .us }
    var windUnit: String { Self.us ? "mph" : "km/h" }

    static func temp(_ c: Double) -> Int { Int((us ? c * 9 / 5 + 32 : c).rounded()) }
    static func speed(_ kmh: Double) -> Int { Int((us ? kmh / 1.609 : kmh).rounded()) }
    static func pressure(_ hPa: Double) -> String { us ? String(format: "%.2f inHg", hPa * 0.02953) : String(format: "%.0f hPa", hPa) }
    static func visibility(_ km: Double) -> String { us ? "\(Int((km * 0.621).rounded())) mi" : "\(Int(km.rounded())) km" }

    /// WMO weather code → words, SF Symbol, sky. Night swaps the sun for the moon.
    static func describe(_ code: Int, night: Bool) -> (String, String, Sky) {
        switch code {
        case 0: return night ? ("Clear", "moon.stars.fill", .clear) : ("Sunny", "sun.max.fill", .clear)
        case 1: return night ? ("Mostly Clear", "moon.stars.fill", .clear) : ("Mostly Sunny", "sun.max.fill", .clear)
        case 2: return ("Partly Cloudy", night ? "cloud.moon.fill" : "cloud.sun.fill", .clear)
        case 3: return ("Cloudy", "cloud.fill", .cloudy)
        case 45, 48: return ("Fog", "cloud.fog.fill", .cloudy)
        case 51, 53, 55: return ("Drizzle", "cloud.drizzle.fill", .wet)
        case 56, 57, 66, 67: return ("Freezing Rain", "cloud.sleet.fill", .wet)
        case 61: return ("Light Rain", "cloud.drizzle.fill", .wet)
        case 63: return ("Rain", "cloud.rain.fill", .wet)
        case 65: return ("Heavy Rain", "cloud.heavyrain.fill", .wet)
        case 71, 77: return ("Light Snow", "cloud.snow.fill", .wet)
        case 73, 75: return ("Snow", "cloud.snow.fill", .wet)
        case 80, 81, 82: return ("Showers", "cloud.rain.fill", .wet)
        case 85, 86: return ("Snow Showers", "cloud.snow.fill", .wet)
        case 95, 96, 99: return ("Thunderstorms", "cloud.bolt.rain.fill", .wet)
        default: return ("Cloudy", "cloud.fill", .cloudy)
        }
    }

    mutating func finish(zone: TimeZone, now: Date) {
        weekLo = days.map(\.lo).min() ?? lo
        weekHi = max(days.map(\.hi).max() ?? hi, weekLo + 1)
        let wet = hours.first(where: { $0.rain >= 40 })
        summary = wet != nil ? "Rain likely around \(wet!.label == "Now" ? "now" : wet!.label). Wind gusts up to \(gust) \(windUnit)."
                             : "\(condition) for the next few hours. Wind gusts up to \(gust) \(windUnit)."
        if zone.secondsFromGMT(for: now) != TimeZone.current.secondsFromGMT(for: now) {
            let f = DateFormatter(); f.timeStyle = .short; f.timeZone = zone
            localTime = f.string(from: now)
        }
    }

    // ---- built in
    private static let GENERIC_HI = [3, 4, 9, 15, 21, 26, 29, 28, 24, 17, 11, 6]

    /// The built-in model for any city name: the table's climate and clock if it knows the city,
    /// a generic temperate climate on the phone's clock if not.
    static func offline(_ name: String, now: Date = .now) -> Forecast {
        let city = City.find(name)
        let zone = city?.zone ?? .current
        var cal = Calendar(identifier: .gregorian); cal.timeZone = zone
        let lat = city?.lat ?? 42, lon = city?.lon ?? Double(zone.secondsFromGMT(for: now)) / 240
        func seed(_ off: Int) -> UInt64 {
            let d = cal.dateComponents([.year, .month, .day], from: cal.date(byAdding: .day, value: off, to: now)!)
            var h: UInt64 = 1469598103934665603                    // FNV-1a over city + local date
            for b in "\(name.lowercased())|\(d.year!)-\(d.month!)-\(d.day!)".utf8 { h = (h ^ UInt64(b)) &* 1099511628211 }
            return h
        }
        func rnd(_ s: UInt64, _ k: UInt64) -> Double { Double((s &+ k &* 0x9E3779B97F4A7C15) >> 11 % 1000) / 1000 }
        func month(_ off: Int) -> Int { cal.component(.month, from: cal.date(byAdding: .day, value: off, to: now)!) - 1 }
        // a day: high, low and a WMO code drawn from the month's climate
        func day(_ off: Int) -> (Double, Double, Int) {
            let s = seed(off), m = month(off)
            let hiC = Double(city?.highs[m] ?? GENERIC_HI[m]) + (rnd(s, 1) - 0.5) * 6
            let loC = hiC - Double(city?.range ?? 8) - (rnd(s, 2) - 0.5) * 4
            let wet = city?.wetness(m) ?? 0.35
            let r = rnd(s, 3)
            let code: Int
            if r < wet * 0.85 { code = hiC < 2 ? (r < wet * 0.3 ? 73 : 71) : (r < wet * 0.25 ? 63 : r < wet * 0.5 ? 80 : 61) }
            else if r < wet * 0.85 + 0.2 { code = 3 }
            else if r < wet * 0.85 + 0.45 { code = 2 }
            else { code = r > 0.9 ? 0 : 1 }
            return (hiC, loC, code)
        }
        func rain(_ code: Int, _ s: UInt64, _ k: UInt64) -> Int {
            let (_, _, sky) = describe(code, night: false)
            let base = sky == .wet ? 45.0 : code == 3 ? 10.0 : 0
            let spread = sky == .wet ? 45.0 : code == 3 ? 20.0 : 0
            return min(max(Int((base + rnd(s, k) * spread) / 10), 0), 10) * 10
        }
        // daily curve: coldest around 5 am, warmest around 3 pm (city time)
        func at(_ hour: Double, _ hiC: Double, _ loC: Double) -> Double { loC + (hiC - loC) * (cos((hour - 15) / 24 * 2 * .pi) + 1) / 2 }

        var f = Forecast()
        let (hiC, loC, code) = day(0)
        let h = Double(cal.component(.hour, from: now)) + Double(cal.component(.minute, from: now)) / 60
        let nowC = at(h, hiC, loC)
        let (rise, set) = Sun.times(lat: lat, lon: lon, day: now, zone: zone)
        f.night = now < rise || now >= set
        (f.condition, f.symbol, f.sky) = describe(code, night: f.night)
        f.temp = temp(nowC); f.hi = temp(hiC); f.lo = temp(loC)
        let s0 = seed(0)
        f.feels = temp(nowC - 1 - rnd(s0, 4) * 2)
        f.humidity = min(45 + Int(rnd(s0, 5) * 40) + (f.sky == .wet ? 10 : 0), 98)
        let windK = 5 + rnd(s0, 6) * 24
        f.wind = speed(windK); f.gust = speed(windK * 1.5)
        f.pressure = pressure(1004 + rnd(s0, 7) * 22 - (f.sky == .wet ? 8 : 0))
        f.visibility = visibility(f.sky == .wet ? 6 + rnd(s0, 8) * 8 : code == 3 ? 14 : 16)
        let tf = DateFormatter(); tf.timeStyle = .short; tf.timeZone = zone
        f.sunrise = tf.string(from: rise); f.sunset = tf.string(from: set)
        let sunUV = max(0, 10 * cos((lat - (month(0) >= 3 && month(0) <= 8 ? 20 : -20)) * .pi / 180))
        f.uv = f.night ? "0" : "\(Int((sunUV * (f.sky == .clear ? 1 : 0.4)).rounded()))"
        let hf = DateFormatter(); hf.dateFormat = "ha"; hf.timeZone = zone
        f.hours = (0..<12).map { i in
            let t = cal.date(byAdding: .hour, value: i, to: now)!
            let hr = Double(cal.component(.hour, from: t))
            let (r2, s2) = Sun.times(lat: lat, lon: lon, day: t, zone: zone)
            let (_, sym, _) = describe(code, night: t < r2 || t >= s2)
            return Hour(label: i == 0 ? "Now" : hf.string(from: t), symbol: sym,
                        temp: i == 0 ? f.temp : temp(at(hr, hiC, loC)), rain: rain(code, s0, 20 + UInt64(i)))
        }
        let df = DateFormatter(); df.dateFormat = "EEE"; df.timeZone = zone
        f.days = (0..<10).map { i in
            let (h2, l2, c2) = day(i)
            return Day(label: i == 0 ? "Today" : df.string(from: cal.date(byAdding: .day, value: i, to: now)!),
                       symbol: describe(c2, night: false).1, lo: temp(l2), hi: temp(h2), rain: rain(c2, seed(i), 11))
        }
        f.finish(zone: zone, now: now)
        return f
    }

    // ---- live (Open-Meteo, unixtime, °C, km/h)
    static func live(_ data: Data, city: City, now: Date = .now) -> Forecast? {
        guard let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let cur = j["current"] as? [String: Any], let hr = j["hourly"] as? [String: Any], let dy = j["daily"] as? [String: Any],
              let ht = hr["time"] as? [Double], let dt = dy["time"] as? [Double] else { return nil }
        func arr(_ d: [String: Any], _ k: String) -> [Double] { (d[k] as? [Any])?.map { ($0 as? Double) ?? 0 } ?? [] }
        func num(_ k: String) -> Double { (cur[k] as? Double) ?? 0 }
        let t = now.timeIntervalSince1970
        guard let i0 = ht.lastIndex(where: { $0 <= t }), i0 + 12 <= ht.count,
              let d0 = dt.lastIndex(where: { $0 <= t }) else { return nil }
        let zone = city.zone
        let hT = arr(hr, "temperature_2m"), hP = arr(hr, "precipitation_probability"), hC = arr(hr, "weather_code"),
            hD = arr(hr, "is_day"), hV = arr(hr, "visibility")
        let dC = arr(dy, "weather_code"), dHi = arr(dy, "temperature_2m_max"), dLo = arr(dy, "temperature_2m_min"),
            dP = arr(dy, "precipitation_probability_max"), dRise = arr(dy, "sunrise"), dSet = arr(dy, "sunset"), dUV = arr(dy, "uv_index_max")
        guard hT.count == ht.count, dHi.count == dt.count, dSet.count == dt.count else { return nil }
        var f = Forecast(); f.live = true
        f.night = num("is_day") < 0.5
        (f.condition, f.symbol, f.sky) = describe(Int(num("weather_code")), night: f.night)
        f.temp = temp(num("temperature_2m")); f.feels = temp(num("apparent_temperature"))
        f.humidity = Int(num("relative_humidity_2m"))
        f.wind = speed(num("wind_speed_10m")); f.gust = speed(max(num("wind_gusts_10m"), num("wind_speed_10m")))
        f.pressure = pressure(num("pressure_msl"))
        f.visibility = visibility((hV.indices.contains(i0) ? hV[i0] : 16000) / 1000)
        f.hi = temp(dHi[d0]); f.lo = temp(dLo[d0])
        let tf = DateFormatter(); tf.timeStyle = .short; tf.timeZone = zone
        f.sunrise = tf.string(from: Date(timeIntervalSince1970: dRise[d0])); f.sunset = tf.string(from: Date(timeIntervalSince1970: dSet[d0]))
        f.uv = f.night ? "0" : "\(Int((dUV.indices.contains(d0) ? dUV[d0] : 0).rounded()))"
        let hf = DateFormatter(); hf.dateFormat = "ha"; hf.timeZone = zone
        f.hours = (0..<12).map { k in
            let i = i0 + k
            return Hour(label: k == 0 ? "Now" : hf.string(from: Date(timeIntervalSince1970: ht[i])),
                        symbol: describe(Int(hC[i]), night: hD.indices.contains(i) && hD[i] < 0.5).1,
                        temp: k == 0 ? f.temp : temp(hT[i]), rain: Int(hP.indices.contains(i) ? hP[i] : 0) / 10 * 10)
        }
        let df = DateFormatter(); df.dateFormat = "EEE"; df.timeZone = zone
        f.days = (d0..<dt.count).prefix(10).map { i in
            Day(label: i == d0 ? "Today" : df.string(from: Date(timeIntervalSince1970: dt[i] + 43200)),
                symbol: describe(Int(dC[i]), night: false).1, lo: temp(dLo[i]), hi: temp(dHi[i]), rain: Int(dP.indices.contains(i) ? dP[i] : 0) / 10 * 10)
        }
        f.finish(zone: zone, now: now)
        return f
    }
}

// ---------------------------------------------------------------- live fetch + cache
@Observable
final class LiveWeather {
    static let shared = LiveWeather()
    @ObservationIgnored private let d = UserDefaults.standard
    var enabled: Bool { didSet { d.set(enabled, forKey: "weather.live") } }
    private(set) var version = 0                          // bumps when a fetch lands, so the screen redraws
    @ObservationIgnored private var inFlight = Set<String>()
    static let REFRESH_S: TimeInterval = 30 * 60, MAX_AGE_S: TimeInterval = 6 * 3600

    private init() { enabled = d.object(forKey: "weather.live") as? Bool ?? true }

    private func key(_ c: City) -> String { "weather.cache." + City.key(c.name) }
    /// When this city was last fetched, if it is cached.
    func fetchedAt(_ name: String) -> Date? {
        guard let c = City.find(name) else { return nil }
        let t = d.double(forKey: key(c) + ".at"); return t > 0 ? Date(timeIntervalSince1970: t) : nil
    }

    /// Live if allowed, cached and fresh enough; the built-in model otherwise.
    func forecast(_ name: String) -> Forecast {
        _ = version
        if enabled, let c = City.find(name), let at = fetchedAt(name), Date().timeIntervalSince(at) < Self.MAX_AGE_S,
           let data = d.data(forKey: key(c)), var f = Forecast.live(data, city: c) {
            f.live = true; return f
        }
        return Forecast.offline(name)
    }

    /// Fetch the saved cities whose cache is older than REFRESH_S (or all of them when forced).
    func refresh(_ names: [String], force: Bool = false, done: (() -> Void)? = nil) {
        guard enabled else { done?(); return }
        let todo = names.compactMap(City.find).filter { c in
            force || (fetchedAt(c.name).map { Date().timeIntervalSince($0) > Self.REFRESH_S } ?? true)
        }
        guard !todo.isEmpty else { done?(); return }
        let group = DispatchGroup()
        for c in todo where !inFlight.contains(c.name) {
            inFlight.insert(c.name); group.enter()
            fetch(c) { [weak self] data in
                DispatchQueue.main.async {
                    guard let self else { return }
                    self.inFlight.remove(c.name)
                    if let data, Forecast.live(data, city: c) != nil {
                        self.d.set(data, forKey: self.key(c)); self.d.set(Date().timeIntervalSince1970, forKey: self.key(c) + ".at")
                        self.version += 1
                    }
                    group.leave()
                }
            }
        }
        group.notify(queue: .main) { done?() }
    }

    /// Only the city's coordinates go out: no name, nothing typed, no identifiers.
    private func fetch(_ c: City, _ then: @escaping (Data?) -> Void) {
        var u = URLComponents(string: "https://api.open-meteo.com/v1/forecast")!
        u.queryItems = [
            .init(name: "latitude", value: String(format: "%.2f", c.lat)), .init(name: "longitude", value: String(format: "%.2f", c.lon)),
            .init(name: "current", value: "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m,wind_gusts_10m,pressure_msl"),
            .init(name: "hourly", value: "temperature_2m,precipitation_probability,weather_code,is_day,visibility"),
            .init(name: "daily", value: "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max"),
            .init(name: "timezone", value: c.tz), .init(name: "timeformat", value: "unixtime"), .init(name: "forecast_days", value: "11"),
        ]
        var req = URLRequest(url: u.url!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 12)
        req.setValue(nil, forHTTPHeaderField: "User-Agent")
        let cfg = URLSessionConfiguration.ephemeral                        // no cookies, no disk cache
        URLSession(configuration: cfg).dataTask(with: req) { data, resp, _ in
            then((resp as? HTTPURLResponse)?.statusCode == 200 ? data : nil)
        }.resume()
    }
}
