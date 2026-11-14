"""Live log viewer for cellular_test.ino (and esp_sdr_probe.ino): a localhost page.

    .venv/bin/python experiments/cellular_test/live.py --port /dev/cu.usbmodem2101
    open http://localhost:8790

Holds the serial port, keeps the last 2,000 lines, and serves:
  /            the page: live log, label counts per 10 s window, uplink load, a command box
  /lines?since=N   JSON of lines after sequence N
  /cmd  (POST)     send one command line to the board
Nothing else may hold the port while this runs (close walk.py / view.py first).
"""

from __future__ import annotations

import argparse
import collections
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import serial

LINES: collections.deque = collections.deque(maxlen=2000)
SEQ = [0]
LOCK = threading.Lock()
SER = None
T0 = time.time()

PAGE = """<!doctype html><meta charset="utf-8"><title>cellular_test live</title>
<style>
body{font:14px/1.4 -apple-system,Helvetica,Arial,sans-serif;margin:0;background:#fff;color:#222}
header{padding:12px 16px;border-bottom:1px solid #e3e3e3;display:flex;gap:12px;align-items:center;flex-wrap:wrap}
h1{font-size:18px;margin:0 12px 0 0}
input{font:14px monospace;padding:6px 8px;border:1px solid #ccc;border-radius:6px;width:220px}
button{font:14px sans-serif;padding:6px 12px;border:1px solid #222;border-radius:999px;background:#fff;cursor:pointer}
.row{display:grid;grid-template-columns:1fr 1fr;gap:12px;padding:12px 16px}
.card{border:1px solid #e3e3e3;border-radius:12px;padding:10px 12px}
.card h2{font-size:12px;letter-spacing:.06em;text-transform:uppercase;color:#8c8c8c;margin:0 0 6px}
pre{font:12px/1.35 ui-monospace,Menlo,monospace;margin:0;max-height:62vh;overflow:auto;white-space:pre}
table{border-collapse:collapse;font-size:13px}td,th{padding:3px 8px;border-bottom:1px solid #eee;text-align:right}th{color:#8c8c8c;font-weight:600}
td:first-child,th:first-child{text-align:left}.hot{color:#ff5c7a;font-weight:600}
</style>
<header><h1>cellular_test live</h1>
<span id=stat>connecting…</span>
<input id=cmd placeholder="command: s, S, f 1880, w 300, c, i" onkeydown="if(event.key==='Enter')send()">
<button onclick="send()">send</button>
<button onclick="q('s')">cellular sweep</button><button onclick="q('S')">ISM sweep</button>
<button onclick="q('f 1880')">1880</button><button onclick="q('f 2550')">2550</button><button onclick="q('f 2426')">2426</button>
<button onclick="q('w 300')">log 5 min</button><button onclick="q('W 180')">n41 band sweep 3 min</button><button onclick="q('x')">stop</button>
<label><input type=checkbox id=raw checked style="width:auto"> raw B lines</label></header>
<div class=row>
<div class=card><h2>last 10 s windows (L lines) and label counts</h2><table id=sum><tr><th>t</th><th>MHz</th><th>captures</th><th>busy</th><th>cell-data</th><th>load %</th><th>floor dB</th><th>labels in window</th></tr></table></div>
<div class=card><h2>latest SDR / B lines</h2><table id=last><tr><th>t</th><th>MHz</th><th>bursts</th><th>longest µs</th><th>bw kHz</th><th>peak dB</th><th>gain</th><th>label</th></tr></table></div>
</div>
<div class=card style="margin:0 16px 16px"><h2>log</h2><pre id=log></pre></div>
<script>
let since=0, win={}, lastRows=[], labels={};
function q(c){fetch('/cmd',{method:'POST',body:c})}
function send(){const i=document.getElementById('cmd');q(i.value);i.value=''}
async function tick(){
 const r=await fetch('/lines?since='+since); const j=await r.json(); since=j.seq;
 document.getElementById('stat').textContent=j.port+' · '+j.total+' lines · '+(j.age<3?'live':'quiet '+j.age.toFixed(0)+' s');
 const log=document.getElementById('log'), raw=document.getElementById('raw').checked;
 for(const [t,l] of j.lines){
  const f=l.split(',');
  if(f[0]==='B'||f[0]==='SDR'){
   const row= f[0]==='B' ? [t,f[2],f[3],f[4],f[5],f[6],f[7],f[9]] : [t,f[1],f[4],f[5],f[7],f[6],f[9]||'',f[8]];
   lastRows.push(row); if(lastRows.length>12) lastRows.shift();
   labels[row[7]]=(labels[row[7]]||0)+1;
  }
  if(f[0]==='L'){ const lab=Object.entries(labels).map(([k,v])=>k+' '+v).join(', '); labels={};
   const tb=document.getElementById('sum'); const tr=tb.insertRow(1);
   [t,f[2],f[3],f[4],f[5],f[6],f[7]||'',lab].forEach((v,i)=>{const c=tr.insertCell();c.textContent=v; if(i===5&&+v>=10)c.className='hot'});
   while(tb.rows.length>13) tb.deleteRow(-1); }
  if(f[0]==='F'){ const tb=document.getElementById('sum'); const tr=tb.insertRow(1);
   [t,f[2],f[3],f[4],f[5],'',f[6]+' / max '+f[7],'peak '+f[8]].forEach((v,i)=>{const c=tr.insertCell();c.textContent=v; if(i===6&&+f[7]>=50)c.className='hot'});
   while(tb.rows.length>13) tb.deleteRow(-1); }
  if(raw || f[0]!=='B'){ log.textContent += t.padStart(7)+'  '+l+'\\n'; }
 }
 const L=log.textContent.split('\\n'); if(L.length>400) log.textContent=L.slice(-400).join('\\n'); log.scrollTop=log.scrollHeight;
 const tb=document.getElementById('last'); while(tb.rows.length>1) tb.deleteRow(-1);
 for(const r of lastRows.slice().reverse()){const tr=tb.insertRow(); r.forEach((v,i)=>{const c=tr.insertCell();c.textContent=v; if(i===7&&/cell/.test(v))c.className='hot'})}
 setTimeout(tick,700)}
tick();
</script>"""


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        if self.path.startswith("/lines"):
            since = int(self.path.split("since=")[-1]) if "since=" in self.path else 0
            with LOCK:
                items = [(s, t, l) for s, t, l in LINES if s > since]
                seq = SEQ[0]
                last = LINES[-1][1] if LINES else 0
            body = json.dumps({"seq": seq, "total": seq, "port": PORT, "age": time.time() - T0 - last,
                               "lines": [(f"{t:.1f}", l) for _, t, l in items]}).encode()
            self.send_response(200); self.send_header("Content-Type", "application/json"); self.end_headers(); self.wfile.write(body)
        else:
            self.send_response(200); self.send_header("Content-Type", "text/html; charset=utf-8"); self.end_headers(); self.wfile.write(PAGE.encode())

    def do_POST(self):
        n = int(self.headers.get("Content-Length", 0))
        cmd = self.rfile.read(n).decode().strip()
        if cmd == "x":
            SER.write(b"\n")                       # any byte stops a walk
        elif cmd:
            SER.write((cmd + "\n").encode())
        self.send_response(204); self.end_headers()


def reader():
    while True:
        try:
            l = SER.readline().decode(errors="replace").rstrip()
        except Exception:
            time.sleep(0.5); continue
        if not l:
            continue
        with LOCK:
            SEQ[0] += 1
            LINES.append((SEQ[0], time.time() - T0, l))


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True); ap.add_argument("--http", type=int, default=8790)
    a = ap.parse_args()
    PORT = a.port
    SER = serial.Serial(a.port, 115200, timeout=0.5)
    threading.Thread(target=reader, daemon=True).start()
    print(f"live viewer: http://localhost:{a.http}  (board on {a.port})")
    ThreadingHTTPServer(("127.0.0.1", a.http), H).serve_forever()
