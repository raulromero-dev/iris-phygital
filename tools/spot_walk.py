"""Spot walk: the two room-map measurements from docs/MAP.md ("Before building").

1. Spot-to-spot spread: hide the camera, then stand at 5-6 spots spread
   around the room. At each, hold the board out in front and turn slowly once
   (8 s). The strongest reading of the turn is the spot's value. If the
   strongest and weakest spots differ by less than ~6 dB, a map can't tell one
   side of the room from the other.
2. Body shadow: at one spot, hold the board against your chest and turn a
   full circle (16 s). Strongest minus weakest = how much the body blocks.
   Optionally a still test (hold still 8 s) gives the noise at one spot.

    .venv/bin/python tools/spot_walk.py --port /dev/cu.usbmodem1101 --label studio
    .venv/bin/python tools/spot_walk.py --port socket://localhost:8766   # tools/bridge.py --replay (fake board)

Listen-only: the script sends HELLO and TARGET (the locator's existing
commands), nothing else, and puts the target back to AUTO at the end.
Fine readings come from LOC (the locator target, ~4/s); coarse ones from the
DEV batch (every 5 s, Wi-Fi = last frame heard), recorded too so we can see
whether the coarse values would have pointed the same way.

Raw samples go to data/surveys/spotwalk_<label>_<time>.csv. They contain other
people's device addresses, so they stay local (data/surveys/ is not committed).
"""

from __future__ import annotations

import argparse
import csv
import statistics
import sys
import threading
import time
from pathlib import Path

import serial

SURVEYS = Path(__file__).resolve().parent.parent / "data" / "surveys"
# Thresholds from docs/MAP.md (approved 2026-11-15 as starting values, uncalibrated)
SAME_DB = 6           # spot-to-spot spread below this: the map can't tell sides apart
BODY_KEEP_TURN_DB = 5  # body shadow at or above this: keep "turn once" in the instructions


class Board:
    """Reads lines in the background and keeps them with their arrival time."""

    def __init__(self, port: str):
        # serial_for_url also takes socket://host:port, so the fake board in
        # tools/bridge.py --replay works for a dry run without hardware
        self.ser = serial.serial_for_url(port, 115200, timeout=0.3)
        self.lines: list[tuple[float, str]] = []
        self.lock = threading.Lock()
        self.alive = True
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        while self.alive:
            try:
                raw = self.ser.readline()
            except (serial.SerialException, OSError):
                break
            if raw:
                line = raw.decode("ascii", "replace").strip()
                # FRAME lines (thermal, ~4 kB each) are dropped: not needed here
                if line and not line.startswith("FRAME,"):
                    with self.lock:
                        self.lines.append((time.time(), line))

    def send(self, cmd: str):
        self.ser.write(f"\n{cmd}\n".encode())

    def since(self, t0: float, t1: float | None = None) -> list[tuple[float, str]]:
        with self.lock:
            return [(t, l) for t, l in self.lines if t >= t0 and (t1 is None or t <= t1)]

    def close(self):
        self.alive = False
        self.ser.close()


def candidates(board: Board, wait_s: float = 6.0) -> dict[str, tuple[str, int, int, str]]:
    """Newest DEV line per address: mac -> (radio, rssi, weight, name). DEV comes every 5 s."""
    t0 = time.time()
    print(f"Listening {wait_s:.0f} s for the board's candidate list…")
    time.sleep(wait_s)
    out = {}
    for _, l in board.since(t0 - 10):
        f = l.split(",")
        if f[0] == "DEV" and len(f) >= 7:
            out[f[1]] = (f[2], int(f[3]), int(f[4]), ",".join(f[6:]))
    return out


def loc_values(rows, mac):
    """Fused RSSI from LOC lines for this target (LOST/'-' skipped), and how many were LOST."""
    vals, lost = [], 0
    for _, l in rows:
        f = l.split(",")
        if f[0] == "LOC" and len(f) >= 6 and f[1].upper() == mac.upper():
            if f[4] == "-":
                lost += 1
            else:
                vals.append(int(f[4]))
    return vals, lost


def dev_values(rows):
    """Coarse readings: every DEV value in the window, per address."""
    out: dict[str, list[int]] = {}
    for _, l in rows:
        f = l.split(",")
        if f[0] == "DEV" and len(f) >= 7:
            out.setdefault(f[1], []).append(int(f[3]))
    return out


