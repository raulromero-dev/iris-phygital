#!/usr/bin/env python3
"""Live telemetry for the boards on this laptop: one program owns each board's USB port,
keeps a full local log, writes a masked archive and serves a read-only live page.

Why (2026-12-05): the final deliverable asks for a live dashboard URL and a telemetry
archive. The older `phygital serve` reads the thin sensor node's JSON protocol, not the
text lines Phygital.ino sends (docs/PROTOCOL.md section A), and only one program can hold
a serial port, so this replaces the ad-hoc crash watchers: it does their job (crash and
link events, re-sending setup commands after a reboot) and feeds the page.

    .venv/bin/python tools/telemetry.py --board alpha=/dev/cu.usbmodem3101 --board beta=/dev/cu.usbmodem1101
    .venv/bin/python tools/telemetry.py --replay alpha=data/surveys/crash-....log     # no board
    options: --send alpha=SCAN,0 (sent on start and after every reboot)  --http 8790

Privacy (rules in CLAUDE.md): the page can be opened from a public tunnel and the archive
is meant to be shared, so both are masked:
  - every MAC address becomes `dev-xxxx` (HMAC with a salt that stays local in
    data/surveys/, so the same device keeps its id across runs but can't be looked up);
    our own test devices listed in data/surveys/own_devices.csv (mac,label) show their label;
  - only structured lines are kept (allow-list KEEP); free-text reports, network names
    (`--- WiFi ---`, [VENDOR], [ADV]…) and PLACE (nearby access points = a location
    fingerprint) never leave this laptop.
The unmasked log stays in data/surveys/ (gitignored). The server only answers GET: nothing
from the page reaches a board.
"""
from __future__ import annotations

import argparse, csv, datetime as dt, hashlib, hmac, json, os, re, secrets, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LOCAL = ROOT / "data" / "surveys"          # unmasked, never committed
ARCHIVE = ROOT / "data" / "telemetry"      # masked, shareable
PAGE = Path(__file__).resolve().parent / "telemetry.html"

MAC_RE = re.compile(r"\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b")
KEEP = ("DEV,", "STATUS,", "LOC,", "HEALTH ", "BOOT ", "INFO,", "SEEN,", "PHONE ", "PAIR ",
        "LINK mode", "CH ->", "SCAN ->", "DISCREET", "HAPTIC ->")
CRASH_WORDS = ("assert", "guru meditation", "watchdog", "backtrace", "abort()")
FRAME_EVERY_S = 10                         # archive one thermal frame per 10 s (live page gets all)


# ---------------------------------------------------------------- masking
def load_salt() -> bytes:
    p = LOCAL / ".telemetry_salt"
    LOCAL.mkdir(parents=True, exist_ok=True)
    if not p.exists():
        p.write_text(secrets.token_hex(16))
    return p.read_text().strip().encode()


def load_own() -> dict[str, str]:
    p = LOCAL / "own_devices.csv"
    if not p.exists():
        return {}
    with open(p) as f:
        return {r["mac"].strip().upper(): r["label"].strip() for r in csv.DictReader(f) if r.get("mac")}


class Masker:
    def __init__(self):
        self.salt, self.own = load_salt(), load_own()

    def mac(self, m: str) -> str:
        m = m.upper().replace("-", ":")
        if m in self.own:
            return self.own[m]
        return "dev-" + hmac.new(self.salt, m.encode(), hashlib.sha256).hexdigest()[:4]

    def line(self, s: str) -> str:
        return MAC_RE.sub(lambda mo: self.mac(mo.group(0)), s)


