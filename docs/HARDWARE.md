# Phygital: hardware inventory for design iterations

Status as of 2026-11-07. Use this to sketch enclosure and layout options. Sizes
marked "measure" are not confirmed; measure the parts on the bench before a
design is frozen.

## What the device does

A handheld that a person sweeps around a room, car or bag to answer "Am I
being monitored?", without joining any network. It looks for hidden WiFi
cameras, Bluetooth trackers (AirTag, SmartTag, Tile…), cellular GPS trackers
and recording smart glasses. It shows results on a small screen and guides the
person "hot or cold" with clicks, like a metal detector. Users are
non-experts, often women checking a rental or their car, so it should feel
discreet, calm and easy to hold in one hand.

## Parts on the device now

| # | Part | What it does | Size | Interface | Design notes |
|---|---|---|---|---|---|
| 1 | Seeed XIAO ESP32-S3 | Main computer. Its radio listens to WiFi (2.4 GHz) and Bluetooth | 21 × 17.8 mm | plugs into #2 | USB-C on one short edge: keep it reachable (charging, laptop link) |
| 2 | Seeed XIAO Expansion Board | Carrier board with the screen, button, buzzer, battery charger and sensor ports | ≈ 58 × 42 mm, ≈ 14 mm tall with the XIAO (retailer figure; measure) | – | Sets the minimum footprint. Has 2× Grove I2C, 1× Grove UART, 1× Grove A0/D0, battery socket (JST 2.0), microSD slot, clock coin cell, reset button |
| 2a | 0.96" OLED, 128 × 64, monochrome | Shows the 4 pages: HEAT, WIFI, LOCATOR, TRACKERS | on #2 | – | Needs a window; readable at arm's length, small text |
| 2b | User button (D1) | One press: sound on/off. Two quick presses: next page. Three: discreet mode (power bank decoy) | on #2 | – | Must be pressable through the case, ideally by thumb while holding |
| 2c | Passive buzzer (A3) | Hot/cold clicks, alerts | on #2 | – | Needs a sound opening |
| 3 | 2.4 GHz antenna: **Taoglas FXP70.07.0053A** (since 2026-11-20; replaces the small flexible antenna that comes with the XIAO) | WiFi and Bluetooth reception | flexible patch with adhesive back, IPEX/U.FL cable; measure | U.FL | Datasheet Rev F (SPE-12-8-013-F): tuned to sit **on plastic** (on 2 mm ABS: ~64 % efficiency, peak 1.1 dBi; in free space: ~31 %, −1.9 dBi). Older listings quote 80 % / up to 5 dBi; trust Rev F. Stick it to the inside of a plastic wall, ≥ 5–10 mm from the expansion board's copper, the battery and the user's grip: metal that close detunes it by an unknown amount, and a mount that shifts changes readings between spots. **Now (2026-11-20):** on the inside wall of the printed shell (moved from the back of the expansion board). Until the final enclosure exists, keep it there or use a stand-in mount (FXP70 on a ~2 mm plastic card, 5–10 mm foam spacer off the board, same orientation and cable path every time, photographed) and note the mount with every recording. **A/B test (2026-11-20):** TK camera in live view ~3 m away, board unmoved, 30 s each: FXP70 on the inside of the shell wall **−57 dBm** (SD 1.0 dB); taped on the back of the expansion board **−68 dBm** (SD 0.9 dB). Mount it on the shell wall, not the board: ~11 dB more (moving the antenna also shifts and turns it, so the exact figure varies with the mount; the direction is clear). Right next to the camera it read −28 dBm. Against the bench antenna (−49 dBm at 4.5 m on 2026-11-16), roughly 8–11 dB weaker. **Distance curve on the wall mount (2026-11-20, MAP.md):** −52 dBm at 1 m, −53 at 2 m, −56 at ~3 m, −61 at 5–6 m (fit ≈ −51 dBm at 1 m, n ≈ 1.2). **Bench note (2026-11-13):** every RSSI number recorded before 2026-11-20 (locator labels, −65 dBm "near", bench results, the 2026-11-16 spot walk) was taken with a **dual-band 2.4/5.8 GHz SMA rubber-duck antenna labelled 8 dBi** (likely its 5.8 GHz figure; the ESP32-S3 only uses 2.4 GHz) on a U.FL-to-SMA pigtail. Re-check the RSSI thresholds on the FXP70 in its final mount |
| 4 | MLX90640 thermal camera, 32 × 24 pixels, 55° view | Finds warm electronics (camera chips run warm) | measure (breakout board) | Grove I2C cable | Must face forward with a **clear opening**: glass and most plastics block thermal infrared. Keep it away from the warm XIAO and battery. Needs ~2 min warm-up. Optional: the device works without it |
| 5 | Haptic hub: TCA9548A I2C multiplexer (0x70) + four DRV2605L drivers (0x5A each), one vibration motor per driver (fitted 2026-11-29) | Hot/cold by touch on LOCATE and TRACKERS: stronger, faster and more motors as the target gets closer | measure | Grove I2C (same bus as #4) | Motors on mux channels **0 front, 2 left, 4 right, 7 back** (scan 2026-11-29, DRV2605L device id 7 on each). Mount each motor against the shell wall it names, so the four positions can be told apart in the hand. Driven as ERM motors in open loop (`HAPTIC_LRA` in config.h if they turn out to be LRAs). `HAPTIC,T` buzzes them front, left, right, back to check the placement. Also on the bus: 0x51 (the expansion board's clock) and 0x6B (not identified yet) |

Optional in the firmware but not used by `Phygital.ino` today:

| Part | Status | Design notes |
|---|---|---|
| (none at the moment) | | The DRV2605L haptics moved into the main device on 2026-11-29 (part 5 above) |

## Power (decided requirements, battery not yet installed)

- Target: **≥ 10 h always-on** (~158 mA) and **≥ 24 h duty-cycled**, aiming for
  46 h (~37 mA).
- Recommended battery: 1-cell LiPo, 2500 mAh, with protection circuit, JST-PH
  2.0. Example: Adafruit #328, **50 × 60 × 7.3 mm**. A 2000 mAh pack
  (60 × 36 × 7 mm) fits better but falls short of 10 h always-on once it ages.
- Planned: a dedicated charger board (bq24074; the XIAO's own charging is too
  slow for this battery) and a power switch on the load side.
- The battery is the largest flat part: it can sit under the expansion board
  (stacked) or beside it (thinner but wider device).

## Planned or candidate additions (reserve space for these)

| Part | Purpose | Size / interface | Placement |
|---|---|---|---|
| XIAO ESP32-S3 **Sense** (replaces #1) + 2–4 infrared or red LEDs | Lens finder: spots camera lenses by their reflection | same footprint as #1 plus a small camera daughterboard; LEDs on a free pin | Camera and LEDs side by side, facing forward, **next to each other** (reflection only shows when the light is beside the camera) |
| VL53L5CX laser depth sensor (alternative lens finder, experimental) | Same purpose, no board swap | small breakout; Grove I2C | Forward-facing, clear window (works through thin clear cover) |
| XIAO ESP32-C5 (future replacement for #1) | Also hears 5 GHz WiFi cameras | XIAO footprint | Same as #1 |
| Cellular detector (AD8317 power detector + LTE antenna + filter) | Senses GPS trackers' cellular bursts on the device | small board + antenna ~5–10 cm | Antenna away from metal; may suit a fold-out or edge antenna |

Off-device, connected to a laptop: tinySA Ultra spectrum analyzer (pocket
size, ~$150) for cellular trackers. It doesn't need to fit in the enclosure.

## Must-haves for any enclosure

1. Forward face: thermal camera opening, and later the lens-finder camera +
   LEDs, all pointing the same way, so the person "aims" the device.
2. Screen visible while aiming; button under the thumb.
3. USB-C reachable for charging and laptop connection.
4. Sound opening for the buzzer (or room for the vibration motor).
5. Antenna not covered by metal, the battery or a gripping hand.
6. Heat: separate the thermal camera from the XIAO and battery, which warm up.
7. Reachable reset button and microSD slot are nice-to-have, not required.

## Questions to explore in design variations

- Form: phone-like slab, wand/flashlight shape (aim and sweep), or a compact
  puck that fits a pocket?
- Stacked (battery under the boards, thicker) or side by side (thinner, larger)?
- Discreet look (could pass as a power bank) vs. visibly a safety tool?
- One-handed use: where do the thumb (button) and eyes (screen) land while the
  front faces a wall or under a car?

## Touch screen (added 2026-11-19)

Haldzemo 2.8" IPS 240×320 capacitive touch module (Amazon B0G8Z6NS9B):
ILI9341V panel over 4-wire SPI, FT6336G touch over I2C (0x38), 14-pin
2.54 mm header plus a 0.5 mm FPC seat, onboard level shifter, 5 V or 3.3 V
(dimmer backlight on 3.3 V), micro-SD slot unused. Wiring to the XIAO through
the expansion board headers:

| Screen pin | XIAO | Note |
|---|---|---|
| VCC | 5V | 3V3 also powers it, dimmer |
| GND | GND | |
| LCD_CS | D0 (GPIO1) | |
| LCD_RST | D6 (GPIO43) | UART0 TX, free with USB CDC |
| LCD_RS (DC) | D9 (GPIO8) | hardware MISO, unused since the panel's SDO is not wired. **Not D2**: GPIO3 through the expansion board's SD-CS net never reached the panel (commands worked, pixel data did not, bench 2026-11-19) |
| SDI (MOSI) | D10 (GPIO9) | hardware SPI |
| SCK | D8 (GPIO7) | hardware SPI |
| LED | n/c | backlight on by default |
| SDO (MISO) | n/c | |
| CTP_SCL / CTP_SDA | D5 / D4 | the OLED + MLX90640 bus |
| CTP_RST | D7 (GPIO44) | |
| CTP_INT | n/c | the touch chip is polled at 25 Hz over I2C |
| SD_CS | n/c | |

Driver: Adafruit ILI9341 at 40 MHz over `SPI.begin(SCK, -1, MOSI, -1)` (no MISO; `TFT,<hz>` retunes live), a full-screen canvas in PSRAM (build with `PSRAM=opi`), own
FT6336 polling driver (register 0x02 count, 0x03–0x06 X/Y). Orientation and
touch mirroring are constants at the top of `tft_ui.h`.

The panel needs colour inversion (`invertDisplay(true)`, command 0x21): without it cream shows as dark navy and ember as cyan. `tft_ui.h` sets it at init and the 2 s self-heal re-sends it. This was the "old colours" seen on 2026-11-19/20.