def record(board: Board, seconds: float, what: str, turn: bool = True) -> tuple[float, float]:
    """Record one window. For turns, beep and say which quarter to face.

    Pacing added after the first studio run (2026-11-16): turns were uneven,
    and one spot's readings were still rising when time ran out (the turn
    ended facing the camera). With LOC smoothed over about 1 s, a peak in the
    last second reads low. So the turn is split into 4 even quarters, each
    started by a terminal bell, so you can listen instead of watching.
    """
    input(f"  Ready? {what}. Press Enter to start ({seconds:.0f} s).")
    t0 = time.time()
    quarter = seconds / 4
    k = 0
    while (left := seconds - (time.time() - t0)) > 0:
        if turn and k < 4 and time.time() - t0 >= k * quarter:
            k += 1
            print("\a", end="")                   # terminal bell = start the next quarter turn
        cue = f"  ↻ quarter {k}/4" if turn else ""
        print(f"\r  recording… {left:4.1f} s{cue}   ", end="", flush=True)
        time.sleep(0.1)
    print("\r  done.                              ")
    return t0, time.time()


def profile(rows, mac, t0):
    """Mean fused RSSI for each second of a window: shows the shape of the turn."""
    secs: dict[int, list[int]] = {}
    for t, l in rows:
        f = l.split(",")
        if f[0] == "LOC" and len(f) >= 6 and f[1].upper() == mac.upper() and f[4] != "-":
            secs.setdefault(int(t - t0), []).append(int(f[4]))
    return [round(statistics.mean(secs[s])) for s in sorted(secs)]


def shape_note(prof, noise_db):
    """Flag turns whose readings may under-read the spot."""
    if len(prof) < 3:
        return "too few readings"
    notes = []
    if prof.index(max(prof)) == len(prof) - 1:
        notes.append("peak in the last second: the turn may have stopped facing the source (reads low)")
    if noise_db is not None and max(prof) - min(prof) <= noise_db + 1:
        notes.append("little change while turning: far away, or only part of a turn")
    return "; ".join(notes) or "ok"


