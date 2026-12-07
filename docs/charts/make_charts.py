#!/usr/bin/env python3
"""Three slide-ready charts (1920x1080 PNG: A_cameras, B_triage, C_locate) from Phygital bench tests, for the final presentation.

Why (2026-12-06): the presentation needs evidence, and the numbers are spread over
data/recordings, data/thermal_runs, docs/HARDWARE.md and CHANGELOG.md. Every value is
either parsed from a recording here or copied from the doc that recorded it (source in
each slide's footer). Run: python3 docs/charts/make_charts.py  (needs matplotlib, numpy)

Look: the team's Figma deck ("12/2 Presentation", Section 1, e.g. "Testing · Plan"):
background #0f1613, cards #18221d with 32 px corners, Mona Sans (docs/charts/fonts, OFL),
cream text #f2f1e9, pink highlight #e4557f on the key phrase, and the deck's sensor tag
colours (Wi-Fi #7fb0e3, Bluetooth #ac9be8, Heat #ec8a62). The tag colours are pastel and
fail the dataviz skill's lightness/chroma bands, but pass CVD and normal-vision separation
and 3:1 contrast on the card; every series is labelled directly, so colour never carries
meaning alone.
"""
import csv, re
from pathlib import Path
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib import font_manager
from matplotlib.patches import FancyBboxPatch

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent
REC = ROOT / "data/recordings/2026-11-30"

for ttf in (OUT / "fonts").glob("*.ttf"):
    font_manager.fontManager.addfont(str(ttf))

BG, CARD, CREAM = "#0f1613", "#18221d", "#f2f1e9"
MUTED = (242 / 255, 241 / 255, 233 / 255, 0.6)
FAINT = (1, 1, 1, 0.10)
PINK, WIFI, BT, HEAT, SAGE, PAPER = "#e4557f", "#7fb0e3", "#ac9be8", "#ec8a62", "#b9c7a8", "#e6e0d2"
W, H, DPI = 1920, 1080, 120
PX = 72 / DPI  # one slide pixel in points

plt.rcParams.update({
    "font.family": "Mona Sans", "font.size": 22 * PX, "text.color": CREAM,
    "axes.facecolor": "none", "axes.edgecolor": (1, 1, 1, 0.3), "axes.labelcolor": MUTED,
    "xtick.color": MUTED, "ytick.color": MUTED, "xtick.labelsize": 22 * PX, "ytick.labelsize": 22 * PX,
    "axes.labelsize": 22 * PX, "axes.spines.top": False, "axes.spines.right": False,
    "axes.spines.left": False, "axes.grid": True, "grid.color": FAINT, "grid.linewidth": 1,
    "axes.axisbelow": True, "xtick.major.size": 0, "ytick.major.size": 0,
    "xtick.major.pad": 10, "ytick.major.pad": 12, "figure.dpi": DPI,
})

def fx(x): return x / W
def fy(y): return 1 - y / H   # slide pixels from the top -> figure fraction


def slide(card=(56, 300, 1808, 640)):
    """A deck-style slide: grained background, one rounded card, axes inside the card."""
    f = plt.figure(figsize=(W / DPI, H / DPI), facecolor=BG)
    bg = f.add_axes([0, 0, 1, 1]); bg.set_axis_off()
    rng = np.random.default_rng(7)   # the deck's faint grain
    bg.imshow(rng.normal(0, 1, (270, 480)), cmap="gray", alpha=0.035, extent=[0, 1, 0, 1], aspect="auto")
    bg.set_xlim(0, 1); bg.set_ylim(0, 1)
    x, y, w, h = card
    bg.add_patch(FancyBboxPatch((fx(x), fy(y + h)), fx(w), h / H, boxstyle=f"round,pad=0,rounding_size={32 / W}",
                                transform=f.transFigure, facecolor=CARD, edgecolor="none", mutation_aspect=W / H))
    ax = f.add_axes([fx(x + 150), fy(y + h - 90), fx(w - 230), (h - 200) / H])   # top clears the tag pill
    return f, ax, bg


