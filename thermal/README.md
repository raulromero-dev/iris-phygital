# Thermal camera detectors (laptop side)

`thermal_host.py` reads the `FRAME` lines that `Phygital.ino` prints (4 per
second) and runs the **heat detector** (`HeatDetector`): a 1 s rolling mean of
the frames, then three methods on the smoothed frame, each with its own
persistence, then a vote: 0 nothing, 1 lead (one method holds a spot), 2 strong
(two or more agree). It shows them in a live window and sends
`DET,r,a,s,x,y,dC,heat` back to the board (circle on the OLED, one chirp for a
lead, two for strong). `--only R` etc. picks the methods.

| Flag | Method | Source | License |
|---|---|---|---|
| R | Rule: small spot warmer than the 8 blocks around it (local contrast), not on the frame edge, not a chess-mode motion artifact | ours | |
| A | ADGFNet-Lite, IRSTD-1K weights (0.12M params) | github.com/kuaileBenbi/ADGFNet | MIT |
| S | SPIRE, SIRST4 weights (0.29M params) | github.com/NIRIXIANG/SPIRE-IRSTD | none: research use only |

A spot counts once it stays within 1.5 px in two thirds of the frames of the
last 1.5 s (4 of 6 at 4 fps, 2 of 3 on the older 2 fps recordings). Both
models were trained on long-range infrared images (drones, ships) and miss a
camera held at 20-30 cm, where it covers ~6x6 pixels; R catches it some of the
time. First live test (2026-11-03): R held the TK camera at 30.3 C vs a 25.1 C
room; A and S scored 0.00 and 0.04.

## Setup

    .venv/bin/pip install torch matplotlib pyserial
    sh thermal/fetch_models.sh        # downloads both models into thermal/vendor/

## Live test

1. Flash `Phygital.ino` (libraries: "Adafruit MLX90640", "U8g2"; board XIAO_ESP32S3,
   USB CDC On Boot: Enabled).
2. Close the Arduino Serial Monitor (only one program can hold the port).
3. Run (find the port with `ls /dev/cu.usbmodem*`):

       S=$(date +%Y%m%d_%H%M)
       .venv/bin/python thermal/thermal_host.py --port /dev/cu.usbmodem1101 --show \
           --log thermal/runs/${S}_detections.csv \
           --frames thermal/runs/${S}_frames.csv \
           --board-log thermal/runs/${S}_board.txt

What each file holds (`thermal/runs/` is not committed):

| File | Contents |
|---|---|
| `*_detections.csv` | one row per frame: for R, A, S whether a spot is held, x, y, score, contrast |
| `*_frames.csv` | the raw 32x24 frames (same layout as the Arduino recordings), for replay |
| `*_board.txt` | the board's own output: WiFi reports, `[VENDOR]` and `[TARGET]` matches |

Closing the window stops the run.

## Replay a recording

    .venv/bin/python thermal/thermal_host.py --replay thermal/runs/<S>_frames.csv --show

`--only RA` runs a subset of detectors.
