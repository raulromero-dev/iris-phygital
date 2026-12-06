"""Serial <-> TCP bridge: the app in the Android emulator talks to the real board.

The emulator has no Bluetooth, so the laptop relays the board's USB serial
lines over TCP. The app's "bridge" transport (debug mode) connects to the
laptop at 10.0.2.2:8766 and gets the same lines it would get over BLE; the
thermal frames arrive as the serial FRAME line. Commands from the app go back
to the board unchanged.

    .venv/bin/python tools/bridge.py --port /dev/cu.usbmodem1101
    .venv/bin/python tools/bridge.py --replay data/thermal_runs/2026-11-03_camera_closeup/frames.csv
    # a real phone on the same Wi-Fi (opens the bridge to everyone on that network):
    .venv/bin/python tools/bridge.py --port /dev/cu.usbmodem1101 --host 0.0.0.0

--replay needs no board: it plays a recording at 2 frames/s and fakes a few
devices (DEV/STATUS/LOC lines) so every screen has something to show.

Fake board lines (2026-12-05), with a board or with --replay: a line typed into
this terminal goes to the app as if the board had sent it. Typing `sos` sends
`SOS,touch` (the board's 911 pill), anything else is sent as typed. With
--replay, `--sos-after 20` sends one SOS,touch 20 s after start (scripted runs).
The app's SOSACK replies are printed here.
Close thermal_host.py first: only one program can hold the serial port.
"""

from __future__ import annotations

import argparse
import csv
import math
import random
import socket
import sys
import threading
import time
from pathlib import Path

clients: list[socket.socket] = []
# Interface the TCP side listens on. Localhost by default (2026-11-22): the bridge
# passes every command to the board unchecked, so on 0.0.0.0 anyone on the same
# Wi-Fi could connect and send radio commands. The Android emulator still works
# (its 10.0.2.2 is this Mac's localhost); a real phone on Wi-Fi needs --host 0.0.0.0.
HOST = "127.0.0.1"
lock = threading.Lock()


def broadcast(line: str):
    data = (line.rstrip("\r\n") + "\n").encode()
    with lock:
        for c in list(clients):
            try:
                c.sendall(data)
            except OSError:
                clients.remove(c)


def serve(port: int, on_command):
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((HOST, port))
    srv.listen(4)
    where = "emulator: 10.0.2.2" if HOST == "127.0.0.1" else "phone on Wi-Fi: this laptop's IP"
    print(f"bridge listening on {HOST}:{port}  ({where}:{port})")

    def client(c):
        with lock:
            clients.append(c)
        f = c.makefile("r")
        try:
            for line in f:
                on_command(line.strip())
        except OSError:
            pass
        with lock:
            if c in clients:
                clients.remove(c)

    while True:
        c, _ = srv.accept()
        threading.Thread(target=client, args=(c,), daemon=True).start()


def typed_lines():
    """Lines typed into this terminal go to the app as if the board sent them (2026-12-05), so a
    screen can be tried without the board's hardware: `sos` = the board's 911 pill (SOS,touch)."""
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        if line.lower() == "sos":
            line = "SOS,touch"
        broadcast(line)
        print(f"-> app: {line}", flush=True)


def run_serial(port: str, tcp_port: int):
    import serial
    ser = serial.Serial(port, 115200, timeout=0.5)
    time.sleep(1)
    threading.Thread(target=typed_lines, daemon=True).start()

    def on_command(line):
        if line:
            if line.startswith("SOSACK,"):              # the board ignores it until it has a use for it
                print(f"\napp: {line}", flush=True)
            ser.write((line + "\n").encode())

    threading.Thread(target=serve, args=(tcp_port, on_command), daemon=True).start()
    n = 0
    while True:
        line = ser.readline().decode(errors="replace").strip()
        if not line:
            continue
        broadcast(line)
        n += 1
        if n % 50 == 0:
            print(f"\r{n} lines, {len(clients)} app(s)", end="", flush=True)


