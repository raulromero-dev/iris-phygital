"""Wire protocol: newline-delimited JSON from the sensor node (docs/PROTOCOL.md).

Every parsed event carries ``ts`` in host seconds. The serial source stamps
host receive time; recordings store it so replays are reproducible.
"""

from __future__ import annotations

import base64
import json
from dataclasses import dataclass, field

import numpy as np


@dataclass
class WifiTx:
    """Data-frame bytes sent by one transmitter during one channel dwell."""
    ts: float
    mac: str
    peer: str
    ch: int
    dur: float  # seconds the radio sat on this channel
    bytes: int
    frames: int
    rssi: int


@dataclass
class WifiAp:
    ts: float
    bssid: str
    ssid: str
    ch: int
    rssi: int


@dataclass
class WifiProbe:
    ts: float
    mac: str
    ssid: str
    ch: int
    rssi: int


@dataclass
class Dwell:
    ts: float
    ch: int
    dur: float


@dataclass
class BleAdv:
    ts: float
    mac: str
    rssi: int
    name: str = ""
    mfg: bytes = b""  # raw manufacturer data, first two bytes = company id (LE)
    svc: list[str] = field(default_factory=list)  # advertised service UUIDs
    sd: dict[str, bytes] = field(default_factory=dict)  # service data by UUID
    atype: int = 0  # 0 public, 1 random
    conn: bool = False
    flags: int = -1  # advertising flags (AD type 0x01), -1 if not sent

    @property
    def company_id(self) -> int | None:
        return int.from_bytes(self.mfg[:2], "little") if len(self.mfg) >= 2 else None

    @property
    def mfg_payload(self) -> bytes:
        return self.mfg[2:]


@dataclass
class ThermalFrame:
    ts: float
    temps: np.ndarray  # (h, w) degC


@dataclass
class Hello:
    ts: float
    fw: str
    ir: bool
    haptic: bool


Event = WifiTx | WifiAp | WifiProbe | Dwell | BleAdv | ThermalFrame | Hello


def norm_uuid(u: str) -> str:
    """Canonical lowercase UUID; 16-bit SIG UUIDs ("0xfeed", "feed") -> 4 hex chars."""
    u = u.lower().removeprefix("0x")
    if len(u) == 36 and u.startswith("0000") and u.endswith("-0000-1000-8000-00805f9b34fb"):
        return u[4:8]
    return u


def parse(obj: dict, ts: float) -> Event | None:
    t = obj.get("t")
    if t == "tx":
        return WifiTx(ts, obj["mac"], obj.get("peer", ""), obj["ch"], obj["dur"] / 1000,
                      obj["bytes"], obj["frames"], obj["rssi"])
    if t == "ap":
        return WifiAp(ts, obj["bssid"], obj.get("ssid", ""), obj["ch"], obj["rssi"])
    if t == "probe":
        return WifiProbe(ts, obj["mac"], obj.get("ssid", ""), obj["ch"], obj["rssi"])
    if t == "dwell":
        return Dwell(ts, obj["ch"], obj["dur"] / 1000)
    if t == "ble":
        return BleAdv(
            ts, obj["mac"].lower(), obj["rssi"], obj.get("name", ""),
            bytes.fromhex(obj.get("mfg", "")),
            [norm_uuid(u) for u in obj.get("svc", [])],
            {norm_uuid(k): bytes.fromhex(v) for k, v in obj.get("sd", {}).items()},
            obj.get("atype", 0), obj.get("conn", False), obj.get("flags", -1),
        )
    if t == "ir":
        raw = np.frombuffer(base64.b64decode(obj["d"]), dtype="<i2")
        return ThermalFrame(ts, raw.reshape(obj["h"], obj["w"]).astype(np.float32) / 100)
    if t == "hello":
        return Hello(ts, obj.get("fw", "?"), obj.get("ir", False), obj.get("haptic", False))
    return None


def parse_line(line: str, ts: float) -> tuple[dict, Event | None] | None:
    """Parse one line. Returns (raw_obj, event) or None for non-JSON noise (boot logs)."""
    line = line.strip()
    if not line.startswith("{"):
        return None
    try:
        obj = json.loads(line)
    except json.JSONDecodeError:
        return None
    if "ts" in obj:  # recorded line: trust its stored host time
        ts = obj["ts"]
    try:
        return obj, parse(obj, ts)
    except (KeyError, ValueError, TypeError):
        return obj, None


def encode_thermal(temps: np.ndarray) -> dict:
    """Inverse of the "ir" message, used by the simulator."""
    h, w = temps.shape
    cdeg = np.round(temps * 100).astype("<i2")
    return {"t": "ir", "w": w, "h": h, "d": base64.b64encode(cdeg.tobytes()).decode()}
