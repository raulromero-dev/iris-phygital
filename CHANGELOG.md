# Changelog

What changed between commits and why, newest first, so teammates (and their
Claude sessions) can catch up after a `git pull` without reading every diff.
Add an entry with every commit: date, author, branch, what changed, why, and
anything the next person needs to do.

## 2026-11-06 · Raul · `main` · Bluetooth rules aligned between board and dashboard

**Same tracker rules on the board (`Phygital.ino`) and the dashboard
(`phygital/signatures.py`).** They had drifted apart.

- Dashboard, `match_ble()`:
  - **Bug fix:** the Apple status byte was read with `& 0x18` instead of
    AirGuard's `& 0x30 >> 4`, so separated **AirPods (0x30) were labelled
    AirTag** and other Apple devices (0x00) "Find My accessory". Now: 1 AirTag,
    2 accessory, 0 and 3 ignored.
  - Google Find Hub: Android phones (advertising flags `0x02`) are skipped, as
    on the board. Needs the new `flags` field below; older firmware sends none
    (`-1`) and behaves as before.
- Sensor node (`firmware/sensor_node/src/main.cpp`): `ble` lines now carry
  `flags` (advertising flags byte, `-1` if absent). `phygital/protocol.py`
  parses it; `docs/PROTOCOL.md` documents it.
- Board, `classifyTag()`:
  - SmartTag now needs AirGuard's check (first service-data byte `& 0xF8 ==
    0x10`), as on the dashboard; `FD5A` alone no longer counts.
  - Adopted the dashboard's leads: glasses company IDs (Meta `01AB`/`058E`,
    Luxottica `0D53`, Snap `03C2`) and an advertised name containing "tracki".
    Shown on the TRACKERS page with owner state `?`.

**Tested:** pytest 29 passed (new tests for the Apple status byte and Find Hub
phones). Board rules run on the laptop against 12 sample advertisements (AirTag,
AirPods, SmartTag good/bad, FD5A in UUID list, Find Hub phone, Meta,
Luxottica, Snap, Tracki name, unrelated name, Tile): all as expected.
`Phygital.ino` compiles (arduino-cli, core 3.3.11). Sensor node: `pio run -e
xiao_esp32s3` succeeds before and after the change (answers Aaron's request
below). Not flashed: no board connected.

**Next person:**
- `pio run` for the `xiao_esp32c6` env fails with `Unknown board ID
  'seeed_xiao_esp32c6'`: the pinned pioarduino 51.03.07 platform has no board
  file for it. This predates Aaron's change.
- Not built with the Arduino IDE/core 3.x after adding `flags` (NimBLE-Arduino
  isn't installed in Raul's Arduino libraries); `getAdvFlags()` exists in
  NimBLE-Arduino 2.x, so it should build.
- The glasses and Tracki rules are leads; confirm them with
  `tools/survey.py` on the bench.

## 2026-11-06 · Raul · `main` · earlier commits today (summary)

- `9ab8320` Bluetooth tracker scan in `Phygital.ino`: passive scan, AirGuard
  rules, TRACKERS page (4th), `[TAG]` serial lines, TAG ALERT on the heat page.
- `c461bc3` `CLAUDE.md` and a "What we use for what" table in the README.
- `86ced1f` Added the dashboard (`phygital/`), `firmware/sensor_node/`, tests
  and design docs to the repo; real device addresses in tests masked.
- `c6ccf58` Survey mode (`SURVEY,1`, `[ADV]`/`[DEV]` lines) and
  `tools/survey.py` for on/off tests; thermal camera optional (no halt, retried
  every 5 s, I2C probe before `mlx.begin()` because it allocates on every call).

## 2026-11-06 · Aaron · merged `fix/sensor-node-esp32-core3` into `main`

Merged on top of Raul's `c6ccf58` (survey mode, optional thermal camera); no
conflicts. **Raul: please run `pio run` in `firmware/sensor_node/` once** to
confirm the NimBLE 2.x change builds with PlatformIO (only the Arduino CLI build
was tested). The entry below has the details.

## 2026-11-06 · Aaron · `fix/sensor-node-esp32-core3`

**Sensor-node firmware runs on arduino-esp32 3.x (Arduino IDE), BLE included.**

- `firmware/sensor_node/src/main.cpp`
  - `wifiBegin()`: calls `esp_event_loop_create_default()` before
    `esp_wifi_init()`. Core 3.x no longer creates the default event loop, so the
    board logged `wifi:failed to post WiFi event=43` and reboot-looped.
  - BLE scan ported to NimBLE-Arduino 2.x: `NimBLEScanCallbacks` +
    `onResult(const NimBLEAdvertisedDevice*)`, `setScanCallbacks()`,
    `setMaxResults(0)` (stream, don't store), `start(0, false)`. Same behaviour
    as before: passive scan, every advertisement reported, same JSON `ble` line.
- `firmware/sensor_node/platformio.ini`: `NimBLE-Arduino@^2.3.0` (was `^1.4.2`).

**Why:** flashed from the Arduino IDE (core 3.3.12), the old firmware crashed at
boot. After the event-loop fix it still crashed (`assert failed: xQueueGenericSend`
in the thermal task's I2C read, plus `block_locate_free` heap corruption). With
BLE disabled it ran fine, so NimBLE 1.4 is incompatible with core 3.x; 2.x fixes it.

**Tested:** Arduino CLI 3.3.12 on a XIAO ESP32-S3 + MLX90640. ~200 `ble`
messages/s plus `ap`, `tx`, `probe`, `dwell` and `ir` lines, no reboots. The
dashboard (`phygital serve --source serial:...`) shows live thermal and flags
Find My / Tile tags. **Not tested with PlatformIO**: please run `pio run` once.

**Build with the Arduino CLI** (copy `src/main.cpp` to `sensor_node/sensor_node.ino`):
`--fqbn esp32:esp32:XIAO_ESP32S3:CDCOnBoot=default,USBMode=hwcdc`, libraries
NimBLE-Arduino 2.x, Adafruit MLX90640, Adafruit DRV2605. If upload can't connect
because the board is crash-looping, hold B while plugging in USB.
