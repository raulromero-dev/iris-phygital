"""BLE evidence: trackers (AirGuard signatures) and smart glasses (company IDs)."""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass, field

import numpy as np

from ..protocol import BleAdv
from ..signatures import BleMatch, LearnedSignature, match_ble


@dataclass
class BleDev:
    mac: str
    first_ts: float
    last_ts: float = 0.0
    count: int = 0
    last: BleAdv | None = None
    matches: dict[str, BleMatch] = field(default_factory=dict)  # by label
    rssi: deque = field(default_factory=lambda: deque(maxlen=400))

    def rssi_now(self) -> float | None:
        if not self.rssi:
            return None
        recent = [r for t, r in self.rssi if t >= self.rssi[-1][0] - 3]
        return float(np.mean(recent))


class BleDetector:
    def __init__(self, learned: list[LearnedSignature] = ()):
        self.learned = list(learned)
        self.devs: dict[str, BleDev] = {}

    def ingest(self, adv: BleAdv) -> None:
        d = self.devs.get(adv.mac)
        if d is None:
            d = self.devs[adv.mac] = BleDev(adv.mac, adv.ts)
        d.last_ts, d.last = adv.ts, adv
        d.count += 1
        d.rssi.append((adv.ts, adv.rssi))
        for m in match_ble(adv, self.learned):
            d.matches[m.label] = m

    def active(self, now: float, stale_s: float = 60) -> list[BleDev]:
        return [d for d in self.devs.values() if now - d.last_ts <= stale_s]
