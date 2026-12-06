# cellular_sampling: cellular now and then, not all the time (experiment)

Question (Raul, 2026-12-06): can the main Phygital board keep doing everything it does today (Wi-Fi
sniffing, Bluetooth trackers, the phone link, thermal) and **also** listen to cellular now and then,
instead of needing a second board that scans cellular all the time?

This folder is for working that out. Nothing here goes into `Phygital.ino`. The capture code it
drives is GPL-3 (from ESPARGOS/esp-sdr) and stays in `experiments/cellular_test`.

## What's here

- `sparse.py`: runs the receiver sketch (`../cellular_test/cellular_test.ino`) on an occasional
  schedule. It takes one slice for `--dwell` seconds every `--period` seconds (defaults 2 s every 30 s), rotates through the same 15
  slices as `dash.py`, and applies the same "heavy upload" rule (`../cellular_test/activity.py`).
  It emulates how much radio time a combined board could spare, on a separate board, without
  touching the product firmware.

      .venv/bin/python experiments/cellular_sampling/sparse.py --port /dev/cu.usbmodem2101 --period 30 --dwell 2

  Logs go to `runs/` (gitignored, local only): `sparse_raw_<start>.log` holds every serial line
  with wall-clock time, and `sparse_activity_<start>.jsonl` holds the per-round verdicts and
  highlighted uploads. It resets the board at start and after two looks with no reading, because
  the sketch can hang if a host program is killed mid-capture.

The continuous scan stays in `../cellular_test/dash.py`. Its new `--raw` flag also writes every
serial line to `../cellular_test/runs/raw_<start>.log`, for long recordings.

## Listening: always passive

The receiver never transmits, in either mode. "Occasional" means it listens less often, not that
it listens differently.

## Why one chip can't simply do both (open questions)

- **One radio.** The capture retunes the ESP32-S3's only 2.4 GHz radio to phone frequencies. While
  it's retuned, the board hears no Wi-Fi or Bluetooth, so the two would take turns.
- **The phone link.** The same radio carries the Bluetooth link to the phone, which must not drop.
  It is untested whether short looks with gaps keep the link alive.
- **Memory.** The capture needs a fixed 64 kB of internal RAM at `0x3fcd0000`. On Phygital
  (HEALTH, 2026-12-06), about 54–66 kB is free and the largest block is 31 kB. It probably doesn't
  fit next to Wi-Fi, Bluetooth and the screen without rework.
- **License.** Linking the esp-sdr code into `Phygital.ino` would make the device firmware GPL-3.
  That is a team decision (Aaron, Lily, Raul).
- **Alternatives:**
  - A second XIAO in the case, wired to the main board, listening full-time (about $8, no firmware
    risk).
  - An AD8317 power detector, which can be filtered for the 700/850/1700 MHz bands that AT&T and
    Verizon use. The ESP32 can't hear those bands at all.

## What occasional sampling costs (with the current rule)

- **Slow alerts.** At 2 s every 30 s, each slice is looked at once every 7.5 min. The rule wants
  two raised rounds in a row, so an upload must last about 15 min before it is flagged.
- **Noisier readings.** A look is 21 captures, not the 42 that `dash.py` takes.
- **Ways to speed it up** (they change thresholds or scope, so ask the team first):
  - Look only at the slices that matter.
  - Raise the alert on one raised look and confirm it with a second look straight after.
  - Lengthen the dwell when a slice looks raised.

## Carrier tags

| Slices | Network | Confidence |
|---|---|---|
| 2504–2648 MHz (5G n41 / LTE B41) | T-Mobile, plus Google Fi, Mint and Metro on its network | sure: T-Mobile holds the band |
| 1858 / 1874 / 1890 / 1906 MHz (PCS 1900) | AT&T, T-Mobile or Verizon | unknown: Boston's block holders weren't found in public sources; the guided test (`dash.py`, *Save as*) teaches them |
| 2426 MHz | Wi-Fi / Bluetooth reference, not cellular | sure |

n41 is TDD: tower and phones share the same frequencies. A raised n41 floor can be the T-Mobile
tower and not a phone next to the board, so only a controlled test (phone streaming at known times)
can tell the two apart.

## Runs, 2026-12-06 (Raul's room, main board flashed as the receiver)

**Continuous baseline, 17:24–17:41** (`dash.py` loop, 4 s per slice, 16 rounds; nobody streaming on
purpose):

- No upload highlighted, and no slice raised for two rounds.
- 93–100 % of captures were busy on every slice, probably 2.4 GHz Wi-Fi leaking in. The rule's
  "busy share +25 points" can't fire in this room. Only cell-data load and the noise floor can.
- Cell-data load was 0–5 %.
- Noise floors were flat in PCS (17.5–19.6 dB) and most of n41 (20.5–24.5 dB).
- **2616 MHz** (T-Mobile) was the exception: a jumpy floor of 22–34 dB, peaking at 17:35. One round
  read as busy and the next was back to normal, so it was correctly not highlighted. The same area
  rose in the 2026-11-20 guided test.

**Occasional sampling, 17:58–18:10** (`sparse.py`, 2 s every 30 s, 25 looks, about 1.7 rounds;
stopped early):

- PCS was the same as before (17.9–19.5 dB).
- Most of n41 sat about 5 dB higher than half an hour earlier (24–30 dB). 2616 reached 37.4 dB, and
  2552/2568 reached 34.7–36.0 dB at 18:10.
- A band-wide rise like this is what the locality rule ignores. It may be T-Mobile tower load, but
  that wasn't checked.
- Too short for a verdict; the rule was still learning its baseline.

## Next test

Run `sparse.py` (or `dash.py --scan --raw`) for 5 min quiet, then put a phone next to the antenna
on a video call or big upload for 15 min. Note the start and stop times and the carrier. Repeat per
carrier. That gives detection delay at each sampling rate, plus real carrier tags for the PCS
slices.
