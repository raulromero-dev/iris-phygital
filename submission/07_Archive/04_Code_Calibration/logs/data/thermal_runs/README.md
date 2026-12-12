# Thermal runs (sample data)

Live recordings from the XIAO ESP32-S3 + MLX90640 (32x24, 55 deg) running
`Phygital.ino`, captured with `thermal/thermal_host.py`. Bench target: the TK
mini spy camera (iWFCam app, `00:00:00:13:4A:AE`), switched on.

## Files

| File | Contents |
|---|---|
| `frames.csv` | one row per frame: `t_s`, `label`, `p0`..`p767` in deg C, row-major (`p = y*32 + x`), ~2 frames/s |
| `detections.csv` | per frame and detector (R rule, A ADGFNet-Lite, S SPIRE): `hit` (spot held 4 of the last 6 frames), `x`, `y`, `score`, `dC` (spot minus its surroundings) |
| `board.txt` | the board's own serial output: Wi-Fi reports with `[VENDOR]` and `[TARGET]` lines. Addresses other than the bench camera are masked to their maker prefix (`08:FB:EA:xx:xx:xx`) |

## Runs

### 2026-11-03_camera_closeup (382 frames, ~3 min)

The camera held 20-30 cm in front of the sensor, roughly centred, then moved
away and brought back. Hands and arms are also in view.

- The camera shows as an evenly warm block of about 6x6 pixels around
  (10-15, 6-11), 2-3 C above its surroundings (28-30 C against a 25 C room),
  visible from about 52 s to 140 s.
- R held it in 19 frames, longest from 143.5 to 149 s at (12-13, 8-9).
  A and S never fired: both were trained on tiny, distant targets and score
  this frame 0.00 and 0.04.
- `example_rule_hit_145s.png`: the frame at 145.0 s with R's spot and a 9x9
  zoom of the temperatures.

### 2026-11-03_vendor_check (78 frames, ~40 s)

First run with the on-board vendor check. The board heard up to 41
transmitters; 4 matched a vendor rule, and the camera was flagged:

    [VENDOR] 00:00:00:13:4A:AE  0.95  known device -> camera  TK mini spy camera (iWFCam app)  -37 dBm ch 1  <-- SUSPECT

The other matches were generic IoT chips (AMPAK, Espressif, weight 0.15).
No thermal spot was held in this run.

## Replay

    .venv/bin/python thermal/thermal_host.py --replay data/thermal_runs/2026-11-03_camera_closeup/frames.csv --show
