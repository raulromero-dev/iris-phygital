"""Synthetic Airbnb sweep for developing without hardware.

Scene: a guest network with a router and the user's phone, a WiFi spy camera
streaming over the router (reacts to the user's motion), a smart plug, a
cellular GPS tracker that does periodic WiFi scans, a separated AirTag, iPhones
nearby, and Meta glasses walking past at t=40..100 s. The thermal view has a
person, the camera module and a phone charger.

Simulated MACs use OUI prefixes registered only in the simulator's OuiDb
entries, so nothing here claims to be a real vendor's assignment.
"""

from __future__ import annotations

import math
import random

import numpy as np

from .protocol import encode_thermal

SIM_VENDORS = {
    "02:00:00": "(randomized)",
    "a0:a0:01": "Sim Router Co",
    "b0:b0:01": "Beken Corporation (simulated)",
    "c0:c0:01": "Espressif Inc. (simulated)",
    "d0:d0:01": "Sim Cellular Module Co",
}

ROUTER = "a0:a0:01:11:22:33"
PHONE = "12:00:00:aa:bb:cc"  # locally administered = randomized
CAMERA = "b0:b0:01:44:55:66"
PLUG = "c0:c0:01:77:88:99"
TRACKER = "d0:d0:01:01:02:03"
AIRTAG = "e1:aa:bb:cc:dd:01"
GLASSES = "f2:11:22:33:44:55"
WIFI_CH = 6

# Room layout in metres (6 x 5 m) and each device's RSSI at 1 m.
POS = {ROUTER: (5.5, 0.5), PHONE: None, CAMERA: (4.5, 4.2), PLUG: (0.5, 4.5),
       TRACKER: (1.0, 0.8), AIRTAG: (2.8, 3.0), GLASSES: (3.0, 2.0)}
RSSI_1M = {ROUTER: -35, PHONE: -40, CAMERA: -40, PLUG: -45, TRACKER: -50, AIRTAG: -60,
           GLASSES: -58}


