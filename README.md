# Phygital: surveillance detection

MDE Fall Studio 2026 · Raul, Aaron, Lily

## Objective

Help a person answer **"Am I being monitored?"** in a private space they don't
control, such as an Airbnb, a hotel room or a car. Non-consensual recording and
tracking overwhelmingly targets women. The tools to find hidden devices are
either expensive professional gear or apps that only work when you are on the
same WiFi network as the device. We want a small handheld that works
**without joining any network** and tells a non-expert, room by room, whether
something is there and where.

What it should find:

- **Hidden WiFi cameras**: mini "spy" cameras, cameras hidden in chargers,
  clocks and smoke detectors
- **GPS trackers**: cellular trackers such as Tracki placed in a bag or car
- **Bluetooth trackers**: AirTag, Tile, SmartTag and similar, when separated
  from their owner
- **Recording smart glasses**: Meta Ray-Ban and Oakley, Snap Spectacles

## Description

A handheld sensor node (Seeed XIAO ESP32-S3 with a 2.4 GHz antenna, an
MLX90640 32×24 thermal camera and a DRV2605L haptic motor) streams raw sensor
data to a laptop dashboard. The person sweeps the room. The device buzzes
faster as they get closer to a suspect ("hot or cold"), so they can watch the
room instead of the screen, and finishes with a short safety guide.

How devices are recognised:

- **WiFi, passively.** The radio listens to every WiFi frame nearby without
  connecting. Contents are encrypted, but the sender's address, frame sizes
  and timing are not. Cameras show up as devices that never sleep, send a
  steady stream of small frames, or upload video that grows when you move in
  front of them (the motion test).
- **Address patterns.** The first bytes of a device's address name the company
  that made its chip. Cheap spy cameras often carry placeholder addresses
  (`00:00:00:…`) or chips from makers common in cameras and trackers.
- **Bluetooth.** Trackers and glasses are identified by what they advertise,
  not by address, since their addresses rotate.
- **Heat.** Powered electronics are warmer than their surroundings; the thermal
  camera helps find cameras that record to an SD card and have no radio.

First bench result (2026-11-02): a 1080p WiFi mini camera (iWFCam app) was
heard in 100% of five-second windows while on and never while off. Its address,
`00:00:00:13:4A:AE`, is a firmware placeholder rather than a registered maker.

## What we use for what

