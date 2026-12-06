"""Cellular dashboard for cellular_test.ino: one page, one button, a plain answer.

    .venv/bin/python experiments/cellular_test/dash.py --port /dev/cu.usbmodem1101 --http 8796
    open http://localhost:8796

The page drives the board for you. "Scan all bands" loops over the reachable
uplink slices (B2/B25 1850-1915 in four 16 MHz steps, n41 2504-2648 in ten,
and 2426 as a 2.4 GHz reference), listening 4 s at each ("f <MHz>" then
"w 4"; the sketch prints one L line per walk). Every slice gets a bar for
its uplink load (share of captures with a cell-data burst) and its busy
share, coloured when they rise, and the banner says in words where the
strongest phone-like uplink is. "Watch <MHz>" stays on one slice with the
live bursts. Levels are relative (hardware AGC, no calibration): compare bars
with each other and over time, not with a number from elsewhere.

Thresholds for the colours are display values for this experiment,
UNCALIBRATED: phone-like when load >= 20 % of captures, activity when busy
>= 40 %.

Heavy uploads (2026-12-01): every full scan also goes through activity.py, the
same rule the phone app uses. A slice is highlighted only when it stays well above
its own baseline for two scans in a row and the rest of its band doesn't rise with
it (that would be 2.4 GHz leakage). Each slice is labelled with its band, PCS
block and the carriers that use it; after a guided test, "Save as" teaches which
carrier the test phone was on. Rounds and highlighted uploads are logged with wall-
clock times to runs/activity_<date>.jsonl (local only), so they can be lined up
with the phone's follow record export.

Holds the serial port: close live.py / walk.py first.
"""

from __future__ import annotations

import argparse
import collections
import json
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import serial

sys.path.insert(0, str(__import__("pathlib").Path(__file__).resolve().parent))   # activity.py, also under python -I
import activity   # same folder: the "worth highlighting" rule and the band/carrier table

# ---- slices: centre MHz, band name (16 MHz capture window at 16 MS/s)
SLICES = [(1858, "B2/B25 up"), (1874, "B2/B25 up"), (1890, "B2/B25 up"), (1906, "B2/B25 up"),
          (2426, "2.4 GHz ref"),
          (2504, "n41"), (2520, "n41"), (2536, "n41"), (2552, "n41"), (2568, "n41"),
          (2584, "n41"), (2600, "n41"), (2616, "n41"), (2632, "n41"), (2648, "n41")]
DWELL_S = 4
LOAD_PHONE = 20.0    # % of captures with a cell-data burst: "phone-like"   UNCALIBRATED
BUSY_ACTIVE = 40.0   # % of captures with any burst: "activity"              UNCALIBRATED

LOCK = threading.Lock()
LINES: collections.deque = collections.deque(maxlen=800)   # (seq, t, line)
SEQ = [0]
EVENTS: collections.deque = collections.deque(maxlen=40)     # parsed B lines
STATE = {"mode": "idle", "current": None, "round": 0, "note": "", "verdict": "Not scanning.", "started": 0}
RES = {mhz: {"mhz": mhz, "band": band, "caps": 0, "busy": 0, "cell": 0, "load": 0.0, "busypct": 0.0, "floor": None,
             "updated": 0, "hist": []} for mhz, band in SLICES}
SER = None
T0 = time.time()
STOP = threading.Event()
WANT = {"mode": "idle", "mhz": None}
# Guided test: phase "baseline" (phone in airplane mode) then "active" (phone transmitting),
# each GUIDE_ROUNDS full rounds; per slice we keep every L line's load/busy/floor and average them.
GUIDE_ROUNDS = 2
GUIDE = {"phase": None, "rounds": 0, "done": {"baseline": False, "active": False},
         "acc": {"baseline": {}, "active": {}}, "results": None}
RISE_LOAD = 15.0   # points of uplink load a slice must gain to count as "rose"   UNCALIBRATED
RISE_BUSY = 25.0   # points of busy share                                          UNCALIBRATED
DET = activity.Detector()
ACT = {"slices": [], "recent": []}        # last round's verdicts, highlighted uploads that ended
LOGDIR = __import__("pathlib").Path(__file__).with_name("runs")


