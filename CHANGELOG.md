# Changelog

What changed between commits and why, newest first, so teammates (and their
Claude sessions) can catch up after a `git pull` without reading every diff.
Add an entry with every commit: date, author, branch, what changed, why, and
anything the next person needs to do.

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
