// Builds dashboard/public/data.json from the data committed under data/ (2026-12-08).
//
// Why: Raul wanted one live page with everything the device has recorded. Vercel runs this on
// every push to main (vercel.json), so a new phone export or telemetry file dropped into
// data/telemetry/<date>/ shows up on the page after the push, with no page edits.
//
// Inputs (all optional; a missing folder just leaves that section empty):
//   data/telemetry/*/iris-log-*.csv   Iris phone log exports (Log → Export → CSV). Exports cover the
//                                     last 7 days, so consecutive exports overlap: rows are merged
//                                     across files (see mergePhone) and never double-counted.
//   data/telemetry/*/*.ndjson         board sessions from tools/telemetry.py (masked addresses).
//   data/thermal_runs/*/              thermal bench runs (frames.csv + detections.csv).
// No dependencies: Node's standard library only, so the Vercel build needs no install step.
//
//   node dashboard/build.mjs            (writes dashboard/public/data.json; open with any static server)

import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, "..");
const OUT = path.join(HERE, "public", "data.json");
const rel = (p) => path.relative(ROOT, p);
const ls = (d) => (fs.existsSync(d) ? fs.readdirSync(d).sort() : []);

// RFC 4180-ish CSV: quoted fields, doubled quotes, commas inside quotes (device names have them).
function parseCSV(text) {
  const rows = [];
  let row = [], f = "", q = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"' && text[i + 1] === '"') { f += '"'; i++; }
      else if (c === '"') q = false;
      else f += c;
    } else if (c === '"') q = true;
    else if (c === ",") { row.push(f); f = ""; }
    else if (c === "\n" || c === "\r") {
      if (c === "\r" && text[i + 1] === "\n") i++;
      row.push(f); f = "";
      if (row.length > 1 || row[0] !== "") rows.push(row);
      row = [];
    } else f += c;
  }
  if (f !== "" || row.length) { row.push(f); rows.push(row); }
  const [head, ...body] = rows;
  return body.map((r) => Object.fromEntries(head.map((h, i) => [h, r[i] ?? ""])));
}

// ---------------------------------------------------------------- phone log
// Group = what the device is, for the charts. Names come from the app's rules (State.kt / Log.kt):
// Wi-Fi rows are vendor or known-device matches (cameras); BLE rows are tracker families.
function group(kind, name) {
  if (kind === "wifi") return "camera";
  const n = name.toLowerCase();
  if (n.startsWith("airtag") || n.startsWith("find my")) return "findmy";
  if (n.startsWith("tile")) return "tile";
  if (n.startsWith("google") || n.includes("find hub")) return "google";
  return "other";
}

// The same row can appear in two overlapping exports. Inside one export, identical rows are real
// (two reports in the same minute), so each distinct row keeps the largest count any one file has.
function mergePhone(files) {
  const best = new Map();
  for (const file of files) {
    const counts = new Map();
    for (const r of parseCSV(fs.readFileSync(file, "utf8"))) {
      const key = [r.time, r.sweep_started, r.kind, r.address, r.name, r.rssi_dbm, r.status, r.notes].join("|");
      const c = counts.get(key) || { row: r, n: 0, file: rel(file) };
      c.n++;
      counts.set(key, c);
    }
    for (const [k, c] of counts) if (!best.has(k) || best.get(k).n < c.n) best.set(k, c);
  }
  const out = [];
  for (const { row: r, n, file } of best.values())
    for (let i = 0; i < n; i++)
      out.push({
        t: r.time, sweep: r.sweep_started, room: r.room, kind: r.kind, name: r.name,
        addr: r.address, weight: +r.rule_weight || 0, risk: r.risk, rssi: +r.rssi_dbm || null,
        status: r.status, notes: r.notes, photos: r.photos, group: group(r.kind, r.name), file,
      });
  return out.sort((a, b) => (a.t < b.t ? -1 : a.t > b.t ? 1 : 0));
}

// ---------------------------------------------------------------- board telemetry
// Every DEV line across all sessions, by name: B (Bluetooth) or W (Wi-Fi), reports, and distinct masked
// addresses (telemetry.py's dev-xxxx masks are stable across sessions, so they can be counted together).
const boardNames = new Map(), boardGroups = new Map();
function session(file) {
  const lines = fs.readFileSync(file, "utf8").split("\n").filter(Boolean).map((l) => JSON.parse(l));
  const s = {
    file: rel(file), board: lines[0]?.board || "?", start: null, end: null,
    health: [], links: [], minutes: [], restarts: 0, frames: 0, info: null, devices: 0, names: {},
  };
  const perMin = new Map();
  const all = new Set();
  let lastUp = null;
  for (const o of lines) {
    s.start ??= o.t; s.end = o.t;
    if (o.frame) { s.frames++; continue; }
    if (o.ev) { if (o.ev === "link") s.links.push([o.t, o.text]); continue; }
    const L = o.line || "";
    if (L.startsWith("HEALTH")) {
      const kv = Object.fromEntries(L.split(" ").slice(1).map((p) => p.split("=")));
      const up = parseInt(kv.up);
      if (lastUp !== null && up < lastUp) s.restarts++;   // uptime fell = the board rebooted
      lastUp = up;
      s.health.push([o.t, up, +kv.heap, +kv.min, +kv.big]);
    } else if (L.startsWith("INFO,")) s.info = L;
    else if (L.startsWith("DEV,")) {
      const f = L.split(",");
      const m = Math.floor(o.t / 60) * 60;
      if (!perMin.has(m)) perMin.set(m, { W: new Set(), B: new Set() });
      perMin.get(m)[f[2] === "W" ? "W" : "B"].add(f[1]);
      all.add(f[1]);
      const name = (f[6] || "").replace(/�/g, "").trim();
      s.names[name] = (s.names[name] || 0) + 1;
      const k = `${f[2] === "W" ? "W" : "B"}|${name}`;
      if (!boardNames.has(k)) boardNames.set(k, { name, kind: f[2] === "W" ? "W" : "B", reports: 0, addrs: new Set() });
      const v = boardNames.get(k); v.reports++; v.addrs.add(f[1]);
      const g = f[2] === "W" ? "wifi" : group("ble", name);   // Wi-Fi vendors, or the phone log's tracker groups
      if (!boardGroups.has(g)) boardGroups.set(g, { key: g, reports: 0, addrs: new Set() });
      const G = boardGroups.get(g); G.reports++; G.addrs.add(f[1]);
    }
  }
  s.minutes = [...perMin].sort((a, b) => a[0] - b[0]).map(([m, v]) => [m, v.W.size, v.B.size]);
  s.devices = all.size;
  return s;
}