def pill(f, x, y, text, size=22, fg="#14201a", bg=PAPER):
    """The deck's pills (Room tests, tags): text on a rounded light fill, top-left at slide px."""
    f.text(fx(x + 18), fy(y + 8), text, fontsize=size * PX, color=fg, va="top",
           bbox=dict(boxstyle="round,pad=0.45,rounding_size=0.9", facecolor=bg, edgecolor="none"))


def title(f, parts, subtitle):
    """Title at the deck's spot (52 px, 64 px Mona Sans); a (text, True) part gets the pink highlight."""
    r = f.canvas.get_renderer()
    x = fx(52)
    for text, hl in parts:
        # the deck's highlight: a tight pink box (~6 px around the glyphs, 8 px corners)
        kw = dict(bbox=dict(boxstyle="round,pad=0.1,rounding_size=0.12", facecolor=PINK, edgecolor="none")) if hl else {}
        t = f.text(x + (fx(6) if hl else 0), fy(150), text, fontsize=64 * PX, color=CREAM, va="baseline", **kw)
        x = f.transFigure.inverted().transform(t.get_window_extent(r).get_points())[1][0] + (fx(6) if hl else 0)
    f.text(fx(54), fy(218), subtitle, fontsize=28 * PX, color=MUTED, va="baseline")


def finish(f, name, source):
    f.text(fx(50), fy(1004), "MDE Fall Studio  2026", fontsize=14 * PX, fontweight="semibold", color="white")
    f.text(fx(50), fy(1026), "Raul, Aaron, Lily", fontsize=14 * PX, color="white")
    f.text(fx(1870), fy(1026), "Source: " + source, fontsize=13 * PX, color=(1, 1, 1, 0.35), ha="right")
    f.savefig(OUT / name, facecolor=BG)
    plt.close(f)
    print("wrote", name)


def end_label(ax, x, y, text, dy=0):
    ax.annotate(text, (x, y), xytext=(14, dy), textcoords="offset points", va="center", fontsize=24 * PX, color=CREAM)


def feat(run, mac):
    """(seconds from run start, kB heard per s, receipts per s) per 5 s FEAT report."""
    lines = (REC / run / "board.log").read_text(errors="ignore").splitlines()
    hms = lambda s: int(s[0:2]) * 3600 + int(s[3:5]) * 60 + int(s[6:8])
    t0, out = hms(lines[0]), []
    for l in lines:
        m = re.match(r"(\d\d:\d\d:\d\d)\s+FEAT," + re.escape(mac) + r",(.*)", l)
        if m:
            ch, rssi, fr, by, nul, big, dw, win, acks, bas = map(int, m[2].split(","))
            out.append((hms(m[1]) - t0, by / win, (acks + bas) / (win / 1000)))
    return out


# Three consolidated slides (2026-12-06, Aaron: "can we consolidate it"): the seven single
# charts became three slides, one claim each, with the evidence as cards side by side:
#   A. Iris finds hidden cameras (Blink traffic, TK receipts, thermal spot)
#   B. Iris flags what matters (lead triage, Meta glasses in every state)
#   C. Iris guides you to it (distance curve, antenna mount)
TOP, CH = 280, 690   # cards' top edge and height (slide px)


def base():
    f = plt.figure(figsize=(W / DPI, H / DPI), facecolor=BG)
    bg = f.add_axes([0, 0, 1, 1]); bg.set_axis_off()
    rng = np.random.default_rng(7)
    bg.imshow(rng.normal(0, 1, (270, 480)), cmap="gray", alpha=0.035, extent=[0, 1, 0, 1], aspect="auto")
    bg.set_xlim(0, 1); bg.set_ylim(0, 1)
    return f, bg


