# Engineering decisions

Why the system is built the way it is, and what each choice costs.

## 1. Thin sensor, thick host

The XIAO only senses and aggregates; every classification decision runs in
Python on the laptop.

- **Why:** detection logic will change weekly while we calibrate. Changing
  Python and re-running it on a recorded sweep takes seconds; reflashing and
  re-sweeping a room takes minutes. Every live session is recorded raw
  (`sessions/*.ndjson`), so any detector change can be replayed on old data.
- **Cost:** the device needs a tethered laptop or phone. A standalone keychain
  build would need the rules ported to C++ later. The NDJSON protocol keeps
  that path open.

## 2. Aggregate per dwell, not per packet

The firmware sums data-frame bytes per transmitter MAC over each 250 ms
channel dwell, rather than forwarding every frame.

- **Why:** a busy channel carries thousands of frames per second, which would
  saturate USB and the host. Camera detection only needs *rate over time*, and
  a 250 ms resolution is enough to see a video stream and its response to
  motion.
- **Cost:** inter-packet timing is lost (Lumos-style fine-grained features).
  The firmware can add it later as a new message type.
- An explicit `dwell` marker lets the host tell "silent" apart from "not
  listening", so a camera's duty cycle is measured only on its own channel.

## 3. Payloads are encrypted, so use metadata

We never decrypt anything. The features are who transmits, how much, how
regularly, which vendor made the chip, and what it advertises over BLE.

- This is the same approach as SnoopDog and Lumos, and it is passive: the node
  never transmits (passive BLE scan, no WiFi association).

## 4. The motion test is the camera detector; everything else is a lead

A steady uplink is suggestive, but phones uploading photos look similar.
Correlating a device's bitrate with the user's own still/move schedule is
causal evidence: the camera is encoding *your* motion. That is why it gets the
highest evidence weight (0.9), while vendor and SSID matches get 0.15–0.6.

- During the test the radio locks onto the suspect's channel, so we get a
  sample every 250 ms instead of every 3.25 s.

## 5. Evidence fusion with noisy-OR, deduplicated by source

Each detector emits `Evidence(category, weight, source)`. Per device, the
strongest item per source is combined as `1 − Π(1 − w)`.

- **Why:** it is simple and explainable, which matters for debug mode. Two
  independent weak signals (vendor + traffic) beat either alone, and the same
  signal repeated 100 times does not inflate confidence.
- **Cost:** the weights are hand-set, not learned. Once we have labelled bench
  sessions they should be fitted (logistic regression on the same features).

## 6. Footprint profiles: expected vs observed

Each detection maps to a device profile (`footprints.py`) that lists what that
device *should* look like on each sensor: thermal hot/warm/cold, WiFi pattern,
BLE, cellular. The UI shows the comparison with ✓ / ✗.

- **Why:** it tells the user which sensor will actually help. An AirTag is
  thermally cold, so they should follow the RSSI. A spy camera is hot, so they
  should bring the IR camera close. A ✗ (for example, a "camera" with no
  video traffic) is also a sign of a false positive.
- **Honesty:** we found no published per-device temperature rises, so every
  thermal delta is marked `measured=False` until benchmarked with our own
  MLX90640 against the bench spy camera and the Tracki.

## 7. Thermal is corroboration, never proof

Chargers, routers and people are all warm. A compact hotspot alone becomes a
"warm object" prompt to look for a lens. It only raises a camera's score when it
coincides with strong camera RF. HeatDeCam's finding (about 40% of spy cameras
have no network) is why thermal stays in the system at all: it is the only
channel for SD-card cameras.

## 8. Signatures carry provenance

Every identifier in `signatures.py` cites where it came from (the AirGuard
source, Nearby Glasses, teardowns). Unverified ones are labelled LEAD with
lower weights. The **Save signature** button makes our own bench devices the
most trusted source.

## 9. One code path for live, replay and simulation

`Source` yields `(raw, event)`. Serial, replay and the simulator all feed the
same `Engine`. The simulator lets the UI and the detectors be developed and
unit-tested with no hardware; tests run full simulated sweeps end to end.

## 10. Debug mode

`?debug=1` (or the Debug button) shows:
- **Pipeline health:** each stage marked ok, warn or fail against its
  expected value (sensor hello, WiFi msg/s, channel coverage, BLE adv/s,
  thermal fps and sanity, haptic, parser errors).
- **Per finding:** each evidence item with its weight, and the full
  expected-vs-observed footprint table.
- **Below threshold:** devices with some evidence that were not reported, for
  tuning thresholds.
- **Commands sent** to the node, plus raw WiFi and BLE tables.

## 11. Find mode (hot / cold)

Once something is detected, the user has to physically locate it. Find mode
turns one device's RSSI into a hot/cold game:

- **Smoothing:** a 3 s median rejects single-packet fades.
- **Distance:** the log-distance path-loss model `d = 10^((RSSI_1m − rssi) / 25)`
  gives a *band* (Cold > 6 m, Cool 3–6, Warm 1.5–3, Hot 0.5–1.5,
  Burning < 0.5 m). Indoors that estimate is off by ±5 dB, roughly ×1.6 in
  distance, so the UI leads with the **trend**: the mean of the last 3 s against
  the previous 5 s, with ±2 dB counting as warmer or colder. The trend is robust
  because the walls and the device are the same over those few seconds.
- **Channel lock:** a WiFi target locks the radio to its channel. Hopping
  hears it only once every 3.25 s, too slowly to steer by.
- **Haptic:** clicks speed up from every 2 s (cold) to every 0.25 s (hot),
  with a strong buzz when burning, so the user can watch the room instead of
  the screen.
- **Limit:** GPS trackers that only scan WiFi every ~60 s give one sample per
  minute. Find mode says so and asks the user to hold still.
- `RSSI_1M` per device is an estimate. Calibrate it by putting each bench
  device 1 m from the node.

## Known gaps

5 GHz WiFi (ESP32-S3 is 2.4 GHz only), cellular RF (no sensor), lens glare (no
IR LED and camera yet), and BLE MAC rotation (devices are keyed by MAC, which
is fine for a sweep of minutes but not for following someone across days).
