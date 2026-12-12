package app.phygital

// "What is this?" cards (2026-11-23, pinup feedback: "if we know a Blink is watching me,
// tell me what it can see and what it sends"). One profile per maker or family, matched on the
// name the board sends in DEV lines (the IEEE vendor name, a known-device note, or a tracker
// name from classifyTag()). Port: ios/…/DeviceGuide.swift.
//
// Honesty rules, same as the rest of the app:
//  - The board knows the MAKER of the radio, never the model. Every card says how it matched
//    (`basis`), and a "generic IoT chip" card says plainly it is most likely not a camera.
//  - Field of view, audio and storage are TYPICAL for that maker's indoor cameras (product
//    pages, 2024-2026), written as ranges. Not measured, not per model.
//  - "Sending now" comes from our own FEAT measurement (sendingOf), not from this table.
// Nothing here changes what counts as a suspect: weights and thresholds stay on the board.

data class DeviceProfile(
    val title: String,              // "Blink camera"
    val kind: String,               // "Wi-Fi camera", "Bluetooth tracker", …
    val basis: String,              // how we know: what the match is based on
    val camera: Boolean,            // has a lens: show the field-of-view card
    val fovMin: Int = 0, val fovMax: Int = 0,   // typical horizontal-ish field of view, degrees
    val sees: String,               // picture: resolution / night vision, in words
    val hears: String,              // microphone
    val sends: String,              // where its data goes and when
    val spot: String,               // what it usually looks like / where it hides
    val steps: List<String>,        // what to do now, in order
)

object DeviceGuide {
    // what to do about a camera: same for every camera card
    private val CAMERA_STEPS = listOf(
        "Photograph it where it is before touching it. That's your evidence.",
        "Cover the lens or turn it to the wall. Unplugging it can alert the owner's app.",
        "In a rental, report it to the platform. Airbnb has banned indoor cameras since 2024.",
        "If you feel unsafe, leave first and report from somewhere else.",
    )
    private val TRACKER_STEPS = listOf(
        "Check your bags, coat pockets and car for a small disc or card.",
        "Hold the top of your phone to it (NFC): an AirTag shows its serial number, and the owner's contact if they marked it lost.",
        "Taking the battery out stops it reporting. Photograph it first; police may want it.",
        "If you think someone is following you, contact local police or a domestic-violence hotline (Help tab).",
    )

    private val CAMERA_BRANDS = listOf(
        // key (lowercase substring of the DEV name) to profile
        "blink" to DeviceProfile("Blink camera", "Wi-Fi camera (Amazon)", "Its radio address belongs to Blink, a camera brand.",
            true, 110, 110, "1080p video, infrared night vision", "Records sound with video; two-way talk",
            "Records a clip when it sees motion and uploads it to Amazon's cloud. The owner can also open a live view at any time.",
            "Small square or cube, often on a shelf or high in a corner. Battery models need no cable.", CAMERA_STEPS),
        "ring llc" to DeviceProfile("Ring camera", "Wi-Fi camera (Amazon)", "Its radio address belongs to Ring, a camera and doorbell brand.",
            true, 115, 145, "1080p video, infrared night vision", "Records sound; two-way talk",
            "Uploads motion clips to Ring's cloud; the owner gets an alert and can watch live.",
            "Doorbells, indoor cubes, stick-up cams. Indoors it's usually in plain sight.", CAMERA_STEPS),
        "wyze" to DeviceProfile("Wyze camera", "Wi-Fi camera", "Its radio address belongs to Wyze, a camera and smart-home brand.",
            true, 110, 135, "1080p–2.5K video, infrared night vision", "Records sound",
            "Saves to a microSD card in the camera and uploads event clips to Wyze's cloud. Live view on request.",
            "Small cube on a stand, usually visible. Wyze also makes plugs and bulbs, so check what it is.", CAMERA_STEPS),
        "hikvision" to DeviceProfile("Hikvision camera", "Security camera", "Its radio address belongs to Hikvision, a security-camera maker.",
            true, 80, 110, "1080p–4K, infrared night vision", "Some models record sound",
            "Usually records to a recorder box (NVR) on site, which the owner can watch remotely.",
            "Dome or bullet cameras on ceilings and walls; mostly wired, some Wi-Fi.", CAMERA_STEPS),
        "dahua" to DeviceProfile("Dahua camera", "Security camera", "Its radio address belongs to Dahua, a security-camera maker.",
            true, 80, 110, "1080p–4K, infrared night vision", "Some models record sound",
            "Usually records to a recorder box (NVR) on site; remote viewing through the owner's app.",
            "Dome or bullet cameras on ceilings and walls.", CAMERA_STEPS),
        "ezviz" to DeviceProfile("EZVIZ camera", "Wi-Fi camera", "Its radio address belongs to EZVIZ, Hikvision's home-camera brand.",
            true, 100, 130, "1080p–2K, infrared night vision", "Records sound; two-way talk",
            "Saves to a microSD card and/or EZVIZ cloud; live view from the owner's phone.",
            "Small cube or pan-tilt dome on a shelf.", CAMERA_STEPS),
        "imilab" to DeviceProfile("Xiaomi / Imilab camera", "Wi-Fi camera", "Its radio address belongs to Imilab, a Xiaomi camera maker.",
            true, 100, 130, "1080p–2K, infrared night vision", "Records sound",
            "microSD card and the Mi Home cloud; live view from the owner's phone.", "Small cube or pan-tilt dome.", CAMERA_STEPS),
        "xiaoyi" to DeviceProfile("YI camera", "Wi-Fi camera", "Its radio address belongs to Xiaoyi, maker of YI cameras.",
            true, 100, 130, "1080p, infrared night vision", "Records sound", "microSD card and YI cloud; live view on request.",
            "Small cube on a stand.", CAMERA_STEPS),
    )
    // other camera brands (Reolink, Amcrest, Lorex, Swann, Uniview, Axis, …): one card
    private val CAMERA_GENERIC = DeviceProfile("Security camera", "Wi-Fi or wired camera", "Its radio address belongs to a security-camera brand.",
        true, 90, 130, "1080p–4K, most with infrared night vision", "Many models record sound",
        "Records to a memory card, a recorder box or the maker's cloud; the owner can usually watch live.",
        "Domes, bullets or cubes; usually not hidden.", CAMERA_STEPS)