def card(f, bg, x, w, head, tags, left=110, right=40, bottom=100):
    """One rounded card with a heading and tag pills; returns axes inside it (slide px margins)."""
    y, h = TOP, CH
    bg.add_patch(FancyBboxPatch((fx(x), fy(y + h)), fx(w), h / H, boxstyle=f"round,pad=0,rounding_size={32 / W}",
                                transform=f.transFigure, facecolor=CARD, edgecolor="none", mutation_aspect=W / H))
    f.text(fx(x + 36), fy(y + 62), head, fontsize=30 * PX, color=CREAM, fontweight="semibold", va="baseline")
    px = x + 36
    for t, c in tags:
        pill(f, px - 18, y + 86, t, size=20, bg=c)
        px += 13 * len(t) + 36
    return f.add_axes([fx(x + left), fy(y + h - bottom), fx(w - left - right), (h - bottom - 190) / H])


def lab(ax, size=20):
    ax.tick_params(labelsize=size * PX)
    ax.xaxis.label.set_size(size * PX); ax.yaxis.label.set_size(size * PX)


# Why (2026-12-06, Aaron: "show data that actually shows that our device can find things"):
# the slides are now built on outcomes, not signal plots. Counts are 5 s reports from the
# board's own logs (data/recordings/2026-11-30/*/board.log), where the target was listed as a
# lead; idle cameras are left to the footnote because their listings come from one wake-up
# burst held 60 s, not from steady detection.

def hits(run, mac, until=None):
    """(reports where mac was listed as [VENDOR]/[TAG], reports) for one recorded run."""
    L = (REC / run / "board.log").read_text(errors="ignore").splitlines()
    reps = [l[:8] for l in L if "--- WiFi ---" in l and (until is None or l[:8] <= until)]
    listed = {l[:8] for l in L if mac in l and ("[VENDOR]" in l or "[TAG]" in l)}
    return sum(t in listed for t in reps), len(reps)


# A. Found it: every streaming camera and the glasses -------------------------------------------
TK, BLINK, META = "00:00:00:13:4A:AE", "3C:A0:70:2D:C3:EE", "56:83:7B:20:02:BD"
rows = [  # (label, group, (hit, of), colour)
    ("Spy camera, live view (run 1)", "cam", hits("A_tk_live_1m_r1", TK), WIFI),
    ("Spy camera, live view (run 2)", "cam", hits("A_tk_live_1m_r2", TK), WIFI),
    ("Blink camera, recording motion", "cam", hits("A_blink_motion_1m_r1", BLINK), WIFI),
    ("Blink camera, live view", "cam", hits("A_blink_live_1m_r1", BLINK), WIFI),
    ("Meta glasses, in closed case", "gl", hits("F_glasses_case_1m_r1", META), BT),
    ("Meta glasses, worn", "gl", hits("F_glasses_worn_idle_1m_r1", META), BT),
    ("Meta glasses, taking photos", "gl", hits("F_glasses_photo_1m_r1", META), BT),
    ("Meta glasses, recording video", "gl", hits("F_glasses_video_1m_r1", META), BT),
    ("Meta glasses, lying out ~5 m", "gl", hits("F_glasses_worn_idle_far_r1", META), BT),
    # next room: heard live until ~15:15:09 (runs.csv), so count only reports up to then
    ("Meta glasses, in the next room", "gl", (hits("F_glasses_away_r1", META, "15:15:09")[0], 25), BT),
]
off_hit, off_n = hits("A_both_off_r1", TK)[0] + hits("A_both_off_r1", BLINK)[0], hits("A_both_off_r1", TK)[1]
f, bg = base()
title(f, [("Iris ", False), ("found", True), (" every camera and pair of glasses we tested", False)],
      "Each run is 2 minutes; the device reports every 5 s. Bar = share of reports that flagged the device")
ax = card(f, bg, 56, 1808, "Flagged while running", [("Wi-Fi", WIFI), ("Bluetooth", BT)], left=470, right=470)
for i, (name, g, (h, n), c) in enumerate(rows):
    y = len(rows) - 1 - i
    ax.barh(y, 1, color=(1, 1, 1, 0.05), height=0.62)
    ax.barh(y, h / n, color=c, height=0.62)
    ax.text(1.015, y, f"{h} of {n}", va="center", fontsize=24 * PX, color=CREAM)
