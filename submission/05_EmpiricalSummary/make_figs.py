#!/usr/bin/env python3
"""Figures for 05_EmpiricalSummary (STU 1231 P3, Sec4, Iris), light print style.

Every number is parsed from a recording in this repo or copied from the doc/CHANGELOG entry
that recorded it (noted next to each value). Run from the repo root:
    python3 submission/05_EmpiricalSummary/make_figs.py
Needs matplotlib + numpy. data/recordings/ is local only (unmasked third-party addresses);
the counts it gives are the same ones shown in docs/charts/A_found.png and B_trackers.png.
"""
import csv, json, re
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib import font_manager

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent / "figs"
OUT.mkdir(exist_ok=True)
REC = ROOT / "data/recordings/2026-11-30"
for ttf in (ROOT / "docs/charts/fonts").glob("*.ttf"):
    font_manager.fontManager.addfont(str(ttf))

INK, MUTED, GRID = "#14201a", "#5b665f", "#e3e6e1"
WIFI, BT, HEAT, GREY, PINK = "#2f6fb3", "#7257c9", "#c8582b", "#b8bdb6", "#c23a62"
plt.rcParams.update({
    "font.family": "Mona Sans", "font.size": 8.5, "text.color": INK, "axes.labelcolor": MUTED,
    "xtick.color": MUTED, "ytick.color": MUTED, "axes.edgecolor": GREY,
    "axes.spines.top": False, "axes.spines.right": False, "axes.grid": True, "grid.color": GRID,
    "grid.linewidth": 0.6, "axes.axisbelow": True, "xtick.major.size": 0, "ytick.major.size": 0,
    "savefig.dpi": 300, "savefig.bbox": "tight", "savefig.pad_inches": 0.04,
})
TK, BLINK, META = "00:00:00:13:4A:AE", "3C:A0:70:2D:C3:EE", "56:83:7B:20:02:BD"


def hits(run, mac, until=None):
    """(5 s reports that listed mac as a lead, all reports) in one recorded run.

    Counted per report: the lines after a '--- WiFi ---' header belong to that report. (2026-12-12: the
    deck's make_charts.py matched by timestamp, which credits a report that shares its second with the
    next one; this per-report count matches 07_Archive/05_Empirical_Data/reports.csv.)"""
    n = hit = 0; cur = False
    for l in (REC / run / "board.log").read_text(errors="ignore").splitlines():
        if until is not None and l[:8] > until:
            break
        if "--- WiFi ---" in l:
            hit += cur; n += 1; cur = False
        elif n and mac in l and ("[VENDOR]" in l or "[TAG]" in l):
            cur = True
    return hit + cur, n


# Fig 1: detection per 5 s report --------------------------------------------------------------
rows = [
    ("Spy camera (TK), live view, run 1", hits("A_tk_live_1m_r1", TK), WIFI),
    ("Spy camera (TK), live view, run 2", hits("A_tk_live_1m_r2", TK), WIFI),
    ("Blink camera, recording motion", hits("A_blink_motion_1m_r1", BLINK), WIFI),
    ("Blink camera, live view", hits("A_blink_live_1m_r1", BLINK), WIFI),
    ("Meta glasses, closed case, 1 m", hits("F_glasses_case_1m_r1", META), BT),
    ("Meta glasses, worn, 1 m", hits("F_glasses_worn_idle_1m_r1", META), BT),
    ("Meta glasses, taking photos", hits("F_glasses_photo_1m_r1", META), BT),
    ("Meta glasses, recording video", hits("F_glasses_video_1m_r1", META), BT),
    ("Meta glasses, lying out, ~5 m", hits("F_glasses_worn_idle_far_r1", META), BT),
    # next room: adverts stopped at ~15:15:09 (runs.csv), so only reports up to then count
    ("Meta glasses, next room", (hits("F_glasses_away_r1", META, "15:15:09")[0], 25), BT),
]
off = hits("A_both_off_r1", TK)[0] + hits("A_both_off_r1", BLINK)[0], hits("A_both_off_r1", TK)[1]
fig, ax = plt.subplots(figsize=(6.6, 2.75))
for i, (name, (h, n), c) in enumerate(rows):
    y = len(rows) - 1 - i
    ax.barh(y, 1, color="#f1f2ef", height=0.66)
    ax.barh(y, h / n, color=c, height=0.66)
    ax.text(1.015, y, f"{h}/{n}", va="center", fontsize=8, color=INK)
