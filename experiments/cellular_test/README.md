# cellular_test: devices with no Wi-Fi or Bluetooth footprint (experiment)

Target: cellular transmitters near the person. Two cases:

- **a device left in the room** (a camera uploading over LTE, a phone propped
  up and streaming): static, continuous wide uplink;
- **a device that stays with the person** (a Tracki in the bag, a phone
  following them): the level does not change while they walk away from the
  room's other sources. Co-movement replaces identity, which raw I/Q cannot
  give.

Based on [ESPARGOS/esp-sdr](https://github.com/ESPARGOS/esp-sdr) (GPL-3.0-or-later);
this folder is GPL-3 and separate from the product firmware. The capture
path and its caveats are those of `experiments/esp_sdr_probe` (hardware AGC,
no DC recalibration, heap-fenced aperture, ~1 ms snapshots).

## What the ESP32-S3 can reach

| Uplink band | MHz | Carriers (US) | Reachable |
|---|---|---|---|
| LTE B2 / B25 | 1850–1915 | T-Mobile, AT&T; the NYU Tracki was at 1877.5 (T-Mobile B2) | **yes**, LO-divider path (1842–2209) |
| 5G n41 / LTE B41 (TDD) | 2496–2690 | T-Mobile's main 5G layer | **partly**, direct up to ~2650 |
| B4 / B66 | 1710–1780 | AT&T, Verizon, T-Mobile | no |
| B12 / B13 / B5 / B71 | 600–850 | all | no |
| n77 C-band | 3300–3800 | AT&T, Verizon | no |

So a T-Mobile phone or tracker is the realistic target; a Verizon phone on
700/1700 MHz is invisible to this receiver (the NYU tinySA covers those).

## What the sketch does

- Tunes 1842–2650 MHz (`f`), with esp-sdr's 6/5 LO divider below 2210.
- Captures 1 ms at 16 MS/s (`c`), sweeps cellular (`s`: 1860 1880 1900 2510
  2550 2600 2640 + 2426 as a BLE reference) or ISM (`S`) frequencies.
- Classifies each capture. Outside the ISM band only bursts with LTE/5G
  timing count: `cell-data` (≥ 0.5 ms and ≥ 1 MHz wide), `cell-ctrl` (≥ 0.5 ms,
  narrow); anything shorter is `short/leak`: 2.4 GHz Wi-Fi/BLE leaking through
  the unfiltered front end, which happens a lot.
- Walk/log mode (`w <s>`): back-to-back captures (~10/s), one `B` line per
  capture with a burst (time, bursts, length, bandwidth, peak dB, AGC gain
  index, level, label) and one `L` line every 10 s with the share of
  `cell-data` captures = **uplink load**.
- Levels are relative: hardware AGC, no calibration. The AGC gain index is
  logged raw; `g` sets a dB-per-step correction (default 0 = ignore it; 1 dB
  per step gave nonsense on the first run, so its scale is unknown).

## Live viewer (`live.py`)

    .venv/bin/python experiments/cellular_test/live.py --port /dev/cu.usbmodem2101 --http 8795
    open http://localhost:8795

Holds the serial port and shows the log live: the last 10-second windows
(captures, busy, cell-data, uplink load, label counts), the latest bursts,
the raw log, and buttons/box to send commands (`s`, `S`, `f 1880`, `w 300`,
stop). Close it before running `walk.py` (one program per port).

## The walk protocol (`walk.py`)

    .venv/bin/python experiments/cellular_test/walk.py --port /dev/cu.usbmodem2101 sweep
    .venv/bin/python experiments/cellular_test/walk.py --port /dev/cu.usbmodem2101 walk --mhz 1880 --seconds 240

1. Board on a USB power bank or the laptop, antenna attached, held at hip
   height. Your own phone in airplane mode or left behind.
2. Start the walk on one frequency (1880 for B2, 2550 for n41). Stand at the
   start spot 30 s, press Enter, walk ≥ 10 m away (out of the room) and stay
   there ≥ 60 s, press Enter, come back for 30 s. Repeat once.
3. The script saves everything to `runs/` and prints, per segment, bursts,
   uplink load and the median burst level, then a verdict:
   **co-moving** (level within ±4 dB while away), **static** (≥ 6 dB lower
   while away), or unclear.

Tracki-type trackers report about once a minute and only while moving, so a
walk needs several minutes, and the pattern is periodic strong bursts that
stay strong. A phone recording you shows continuous `cell-data` captures
(high uplink load) that co-move. A companion's phone co-moves too: the output
says "a transmitting phone within about a metre", not whose.

## Bench plan

1. Pixel on the bench, carrier known. Airplane on → off → a 2-minute upload
   (speed test), at 0.5 m and 3 m, on 1880 and 2550: does `cell-data` load
   track the three states? Does level track distance?
2. The walk with the Pixel uploading in your bag, then on the table.
3. When the Tracki arrives: the walk with it in the bag, 5 minutes, moving.

## Phone test (2026-11-14, board 14:c1:9f:c5:0d:90, Pixel 11 Pro)

Protocol: `w` logs at ~10 captures/s, the `L` line every 10 s gives busy
captures, `cell-data` captures, uplink load and the mean noise floor.

| Band | State | busy / 105 | load % | floor dB |
|---|---|---|---|---|
| 2550 (n41) | airplane mode, 150 s | 75–89 | 0–3 | 40–43 |
| 2550 (n41) | phone on, idle, 150 s | 74–90 | 0–3 | 40–42 |
| 2550 (n41) | **WhatsApp video call at 0.5 m**, 150 s | 80–95 | 0–3 | 39–41 |
| 1880 (B2) | phone on, idle, 140 s | 5–37 | 0–1 | 28–30 |
| 1880 (B2) | **video call at 0.5 m**, 50 s | 21–32 | 0–2 | 28–30 |

**No change in any metric with a video call half a metre from the board**, on
either reachable band. A phone transmitting in band at that distance would
raise the floor by tens of dB, so the Pixel was not using band 2/25 or the
lower part of n41 during the test (band to be read from `*#*#4636#*#*`). If
it was on one of those bands, the opposite conclusion holds: this receiver
cannot hear a cellular phone, and the approach is dead for phones.

Also learned: the `cell-data` labels seen in idle rooms are artifacts. A
dumped capture showed a flat, full-span rise starting at ~0.5 ms and running
to the end of the window: the AGC stepping its gain (or a 20 MHz Wi-Fi packet),
not an LTE subframe; hence their uniform 480–496 µs length. Bursts that begin
after a third of the capture and run to its end are now labelled `step?`;
the remaining `cell-data` at 480–496 µs are the same shape starting earlier
and should be read as artifacts too until a known in-band source proves
otherwise. `L` lines now carry the mean floor so a strong in-band
transmitter shows even when the labels miss it.

## First run (2026-11-14, board 14:c1:9f:c5:0d:90)

The divider path tunes and captures without errors. Before the label
tightening, 1880 and 2550 MHz showed wide (7–15 MHz) but very short
(16–240 µs) hits: leakage of 2.4 GHz traffic, not cellular. No phone with a
known carrier was tested yet; see the test log in CHANGELOG.md.
