"""Known identifiers for trackers, smart glasses and camera hardware.

Provenance matters here: every constant names its source. Entries marked
LEAD are heuristics that need confirming against real captures before being
trusted (use ``phygital learn`` with the devices on the bench).
"""

from __future__ import annotations

import csv
import json
import re
from dataclasses import asdict, dataclass, field
from pathlib import Path

from .protocol import BleAdv

DATA_DIR = Path(__file__).resolve().parent.parent / "data"

# ---------------------------------------------------------------- BLE trackers
# Source: seemoo-lab/AirGuard, app/.../database/models/device/types/*.kt
#   AppleFindMy/AirTag: manufacturer 0x004C, payload[0]=0x12 (offline finding,
#     i.e. separated from owner), payload[1]=0x19; status byte payload[2]
#     bits 4..3 = device type, 0b10 (0x10) = AirTag.
#   Tile 0xFEED, Chipolo 0xFE33, PebbleBee 0xFA25 (service UUIDs)
#   Samsung SmartTag: service data 0xFD5A, first byte & 0xF8 == 0x10
#   Google Find My Device network: service data 0xFEAA, first byte 0x40/0x41

APPLE = 0x004C


@dataclass
class BleMatch:
    category: str  # ble_tracker | smart_glasses | gps_tracker | camera
    label: str
    weight: float  # evidence strength in [0,1]
    source: str


def match_ble(adv: BleAdv, learned: list["LearnedSignature"] = ()) -> list[BleMatch]:
    out: list[BleMatch] = []
    cid, pl = adv.company_id, adv.mfg_payload

    if cid == APPLE and len(pl) >= 3 and pl[0] == 0x12 and pl[1] == 0x19:
        if pl[2] & 0x18 == 0x10:
            out.append(BleMatch("ble_tracker", "AirTag (separated from owner)", 0.85, "AirGuard"))
        else:
            out.append(BleMatch("ble_tracker", "Apple Find My accessory (separated)", 0.7, "AirGuard"))

    sd, svc = adv.sd, set(adv.svc) | set(adv.sd)
    if "feed" in svc:
        out.append(BleMatch("ble_tracker", "Tile tracker", 0.6, "AirGuard"))
    if "fe33" in svc:
        out.append(BleMatch("ble_tracker", "Chipolo tracker", 0.6, "AirGuard"))
    if "fa25" in svc:
        out.append(BleMatch("ble_tracker", "Pebblebee tracker", 0.6, "AirGuard"))
    if "fd5a" in sd and sd["fd5a"][:1] and sd["fd5a"][0] & 0xF8 == 0x10:
        out.append(BleMatch("ble_tracker", "Samsung SmartTag", 0.65, "AirGuard"))
    if "feaa" in sd and sd["feaa"][:1] in (b"\x40", b"\x41"):
        out.append(BleMatch("ble_tracker", "Google Find My Device tracker", 0.6, "AirGuard"))

    if cid in GLASSES_COMPANY_IDS:
        label, w = GLASSES_COMPANY_IDS[cid]
        out.append(BleMatch("smart_glasses", label, w, "Nearby Glasses app (Jeanrenaud)"))

    for pat, label in TRACKER_NAME_LEADS:
        if adv.name and pat.search(adv.name):
            out.append(BleMatch("gps_tracker", label, 0.5, "LEAD: name pattern"))

    for sig in learned:
        if sig.matches_ble(adv):
            out.append(BleMatch(sig.category, f"{sig.label} (learned)", sig.weight, "learned"))
    return out


# ---------------------------------------------------------------- smart glasses
# Source: "Nearby Glasses" (Yves Jeanrenaud, Feb 2026) BLE company-ID list, via
# helpnetsecurity.com/2026/02/27/nearby-glasses-android-app-detect-smart-glasses
# Company IDs cover a vendor's whole line: 0x01AB/0x058E also match Quest headsets.
GLASSES_COMPANY_IDS: dict[int, tuple[str, float]] = {
    0x01AB: ("Meta device (Ray-Ban/Oakley Meta glasses or Quest)", 0.55),
    0x058E: ("Meta Platforms Technologies device (glasses or Quest)", 0.55),
    0x0D53: ("Luxottica smart glasses (Ray-Ban/Oakley Meta)", 0.75),
    0x03C2: ("Snap device (Spectacles)", 0.6),
}

