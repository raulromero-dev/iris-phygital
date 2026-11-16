"""Run thermal camera detectors on MLX90640 frames from Phygital.ino.

Three detectors look at each 32x24 frame:
  R  rule: small spot warmer than the ring around it, staying in place
  A  ADGFNet-Lite (github.com/kuaileBenbi/ADGFNet, MIT), trained on IRSTD-1K
  S  SPIRE (github.com/NIRIXIANG/SPIRE-IRSTD, no license: research use only),
     trained on SIRST4

Both models were trained on long-range infrared images (drones, ships), not
on 32x24 indoor frames, so treat their output as a first test.

Live (board on USB-C; close the Arduino Serial Monitor first):
    .venv/bin/python thermal/thermal_host.py --port /dev/cu.usbmodem101
Replay a recording:
    .venv/bin/python thermal/thermal_host.py --replay "~/Downloads/Cam on Test 11-2/thermal_frames.csv"

Live mode sends one line per frame back to the board:
    DET,<r>,<a>,<s>,<x>,<y>,<dC>
r/a/s are 1 when that detector has a spot that persisted, x/y the sensor
pixel of the best spot (-1 if none), dC its contrast in deg C.
"""

from __future__ import annotations

import argparse
import csv
import sys
import time
from collections import deque
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F

W, H = 32, 24
VENDOR = Path(__file__).resolve().parent / "vendor"
torch.set_grad_enabled(False)


@dataclass
class Spot:
    x: float
    y: float
    score: float  # detector confidence (rule: contrast in deg C)
    delta: float = 0.0  # spot minus surrounding ring, deg C
    size: int = 0  # pixels


# ---------------------------------------------------------------- helpers
def blobs(mask: np.ndarray) -> list[np.ndarray]:
    """Connected components (8-neighbour) of a boolean mask, as index arrays."""
    seen = np.zeros_like(mask, bool)
    out = []
    for y0, x0 in zip(*np.nonzero(mask)):
        if seen[y0, x0]:
            continue
        stack, pix = [(y0, x0)], []
        seen[y0, x0] = True
        while stack:
            y, x = stack.pop()
            pix.append((y, x))
            for dy in (-1, 0, 1):
                for dx in (-1, 0, 1):
                    yy, xx = y + dy, x + dx
                    if 0 <= yy < mask.shape[0] and 0 <= xx < mask.shape[1] and mask[yy, xx] and not seen[yy, xx]:
                        seen[yy, xx] = True
                        stack.append((yy, xx))
        out.append(np.array(pix))
    return out


def ring_delta(t: np.ndarray, x: float, y: float, r_in: int = 1, r_out: int = 3) -> float:
    """Peak temperature at (x, y) minus the median of a ring around it."""
    xi, yi = int(round(x)), int(round(y))
    ys, xs = np.mgrid[0:H, 0:W]
    d = np.maximum(abs(xs - xi), abs(ys - yi))
    core = t[d <= r_in]
    ring = t[(d > r_in + 1) & (d <= r_out + 1)]
    return float(core.max() - np.median(ring)) if ring.size else 0.0


CHESS = (np.add.outer(np.arange(H), np.arange(W)) % 2).astype(bool)


def chess_artifact(t: np.ndarray, x: float, y: float, max_split: float = 1.5) -> bool:
    """The sketch reads the MLX90640 in chess mode: two interleaved half-frames
    0.25 s apart. Anything that moves between them leaves a checkerboard, so
    the two halves disagree around the spot. A real one-pixel hot spot moves
    its half's 5x5 mean by only ~delta/13."""
    xi, yi = int(round(x)), int(round(y))
    win = np.s_[max(0, yi - 2):yi + 3, max(0, xi - 2):xi + 3]
    a, b = t[win][CHESS[win]], t[win][~CHESS[win]]
    return abs(a.mean() - b.mean()) > max_split


def on_border(x: float, y: float) -> bool:
    """Spot on the outermost pixels: may be the edge of something larger that
    continues out of view (rule T5)."""
    return round(x) in (0, W - 1) or round(y) in (0, H - 1)


