"""Which uplink activity is worth highlighting, and who could it be (2026-12-01).

Used by dash.py (laptop). The Android app implements the same rule on its own
(app/.../CellDetect.kt, same numbers, same test cases). Raul's ask: listen in parallel
with the follow check, name the bands and the carriers behind them, and only
highlight real uploading (a device recording/transmitting a lot), not noise.

What the receiver measures per 16 MHz slice is how many captures were busy.
Streaming video *to* a phone is downlink and invisible; a phone or camera
*sending* shows as a local rise in a few slices (2026-11-20: 30 % -> 70 % busy
at 2616 MHz during an upload, README). So a slice is highlighted when

  1. its busy share is >= RISE_BUSY points over its own baseline (or the
     cell-data load RISE_LOAD points, or the floor FLOOR_RISE_DB dB), and
  2. the rise is local: the quietest third of its band stays under RISE_BUSY / 2
     (2.4 GHz Wi-Fi leaking in lifts every slice at once; a real upload lifts a few,
     and on 2026-11-20 its neighbours by ~15 points, so a median was too strict), and
  3. it lasts SUSTAIN_ROUNDS full scans in a row (~2.5 min); one busy round
     is logged as noise and never highlighted.

The baseline is the 20th percentile of the slice's last 30 non-busy rounds.

ALL NUMBERS UNCALIBRATED. RISE_BUSY, RISE_LOAD and two rounds come from the
guided test below; the locality rule, the floor rise and the baseline window
are new proposals for the team to confirm (CLAUDE.md: ask before thresholds).

This file is part of experiments/cellular_test and, like the folder, GPL-3.0-or-later.
"""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path

RISE_BUSY = 25.0
RISE_LOAD = 15.0
FLOOR_RISE_DB = 6.0
SUSTAIN_ROUNDS = 2
MIN_BASELINE = 3
HISTORY_ROUNDS = 30
PIN_ROUNDS = 30
GAP_ROUNDS = 1

PCS = [1858, 1874, 1890, 1906]
N41 = list(range(2504, 2649, 16))
REF = 2426
GROUP = {**{m: "PCS" for m in PCS}, **{m: "n41" for m in N41}, REF: "ref"}

# FCC PCS uplink blocks (47 CFR 24.229, G block 2012). Which carrier holds each one
# depends on the market; nobody on the team has looked Boston's up, so the default
# says "depends", and the guided test can teach the real one (carriers.json).
PCS_BLOCKS = [(1850, "A"), (1865, "D"), (1870, "B"), (1885, "E"), (1890, "F"), (1895, "C"), (1910, "G")]
CARRIERS_FILE = Path(__file__).with_name("carriers.json")


def pcs_blocks(lo: float, hi: float) -> str:
    out = []
    for i, (start, name) in enumerate(PCS_BLOCKS):
        end = PCS_BLOCKS[i + 1][0] if i + 1 < len(PCS_BLOCKS) else 1915
        if start < hi and end > lo:
            out.append(name)
    return "/".join(out)


def learned() -> dict[int, str]:
    try:
        return {int(k): v for k, v in json.loads(CARRIERS_FILE.read_text()).items()}
    except Exception:
        return {}


def teach(mhz_list, carrier: str) -> None:
    """Remember that a phone on `carrier` showed up in these slices (guided test)."""
    d = learned()
    for m in mhz_list:
        d[int(m)] = carrier
    CARRIERS_FILE.write_text(json.dumps({str(k): v for k, v in sorted(d.items())}, indent=1) + "\n")


def band(mhz: int, known: dict[int, str] | None = None) -> dict:
    known = learned() if known is None else known
    if 1842 <= mhz <= 1922:
        b = pcs_blocks(mhz - 8, mhz + 8)
        return {"band": "PCS 1900 (LTE B2/B25, 5G n25)", "block": b,
                "carriers": known.get(mhz) or f"AT&T, T-Mobile or Verizon (block {b}: depends on the area)",
                "sure": mhz in known}
    if 2496 <= mhz <= 2690:
        return {"band": "2.5 GHz (5G n41 / LTE B41)", "block": "",
                "carriers": known.get(mhz) or "T-Mobile (incl. Mint, Google Fi, Metro)", "sure": True}
    return {"band": "2.4 GHz reference", "block": "", "carriers": "Wi-Fi / Bluetooth leakage, not cellular", "sure": True}


def kind(stops_with_you: int = 0) -> str:
    if stops_with_you >= 2:
        return (f"Kept sending at {stops_with_you} of your stops: something with you (a phone or camera in a bag, "
                "or a companion's phone) is uploading.")
    return "Sending a lot of data nearby: a phone on a video call or uploading video, or a camera streaming over cellular."


def _p20(xs):
    s = sorted(xs)
    return s[int((len(s) - 1) * 0.2)]


@dataclass
class _Hist:
    busy: list = field(default_factory=list)
    load: list = field(default_factory=list)
    floor: list = field(default_factory=list)
    run: int = 0
    quiet: int = 0
    ep: dict | None = None


