"""What each surveillance device should look like to our sensors.

A footprint is the expected signature per modality: thermal (hot / warm /
cold), WiFi, BLE and cellular. Findings are matched to a profile so the UI can
say e.g. "AirTags are thermally cold: don't look for heat, follow the RSSI".

Thermal deltas are ESTIMATES (no published per-device figures found); they are
marked ``measured=False`` until confirmed on the bench with the MLX90640.
HeatDeCam (Yu et al., 2022) motivates the thermal channel: ~40% of spy cameras
have no network connection, so heat is their only footprint.
"""

from __future__ import annotations

from dataclasses import asdict, dataclass, field


@dataclass
class Thermal:
    level: str  # hot | warm | cold
    delta_c: tuple[float, float]  # expected rise above room, degC
    note: str
    size_px_at_30cm: str = ""  # apparent size on the MLX90640 up close
    measured: bool = False


@dataclass
class Profile:
    id: str
    name: str
    category: str  # camera | gps_tracker | ble_tracker | smart_glasses | benign
    power: str
    thermal: Thermal
    wifi: str  # streaming | periodic_scan | bursty | beacons | none
    wifi_note: str
    ble: str  # adv | none | unknown
    ble_note: str
    cellular: bool
    where_to_look: list[str] = field(default_factory=list)
    how_to_confirm: str = ""
    sources: list[str] = field(default_factory=list)
    lookalikes: list[str] = field(default_factory=list)  # benign profiles with a similar footprint


PROFILES: dict[str, Profile] = {p.id: p for p in [
    Profile(
        "wifi_spy_camera", "WiFi mini spy camera (A9 / V720 type)", "camera",
        "Li-ion battery or USB 5 V",
        Thermal("hot", (4, 15), "Image sensor + H.264 encoder + WiFi radio run continuously while "
                "streaming; module heats over minutes. Cold if motion-triggered and idle.",
                "1–4 px"),
        "streaming", "Continuous uplink 20–300 kB/s to router or phone; in AP mode (factory "
        "default) it beacons its own SSID.",
        "none", "Usually no BLE.", False,
        ["smoke detectors", "USB chargers / power bricks", "clocks", "plants",
         "air vents", "anything facing the bed or shower"],
        "Run the motion test: traffic rising when you move = it is watching.",
        ["habr.com/en/articles/810291", "arxiv.org/abs/2005.03068"]),
    Profile(
        "sd_camera", "Non-networked camera (records to SD card)", "camera",
        "Battery or mains",
        Thermal("hot", (3, 12), "Same sensor + encoder heat as a WiFi camera, no radio.",
                "1–4 px"),
        "none", "No WiFi — invisible to the radio sweep.",
        "none", "No BLE.", False,
        ["same hiding places as WiFi cameras"],
        "Thermal + lens glare are the only channels; check warm objects up close.",
        ["mosis.eecs.utk.edu/publications/yu2022heatdecam.pdf"], ["charger", "router"]),
    Profile(
        "cellular_gps_tracker", "Cellular GPS tracker (Tracki type)", "gps_tracker",
        "Li-ion battery, days–weeks",
        Thermal("cold", (0, 3), "Sleeps between fixes; brief +1–3 C during GPS fix / LTE burst. "
                "Usually indistinguishable from room temperature.", "2–6 px"),
        "periodic_scan", "Reports over LTE-M/2G (not visible to us). May scan WiFi on a timer "
        "for indoor location (vendor claims conflict — verify on bench).",
        "unknown", "Unconfirmed whether it advertises BLE.", True,
        ["car: wheel wells, under bumpers, OBD port (magnetic case)",
         "bag linings, coat pockets, gifts"],
        "Look for clockwork WiFi scans from a MAC that never joins a network; "
        "physical search of car / bags.",
        ["landairsea.com/blogs/consumers/tracki-gps-tracker-review-features-and-a-comparison-with-landairsea"]),
    Profile(
        "airtag", "Apple AirTag / Find My accessory", "ble_tracker",
        "CR2032 coin cell, ~1 year",
        Thermal("cold", (0, 0), "Microwatt budget: no detectable heat. Thermal will not find it.",
                "—", measured=False),
        "none", "No WiFi; nearby iPhones relay its location.",
        "adv", "Advertises every ~2 s; 'separated from owner' payload after hours away.", False,
        ["bags, coat pockets, car seats, glovebox, inside stuffed toys"],
        "Follow RSSI (warmer/colder); it plays a sound when separated.",
        ["github.com/seemoo-lab/AirGuard"]),
    Profile(
        "ble_tag", "Tile / SmartTag / Chipolo / Google Find My tag", "ble_tracker",
        "Coin cell",
        Thermal("cold", (0, 0), "No detectable heat.", "—"),
        "none", "No WiFi.", "adv", "Advertises continuously with vendor service UUID.", False,
        ["bags, keys, car"], "Follow RSSI.", ["github.com/seemoo-lab/AirGuard"]),
    Profile(
        "meta_glasses", "Meta Ray-Ban / Oakley smart glasses", "smart_glasses",
        "Battery in temple arms",
        Thermal("warm", (2, 8), "Temple arm warms while recording/streaming; when worn, face heat "
                "dominates the thermal view.", "person-sized when worn"),
        "bursty", "WiFi bursts when offloading media to the phone.",
        "adv", "BLE company ID 0x01AB / 0x058E / 0x0D53 (also matches Quest headsets).", False,
        ["on someone's face nearby", "left on a shelf facing the room"],
        "Recording LED on the frame; RSSI rises as the wearer approaches.",
        ["helpnetsecurity.com/2026/02/27/nearby-glasses-android-app-detect-smart-glasses/"]),
    Profile(
        "snap_spectacles", "Snap Spectacles", "smart_glasses", "Battery",
        Thermal("warm", (2, 8), "Similar to Meta glasses.", "person-sized when worn"),
        "bursty", "WiFi offload to phone.", "adv", "BLE company ID 0x03C2.", False,
        ["on someone's face nearby"], "Recording LED; RSSI.",
        ["helpnetsecurity.com/2026/02/27/nearby-glasses-android-app-detect-smart-glasses/"]),
    # Benign look-alikes — shown so users learn what *not* to panic about.
    Profile(
        "charger", "Phone charger / power brick (benign)", "benign", "Mains",
        Thermal("hot", (5, 20), "Warm while charging; no radio.", "2–6 px"),
        "none", "", "none", "", False, [], "No RF: check it physically for a lens."),
    Profile(
        "router", "WiFi router (benign)", "benign", "Mains",
        Thermal("warm", (3, 10), "Warm case, large area.", "10+ px"),
        "beacons", "Beacons + heavy downlink to phones.", "none", "", False, [], ""),
    Profile(
        "person", "Person (benign)", "benign", "—",
        Thermal("hot", (8, 14), "Skin ~33–35 C; large blob, moves.", "large"),
        "none", "", "none", "", False, [], ""),
]}


