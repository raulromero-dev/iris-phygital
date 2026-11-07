"""Export the thermal detectors to ONNX for the phone app.

Both graphs take the same input: one 32x24 frame scaled to 0..1 (to_unit in
thermal_host.py), shape (1, 1, 24, 32). Normalisation, bilinear upsampling
and the post-processing that thermal_host.py does in torch are inside the
graph, so the app only does to_unit() before and thresholding after.

  adgf.onnx   -> prob  (1, 1, 24, 32)  sigmoid output, max over each 8x8 cell
  spire.onnx  -> hm    (1, 1, 96, 128) heatmap, and pooled (3x3 max) for NMS

Weights come from thermal/fetch_models.sh. ADGFNet-Lite is MIT and ships in
the app. SPIRE has no license: its file stays out of git (internal testing
only, never in a release build).

    .venv/bin/python thermal/export_onnx.py
"""

from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F

sys.path.insert(0, str(Path(__file__).resolve().parent))
from thermal_host import AdgfDetector, SpireDetector, to_unit  # noqa: E402

OUT = Path(__file__).resolve().parent.parent / "app" / "app" / "src" / "main" / "assets"


class AdgfGraph(torch.nn.Module):
    def __init__(self, det: AdgfDetector):
        super().__init__()
        self.net, self.scale = det.net, det.scale
        self.mean, self.std = det.MEAN, det.STD

    def forward(self, unit):
        img = (unit * 255 - self.mean) / self.std
        img = F.interpolate(img, scale_factor=self.scale, mode="bilinear", align_corners=False)
        prob = torch.sigmoid(self.net(img))
        return F.max_pool2d(prob, self.scale)


class SpireGraph(torch.nn.Module):
    def __init__(self, det: SpireDetector):
        super().__init__()
        self.net, self.scale = det.net, det.scale
        self.register_buffer("mean", det.mean[None])
        self.register_buffer("std", det.std[None])

    def forward(self, unit):
        img = (unit.repeat(1, 3, 1, 1) - self.mean) / self.std
        img = F.interpolate(img, scale_factor=self.scale, mode="bilinear", align_corners=False)
        hm = self.net(img)
        return hm, F.max_pool2d(hm, 3, 1, 1)


def export(graph, name, outputs):
    OUT.mkdir(parents=True, exist_ok=True)
    path = OUT / f"{name}.onnx"
    unit = torch.rand(1, 1, 24, 32)
    torch.onnx.export(graph.eval(), (unit,), str(path), input_names=["unit"], output_names=outputs,
                      opset_version=17, dynamo=False)
    # check against torch on a real-looking frame
    import onnxruntime as ort
    sess = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
    t = 25 + np.random.rand(24, 32).astype(np.float32)
    t[8:12, 12:16] += 3
    x = torch.from_numpy(to_unit(t)).float()[None, None]
    ref = graph(x)
    ref = [r.detach().numpy() for r in (ref if isinstance(ref, tuple) else (ref,))]
    got = sess.run(None, {"unit": x.numpy()})
    for r, g, n in zip(ref, got, outputs):
        print(f"{name}.{n}: shape {g.shape}, max |torch-onnx| = {np.abs(r - g).max():.2e}")
    print(f"wrote {path} ({path.stat().st_size / 1e6:.2f} MB)")


if __name__ == "__main__":
    export(AdgfGraph(AdgfDetector()), "adgf", ["prob"])
    export(SpireGraph(SpireDetector()), "spire", ["hm", "pooled"])