// ---------------------------------------------------------------- thermal runs
function thermalRun(dir) {
  const fr = path.join(dir, "frames.csv"), de = path.join(dir, "detections.csv");
  if (!fs.existsSync(fr) || !fs.existsSync(de)) return null;
  const frames = fs.readFileSync(fr, "utf8").split("\n").filter(Boolean).slice(1).map((l) => {
    const p = l.split(",");
    return { t: +p[0], px: p.slice(2).map(Number) };
  });
  const dets = parseCSV(fs.readFileSync(de, "utf8"));
  const hits = { R: [], A: [], S: [] };
  for (const d of dets) for (const k of ["R", "A", "S"])
    if (d[`${k}_hit`] === "1") hits[k].push([+d.t_s, +d[`${k}_x`], +d[`${k}_y`], +d[`${k}_dC`]]);
  // The frame to show: the middle of R's longest streak (hits < 1.5 s apart, spot moving ≤ 2 px),
  // because a single high-contrast hit is often a hand or the frame edge; else the warmest frame.
  let pick = null, spot = null;
  if (hits.R.length) {
    let run = [hits.R[0]], longest = run;
    for (const h of hits.R.slice(1)) {
      const p = run.at(-1);
      if (h[0] - p[0] < 1.5 && Math.abs(h[1] - p[1]) <= 2 && Math.abs(h[2] - p[2]) <= 2) run.push(h);
      else run = [h];
      if (run.length > longest.length) longest = run;
    }
    const best = longest[Math.floor(longest.length / 2)];
    pick = frames.reduce((a, b) => (Math.abs(b.t - best[0]) < Math.abs(a.t - best[0]) ? b : a));
    spot = [best[1], best[2], best[3]];
  } else pick = frames.reduce((a, b) => (Math.max(...b.px) > Math.max(...a.px) ? b : a));
  const readme = path.join(path.dirname(dir), "README.md");
  return {
    run: path.basename(dir), dir: rel(dir), frames: frames.length,
    duration: frames.length ? frames.at(-1).t - frames[0].t : 0, hits,
    frame: { t: pick.t, px: pick.px.map((v) => Math.round(v * 10) / 10), spot },
    readme: fs.existsSync(readme) ? rel(readme) : null,
  };
}

// ---------------------------------------------------------------- main
const tele = path.join(ROOT, "data", "telemetry");
const phoneFiles = [], sessFiles = [];
for (const d of ls(tele)) for (const f of ls(path.join(tele, d))) {
  const p = path.join(tele, d, f);
  if (/^iris-log-.*\.csv$/.test(f)) phoneFiles.push(p);
  else if (f.endsWith(".ndjson")) sessFiles.push(p);
}
const thermDir = path.join(ROOT, "data", "thermal_runs");
const thermal = ls(thermDir).map((d) => path.join(thermDir, d))
  .filter((p) => fs.statSync(p).isDirectory()).map(thermalRun).filter(Boolean);

const data = {
  built: new Date().toISOString(),
  commit: process.env.VERCEL_GIT_COMMIT_SHA?.slice(0, 7) || null,
  phone: { files: phoneFiles.map(rel), entries: mergePhone(phoneFiles) },
  sessions: sessFiles.map(session),
  // after sessions: session() fills boardNames
  board: {
    groups: [...boardGroups.values()].map((G) => ({
      key: G.key, reports: G.reports, devices: G.addrs.size,
      names: [...boardNames.values()].filter((v) => (v.kind === "W" ? "wifi" : group("ble", v.name)) === G.key)
        .map((v) => ({ name: v.name, reports: v.reports, devices: v.addrs.size })).sort((a, b) => b.devices - a.devices || b.reports - a.reports),
    })).sort((a, b) => b.devices - a.devices),
  },
  // bench runs where no detector held a spot (2026-11-03 vendor_check) aren't shown (Raul, 2026-12-07)
  thermal: thermal.filter((r) => r.hits.R.length + r.hits.A.length + r.hits.S.length > 0),
};
fs.mkdirSync(path.dirname(OUT), { recursive: true });
fs.writeFileSync(OUT, JSON.stringify(data));
console.log(`data.json: ${data.phone.entries.length} phone entries from ${phoneFiles.length} export(s), ` +
  `${data.sessions.length} board session(s), ${data.thermal.length} thermal run(s), ${(fs.statSync(OUT).size / 1024).toFixed(0)} kB`);