| Target | Technology | Status (2026-11-06) |
|---|---|---|
| Hidden WiFi cameras | ESP32-S3 WiFi radio listening passively: who transmits, how much, how strongly; maker from the address (vendor prefix rules); signal strength for the hot/cold locator | on the board; found the bench camera. A Panasonic 4K camera was missed (maker not in the list) |
| Cameras with no radio (SD card) | MLX90640 thermal camera; one heat detector on the laptop or phone, with a local-contrast rule and two trained small-target models (ADGFNet-Lite, SPIRE) voting inside it | working on laptop and phone; with 1 s smoothing the rule holds the close-range camera 45 of 382 frames, ADGFNet 16 |
| Bluetooth trackers (AirTag, SmartTag, Tile, Find Hub tags) | ESP32-S3 Bluetooth radio, passive scan; tracker type and owner state from the broadcast (AirGuard's rules) | on the board, not yet tested with a real tag |
| Pairing with a phone | the same Bluetooth radio as a small server; the Android app shows devices, drives the locator and runs the heat models | verified: board link over BLE from a laptop (MTU 517, 1.9 fps thermal, commands) and the app on a Pixel 11 Pro paired over BLE with the real board; USB-C cable mode built, not yet tried |
| Cellular GPS trackers (Tracki) | WiFi and Bluetooth only catch their side radios; the cellular signal itself needs a separate detector (AD8317 and an LTE antenna) or the RTL-SDR on the bench | not built |
| Recording smart glasses | maker prefixes for Meta and Luxottica; Bluetooth broadcasts still to be recorded | partial |
| Showing results | 128×64 OLED (4 pages), buzzer, laptop viewer | working |

[`CLAUDE.md`](CLAUDE.md) has the same map with build commands and project
rules, for anyone (or any coding assistant) working on the code.

## Purchases

[Confirmed purchases and uses](docs/PURCHASES.md) lists the prototype parts,
test devices, receipt links and recorded costs, with one sentence on each item’s role.

## Code

| Path | What it is |
|---|---|
| [`Phygital.ino`](Phygital.ino) | XIAO ESP32-S3 sketch: thermal camera, WiFi sniffer, vendor check, camera locator, Bluetooth tracker scan, OLED and buzzer |
| [`vendor_prefixes.h`](vendor_prefixes.h) | the vendor prefix rules compiled into the sketch |
| [`thermal/`](thermal/) | laptop side: runs the thermal camera detectors on the board's frames ([how to run](thermal/README.md)) |
| [`tools/gen_vendor_header.py`](tools/gen_vendor_header.py) | regenerates `vendor_prefixes.h` from the CSV |
| [`tools/survey.py`](tools/survey.py) | on/off survey: records everything the board hears and shows what appears only while a device is on |
| [`tools/bridge.py`](tools/bridge.py) | relays the board's USB serial over TCP so the app in the Android emulator can use the real board (or a recording) |
| [`app/`](app/) | Android app (Kotlin, Compose): pairs with the board over Bluetooth, lists devices, hot/cold locator, runs the heat detectors on the phone ([how to run](#phone-app)) |
| [`thermal/export_onnx.py`](thermal/export_onnx.py) | exports the heat models to ONNX for the app |
| [`docs/flows/`](docs/flows/) | one-page explainer of every algorithm as a flow (Wi-Fi, Bluetooth, thermal, locator, fusion) with thresholds, formulas and source links; `python3 -m http.server 8787 --directory docs/flows` → localhost:8787 |
| [`experiments/cellular_test/`](experiments/cellular_test/) | experiment: the same raw-I/Q path tuned to cellular uplink (LTE B2/B25, 5G n41) with a walk protocol to find transmitters that stay with the person (Tracki, a recording phone); GPL-3 |
| [`experiments/esp_sdr_probe/`](experiments/esp_sdr_probe/) | experiment: the S3 radio as a crude SDR (raw I/Q via esp-sdr's dump engine) to tell Wi-Fi from Bluetooth bursts; GPL-3, separate from the product sketch |
| [`docs/SUMMARY.md`](docs/SUMMARY.md) | the short version: each sense in plain words, what is shown vs claimed, the fusion plan, decisions |
| [`docs/TECH_REPORT.md`](docs/TECH_REPORT.md) | tech report: how each sense is used, the formulas, the fusion model, results so far and the test plan |
| [`docs/TESTING.md`](docs/TESTING.md) | scenario test plan: ten real-life situations to replay with the hardware, with the devices used and what is expected ([summary](#scenario-test-plan)) |
| [`docs/FUSION.md`](docs/FUSION.md) | sensor fusion plan: weights, entity linking, locating with any mix of senses, "following you" |
| [`docs/HARDWARE.md`](docs/HARDWARE.md) | parts on the device and enclosure constraints, for design iterations |
| [`phygital/`](phygital/) | laptop dashboard (sweep, device list, hot/cold finder); run `pip install -e .` then `phygital serve --source sim` for mock data |
| [`firmware/sensor_node/`](firmware/sensor_node/) | PlatformIO sensor-node firmware that streams raw readings to the dashboard |
| [`tests/`](tests/) | `pytest` tests for the dashboard detectors |
| [`docs/`](docs/) | design decisions, serial protocol, research notes, vendor list, screenshots |
| [`data/thermal_runs/`](data/thermal_runs/) | sample recordings: thermal frames, detector output and the board's Wi-Fi reports ([description](data/thermal_runs/README.md)) |

## Scenario test plan

To test reliability we replay ten situations a person could actually face,
each with the devices to use and what the system should do. The full plan is
in [`docs/TESTING.md`](docs/TESTING.md). None has been run yet, and the
scenarios still need checking against the interview notes.

1. Meta glasses recording a woman in the street
2. Tracki hidden in a car
3. Spy camera hidden in a room
4. CCTV cameras in the iLab
5. Android phone recording a person
6. AirTag slipped into a bag
7. Person following the tester over time
8. Spy camera in the room next door
9. Several devices at once
10. First-time user sweeps a rental room

Scenarios 2, 4, 5 and 7 mostly measure known gaps (cellular trackers, cabled
or 5 GHz cameras, phones), so a partial fail there is expected.

## Using the device

The device has two screens: the expansion board's 0.96" OLED and, since
2026-11-19, a 2.8" colour touch screen (Haldzemo 240×320 IPS, ILI9341V over
SPI, FT6336G capacitive touch on the shared I2C bus; wiring in `tft_ui.h` and
`docs/HARDWARE.md`).
Both show the same four pages. On the OLED they are called HEAT / WIFI /
LOCATOR / TRACKERS; the touch screen uses the app's words, **Heat / Sweep /
Locate / Trackers**, with the app's look: cream-to-sky background, white
cards, navy text, ember for a lead, HIGH / MED / LOW badges, a tab bar.

On the touch screen: **tap a tab** to change page, **tap the speaker** in the
header for sound on/off, **tap a signal** on Sweep or Trackers to make it the
locator target (jumps to Locate), and on Locate **NEXT TARGET** / **AUTO**.
The header's phone glyph turns navy while the app is connected, and the dot
next to it is green when nothing was found, ember when something was. On the
button (D1), **two quick presses** go to the next page and **one press**
turns the sound on or off; the OLED and the touch screen always show the same
page, as does the app's Profile → "Its own screen".

**Discreet mode** (2026-11-24): **three quick presses** turn the board into a
plain power bank. Both screens show only a battery and a percentage for 10 s
after a press or a tap, then go dark. The buzzer is silent, and there are no
toasts and no phone glyph. Touches and holds do nothing. The radios and a
bonded phone keep working underneath. The mode is saved, so the board restarts
as the power bank. Three quick presses again (or `DISCREET,0`) bring it back.
The percentage is made up (it starts at 86 % and slowly drops). Its
Bluetooth name changes too: strangers scanning see "Power Bank" instead of
"Phygital" (a phone that already paired keeps its own saved name). The apps' **Hide** sends `DISCREET,1`
too, and typing the unlock code sends `DISCREET,0`, but only if Hide was what
disguised the board.

| Page | Shows | Sound |
|---|---|---|
| HEAT | thermal image and the heat verdict: `CAMERA?` (a lead) from the board's own R rule, or the phone/laptop's verdict (`CAMERA!` when strong) with R/A/S flags underneath | one chirp on a lead, two when strong |
| WIFI | devices heard and the makers matched by the vendor rules (`!` = suspect) | none |
| LOCATOR | hot/cold for one target device, using its Wi-Fi and/or Bluetooth signal (strongest wins). AUTO follows the top suspect; **hold the button 0.7 s** to step through the candidates; the app can pick any | clicks faster as you get closer |
| TRACKERS | Bluetooth trackers heard in the last minute (`!` = away from its owner) | clicks faster as you get closer to the strongest tracker |

The HEAT page shows `WIFI ALERT`, `TAG ALERT` or `WIFI+TAG` when the other
pages have found something.

The device works alone or paired with the phone app. Paired, every page shows
a small phone glyph in the top-right corner (bottom-right on HEAT), a toast
says `APP LINKED` / `APP OFF` when the link changes, and the app's *Find
device* makes the board chirp and show `APP: HERE`. The app shows the same
information with more room, mirrors and switches the board's page, picks the
locator target, and runs the heat detectors itself (no laptop needed).

The thermal camera is optional. Without it the board starts on the WIFI page,
the HEAT page says the camera is missing, and Wi-Fi, Bluetooth and the locator
work as usual. The board looks for the camera every 5 s, so it can be plugged
in (or comes back after a loose cable) without a restart.

## Phone app

[`app/`](app/) is an Android app after the Figma "UI Iteration · Draft v1"
screens (navy on a warm-to-cool gradient, frosted cards, calm wording) with
four tabs:

- **Sweep**: the room (tap the title to name it), a *Companion* chip with the
  link state, a radar of the signals the board hears (distance from the
  centre follows RSSI; the angle is spread evenly and means nothing, the board
  has no bearing), the ranked list with HIGH / MEDIUM / LOW badges (rule
  weight 70+ / 50–69 / 30–49), two companion tools, **Locate** (ring gauge,
  warmer/colder, clicks on/off) and **Heat** (the thermal image with the one
  heat verdict), and a four-step sweep guide (tap *next*).
- **Log**: detection history, kept on the phone only (`filesDir/log.jsonl`):
  a connected session is one sweep; a device is logged once per sweep the
  first time it is heard at weight ≥ 30, a strong heat verdict once a minute.
  24 h / 7 days / 30 days / all, counts, a 7-day bar, rows with badges, and
  *Export evidence report* (CSV through the share sheet).
- **Help**: *Call 911* and four support lines (opens the dialer; the user
  presses call), with a note that calls show in the phone's history.
- **Profile**: the **companion device** card, the app's view of the board's
  standalone screen: Connected / Searching / Not connected, transport and
  "synced n s ago", model, firmware (from `INFO`), sensors, link; the page
  the board's own screen is on (HEAT / WIFI / LOCATOR / TRACKERS, tap to
  switch = `PAGE,n`), *Find device* (`PING`: toast + chirp on the board) and
  *Unpair*. Below it: *Silent companion* (= `SOUND,0`, the board stays silent),
  room name, data & privacy (clear the log), the **Debug** switch that
  adds a fifth tab (raw lines, a command box, the transport choice, the S
  model), and **Discreet mode**. With discreet mode on, the app opens as a
  weather app (saved cities to swipe between, hourly and 10-day forecasts,
  pull to refresh). Each of 71 built-in cities has its own local time, day or
  night sky and typical climate. With *Live weather* on (the default), saved
  cities from that list show real weather from Open-Meteo: only their
  coordinates are sent, never a name or a search. The launcher shows it as "Weather" with a
  weather icon (Android; on iOS only the icon changes). Typing the code in its
  city search opens the app. **Hide** (last tab) disguises the app and the
  board together. An **emergency contact** with a *help city* can be set:
  searching that city opens a text to the contact with the user's message
  (and a map link if they allowed location). The user still presses Send.

A first-launch welcome screen explains the app and that the log never leaves
the phone. There is no account: the design's log-in screen is not built.

Three ways to connect:

- **Bluetooth** (a real phone): tap *pair*. The board advertises as
  `Phygital`; the app streams the same lines it would print over USB plus
  the thermal frames, and sends commands back (`docs/PROTOCOL.md`, section A).
- **USB-C cable** (a phone, no battery needed): plug the board into the phone; Android offers to open the app, which then reads the board over the cable and powers it. Bluetooth stays available; the cable is only preferred while a board is attached.
- **Bridge** (the Android emulator, which has no Bluetooth): debug → bridge →
  connect. `tools/bridge.py` on the laptop relays the board's USB serial
  over TCP; with `--replay` it plays a recording and fakes three devices, so
  the app can be tried with no board at all.

The heat detectors run on the phone: the R rule is ported line for line
(`Thermal.kt`), ADGFNet-Lite runs from `assets/adgf.onnx` (MIT, committed),
and SPIRE from `assets/spire.onnx` **only in debug mode and only if the file
is present** (it is not committed: no license; `thermal/export_onnx.py`
creates both files from the downloaded weights). The phone answers the board
with the same `DET` line the laptop sends, so the board's screen and chirp
work the same way.

Build and run (first build downloads Gradle and the Android libraries):

    export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
    export ANDROID_HOME="$HOME/Library/Android/sdk"
    cd app && ./gradlew assembleDebug                      # app/app/build/outputs/apk/debug/app-debug.apk
    $ANDROID_HOME/emulator/emulator -avd phygital &       # or plug in a phone with USB debugging
    $ANDROID_HOME/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
    .venv/bin/python tools/bridge.py --port /dev/cu.usbmodem1101   # or --replay <frames.csv>

In the emulator: Profile → Debug on → Debug tab → bridge → connect.

## Heat-based detection

The board streams each 32×24 thermal frame (4 per second; the sensor runs at
8 Hz chess mode) to the laptop or the phone, which runs **one heat detector**.
Inside it, the frames of the last second are averaged, three methods look at
the smoothed frame, each keeps only spots that persist, and they vote: one
method holding a spot is a *lead*, two or more agreeing is *strong*. That
verdict goes back to the board (`DET,…,heat`): a circle on the spot, one chirp
for a lead, two for strong. The three methods stay visible for debugging:

| Method | Name | What it is | Source | License |
|---|---|---|---|---|
| R | Rule check | Hand-written: a spot warmer than all 8 blocks around it (local contrast), not on the frame edge, not a motion smear from the sensor's interleaved readout | ours | |
| A | ADGFNet-Lite (code released Jul 2026; paper under review) | Trained model, 0.12M parameters, IRSTD-1K weights; combines learned layers with fixed local-contrast and edge checks | [kuaileBenbi/ADGFNet](https://github.com/kuaileBenbi/ADGFNet) | MIT |
| S | SPIRE (arXiv Apr 2026; ECCV 2026 per the authors' citation) | Trained model, 0.29M parameters, SIRST4 weights; outputs the centre point of each small hot spot | [NIRIXIANG/SPIRE-IRSTD](https://github.com/NIRIXIANG/SPIRE-IRSTD) | none: research use only |

Each method counts a spot only once it stays in place for two thirds of the
frames of the last 1.5 s (4 of 6 at 4 fps), so a hand passing through never
triggers; smoothing first removes the pixel noise the 8 Hz readout adds.
Both models come from infrared small-target detection and were trained on
long-range images of drones and ships, not on indoor 32×24 frames. They are
downloaded by [`thermal/fetch_models.sh`](thermal/fetch_models.sh) rather than
committed, since SPIRE has no license.

First live test (2026-11-03): with the camera held 20–30 cm away it showed as
an evenly warm block of about 6×6 pixels, 28–30 °C against a 25 °C room. R
held it in some frames; A and S scored 0.00 and 0.04, because at that range
the camera is no longer the tiny spot they were trained on. Which detector
works best is still open: next is testing at several distances (20 cm, 50 cm,
1 m) and against look-alikes such as chargers. The two models are small enough
to run on the ESP32-S3 later; for now they run on the laptop.

## Vendor prefix rules

[`data/vendor_prefixes.csv`](data/vendor_prefixes.csv) lists the 1,210
address prefixes we treat as evidence, built from the IEEE registry (MA-L,
MA-M and MA-S lists, November 2026). Each row gives the prefix, the registered
company, the rule group, the device category it points to and a weight.
[`docs/VENDORS.md`](docs/VENDORS.md) is the same list grouped by company.

| Rule group | Points to | Weight | Prefixes |
|---|---|---|---|
| Known device (confirmed on our bench) | camera | 0.95 | 1 |
| Placeholder (`00:00:00`, `00:11:22`, `12:34:56`, `aa:bb:cc`) | camera | 0.3–0.45 | 4 |
| Camera brands (Hikvision, Dahua, EZVIZ, Ring, Wyze, Reolink…) | camera | 0.7 | 199 |
| Camera chips (AltoBeam, iComm, Beken, Ingenic, SigmaStar…) | camera | 0.5 | 119 |
| GPS tracker makers (Teltonika, Queclink, Concox, Invoxia…) | GPS tracker | 0.6 | 18 |
| Cellular modules (Quectel, SIMCom, u-blox, Fibocom…) | GPS tracker | 0.45 | 158 |
| Smart-glasses makers (Meta Platforms, Luxottica) | glasses | 0.5 | 18 |
| Generic IoT chips (Espressif, Tuya, AzureWave, AMPAK…) | camera | 0.15 | 681 |

The sketch checks every WiFi transmitter it hears against these rules on the
board itself (`vendor_prefixes.h`, regenerate with
`python tools/gen_vendor_header.py` after editing the CSV) and prints
`[VENDOR]` lines; weight 0.30 or more counts as a suspect and raises the WiFi
alert.

A prefix alone is a lead, not a verdict: many brands own no prefix and ship
their chip maker's, and the same chips power plugs and light bulbs. The weights
are starting estimates to be fitted on labelled bench recordings.

Known gap (2026-11-04): a Panasonic 4K camera on the bench was not identified.
Panasonic is not in the list. Adding it as a camera brand would also flag
Panasonic TVs and appliances, so it needs its own lower weight or a check on
the traffic, not only the prefix.

## Bluetooth trackers

The board also listens for Bluetooth tracker broadcasts. The scan is passive:
it never connects to a tag or sends anything. Trackers are recognised by what
they advertise, using the same rules as the open-source
[AirGuard](https://github.com/seemoo-lab/AirGuard) app (Apache 2.0):

| Tracker | What we match | Owner state |
|---|---|---|
| AirTag, other Find My items | Apple data `0x12`, status byte type 1 (AirTag) or 2 (accessory) | away when the long form (`0x19`) is sent, near otherwise |
| Samsung Galaxy SmartTag | service data `FD5A` whose first byte matches `0x10` (mask `0xF8`) | from the low 3 bits of that byte: away, near or unknown |
| Google Find Hub tags (Chipolo, Pebblebee, Moto Tag…) | service `FEAA` frame `0x40`/`0x41`; phones (flags `0x02`) skipped | away for `0x41` (4 h or more from owner), otherwise unknown |
| Tile, older Chipolo, Pebblebee | service `FEED`, `FE33`, `FA25` | not advertised |
| Smart glasses (lead) | company ID `01AB`/`058E` (Meta, also on Quest headsets), `0D53` (Luxottica), `03C2` (Snap) | not advertised |
| Tracki (lead) | advertised name contains "tracki" | not advertised |

A tracker counts as a suspect unless it reports that its owner is near. That
fits a room or car sweep, where the owner is not present. Your own Tile will
also show up, since Tile does not say whether its owner is near. AirPods and
other Apple devices are ignored.

For each tracker the board prints a `[TAG]` line every 5 s with its address,
type, owner state, signal strength and how long it has been heard. The
TRACKERS page lists them, and the buzzer clicks faster as the strongest one
gets closer.

Limits:

- Addresses rotate (AirTag once a day when away, SmartTag every 15 min), so
  one tag can reappear under a new address.
- We cannot see who owns a tag or where it reports to.
- The glasses and Tracki rows are leads, not confirmed on our bench: Meta's
  company IDs also appear on Quest headsets, and a Tracki may only advertise
  while pairing. The on/off survey (next section) is how we confirm them.
- The board (`classifyTag()` in `Phygital.ino`) and the dashboard
  (`match_ble()` in `phygital/signatures.py`) use the same rules; change both
  together.

## Learning a new device: the on/off survey

To find out what an unknown device sends (first target: Tracki), record what
the board hears with the device off, then on, and compare. This is the same
test that found the bench camera.

    # device OFF or far away, 2 minutes
    .venv/bin/python tools/survey.py record --port /dev/cu.usbmodem1101 --label tracki_off
    # device ON next to the board, 2 minutes; move it now and then
    .venv/bin/python tools/survey.py record --port /dev/cu.usbmodem1101 --label tracki_on
    .venv/bin/python tools/survey.py diff --on data/surveys/tracki_on.csv --off data/surveys/tracki_off.csv

`record` turns on the board's survey mode (`SURVEY,1`). Every 5 s it then lists
every Bluetooth advertiser (`[ADV]`, with the raw advertisement) and every Wi-Fi
transmitter (`[DEV]`), not only the ones it recognises. `diff` lists what was
seen in at least 30% of the "on" windows and never in the "off" windows:
Wi-Fi devices by address, Bluetooth devices by signature (company ID, service
UUIDs, name), because Bluetooth addresses rotate. A candidate that repeats
across two on/off pairs becomes a rule in `classifyTag()` or the vendor list.

For a cellular tracker, expect little: its Bluetooth may only be on while
pairing, and its Wi-Fi scan for location may be passive, which the board
cannot hear. Moving it helps, since trackers report on motion. Recordings hold
other people's addresses, so `data/surveys/` stays local.
