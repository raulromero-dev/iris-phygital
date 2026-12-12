import Foundation

// "What is this?" cards (2026-11-23, pinup feedback: "if we know a Blink is watching me, tell
// me what it can see and what it sends"). Port of app/…/DeviceGuide.kt: same profiles, same
// wording, same match order. Change one, change both. (Named DeviceGuide, not DeviceInfo,
// because DeviceInfo here is already the board's INFO line.)
//
// Honesty rules, as in the rest of the app:
//  - The board knows the MAKER of the radio, never the model. Every card says how it matched
//    (`basis`); a "generic IoT chip" card says plainly it is most likely not a camera.
//  - Field of view, audio and storage are TYPICAL for that maker's indoor cameras (product
//    pages, 2024-2026), written as ranges. Not measured, not per model.
//  - "Sending now" comes from our own FEAT measurement (sending(_:)), not from this table.
// Nothing here changes what counts as a suspect: weights and thresholds stay on the board.

struct DeviceProfile {
    let title: String              // "Blink camera"
    let kind: String               // "Wi-Fi camera", "Bluetooth tracker", …
    let basis: String              // how we know: what the match is based on
    let camera: Bool               // has a lens: show the field-of-view card
    let fovMin: Int, fovMax: Int   // typical field of view, degrees
    let sees: String, hears: String, sends: String, spot: String
    let steps: [String]            // what to do now, in order

    // positional, like the Kotlin data class, so the table below reads the same in both files
    init(_ title: String, _ kind: String, _ basis: String, _ camera: Bool, _ fovMin: Int, _ fovMax: Int,
         _ sees: String, _ hears: String, _ sends: String, _ spot: String, _ steps: [String]) {
        self.title = title; self.kind = kind; self.basis = basis; self.camera = camera; self.fovMin = fovMin; self.fovMax = fovMax
        self.sees = sees; self.hears = hears; self.sends = sends; self.spot = spot; self.steps = steps
    }
}

enum DeviceGuide {
    static let CAMERA_STEPS = [
        "Photograph it where it is before touching it. That's your evidence.",
        "Cover the lens or turn it to the wall. Unplugging it can alert the owner's app.",
        "In a rental, report it to the platform. Airbnb has banned indoor cameras since 2024.",
        "If you feel unsafe, leave first and report from somewhere else.",
    ]
    static let TRACKER_STEPS = [
        "Check your bags, coat pockets and car for a small disc or card.",
        "Hold the top of your phone to it (NFC): an AirTag shows its serial number, and the owner's contact if they marked it lost.",
        "Taking the battery out stops it reporting. Photograph it first; police may want it.",
        "If you think someone is following you, contact local police or a domestic-violence hotline (Help tab).",
    ]

    static let CAMERA_BRANDS: [(String, DeviceProfile)] = [
        ("blink", DeviceProfile("Blink camera", "Wi-Fi camera (Amazon)", "Its radio address belongs to Blink, a camera brand.",
            true, 110, 110, "1080p video, infrared night vision", "Records sound with video; two-way talk",
            "Records a clip when it sees motion and uploads it to Amazon's cloud. The owner can also open a live view at any time.",
            "Small square or cube, often on a shelf or high in a corner. Battery models need no cable.", CAMERA_STEPS)),
        ("ring llc", DeviceProfile("Ring camera", "Wi-Fi camera (Amazon)", "Its radio address belongs to Ring, a camera and doorbell brand.",
            true, 115, 145, "1080p video, infrared night vision", "Records sound; two-way talk",
            "Uploads motion clips to Ring's cloud; the owner gets an alert and can watch live.",
            "Doorbells, indoor cubes, stick-up cams. Indoors it's usually in plain sight.", CAMERA_STEPS)),
        ("wyze", DeviceProfile("Wyze camera", "Wi-Fi camera", "Its radio address belongs to Wyze, a camera and smart-home brand.",
            true, 110, 135, "1080p–2.5K video, infrared night vision", "Records sound",
            "Saves to a microSD card in the camera and uploads event clips to Wyze's cloud. Live view on request.",
            "Small cube on a stand, usually visible. Wyze also makes plugs and bulbs, so check what it is.", CAMERA_STEPS)),
        ("hikvision", DeviceProfile("Hikvision camera", "Security camera", "Its radio address belongs to Hikvision, a security-camera maker.",
            true, 80, 110, "1080p–4K, infrared night vision", "Some models record sound",
            "Usually records to a recorder box (NVR) on site, which the owner can watch remotely.",
            "Dome or bullet cameras on ceilings and walls; mostly wired, some Wi-Fi.", CAMERA_STEPS)),
        ("dahua", DeviceProfile("Dahua camera", "Security camera", "Its radio address belongs to Dahua, a security-camera maker.",
            true, 80, 110, "1080p–4K, infrared night vision", "Some models record sound",
            "Usually records to a recorder box (NVR) on site; remote viewing through the owner's app.",
            "Dome or bullet cameras on ceilings and walls.", CAMERA_STEPS)),
        ("ezviz", DeviceProfile("EZVIZ camera", "Wi-Fi camera", "Its radio address belongs to EZVIZ, Hikvision's home-camera brand.",
            true, 100, 130, "1080p–2K, infrared night vision", "Records sound; two-way talk",
            "Saves to a microSD card and/or EZVIZ cloud; live view from the owner's phone.",
            "Small cube or pan-tilt dome on a shelf.", CAMERA_STEPS)),
        ("imilab", DeviceProfile("Xiaomi / Imilab camera", "Wi-Fi camera", "Its radio address belongs to Imilab, a Xiaomi camera maker.",
            true, 100, 130, "1080p–2K, infrared night vision", "Records sound",
            "microSD card and the Mi Home cloud; live view from the owner's phone.", "Small cube or pan-tilt dome.", CAMERA_STEPS)),
        ("xiaoyi", DeviceProfile("YI camera", "Wi-Fi camera", "Its radio address belongs to Xiaoyi, maker of YI cameras.",
            true, 100, 130, "1080p, infrared night vision", "Records sound", "microSD card and YI cloud; live view on request.",
            "Small cube on a stand.", CAMERA_STEPS)),
    ]
    // other camera brands (Reolink, Amcrest, Lorex, Swann, Uniview, Axis, …): one card
    static let CAMERA_GENERIC = DeviceProfile("Security camera", "Wi-Fi or wired camera", "Its radio address belongs to a security-camera brand.",
        true, 90, 130, "1080p–4K, most with infrared night vision", "Many models record sound",
        "Records to a memory card, a recorder box or the maker's cloud; the owner can usually watch live.",
        "Domes, bullets or cubes; usually not hidden.", CAMERA_STEPS)