# LEAD: BLE names seen on consumer GPS trackers. Cellular trackers often do not
# advertise at all; confirm with the Tracki on the bench.
TRACKER_NAME_LEADS = [
    (re.compile(r"tracki", re.I), "Tracki GPS tracker (name)"),
]

# ---------------------------------------------------------------- WiFi cameras
# LEAD: AP-mode SSID prefixes of cheap WiFi mini cameras. A9-family cameras
# start in AP mode by default (habr.com/en/articles/810291); "FTYC" prefix from
# an elektroda.com teardown of a 2024 FTY A9 variant. Generic camera words are
# weaker evidence.
CAMERA_SSID_LEADS = [
    (re.compile(r"^FTYC", re.I), "FTY A9 mini camera AP", 0.6),
    (re.compile(r"(spy|hidden|minicam|mini[-_ ]?cam)", re.I), "camera-like SSID", 0.45),
    (re.compile(r"(cam|ipc|dvr|nvr|v720|lookcam)", re.I), "camera-like SSID", 0.3),
]

# Vendor-name keywords matched against the IEEE OUI registry (data/oui.csv,
# fetched by `phygital update-oui`). Chipset makers common in cheap cameras
# carry less weight than camera brands, since they also power plugs and bulbs.
CAMERA_VENDOR_KEYWORDS = [
    (re.compile(r"hikvision|dahua|uniview|reolink|wyze|eufy|ezviz|imou|tp-link.*tapo", re.I), 0.5),
    (re.compile(r"beken|ingenic|anyka|fullhan|sigmastar|hisilicon|goke|taixin|xiongmai", re.I), 0.35),
    (re.compile(r"espressif|tuya|realtek|bouffalo|shenzhen bilian", re.I), 0.15),
]


class OuiDb:
    def __init__(self, path: Path = DATA_DIR / "oui.csv"):
        self.vendors: dict[str, str] = {}
        if path.exists():
            with open(path, newline="", encoding="utf-8", errors="replace") as f:
                for row in csv.reader(f):
                    if len(row) >= 3 and len(row[1]) == 6:
                        self.vendors[row[1].upper()] = row[2]

    def vendor(self, mac: str) -> str:
        if is_randomized(mac):
            return "(randomized)"
        return self.vendors.get(mac.replace(":", "")[:6].upper(), "")

    def add(self, prefix: str, vendor: str) -> None:
        self.vendors[prefix.replace(":", "").upper()[:6]] = vendor


def is_randomized(mac: str) -> bool:
    """Locally-administered bit set: phones randomize; most IoT gear does not."""
    return bool(int(mac[:2], 16) & 0x02)


def camera_vendor_weight(vendor: str) -> float:
    for pat, w in CAMERA_VENDOR_KEYWORDS:
        if pat.search(vendor):
            return w
    return 0.0


# ---------------------------------------------------------------- learned
@dataclass
class LearnedSignature:
    """A fingerprint captured from a known device on the bench."""
    label: str
    category: str
    weight: float = 0.8
    macs: list[str] = field(default_factory=list)
    oui: str = ""
    ble_name: str = ""
    ble_company_id: int | None = None
    ble_mfg_prefix: str = ""  # hex
    ble_svc: list[str] = field(default_factory=list)
    ssid_regex: str = ""

    def matches_ble(self, adv: BleAdv) -> bool:
        if adv.mac in self.macs:
            return True
        hits = []
        if self.ble_name:
            hits.append(adv.name == self.ble_name)
        if self.ble_company_id is not None:
            hits.append(adv.company_id == self.ble_company_id)
        if self.ble_mfg_prefix:
            hits.append(adv.mfg.hex().startswith(self.ble_mfg_prefix))
        if self.ble_svc:
            hits.append(bool(set(self.ble_svc) & (set(adv.svc) | set(adv.sd))))
        return bool(hits) and all(hits)

    def matches_wifi(self, mac: str, ssid: str = "") -> bool:
        if mac in self.macs:
            return True
        if self.oui and mac.replace(":", "")[:6].upper() == self.oui.upper():
            return True
        return bool(self.ssid_regex and ssid and re.search(self.ssid_regex, ssid))


LEARNED_PATH = DATA_DIR / "learned_signatures.json"


def load_learned(path: Path = LEARNED_PATH) -> list[LearnedSignature]:
    if not path.exists():
        return []
    return [LearnedSignature(**d) for d in json.loads(path.read_text())]


def save_learned(sigs: list[LearnedSignature], path: Path = LEARNED_PATH) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps([asdict(s) for s in sigs], indent=2))
