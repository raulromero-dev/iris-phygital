#!/usr/bin/env python3
"""Fake board for UI stress tests: speaks the board's text protocol on TCP (as tools/bridge.py
does), but with fixed data sets instead of a recording, so the apps can be checked against the
worst realistic values (2026-12-04, break-ui pass).

    python3 tools/fake_board.py worst     # long names at the firmware limits, big counts, odd values
    python3 tools/fake_board.py demo      # the kind of data the screens were designed with
    python3 tools/fake_board.py one       # one device of each count ("1 device")
    python3 tools/fake_board.py empty     # a connected board that hears nothing

Then launch the iPhone app in the simulator with
    xcrun simctl launch booted app.phygital.ios -transport bridge -autoconnect YES -pref_alwaysOn YES
(-pref_alwaysOn shows the device list without waiting for a 90 s sweep.)

Limits come from the firmware: device names are at most 32 characters (Cand.name[33]), the
board's own name at most 24 printable characters without commas (boardName[25]).
"""
import math, socket, sys, threading, time

MODE = sys.argv[1] if len(sys.argv) > 1 else "worst"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8766

# (mac, radio, rssi, weight, name): names are real vendor / tracker labels cut at 32 characters
SETS = {
    "demo": dict(name="Phygital", total=17, devs=[
        ("00:00:00:13:4A:AE", "W", -48, 95, "TK mini spy camera"),
        ("AA:BB:CC:DD:EE:01", "B", -63, 80, "AirTag away"),
        ("3C:A0:70:2D:C3:EE", "W", -61, 70, "Blink by Amazon"),
    ]),
    "worst": dict(name="Aleksandra's Phygital 02", total=1284, devs=[
        ("00:00:00:13:4A:AE", "W", -31, 95, "Hangzhou Hikvision Digital Techn"),   # 32: the limit
        ("C4:3D:75:BC:03:63", "B", -99, 80, "Samsung SmartTag2 (owner unknown"),  # cut mid-word by the board
        ("3C:A0:70:2D:C3:EE", "W", -61, 70, "Shenzhen Bilian Electronic Co.,L"),   # a comma inside the name
        ("62:0D:4F:CC:A7:CA", "B", -72, 55, "Google Find Hub tag ?"),
        ("DE:FD:E9:38:DB:20", "B", -85, 50, "Meta Platforms Technologies, LLC"),
        ("08:FB:EA:44:55:66", "W", -100, 15, ""),                                  # no vendor name at all
    ] + [(f"02:00:00:00:00:{i:02X}", "W", -70 - i % 20, 15, f"Espressif Inc. #{i}") for i in range(34)]),
    "one": dict(name="P", total=1, devs=[("AA:BB:CC:DD:EE:01", "B", -63, 80, "AirTag away")]),
    "empty": dict(name="", total=0, devs=[]),
}
D = SETS[MODE]
clients, lock = [], threading.Lock()


def send(line):
    with lock:
        for c in list(clients):
            try: c.sendall((line + "\r\n").encode())
            except OSError: clients.remove(c)


def frame(t):
    # a room at 21-23 °C with one warm spot and a hot lamp, so the range text is wide
    px = []
    for y in range(24):
        for x in range(32):
            v = 21 + 2 * (x / 31)
            if (x - 20) ** 2 + (y - 9) ** 2 < 5: v = 31.6 + math.sin(t)
            if MODE == "worst" and x < 3 and y < 3: v = 104.2      # a halogen lamp in view
            px.append(f"{v:.1f}")
    return "FRAME," + ",".join(px)


def reader(c):
    buf = b""
    while True:
        try: d = c.recv(1024)
        except OSError: break
        if not d: break
        buf += d
        while b"\n" in buf:
            line, buf = buf.split(b"\n", 1)
            if line.strip().startswith(b"HELLO"):
                send(f"INFO,phygital,0.3,1,517,paired,{D['name']}")
    with lock:
        if c in clients: clients.remove(c)


def accept():
    s = socket.socket(); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    s.bind(("127.0.0.1", PORT)); s.listen()
    while True:
        c, _ = s.accept()
        with lock: clients.append(c)
        threading.Thread(target=reader, args=(c,), daemon=True).start()


threading.Thread(target=accept, daemon=True).start()
print(f"fake board '{MODE}' on 127.0.0.1:{PORT}")
t = 0
while True:
    for mac, r, rssi, w, name in D["devs"]:
        send(f"DEV,{mac},{r},{rssi},{w},{int(t) % 9},{name}")
    top = D["devs"][0] if D["devs"] else None
    send(f"STATUS,1,1,1,1,1,{D['total']},{len(D['devs'])},{'auto' if top else 'none'},{top[0] if top else '-'},{top[4] if top else ''}")
    if top:
        send(f"LOC,{top[0]},{top[2] if top[1] == 'W' else '-'},{top[2] if top[1] == 'B' else '-'},{top[2]},CLOSE")
    send(frame(t))
    if top and top[3] >= 50:
        send(f"DET,1,1,0,20,9,{'87.3' if MODE == 'worst' else '3.1'},2")
    time.sleep(1); t += 1