class Detector:
    def __init__(self):
        self.hist: dict[int, _Hist] = {}
        self.round: list[dict] = []
        self.closed: list[dict] = []
        self.last: list[dict] = []

    def add(self, t: float, mhz: int, caps: int, busy: int, wide: int, floor: float, stop=None):
        if caps > 0:
            self.round.append({"t": t, "mhz": mhz, "busy": 100.0 * busy / caps, "load": 100.0 * wide / caps,
                               "floor": floor, "stop": stop})

    def open(self):
        return [h.ep for h in self.hist.values() if h.ep]

    def end_round(self) -> list[dict]:
        pre = []
        for r in self.round:
            h = self.hist.setdefault(r["mhz"], _Hist())
            armed = len(h.busy) >= MIN_BASELINE
            pre.append((r, h, armed,
                        r["busy"] - _p20(h.busy) if armed else 0.0,
                        r["load"] - _p20(h.load) if armed else 0.0,
                        r["floor"] - _p20(h.floor) if armed else 0.0))
        med = {}
        for g in ("PCS", "n41"):
            rises = sorted(p[3] for p in pre if p[2] and GROUP.get(p[0]["mhz"]) == g)
            if rises:
                med[g] = rises[len(rises) // 3]   # the quietest third of the band
        out = []
        for r, h, armed, rise, lrise, frise in pre:
            g = GROUP.get(r["mhz"], "ref")
            hot = False
            if g == "ref":
                state = "ref"
            elif not armed:
                state = "learning"
            else:
                local = med.get(g, 0.0) < RISE_BUSY / 2
                hot = local and (rise >= RISE_BUSY or lrise >= RISE_LOAD or frise >= FLOOR_RISE_DB)
                state = "busy" if hot else "quiet"
            if hot:
                h.run += 1; h.quiet = 0
                stops = set(h.ep["stops"]) if h.ep else set()
                if r["stop"] is not None:
                    stops.add(r["stop"])
                if h.ep is None:
                    h.ep = {"mhz": r["mhz"], "start": r["t"], "end": r["t"], "rounds": 1, "peak": rise, "stops": sorted(stops)}
                else:
                    h.ep.update(end=r["t"], rounds=h.ep["rounds"] + 1, peak=max(h.ep["peak"], rise), stops=sorted(stops))
                h.ep["highlighted"] = h.ep["rounds"] >= SUSTAIN_ROUNDS
            else:
                h.run = 0
                if h.ep:
                    h.quiet += 1
                    if h.quiet > GAP_ROUNDS:
                        self.closed.append(h.ep); h.ep = None; h.quiet = 0
            if state != "busy" or h.run > PIN_ROUNDS:
                h.busy.append(r["busy"]); h.load.append(r["load"]); h.floor.append(r["floor"])
                del h.busy[:-HISTORY_ROUNDS], h.load[:-HISTORY_ROUNDS], h.floor[:-HISTORY_ROUNDS]
            out.append({"mhz": r["mhz"], "state": state, "busy": r["busy"], "base": r["busy"] - rise if armed else None,
                        "rise": rise, "run": h.run, "highlighted": bool(h.ep and h.ep["rounds"] >= SUSTAIN_ROUNDS)})
        self.round = []
        self.last = out
        return out

    def flush(self):
        for h in self.hist.values():
            if h.ep:
                self.closed.append(h.ep); h.ep = None


if __name__ == "__main__":
    # Self-test: the same cases as the app's CellDetectTest, plus a replay of the 2026-11-20 desk test.
    import random
    rnd = random.Random(1)

    def scan(d, t, busy_of, stop=None):
        for m in PCS + N41 + [REF]:
            d.add(t, m, 40, int(max(0, min(100, busy_of(m))) * 40 / 100), 0, 30 + rnd.random(), stop)
        return d.end_round()

    idle = lambda m: 22 + rnd.randrange(12)
    up = {2616, 2632, 2648}
    d = Detector(); t = 0
    for _ in range(4): scan(d, t, idle); t += 75
    r1 = scan(d, t, lambda m: 66 if m in up else idle(m)); t += 75
    assert all(s["state"] == "busy" and not s["highlighted"] for s in r1 if s["mhz"] in up)
    r2 = scan(d, t, lambda m: 66 if m in up else idle(m)); t += 75
    assert all(s["highlighted"] for s in r2 if s["mhz"] in up) and not any(s["highlighted"] for s in r2 if s["mhz"] not in up)
    d = Detector()
    for _ in range(4): scan(d, t, idle); t += 75
    for _ in range(4): assert not any(s["highlighted"] for s in scan(d, t, lambda m: 70 if m in N41 else idle(m))); t += 75
    d = Detector()
    for _ in range(4): scan(d, t, idle); t += 75
    scan(d, t, lambda m: 85 if m == 2600 else idle(m)); t += 75
    for _ in range(3): scan(d, t, idle); t += 75
    assert not d.open() and not any(e["highlighted"] for e in d.closed)
    assert pcs_blocks(1850, 1866) == "A/D" and pcs_blocks(1898, 1914) == "C/G"
    print("synthetic cases: ok")

    run = Path(__file__).with_name("runs") / "guided_20261120_1518.json"
    if run.exists():
        rows = {r["mhz"]: r for r in json.loads(run.read_text())["guide"]["results"]["rows"]}
        d = Detector(); t = 0
        for _ in range(4): scan(d, t, lambda m: rows[m]["bb"] + rnd.uniform(-5, 5) if m in rows else idle(m)); t += 75
        for _ in range(2): last = scan(d, t, lambda m: rows[m]["ab"] + rnd.uniform(-5, 5) if m in rows else idle(m)); t += 75
        hl = [s["mhz"] for s in last if s["highlighted"]]
        print("2026-11-20 replay, airplane -> upload, highlighted slices:", hl,
              "| measured rises:", {m: round(rows[m]["ab"] - rows[m]["bb"]) for m in rows if m != REF})
