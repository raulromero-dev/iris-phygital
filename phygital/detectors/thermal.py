"""Thermal evidence from the MLX90640 (32x24, 55 deg FOV).

Powered electronics (image sensor + video encoder + radio) run several degrees
above room temperature. We look for *compact* hot regions relative to the
scene median; large regions are people, pets, radiators or screens.

Physical limit: at 55 deg / 32 px each pixel spans ~3 cm at 1 m, so a pinhole
module is sub-pixel beyond ~1 m. The sweep must bring the sensor close to
suspected objects (smoke detectors, chargers, clocks, plants, vents).
"""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass, field

import numpy as np

from ..protocol import ThermalFrame

DELTA_C = 3.5        # minimum contrast above scene median
MAX_COMPACT_PX = 12  # bigger than this is not a small device
LARGE_PX = 40        # people / appliances


@dataclass
class Hotspot:
    x: float
    y: float
    size: int
    peak: float
    contrast: float
    bbox: tuple[int, int, int, int]  # x0, y0, x1, y1 (inclusive)
    kind: str  # compact | medium | large


@dataclass
class Track:
    id: int
    x: float
    y: float
    first_ts: float
    last_ts: float
    hits: int = 1
    peak: float = 0.0
    contrast: float = 0.0
    positions: deque = field(default_factory=lambda: deque(maxlen=40))

    @property
    def jitter(self) -> float:
        p = np.array(self.positions)
        return float(p.std(axis=0).sum()) if len(p) > 1 else 0.0


def components(mask: np.ndarray) -> list[list[tuple[int, int]]]:
    """4-connected components, without a scipy dependency (frame is 768 px)."""
    h, w = mask.shape
    seen = np.zeros_like(mask, dtype=bool)
    comps = []
    for y0, x0 in zip(*np.nonzero(mask)):
        if seen[y0, x0]:
            continue
        stack, comp = [(y0, x0)], []
        seen[y0, x0] = True
        while stack:
            y, x = stack.pop()
            comp.append((y, x))
            for ny, nx in ((y + 1, x), (y - 1, x), (y, x + 1), (y, x - 1)):
                if 0 <= ny < h and 0 <= nx < w and mask[ny, nx] and not seen[ny, nx]:
                    seen[ny, nx] = True
                    stack.append((ny, nx))
        comps.append(comp)
    return comps


def find_hotspots(t: np.ndarray, delta: float = DELTA_C) -> tuple[float, list[Hotspot]]:
    ambient = float(np.median(t))
    out = []
    for comp in components(t > ambient + delta):
        ys, xs = np.array(comp).T
        vals = t[ys, xs]
        size = len(comp)
        kind = "compact" if size <= MAX_COMPACT_PX else "large" if size >= LARGE_PX else "medium"
        out.append(Hotspot(
            x=float(np.average(xs, weights=vals - ambient)),
            y=float(np.average(ys, weights=vals - ambient)),
            size=size, peak=float(vals.max()), contrast=float(vals.max() - ambient),
            bbox=(int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())), kind=kind))
    return ambient, out


class ThermalDetector:
    """Per-frame hotspots plus tracks for compact sources that stay put
    (meaningful when the user holds the sensor still on an object)."""

    def __init__(self):
        self.last: ThermalFrame | None = None
        self.ambient = 0.0
        self.hotspots: list[Hotspot] = []
        self.tracks: dict[int, Track] = {}
        self._next = 1

    def ingest(self, fr: ThermalFrame) -> None:
        self.last = fr
        self.ambient, self.hotspots = find_hotspots(fr.temps)
        for hs in (h for h in self.hotspots if h.kind == "compact"):
            best = min(self.tracks.values(), default=None,
                       key=lambda tr: (tr.x - hs.x) ** 2 + (tr.y - hs.y) ** 2)
            if best and (best.x - hs.x) ** 2 + (best.y - hs.y) ** 2 <= 4 and fr.ts - best.last_ts < 2:
                best.x, best.y = 0.7 * best.x + 0.3 * hs.x, 0.7 * best.y + 0.3 * hs.y
                best.hits += 1
                best.last_ts = fr.ts
            else:
                best = self.tracks[self._next] = Track(self._next, hs.x, hs.y, fr.ts, fr.ts)
                self._next += 1
            best.peak, best.contrast = hs.peak, hs.contrast
            best.positions.append((hs.x, hs.y))
        for k in [k for k, tr in self.tracks.items() if fr.ts - tr.last_ts > 3]:
            del self.tracks[k]

    def stable_sources(self, min_hits: int = 8) -> list[Track]:
        return [tr for tr in self.tracks.values() if tr.hits >= min_hits and tr.jitter < 1.0]
