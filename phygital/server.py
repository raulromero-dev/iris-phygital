"""Live sweep dashboard: FastAPI + WebSocket, serves phygital/web/index.html."""

from __future__ import annotations

import asyncio
import contextlib
from pathlib import Path

from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from .engine import Engine
from .footprints import catalog
from .signatures import LearnedSignature, load_learned, save_learned
from .sources import Recorder, open_source

WEB = Path(__file__).parent / "web"


class MotionReq(BaseModel):
    target: str | None = None
    still_s: float = 10
    move_s: float = 10
    cycles: int = 3


class TrackReq(BaseModel):
    key: str


class LearnReq(BaseModel):
    key: str  # "wifi:<mac>" | "ble:<mac>"
    label: str
    category: str  # camera | gps_tracker | ble_tracker | smart_glasses
    include_oui: bool = False


def create_app(source_spec: str = "sim", speed: float = 1.0, record: bool = True) -> FastAPI:
    engine = Engine()
    source = open_source(source_spec, speed, engine)
    recorder = Recorder() if record and not source_spec.startswith("replay") else None

    async def pump():
        async for obj, ev in source.events():
            if recorder:
                recorder.write(obj, ev.ts if ev else obj.get("ts", 0))
            if ev is not None:
                engine.ingest(ev)
            else:
                engine.note_unparsed(obj)
            while engine.outbox:
                source.send(engine.pop_command())

    @contextlib.asynccontextmanager
    async def lifespan(app):
        task = asyncio.create_task(pump())
        yield
        task.cancel()
        if recorder:
            recorder.close()

    app = FastAPI(title="Phygital", lifespan=lifespan)
    app.mount("/static", StaticFiles(directory=WEB), name="static")

    @app.get("/")
    def index():
        return FileResponse(WEB / "index.html")

    @app.get("/devices")
    def devices():
        return FileResponse(WEB / "devices.html")

    @app.get("/api/profiles")
    def profiles():
        return catalog()

    @app.get("/api/snapshot")
    def snapshot(debug: bool = False):
        return engine.snapshot(debug=debug)

    @app.get("/api/info")
    def info():
        return {"source": source.name, "recording": str(recorder.path) if recorder else None}

    @app.post("/api/motion-test")
    def motion_test(req: MotionReq):
        mt = engine.start_motion_test(req.target, still_s=req.still_s, move_s=req.move_s,
                                      cycles=req.cycles)
        return {"target": mt.target, "ch": mt.ch, "ends_in": mt.end - engine.now}

    @app.post("/api/track")
    def track(req: TrackReq):
        t = engine.track(req.key)
        return {"tracking": t.key if t else None}

    @app.post("/api/untrack")
    def untrack():
        engine.untrack()
        return {"tracking": None}

    @app.post("/api/lock/{ch}")
    def lock(ch: int):
        engine.lock(ch)
        return {"locked": ch}

    @app.post("/api/hop")
    def hop():
        engine.unlock()
        return {"locked": None}

    @app.post("/api/haptic/{effect}")
    def haptic(effect: int):
        engine.outbox.append(f"haptic {effect}")
        return {"ok": True}

    @app.post("/api/learn")
    def learn(req: LearnReq):
        radio, _, mac = req.key.partition(":")
        sig = LearnedSignature(req.label, req.category, macs=[mac])
        if radio == "wifi" and req.include_oui:
            sig.oui = mac.replace(":", "")[:6]
        if radio == "ble" and mac in engine.ble.devs and engine.ble.devs[mac].last:
            a = engine.ble.devs[mac].last
            sig.ble_name = a.name
        sigs = load_learned() + [sig]
        save_learned(sigs)
        engine.wifi.learned.append(sig)
        engine.ble.learned.append(sig)
        return {"saved": len(sigs)}

    @app.websocket("/ws")
    async def ws(sock: WebSocket):
        await sock.accept()
        debug = sock.query_params.get("debug") == "1"
        try:
            while True:
                await sock.send_json(engine.snapshot(debug=debug))
                await asyncio.sleep(0.25)
        except (WebSocketDisconnect, RuntimeError):
            pass

    return app