def describe(vals, lost):
    if not vals:
        return f"no readings ({lost} LOST)"
    return (f"max {max(vals)}  median {statistics.median(vals):.0f}  min {min(vals)}  "
            f"n {len(vals)}" + (f"  LOST {lost}" if lost else ""))


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True, help="serial port, or socket://localhost:8766 for the fake board")
    ap.add_argument("--target", help="address to follow (default: pick from the list)")
    ap.add_argument("--label", default="room", help="name for the recording file")
    ap.add_argument("--spot-s", type=float, default=8, help="seconds per spot (one slow turn)")
    ap.add_argument("--body-s", type=float, default=16, help="seconds for the chest turn")
    a = ap.parse_args()

    board = Board(a.port)
    board.send("HELLO")
    cands = candidates(board)
    mac = a.target
    if not mac:
        if not cands:
            sys.exit("No DEV lines heard. Is the board running Phygital.ino, and is the port free?")
        ranked = sorted(cands.items(), key=lambda kv: (-kv[1][2], -kv[1][1]))
        for i, (m, (radio, rssi, weight, name)) in enumerate(ranked, 1):
            print(f"  {i}. {'wifi' if radio == 'W' else 'bt  '}  {rssi:4d} dBm  weight {weight:3d}  {name}  [{m}]")
        pick = input("Which one is the device you hid? Number: ").strip()
        mac = ranked[int(pick) - 1][0]
    board.send(f"TARGET,{mac}")
    print(f"Following {mac} ({cands.get(mac, ('?', 0, 0, ''))[3]}). Checking LOC…")
    time.sleep(2)
    vals, _ = loc_values(board.since(time.time() - 2), mac)
    print(f"  {len(vals)} LOC readings in 2 s" + ("" if vals else ". None yet: it may be quiet; carry on and watch for LOST."))

    spots, tests = [], {}
    print("\nCommands: Enter = next spot · b = body test (chest turn) · s = still test · q = finish")
    print("Turns: start facing the same wall every time (e.g. the door), turn clockwise,")
    print("a quarter turn at each beep, and end facing that wall again. Same board height each time.")
    try:
        while True:
            cmd = input(f"\n[{len(spots)} spots] spot name, or b / s / q: ").strip()
            if cmd.lower() == "q":
                break
            if cmd.lower() == "b":
                w = record(board, a.body_s, "Board against your chest, full circle, a quarter at each beep")
                tests["body"] = w
            elif cmd.lower() == "s":
                w = record(board, a.spot_s, "Hold the board out in front and keep still", turn=False)
                tests["still"] = w
            else:
                name = cmd or f"spot {len(spots) + 1}"
                w = record(board, a.spot_s, f"At '{name}': board out in front, a quarter turn at each beep")
                spots.append((name, w))
            v, lost = loc_values(board.since(*w), mac)
            print("  " + describe(v, lost))
            print("  per second: " + " ".join(str(p) for p in profile(board.since(*w), mac, w[0])))
    except (KeyboardInterrupt, EOFError):
        print()
    finally:
        board.send("TARGET,AUTO")    # leave the locator as we found it (default mode)
        time.sleep(0.3)

    # ------------------------------------------------------------ summary
    print("\n=== Spot walk summary ===")
    print(f"target {mac}")
    rows = []
    # noise floor from the still test (1-s means), used to judge each turn's shape
    noise = None
    if "still" in tests:
        sp = profile(board.since(*tests["still"]), mac, tests["still"][0])
        noise = max(sp) - min(sp) if sp else None
    for name, (t0, t1) in spots:
        v, lost = loc_values(board.since(t0, t1), mac)
        coarse = dev_values(board.since(t0, t1)).get(mac, [])
        rows.append((name, v, lost, coarse))
        prof = profile(board.since(t0, t1), mac, t0)
        print(f"  {name:<18} fine: {describe(v, lost):<44} coarse DEV: {coarse or '—'}")
        print(f"  {'':<18} per second: {' '.join(str(p) for p in prof)}   turn: {shape_note(prof, noise)}")
    heard = [(n, max(v)) for n, v, _, _ in rows if v]
    if len(heard) >= 2:
        best, worst = max(heard, key=lambda x: x[1]), min(heard, key=lambda x: x[1])
        spread = best[1] - worst[1]
        print(f"\n1. Spot-to-spot spread (max of each turn): {spread} dB, strongest at '{best[0]}', weakest at '{worst[0]}'")
        print("   " + ("enough for a map to tell sides apart" if spread >= SAME_DB
                      else f"under {SAME_DB} dB: a map couldn't tell sides apart in this room"))
        cbest = [(n, max(c)) for n, _, _, c in rows if c]
        if len(cbest) >= 2:
            cb = max(cbest, key=lambda x: x[1])
            print(f"   coarse DEV values alone: strongest at '{cb[0]}'"
                  + (" (same spot)" if cb[0] == best[0] else " (a DIFFERENT spot from the fine readings)"))
    else:
        print("\n1. Spot-to-spot spread: need at least 2 spots with readings")
    if "body" in tests:
        v, lost = loc_values(board.since(*tests["body"]), mac)
        if v:
            shadow = max(v) - min(v)
            print(f"2. Body shadow (chest turn, max − min): {shadow} dB  [{describe(v, lost)}]")
            print("   " + ("keep 'turn once at each spot' in the instructions" if shadow >= BODY_KEEP_TURN_DB
                          else "small: the turn could be dropped"))
    else:
        print("2. Body shadow: not measured (press b next time)")
    if "still" in tests:
        v, lost = loc_values(board.since(*tests["still"]), mac)
        if v:
            print(f"   Noise holding still: {max(v) - min(v)} dB (max − min)  [{describe(v, lost)}]")

    SURVEYS.mkdir(parents=True, exist_ok=True)
    path = SURVEYS / f"spotwalk_{a.label}_{time.strftime('%Y%m%d_%H%M%S')}.csv"
    windows = [(n, w) for n, w in spots] + [(f"[{k}]", w) for k, w in tests.items()]
    with open(path, "w", newline="") as f:
        out = csv.writer(f)
        out.writerow(["window", "t_s", "line"])
        for name, (t0, t1) in windows:
            for t, l in board.since(t0, t1):
                if l.startswith(("LOC,", "DEV,")):
                    out.writerow([name, f"{t - t0:.2f}", l])
    print(f"\nRaw LOC/DEV lines saved to {path} (local only)")
    board.close()


if __name__ == "__main__":
    main()
