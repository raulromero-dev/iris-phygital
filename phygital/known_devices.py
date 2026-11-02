"""Known surveillance devices and placeholder-address patterns.

Two kinds of entries:

1. KNOWN_DEVICES: exact identifiers of devices we have confirmed ourselves
   (bench captures) or that come from a cited source. A match is strong
   evidence, so every entry names where it was confirmed.

2. PLACEHOLDER_PREFIXES: address prefixes that real products should never
   carry. Cheap firmware that never had a unique address programmed falls back
   to a default such as 00:00:00:xx:xx:xx. The IEEE registry lists 00:00:00 as
   Xerox (a 1980s Ethernet block), so a plain vendor lookup is misleading; an
   all-zero prefix on a WiFi radio means no-name hardware.

BLE trackers (AirTag, Tile, SmartTag, ...) are matched by advertisement
content in signatures.match_ble, not by address: their addresses rotate.
"""

from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class KnownDevice:
    label: str
    category: str  # camera | gps_tracker | ble_tracker | smart_glasses
    weight: float
    source: str  # where this identifier was confirmed
    mac: str = ""  # exact address, lowercase
    radio: str = "wifi"  # wifi | ble


KNOWN_DEVICES: list[KnownDevice] = [
    KnownDevice("TK mini spy camera (iWFCam app)", "camera", 0.95,
                "phygital bench 2026-11-02, Cam on / Cam off test: heard in 100% of "
                "windows when on, never when off; beacons on ch 1",
                mac="00:00:00:13:4a:ae"),
]

# prefix (6 hex) -> (reason, weight). 000000 is confirmed on the bench camera;
# the others are common firmware/SDK defaults (LEAD until seen on a device).
PLACEHOLDER_PREFIXES: dict[str, tuple[str, float]] = {
    "000000": ("all-zero address prefix, a firmware default (registry says Xerox, 1980s)", 0.45),
    "001122": ("default address 00:11:22:.. (lead)", 0.3),
    "123456": ("default address 12:34:56:.. (lead)", 0.3),
    "aabbcc": ("default address aa:bb:cc:.. (lead)", 0.3),
}


def _hex(mac: str) -> str:
    return mac.replace(":", "").replace("-", "").lower()


def known_device(mac: str, radio: str = "wifi") -> KnownDevice | None:
    mac = mac.lower()
    return next((d for d in KNOWN_DEVICES if d.mac == mac and d.radio == radio), None)


def placeholder_mac(mac: str) -> tuple[str, float] | None:
    """(reason, weight) if the address uses a placeholder prefix.

    An all-zero *full* address is a malformed frame, not a device, so it is
    ignored.
    """
    h = _hex(mac)
    if len(h) != 12 or h == "0" * 12:
        return None
    return PLACEHOLDER_PREFIXES.get(h[:6])
