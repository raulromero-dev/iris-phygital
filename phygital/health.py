"""Pipeline health for debug mode: is each stage of the system doing its job?"""

from __future__ import annotations

from collections import deque

RATE_WINDOW = 10.0


class Health:
    def __init__(self):
        self.seen: dict[str, deque] = {}  # kind -> recent timestamps
        self.dwell_ch: deque = deque(maxlen=200)  # (ts, ch)
        self.unparsed = 0
        self.last_unparsed = ""
        self.commands: deque = deque(maxlen=20)  # (ts, cmd)

    def record(self, kind: str, ts: float) -> None:
        self.seen.setdefault(kind, deque(maxlen=2000)).append(ts)

    def rate(self, kind: str, now: float) -> float:
        q = self.seen.get(kind, ())
        if not q:
            return 0.0
        span = min(RATE_WINDOW, max(now - q[0], 1.0))  # don't under-report right after start
        return sum(1 for t in q if t >= now - RATE_WINDOW) / span

    def age(self, kind: str, now: float) -> float | None:
        q = self.seen.get(kind)
        return now - q[-1] if q else None

    def checks(self, engine) -> list[dict]:
        now, out = engine.now, []

        def add(name, ok, value, expect, warn=False):
            out.append({"name": name, "status": "ok" if ok else "warn" if warn else "fail",
                        "value": value, "expect": expect})

        h = engine.hello
        add("Sensor node", h is not None, h.fw if h else "no hello", "hello message on boot")

        r = self.rate("wifi", now)
        add("WiFi sniffer", r > 0, f"{r:.1f} msg/s", "> 0 msg/s")

        chans = {c for t, c in self.dwell_ch if t >= now - RATE_WINDOW}
        if engine.locked_ch:
            add("Channel", chans <= {engine.locked_ch} and bool(chans),
                f"locked {engine.locked_ch}, saw {sorted(chans)}", f"only ch {engine.locked_ch}")
        else:
            add("Channel hopping", len(chans) >= 10, f"{len(chans)}/13 channels in 10 s",
                "≥ 10/13", warn=len(chans) > 0)

        r = self.rate("ble", now)
        add("BLE scanner", r > 0, f"{r:.1f} adv/s", "> 0 adv/s")

        fps = self.rate("ir", now)
        ir_ok = h is None or h.ir
        add("Thermal camera", fps >= 2, f"{fps:.1f} fps" + ("" if ir_ok else " (not detected)"),
            "≈ 4 fps", warn=fps > 0)
        if engine.thermal.last is not None:
            amb = engine.thermal.ambient
            add("Thermal sanity", 5 <= amb <= 45, f"room {amb:.1f} °C", "5–45 °C")

        add("Haptic driver", h is None or h.haptic, "found" if h is None or h.haptic else "missing",
            "DRV2605L on I²C", warn=True)
        add("Parser", self.unparsed == 0, f"{self.unparsed} bad lines"
            + (f": {self.last_unparsed[:60]}" if self.unparsed else ""), "0", warn=True)
        return out

    def snapshot(self, engine) -> dict:
        now = engine.now
        return {
            "checks": self.checks(engine),
            "rates": {k: round(self.rate(k, now), 2) for k in self.seen},
            "ages": {k: round(self.age(k, now), 1) for k in self.seen},
            "commands": [{"ago": round(now - t, 1), "cmd": c} for t, c in self.commands],
        }