def log_activity(kind, obj):
    """One JSON line per round / upload, wall-clock time, local only (runs/ is gitignored)."""
    try:
        LOGDIR.mkdir(exist_ok=True)
        with open(LOGDIR / time.strftime("activity_%Y%m%d.jsonl"), "a") as f:
            f.write(json.dumps({"kind": kind, "at": time.strftime("%Y-%m-%d %H:%M:%S"), **obj}) + "\n")
    except Exception:
        pass


def end_round():
    with LOCK:
        st = DET.end_round()
        ended = [e for e in DET.closed if e.get("highlighted")]; DET.closed.clear()
        ACT["slices"] = st
        ACT["recent"] = (ended + ACT["recent"])[:10]
    log_activity("round", {"slices": [{k: (round(v, 1) if isinstance(v, float) else v) for k, v in x.items()} for x in st]})
    for e in ended:
        log_activity("upload", {**e, "start_at": time.strftime("%H:%M:%S", time.localtime(e["start"])),
                                "end_at": time.strftime("%H:%M:%S", time.localtime(e["end"])), **activity.band(e["mhz"])})


def ep_view(e, known):
    b = activity.band(e["mhz"], known)
    return {**e, **b, "minutes": max(1, round((e["end"] - e["start"]) / 60)), "kind": activity.kind(len(e.get("stops", [])))}


RAW = [None]   # --raw: every serial line with wall-clock time, for long recordings (runs/, local only)


def push_line(t, l):
    if RAW[0]:
        RAW[0].write(time.strftime("%Y-%m-%d %H:%M:%S") + f".{int(time.time() * 1000) % 1000:03d} {l}\n")
    SEQ[0] += 1
    LINES.append((SEQ[0], t, l))


def say(msg):
    with LOCK:
        push_line(time.time() - T0, "# " + msg)


def send(cmd):
    SER.write((cmd + "\n").encode())


def reader():
    while True:
        try:
            l = SER.readline().decode(errors="replace").rstrip()
        except Exception:
            time.sleep(0.5)
            continue
        if not l:
            continue
        t = time.time() - T0
        with LOCK:
            push_line(t, l)
            f = l.split(",")
            if f[0] == "B" and len(f) >= 10:
                EVENTS.append({"t": round(t, 1), "mhz": int(f[2]), "bursts": int(f[3]), "us": float(f[4]), "khz": float(f[5]),
                               "peak": float(f[6]), "label": f[9]})
            elif f[0] == "L" and len(f) >= 8:
                mhz = int(f[2]); caps, busy, wide = int(f[3]), int(f[4]), int(f[5])
                r = RES.get(mhz)
                if r is not None and caps and STATE["mode"] == "scan":
                    DET.add(time.time(), mhz, caps, busy, wide, float(f[7]))
                if r is not None and caps:
                    r.update(caps=caps, busy=busy, cell=wide, load=100.0 * wide / caps, busypct=100.0 * busy / caps,
                             floor=float(f[7]), updated=t)
                    r["hist"] = (r["hist"] + [round(100.0 * wide / caps)])[-12:]
                    ph = GUIDE["phase"]
                    if ph:
                        GUIDE["acc"][ph].setdefault(mhz, []).append((100.0 * wide / caps, 100.0 * busy / caps, float(f[7])))


def wait_for(prefix, timeout):
    """Wait until a line starting with prefix arrives (after now)."""
    t_end = time.time() + timeout
    seen = SEQ[0]
    while time.time() < t_end and not STOP.is_set():
        with LOCK:
            new = [(q, l) for q, _, l in LINES if q > seen]
            seen = SEQ[0]
        for _, l in new:
            if l.startswith(prefix):
                return True
        time.sleep(0.05)
    return False


