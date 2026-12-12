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
| Haptic hub: TCA9548A mux at 0x70 + four DRV2605L drivers at 0x5A on mux channels 0 front, 2 left, 4 right, 7 back (Grove I2C, added 2026-11-29) | hot/cold by touch on LOCATE and TRACKERS: closer = stronger, faster pulses and more motors (FAR 1 … VERY CLOSE all 4, steady) | `hapticTask()` in `Phygital.ino`; motor type and strengths in `config.h` |
| Haldzemo 2.8" 240×320 IPS touch screen (ILI9341V SPI: CS D0, DC D9, RST D6, MOSI D10, SCK D8, VCC 5V; FT6336G touch 0x38 on I2C D4/D5, RST D7, INT unused) | the device's main standalone screen: the four pages in the app's look, tap to change page / target / sound | `tft_ui.h` (Adafruit ILI9341 + GFX) |
| ESP32 WiFi in promiscuous mode (2.4 GHz, ch 1–11) | hears every WiFi frame's headers without connecting: who transmits, how much, how strongly | `sniffer()`, `wifiReport()` |
| MAC vendor prefix rules (IEEE MA-L/MA-M/MA-S) | names the maker of each transmitter; camera/tracker/glasses makers and placeholder addresses are leads | `data/vendor_prefixes.csv` → `vendor_prefixes.h` |
| Traffic and RSSI | streaming uploads near you, camera-like network names, the hot/cold locator for a known camera | `wifiReport()`, LOCATOR page |
| ESP32 Bluetooth LE, passive scan (NimBLE) | recognises tracker advertisements and their owner state (rules from AirGuard) | `classifyTag()`, TRACKERS page |
| MLX90640 thermal camera (32×24, 8 Hz chess mode = 4 frames/s) | warm spots from powered electronics; corroborates cameras, including SD-card ones with no radio | HEAT page, `FRAME` serial lines |
| Laptop over USB serial, Python 3 + PyTorch (or the phone) | runs the heat detector and sends `DET,…,heat` lines back to the board | `thermal/thermal_host.py` `HeatDetector`, `app/…/Thermal.kt` `HeatDetector` |
| Heat detector | one verdict (0 none, 1 lead, 2 strong): 1 s frame mean → three methods → persistence (2/3 of 1.5 s) → vote. Methods: R local-contrast rule (ours), A ADGFNet-Lite (MIT), S SPIRE (no license, research only, never committed). The board runs R on its own (`heat_rule.h`), so standalone it shows "Possible camera" (a lead, never strong); a linked phone/laptop verdict overrides it | `thermal/`, weights via `thermal/fetch_models.sh`; `heat_rule.h` |
| Not yet built | cellular uplink energy (AD8317 + LTE antenna, or RTL-SDR on the bench), lens reflection, Bluetooth smart-glasses rules | see README |

## Layout