    static let SPY_CAM = DeviceProfile("Mini spy camera", "Hidden Wi-Fi camera", "Its radio matches a hidden-camera module we have tested, or a chip made mainly for cheap cameras.",
        true, 90, 150, "720p–1080p through a pinhole lens; many have infrared LEDs", "Usually records sound",
        "Records to a microSD card inside it and streams live to the owner's phone app (iWFCam, HDLive and similar) whenever they look.",
        "A pinhole in a USB charger, clock, smoke detector, picture frame, tissue box or a bare 2 cm module. Usually plugged in nearby.",
        CAMERA_STEPS)

    static let GENERIC_CHIP = DeviceProfile("Smart-home device", "Wi-Fi module (could be anything)", "Its radio is a common Wi-Fi chip (Espressif, Tuya, Realtek…) found in plugs, bulbs and cheap cameras alike.",
        false, 0, 0, "Most of these have no camera. Some cheap cameras use the same chip.", "Unknown",
        "Most send small status messages to a cloud. A steady stream of data would point to a camera: see below.",
        "Smart plugs, bulbs, speakers, robot vacuums, air purifiers… or a camera.",
        ["Look at what's plugged in near where the signal is strongest.",
         "If it sends a lot of data, try Confirm: it checks whether the traffic reacts to your phone's light.",
         "If it's an ordinary plug or bulb, hold it on Sweep and mark it as known."])

    static let PLACEHOLDER = DeviceProfile("Unnamed device", "Device with a made-up address", "Its address is a factory placeholder (like 00:11:22…), typical of cheap no-brand electronics.",
        false, 0, 0, "Unknown. Many no-brand spy cameras ship with addresses like this.", "Unknown",
        "Unknown. Watch the sending-now line below.",
        "No-brand electronics: chargers, clocks, small modules.",
        ["Find it with Locate, then look closely for a pinhole.", "Try Confirm to see whether its traffic follows your phone's light."])

    static let GLASSES = DeviceProfile("Smart glasses", "Camera glasses (Meta / Ray-Ban)", "Its radio address belongs to Meta or Luxottica, makers of camera glasses.",
        true, 100, 110, "12 MP photos and short videos from the frame's corner", "Five microphones; can record sound",
        "Records to the glasses, then copies to the wearer's phone app over Bluetooth and Wi-Fi.",
        "Ordinary-looking sunglasses or glasses; a small white light on the frame should glow while recording.",
        ["Look for the light by the hinge: it should be on while it records.", "You can ask the wearer to stop or take them off.",
         "Meta also makes headsets (Quest); a match isn't always glasses."])

    static let CELL_TRACKER = DeviceProfile("Cellular GPS tracker", "Location tracker (mobile network)", "Its radio belongs to a maker of cellular modules or GPS trackers.",
        false, 0, 0, "No camera. It knows where it is from GPS.", "Some models can listen in through a hidden microphone",
        "Sends its location over the mobile network every few minutes to hours, straight to the owner. It needs no phone nearby.",
        "A small black box with a magnet, under a car, in a wheel arch, behind the bumper, in the OBD port or under a seat.",
        ["In a car, check the wheel arches, under the bumpers, the OBD port under the dashboard and under the seats.",
         "Photograph it before removing it; police may want it.",
         "If you think someone is following you, contact local police or a domestic-violence hotline (Help tab)."])

