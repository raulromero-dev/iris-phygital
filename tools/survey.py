"""On/off survey: learn what an unknown device (e.g. a Tracki) sends.

The board's survey mode lists every Bluetooth advertiser ([ADV]) and Wi-Fi
transmitter ([DEV]) it hears, every 5 s. Record once with the device off and
once with it on, then compare: whatever shows up only while it is on is a
candidate signature.

    # 1. device OFF (or far away), 2 minutes
    .venv/bin/python tools/survey.py record --port /dev/cu.usbmodem1101 --label tracki_off
    # 2. device ON next to the board, 2 minutes; move it now and then (trackers report on motion)
    .venv/bin/python tools/survey.py record --port /dev/cu.usbmodem1101 --label tracki_on
    # 3. compare (several files per side are fine)
    .venv/bin/python tools/survey.py diff --on data/surveys/tracki_on.csv --off data/surveys/tracki_off.csv

Recordings hold other people's device addresses: they stay in data/surveys/,
which is not committed.

Bluetooth addresses often rotate, so Bluetooth devices are compared by
signature (company ID, service UUIDs, name) instead of address. Wi-Fi devices
are compared by address.
"""

from __future__ import annotations

import argparse
import csv
import sys
import time
from collections import defaultdict
from pathlib import Path

SURVEYS = Path(__file__).resolve().parent.parent / "data" / "surveys"
FIELDS = ["t_s", "label", "window", "radio", "key", "mac", "rssi", "detail"]


def ble_signature(payload_hex: str) -> str:
    """Company ID (+ first data byte), 16-bit service UUIDs and name from an advertisement."""
    p = bytes.fromhex(payload_hex)
    parts, i = [], 0
    while i + 1 < len(p):
        n = p[i]
        if n == 0 or i + 1 + n > len(p):
            break
        t, d = p[i + 1], p[i + 2:i + 1 + n]
        if t == 0xFF and len(d) >= 2:
            parts.append(f"co={d[1]:02X}{d[0]:02X}" + (f":{d[2]:02X}" if len(d) > 2 else ""))
        elif t in (0x02, 0x03):
            parts += [f"svc={d[k + 1]:02X}{d[k]:02X}" for k in range(0, len(d) - 1, 2)]
        elif t == 0x16 and len(d) >= 2:
            parts.append(f"svcdata={d[1]:02X}{d[0]:02X}")
        elif t in (0x08, 0x09):
            parts.append("name=" + d.decode("utf-8", "replace"))
        i += n + 1
    return " ".join(parts) or "(empty)"


def parse_line(line: str):
    """(radio, mac, rssi, detail) for [ADV]/[DEV] lines, else None."""
    f = line.split()
    if len(f) >= 6 and f[0] == "[ADV]":   # [ADV] mac rssi dBm n adv payload
        return "ble", f[1], int(f[2]), f[6] if len(f) > 6 else ""
    if len(f) >= 6 and f[0] == "[DEV]":   # [DEV] mac rssi dBm chN n fr vendor
        return "wifi", f[1], int(f[2]), " ".join(f[6:])
    return None


def record(port: str, label: str, seconds: float, out: Path):
    import serial

    out.mkdir(parents=True, exist_ok=True)
    path = out / f"{label}.csv"
    ser = serial.Serial(port, 115200, timeout=0.5)
    time.sleep(1.0)
    ser.write(b"\nSURVEY,1\n")
    windows = {"ble": 0, "wifi": 0}
    t0 = time.time()
    rows = 0
    try:
        with path.open("w", newline="") as fh:
            w = csv.writer(fh)
            w.writerow(FIELDS)
            while time.time() - t0 < seconds:
                line = ser.readline().decode("ascii", "replace").strip()
                if line.startswith("--- WiFi"):
                    windows["wifi"] += 1
                elif line.startswith("--- Bluetooth"):
                    windows["ble"] += 1
                elif line.startswith("SURVEY"):
                    print(line)
                rec = parse_line(line)
                if not rec:
                    continue
                radio, mac, rssi, detail = rec
                key = ble_signature(detail) if radio == "ble" else mac
                w.writerow([f"{time.time() - t0:.1f}", label, windows[radio], radio, key, mac, rssi, detail])
                rows += 1
                print(f"\r{time.time() - t0:5.0f}s  {rows} sightings  "
                      f"{windows['wifi']} wifi / {windows['ble']} ble windows", end="", flush=True)
    finally:
        ser.write(b"\nSURVEY,0\n")
        ser.close()
    print(f"\nsaved {path}")
    if rows == 0:
        print("no [ADV]/[DEV] lines: is the new sketch flashed and the port free?")


def load(paths: list[Path]):
    """Per (radio, key): set of (file, window) seen, best rssi, an example; windows per radio."""
    seen = defaultdict(set)
    best = {}
    windows = defaultdict(set)
    for path in paths:
        with path.open() as fh:
            for r in csv.DictReader(fh):
                k = (r["radio"], r["key"])
                win = (path.name, r["window"])
                seen[k].add(win)
                windows[r["radio"]].add(win)
                rssi = int(r["rssi"])
                if k not in best or rssi > best[k][0]:
                    best[k] = (rssi, r["mac"], r["detail"])
    return seen, best, windows


def diff(on: list[Path], off: list[Path], min_on: float, max_off: float):
    seen_on, best, win_on = load(on)
    seen_off, _, win_off = load(off)
    found = []
    for k, wins in seen_on.items():
        radio = k[0]
        f_on = len(wins) / max(1, len(win_on[radio]))
        f_off = len(seen_off.get(k, ())) / max(1, len(win_off[radio]))
        if f_on >= min_on and f_off <= max_off:
            found.append((radio, f_on, f_off, best[k][0], k[1], best[k][1], best[k][2]))
    found.sort(key=lambda x: (-x[1], -x[3]))
    print(f"on: {len(win_on['wifi'])} wifi / {len(win_on['ble'])} ble windows   "
          f"off: {len(win_off['wifi'])} wifi / {len(win_off['ble'])} ble windows")
    if not found:
        print("nothing seen only while on. Try longer runs, moving the device, or putting it closer.")
        return
    print(f"\n{'radio':5} {'on':>4} {'off':>4} {'rssi':>5}  key / example address / detail")
    for radio, f_on, f_off, rssi, key, mac, detail in found:
        print(f"{radio:5} {f_on:4.0%} {f_off:4.0%} {rssi:5d}  {key}")
        print(f"{'':23}{mac}  {detail[:80]}")
    print("\nStrong candidates: seen in most 'on' windows, never 'off', strong signal.")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("record", help="record a survey from the board")
    r.add_argument("--port", required=True)
    r.add_argument("--label", required=True, help="file name, e.g. tracki_on")
    r.add_argument("--seconds", type=float, default=120)
    r.add_argument("--out", type=Path, default=SURVEYS)
    d = sub.add_parser("diff", help="what is seen only while the device is on")
    d.add_argument("--on", type=Path, nargs="+", required=True)
    d.add_argument("--off", type=Path, nargs="+", required=True)
    d.add_argument("--min-on", type=float, default=0.3, help="share of 'on' windows (default 0.3)")
    d.add_argument("--max-off", type=float, default=0.0, help="share of 'off' windows (default 0)")
    a = ap.parse_args()
    if a.cmd == "record":
        record(a.port, a.label, a.seconds, a.out)
    else:
        diff(a.on, a.off, a.min_on, a.max_off)


if __name__ == "__main__":
    sys.exit(main())