def isolated(t: np.ndarray, x: float, y: float, min_delta: float) -> bool:
    """Local contrast measure (Chen et al. 2014): the spot must be warmer than
    the warmest of the 8 surrounding 3x3 blocks, so a warm patch inside a
    person, laptop or radiator doesn't count."""
    xi, yi = int(round(x)), int(round(y))
    blocks = []
    for dy in (-3, 0, 3):
        for dx in (-3, 0, 3):
            cy, cx = yi + dy, xi + dx
            if (dy or dx) and 0 <= cy < H and 0 <= cx < W:
                blocks.append(t[max(0, cy - 1):cy + 2, max(0, cx - 1):cx + 2].mean())
    return bool(blocks) and t[yi, xi] - max(blocks) >= min_delta


def vendor_import(repo: str, module: str, attr: str):
    """Import from a vendored repo. Both repos name their package `model`, so
    the cached top-level packages are dropped after each import."""
    sys.path.insert(0, str(VENDOR / repo))
    try:
        return getattr(__import__(module, fromlist=[attr]), attr)
    finally:
        sys.path.pop(0)
        for k in [k for k in sys.modules if k.split(".")[0] in ("model", "modules")]:
            del sys.modules[k]


def to_unit(t: np.ndarray) -> np.ndarray:
    """Scale a frame to 0..1 the way an 8-bit infrared image would look:
    robust min/max so one hot pixel doesn't flatten the rest."""
    lo, hi = np.percentile(t, 1), t.max()
    return np.clip((t - lo) / max(hi - lo, 0.5), 0, 1)


# ---------------------------------------------------------------- detectors
class RuleDetector:
    name = "R"

    def __init__(self, min_delta: float = 2.0, max_size: int = 12):
        self.min_delta, self.max_size = min_delta, max_size

    def __call__(self, t: np.ndarray) -> list[Spot]:
        # local background: median of the 7x7 window around each pixel
        pad = np.pad(t, 3, mode="edge")
        win = np.lib.stride_tricks.sliding_window_view(pad, (7, 7))
        bg = np.median(win, axis=(-2, -1))
        spots = []
        for pix in blobs(t - bg >= self.min_delta):
            if len(pix) > self.max_size:
                continue
            vals = t[pix[:, 0], pix[:, 1]]
            y, x = pix[vals.argmax()]
            d = ring_delta(t, x, y)
            if d >= self.min_delta and not on_border(x, y) and isolated(t, x, y, self.min_delta):
                spots.append(Spot(float(x), float(y), d, d, len(pix)))
        return spots


class AdgfDetector:
    """ADGFNet-Lite. Keeps full resolution; input is one normalized 8-bit
    grayscale channel (IRSTD-1K mean/std from the repo's utils.py)."""
    name = "A"
    MEAN, STD = 87.4661865234375, 39.71953201293945

    def __init__(self, scale: int = 8, thresh: float = 0.5):
        self.net = vendor_import("adgfnet", "model.ADGFNet.ADGFNet", "ADGFNetLite")().eval()
        sd = torch.load(VENDOR / "adgfnet/checkpoints/IRSTD-1K/ADGFNetLite.pth.tar",
                        map_location="cpu", weights_only=True)["state_dict"]
        self.net.load_state_dict({k.removeprefix("model."): v for k, v in sd.items()})
        self.scale, self.thresh = scale, thresh

    def __call__(self, t: np.ndarray) -> list[Spot]:
        img = (torch.from_numpy(to_unit(t) * 255).float() - self.MEAN) / self.STD
        img = F.interpolate(img[None, None], scale_factor=self.scale, mode="bilinear", align_corners=False)
        prob = torch.sigmoid(self.net(img))
        # back to sensor pixels: max over each scale x scale cell
        prob = F.max_pool2d(prob, self.scale)[0, 0].numpy()
        spots = []
        for pix in blobs(prob >= self.thresh):
            p = prob[pix[:, 0], pix[:, 1]]
            y, x = pix[p.argmax()]
            spots.append(Spot(float(x), float(y), float(p.max()), ring_delta(t, x, y), len(pix)))
        return spots