# ---------------------------------------------------------------- replay / fake board
class Sim:
    """Three devices with drifting signal strength. TARGET and SOUND commands work."""

    def __init__(self):
        self.devs = [
            ["00:00:00:13:4A:AE", "W", -48, 95, "TK mini spy camera (iWFCam app)"],
            ["5C:8A:AE:11:22:33", "B", -62, 85, "AirTag away"],
            ["08:FB:EA:44:55:66", "W", -71, 15, "AMPAK Technology Inc."],
            ["74:AB:93:12:34:56", "W", -58, 70, "Blink by Amazon"],   # for the "What is this?" card
            ["E4:22:33:44:55:66", "B", -66, 60, "Tile ?"],
        ]
        self.mode, self.mac, self.sound, self.page, self.t0 = "auto", self.devs[0][0], 1, 0, time.time()
        self.k = 0

    def command(self, line):
        if line.startswith("TARGET,"):
            v = line[7:]
            if v == "AUTO":
                self.mode, self.mac = "auto", self.devs[0][0]
            elif v == "NONE":
                self.mode, self.mac = "none", "-"
            else:
                self.mode, self.mac = "fixed", v
        elif line.startswith("SOUND,"):
            self.sound = int(line[6] == "1")
        elif line.startswith("PAGE,"):
            self.page = int(line[5:])
        elif line.startswith("DISCREET,"):                # discreet mode (2026-11-24): the app's Hide / unlock
            print(f"DISCREET -> {'on (power bank)' if line[9:10] == '1' else 'off'}", flush=True)
        elif line.startswith("SOSACK,"):                # the app's answer to SOS (docs/PROTOCOL.md)
            print(f"app: {line}", flush=True)
        elif line.startswith("HELLO"):
            broadcast("INFO,phygital,sim,1,517")
        elif line.startswith("DET,"):
            print(f"{self.k} {line}", flush=True)       # frame index the app most likely answered

    def name(self):
        return next((d[4] for d in self.devs if d[0] == self.mac), "")

    def tick(self, k):
        self.k = k
        t = time.time() - self.t0
        for d in self.devs:
            d[2] = int(round(d[2] + random.uniform(-2, 2)))
            d[2] = max(-90, min(-30, d[2]))
        if k % 10 == 0:                                   # every 5 s at 2 fps
            for d in self.devs:
                broadcast(f"DEV,{d[0]},{d[1]},{d[2]},{d[3]},{random.randint(0, 9)},{d[4]}")
            # follow check (docs/FUSION.md §5b): trackers not with their owner, and nearby APs
            for d in self.devs:
                if d[1] == "B":
                    kind = "away" if d[4].endswith("away") else "tag"
                    broadcast(f"SEEN,{d[0]},B,{kind},{d[2]},{d[4]}")
            # PLACE moves through three made-up places, 45 s each (2026-11-30), so a phone on the
            # bench (poor GPS indoors) sees separate stops and the Demo preset (stop = 20 s) can
            # reach its 3 stops without a walk. Real APs from the board never look like this.
            spot = int(t / 45) % 3
            broadcast("PLACE," + ",".join(f"F4:00:00:00:0{spot}:0{i}" for i in range(1, 4)))
            # FEAT (upload traffic per Wi-Fi device, before STATUS like the board): the spy camera
            # streams (~60 kB/s), the Blink uploads a clip 10 s on / 10 s off, the AMPAK chip idles.
            # The app's "Sending now" line reads these (DeviceGuide.kt / DeviceGuide.swift).
            clip = int(t / 10) % 2 == 0                      # wall clock: the replay loop resets k
            rates = {"00:00:00:13:4A:AE": 60000, "74:AB:93:12:34:56": 45000 if clip else 600, "08:FB:EA:44:55:66": 150}
            for d in self.devs:
                if d[0] in rates:
                    b = int(rates[d[0]] * random.uniform(0.7, 1.3))   # per second of listening, 8 dwells x 0.12 s
                    broadcast(f"FEAT,{d[0]},6,{d[2]},{max(1, b // 900)},{int(b * 0.96)},0,{b // 1400},8,5000,{b // 1400},0")
        if k % 2 == 0:
            broadcast(f"STATUS,{self.page},{self.sound},1,1,1,17,{len(self.devs)},{self.mode},{self.mac},{self.name()}")
        if self.mac != "-":
            d = next((d for d in self.devs if d[0] == self.mac), None)
            if d:
                swing = int(12 * math.sin(t / 6))          # walk towards and away
                r = max(-90, min(-30, d[2] + swing))
                w = r if d[1] == "W" else "-"
                b = r if d[1] == "B" else "-"
                label = "VERY CLOSE" if r > -40 else "CLOSE" if r > -55 else "NEAR" if r > -70 else "FAR"
                broadcast(f"LOC,{self.mac},{w},{b},{r},{label}")


def run_replay(path: Path, tcp_port: int, sos_after: float | None = None):
    frames = []
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            px = [row[f"p{i}"] for i in range(768)]
            if "" not in px:
                frames.append(",".join(f"{float(p):.1f}" for p in px))
    print(f"{len(frames)} frames from {path.name}, looping")
    sim = Sim()
    threading.Thread(target=serve, args=(tcp_port, sim.command), daemon=True).start()
    threading.Thread(target=typed_lines, daemon=True).start()
    t0 = time.time()
    k = 0
    while True:
        if sos_after is not None and time.time() - t0 >= sos_after:
            broadcast("SOS,touch")                         # the board's 911 pill, once
            print("-> app: SOS,touch", flush=True)
            sos_after = None
        broadcast("FRAME," + frames[k % len(frames)])
        sim.tick(k % len(frames))
        k += 1
        time.sleep(0.5)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--port", help="board's serial port")
    g.add_argument("--replay", type=Path, help="frames.csv recording, no board needed")
    ap.add_argument("--tcp", type=int, default=8766)
    ap.add_argument("--sos-after", type=float, metavar="S",
                    help="with --replay: send one SOS,touch (the board's 911 pill) S seconds after start")
    ap.add_argument("--host", default="127.0.0.1",
                    help="interface to listen on (default localhost; 0.0.0.0 lets a phone on the same Wi-Fi connect, and anyone else there)")
    a = ap.parse_args()
    global HOST
    HOST = a.host
    try:
        if a.port:
            run_serial(a.port, a.tcp)
        else:
            run_replay(a.replay, a.tcp, a.sos_after)
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    sys.exit(main())
