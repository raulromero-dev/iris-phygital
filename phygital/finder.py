"""Find mode: hot/cold guidance toward one selected device.

Proximity comes from RSSI. Distance uses the log-distance path-loss model
d = 10 ** ((RSSI_1m - rssi) / (10 * n)); indoors n is ~2-3 and walls, bodies
and antenna orientation add +/-5 dB, so the distance is a rough band, not a
measurement. The *trend* (warmer/colder over a few seconds of walking) is the
reliable signal, which is why the UI leads with it.

RSSI_1M values are ESTIMATES until measured on the bench: place each device
1 m from the node and record the median RSSI.
"""

from __future__ import annotations

import math
from dataclasses import dataclass

import numpy as np

PATH_LOSS_N = 2.5
RSSI_1M = {  # dBm at 1 m, per footprint profile (estimates)
    "wifi_spy_camera": -40,
    "cellular_gps_tracker": -50,
    "airtag": -60,
    "ble_tag": -60,
    "meta_glasses": -58,
    "snap_spectacles": -58,
}
DEFAULT_RSSI_1M = -50
LEVELS = [(0.5, "burning"), (1.5, "hot"), (3.0, "warm"), (6.0, "cool"), (math.inf, "cold")]
STALE_S = 10.0


@dataclass
class Target:
    key: str
    radio: str  # wifi | ble
    mac: str
    profile: str | None
    title: str
    since: float


def distance_m(rssi: float, rssi_1m: float, n: float = PATH_LOSS_N) -> float:
    return 10 ** ((rssi_1m - rssi) / (10 * n))


def heat(d: float) -> float:
    """0 (>=10 m) .. 1 (<=0.3 m), log-scaled so the last metre matters most."""
    return float(np.clip(1 - math.log10(max(d, 0.3) / 0.3) / math.log10(10 / 0.3), 0, 1))


def level(d: float) -> str:
    return next(name for limit, name in LEVELS if d <= limit)


class Finder:
    def __init__(self):
        self.target: Target | None = None
        self._last_pulse = 0.0

    def start(self, t: Target) -> None:
        self.target, self._last_pulse = t, 0.0

    def stop(self) -> None:
        self.target = None

    def _series(self, engine):
        t = self.target
        if t.radio == "wifi" and t.mac in engine.wifi.tx:
            return engine.wifi.tx[t.mac].rssi
        if t.radio == "ble" and t.mac in engine.ble.devs:
            return engine.ble.devs[t.mac].rssi
        return ()

    def state(self, engine) -> dict | None:
        t = self.target
        if t is None:
            return None
        now, series = engine.now, list(self._series(engine))
        out = {"key": t.key, "title": t.title, "mac": t.mac, "radio": t.radio,
               "since": now - t.since, "level": None, "heat": None, "distance_m": None,
               "trend": None, "rssi": None, "last_heard": None, "series": [],
               "note": None, "thermal": None}
        if not series:
            out["note"] = "waiting for signal"
            return out
        out["last_heard"] = now - series[-1][0]
        out["series"] = [[round(ts - now, 1), r] for ts, r in series if ts >= now - 30]
        if out["last_heard"] > STALE_S:
            out["note"] = ("tracker only transmits every ~60 s, hold still"
                           if t.profile == "cellular_gps_tracker" else "signal lost")
        # Median over a short window rejects single-packet fades.
        recent = [r for ts, r in series if ts >= series[-1][0] - 3]
        rssi = float(np.median(recent))
        d = distance_m(rssi, RSSI_1M.get(t.profile, DEFAULT_RSSI_1M))
        a = [r for ts, r in series if now - 3 <= ts <= now]
        b = [r for ts, r in series if now - 8 <= ts < now - 3]
        trend = None
        if len(a) >= 2 and len(b) >= 2:
            delta = float(np.mean(a) - np.mean(b))
            trend = "warmer" if delta > 2 else "colder" if delta < -2 else "same"
        out.update(rssi=round(rssi, 1), distance_m=round(d, 1), heat=round(heat(d), 2),
                   level=level(d), trend=trend)
        # For heat-emitting targets, say whether the thermal view has a candidate.
        if t.profile in ("wifi_spy_camera",):
            compact = [h for h in engine.thermal.hotspots if h.kind == "compact"]
            if compact:
                out["thermal"] = round(max(h.contrast for h in compact), 1)
        return out

    def pulse(self, engine) -> str | None:
        """Geiger-style haptic: clicks every 2 s when cold, every 0.25 s when burning."""
        s = self.state(engine)
        if not s or s["heat"] is None or s["last_heard"] > STALE_S:
            return None
        interval = 2.0 - 1.75 * s["heat"]
        if engine.now - self._last_pulse < interval:
            return None
        self._last_pulse = engine.now
        return "haptic 14" if s["level"] == "burning" else "haptic 1"
