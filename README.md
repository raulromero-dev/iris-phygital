# Phygital — surveillance detection

MDE Fall Studio 2026 · Raul, Aaron, Lily

A handheld sweep device and companion dashboard that helps a person answer
**"Am I being monitored?"** in a private space (an Airbnb, a hotel room, a car).
It looks for hidden **WiFi cameras**, **GPS trackers**, **Bluetooth trackers**
(AirTag, Tile, SmartTag…) and **recording smart glasses** (Meta Ray-Ban, Snap)
from their radio and thermal footprints.

![Sweep page on mock data](docs/dashboard.png)
![Find mode](docs/find.png)
![Device footprints](docs/devices.png)

## Quick start (no hardware needed)

```bash
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]'
.venv/bin/phygital serve --source sim          # http://localhost:8765  (mock data)
.venv/bin/phygital simulate --seconds 120 --motion-test   # headless text report
.venv/bin/pytest -q
```

Pages:

- `http://localhost:8765/`: the live sweep. Findings show each device's
  footprint (thermal hot/warm/cold, WiFi, BLE) checked against what was observed.
- **Find** on any finding: hot/cold guidance to the device (Cold → Cool → Warm →
  Hot → Burning, rough distance, ▲ warmer / ▼ colder, faster haptic clicks as
  you get closer). WiFi targets lock the radio to their channel.
- `http://localhost:8765/devices`: footprint catalog with mock signals per device.
- Add `?debug=1` (or click **Debug**) for pipeline health, evidence weights,
  near-misses and raw tables.

Design rationale: [docs/DESIGN.md](docs/DESIGN.md).

With the sensor node plugged in:

```bash
.venv/bin/phygital ports                                   # find the XIAO
.venv/bin/phygital update-oui                              # IEEE vendor registry (once)
.venv/bin/phygital serve --source serial:/dev/cu.usbmodem1101
.venv/bin/phygital report sessions/20261101-120000.ndjson  # re-analyze a recording
```

Every live session is recorded raw to `sessions/*.ndjson`, so detectors can be
improved later and re-run on the same sweep (`--source replay:<file>`).

## Hardware

| Part | Role |
|---|---|
| Seeed XIAO ESP32-S3 (+ 2.4 GHz RP-SMA antenna) | WiFi promiscuous sniffer + passive BLE scanner |
| MLX90640-D55 (32×24 IR, 55° FOV, I²C) | thermal footprint of powered electronics |
| DRV2605L + 10 mm coin ERM motor | haptic alert, so the sweep can be done without staring at a screen |
| XIAO expansion board / Grove | I²C wiring (MLX90640 + DRV2605L share the bus) |

Bench targets for calibration: the 1080p WiFi mini spy camera and the Tracki
GPS tracker. Firmware is in [`firmware/sensor_node`](firmware/sensor_node)
(PlatformIO: `pio run -t upload`). It was written against the documented APIs
of NimBLE-Arduino, Adafruit MLX90640 and Adafruit DRV2605 but **has not yet
been compiled or flashed**; expect a first-flash fix-up pass.

## How it works

```
 XIAO ESP32-S3 ──NDJSON over USB──▶ host (Python)
  WiFi sniffer  ─ tx / ap / probe / dwell ─▶ WifiDetector ─┐
  BLE scanner   ─ ble ───────────────────▶ BleDetector  ──┼─▶ Engine (fusion) ─▶ dashboard / report
  MLX90640      ─ ir (32×24 °C) ─────────▶ ThermalDetector┘        │
  DRV2605L  ◀── haptic / lock <ch> / hop ◀────────────────────────┘
```

**The node stays dumb; the host does the thinking.** The firmware only
aggregates (per-transmitter bytes per 250 ms channel dwell) so the USB link
does not saturate. All classification is in Python, which means detectors can
be iterated on recorded sessions without reflashing, and the same code runs on
live, replayed or simulated data.

### What each detector looks for

