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
- Band sweep (`W <s>`): cycles ten 16 MHz slices across n41 (2504–2648 MHz),
  15 captures each, and prints one `F` line per slice (captures, busy, cell,
  mean floor, max floor, max peak). Use it when the phone's exact uplink
  frequency is unknown: a transmitter anywhere in n41 shows as a raised
  floor in its slice.
- Levels are relative: hardware AGC, no calibration. The AGC gain index is
  logged raw; `g` sets a dB-per-step correction (default 0 = ignore it; 1 dB
  per step gave nonsense on the first run, so its scale is unknown).

## Dashboard (`dash.py`): the low-effort way

    .venv/bin/python experiments/cellular_test/dash.py --port /dev/cu.usbmodem1101 --http 8796 --scan
    open http://localhost:8796

One page that drives the board for you. **Scan all bands** loops over the
reachable uplink slices (B2/B25 1850–1915 in four 16 MHz steps, n41
2504–2648 in ten, 2426 as a 2.4 GHz reference), 4 s each (`f`, then `w 4`;
the sketch now prints the summary `L` line at the end of a short walk), and
draws a bar per slice: red when ≥ 20 % of its captures carried a cell-data
burst (phone-like), amber when ≥ 40 % were busy with anything, blue for the
2.4 GHz reference. The banner says in words where the strongest phone-like
uplink is. **Watch <MHz>** stays on one slice with the live bursts. The
three-step test is on the page: baseline round, phone next to the antenna
on a video call, walk away. Thresholds are display values, UNCALIBRATED.
Holds the port: one program per board.

**Guided test** (top of the page): press **1** with the phone in airplane
mode, wait two rounds (~2.5 min, the page says when), take the phone out of
airplane mode, put it next to the antenna on a video call or a large
upload, press **2**, wait two rounds. The results table then shows every
slice's uplink load, busy share and noise floor, airplane vs active, and
names the slice that rose (≥ 15 points of load or ≥ 25 of busy,
UNCALIBRATED). *Reset* starts over.

## Heavy uploads and carriers (2026-12-01)

Raul's ask: listen in parallel with the follow check, name the band and the
carriers behind it, and only highlight real uploading, not noise.
`activity.py` holds the rule, and `dash.py` and the phone app both use it. The
app has its own copy in `CellDetect.kt` with the same numbers and the same test
cases. A slice is highlighted when all of these hold:

1. Its busy share is at least 25 points above its own baseline. Alternatively,
   cell-data load is 15 points above, or the floor is 6 dB above. The baseline
   is the 20th percentile of the slice's last 30 quiet scans.
2. The rise is local. The quietest third of its band stays under 12.5 points.
   Leakage from 2.4 GHz Wi-Fi lifts every slice at once. A real upload lifts a
   few slices, and on 2026-11-20 it lifted their neighbours by about 15.
3. It lasts two full scans in a row, about 2.5 minutes. A single busy scan is
   logged as noise.

Replaying the 2026-11-20 desk test through the rule highlights 2616, 2632 and
2648 MHz. Those are the slices the team picked by hand. The neighbours at
+14/+15 are not highlighted. Run `python activity.py` for the self-test and
the replay.

**All numbers are UNCALIBRATED.** The 25/15 points and the two scans are the
guided test's existing numbers. The locality rule, the 6 dB floor and the
baseline window are new proposals that the team still has to confirm.

**Bands and carriers.** The receiver reaches only two uplink ranges:

| Slices | Band | Who |
|---|---|---|
| 1858 / 1874 / 1890 / 1906 | PCS 1900 (LTE B2/B25, 5G n25), FCC blocks A/D, B/E, E/F/C, C/G | AT&T, T-Mobile or Verizon, **depending on who holds that block in this area** |
| 2504–2648 | 2.5 GHz n41 / B41 | T-Mobile, plus Mint, Google Fi and Metro on its network |

Everything AT&T and Verizon run on 700/850/1700 MHz and C-band is out of
reach. Nobody has looked up Boston's PCS block holders. Instead, the guided
test teaches them. After a run, type the test phone's carrier and press **Save
as**. The slices that rose are stored in `carriers.json`, and the labels use
them from then on.

**What kind of device.** A highlight reads as "a phone on a video call or
uploading video, or a camera streaming over cellular". In the phone app, an
upload heard at two or more of your stops reads as "something with you keeps
sending". That could be a phone or camera in a bag, or a companion's phone. It
is a lead, and it is not fused into any score.

**Log.** `runs/activity_<date>.jsonl` records each scan's verdict per slice
and each highlighted upload, with wall-clock times. It is local only. Line it
up with the phone's follow-record CSV by time.

**On the phone.** Plug the receiver into the phone's USB-C port. Open Follow
check, then Details, and press **Listen**. The app drives the same scan as
`dash.py` with the board's existing firmware. It stamps each reading with your
current stop and saves the readings in the follow record. It skips any slice
where the phone itself sent mobile data during the dwell. For best results,
put the phone in airplane mode with Bluetooth and location on. The main board
stays on Bluetooth.

