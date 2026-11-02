"""Fuses WiFi, BLE and thermal evidence into findings for the sweep UI."""

from __future__ import annotations

from dataclasses import asdict, dataclass, field

import numpy as np

from .detectors import Evidence
from .detectors.ble import BleDetector
from .detectors.thermal import ThermalDetector
from .detectors.wifi import WifiDetector, probe_periodicity
from .finder import Finder, Target
from .health import Health
from .known_devices import known_device
from .footprints import PROFILES, footprint_check, profile_for
from .protocol import BleAdv, Dwell, Hello, ThermalFrame, WifiAp, WifiProbe, WifiTx
from .signatures import LearnedSignature, OuiDb, load_learned

REPORT_MIN = 0.3   # below this, a device is not listed as a finding
DETECT_MIN = 0.6   # at or above: "detected" (haptic alert)

HAPTIC_ALERT = 14  # DRV2605 ROM library effect: strong buzz 100%
HAPTIC_CLICK = 1   # strong click

CATEGORY_LABEL = {
    "camera": "Hidden camera",
    "gps_tracker": "GPS tracker",
    "ble_tracker": "Bluetooth tracker",
    "smart_glasses": "Recording glasses",
    "heat_source": "Compact heat source",
}


@dataclass
class Finding:
    key: str
    category: str
    title: str
    confidence: float
    evidence: list[Evidence]
    radio: str  # wifi | ble | thermal
    mac: str = ""
    vendor: str = ""
    ch: int | None = None
    rssi: float | None = None
    trend: str = ""  # warmer | colder | steady
    first_seen: float = 0.0
    last_seen: float = 0.0
    rssi_series: list = field(default_factory=list)
    profile: dict | None = None  # expected footprint (footprints.py)
    footprint: list = field(default_factory=list)  # expected vs observed per modality


def noisy_or(ws) -> float:
    p = 1.0
    for w in ws:
        p *= 1 - w
    return 1 - p


def combine(evs: list[Evidence]) -> tuple[str, float]:
    """Pick the dominant category; strongest evidence per source counts once."""
    best: dict[str, dict[str, float]] = {}
    for e in evs:
        by_src = best.setdefault(e.category, {})
        by_src[e.source] = max(by_src.get(e.source, 0), e.weight)
    scored = {c: noisy_or(s.values()) for c, s in best.items()}
    cat = max(scored, key=scored.get)
    return cat, scored[cat]


def rssi_trend(series, now: float) -> str:
    a = [r for t, r in series if now - 4 <= t <= now]
    b = [r for t, r in series if now - 10 <= t < now - 4]
    if len(a) < 2 or len(b) < 2:
        return ""
    d = np.mean(a) - np.mean(b)
    return "warmer" if d > 3 else "colder" if d < -3 else "steady"