ax.set_yticks(range(len(rows))); ax.set_yticklabels([r[0] for r in reversed(rows)])
ax.tick_params(axis="y", labelcolor=CREAM, labelsize=21 * PX)
ax.set_xlim(0, 1); ax.set_ylim(-0.6, len(rows) - 0.4); ax.grid(False)
ax.set_xticks([0, 0.5, 1]); ax.set_xticklabels(["0%", "50%", "100%"]); lab(ax)
# the false-alarm check, on the right of the card
xr = 56 + 1808 - 290
f.text(fx(xr), fy(TOP + 330), f"{off_hit}", fontsize=110 * PX, color=CREAM)
f.text(fx(xr), fy(TOP + 380), "camera alerts with", fontsize=22 * PX, color=MUTED)
f.text(fx(xr), fy(TOP + 410), "both cameras unplugged", fontsize=22 * PX, color=MUTED)
f.text(fx(xr), fy(TOP + 440), f"({off_n} reports)", fontsize=22 * PX, color=MUTED)
finish(f, "A_found.png", "board logs, data/recordings/2026-11-30 (1 m unless noted). Idle cameras send almost nothing and were caught only on wake-up bursts.")

# B. Trackers picked out of a busy room ------------------------------------------------------------
# The baseline run (both cameras off) in the studio: every Bluetooth tag the board classified.
# "Away" is the tag's own owner-state bit (AirGuard rules); Tile/Google tags don't advertise one.
tags = {}
for l in (REC / "A_both_off_r1/board.log").read_text(errors="ignore").splitlines():
    m = re.match(r"\S+\s+\[TAG\] (\S+)\s+(.+?)\s+-?\d+ dBm.*?(<-- TRACKER)?$", l)
    if m: tags[m[1]] = (re.sub(r"\s+", " ", m[2]).strip(), bool(m[3]))
groups = [("AirTag away from owner", lambda k, s: s and k.startswith("AirTag"), BT),
          ("Find My item away", lambda k, s: s and k.startswith("Find My"), BT),
          ("Tile / Google tag", lambda k, s: s and (k.startswith("Tile") or k.startswith("Google")), BT),
          ("Near its owner: not flagged", lambda k, s: not s, PAPER)]
cnt = [(g, sum(1 for k, s in tags.values() if fn(k, s) and not k.startswith("Meta")), c) for g, fn, c in groups]
flagged = sum(n for g, n, c in cnt[:3]); total = sum(n for g, n, c in cnt)
f, bg = base()
title(f, [("Iris picks out ", False), (f"{flagged} trackers", True), (f" from {total} nearby tags", False)],
      "A busy studio, 2 minutes: every Bluetooth tag the device heard, and which ones it flagged")
ax = card(f, bg, 56, 1808, "Every tag heard, one dot each", [("Bluetooth", BT)], left=60, right=60, bottom=200)
ax.set_axis_off()
cols = 11; i = 0
for g, n, c in cnt:
    for _ in range(n):
        r, q = divmod(i, cols)
        ax.add_patch(plt.Circle((q, -r), 0.36, color=c, alpha=1 if c != PAPER else 0.45)); i += 1