## Core 3.3.12 fix and long recordings (2026-12-06)

- **Memory fix.** On arduino-esp32 3.3.12 (pinned for Phygital on 2026-11-23) the sketch crash-looped.
  The fence kept a 128 kB block that started about 60 kB below the capture aperture. Wi-Fi then got no
  RX buffers (`Expected to init 8 rx buffer, actual is 0`), and `set_chanfreq` crashed.
  `fenceAperture()` now re-takes only the aperture plus a 2 kB margin. It boots with 143 kB of
  internal heap free and prints the trim it chose.
- **Long recordings.** `dash.py --scan --raw` also writes every serial line with wall-clock time to
  `runs/raw_<start>.log`.
- **More.** Occasional sampling (cellular now and then instead of all the time), the
  2026-12-06 runs and the carrier tags are in [../cellular_sampling](../cellular_sampling/README.md).

## Live viewer (`live.py`)

    .venv/bin/python experiments/cellular_test/live.py --port /dev/cu.usbmodem2101 --http 8795
    open http://localhost:8795

Holds the serial port and shows the log live: the last 10-second windows
(captures, busy, cell-data, uplink load, label counts), the latest bursts,
the raw log, and buttons/box to send commands (`s`, `S`, `f 1880`, `w 300`,
`W 180` n41 band sweep, stop). `F` rows appear in the windows table. Close it before running `walk.py` (one program per port).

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
raise the floor by tens of dB.

Follow-up the same day (`W 180`, the n41 band sweep: ten 16 MHz slices
2504–2648 MHz, 15 captures each, cycled for 3 min **during a second video
call**): every slice stayed at the idle baseline (max floor ≤ 56.4 dB vs
≤ 55.3 idle, max peak ≤ 60.2 vs ≤ 59.4, busy 12–13/15 in both). Phone
information (`*#*#4636#*#*`) during the call: Google Fi / T-Mobile, NR SA,
serving cell NR-ARFCN 502110 = 2510.55 MHz (**n41**), RSRP −105 dBm (cell
edge); neighbour at ARFCN 397230 = 1986.15 MHz (n25 downlink, uplink ≈ 1906).

Tuning sanity check (is the LO really moving?): Bluetooth advertising
channel 39 sits at exactly 2480 MHz. Tuned to 2476 / 2480 / 2484 / 2486 the
narrowband bursts landed at +4 / 0 / −4 / −6 MHz (212 / 175 / 222 / 175
hits), so the direct path tunes correctly at least around 2480. Lock above
2500 is not directly proven (no known source there).

Reading: the serving cell is n41, yet nothing in 2496–2656 changed with a
video call at 0.5 m. Possible reasons, in order of likelihood: (a) NR SA at
cell edge uses a lower band for the uplink (n25 uplink ≈ 1906 MHz or n71,
the latter unreachable), (b) the PLL does not lock well above ~2500 MHz,
(c) front-end rejection kills the band. Next test: a call while capturing
1906 MHz (divider path; the 1880 window only covered 1872–1888). If that is
also silent, this receiver cannot hear a cellular phone and the approach is
dead for phones.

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

## First guided result (2026-11-20, Raul's desk)

iPhone on Mint (T-Mobile), next to the antenna, Wi-Fi off. Two runs of two
rounds each with `dash.py`:

| | airplane mode | video streaming | upload / video call |
|---|---|---|---|
| n41 2616 MHz busy | 30 % | 38 % | **70 %** |
| n41 2632 MHz busy | 23 % | 26 % | **50 %** |
| n41 2648 MHz busy | 35 % | 32 % | **60 %** |
| every B2/B25 slice, other n41 slices | flat | flat | flat (±10) |
| captures labelled `cell-data` | 0 | 0 | 1 |

- **Streaming a video shows nothing**: it is downlink. The receiver only
  hears the phone transmit, so the stimulus must upload (a video call, a
  photo/video upload, a speed test's upload phase).
- The phone's uplink is at the top of n41 (2616–2648 MHz), the edge of what
  the board reaches (~2650). Earlier the same phone reported its 5G cell at
  NR-ARFCN 502110 = 2510 MHz; n41 is TDD and T-Mobile's block is wide, so the
  uplink slot it was given sits higher. Scanning the whole band, as `dash.py`
  does, is what found it; a single fixed frequency would have missed it.
- The rise is in *busy* captures, not in `cell-data`-labelled ones: 5G NR
  uplink bursts (30 kHz subcarriers, 0.5 ms slots, often shorter mini-slots)
  mostly fail the ≥ 480 µs rule written for LTE 1 ms subframes. The verdict
  therefore uses the busy share as well; the label rule should get an NR
  variant (≥ 240 µs, wide) before it is trusted for n41.
- Raw result: `runs/guided_2026…json` (local only).