class Simulator:
    def __init__(self, seed: int = 7, engine=None, t0: float = 1_800_000_000.0):
        self.rng = random.Random(seed)
        self.np = np.random.default_rng(seed)
        self.engine = engine  # read only to know if a motion test says "move"
        self.t0, self.t, self.dt = t0, 0.0, 0.25
        self.ch, self.hopping = 1, True
        self.next_probe = 20.0
        self.probes_left = 0
        if engine is not None:
            for prefix, v in SIM_VENDORS.items():
                engine.oui.add(prefix, v)
        self.emitted_hello = False
        self.user = [0.5, 0.5]  # the person sweeping, holding the node
        self.heading = 0.6

    # ---------------------------------------------------------------- control
    def command(self, cmd: str) -> None:
        if cmd == "hop":
            self.hopping = True
        elif cmd.startswith("lock "):
            self.hopping, self.ch = False, int(cmd.split()[1])

    def user_moving(self, ts: float) -> bool:
        if self.engine is not None:
            mt = self.engine.wifi.active_motion_test(ts)
            if mt is not None:
                return mt.phase_at(ts) == "move"
        return math.sin(self.t / 7) > 0.6  # occasional walking about otherwise

    def rssi(self, base: float) -> int:
        return int(base + self.rng.gauss(0, 2.5))

    def rssi_at(self, mac: str) -> int:
        """Log-distance path loss from the user's position, n = 2.5."""
        pos = POS.get(mac)
        if pos is None:  # the user's own phone is in their hand
            return self.rssi(RSSI_1M[mac] + 10)
        d = max(0.2, math.dist(self.user, pos))
        return self.rssi(RSSI_1M[mac] - 25 * math.log10(d))

    def walk(self) -> None:
        """Wander the room; in find mode, head toward the target with a wobble so
        the user sometimes walks the wrong way (hot/cold flips)."""
        target = None
        if self.engine is not None and self.engine.finder.target:
            target = POS.get(self.engine.finder.target.mac)
        if target and math.dist(self.user, target) > 0.3:
            want = math.atan2(target[1] - self.user[1], target[0] - self.user[0])
            self.heading = want + self.rng.gauss(0, 0.9)
        else:
            self.heading += self.rng.gauss(0, 0.4)
        speed = 0.5 * self.dt
        x = self.user[0] + speed * math.cos(self.heading)
        y = self.user[1] + speed * math.sin(self.heading)
        if not (0.2 <= x <= 5.8 and 0.2 <= y <= 4.8):
            self.heading += math.pi / 2
            return
        self.user = [x, y]

    # ---------------------------------------------------------------- step
    def step(self) -> list[dict]:
        ts, out = self.t0 + self.t, []
        ms = int(self.t * 1000)
        dur = int(self.dt * 1000)
        if not self.emitted_hello:
            out.append({"t": "hello", "ms": 0, "fw": "phygital-sim", "ir": True, "haptic": True})
            self.emitted_hello = True

        self.walk()
        moving = self.user_moving(ts)

        if self.ch == WIFI_CH:
            out.append({"t": "ap", "ms": ms, "ch": WIFI_CH, "bssid": ROUTER, "ssid": "Casa_Guest",
                        "rssi": self.rssi_at(ROUTER)})
            cam_kbps = (55 if moving else 22) * self.rng.uniform(0.8, 1.2)
            if self.rng.random() < 0.95:
                b = int(cam_kbps * 1000 * self.dt)
                out.append(self._tx(ms, dur, CAMERA, ROUTER, b, b // 1100 + 1))
            if self.rng.random() < 0.35:  # phone: bursty browsing
                b = int(self.rng.expovariate(1 / 6000))
                out.append(self._tx(ms, dur, PHONE, ROUTER, b, b // 500 + 1))
            if self.rng.random() < 0.35:  # router downlink to phone
                b = int(self.rng.expovariate(1 / 30000))
                out.append(self._tx(ms, dur, ROUTER, PHONE, b, b // 1400 + 1))
            if self.rng.random() < 0.05:  # smart plug heartbeat
                out.append(self._tx(ms, dur, PLUG, ROUTER, 180, 2))

        # Cellular GPS tracker: WiFi scan burst every ~60 s (WiFi-assisted fix).
        if self.t >= self.next_probe:
            self.probes_left, self.next_probe = 3, self.t + 60 + self.rng.gauss(0, 1)
        if self.probes_left:
            self.probes_left -= 1
            out.append({"t": "probe", "ms": ms, "ch": self.ch, "mac": TRACKER, "ssid": "",
                        "rssi": self.rssi_at(TRACKER)})

        out.extend(self._ble(ms))
        out.append({**encode_thermal(self._thermal(moving)), "ms": ms})
        out.append({"t": "dwell", "ms": ms, "ch": self.ch, "dur": dur})

        for o in out:
            o["ts"] = round(ts, 3)
        self.t += self.dt
        if self.hopping:
            self.ch = self.ch % 13 + 1
        return out

    def _tx(self, ms, dur, mac, peer, b, frames) -> dict:
        return {"t": "tx", "ms": ms, "ch": WIFI_CH, "dur": dur, "mac": mac, "peer": peer,
                "bytes": b, "frames": frames, "rssi": self.rssi_at(mac)}

    def _ble(self, ms) -> list[dict]:
        out = []

        def adv(p, mac, rssi, mfg="", name="", svc=(), sd=None, atype=1):
            if self.rng.random() < self.dt / p:
                out.append({"t": "ble", "ms": ms, "mac": mac, "atype": atype,
                            "rssi": self.rssi_at(mac) if mac in POS else self.rssi(rssi),
                            "name": name, "mfg": mfg,
                            "svc": list(svc), "sd": sd or {}, "conn": False})

        # Separated AirTag: Apple 0x004C, type 0x12 len 0x19, status 0x10, key...
        adv(2.0, AIRTAG, -66, "4c00" + "1219" + "10" + "ab" * 22 + "0100")
        for i in range(3):  # iPhones nearby: Apple "nearby info" 0x10, not trackers
            adv(1.0, f"5a:00:00:00:00:0{i}", -75 + 4 * i, "4c00" + "1005" + "0b1c" + "aa" * 3)
        if 40 <= self.t <= 100:  # someone wearing Meta glasses walks past
            adv(1.0, GLASSES, -60, "ab01" + "0102030405")
        adv(3.0, "c3:00:00:00:00:99", -85, "", name="LE_WH-1000XM4")
        return out

    def _thermal(self, moving: bool) -> np.ndarray:
        t = 22.0 + self.np.normal(0, 0.15, (24, 32))
        # person: large warm blob drifting across the view
        px = int(4 + (self.t * 0.8) % 24) if moving else 10
        t[8:24, px:px + 7] += 9.0
        # camera module: ~2 px, +7 C, fixed position
        t[6, 26] += 7.0
        t[6, 27] += 5.5
        # phone charger: 3x2 px, +9 C
        t[19:21, 28:31] += 9.0
        return t
