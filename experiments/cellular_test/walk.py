"""Walk protocol for cellular_test.ino: is a cellular transmitter staying with you?

    .venv/bin/python experiments/cellular_test/walk.py --port /dev/cu.usbmodem2101 sweep
    .venv/bin/python experiments/cellular_test/walk.py --port /dev/cu.usbmodem2101 walk --mhz 1880 --seconds 240

During a walk, press Enter to drop a marker: 1 = leaving the start spot,
2 = back at the start (more are fine). Everything the board sends is saved to
a CSV. At the end, per segment: captures, bursts, data-like share (uplink
load) and the burst level; then a verdict:

  co-moving  level stays within +-4 dB while you were away -> on you / in your bag
  static     level fell >= 6 dB while away and came back -> left in the room
  unclear    too few bursts, or neither pattern

Levels are relative (hardware AGC, gain step is a knob: `g` on the board).
Compare runs made with the same board and settings only.
"""

from __future__ import annotations

import argparse
import csv
import sys
import threading
import time
from pathlib import Path

import numpy as np
import serial

OUT = Path(__file__).resolve().parent / "runs"


def send(ser, cmd, wait=0.3):
    ser.write((cmd + "\n").encode())
    time.sleep(wait)


def lines(ser, seconds):
    t0 = time.time()
    while time.time() - t0 < seconds:
        l = ser.readline().decode(errors="replace").strip()
        if l:
            yield l


def sweep(ser, rounds):
    print(f"{'MHz':>5} {'floor':>6} {'bursts':>6} {'longest':>8} {'bw kHz':>7} {'level':>6}  guess")
    for _ in range(rounds):
        send(ser, "s", 0)
        for l in lines(ser, 14):
            if l.startswith("SDR,"):
                f = l.split(",")
                print(f"{f[1]:>5} {f[3]:>6} {f[4]:>6} {f[5]:>7}us {f[7]:>7} {f[10]:>6}  {f[8]}")
            elif l.startswith("ERR"):
                print(l)


def walk(ser, mhz, seconds, label):
    OUT.mkdir(exist_ok=True)
    path = OUT / f"{time.strftime('%Y%m%d_%H%M')}_{mhz}_{label}.csv"
    markers: list[float] = []
    t0 = time.time()

    def keys():
        for _ in sys.stdin:
            markers.append(time.time() - t0)
            print(f"  marker {len(markers)} at {markers[-1]:.0f} s")

    threading.Thread(target=keys, daemon=True).start()
    send(ser, f"f {mhz}")
    send(ser, f"w {seconds}", 0)
    print(f"walking {seconds} s on {mhz} MHz; press Enter when you leave the spot, again when you are back")
    rows = []
    with path.open("w", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["t_s", "line"])
        for l in lines(ser, seconds + 5):
            t = time.time() - t0
            w.writerow([f"{t:.2f}", l])
            if l.startswith("B,"):
                f = l.split(",")
                rows.append((t, int(f[3]), float(f[4]), float(f[5]), float(f[6]), int(f[7]), float(f[8]), f[9]))
            elif l.startswith("L,"):
                f = l.split(",")
                print(f"  {t:5.0f} s  captures {f[3]:>3}  busy {f[4]:>3}  data-like {f[5]:>3}  load {f[6]:>3}%")
            elif l.startswith("WALK end") or l.startswith("WALK stopped"):
                break
        for i, m in enumerate(markers):
            w.writerow([f"{m:.2f}", f"MARKER,{i + 1}"])
    print(f"saved {path}")
    verdict(rows, markers, seconds)


def verdict(rows, markers, seconds):
    edges = [0.0] + markers + [seconds]
    names = ["start"] + [f"away{i + 1}" if i % 2 == 0 else f"back{i // 2 + 1}" for i in range(len(markers))]
    print(f"\n{'segment':>8} {'s':>5} {'bursts':>6} {'data-like':>9} {'level med':>9} {'level p90':>9}")
    segs = {}
    for name, a, b in zip(names, edges, edges[1:]):
        rs = [r for r in rows if a <= r[0] < b]
        lv = [r[6] for r in rs]
        data = sum(1 for r in rs if r[7] == "cell-data")
        segs[name] = (len(rs), np.median(lv) if lv else None)
        print(f"{name:>8} {b - a:5.0f} {len(rs):>6} {data:>9} "
              f"{(np.median(lv) if lv else float('nan')):9.1f} {(np.percentile(lv, 90) if lv else float('nan')):9.1f}")
    if "away1" not in segs or segs["start"][1] is None or segs["away1"][1] is None:
        print("\nverdict: unclear (need bursts both at the start and while away; add markers)")
        return
    d = segs["away1"][1] - segs["start"][1]
    if abs(d) <= 4 and segs["away1"][0] >= 3:
        print(f"\nverdict: CO-MOVING (level {d:+.1f} dB while away): something transmitting stays within about a metre of you")
    elif d <= -6:
        print(f"\nverdict: static ({d:+.1f} dB while away): the source stayed near the start spot")
    else:
        print(f"\nverdict: unclear ({d:+.1f} dB, {segs['away1'][0]} bursts away)")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("sweep"); s.add_argument("--rounds", type=int, default=2)
    wk = sub.add_parser("walk")
    wk.add_argument("--mhz", type=int, default=1880, help="1860-1900 LTE B2/B25, 2510-2640 n41")
    wk.add_argument("--seconds", type=int, default=240)
    wk.add_argument("--label", default="walk")
    a = ap.parse_args()
    ser = serial.Serial(a.port, 115200, timeout=1)
    time.sleep(1.5)
    ser.reset_input_buffer()
    send(ser, "i")
    for l in lines(ser, 1):
        print(l)
    if a.cmd == "sweep":
        sweep(ser, a.rounds)
    else:
        walk(ser, a.mhz, a.seconds, a.label)


if __name__ == "__main__":
    main()
