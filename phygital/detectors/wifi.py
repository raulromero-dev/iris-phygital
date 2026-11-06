"""WiFi evidence: video-like uplink, motion correlation, camera SSIDs/vendors,
and periodic probe scanning.

Video uplink: a WiFi camera transmits a continuous encoded stream (H.264 /
MJPEG). We see that as one transmitter MAC with high byte rate, high duty
cycle across dwell windows, and large frames.

Motion correlation (SnoopDog, Singh et al., USENIX Sec '21; Lumos, Sharma et
al., USENIX Sec '22): variable-bitrate encoders send more bytes when the scene
changes. The user alternates still/move in front of the suspected area; a
camera that sees them shows traffic that tracks the schedule.
"""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass, field

import numpy as np

from . import Evidence
from ..known_devices import known_device, placeholder_mac
from ..protocol import Dwell, WifiAp, WifiProbe, WifiTx
from ..signatures import (CAMERA_SSID_LEADS, LearnedSignature, OuiDb,
                          is_randomized, vendor_rule)

WINDOW_S = 30.0  # rate statistics look back this far


@dataclass
class TxState:
    mac: str
    vendor: str = ""
    ch: int = 0
    peer: str = ""
    first_ts: float = 0.0
    last_ts: float = 0.0
    total_bytes: int = 0
    total_frames: int = 0
    # (ts, bytes_per_s, frames) per dwell on this MAC's channel, zeros included
    samples: deque = field(default_factory=lambda: deque(maxlen=2400))
    rssi: deque = field(default_factory=lambda: deque(maxlen=400))  # (ts, rssi)
    ssid: str = ""  # set if this MAC also beacons
    is_ap: bool = False
    probe_ts: list = field(default_factory=list)
    probe_ssids: set = field(default_factory=set)

    def recent(self, now: float, window: float = WINDOW_S) -> np.ndarray:
        s = [(r, f) for t, r, f in self.samples if t >= now - window]
        return np.array(s, dtype=float).reshape(-1, 2)

    def rate_kbps(self, now: float) -> float:
        r = self.recent(now)
        return float(r[:, 0].mean() / 1000) if len(r) else 0.0

    def duty(self, now: float) -> float:
        r = self.recent(now)
        return float((r[:, 0] > 0).mean()) if len(r) else 0.0

    def avg_frame(self) -> float:
        return self.total_bytes / self.total_frames if self.total_frames else 0.0

    def rssi_now(self) -> float | None:
        if not self.rssi:
            return None
        recent = [r for t, r in self.rssi if t >= self.rssi[-1][0] - 3]
        return float(np.mean(recent))


class MotionTest:
    """Alternating still/move schedule, SnoopDog-style."""

    def __init__(self, start: float, still_s: float = 10, move_s: float = 10,
                 cycles: int = 3, target: str | None = None, ch: int | None = None):
        self.start, self.still_s, self.move_s, self.cycles = start, still_s, move_s, cycles
        self.target, self.ch = target, ch
        self.end = start + cycles * (still_s + move_s)

    def phase_at(self, ts: float) -> str | None:
        if not self.start <= ts < self.end:
            return None
        return "still" if (ts - self.start) % (self.still_s + self.move_s) < self.still_s else "move"

    def evaluate(self, tx: TxState) -> dict | None:
        rows = [(r, self.phase_at(t) == "move") for t, r, _ in tx.samples
                if self.phase_at(t) is not None]
        if len(rows) < 12:
            return None
        rate = np.array([r for r, _ in rows])
        mv = np.array([m for _, m in rows], dtype=float)
        if mv.min() == mv.max() or rate.std() == 0:
            return {"n": len(rows), "r": 0.0, "ratio": 1.0}
        still_mean = rate[mv == 0].mean()
        ratio = rate[mv == 1].mean() / still_mean if still_mean > 0 else float("inf")
        r = float(np.corrcoef(rate, mv)[0, 1])
        return {"n": len(rows), "r": r, "ratio": float(min(ratio, 99.0))}