class SpireDetector:
    """SPIRE. Three-channel ImageNet-normalized input, heatmap at 1/4 size,
    peaks above 0.35 after 3x3 max-pool suppression (repo's evaluate.py)."""
    name = "S"

    def __init__(self, scale: int = 16, thresh: float = 0.35, max_targets: int = 8):
        self.net = vendor_import("spire", "model.spire_net", "SPIRENet")(base_channel=32, num_joints=1).eval()
        sd = torch.load(VENDOR / "spire/weights/SPIRE-SIRST4-512-epoch230-lr0.005.pth",
                        map_location="cpu", weights_only=True)["model"]
        self.net.load_state_dict(sd)
        self.scale, self.thresh, self.max_targets = scale, thresh, max_targets
        self.mean = torch.tensor([0.485, 0.456, 0.406])[:, None, None]
        self.std = torch.tensor([0.229, 0.224, 0.225])[:, None, None]

    def __call__(self, t: np.ndarray) -> list[Spot]:
        img = torch.from_numpy(to_unit(t)).float()[None].repeat(3, 1, 1)
        img = ((img - self.mean) / self.std)[None]
        img = F.interpolate(img, scale_factor=self.scale, mode="bilinear", align_corners=False)
        hm = self.net(img)[0, 0]
        peaks = (hm == F.max_pool2d(hm[None, None], 3, 1, 1)[0, 0]) & (hm >= self.thresh)
        ys, xs = torch.nonzero(peaks, as_tuple=True)
        order = hm[ys, xs].argsort(descending=True)[: self.max_targets]
        k = 4 / self.scale  # heatmap cell -> sensor pixel
        spots = []
        for i in order.tolist():
            x = min(W - 1, (xs[i].item() + 0.5) * k - 0.5)
            y = min(H - 1, (ys[i].item() + 0.5) * k - 0.5)
            spots.append(Spot(x, y, float(hm[ys[i], xs[i]]), ring_delta(t, x, y)))
        return spots


class Smoother:
    """Rolling mean of the frames seen in the last `seconds` (1 s = 4 frames at
    the sensor's 8 Hz chess rate, 2 frames on the older 2 fps recordings).
    Halves the pixel noise the faster rate adds and blurs moving things
    away; a camera does not move."""

    def __init__(self, seconds: float = 1.0):
        self.seconds = seconds
        self.hist: deque[tuple[float, np.ndarray]] = deque()

    def __call__(self, ts: float, t: np.ndarray) -> np.ndarray:
        self.hist.append((ts, t))
        while self.hist and ts - self.hist[0][0] > self.seconds + 1e-6:
            self.hist.popleft()
        return np.mean([f for _, f in self.hist], axis=0) if len(self.hist) > 1 else t


class Persistence:
    """A spot counts once it is seen within `radius` px in two thirds of the
    frames of the last `window` seconds, at least two (rule T3: a camera stays
    put, people and reflections move). Time-based so the sensor rate can
    change: 4 of 6 frames at 4 fps, 2 of 3 at 2 fps; confirms in ~1 s."""

    def __init__(self, window: float = 1.5, share: float = 2 / 3, radius: float = 1.5):
        self.window, self.share, self.radius = window, share, radius
        self.hist: deque[tuple[float, list[Spot]]] = deque()

    def __call__(self, ts: float, spots: list[Spot]) -> list[Spot]:
        self.hist.append((ts, spots))
        while self.hist and ts - self.hist[0][0] > self.window + 1e-6:
            self.hist.popleft()
        need = max(2, int(np.ceil(len(self.hist) * self.share)))
        keep = []
        for s in spots:
            n = sum(any(np.hypot(s.x - o.x, s.y - o.y) <= self.radius for o in fr) for _, fr in self.hist)
            if n >= need:
                keep.append(s)
        return keep