ax.set_yticks(range(len(rows)))
ax.set_yticklabels([r[0] for r in reversed(rows)], color=INK)
ax.set_xlim(0, 1); ax.set_ylim(-0.6, len(rows) - 0.4); ax.grid(False)
ax.set_xticks([0, .5, 1]); ax.set_xticklabels(["0%", "50%", "100%"])
ax.spines["left"].set_visible(False)
ax.text(1.13, 7.6, f"{off[0]}", fontsize=26, color=INK, transform=ax.transData)
ax.text(1.13, 6.3, f"camera alerts with both\ncameras unplugged\n({off[1]} reports, baseline)",
        fontsize=7.5, color=MUTED, va="top")
ax.text(1.13, 2.9, "Wi-Fi", color=WIFI, fontsize=8, fontweight="semibold")
ax.text(1.13, 2.0, "Bluetooth", color=BT, fontsize=8, fontweight="semibold")
fig.savefig(OUT / "fig1_detection.png"); plt.close(fig)
print("fig1", rows, off)

# Fig 2: trackers in the busy studio baseline ---------------------------------------------------
tags = {}
for l in (REC / "A_both_off_r1/board.log").read_text(errors="ignore").splitlines():
    m = re.match(r"\S+\s+\[TAG\] (\S+)\s+(.+?)\s+-?\d+ dBm.*?(<-- TRACKER)?$", l)
    if m: tags[m[1]] = (re.sub(r"\s+", " ", m[2]).strip(), bool(m[3]))
groups = [("AirTag away from owner", lambda k, s: s and k.startswith("AirTag"), BT),
          ("Find My item away", lambda k, s: s and k.startswith("Find My"), BT),
          ("Tile / Google tag (no owner bit)", lambda k, s: s and (k.startswith("Tile") or k.startswith("Google")), BT),
          ("Near its owner: not flagged", lambda k, s: not s, GREY)]
cnt = [(g, sum(1 for k, s in tags.values() if fn(k, s) and not k.startswith("Meta")), c) for g, fn, c in groups]
fig, ax = plt.subplots(figsize=(3.2, 1.55))
for i, (g, n, c) in enumerate(cnt):
    y = len(cnt) - 1 - i
    ax.barh(y, n, color=c, height=0.62)
    ax.text(n + 0.4, y, str(n), va="center", fontsize=8)
ax.set_yticks(range(len(cnt))); ax.set_yticklabels([g for g, n, c in reversed(cnt)], color=INK)
ax.set_xlabel("Bluetooth tags heard in 2 min"); ax.set_xlim(0, 24); ax.grid(axis="y", visible=False)
ax.spines["left"].set_visible(False)
fig.savefig(OUT / "fig2_trackers.png"); plt.close(fig)
print("fig2", cnt)

# Fig 3a: distance curve on the final antenna mount (docs/HARDWARE.md, 2026-11-20) ---------------
d, r = np.array([1, 2, 3, 5.5]), np.array([-52, -53, -56, -61])
n_fit = -np.polyfit(np.log10(d), r, 1)[0] / 10
p0 = np.polyfit(np.log10(d), r, 1)[1]
fig, ax = plt.subplots(figsize=(3.2, 2.1))
xs = np.linspace(0.8, 6, 50)
ax.plot(xs, p0 - 10 * n_fit * np.log10(xs), color=WIFI, lw=1, ls="--", alpha=0.6)
ax.plot(d, r, "o", color=WIFI, ms=5)
for x, y in zip(d, r):
    ax.annotate(f"{y} dBm".replace("-", "−"), (x, y), xytext=(0, 9), textcoords="offset points", ha="center", fontsize=7.5)
ax.text(3.3, -50.2, f"fit: {p0:.0f} dBm at 1 m".replace("-", "−") + f", n = {n_fit:.1f}", fontsize=7.5, color=MUTED)
ax.set_xlim(0, 6.3); ax.set_ylim(-66, -48)
ax.set_xlabel("Distance to the spy camera (m)"); ax.set_ylabel("Received signal (dBm)")
fig.savefig(OUT / "fig3a_distance.png"); plt.close(fig)
print("fig3a fit", p0, n_fit)

