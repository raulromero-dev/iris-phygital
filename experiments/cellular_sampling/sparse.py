"""Occasional cellular sampling (experiment, 2026-12-06).

What would the cellular detector see if the main Phygital board only lent its radio for a short
look now and then, instead of a second board scanning all the time? This runs the receiver sketch
(experiments/cellular_test/cellular_test.ino, on any XIAO ESP32-S3) on that schedule: one slice,
DWELL seconds, every PERIOD seconds, rotating through the same 15 slices as dash.py, and feeds the
readings to the same "heavy upload" rule (experiments/cellular_test/activity.py).

Listen only: the receiver never transmits. This is a host-side schedule, not a firmware merge: the
GPL esp-sdr capture code stays in experiments/cellular_test and is never linked into Phygital.ino.

    .venv/bin/python experiments/cellular_sampling/sparse.py --port /dev/cu.usbmodem2101 --period 30 --dwell 2

Logs (local only, runs/ is gitignored): runs/sparse_raw_<start>.log (every serial line, wall clock)
and runs/sparse_activity_<start>.jsonl (one verdict per slice per round, and highlighted uploads).
Holds the serial port: close dash.py / live.py first.
"""
import argparse
import json
import pathlib
import sys
import time

import serial

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "cellular_test"))
import activity  # noqa: E402  (the rule and the band/carrier table, shared with dash.py and the app)

SLICES = activity.PCS + [activity.REF] + activity.N41


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True)
    ap.add_argument("--period", type=float, default=30, help="seconds between looks (default 30)")
    ap.add_argument("--dwell", type=int, default=2, help="seconds per look (default 2; dash.py uses 4)")
    a = ap.parse_args()

    runs = HERE / "runs"; runs.mkdir(exist_ok=True)
    stamp = time.strftime("%Y%m%d_%H%M")
    raw = open(runs / f"sparse_raw_{stamp}.log", "a", buffering=1)
    act = open(runs / f"sparse_activity_{stamp}.jsonl", "a", buffering=1)
    ser = serial.Serial(a.port, 115200, timeout=0.3)

    def now():
        return time.strftime("%Y-%m-%d %H:%M:%S")

    def read_until(tag, timeout):
        """Logs every line; returns the last L line seen before `tag` (or the timeout)."""
        t, got = time.time(), None
        while time.time() - t < timeout:
            line = ser.readline().decode(errors="replace").strip()
            if not line:
                continue
            raw.write(f"{now()} {line}\n")
            if line.startswith("L,"):
                got = line
            if tag in line:
                break
        return got

    def reset():
        # The sketch can be left hung mid-capture when a host program is killed (seen 2026-12-06):
        # reset it at start and after two looks in a row with no reading.
        ser.dtr = False; ser.rts = True; time.sleep(0.2); ser.rts = False; ser.dtr = True
        read_until("ready:", 10)
        raw.write(f"{now()} # board reset\n")

    reset()
    det = activity.Detector()
    misses, rnd = 0, 0
    print(f"sparse sampling: one slice, {a.dwell} s every {a.period:.0f} s; "
          f"a full round of {len(SLICES)} slices = {len(SLICES) * a.period / 60:.1f} min", flush=True)
    while True:
        rnd += 1
        for mhz in SLICES:
            t0 = time.time()
            ser.write(f"f {mhz}\n".encode()); read_until("OK freq", 2)
            ser.write(f"w {a.dwell}\n".encode()); line = read_until("WALK end", a.dwell + 6)
            if line:
                f = line.split(",")
                caps, busy, wide, floor = int(f[3]), int(f[4]), int(f[5]), float(f[7])
                if caps:
                    det.add(time.time(), mhz, caps, busy, wide, floor)
                print(f"{now()} {mhz} caps {caps} busy {busy} cell {wide} floor {floor}", flush=True)
                misses = 0
            else:
                misses += 1
                print(f"{now()} {mhz} no reading ({misses})", flush=True)
                if misses >= 2:
                    reset(); misses = 0
            time.sleep(max(0, a.period - (time.time() - t0)))
        st = det.end_round()
        ups = [e for e in det.closed if e.get("highlighted")]; det.closed.clear()
        act.write(json.dumps({"kind": "round", "at": now(), "round": rnd, "slices": st}) + "\n")
        for e in ups:
            act.write(json.dumps({"kind": "upload", "at": now(), **e, **activity.band(e["mhz"])}) + "\n")
        flagged = [(s["mhz"], s["state"]) for s in st if s["state"] not in ("quiet", "learning", "ref")]
        print(f"{now()} round {rnd} done; flagged: {flagged}; uploads: {[u['mhz'] for u in ups]}", flush=True)


if __name__ == "__main__":
    main()