- `Phygital.ino`: the sketch (all on-device logic); `tft_ui.h`: the 2.8" touch screen pages and touch handling, included before `setup()`; `tft_fonts.h`: Roboto at 2x for anti-aliased text (generated, do not edit); `heat_rule.h`: the R rule on the board (standalone "Possible camera" leads; shared with the simulator); `config.h`: tuning constants
- `submission/`: the final Canvas package (STU 1231 P3, Sec4, Iris): one folder per deliverable 01–06 and `07_Archive/` with its six subfolders; code stays in place; `07_Archive/04_Code_Calibration/{firmware,apps,logs}` are committed copies of the sketch, the two apps and the dashboard (refresh with `submission/sync_code_copies.sh` after changing that code, never edit the copies), and `submission/make_archive.sh` builds the 07 zip. Status in `submission/README.md`
- `tools/tft_sim/`: laptop simulator of the touch screen. `tools/tft_sim/run.sh` compiles the real `tft_ui.h` + `heat_rule.h` against stub Arduino headers and Adafruit_GFX, renders the screens listed in `tools/tft_sim/scenes.txt` (data: page, candidates, tags, readings, toast) to `tools/tft_sim/out/*.png` (2x). Gallery: `python3 -m http.server 8793 --directory tools/tft_sim` then http://localhost:8793/view.html (refreshes itself). Run it and look before flashing a UI change
- `vendor_prefixes.h`: generated; regenerate with `python tools/gen_vendor_header.py` after editing `data/vendor_prefixes.csv`, never by hand
- `thermal/`: laptop side ([thermal/README.md](thermal/README.md)); `thermal/vendor/` and `thermal/runs/` stay local
- `data/thermal_runs/`: sample recordings (non-target MACs masked)
- `tools/survey.py`: on/off survey to learn an unknown device's Wi-Fi/Bluetooth signature; recordings go to `data/surveys/` (local only, in `.gitignore`)
- `tools/spot_walk.py`: the two room-map measurements in docs/MAP.md (spot-to-spot spread, body shadow); same `data/surveys/` folder
- `tools/bridge.py`: serial ↔ TCP relay so the app in the emulator reaches the board (`--replay` fakes a board); listens on localhost only unless `--host 0.0.0.0` (a real phone on Wi-Fi)
- `app/`: Android app (Kotlin + Compose, minSdk 26), named Iris, look v2 like the iPhone app since 2026-11-30 (`Theme.kt` palette = `Theme.swift`): Sweep / Log / Help / Settings (+ Debug); since Draft 4 (2026-12-06, `docs/design/draft4-2026-12-05/`) holding the Sweep tab 2 s or double-tapping it hides the app. `Link.kt` BLE + bridge transports, `UsbLink.kt` cable, `State.kt` line parser, `Thermal.kt` heat detector (R rule port + ONNX models, same smoothing/persistence as the host), `Log.kt` on-phone detection history + CSV export, `Weather.kt` the weather behind the decoy (71 built-in cities with time zone, coordinates and climate; optional live weather from Open-Meteo for saved cities, coordinates only, cached), `Follow.kt` follow check (port of `Follow.swift`: SEEN/PLACE → stops, time with you, warning/note; since 2026-12-01 Normal keeps a record (60 days since 2026-12-06) in `files/follow/` and resumes after restarts) + `FollowBook.kt` (tracker spans and the rule, no Android classes) + `FollowScreens.kt` (Sweep card, Following, Record and history) + `FollowService.kt` (foreground service: keeps it running with the screen off), `Cellular.kt` + `CellDetect.kt` (the experimental cellular receiver on USB-C, read as text lines like `dash.py`; band/carrier table and the "heavy upload" rule, UNCALIBRATED). JVM tests in `app/src/test` (`./gradlew testDebugUnitTest`), `Known.kt` "My devices" (the user's own devices, phone only, never sent to the board), `Discreet.kt` discreet mode (`Disguise`: the app opens as a fake Notes, Calculator or Weather app, picked in Settings → Display; the code typed in its search (or as digits then = on the calculator) opens Iris; the "help word" opens a text to the emergency contact; Hide also sends `DISCREET,1` to the board; launcher aliases `LauncherDefault`/`LauncherNotes`/`LauncherCalculator`/`LauncherWeather` in the manifest swap the name and icon; the board's SOS countdown is disguised too) + `Decoys.kt` (the decoys: `DecoyView`, Notes, Calculator, `DisguisedSos`; Weather stays in `Weather.kt`), `DeviceGuide.kt` "What is this?" cards (per-maker field of view, audio, where data goes, what to do; opened by tapping a lead), `Screens.kt` UI (Welcome, What is this?, Help, Debug, Confirm, dialogs). Draft 3 (2026-12-01, frames and decisions in `docs/design/draft3-2026-12-02/`): `Sweep.kt` (Prefs = Sweep/Notification settings; SweepRun = a 90 s sweep started from the flower, Always on = rolling) + `SweepScreens.kt` (Sweep, PairScreen), `Locate.kt` (one screen: room map, signal bar, Sweep guide, manual check, mark as threat), `Tools.kt` (Thermal view, IR glint with CameraX + GlintDetector), `LogScreens.kt` (Log, entry detail E1), `Settings.kt` (Settings tab and its pages, Display = the disguise), `Export.kt` (PDF/CSV/ZIP), `Draft3Ui.kt` (Header, pills, flower, buttons, sheets). Room map `Walk.kt` (walk state and rules, Aaron) + `Motion.kt` (steps + heading from the phone's sensors) + `MapScreen.kt` (`RoomMap()`, embedded in Locate), `Ui.kt`/`Icons.kt`/`Theme.kt` components, line icons and palette. `assets/spire.onnx` is gitignored (no license): debug only
- `ios/`: iPhone port of the app (SwiftUI, iOS 17, Xcode 16+), one Swift file per Kotlin file (`State.swift` ↔ `State.kt`, …), so a change to one goes into both; Bluetooth or laptop bridge only (no USB serial on iOS); the ONNX models are copied from `app/…/assets` at build time, not duplicated. See [ios/README.md](ios/README.md)
- `thermal/export_onnx.py`: exports ADGFNet-Lite and SPIRE to the app's assets (run after `fetch_models.sh`)
- `docs/PROTOCOL.md` section A: the board's text protocol (DEV/LOC/STATUS/INFO lines, TARGET/PAGE/SOUND/THERM/DET/PING commands); keep `Phygital.ino`, `State.kt` and `bridge.py` in step with it
- `docs/FUSION.md`: fusion plan and proposed weights (not fitted); `docs/HARDWARE.md`: parts and enclosure constraints
- `docs/flows/index.html`: static explainer page of the algorithms (serve with `python3 -m http.server 8787 --directory docs/flows`); update it when a threshold, weight or step changes
- `docs/design/`: the Figma "UI Iteration · Draft v1" exports (five screens, tab bar, icon sheet, rows, badge, toggle; Phygital.zip from Figma, 2026-11-19): the reference for the app's screens. `docs/design/updated-2026-11-23/`: the newer "Phygital-updated" export (rose-to-forest backdrop, dark cards, four-lobe clover): the reference for the device's touch-screen pages; the app has not been restyled to it yet
- `docs/VENDORS.md`: vendor list grouped by company
- `docs/MAP.md`: room-map proposal (Aaron; where a lead is, sketched from one room photo by Gemini Flash); mock at `phygital/web/map.html` (simulated data and a saved Gemini answer, no network calls)
- `docs/RECORDINGS.md`: labelled bench recordings plan (blocks 0, A–E, run sheet `data/recordings/runs.csv`, local only); what they fit
- `docs/FOLLOW_TEST.md`: the follow-check walk test (Demo and Normal presets, what to bring, what to write down)
- `dashboard/`: the live field-data page, https://iris-phygital.vercel.app (Vercel project `iris-phygital`, connected to this repo: every push to main that touches `data/telemetry`, `data/thermal_runs` or `dashboard/` rebuilds it). `build.mjs` (Node, no dependencies) turns the Iris phone exports (`data/telemetry/*/iris-log-*.csv`, merged across overlapping exports), the board sessions (`*.ndjson`) and the thermal runs into `public/data.json`; `public/index.html` is the page in the app's look. Add data by dropping files into `data/telemetry/<date>/`; preview with `node dashboard/build.mjs && python3 -m http.server 8799 --directory dashboard/public`
- `docs/charts/`: results slides for the final presentation (`make_charts.py` → `A_found.png`, `B_trackers.png`, `C_where.png`, deck style, Mona Sans in `fonts/`); counts come from the local recordings
- `docs/TESTING.md`: scenario test plan (ten real-life situations, devices used, what is expected); update "What's expected" when a capability or weight changes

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
# sketch folder must be named Phygital/ and contain Phygital.ino + config.h + vendor_prefixes.h + tft_ui.h + tft_fonts.h + heat_rule.h
"$CLI" compile --upload -p /dev/cu.usbmodem1101 \
  --fqbn esp32:esp32:XIAO_ESP32S3:CDCOnBoot=default,USBMode=hwcdc,PSRAM=opi <sketch folder>
```

- Core: arduino-esp32 **3.3.12** (pinned 2026-11-23: a 3.3.11 build of the same commit crashed the board when an unpaired Mac tried to write; 3.3.12 times the pairing out cleanly; see CHANGELOG). Check with `"$CLI" core list`; upgrade with `"$CLI" core install esp32:esp32@3.3.12`. `CDCOnBoot=cdc` means *disabled* in this core; use `default` + `hwcdc`. `PSRAM=opi` is required: the touch screen's canvas (3 × 150 kB) lives in PSRAM; without it the screen stays on the splash and serial says so.
- Libraries: Adafruit MLX90640, U8g2, Adafruit ILI9341 + Adafruit GFX (touch screen; the FT6336 touch driver is 20 lines in `tft_ui.h`), BLE (built into the core, NimBLE on the S3).
- Free the serial port first (`lsof /dev/cu.usbmodem*`). Reset with the physical R button.
- Thermal laptop side: `.venv/bin/python thermal/thermal_host.py --port /dev/cu.usbmodem1101 --show`
- App: `JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=~/Library/Android/sdk`, then `cd app && ./gradlew assembleDebug`; emulator AVD `phygital` (`$ANDROID_HOME/emulator/emulator -avd phygital`), install with `adb install -r`. The emulator has no Bluetooth: use `tools/bridge.py` and the app's debug → bridge transport (host `10.0.2.2:8766`). Scripted launch: `adb shell am start -n app.phygital/.MainActivity --ez debug true --es transport bridge --ez autoconnect true`; screenshots with `adb exec-out screencap -p`.

## Device behaviour

- Pages: HEAT → WIFI → LOCATOR → TRACKERS (touch screen since 2026-12-05: tabs Sweep / Thermal / Log / Settings on the same `page` index: Thermal = 0, Sweep = 1 with Locate = 2 as its sub-screen, Log = 3, Settings an overlay that sets `hapticOn`, `soundOn` and the sweep mode; On demand pauses the radios between sweeps unless a phone is linked (`setRadiosPaused()`, `radios=` in HEALTH); frames in `docs/design/board-ui-2026-12-05/`). Two quick presses (450 ms) = next page, one press = sound on/off, hold 0.7 s on LOCATOR = next target, three quick presses = SOS (`SOS,button` to the linked phone, which counts down and calls or texts the chosen contact; silent in discreet mode; the touch screen's 911 pill sends `SOS,touch` after a confirm), discreet mode: on from the battery in the touch screen's header, off with a 3 s hold on the decoy (a board without a touch screen only through `DISCREET,0`) (power bank decoy on both screens, silent, no toasts, advertises as "Power Bank" instead of "Phygital" (`applyAdvert()`), saved in flash; `DISCREET,0|1` does the same; `setDiscreet()`), hold 5 s (any page) = forget all paired phones (for demos; the phone must forget "Phygital" in its Bluetooth settings too). While the app is connected every page shows a phone glyph (`drawLinkGlyph`), link changes toast `APP LINKED` / `APP OFF`, and `PING` toasts `APP: HERE` + chirps. Haptics (2026-11-29) follow the same targets as the clicks (LOCATE: the locator target; TRACKERS: the nearest away tracker) but ignore SOUND and discreet mode; `HAPTIC,0|1` turns them off/on, `HAPTIC,T` buzzes front, left, right, back in turn. Only `hapticTask` touches the mux (the other I2C parts are upstream of it).
- Phone link: pairing by default (6-digit code on the board's screen, encrypted, bonded); nothing is sent over Bluetooth before pairing. `DEVLINK,1` over USB = dev access without a code (saved in flash, restarts the board), `DEVLINK,0` restores pairing, `PAIR,FORGET` (or the 5 s button hold) forgets all phones and drops the connected one. The apps remember the chosen board and reconnect after a drop (3 failed tries, then they stop). Bench commands (`CH`, `SCAN`, `FILTER`, `WATCH`, `RADIO`, `SURVEY`, `TFT`, `DEVLINK`, `PAIR`) are USB only.
- Locator target: any Wi-Fi or Bluetooth address (`noteTargetRssi()` from both radios, fused = strongest fresh RSSI). AUTO = top candidate by weight; candidates = Wi-Fi vendor matches + Bluetooth trackers (`candidatesReport()`), sent as DEV lines.
- Serial lines: `FRAME,...` (768 temps), `TGT,rssi,age`, `[VENDOR]`, `[TARGET]`, `[TAG]`, and in survey mode `[ADV]`/`[DEV]`; reports every 5 s. The laptop sends `DET,r,a,s,x,y,dC` and `SURVEY,1|0`.
- The thermal camera is optional: never block or halt on it; the sketch retries every 5 s (probe the I2C address before `mlx.begin()`, which leaks on every call).
- USB serial must never block: keep `setTxTimeoutMs(0)` and the 8 kB TX buffer, and write each FRAME in one call.

## Rules

- Listen only. No joining networks, deauth, jamming or transmitting on cellular bands. The BLE scan stays passive.
- A vendor prefix or thermal spot is a lead, not a verdict; alerts should say so.
- Ask before changing detection scope: what counts as a suspect, weights, thresholds or exclusions.
- Don't commit model weights, SPIRE code or raw recordings with unmasked third-party MAC addresses. The one exception is `app/app/src/main/assets/adgf.onnx` (MIT, with its license file); `spire.onnx` stays local and loads only in debug mode.
- Every commit gets a `CHANGELOG.md` entry (newest first: date, author, branch, what changed, why, how it was tested, anything the next person must do) and comments in the code explaining why, so teammates can follow changes made between pulls.