class Engine:
    def __init__(self, oui: OuiDb | None = None, learned: list[LearnedSignature] | None = None):
        self.oui = oui or OuiDb()
        learned = load_learned() if learned is None else learned
        self.wifi = WifiDetector(self.oui, learned)
        self.ble = BleDetector(learned)
        self.thermal = ThermalDetector()
        self.now = 0.0
        self.hello: Hello | None = None
        self.counts = {"tx": 0, "ap": 0, "probe": 0, "ble": 0, "ir": 0}
        self.locked_ch: int | None = None
        self.outbox: list[str] = []  # commands for the sensor node
        self._alerted: set[str] = set()
        self.health = Health()
        self.finder = Finder()

    # ------------------------------------------------------------ input
    def ingest(self, ev) -> None:
        self.now = max(self.now, ev.ts)
        kind = {BleAdv: "ble", ThermalFrame: "ir", Hello: "hello"}.get(type(ev), "wifi")
        self.health.record(kind, ev.ts)
        if isinstance(ev, Dwell):
            self.health.dwell_ch.append((ev.ts, ev.ch))
        if isinstance(ev, (WifiTx, WifiAp, WifiProbe, Dwell)):
            self.wifi.ingest(ev)
            key = {WifiTx: "tx", WifiAp: "ap", WifiProbe: "probe"}.get(type(ev))
            if key:
                self.counts[key] += 1
        elif isinstance(ev, BleAdv):
            self.ble.ingest(ev)
            self.counts["ble"] += 1
        elif isinstance(ev, ThermalFrame):
            self.thermal.ingest(ev)
            self.counts["ir"] += 1
        elif isinstance(ev, Hello):
            self.hello = ev
        self.wifi.finish_motion_tests(self.now)
        if self.locked_ch and not self.wifi.active_motion_test(self.now) and self._auto_locked:
            self.unlock()
            self._lock_for_target()
        cmd = self.finder.pulse(self) if self.finder.target else None
        if cmd:
            self.outbox.append(cmd)

    # ------------------------------------------------------------ commands
    _auto_locked = False

    def note_unparsed(self, obj: dict) -> None:
        if obj.get("t") != "ack":
            self.health.unparsed += 1
            self.health.last_unparsed = str(obj)

    def pop_command(self) -> str:
        cmd = self.outbox.pop(0)
        self.health.commands.append((self.now, cmd))
        return cmd

    def track(self, key: str) -> Target | None:
        """Start hot/cold guidance toward a finding (key = "wifi:<mac>" | "ble:<mac>")."""
        f = next((f for f in self.findings() if f.key == key), None)
        radio, _, mac = key.partition(":")
        if radio not in ("wifi", "ble"):
            return None
        t = Target(key, radio, mac, f.profile["id"] if f and f.profile else None,
                   f.profile["name"] if f and f.profile else (f.title if f else mac), self.now)
        self.finder.start(t)
        self._lock_for_target()
        return t

    def untrack(self) -> None:
        was_wifi = self.finder.target and self.finder.target.radio == "wifi"
        self.finder.stop()
        if was_wifi and self.locked_ch and not self.wifi.active_motion_test(self.now):
            self.unlock()

    def _lock_for_target(self) -> None:
        """While hopping a WiFi device is heard 1/13 of the time; too sparse to steer by."""
        t = self.finder.target
        if t and t.radio == "wifi" and t.mac in self.wifi.tx and self.wifi.tx[t.mac].ch:
            ch = self.wifi.tx[t.mac].ch
            if self.locked_ch != ch:
                self.lock(ch)

    def lock(self, ch: int, auto: bool = False) -> None:
        self.locked_ch, self._auto_locked = ch, auto
        self.outbox.append(f"lock {ch}")

    def unlock(self) -> None:
        self.locked_ch, self._auto_locked = None, False
        self.outbox.append("hop")

    def start_motion_test(self, target: str | None = None, **kw):
        """Lock onto the target's channel (or the top camera candidate's) and
        run the still/move schedule. Returns the MotionTest."""
        if target is None:
            cams = [f for f in self.findings() if f.category == "camera" and f.radio == "wifi"]
            target = cams[0].mac if cams else None
        mt = self.wifi.start_motion_test(self.now, target, **kw)
        if mt.ch:
            self.lock(mt.ch, auto=True)
        return mt

    # ------------------------------------------------------------ output
    def findings(self) -> list[Finding]:
        now, out = self.now, []
        hot = self.thermal.stable_sources()

        for st in self.wifi.tx.values():
            if now - st.last_ts > 90:
                continue
            evs = self.wifi.evidence(st, now)
            if not evs:
                continue
            rssi = st.rssi_now()
            cat, _ = combine(evs)
            if cat == "camera" and hot and rssi is not None and rssi > -50:
                evs.append(Evidence("camera", "compact heat source in view while camera RF is "
                                              "strong", 0.25, "thermal"))
            cat, conf = combine(evs)
            if conf < REPORT_MIN:
                continue
            kd = known_device(st.mac)
            name = st.ssid or st.vendor or "unknown device"
            title = kd.label if kd else f"{CATEGORY_LABEL[cat]}? ({name})"
            out.append(Finding(
                f"wifi:{st.mac}", cat, title, conf, evs, "wifi",
                st.mac, st.vendor, st.ch, rssi, rssi_trend(st.rssi, now), st.first_ts,
                st.last_ts, [r for _, r in list(st.rssi)[-60:]]))

        for d in self.ble.active(now):
            if not d.matches:
                continue
            evs = [Evidence(m.category, m.label, m.weight, m.source) for m in d.matches.values()]
            cat, conf = combine(evs)
            if conf < REPORT_MIN:
                continue
            top = max(d.matches.values(), key=lambda m: m.weight)
            out.append(Finding(
                f"ble:{d.mac}", cat, top.label, conf, evs, "ble", d.mac,
                d.last.name if d.last else "", None, d.rssi_now(), rssi_trend(d.rssi, now),
                d.first_ts, d.last_ts, [r for _, r in list(d.rssi)[-60:]]))

        for tr in hot:
            w = 0.35 * min(1.0, tr.contrast / 10)
            evs = [Evidence("heat_source", f"compact source +{tr.contrast:.1f} °C above room, "
                                           f"steady for {tr.hits} frames", w, "thermal")]
            out.append(Finding(f"ir:{tr.id}", "heat_source", "Warm object: inspect closely", w,
                               evs, "thermal", first_seen=tr.first_ts, last_seen=tr.last_ts))

        for f in out:
            self._annotate(f, hot)
        out.sort(key=lambda f: (f.category == "heat_source", -f.confidence))
        return out

    def _annotate(self, f: Finding, hot) -> None:
        """Attach the device profile and expected-vs-observed footprint."""
        p = profile_for(f.category, f.title)
        if p is None:
            return
        obs: dict = {"ble_count": 0}
        if f.radio == "thermal":
            obs["thermal_delta"] = next(
                (tr.contrast for tr in hot if f"ir:{tr.id}" == f.key), None)
        elif hot and f.rssi is not None and f.rssi > -50:
            obs["thermal_delta"] = max(tr.contrast for tr in hot)
        if f.radio == "wifi" and f.mac in self.wifi.tx:
            st = self.wifi.tx[f.mac]
            if st.total_frames:
                obs["kBps"], obs["duty"] = st.rate_kbps(self.now), st.duty(self.now)
            per = probe_periodicity(st.probe_ts)
            obs["periodic"] = per and f"every {per['period']:.0f} s"
        if f.radio == "ble" and f.mac in self.ble.devs:
            obs["ble_count"] = self.ble.devs[f.mac].count
        f.profile = {"id": p.id, "name": p.name, "thermal": p.thermal.level,
                     "thermal_note": p.thermal.note, "where_to_look": p.where_to_look,
                     "how_to_confirm": p.how_to_confirm,
                     "lookalikes": [PROFILES[k].name for k in p.lookalikes]}
        f.footprint = footprint_check(p, obs)

    def poll_alerts(self, findings: list[Finding]) -> None:
        for f in findings:
            if f.confidence >= DETECT_MIN and f.category != "heat_source" and f.key not in self._alerted:
                self._alerted.add(f.key)
                self.outbox.append(f"haptic {HAPTIC_ALERT}")

    def verdict(self, findings: list[Finding]) -> str:
        threats = [f for f in findings if f.category != "heat_source"]
        if any(f.confidence >= DETECT_MIN for f in threats):
            return "detected"
        if threats:
            return "possible"
        return "clear"

    def snapshot(self, thermal: bool = True, debug: bool = False) -> dict:
        fs = self.findings()
        self.poll_alerts(fs)
        mt = self.wifi.active_motion_test(self.now)
        th = None
        if thermal and self.thermal.last is not None:
            t = self.thermal.last.temps
            th = {"w": t.shape[1], "h": t.shape[0], "data": np.round(t, 1).ravel().tolist(),
                  "ambient": self.thermal.ambient,
                  "hotspots": [asdict(h) for h in self.thermal.hotspots]}
        return {
            "now": self.now,
            "verdict": self.verdict(fs),
            "node": asdict(self.hello) if self.hello else None,
            "counts": self.counts,
            "locked_ch": self.locked_ch,
            "motion_test": None if mt is None else {
                "phase": mt.phase_at(self.now), "remaining": mt.end - self.now,
                "target": mt.target, "ch": mt.ch},
            "findings": [{**asdict(f), "evidence": [asdict(e) for e in f.evidence]} for f in fs],
            "wifi": self._wifi_table(),
            "ble": self._ble_table(),
            "thermal": th,
            "finder": self.finder.state(self),
            "debug": self.debug() if debug else None,
        }

    def debug(self) -> dict:
        """Pipeline health plus devices that showed evidence but stayed below the
        reporting threshold, so thresholds can be tuned."""
        near = []
        for st in self.wifi.tx.values():
            if self.now - st.last_ts > 90:
                continue
            evs = self.wifi.evidence(st, self.now)
            if evs:
                cat, conf = combine(evs)
                if conf < REPORT_MIN:
                    near.append({"mac": st.mac, "category": cat, "confidence": round(conf, 2),
                                 "evidence": [e.text for e in evs]})
        return {**self.health.snapshot(self),
                "thresholds": {"report": REPORT_MIN, "detect": DETECT_MIN},
                "near_misses": near,
                "motion_results": self.wifi.motion_results}

    def _wifi_table(self, n: int = 40) -> list[dict]:
        rows = []
        for st in self.wifi.tx.values():
            if self.now - st.last_ts > 60:
                continue
            rows.append({"mac": st.mac, "vendor": st.vendor, "ssid": st.ssid, "ap": st.is_ap,
                         "ch": st.ch or None, "rssi": st.rssi_now(), "kBps": round(st.rate_kbps(self.now), 1),
                         "duty": round(st.duty(self.now), 2), "probes": len(st.probe_ts)})
        rows.sort(key=lambda r: -r["kBps"])
        return rows[:n]

    def _ble_table(self, n: int = 40) -> list[dict]:
        rows = []
        for d in self.ble.active(self.now):
            a = d.last
            rows.append({"mac": d.mac, "name": a.name, "rssi": d.rssi_now(),
                         "company": None if a.company_id is None else f"0x{a.company_id:04X}",
                         "svc": a.svc + list(a.sd), "count": d.count,
                         "match": ", ".join(d.matches) or ""})
        rows.sort(key=lambda r: (not r["match"], -(r["rssi"] or -999)))
        return rows[:n]
