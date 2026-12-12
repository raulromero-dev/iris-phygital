# Iris empirical data: what is here and how to read it

**In one line:** 18 labelled 2-minute bench runs from 30 Nov 2026 (two hidden cameras, a pair of Meta
smart glasses, a phone and a both-off baseline), plus board telemetry from 5–6 Dec, the Iris phone
log from 1–7 Dec, two thermal camera sessions from 3 Nov, and short interface clips. Every
third-party device address is masked. The results built from this data are in
`05_EmpiricalSummary.pdf`.

## Files

| Path | What it is | Rows / size |
|---|---|---|
| `runs.csv` | Run sheet: one row per run, with device, state, distance, network, antenna, firmware, start/end time and what the app showed | 18 runs |
| `reports.csv` | **The tidy table.** One row per run × 5 s report, about that run's target device | 352 rows |
| `wifi_features.csv` | Per-device Wi-Fi traffic (`FEAT` lines) for the target, per 5 s window | 99 rows |
| `bluetooth_tags_baseline.csv` | Every Bluetooth tag heard in the both-off baseline run, and whether it was flagged | 32 tags |
| `board_logs/<run>.log` | The board's own serial output for each run, masked; the file name is the `run` key | 15 logs, 2.1 MB |
| `surveys/glasses_*.csv` | On/off survey recordings used to learn the glasses' advertisement | 3 files |
| `data/telemetry/2026120{5,6}/*.ndjson` | Board sessions logged by `tools/telemetry.py`: HEALTH, link events, devices per minute, thermal frames (masked when recorded) | 7 files, ~90 min |
| `phone_log/iris-log-20261207-1748.csv` | Iris phone log export, masked: every lead from 23 sweeps, 1–7 Dec (time, kind, name, address, rule weight, risk, RSSI) | 123 leads |
| `data/thermal_runs/` | MLX90640 frames (32 × 24 °C) and per-frame detections of the three heat methods | 382 + 78 frames |
| `clips/*.mp4` | Interface and actuation clips: pairing the board with Iris, triple-press SOS on board and phone, disguised SOS | 8 clips |

## Test setup (all 30 Nov runs)

One campus studio. Seeed XIAO ESP32-S3 running `Phygital.ino` (commit `93e5442`; runs before 15:50
on the earlier 0.3 build, see `firmware` in `runs.csv`). Taoglas FXP70 antenna. Cameras joined to a
Pixel phone hotspot (Wi-Fi 6, 2.4 GHz, channel 1 or 9). Target 1 m from the board unless
`distance_m` says otherwise. Each run is 2 minutes; the board prints a report every 5 s.

## Column guide

### `reports.csv`

| Column | Meaning |
|---|---|
| `run`, `block`, `device`, `state`, `distance_m` | Run key and labels from `runs.csv`. Block A = cameras, C = phone look-alike, F = glasses |
| `t_s` | Seconds since the first line of the run's log |
| `target` | The run's device (our own test devices keep their real address) |
| `wifi_devices`, `vendor_matches`, `streaming_devices` | From the report header: fixed-address Wi-Fi transmitters heard in the last 60 s, how many matched a maker rule, how many were uploading near the board |
| `listed` | 1 if this report listed the target as a lead (`[VENDOR]` for Wi-Fi, `[TAG]` for Bluetooth) |
| `weight` | The lead's rule weight, 0–1 (TK 0.95 known device, Blink 0.70 camera brand, Meta glasses 0.55) |
| `rssi_dbm` | Signal strength of the target in that report |
| `kB_per_5s`, `streaming_flag` | Bytes the board heard from the target in the window; 1 if the "streaming nearby" rule fired |
| `bt_trackers`, `bt_away_or_unknown` | Bluetooth tags heard, and how many reported being away from their owner or did not say |

### `wifi_features.csv`