class HeatDetector:
    """THE thermal detector, as the rest of the system sees it. Inside, three
    methods (R rule, A ADGFNet-Lite, S SPIRE) look at the same smoothed frame;
    each keeps a spot only once it persists. Verdict: 0 nothing, 1 lead (one
    method holds a spot), 2 strong (two or more agree on it). The methods'
    flags stay in the DET line for debugging; the board acts on the verdict."""

    def __init__(self, methods: list):
        self.methods = methods
        self.keep = {d.name: Persistence() for d in methods}
        self.smooth = Smoother()

    def __call__(self, ts: float, raw: np.ndarray):
        t = self.smooth(ts, raw)
        best: dict[str, Spot | None] = {}
        raw_spots: list[Spot] = []
        for d in self.methods:
            cand = [z for z in d(t) if not chess_artifact(t, z.x, z.y)]
            raw_spots += cand
            s = self.keep[d.name](ts, cand)
            best[d.name] = max(s, key=lambda z: z.delta) if s else None
        spots = [s for s in best.values() if s]
        # the spot most methods agree on, else the strongest
        top = max(spots, key=lambda s: (sum(np.hypot(s.x - o.x, s.y - o.y) <= 1.5 for o in spots), s.delta),
                  default=None)
        heat = min(2, len(spots))
        return t, best, top, heat, raw_spots


# ---------------------------------------------------------------- frame sources
def replay(path: Path):
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            px = [row[f"p{i}"] for i in range(W * H)]
            if "" in px:
                continue
            yield float(row["t_s"]), np.array(px, float).reshape(H, W), None


def live(port: str, echo: bool, board_log: str | None = None):
    """Frames from the board. Its other lines (WiFi report, [VENDOR] and
    [TARGET] matches, thermal summary) go to `board_log` with a timestamp."""
    import serial
    ser = serial.Serial(port, 115200, timeout=1)
    out = open(board_log, "a", buffering=1) if board_log else None
    t0 = time.time()
    while True:
        line = ser.readline().decode(errors="replace").strip()
        if line.startswith("FRAME,"):
            vals = line.split(",")[1:]
            if len(vals) == W * H:
                yield time.time() - t0, np.array(vals, float).reshape(H, W), ser
        elif line and not line.startswith("TGT,"):
            if out:
                out.write(f"{time.strftime('%H:%M:%S')}  {line}\n")
            if echo:
                print(f"  | {line}")


class Viewer:
    """Live window: the frame (smoothed for display) with each detector's
    held spot: R circle, A square, S triangle."""
    MARK = {"R": ("o", "#38bdf8"), "A": ("s", "#4ade80"), "S": ("^", "#f472b6")}

    def __init__(self):
        import matplotlib.pyplot as plt
        self.plt = plt
        plt.ion()
        self.fig, self.ax = plt.subplots(figsize=(8, 6.4))
        self.fig.canvas.manager.set_window_title("Phygital thermal")
        self.im = self.ax.imshow(np.zeros((H, W)), cmap="inferno", interpolation="bicubic",
                                 extent=(-0.5, W - 0.5, H - 0.5, -0.5))
        self.cb = self.fig.colorbar(self.im, ax=self.ax, fraction=0.035, label="deg C")
        self.marks = {k: self.ax.plot([], [], m, ms=16, mfc="none", mec=c, mew=2.5, label=k)[0]
                      for k, (m, c) in self.MARK.items()}
        self.cand = self.ax.plot([], [], ".", ms=10, color="white", label="candidate")[0]
        self.ax.legend(loc="upper right", fontsize=9, title="held spot")
        self.ax.set_xticks([]); self.ax.set_yticks([])
        self.fig.tight_layout()

    def update(self, t: np.ndarray, best: dict, top: Spot | None, raw: list[Spot] = ()) -> bool:
        if not self.plt.fignum_exists(self.fig.number):
            return False  # window closed: stop
        self.im.set_data(t)
        self.cand.set_data([s.x for s in raw], [s.y for s in raw])
        self.im.set_clim(np.percentile(t, 1), max(t.max(), np.percentile(t, 1) + 1))
        for k, line in self.marks.items():
            s = best.get(k)
            line.set_data(([s.x], [s.y]) if s else ([], []))
        flags = "  ".join(f"{k}{'+' if best.get(k) else '-'}" for k in self.MARK if k in best)
        spot = f"   spot ({top.x:.0f},{top.y:.0f}) +{top.delta:.1f} C" if top else ""
        self.ax.set_title(f"{flags}{spot}     max {t.max():.1f} C", fontsize=12)
        self.plt.pause(0.001)
        return True