ax.set_xlim(-0.6, 17.1); ax.set_ylim(-(total // cols) - 0.6, 0.6); ax.set_aspect("equal")
yl = 0
for g, n, c in cnt:
    pill(f, 56 + 60 + 1100, TOP + 210 + yl, f"{n}  {g}", size=24, bg=c); yl += 70
f.text(fx(116), fy(TOP + CH - 60), "Flagged = the tag reports it is away from its owner, or the tag (Tile, Google) does not say. "
       "These were other people's tags, so a flag is a lead to check, not proof.", fontsize=20 * PX, color=MUTED)
finish(f, "B_trackers.png", "board log, data/recordings/2026-11-30/A_both_off_r1 (AirGuard rules). Our own AirTag away was found on 2026-11-07 at −92 dBm.")

# C. Then it shows you where --------------------------------------------------------------------
f, bg = base()
title(f, [("Then Iris shows you ", False), ("where", True), (" it is", False)],
      "Signal strength leads you closer, and the thermal camera points at the warm device")
ax = card(f, bg, 56, 1080, "Stronger as you get closer", [("Wi-Fi", WIFI)], left=130, right=60)
d, r = [1, 2, 3, 5.5], [-52, -53, -56, -61]
ax.plot(d, r, color=WIFI, lw=3, marker="o", ms=11, mec=CARD, mew=2)
for x, y in zip(d, r):
    ax.annotate(f"−{-y} dBm", (x, y), xytext=(0, 16), textcoords="offset points", ha="center", fontsize=24 * PX)
ax.set_xlim(0, 6.5); ax.set_ylim(-70, -45)
ax.set_xlabel("Distance to the spy camera (m)"); ax.set_ylabel("Signal strength (dBm)"); lab(ax)

x0, w0 = 1160, 704
bg.add_patch(FancyBboxPatch((fx(x0), fy(TOP + CH)), fx(w0), CH / H, boxstyle=f"round,pad=0,rounding_size={32 / W}",
                            transform=f.transFigure, facecolor=CARD, edgecolor="none", mutation_aspect=W / H))
f.text(fx(x0 + 36), fy(TOP + 62), "The camera shows as a warm spot", fontsize=30 * PX, color=CREAM, fontweight="semibold")
pill(f, x0 + 18, TOP + 86, "Heat", size=20, bg=HEAT)
tdir = ROOT / "data/thermal_runs/2026-11-03_camera_closeup"
frames = list(csv.DictReader(open(tdir / "frames.csv")))
fr = min(frames, key=lambda r: abs(float(r["t_s"]) - 145.0))
dets = list(csv.DictReader(open(tdir / "detections.csv")))
det = min((d for d in dets if d["R_hit"] == "1"), key=lambda d: abs(float(d["t_s"]) - float(fr["t_s"])))
img = [[float(fr[f"p{y * 32 + x}"]) for x in range(32)] for y in range(24)]
ih = 290; iw = ih * 32 / 24
ax = f.add_axes([fx(x0 + 36), fy(TOP + 170 + ih), fx(iw), ih / H])
im = ax.imshow(img, cmap="inferno", interpolation="nearest")
ax.add_patch(plt.Circle((float(det["R_x"]), float(det["R_y"])), 3, fill=False, color=CREAM, lw=2.5))
ax.set_xticks([]); ax.set_yticks([]); ax.grid(False)
for s in ax.spines.values(): s.set_visible(False)
cb = f.colorbar(im, cax=f.add_axes([fx(x0 + 36 + iw + 14), fy(TOP + 170 + ih), fx(12), ih / H]))
cb.outline.set_visible(False); cb.ax.tick_params(colors=MUTED, labelsize=18 * PX); cb.set_label("°C", color=MUTED, size=18 * PX)
f.text(fx(x0 + 36), fy(TOP + 560), f"+{float(det['R_dC']):.1f} °C", fontsize=56 * PX, color=CREAM)
f.text(fx(x0 + 36), fy(TOP + 595), "warmer than around it", fontsize=22 * PX, color=MUTED)
f.text(fx(x0 + 360), fy(TOP + 560), "5.5 s", fontsize=56 * PX, color=CREAM)
f.text(fx(x0 + 360), fy(TOP + 595), "spot held by our rule", fontsize=22 * PX, color=MUTED)
f.text(fx(x0 + 36), fy(TOP + 645), "Spy camera 20–30 cm away", fontsize=21 * PX, color=MUTED)
finish(f, "C_where.png", "docs/HARDWARE.md distance curve 2026-11-20 (TK camera, live view, one room); data/thermal_runs/2026-11-03_camera_closeup (MLX90640).")
