"""Event sources: live serial node, recorded session replay, or simulator."""

from __future__ import annotations

import asyncio
import json
import threading
import time
from pathlib import Path
from typing import AsyncIterator

from .protocol import Event, parse, parse_line

Item = tuple[dict, Event | None]


class Source:
    name = "source"

    async def events(self) -> AsyncIterator[Item]:
        raise NotImplementedError
        yield

    def send(self, cmd: str) -> None:
        """Command to the sensor node (lock <ch> | hop | haptic <n> | thermal on/off)."""


class SerialSource(Source):
    def __init__(self, port: str, baud: int = 921600):
        import serial  # pyserial

        self.name = f"serial:{port}"
        self.ser = serial.Serial(port, baud, timeout=0.5)
        self._lock = threading.Lock()

    async def events(self) -> AsyncIterator[Item]:
        loop = asyncio.get_running_loop()
        q: asyncio.Queue = asyncio.Queue(maxsize=10000)

        def reader():
            while True:
                raw = self.ser.readline()
                if raw:
                    loop.call_soon_threadsafe(q.put_nowait, (time.time(), raw))

        threading.Thread(target=reader, daemon=True).start()
        while True:
            ts, raw = await q.get()
            item = parse_line(raw.decode("utf-8", "replace"), ts)
            if item:
                yield item

    def send(self, cmd: str) -> None:
        with self._lock:
            self.ser.write((cmd + "\n").encode())


class ReplaySource(Source):
    """Replays a recorded .ndjson session. speed=0 runs as fast as possible."""

    def __init__(self, path: str | Path, speed: float = 1.0):
        self.path, self.speed = Path(path), speed
        self.name = f"replay:{self.path.name}"

    async def events(self) -> AsyncIterator[Item]:
        t0 = wall0 = None
        with open(self.path) as f:
            for line in f:
                item = parse_line(line, 0.0)
                if not item:
                    continue
                ts = item[0].get("ts", 0.0)
                if self.speed > 0:
                    if t0 is None:
                        t0, wall0 = ts, time.monotonic()
                    delay = (ts - t0) / self.speed - (time.monotonic() - wall0)
                    if delay > 0:
                        await asyncio.sleep(delay)
                else:
                    await asyncio.sleep(0)
                yield item


class SimSource(Source):
    """Synthetic sweep (see simulate.py). speed=0 runs as fast as possible."""

    def __init__(self, sim, speed: float = 1.0, duration: float | None = None):
        self.sim, self.speed, self.duration = sim, speed, duration
        self.name = "simulator"

    async def events(self) -> AsyncIterator[Item]:
        while self.duration is None or self.sim.t < self.duration:
            for obj in self.sim.step():
                yield obj, parse(obj, obj["ts"])
            await asyncio.sleep(self.sim.dt / self.speed if self.speed > 0 else 0)

    def send(self, cmd: str) -> None:
        self.sim.command(cmd)


class Recorder:
    """Writes every raw message (with host ts) to sessions/<stamp>.ndjson."""

    def __init__(self, directory: str | Path = "sessions"):
        d = Path(directory)
        d.mkdir(parents=True, exist_ok=True)
        self.path = d / time.strftime("%Y%m%d-%H%M%S.ndjson")
        self.f = open(self.path, "a", buffering=1)

    def write(self, obj: dict, ts: float) -> None:
        self.f.write(json.dumps({**obj, "ts": round(ts, 3)}, separators=(",", ":")) + "\n")

    def close(self) -> None:
        self.f.close()


def open_source(spec: str, speed: float = 1.0, engine=None) -> Source:
    """sim | serial:/dev/cu.usbmodem1101 | replay:sessions/x.ndjson"""
    if spec == "sim":
        from .simulate import Simulator

        return SimSource(Simulator(engine=engine), speed)
    kind, _, arg = spec.partition(":")
    if kind == "serial":
        return SerialSource(arg)
    if kind == "replay":
        return ReplaySource(arg, speed)
    raise ValueError(f"unknown source {spec!r}")