**Hidden WiFi cameras** (`phygital/detectors/wifi.py`)
1. *Video-like uplink*: one transmitter sending continuously (≥8 kB/s, ≥60% of
   its channel's dwells, large frames). Payloads are encrypted, but sizes and
   timing are not.
2. *Motion test* (the strongest signal, after SnoopDog and Lumos): the user
   alternates STILL / MOVE on prompt for 60 s while the radio locks to the
   suspect's channel. Video encoders spend more bits when the scene changes, so
   a camera that sees you produces traffic correlated with the schedule
   (Pearson r ≥ 0.5 and ≥1.3× bitrate → 0.9 evidence).
3. *Leads*: AP-mode SSIDs typical of mini cameras, and the OUI vendor (camera
   brands > camera SoC makers like Beken/Ingenic > generic Espressif/Realtek).
   The full vendor rule table, checked against the IEEE registry, is in
   [docs/VENDORS.md](docs/VENDORS.md) (`phygital vendors --write` regenerates it).
4. *Known devices and placeholder addresses* (`phygital/known_devices.py`):
   exact addresses of devices confirmed on the bench (first entry: the TK mini
   camera, `00:00:00:13:4A:AE`), and firmware-default prefixes like
   `00:00:00` that real products never ship with.

**GPS trackers**: cellular trackers like Tracki report over LTE-M/2G, which a
2.4 GHz radio cannot see. What *is* visible: many do WiFi-assisted positioning,
i.e. probe-request scans on a fixed timer from a non-randomized MAC that never
joins a network. `probe_periodicity` flags bursts with a regular period
(CV < 0.25). This is a lead (0.4) until confirmed against the Tracki on the
bench.

**Bluetooth trackers** (`phygital/signatures.py`): scan filters taken from
AirGuard's source. AirTags are only flagged when advertising in *separated from
owner* mode (Apple 0x004C, type 0x12), which is exactly the stalking case;
nearby iPhones and AirPods are ignored.

**Smart glasses**: BLE manufacturer company IDs (0x01AB, 0x058E Meta; 0x0D53
Luxottica; 0x03C2 Snap), from the Nearby Glasses project. Meta IDs also match
Quest headsets, hence the lower weight.

**Thermal** (`phygital/detectors/thermal.py`): compact regions (≤12 px)
≥3.5 °C above the scene median; large regions are people. A source that stays
put while the sensor is held still becomes a "warm object: inspect closely"
finding, and adds corroborating evidence to a camera candidate whose RF is
strong at the same moment. Thermal alone never declares a camera (chargers and
routers are warm too).

### Fusion

Each piece of evidence has a category and a weight in [0, 1]. Per device,
the strongest evidence from each *source* (traffic, motion-test, oui, ssid,
thermal, AirGuard…) is combined with noisy-OR, so two independent weak signals
outrank one, but repeating the same signal does not. ≥0.3 is listed as
*possible*, ≥0.6 is *detected* and triggers a haptic buzz. RSSI trend
(▲ warmer / ▼ colder) guides the user physically toward the device.

### Learning real devices

Signatures from papers and forums are leads. The reliable path is to put the
bench spy camera and Tracki next to the node, find them in the dashboard and
press **Save signature**. That writes `data/learned_signatures.json`, which
every detector then uses. Record sessions of each device on its own to tune
thresholds (`phygital report`).

## Limits (honest list)

- Cameras that record to SD card without WiFi, and wired cameras, have no RF
  footprint here; that is what the storyboard's lens-glare check and the manual
  safety guide are for. Lens glare needs an IR LED ring and camera (not in the
  current BOM).
- Cellular-only GPS trackers that never scan WiFi or advertise BLE are invisible
  to the ESP32. An RF power detector covering 700–2700 MHz would be the
  hardware addition.
- The MLX90640 is 32×24: a pinhole module is sub-pixel past ~1 m. The thermal
  sweep has to be done up close.
- 5 GHz WiFi cameras are invisible to the ESP32-S3 (2.4 GHz only). The
  ESP32-C5 is the dual-band option.
- Channel hopping sees each channel 1/13 of the time; the motion test locks on.

## Repository map

```
firmware/sensor_node/   ESP32 firmware (PlatformIO)
phygital/protocol.py    NDJSON message types (docs/PROTOCOL.md)
phygital/signatures.py  tracker / glasses / camera identifiers, with sources
phygital/detectors/     wifi.py, ble.py, thermal.py
phygital/engine.py      fusion, verdict, haptic alerts, snapshot for the UI
phygital/footprints.py  expected footprint per device type (hot/cold, WiFi, BLE, cell)
phygital/health.py      pipeline health checks for debug mode
phygital/finder.py      Find mode: RSSI -> distance band, hot/cold level, trend, haptic
phygital/sources.py     serial, replay, simulator sources + session recorder
phygital/simulate.py    synthetic Airbnb sweep (mock data)
phygital/server.py      FastAPI + WebSocket dashboard (phygital/web/index.html)
docs/RESEARCH.md        related projects and papers this builds on
tests/                  detector unit tests + end-to-end simulated sweeps
```
