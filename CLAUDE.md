# CLAUDE.md

Phygital: a handheld counter-surveillance sensor (MDE Fall Studio 2026, Raul,
Aaron, Lily). Read [README.md](README.md) for the full description and results.

## Objective

Answer "Am I being monitored?" in a space the person doesn't control (Airbnb,
hotel room, car), **without joining any network**, for a non-expert. Targets:

1. Hidden WiFi cameras (mini spy cameras, cameras in chargers, clocks, smoke detectors)
2. Bluetooth trackers away from their owner (AirTag, SmartTag, Tile, Find Hub tags)
3. Cellular GPS trackers (Tracki and similar)
4. Recording smart glasses (Meta Ray-Ban/Oakley, Snap Spectacles)

## What we use for what

| Technology | Used for | Where |
|---|---|---|
| Seeed XIAO ESP32-S3 + XIAO Expansion Board | the device: OLED, button D1, buzzer A3, Grove I2C (SDA D4, SCL D5), LiPo socket | `Phygital.ino` |
| ESP32 WiFi in promiscuous mode (2.4 GHz, ch 1–11) | hears every WiFi frame's headers without connecting: who transmits, how much, how strongly | `sniffer()`, `wifiReport()` |
| MAC vendor prefix rules (IEEE MA-L/MA-M/MA-S) | names the maker of each transmitter; camera/tracker/glasses makers and placeholder addresses are leads | `data/vendor_prefixes.csv` → `vendor_prefixes.h` |
| Traffic and RSSI | streaming uploads near you, camera-like network names, the hot/cold locator for a known camera | `wifiReport()`, LOCATOR page |
| ESP32 Bluetooth LE, passive scan (NimBLE) | recognises tracker advertisements and their owner state (rules from AirGuard) | `classifyTag()`, TRACKERS page |
| MLX90640 thermal camera (32×24, 4 Hz chess mode) | warm spots from powered electronics; corroborates cameras, including SD-card ones with no radio | HEAT page, `FRAME` serial lines |
| Laptop over USB serial, Python 3 + PyTorch | runs the thermal detectors and sends `DET` lines back to the board | `thermal/thermal_host.py` |
| Thermal detectors | R: local-contrast rule (ours). A: ADGFNet-Lite (MIT). S: SPIRE (no license, research only, never committed) | `thermal/`, weights via `thermal/fetch_models.sh` |
| Not yet built | cellular uplink energy (AD8317 + LTE antenna, or RTL-SDR on the bench), lens reflection, Bluetooth smart-glasses rules | see README |

## Layout

- `Phygital.ino`: the sketch (all on-device logic)
- `vendor_prefixes.h`: generated; regenerate with `python tools/gen_vendor_header.py` after editing `data/vendor_prefixes.csv`, never by hand
- `thermal/`: laptop side ([thermal/README.md](thermal/README.md)); `thermal/vendor/` and `thermal/runs/` stay local
- `data/thermal_runs/`: sample recordings (non-target MACs masked)
- `tools/survey.py`: on/off survey to learn an unknown device's Wi-Fi/Bluetooth signature; recordings go to `data/surveys/` (local only)
- `docs/VENDORS.md`: vendor list grouped by company

- `phygital/`: laptop dashboard package (`pip install -e .`, then `phygital serve --source sim` for mock data, `phygital update-oui` to download the IEEE registry into `data/`); web UI in `phygital/web/`
- `firmware/sensor_node/`: PlatformIO version of the sensor node (thin sensor, laptop does the analysis)
- `tests/`: `pytest` for the dashboard detectors
- `docs/DESIGN.md` (engineering decisions), `docs/PROTOCOL.md` (serial protocol), `docs/RESEARCH.md`
- `CHANGELOG.md`: what changed between commits and why; read it after a pull

The repo is a whitelist: `.git/info/exclude` ignores everything except the
paths above. A new file must be added there with a `!/path` line before `git add`.
The IEEE registry CSVs in `data/` stay local (re-download with `phygital update-oui`).

## Build and upload

```sh
CLI="/Applications/Arduino IDE.app/Contents/Resources/app/lib/backend/resources/arduino-cli"
# sketch folder must be named Phygital/ and contain Phygital.ino + vendor_prefixes.h
"$CLI" compile --upload -p /dev/cu.usbmodem1101 \
  --fqbn esp32:esp32:XIAO_ESP32S3:CDCOnBoot=default,USBMode=hwcdc <sketch folder>
```

- Core: arduino-esp32 3.3.x. `CDCOnBoot=cdc` means *disabled* in this core; use `default` + `hwcdc`.
- Libraries: Adafruit MLX90640, U8g2, BLE (built into the core, NimBLE on the S3).
- Free the serial port first (`lsof /dev/cu.usbmodem*`). Reset with the physical R button.
- Thermal laptop side: `.venv/bin/python thermal/thermal_host.py --port /dev/cu.usbmodem1101 --show`

## Device behaviour

- Pages: HEAT → WIFI → LOCATOR → TRACKERS. Two quick presses (450 ms) = next page, one press = sound on/off.
- Serial lines: `FRAME,...` (768 temps), `TGT,rssi,age`, `[VENDOR]`, `[TARGET]`, `[TAG]`, and in survey mode `[ADV]`/`[DEV]`; reports every 5 s. The laptop sends `DET,r,a,s,x,y,dC` and `SURVEY,1|0`.
- The thermal camera is optional: never block or halt on it; the sketch retries every 5 s (probe the I2C address before `mlx.begin()`, which leaks on every call).
- USB serial must never block: keep `setTxTimeoutMs(0)` and the 8 kB TX buffer, and write each FRAME in one call.

## Rules

- Listen only. No joining networks, deauth, jamming or transmitting on cellular bands. The BLE scan stays passive.
- A vendor prefix or thermal spot is a lead, not a verdict; alerts should say so.
- Ask before changing detection scope: what counts as a suspect, weights, thresholds or exclusions.
- Don't commit model weights, SPIRE code or raw recordings with unmasked third-party MAC addresses.
- Every commit gets a `CHANGELOG.md` entry (newest first: date, author, branch, what changed, why, how it was tested, anything the next person must do) and comments in the code explaining why, so teammates can follow changes made between pulls.