    private val SPY_CAM = DeviceProfile("Mini spy camera", "Hidden Wi-Fi camera", "Its radio matches a hidden-camera module we have tested, or a chip made mainly for cheap cameras.",
        true, 90, 150, "720p–1080p through a pinhole lens; many have infrared LEDs", "Usually records sound",
        "Records to a microSD card inside it and streams live to the owner's phone app (iWFCam, HDLive and similar) whenever they look.",
        "A pinhole in a USB charger, clock, smoke detector, picture frame, tissue box or a bare 2 cm module. Usually plugged in nearby.",
        CAMERA_STEPS)

    private val GENERIC_CHIP = DeviceProfile("Smart-home device", "Wi-Fi module (could be anything)", "Its radio is a common Wi-Fi chip (Espressif, Tuya, Realtek…) found in plugs, bulbs and cheap cameras alike.",
        false, 0, 0, "Most of these have no camera. Some cheap cameras use the same chip.", "Unknown",
        "Most send small status messages to a cloud. A steady stream of data would point to a camera: see below.",
        "Smart plugs, bulbs, speakers, robot vacuums, air purifiers… or a camera.",
        listOf("Look at what's plugged in near where the signal is strongest.",
            "If it sends a lot of data, try Confirm: it checks whether the traffic reacts to your phone's light.",
            "If it's an ordinary plug or bulb, hold it on Sweep and mark it as known."))

    private val PLACEHOLDER = DeviceProfile("Unnamed device", "Device with a made-up address", "Its address is a factory placeholder (like 00:11:22…), typical of cheap no-brand electronics.",
        false, 0, 0, "Unknown. Many no-brand spy cameras ship with addresses like this.", "Unknown",
        "Unknown. Watch the sending-now line below.",
        "No-brand electronics: chargers, clocks, small modules.",
        listOf("Find it with Locate, then look closely for a pinhole.", "Try Confirm to see whether its traffic follows your phone's light."))

    private val GLASSES = DeviceProfile("Smart glasses", "Camera glasses (Meta / Ray-Ban)", "Its radio address belongs to Meta or Luxottica, makers of camera glasses.",
        true, 100, 110, "12 MP photos and short videos from the frame's corner", "Five microphones; can record sound",
        "Records to the glasses, then copies to the wearer's phone app over Bluetooth and Wi-Fi.",
        "Ordinary-looking sunglasses or glasses; a small white light on the frame should glow while recording.",
        listOf("Look for the light by the hinge: it should be on while it records.", "You can ask the wearer to stop or take them off.",
            "Meta also makes headsets (Quest); a match isn't always glasses."))

    private val CELL_TRACKER = DeviceProfile("Cellular GPS tracker", "Location tracker (mobile network)", "Its radio belongs to a maker of cellular modules or GPS trackers.",
        false, 0, 0, "No camera. It knows where it is from GPS.", "Some models can listen in through a hidden microphone",
        "Sends its location over the mobile network every few minutes to hours, straight to the owner. It needs no phone nearby.",
        "A small black box with a magnet, under a car, in a wheel arch, behind the bumper, in the OBD port or under a seat.",
        listOf("In a car, check the wheel arches, under the bumpers, the OBD port under the dashboard and under the seats.",
            "Photograph it before removing it; police may want it.",
            "If you think someone is following you, contact local police or a domestic-violence hotline (Help tab)."))