def profile_for(category: str, label: str) -> Profile | None:
    lab = label.lower()
    if category == "camera":
        return PROFILES["wifi_spy_camera"]
    if category == "gps_tracker":
        return PROFILES["cellular_gps_tracker"]
    if category == "ble_tracker":
        return PROFILES["airtag" if ("airtag" in lab or "apple" in lab) else "ble_tag"]
    if category == "smart_glasses":
        return PROFILES["snap_spectacles" if "snap" in lab else "meta_glasses"]
    if category == "heat_source":
        return PROFILES["sd_camera"]
    return None


def footprint_check(profile: Profile, obs: dict) -> list[dict]:
    """Compare expected vs observed per modality.

    obs keys: thermal_delta (float|None, hotspot co-located with strong RF or
    the source itself), kBps, duty, periodic (bool), ble_count (int).
    match: True consistent, False contradicts, None not observable.
    """
    rows = []
    t = profile.thermal
    lo, hi = t.delta_c
    exp_t = f"{t.level.upper()} (+{lo:g}–{hi:g} °C est.)" if hi else "COLD (no heat)"
    d = obs.get("thermal_delta")
    if d is None:
        seen, m = "no co-located hotspot", (True if t.level == "cold" else None)
    elif t.level == "cold":
        # The IR view is directional and RSSI is not: a hotspot in view while a
        # cold device is near is most likely a different object.
        seen, m = f"hotspot +{d:.1f} °C in view (likely another object)", None
    else:
        seen, m = f"hotspot +{d:.1f} °C", True
    rows.append({"modality": "thermal", "expected": exp_t, "observed": seen, "match": m})

    kbps, duty = obs.get("kBps"), obs.get("duty")
    if profile.wifi == "streaming":
        seen = f"{kbps:.0f} kB/s, {duty:.0%} duty" if kbps is not None else "not seen"
        m = None if kbps is None else kbps >= 8 and duty >= 0.6
        rows.append({"modality": "wifi", "expected": "continuous video uplink",
                     "observed": seen, "match": m})
    elif profile.wifi == "periodic_scan":
        p = obs.get("periodic")
        rows.append({"modality": "wifi", "expected": "clockwork scan bursts",
                     "observed": p or "no regular scans yet", "match": bool(p) or None})
    elif profile.wifi == "none":
        rows.append({"modality": "wifi", "expected": "none",
                     "observed": "none" if not kbps else f"{kbps:.0f} kB/s",
                     "match": not kbps})
    else:
        rows.append({"modality": "wifi", "expected": profile.wifi, "observed": "—", "match": None})

    n = obs.get("ble_count", 0)
    if profile.ble == "adv":
        rows.append({"modality": "ble", "expected": "advertising", "observed": f"{n} adverts",
                     "match": n > 0})
    elif profile.ble == "none":
        rows.append({"modality": "ble", "expected": "none", "observed": "—", "match": None})
    else:
        rows.append({"modality": "ble", "expected": "unknown", "observed": f"{n} adverts" if n else "—",
                     "match": None})

    rows.append({"modality": "cellular", "expected": "LTE/2G bursts" if profile.cellular else "none",
                 "observed": "not measurable (no cellular RF sensor)", "match": None})
    return rows


def catalog() -> list[dict]:
    return [asdict(p) for p in PROFILES.values()]
