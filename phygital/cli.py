"""phygital CLI: serve | report | ports | update-oui | simulate"""

from __future__ import annotations

import argparse
import asyncio
import json
import sys
import urllib.request

from .engine import Engine
from .signatures import DATA_DIR
from .sources import Recorder, ReplaySource, SimSource


def cmd_serve(a):
    import uvicorn

    from .server import create_app

    app = create_app(a.source, a.speed, record=not a.no_record)
    print(f"Phygital dashboard: http://localhost:{a.port}  (source: {a.source})")
    uvicorn.run(app, host=a.host, port=a.port, log_level="warning")


async def _drain(source, engine: Engine, recorder: Recorder | None = None):
    async for obj, ev in source.events():
        if recorder:
            recorder.write(obj, obj["ts"])
        if ev is not None:
            engine.ingest(ev)
        while engine.outbox:
            source.send(engine.outbox.pop(0))


def print_report(engine: Engine) -> None:
    fs = engine.findings()
    print(f"Verdict: {engine.verdict(fs).upper()}   messages: {engine.counts}")
    for f in fs:
        rssi = f"{f.rssi:.0f} dBm" if f.rssi is not None else ""
        print(f"\n[{f.confidence:.0%}] {f.title}  {f.mac} {rssi}")
        for e in f.evidence:
            print(f"    - ({e.source}, {e.weight:.2f}) {e.text}")


def cmd_report(a):
    engine = Engine()
    asyncio.run(_drain(ReplaySource(a.session, speed=0), engine))
    if a.json:
        json.dump(engine.snapshot(thermal=False), sys.stdout, indent=2, default=str)
    else:
        print_report(engine)


def cmd_simulate(a):
    """Run the simulator headless; optionally record and run a motion test."""
    from .simulate import Simulator

    engine = Engine()
    sim = Simulator(engine=engine, seed=a.seed)
    rec = Recorder(a.out_dir) if a.record else None

    async def run():
        await _drain(SimSource(sim, speed=0, duration=a.seconds), engine, rec)
        if a.motion_test:
            engine.start_motion_test()
            await _drain(SimSource(sim, speed=0, duration=a.seconds + 65), engine, rec)

    asyncio.run(run())
    if rec:
        rec.close()
        print(f"recorded {rec.path}")
    print_report(engine)


def cmd_ports(a):
    from serial.tools import list_ports

    for p in list_ports.comports():
        print(f"{p.device:28} {p.description}  {p.hwid}")


def cmd_update_oui(a):
    url = "https://standards-oui.ieee.org/oui/oui.csv"
    DATA_DIR.mkdir(exist_ok=True)
    dest = DATA_DIR / "oui.csv"
    req = urllib.request.Request(url, headers={"User-Agent": "phygital/0.1"})
    with urllib.request.urlopen(req, timeout=60) as r:
        dest.write_bytes(r.read())
    print(f"saved {dest}")


def main(argv=None):
    p = argparse.ArgumentParser(prog="phygital")
    sub = p.add_subparsers(required=True)

    s = sub.add_parser("serve", help="live dashboard")
    s.add_argument("--source", default="sim",
                   help="sim | serial:/dev/cu.usbmodemXXXX | replay:sessions/file.ndjson")
    s.add_argument("--speed", type=float, default=1.0, help="sim/replay speed multiplier")
    s.add_argument("--host", default="127.0.0.1")
    s.add_argument("--port", type=int, default=8765)
    s.add_argument("--no-record", action="store_true")
    s.set_defaults(fn=cmd_serve)

    s = sub.add_parser("report", help="analyze a recorded session")
    s.add_argument("session")
    s.add_argument("--json", action="store_true")
    s.set_defaults(fn=cmd_report)

    s = sub.add_parser("simulate", help="headless simulated sweep")
    s.add_argument("--seconds", type=float, default=120)
    s.add_argument("--seed", type=int, default=7)
    s.add_argument("--motion-test", action="store_true")
    s.add_argument("--record", action="store_true")
    s.add_argument("--out-dir", default="sessions")
    s.set_defaults(fn=cmd_simulate)

    sub.add_parser("ports", help="list serial ports").set_defaults(fn=cmd_ports)
    sub.add_parser("update-oui", help="download IEEE OUI registry").set_defaults(fn=cmd_update_oui)

    a = p.parse_args(argv)
    a.fn(a)


if __name__ == "__main__":
    main()