def verdict():
    done = [r for r in RES.values() if r["updated"]]
    if not done:
        return "Listening…"
    best = max(done, key=lambda r: (r["load"], r["busypct"]))
    ref = RES[2426]
    if best["mhz"] != 2426 and best["load"] >= LOAD_PHONE:
        return f"Phone-like uplink at {best['mhz']} MHz ({best['band']}): {best['load']:.0f} % of captures carried cell data."
    act = [r for r in done if r["mhz"] != 2426 and r["busypct"] >= BUSY_ACTIVE]
    if act:
        a = max(act, key=lambda r: r["busypct"])
        return f"Activity at {a['mhz']} MHz ({a['band']}), {a['busypct']:.0f} % busy, but no LTE/5G-timed bursts yet."
    if ref["updated"] and ref["busypct"] >= BUSY_ACTIVE:
        return "Only 2.4 GHz (Wi-Fi / Bluetooth) activity so far. No cellular uplink seen."
    return "Quiet on every reachable band so far."


def guide_results():
    rows = []
    for mhz, band in SLICES:
        b = GUIDE["acc"]["baseline"].get(mhz, []); a = GUIDE["acc"]["active"].get(mhz, [])
        if not b or not a:
            continue
        bl = sum(x[0] for x in b) / len(b); al = sum(x[0] for x in a) / len(a)
        bb = sum(x[1] for x in b) / len(b); ab = sum(x[1] for x in a) / len(a)
        bf = sum(x[2] for x in b) / len(b); af = sum(x[2] for x in a) / len(a)
        rose = mhz != 2426 and (al - bl >= RISE_LOAD or ab - bb >= RISE_BUSY)
        rows.append({"mhz": mhz, "band": band, "bl": bl, "al": al, "bb": bb, "ab": ab, "bf": bf, "af": af, "rose": rose})
    hot = [r for r in rows if r["rose"]]
    if not rows:
        text = "Not enough data: run both steps first."
    elif hot:
        best = max(hot, key=lambda r: (r["al"] - r["bl"], r["ab"] - r["bb"]))
        others = ", ".join(f"{r['mhz']}" for r in hot if r is not best)
        text = (f"The phone showed at {best['mhz']} MHz ({best['band']}): uplink load {best['bl']:.0f} % → {best['al']:.0f} %, "
                f"busy {best['bb']:.0f} % → {best['ab']:.0f} %." + (f" Also rose: {others} MHz." if others else ""))
    else:
        text = ("No slice rose beyond the noise. Either the phone is not on a band this receiver reaches "
                "(B2/B25, n41: T-Mobile), or it was not transmitting much. Try a video call next to the antenna.")
    GUIDE["results"] = {"rows": rows, "text": text}


def controller():
    """Runs the board according to WANT: scan loop, single-slice watch, or idle."""
    while not STOP.is_set():
        mode = WANT["mode"]
        if mode == "scan":
            STATE["round"] += 1
            complete = True
            for mhz, band in SLICES:
                if WANT["mode"] != "scan" or STOP.is_set():
                    complete = False
                    break
                STATE["current"] = mhz; STATE["mode"] = "scan"
                send(f"f {mhz}"); wait_for("OK freq", 2)
                send(f"w {DWELL_S}")
                wait_for("WALK end", DWELL_S + 6)
                STATE["verdict"] = verdict()
            if complete:
                end_round()
            ph = GUIDE["phase"]
            if ph and complete:
                GUIDE["rounds"] += 1
                if GUIDE["rounds"] >= GUIDE_ROUNDS:
                    GUIDE["done"][ph] = True; GUIDE["phase"] = None; WANT["mode"] = "idle"
                    say(f"guided test: {ph} done")
                    if GUIDE["done"]["baseline"] and GUIDE["done"]["active"]:
                        guide_results()
            continue
        if mode == "watch":
            mhz = WANT["mhz"]
            STATE["current"] = mhz; STATE["mode"] = "watch"
            send(f"f {mhz}"); wait_for("OK freq", 2)
            send("w 30")
            wait_for("WALK end", 36)
            STATE["verdict"] = verdict()
            continue
        STATE["mode"] = "idle"; STATE["current"] = None
        time.sleep(0.2)