    static func tracker(_ title: String, _ network: String, _ alert: String) -> DeviceProfile {
        DeviceProfile(title, "Bluetooth tracker", "Its Bluetooth broadcast matches \(title)'s format.", false, 0, 0,
            "No camera.", "No microphone",
            "Has no internet of its own. Nearby phones on \(network) pick up its signal and report its location to the owner. \(alert)",
            "A coin-sized disc or a card, in a bag lining, coat pocket, car seat or taped under something.", TRACKER_STEPS)
    }

    static let TRACKERS: [(String, DeviceProfile)] = [
        ("airtag", tracker("AirTag", "Apple's Find My network", "Away from its owner for a while, it plays a sound and iPhones warn the person carrying it.")),
        ("find my", tracker("Find My accessory", "Apple's Find My network", "Third-party tags (Chipolo, Pebblebee…) on Apple's network.")),
        ("smarttag", tracker("Samsung SmartTag", "Samsung Galaxy phones", "Galaxy phones can scan for unknown tags.")),
        ("google tag", tracker("Find Hub tag", "Android phones (Google Find Hub)", "Android phones warn about unknown tags travelling with you.")),
        ("find hub", tracker("Find Hub tag", "Android phones (Google Find Hub)", "Android phones warn about unknown tags travelling with you.")),
        ("tile", tracker("Tile", "the Tile app's users", "Tile doesn't say whether it is with its owner, so it's a weaker lead.")),
        ("chipolo", tracker("Chipolo", "Apple or Google's network", "")),
        ("pebblebee", tracker("Pebblebee", "Apple or Google's network", "")),
    ]

    // Name match. Order: trackers first (exact names), then brands, then chips.
    static let SPY_KEYS = ["spy camera", "iwfcam", "altobeam", "icomm", "beken", "sigmastar", "ingenic", "xradio",
        "allwinner", "goke", "novatek", "hisilicon", "ambarella", "rockchip", "taixin"]
    static let CAMERA_BRAND_KEYS = ["reolink", "amcrest", "lorex", "swann", "uniview", "axis", "vivotek", "hanwha", "techwin",
        "geovision", "idis", "jovision", "milesight", "mobotix", "provision", "sunell", "tiandy", "zmodo", "gwell", "prama"]
    static let CHIP_KEYS = ["espressif", "tuya", "ampak", "azurewave", "bouffalo", "fn-link", "bilian", "realtek",
        "hi-flying", "usr iot", "winner micro"]
    static let CELL_KEYS = ["quectel", "simcom", "u-blox", "telit", "fibocom", "sierra", "china mobile", "neoway",
        "sequans", "cavli", "longsung", "lierda", "gosuncn", "meig", "mobiletek", "rolling wireless",
        "teltonika", "queclink", "concox", "coban", "calamp", "geotab", "samsara", "invoxia", "@track"]
    static let GLASS_KEYS = ["meta platforms", "facebook", "luxottica"]

    static func of(_ c: Cand) -> DeviceProfile? { of(c.name, c.radio) }

    static func of(_ name: String, _ radio: Character) -> DeviceProfile? {
        let n = name.lowercased()
        func any(_ keys: [String]) -> Bool { keys.contains { n.contains($0) } }
        if radio == "B", let t = TRACKERS.first(where: { n.contains($0.0) }) { return t.1 }
        if n.contains("default address") || n.contains("placeholder") || n.contains("all-zero") { return PLACEHOLDER }
        if let b = CAMERA_BRANDS.first(where: { n.contains($0.0) }) { return b.1 }
        if any(SPY_KEYS) { return SPY_CAM }
        if any(CAMERA_BRAND_KEYS) { return CAMERA_GENERIC }
        if any(GLASS_KEYS) { return GLASSES }
        if any(CELL_KEYS) { return CELL_TRACKER }
        if any(CHIP_KEYS) { return GENERIC_CHIP }
        return nil
    }

    // ---- "Sending now", from the board's FEAT lines (State.swift) ----
    // Display only, not a detection threshold. UNCALIBRATED (bench guess): a 1080p camera
    // streaming live sends roughly 100-500 kB/s, a motion clip upload similar in bursts;
    // a plug or tag sends well under 1 kB/s. 30 kB/s and 2 kB/s split those with margin.
    enum Sending {
        case heavy, some, quiet, unknown
        var words: String {
            switch self {
            case .heavy: "Sending a lot of data right now, like live video."
            case .some: "Sending some data right now."
            case .quiet: "Quiet: not sending much right now."
            case .unknown: "Not measured yet. Stay near it for 5 seconds."
            }
        }
    }
    static let HEAVY_KBPS: Float = 30, SOME_KBPS: Float = 2

    static func sending(_ f: Feat?) -> (Sending, Float) {
        guard let f else { return (.unknown, 0) }
        let kbps = f.perS(f.bytes) / 1000
        return (kbps >= HEAVY_KBPS ? .heavy : kbps >= SOME_KBPS ? .some : .quiet, kbps)
    }
}