# ---------------------------------------------------------------- main
def main(argv=None):
    p = argparse.ArgumentParser()
    src = p.add_mutually_exclusive_group(required=True)
    src.add_argument("--port", help="serial port of the XIAO, e.g. /dev/cu.usbmodem101")
    src.add_argument("--replay", help="thermal_frames.csv from a recording")
    p.add_argument("--only", default="RAS", help="detectors to run, subset of RAS")
    p.add_argument("--echo", action="store_true", help="also print the board's own serial lines")
    p.add_argument("--log", help="write one CSV row per frame here")
    p.add_argument("--show", action="store_true", help="live window: thermal image with detector spots")
    p.add_argument("--frames", help="also save raw frames here (same CSV layout as the recordings)")
    p.add_argument("--board-log", help="live: save the board's other serial lines (WiFi, [VENDOR]) here")
    a = p.parse_args(argv)
    view = Viewer() if a.show else None

    dets = [d() for d in (RuleDetector, AdgfDetector, SpireDetector) if d.name in a.only]
    heat = HeatDetector(dets)
    frames = live(a.port, a.echo, a.board_log) if a.port else replay(Path(a.replay).expanduser())
    log = csv.writer(open(a.log, "w", newline="")) if a.log else None
    if log:
        log.writerow(["t_s", "heat"] + [f"{d.name}_{k}" for d in dets for k in ("hit", "x", "y", "score", "dC")])
    frames_out = csv.writer(open(a.frames, "w", newline="")) if a.frames else None
    if frames_out:
        frames_out.writerow(["t_s", "label"] + [f"p{i}" for i in range(W * H)])
    hits = {d.name: 0 for d in dets}
    where: dict[str, list] = {d.name: [] for d in dets}
    n = 0
    leads = 0

    for ts, raw_t, ser in frames:
        n += 1
        if frames_out:   # raw frames are what we record; smoothing is re-done on replay
            frames_out.writerow([f"{ts:.2f}", "live"] + [f"{v:.1f}" for v in raw_t.ravel()])
        t, best, top, level, raw = heat(ts, raw_t)
        for name, s in best.items():
            if s:
                hits[name] += 1
                where[name].append((round(s.x), round(s.y)))
        leads += level >= 1
        flags = " ".join(f"{k}{'+' if v else '-'}" for k, v in best.items())
        loc = f"({top.x:.0f},{top.y:.0f}) +{top.delta:.1f}C" if top else ""
        word = ("", "HEAT", "HEAT strong")[level]
        print(f"{ts:7.1f}s  max {t.max():.1f}C  {word:11s} [{flags}]  {loc}")
        if view and not view.update(t, best, top, raw):
            break
        if ser:
            r, aa, ss = (int(bool(best.get(k))) for k in "RAS")
            x, y, dc = (round(top.x), round(top.y), top.delta) if top else (-1, -1, 0.0)
            ser.write(f"DET,{r},{aa},{ss},{x},{y},{dc:.1f},{level}\n".encode())
        if log:
            row = [f"{ts:.2f}", level]
            for d in dets:
                s = best[d.name]
                row += [1, f"{s.x:.1f}", f"{s.y:.1f}", f"{s.score:.2f}", f"{s.delta:.1f}"] if s else [0, "", "", "", ""]
            log.writerow(row)

    if n:
        print(f"\n{n} frames, heat in {leads / n:.0%}")
        for k, c in hits.items():
            common = max(set(where[k]), key=where[k].count) if where[k] else None
            print(f"  {k}: spot in {c / n:.0%} of frames" + (f", most often at {common}" if common else ""))


if __name__ == "__main__":
    main()