`frames`, `bytes`, `null_frames` (empty power-save frames), `big_frames` (≥ 1000 B), `dwells` (times
the radio visited the target's channel in the window), `window_ms`, `acks_to_it` and
`blockacks_to_it` (receipts sent to the target, which show uploads even when the video itself
can't be decoded). The `*_per_s` columns are those values divided by the window.

## How to read it, and known quirks

- **Detection rate = mean of `listed`** over a run's reports. Per run:

  | Run | Device and state | Listed | Streaming flag | RSSI (dBm) |
  |---|---|---|---|---|
  | A_tk_live_1m_r1 / r2 | TK spy camera, live view | 25/25, 25/25 | 0, 0 | −64..−43 |
  | A_blink_live_1m_r1 | Blink, live view | 25/25 | 17 | −53..−46 |
  | A_blink_motion_1m_r1 | Blink, recording motion | 24/26 | 15 | −53..−43 |
  | A_tk_idle_1m_r1 / r2 | TK, idle | 10/25, 9/25 | 0 | −53 (one burst) |
  | A_blink_idle_1m_r1 | Blink, idle | 17/25 | 0 | −24 (one burst) |
  | F_glasses_* (5 states, 1–5 m) | Meta Ray-Ban | 25/25 each | – | −84..−44 |
  | F_glasses_away_r1 | Meta Ray-Ban, next room | 25/25 (see below) | – | −82..−44 |
  | C_iphone_reels_1m_r1 | Aaron's iPhone scrolling | 0/26 | 0 | never heard |
  | A_both_off_r1 (baseline) | both cameras unplugged | 0 camera leads in 26 | – | – |

- **Idle listings are memory, not detection.** The board keeps a device listed for 60 s after its last
  frame. An idle camera sends one wake-up burst, so its idle runs show it listed for about the first
  minute at one RSSI. The Empirical Summary leaves idle runs out of its detection figure.
- **Silent tags stay listed with their last RSSI.** In `F_glasses_away_r1` the glasses stopped
  advertising at 15:15:09 (see `runs.csv`), but the board kept listing them. The summary counts only
  the reports up to then (20 of 25).
- **Wi-Fi 6 hides video bytes.** The TK camera's live video is sent in Wi-Fi 6 frames the ESP32-S3
  can't decode, so `kB_per_5s` stays near 0 and `streaming_flag` never fires. Its receipts
  (`acks_to_it` + `blockacks_to_it`, ~50–61/s live vs 0 idle) are the visible sign.
- **The iPhone run is a miss of the test, not of Iris:** the phone joined the hotspot on 5 GHz, which
  the 2.4 GHz board can't hear.
- **The first one or two reports of a run** can come before the first full channel sweep and miss the
  target (the two Blink-motion misses).
- `bluetooth_tags_baseline.csv` has 32 tags, 11 flagged; Fig. 2 of the summary shows 31 and 10
  because it leaves out the Meta glasses (counted with the glasses runs instead).

## Masking

The raw recordings stay on Aaron's laptop. `submission/build_empirical_data.py` in the repo made
this folder from them:
- Our own test devices keep their real address: TK camera `00:00:00:13:4A:AE`, Blink
  `3C:A0:70:2D:C3:EE`, the borrowed Meta glasses `56:83:7B:20:02:BD` (and `45:41:1B:31:FA:6B` earlier),
  and Aaron's iPhone `E2:FC:C8:70:28:C9`.
- Every other address becomes a **lowercase pseudonym**: a fixed Wi-Fi address keeps its 3-byte maker
  prefix (`00:4e:35:5c:1a:9d`), and Bluetooth or random addresses become `rr:rr:rr:…`. The last 3
  bytes come from a salted hash: stable across all files (rows still link up) but not reversible.
- In the surveys, Bluetooth payloads of devices that aren't ours are replaced by their length.
- The phone log is masked the same way (63 of its 65 addresses were other people's trackers and one
  Wyze camera). Its evidence PDF prints the same rows with real addresses, so it is not included.
- No network names appear in these logs. The board's report counts networks but does not print them.