def stop_board():
    send("x")   # any byte stops a walk


PAGE = r"""<!doctype html><meta charset="utf-8"><title>Phygital · cellular test</title>
<style>
:root{--navy:#0e2a5a;--ember:#e8431f;--amber:#c98a1c;--leaf:#2da66b;--slate:#5b6b85;--line:#d9e2ef;--mist:#f2f7fd}
body{margin:0;background:linear-gradient(160deg,#fdf3ea,#f2f7fd 50%,#dcebfb);color:var(--navy);font:15px/1.45 -apple-system,Helvetica,Arial,sans-serif;min-height:100vh}
main{max-width:980px;margin:0 auto;padding:24px 20px 60px}
h1{font-size:22px;margin:0 0 4px}.eyebrow{color:var(--slate);font-size:13px;font-weight:600}
.card{background:rgba(255,255,255,.85);border:1px solid rgba(255,255,255,.7);border-radius:20px;padding:18px 20px;margin:14px 0;box-shadow:0 6px 30px rgba(14,42,90,.06)}
.verdict{font-size:20px;font-weight:600;margin:4px 0 2px}.verdict.hot{color:var(--ember)}
.sub{color:var(--slate)}
.row{display:flex;gap:10px;flex-wrap:wrap;align-items:center;margin-top:12px}
button{font:600 14px -apple-system,Helvetica,Arial,sans-serif;padding:11px 18px;border-radius:999px;border:1px solid var(--line);background:#fff;color:var(--navy);cursor:pointer}
button.primary{background:var(--navy);border-color:var(--navy);color:#fff}button.danger{color:var(--ember)}
.bars{display:grid;grid-template-columns:120px 1fr 90px;gap:6px 12px;align-items:center;font-size:14px}
.bar{height:16px;border-radius:8px;background:var(--line);overflow:hidden;position:relative}
.bar i{display:block;height:100%;background:#b7c3d6;border-radius:8px}.bar i.phone{background:var(--ember)}.bar i.act{background:var(--amber)}.bar i.ref{background:#2e7be6}
.bar b{position:absolute;inset:0;border:2px solid var(--navy);border-radius:8px}
.lab{color:var(--slate)}.val{text-align:right;color:var(--slate);font-variant-numeric:tabular-nums}
ol{margin:6px 0 0 18px;padding:0}li{margin:4px 0}
table{border-collapse:collapse;width:100%;font-size:13px}td,th{padding:4px 8px;border-bottom:1px solid var(--line);text-align:left}th{color:var(--slate);font-weight:600}td.hot{color:var(--ember);font-weight:600}
pre{font:12px/1.4 ui-monospace,Menlo,monospace;max-height:200px;overflow:auto;margin:0;color:var(--slate);white-space:pre}
details summary{cursor:pointer;color:var(--slate)}
</style>
<main>
<div class="eyebrow" id="stat">connecting…</div>
<h1>Cellular test</h1>
<div class="card" id="guide">
  <div class="eyebrow">Guided test · two runs, then the difference</div>
  <div class="row" style="margin-top:8px">
    <button class="primary" id="b1" onclick="post('guide_baseline')">1 · Baseline: phone in airplane mode</button>
    <button class="primary" id="b2" onclick="post('guide_active')">2 · Phone active next to the antenna</button>
    <button onclick="post('guide_reset')">Reset</button>
  </div>
  <div class="sub" id="gstat" style="margin-top:10px">Put your phone in airplane mode, then press 1. Each run is two full rounds, about two and a half minutes; the page tells you when it is done.</div>
  <div id="gres"></div>
</div>
<div class="card">
  <div class="eyebrow">Verdict</div>
  <div class="verdict" id="verdict">Not scanning.</div>
  <div class="sub" id="now"></div>
  <div class="row">
    <button class="primary" onclick="post('scan')">Scan all bands (loops)</button>
    <button onclick="post('watch',1890)">Watch 1890 (B2 up)</button>
    <button onclick="post('watch',1906)">Watch 1906</button>
    <button onclick="post('watch',2552)">Watch 2552 (n41)</button>
    <button onclick="post('watch',2426)">Watch 2426 (Wi-Fi/BLE)</button>
    <button class="danger" onclick="post('stop')">Stop</button>
  </div>
</div>
<div class="card" id="heavy">
  <div class="eyebrow">Heavy uploads · two scans in a row, well above this slice's normal, not the whole band</div>
  <div class="verdict" id="hv">Learning the baseline…</div>
  <div id="hlist"></div>
</div>
<div class="card">
  <div class="eyebrow">Uplink load per slice · red = phone-like, amber = activity, blue = 2.4 GHz reference</div>
  <div class="bars" id="bars"></div>
</div>
<div class="card">
  <div class="eyebrow">How to test, three steps</div>
  <ol>
    <li>Start <b>Scan all bands</b>. Leave your phone in your pocket for one full round (about a minute): that is the baseline.</li>
    <li>Put a phone next to the antenna and make it transmit: a video call, or a large upload. Watch which bar turns red over the next round. A T-Mobile phone shows in B2/B25 or n41; Verizon and AT&T on 700/1700 MHz are out of this receiver's reach.</li>
    <li>Walk away with the phone (10 m, out of the room). The red bar should fall within a round. If it stays, the source is in the room, not with you.</li>
  </ol>
  <div class="sub" style="margin-top:8px">Short bursts outside 2.4 GHz are usually Wi-Fi/Bluetooth leaking through the unfiltered front end; only LTE/5G-timed bursts count as cell data.</div>
</div>
<div class="card">
  <div class="eyebrow">Latest bursts</div>
  <table id="ev"><tr><th>t</th><th>MHz</th><th>bursts</th><th>longest µs</th><th>width kHz</th><th>peak dB</th><th>label</th></tr></table>
</div>
<details class="card"><summary>Raw log</summary><pre id="log"></pre></details>
</main>
<script>
function post(mode, mhz){fetch('/cmd',{method:'POST',body:JSON.stringify({mode,mhz})})}
function teach(){const c=document.getElementById('car').value.trim(); if(c) fetch('/cmd',{method:'POST',body:JSON.stringify({mode:'teach',carrier:c})})}
let since=0, logText='';
async function tick(){
  const r=await fetch('/state?since='+since); const j=await r.json(); since=j.seq;
  document.getElementById('stat').textContent=j.port+' · '+(j.age<4?'live':'quiet '+j.age.toFixed(0)+' s')+(j.mode==='scan'?' · scanning, round '+j.round:j.mode==='watch'?' · watching '+j.current+' MHz':' · idle');
  const v=document.getElementById('verdict'); v.textContent=j.verdict; v.className='verdict'+(j.verdict.startsWith('Phone-like')?' hot':'');
  const g=j.guide, gs=document.getElementById('gstat');
  if(g.phase){gs.textContent=(g.phase==='baseline'?'Run 1 (airplane mode)':'Run 2 (phone active)')+' running: round '+(g.rounds+1)+' of '+g.target+', listening at '+(j.current||'…')+' MHz. '+(g.phase==='baseline'?'Keep the phone in airplane mode.':'Keep the call or upload going next to the antenna.')}
  else if(g.done.baseline&&g.done.active){gs.textContent='Both runs done. Results below. Reset to start over.'}
  else if(g.done.baseline){gs.textContent='Run 1 done. Take the phone out of airplane mode, put it next to the antenna, start a video call or a large upload, then press 2.'}
  else {gs.textContent='Put your phone in airplane mode, then press 1. Each run is two full rounds, about two and a half minutes; the page tells you when it is done.'}
  document.getElementById('b1').disabled=!!g.phase; document.getElementById('b2').disabled=!!g.phase||!g.done.baseline;
  const gr=document.getElementById('gres');
  if(g.results){let h='<div class="verdict'+(/^The phone showed/.test(g.results.text)?' hot':'')+'" style="margin-top:12px">'+g.results.text+'</div>';
    h+='<table style="margin-top:10px"><tr><th>MHz</th><th>band</th><th>load: airplane → active</th><th>busy: airplane → active</th><th>floor dB: airplane → active</th></tr>';
    for(const r of g.results.rows){h+=`<tr class="${r.rose?'hot':''}"><td${r.rose?' class="hot"':''}>${r.mhz}</td><td>${r.band}</td><td${r.rose?' class="hot"':''}>${r.bl.toFixed(0)} % → ${r.al.toFixed(0)} %</td><td>${r.bb.toFixed(0)} % → ${r.ab.toFixed(0)} %</td><td>${r.bf.toFixed(1)} → ${r.af.toFixed(1)}</td></tr>`}
    const rose=g.results.rows.filter(r=>r.rose).map(r=>r.mhz);
    if(rose.length) h+=`<div class="row">The test phone's carrier: <input id="car" placeholder="e.g. AT&T" style="padding:9px 12px;border-radius:12px;border:1px solid var(--line)"> <button onclick="teach()">Save as this carrier for ${rose.join(', ')} MHz</button></div>`;
    gr.innerHTML=h+'</table>'} else gr.innerHTML='';
  const A=j.activity, hv=document.getElementById('hv');
  const live=A.live||[];
  hv.textContent=live.length?('Heavy upload at '+live.map(e=>e.mhz+' MHz').join(', ')):(A.slices.length&&A.slices.every(s=>s.state==='learning'||s.state==='ref')?'Learning the baseline (three scans, ~4 min)…':A.slices.length?'No heavy uploads. Short bursts are ignored.':'Start "Scan all bands"; the first three scans learn what normal looks like.');
  hv.className='verdict'+(live.length?' hot':'');
  let hl='';
  for(const e of live.concat(A.recent.map(x=>({...x,ended:true})))){hl+=`<div style="margin-top:10px"><b>${e.mhz} MHz · ${e.band}${e.block?' · block '+e.block:''}</b>${e.ended?' <span class="sub">(ended)</span>':''}<div class="sub">${e.carriers} · ${e.minutes} min, +${e.peak.toFixed(0)} points busy</div><div class="sub">${e.kind}</div></div>`}
  document.getElementById('hlist').innerHTML=hl;
  document.getElementById('now').textContent=j.current?('Listening at '+j.current+' MHz now.'):'';
  const bars=document.getElementById('bars'); let h='';
  for(const s of j.slices){
    const st=(j.activity.slices.find(x=>x.mhz===s.mhz)||{});
    const cls=s.mhz===2426?'ref':st.highlighted?'phone':st.state==='busy'?'act':'';
    const w=Math.max(s.load, s.busypct*0.35);
    h+=`<div class="lab" title="${s.carriers}">${s.mhz} <small>${s.band}${s.block?' '+s.block:''}</small></div><div class="bar"><i class="${cls}" style="width:${Math.min(100,w)}%"></i>${s.mhz===j.current?'<b></b>':''}</div><div class="val">${s.updated?s.load.toFixed(0)+'% · '+s.busypct.toFixed(0)+'% busy':'—'}</div>`;
  }
  bars.innerHTML=h;
  const ev=document.getElementById('ev'); while(ev.rows.length>1) ev.deleteRow(-1);
  for(const e of j.events.slice().reverse()){const tr=ev.insertRow(); [e.t,e.mhz,e.bursts,e.us,e.khz,e.peak,e.label].forEach((x,i)=>{const c=tr.insertCell();c.textContent=x; if(i===6&&/^cell/.test(x))c.className='hot'})}
  if(j.lines.length){logText+=j.lines.map(([t,l])=>t.toFixed(1).padStart(7)+'  '+l).join('\n')+'\n'; const L=logText.split('\n'); if(L.length>300) logText=L.slice(-300).join('\n'); const p=document.getElementById('log'); p.textContent=logText; p.scrollTop=p.scrollHeight}
  setTimeout(tick,700)}
tick();
</script>"""


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        if self.path.startswith("/state"):
            since = int(self.path.split("since=")[-1]) if "since=" in self.path else 0
            known = activity.learned()
            with LOCK:
                new = [(round(t, 1), l) for q, t, l in LINES if q > since]
                seq = SEQ[0]
                last = LINES[-1][1] if LINES else 0
                body = json.dumps({"seq": seq, "port": PORT, "age": time.time() - T0 - last, "mode": STATE["mode"],
                                   "current": STATE["current"], "round": STATE["round"], "verdict": STATE["verdict"],
                                   "slices": [{**RES[m], "block": activity.band(m, known)["block"], "carriers": activity.band(m, known)["carriers"]} for m, _ in SLICES],
                                   "events": list(EVENTS), "lines": new,
                                   "activity": {"slices": ACT["slices"], "live": [ep_view(e, known) for e in DET.open() if e.get("highlighted")],
                                                "recent": [ep_view(e, known) for e in ACT["recent"]]},
                                   "guide": {"phase": GUIDE["phase"], "rounds": GUIDE["rounds"], "target": GUIDE_ROUNDS,
                                             "done": GUIDE["done"], "results": GUIDE["results"]}}).encode()
            self.send_response(200); self.send_header("Content-Type", "application/json"); self.end_headers(); self.wfile.write(body)
        else:
            self.send_response(200); self.send_header("Content-Type", "text/html; charset=utf-8"); self.end_headers(); self.wfile.write(PAGE.encode())

    def do_POST(self):
        n = int(self.headers.get("Content-Length", 0))
        try:
            req = json.loads(self.rfile.read(n).decode() or "{}")
        except Exception:
            req = {}
        mode = req.get("mode")
        if mode == "teach":   # after a guided test: the slices that rose belong to the test phone's carrier
            rose = [r["mhz"] for r in (GUIDE["results"] or {}).get("rows", []) if r["rose"]]
            carrier = str(req.get("carrier", "")).strip()[:40]
            if rose and carrier:
                activity.teach(rose, carrier); say(f"taught: {', '.join(map(str, rose))} MHz = {carrier}")
            self.send_response(204); self.end_headers(); return
        if mode in ("guide_baseline", "guide_active"):
            ph = mode.split("_")[1]
            GUIDE["phase"] = ph; GUIDE["rounds"] = 0; GUIDE["acc"][ph] = {}; GUIDE["done"][ph] = False; GUIDE["results"] = None
            WANT.update(mode="scan"); say(f"guided test: {ph} started")
            stop_board(); self.send_response(204); self.end_headers(); return
        if mode == "guide_reset":
            GUIDE.update(phase=None, rounds=0, done={"baseline": False, "active": False}, acc={"baseline": {}, "active": {}}, results=None)
            WANT.update(mode="idle"); say("guided test: reset")
            stop_board(); self.send_response(204); self.end_headers(); return
        if mode == "scan":
            WANT.update(mode="scan"); say("scan all bands")
        elif mode == "watch":
            WANT.update(mode="watch", mhz=int(req.get("mhz") or 1890)); say(f"watch {WANT['mhz']} MHz")
        else:
            WANT.update(mode="idle"); say("stop")
        stop_board()
        self.send_response(204); self.end_headers()


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True); ap.add_argument("--http", type=int, default=8796)
    ap.add_argument("--scan", action="store_true", help="start scanning at once")
    ap.add_argument("--raw", action="store_true", help="also log every serial line to runs/raw_<start>.log")
    a = ap.parse_args()
    if a.raw:
        LOGDIR.mkdir(exist_ok=True)
        RAW[0] = open(LOGDIR / time.strftime("raw_%Y%m%d_%H%M.log"), "a", buffering=1)
    PORT = a.port
    SER = serial.Serial(a.port, 115200, timeout=0.5)
    threading.Thread(target=reader, daemon=True).start()
    threading.Thread(target=controller, daemon=True).start()
    if a.scan:
        WANT.update(mode="scan")
    print(f"cellular dashboard: http://localhost:{a.http}  (board on {a.port})")
    try:
        ThreadingHTTPServer(("127.0.0.1", a.http), H).serve_forever()
    except KeyboardInterrupt:
        STOP.set()