# Fig 3b: thermal frame with the R rule's spot (data/thermal_runs/2026-11-03_camera_closeup) -----
tdir = ROOT / "data/thermal_runs/2026-11-03_camera_closeup"
frames = list(csv.DictReader(open(tdir / "frames.csv")))
fr = min(frames, key=lambda q: abs(float(q["t_s"]) - 145.0))
dets = list(csv.DictReader(open(tdir / "detections.csv")))
det = min((q for q in dets if q["R_hit"] == "1"), key=lambda q: abs(float(q["t_s"]) - float(fr["t_s"])))
img = [[float(fr[f"p{y * 32 + x}"]) for x in range(32)] for y in range(24)]
fig, ax = plt.subplots(figsize=(3.0, 2.1))
im = ax.imshow(img, cmap="inferno", interpolation="nearest")
ax.add_patch(plt.Circle((float(det["R_x"]), float(det["R_y"])), 3, fill=False, color="white", lw=1.5))
ax.set_xticks([]); ax.set_yticks([]); ax.grid(False)
for s in ax.spines.values(): s.set_visible(False)
cb = fig.colorbar(im, ax=ax, fraction=0.035, pad=0.02); cb.outline.set_visible(False)
cb.set_label("°C", color=MUTED); cb.ax.tick_params(labelsize=7)
fig.savefig(OUT / "fig3b_thermal.png"); plt.close(fig)
print("fig3b", fr["t_s"], det["R_dC"], det["R_x"], det["R_y"])

# Fig 4: reliability. (a) crash tests, CHANGELOG 2026-12-04 and 2026-12-06; (b) 12-06 session --
tests = [  # (label, minutes, crashed?)
    ("Scan + link, hopping, Thermal open", 2.5, True),
    ("Scan bursts 1 s / 3 s", 5.3, True),
    ("Hopping, Thermal closed", 12.75, True),
    ("Build A: prefer Bluetooth", 1.85, True),
    ("Build B: slow hopping", 1.55, True),
    ("Wi-Fi parked on channel 6", 20, False),
    ("Tracker scan off", 23, False),
]
T0 = None; up, heap, tt = [], [], []
linked, sweeps = [], []
for l in open(ROOT / "data/telemetry/20261206/alpha-2115.ndjson"):
    q = json.loads(l); T0 = T0 or q["t"]; s = q.get("line", "")
    if s.startswith("HEALTH"):
        tt.append((q["t"] - T0) / 60)
        heap.append(int(s.split("heap=")[1].split()[0]) / 1024)
        up.append(int(s.split("up=")[1].split("s")[0]))
    if s.startswith("PHONE connected"): linked.append([(q["t"] - T0) / 60, None])
    if s.startswith("PHONE disconnected") and linked: linked[-1][1] = (q["t"] - T0) / 60
end = tt[-1]
restarts = sum(1 for a, b in zip(up, up[1:]) if b < a)
fix_min = end
fig, (a1, a2) = plt.subplots(1, 2, figsize=(6.8, 2.2), gridspec_kw=dict(width_ratios=[1.15, 1], wspace=0.55))
labs = [t[0] for t in tests] + ["Fix on main: no scan while linked"]
vals = [t[1] for t in tests] + [fix_min]
cols = [PINK if t[2] else GREY for t in tests] + [WIFI]
for i, (v, c) in enumerate(zip(vals, cols)):
    y = len(vals) - 1 - i
    a1.barh(y, v, color=c, height=0.62)
    txt = ("crash after 1–2.5 min" if i == 0 else f"crash after {v:.0f} min" if v >= 2 else f"crash after {v*60:.0f} s") \
        if c == PINK else f"no crash in {v:.0f} min"
    a1.text(v + 0.8, y, txt, va="center", fontsize=7)
a1.set_yticks(range(len(vals))); a1.set_yticklabels(list(reversed(labs)), color=INK, fontsize=7.5)
a1.set_xlim(0, 75); a1.set_xlabel("Minutes until crash or end of run"); a1.grid(axis="y", visible=False)
a1.spines["left"].set_visible(False)
for s, e in linked:
    a2.axvspan(s, e if e else end, color=WIFI, alpha=0.10, lw=0)
a2.plot(tt, heap, color=INK, lw=1)
a2.set_xlim(0, end); a2.set_ylim(0, 85)
a2.set_xlabel("Minutes into the 2026-12-06 session"); a2.set_ylabel("Free memory (kB)")
fig.savefig(OUT / "fig4_reliability.png"); plt.close(fig)
print("fig4 session min", end, "restarts", restarts, "heap min/max", min(heap), max(heap), "linked", linked)