# ---------------------------------------------------------------- one board
class Board:
    def __init__(self, label: str, masker: Masker, sends: list[str]):
        self.label, self.mask, self.sends = label, masker, sends
        self.lock = threading.Lock()
        self.connected = False
        self.status: dict = {}
        self.health: dict = {}
        self.devices: list[dict] = []
        self._batch: list[dict] = []
        self.loc: dict | None = None
        self.frame: list[float] | None = None
        self.frame_t = 0.0
        self.seen = 0
        self.linked_since: float | None = None
        # unknown until a PAIR/PHONE/BOOT line: a phone linked before this program started leaves no trace
        self.link_known = False
        self.crashes = self.boots = 0
        self.min_heap: int | None = None
        self.events: list[dict] = []
        self.last_line = 0.0
        self._last_crash = 0.0
        stamp = dt.datetime.now().strftime("%Y%m%d-%H%M")
        LOCAL.mkdir(parents=True, exist_ok=True)
        (ARCHIVE / stamp[:8]).mkdir(parents=True, exist_ok=True)
        self.raw = open(LOCAL / f"tele-{stamp}-{label}.log", "a", buffering=1)
        self.arch = open(ARCHIVE / stamp[:8] / f"{label}-{stamp[9:]}.ndjson", "a", buffering=1)
        self._last_arch_frame = 0.0

    # events shown on the page and archived
    def event(self, kind: str, text: str, t: float):
        e = {"t": t, "kind": kind, "text": self.mask.line(text)[:140]}
        self.events.append(e)
        del self.events[:-40]
        self.archive({"t": round(t, 2), "ev": kind, "text": e["text"]})

    def archive(self, obj: dict):
        self.arch.write(json.dumps({"board": self.label, **obj}, separators=(",", ":")) + "\n")

    def feed(self, line: str, t: float):
        """One serial line (no newline). Updates state, the raw log and the archive."""
        with self.lock:
            self.last_line = t
            if not line.startswith("FRAME,"):
                self.raw.write(f"{dt.datetime.fromtimestamp(t):%H:%M:%S} {line}\n")
            low = line.lower()
            # one crash prints several matching lines (assert, Guru Meditation, two backtraces,
            # then BOOT reason=int-watchdog): count lines within 10 s of each other as one crash
            if any(w in low for w in CRASH_WORDS) and not line.startswith("BOOT "):
                if t - self._last_crash > 10:
                    self.crashes += 1
                    self.event("crash", line, t)
                self._last_crash = t
            if line.startswith("FRAME,"):
                try:
                    vals = [float(v) for v in line[6:].split(",")]
                except ValueError:
                    return
                if len(vals) == 768:
                    self.frame, self.frame_t = vals, t
                    if t - self._last_arch_frame >= FRAME_EVERY_S:
                        self._last_arch_frame = t
                        self.archive({"t": round(t, 2), "frame": [round(v, 1) for v in vals]})
                return
            if not line.startswith(KEEP):
                return                                   # free text: local log only
            masked = self.mask.line(line)
            self.archive({"t": round(t, 2), "line": masked})
            f = masked.split(",")
            if line.startswith("DEV,") and len(f) >= 7:
                self._batch.append({"id": f[1], "radio": f[2], "rssi": int(f[3]), "weight": int(f[4]),
                                    "age": int(f[5]), "name": ",".join(f[6:])})
            elif line.startswith("STATUS,") and len(f) >= 10:
                self.status = {"page": int(f[1]), "sound": f[2] == "1", "thermal": f[3] == "1",
                               "wifiAlert": f[4] == "1", "tagAlert": f[5] == "1", "devTotal": int(f[6]),
                               "cands": int(f[7]), "mode": f[8], "target": f[9],
                               "targetName": ",".join(f[10:])}
                if self._batch:                          # STATUS closes a DEV batch
                    self.devices, self._batch = self._batch, []
                elif self.status["cands"] == 0:
                    self.devices = []
            elif line.startswith("LOC,") and len(f) >= 6:
                self.loc = {"id": f[1], "fused": f[4], "label": f[5], "t": t}
            elif line.startswith("HEALTH "):
                kv = dict(p.split("=", 1) for p in line[7:].split() if "=" in p)
                self.health = kv
                if "min" in kv:
                    self.min_heap = min(int(kv["min"]), self.min_heap or 1 << 30)
            elif line.startswith("SEEN,"):
                self.seen += 1
            elif line.startswith("BOOT "):
                self.boots += 1
                self._unlink(t)
                self.event("boot", line, t)
            elif line.startswith("PAIR ok") or "dev link, no code" in line:
                self.link_known = True
                if not self.linked_since:
                    self.linked_since = t
                    self.event("link", "phone linked", t)
            elif line.startswith("PHONE disconnected"):
                self._unlink(t)
                self.event("link", "phone disconnected", t)
            elif line.startswith(("CH ->", "SCAN ->")):
                self.event("setup", line, t)

    def _unlink(self, t):
        self.linked_since = None
        self.link_known = True

    def snapshot(self) -> dict:
        now = time.time()
        with self.lock:
            return {
                "label": self.label, "connected": self.connected,
                "quiet_s": round(now - self.last_line, 1) if self.last_line else None,
                "status": self.status, "health": self.health, "devices": self.devices[:12],
                "loc": self.loc if self.loc and now - self.loc["t"] < 5 else None,
                "frame": self.frame if self.frame and now - self.frame_t < 10 else None,
                "linked_s": round(now - self.linked_since) if self.linked_since else None,
                "link_known": self.link_known,
                "crashes": self.crashes, "boots": self.boots, "min_heap": self.min_heap,
                "seen": self.seen, "events": self.events[-12:][::-1],
            }

    # ------------------------------------------------------------ sources
    def run_serial(self, port: str):
        import serial
        while True:
            try:
                s = serial.Serial(port, 115200, timeout=0.5)
                self.connected = True
                self.event("port", f"USB port open ({Path(port).name})", time.time())
                time.sleep(0.5)
                self._send(s)
                buf = b""
                while True:
                    chunk = s.read(8192)
                    if not chunk:
                        continue
                    buf += chunk
                    *lines, buf = buf.split(b"\n")
                    for raw in lines:
                        line = raw.decode("utf-8", "replace").rstrip("\r")
                        self.feed(line, time.time())
                        if line.startswith("BOOT "):          # CH/SCAN don't survive a reboot
                            time.sleep(1.5)
                            self._send(s)
            except (OSError, Exception) as e:  # serial.SerialException is an OSError subclass
                self.connected = False
                with self.lock:
                    self._unlink(time.time())
                    self.event("port", f"USB port lost ({e.__class__.__name__}); replug if it stays silent", time.time())
                time.sleep(3)

    def _send(self, s):
        for c in self.sends:
            s.write((c + "\n").encode())
            self.raw.write(f"{dt.datetime.now():%H:%M:%S} >>> {c}\n")

    def run_replay(self, path: str, speed: float):
        """Replays a crashwatch/tele log ('HH:MM:SS line'); loops so the page stays alive."""
        rows = []
        for ln in open(path, errors="replace"):
            m = re.match(r"(\d\d):(\d\d):(\d\d) (.*)", ln.rstrip("\n"))
            if m and not m.group(4).startswith(("###", ">>>")):
                rows.append((int(m[1]) * 3600 + int(m[2]) * 60 + int(m[3]), m.group(4)))
        self.connected = True
        while True:
            t0, w0 = rows[0][0], time.time()
            for ts, line in rows:
                d = (ts - t0) / speed - (time.time() - w0)
                if d > 0:
                    time.sleep(d)
                self.feed(line, time.time())