    private fun tracker(title: String, network: String, alert: String) = DeviceProfile(title, "Bluetooth tracker",
        "Its Bluetooth broadcast matches $title's format.", false, 0, 0,
        "No camera.", "No microphone",
        "Has no internet of its own. Nearby phones on $network pick up its signal and report its location to the owner. $alert",
        "A coin-sized disc or a card, in a bag lining, coat pocket, car seat or taped under something.", TRACKER_STEPS)

    private val TRACKERS = listOf(
        "airtag" to tracker("AirTag", "Apple's Find My network", "Away from its owner for a while, it plays a sound and iPhones warn the person carrying it."),
        "find my" to tracker("Find My accessory", "Apple's Find My network", "Third-party tags (Chipolo, Pebblebee…) on Apple's network."),
        "smarttag" to tracker("Samsung SmartTag", "Samsung Galaxy phones", "Galaxy phones can scan for unknown tags."),
        "google tag" to tracker("Find Hub tag", "Android phones (Google Find Hub)", "Android phones warn about unknown tags travelling with you."),
        "find hub" to tracker("Find Hub tag", "Android phones (Google Find Hub)", "Android phones warn about unknown tags travelling with you."),
        "tile" to tracker("Tile", "the Tile app's users", "Tile doesn't say whether it is with its owner, so it's a weaker lead."),
        "chipolo" to tracker("Chipolo", "Apple or Google's network", ""),
        "pebblebee" to tracker("Pebblebee", "Apple or Google's network", ""),
    )

    // Name match. Order: known device and trackers first (exact names), then brands, then chips.
    private val SPY_KEYS = listOf("spy camera", "iwfcam", "altobeam", "icomm", "beken", "sigmastar", "ingenic", "xradio",
        "allwinner", "goke", "novatek", "hisilicon", "ambarella", "rockchip", "taixin")
    private val CAMERA_BRAND_KEYS = listOf("reolink", "amcrest", "lorex", "swann", "uniview", "axis", "vivotek", "hanwha", "techwin",
        "geovision", "idis", "jovision", "milesight", "mobotix", "provision", "sunell", "tiandy", "zmodo", "gwell", "prama")
    private val CHIP_KEYS = listOf("espressif", "tuya", "ampak", "azurewave", "bouffalo", "fn-link", "bilian", "realtek",
        "hi-flying", "usr iot", "winner micro")
    private val CELL_KEYS = listOf("quectel", "simcom", "u-blox", "telit", "fibocom", "sierra", "china mobile", "neoway",
        "sequans", "cavli", "longsung", "lierda", "gosuncn", "meig", "mobiletek", "rolling wireless",
        "teltonika", "queclink", "concox", "coban", "calamp", "geotab", "samsara", "invoxia", "@track")
    private val GLASS_KEYS = listOf("meta platforms", "facebook", "luxottica")

    fun of(c: Cand): DeviceProfile? = of(c.name, c.radio)

    fun of(name: String, radio: Char): DeviceProfile? {
        val n = name.lowercase()
        if (radio == 'B') TRACKERS.firstOrNull { n.contains(it.first) }?.let { return it.second }
        if ("default address" in n || "placeholder" in n || "all-zero" in n) return PLACEHOLDER
        CAMERA_BRANDS.firstOrNull { n.contains(it.first) }?.let { return it.second }
        if (SPY_KEYS.any { it in n }) return SPY_CAM
        if (CAMERA_BRAND_KEYS.any { it in n }) return CAMERA_GENERIC
        if (GLASS_KEYS.any { it in n }) return GLASSES
        if (CELL_KEYS.any { it in n }) return CELL_TRACKER
        if (CHIP_KEYS.any { it in n }) return GENERIC_CHIP
        return null
    }

    // ---- "Sending now", from the board's FEAT lines (State.kt) ----
    // Display only, not a detection threshold. UNCALIBRATED (bench guess): a 1080p camera
    // streaming live sends roughly 100-500 kB/s, a motion clip upload similar in bursts;
    // a plug or tag sends well under 1 kB/s. 30 kB/s and 2 kB/s split those with margin.
    enum class Sending(val words: String) {
        HEAVY("Sending a lot of data right now, like live video."),
        SOME("Sending some data right now."),
        QUIET("Quiet: not sending much right now."),
        UNKNOWN("Not measured yet. Stay near it for 5 seconds."),
    }
    const val HEAVY_KBPS = 30f; const val SOME_KBPS = 2f

    fun sending(f: Feat?): Pair<Sending, Float> {
        if (f == null) return Sending.UNKNOWN to 0f
        val kbps = f.perS(f.bytes) / 1000f
        return (when { kbps >= HEAVY_KBPS -> Sending.HEAVY; kbps >= SOME_KBPS -> Sending.SOME; else -> Sending.QUIET }) to kbps
    }
}