class WifiDetector:
    def __init__(self, oui: OuiDb, learned: list[LearnedSignature] = ()):
        self.oui, self.learned = oui, list(learned)
        self.tx: dict[str, TxState] = {}
        self.aps: dict[str, WifiAp] = {}
        self._seen_in_dwell: dict[int, set[str]] = {}
        self.motion_tests: list[MotionTest] = []
        self.motion_results: dict[str, dict] = {}

    def _get(self, mac: str, ts: float) -> TxState:
        st = self.tx.get(mac)
        if st is None:
            st = self.tx[mac] = TxState(mac, vendor=self.oui.vendor(mac), first_ts=ts)
        return st

    def ingest(self, ev) -> None:
        if isinstance(ev, WifiTx):
            st = self._get(ev.mac, ev.ts)
            st.ch, st.peer, st.last_ts = ev.ch, ev.peer, ev.ts
            st.total_bytes += ev.bytes
            st.total_frames += ev.frames
            st.samples.append((ev.ts, ev.bytes / max(ev.dur, 1e-3), ev.frames))
            st.rssi.append((ev.ts, ev.rssi))
            self._seen_in_dwell.setdefault(ev.ch, set()).add(ev.mac)
        elif isinstance(ev, Dwell):
            # Transmitters known on this channel but silent this dwell -> rate 0
            seen = self._seen_in_dwell.pop(ev.ch, set())
            for st in self.tx.values():
                if st.ch == ev.ch and st.mac not in seen and st.total_frames:
                    st.samples.append((ev.ts, 0.0, 0))
        elif isinstance(ev, WifiAp):
            self.aps[ev.bssid] = ev
            st = self._get(ev.bssid, ev.ts)
            st.is_ap, st.ssid, st.ch, st.last_ts = True, ev.ssid, ev.ch, ev.ts
            st.rssi.append((ev.ts, ev.rssi))
        elif isinstance(ev, WifiProbe):
            st = self._get(ev.mac, ev.ts)
            st.last_ts = ev.ts
            st.probe_ts.append(ev.ts)
            if ev.ssid:
                st.probe_ssids.add(ev.ssid)
            st.rssi.append((ev.ts, ev.rssi))

    # ------------------------------------------------------------ motion test
    def start_motion_test(self, ts: float, target: str | None = None, **kw) -> MotionTest:
        ch = self.tx[target].ch if target in self.tx else None
        mt = MotionTest(ts, target=target, ch=ch, **kw)
        self.motion_tests.append(mt)
        return mt

    def active_motion_test(self, ts: float) -> MotionTest | None:
        for mt in self.motion_tests:
            if mt.start <= ts < mt.end:
                return mt
        return None

    def finish_motion_tests(self, now: float) -> None:
        for mt in [m for m in self.motion_tests if m.end <= now]:
            for st in self.tx.values():
                res = mt.evaluate(st)
                if res:
                    self.motion_results[st.mac] = res
            self.motion_tests.remove(mt)

    # ------------------------------------------------------------ evidence
    def evidence(self, st: TxState, now: float) -> list[Evidence]:
        ev: list[Evidence] = []

        rate, duty, frame = st.rate_kbps(now), st.duty(now), st.avg_frame()
        n = len(st.recent(now))
        if n >= 6 and rate >= 8 and duty >= 0.6 and frame >= 400:
            w = 0.25 + 0.4 * min(1.0, rate / 60) * duty
            if st.is_ap:
                # Routers also push heavy downlink to phones; only a lead.
                w *= 0.5
            ev.append(Evidence("camera", f"continuous video-like uplink: {rate:.0f} kB/s, "
                                         f"{duty:.0%} duty, {frame:.0f} B frames", w, "traffic"))

        res = self.motion_results.get(st.mac)
        if res:
            if res["r"] >= 0.5 and res["ratio"] >= 1.3:
                ev.append(Evidence("camera", f"traffic follows your movement (r={res['r']:.2f}, "
                                             f"x{res['ratio']:.1f})", 0.9, "motion-test"))
            elif res["r"] >= 0.3 and res["ratio"] >= 1.15:
                ev.append(Evidence("camera", f"traffic weakly follows movement (r={res['r']:.2f})",
                                   0.5, "motion-test"))

        if st.ssid:
            for pat, label, w in CAMERA_SSID_LEADS:
                if pat.search(st.ssid):
                    ev.append(Evidence("camera", f'{label}: "{st.ssid}"', w, "ssid"))
                    break

        kd = known_device(st.mac)
        if kd:
            ev.append(Evidence(kd.category, f"known device: {kd.label}", kd.weight, "known device"))

        ph = placeholder_mac(st.mac)
        if ph:
            reason, w = ph
            # Only scanning, never sending data or beacons: tracker-like, not camera-like.
            only_probes = bool(st.probe_ts) and not st.total_frames and not st.is_ap
            ev.append(Evidence("gps_tracker" if only_probes else "camera",
                               f"no-name hardware: {reason}", w, "mac-pattern"))

        vr = vendor_rule(st.vendor)
        if vr and (st.total_frames or st.probe_ts):
            group, cat, w = vr
            ev.append(Evidence(cat, f"{group}: {st.vendor}", w, "oui"))

        per = probe_periodicity(st.probe_ts)
        if per and not is_randomized(st.mac) and st.total_frames == 0:
            ev.append(Evidence("gps_tracker", f"scans for WiFi every {per['period']:.0f}s like "
                                              f"clockwork (CV {per['cv']:.2f}); WiFi-assisted "
                                              "location trackers do this", 0.4, "probe-timing"))

        for sig in self.learned:
            if sig.matches_wifi(st.mac, st.ssid):
                ev.append(Evidence(sig.category, f"matches learned signature '{sig.label}'",
                                   sig.weight, "learned"))
        return ev


def probe_periodicity(ts: list[float], gap: float = 3.0) -> dict | None:
    """Group probes into bursts and test whether bursts recur on a fixed period."""
    if len(ts) < 4:
        return None
    bursts = [ts[0]]
    for a, b in zip(ts, ts[1:]):
        if b - a > gap:
            bursts.append(b)
    if len(bursts) < 4:
        return None
    iv = np.diff(bursts)
    med = float(np.median(iv))
    cv = float(iv.std() / iv.mean())
    if 15 <= med <= 900 and cv < 0.25:
        return {"period": med, "cv": cv, "bursts": len(bursts)}
    return None