# ---------------------------------------------------------------- web
def make_handler(boards: list[Board]):
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def _send(self, code, body: bytes, ctype: str, extra: dict | None = None):
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Cache-Control", "no-store")
            for k, v in (extra or {}).items():
                self.send_header(k, v)
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            p = self.path.split("?")[0]
            if p in ("/", "/index.html"):
                return self._send(200, PAGE.read_bytes(), "text/html; charset=utf-8")
            if p == "/api/state":
                return self._send(200, json.dumps(state(boards)).encode(), "application/json")
            if p == "/events":                           # server-sent events, one state per second
                self.send_response(200)
                self.send_header("Content-Type", "text/event-stream")
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                try:
                    while True:
                        self.wfile.write(b"data: " + json.dumps(state(boards)).encode() + b"\n\n")
                        self.wfile.flush()
                        time.sleep(1)
                except (BrokenPipeError, ConnectionResetError):
                    return
            if p == "/archive":
                files = sorted(ARCHIVE.glob("*/*.ndjson"), reverse=True)
                return self._send(200, json.dumps([{"file": f"{f.parent.name}/{f.name}",
                                                    "bytes": f.stat().st_size} for f in files]).encode(),
                                  "application/json")
            if p.startswith("/archive/"):
                rel = p[len("/archive/"):]
                f = (ARCHIVE / rel).resolve()
                if f.is_file() and f.suffix == ".ndjson" and ARCHIVE.resolve() in f.parents:
                    return self._send(200, f.read_bytes(), "application/x-ndjson",
                                      {"Content-Disposition": f"attachment; filename={f.name}"})
            self._send(404, b"not found", "text/plain")

    return H


def state(boards):
    return {"now": time.time(), "boards": [b.snapshot() for b in boards]}


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--board", action="append", default=[], help="label=/dev/cu.usbmodemXXXX")
    ap.add_argument("--replay", action="append", default=[], help="label=path/to/log (no board)")
    ap.add_argument("--speed", type=float, default=1.0, help="replay speed")
    ap.add_argument("--send", action="append", default=[], help="label=COMMAND, on start and after reboot")
    ap.add_argument("--http", type=int, default=8790)
    a = ap.parse_args()

    masker = Masker()
    sends: dict[str, list[str]] = {}
    for s in a.send:
        k, _, v = s.partition("=")
        sends.setdefault(k, []).append(v)
    boards = []
    for spec, kind in [(s, "serial") for s in a.board] + [(s, "replay") for s in a.replay]:
        label, _, arg = spec.partition("=")
        b = Board(label, masker, sends.get(label, []))
        target = b.run_serial if kind == "serial" else (lambda b=b, arg=arg: b.run_replay(arg, a.speed))
        threading.Thread(target=target, args=(arg,) if kind == "serial" else (), daemon=True).start()
        boards.append(b)
    if not boards:
        ap.error("give at least one --board or --replay")
    # localhost only: the tunnel (cloudflared) is what makes it reachable from outside
    srv = ThreadingHTTPServer(("127.0.0.1", a.http), make_handler(boards))
    print(f"live page: http://127.0.0.1:{a.http}/   archive: {ARCHIVE}", flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
