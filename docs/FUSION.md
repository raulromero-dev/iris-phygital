# Sensor fusion plan

How Phygital should combine what its three senses say (Wi-Fi, Bluetooth,
heat) into one answer per device: *what is it, how sure are we, and where is
it*. Status 2026-11-07: a plan with proposed numbers. Every weight below is a
starting estimate to be fitted on labelled bench recordings; none is final.

## 1. What each sense gives us

| Sense | Observation | Identifies | Locates | Weak spots |
|---|---|---|---|---|
| Wi-Fi sniffer | transmitter address, maker (vendor prefix), frames/bytes per 5 s, RSSI, network names | maker and placeholder addresses; streaming behaviour; motion test (traffic rises when you move) | RSSI hot/cold | 5 GHz invisible; randomised addresses skipped; makers shared with plugs and bulbs |
| Bluetooth scan | advertisement contents, RSSI, owner state | tracker type exactly (AirTag, SmartTag, Find Hub, Tile…), glasses makers (lead) | RSSI hot/cold | addresses rotate; tags near their owner go quiet; cellular trackers may not advertise |
| Thermal camera | 32×24 temperatures, 4 frames/s, 1 s smoothing | "a small warm thing is here" (R rule, A/S models) | bearing within its 55° view; size grows as you approach | anything warm (chargers, people); needs 2 min warm-up; no identity |
| Later: cellular detector, lens finder | burst energy on uplink bands; lens glint | "a cellular device reports from here"; "a lens is here" | RSSI / bearing | see docs/HARDWARE.md |

Each observation is a **lead with a weight (0–1)**, never a verdict. The
dashboard already does this per source (`phygital/engine.py`, noisy-OR); this
plan extends it across sources and onto the board/phone.

## 2. Entities: linking observations that belong to one device

A hidden camera may be heard on Wi-Fi, seen as a warm spot, and (while
pairing) heard on Bluetooth. We keep one *entity* per physical device and
attach observations to it:

1. **Same address, same radio**: trivially the same entity.
2. **Wi-Fi + Bluetooth**: link when (a) the Bluetooth name/vendor and the Wi-Fi
   maker agree (e.g. both Espressif, both Tuya), or (b) their RSSI traces
   co-vary as the user walks (correlation > 0.7 over the last 20 s of the
   locator), or (c) the user tells us ("same device"). Otherwise keep them
   separate: wrong merges hide devices.
3. **Thermal spot + radio device**: a warm spot is linked to a radio entity
   only during the locator walk: when the fused RSSI of the target peaks
   (VERY CLOSE, > −40 dBm) and a persistent spot sits near the image centre
   at the same time, attach the spot to that entity (confidence 0.6; 0.8 if
   it happens twice from different directions).
4. **Thermal-only entities**: a persistent spot with no radio match becomes
   its own entity ("warm object"), which the lens finder or a physical look
   must resolve.

## 3. Scoring: how sure we are per entity

Combine independent leads with **noisy-OR**, deduplicated by source so two
observations of the same kind don't double count:

    P(device) = 1 − Π (1 − w_i)   over the best lead per source

Proposed starting weights (per source, before fitting):

| Source | Lead | Weight |
|---|---|---|
| Wi-Fi vendor | known device (bench-confirmed) | 0.95 |
| Wi-Fi vendor | placeholder address (`00:00:00…`) | 0.30–0.45 |
| Wi-Fi vendor | camera brand / camera chip / tracker maker / cellular module | 0.70 / 0.50 / 0.60 / 0.45 (raised 2026-11-08, Raul) |
| Wi-Fi vendor | generic IoT chip | 0.15 |
| Wi-Fi traffic | streaming upload nearby (≥ 20 kB / 5 s, > −65 dBm) | 0.40 |
| Wi-Fi traffic | motion test positive (upload rises ≥ 2× when you move) | 0.70 |
| Wi-Fi names | camera-like network name | 0.30 |
| Bluetooth | AirTag / SmartTag **away** from owner | 0.85 |
| Bluetooth | Find My item / Find Hub tag away | 0.70 |
| Bluetooth | tracker with unknown owner state (Tile, Chipolo…) | 0.60 |
| Bluetooth | tracker **near** its owner | 0.20 |
| Bluetooth | glasses maker (Meta/Luxottica/Snap) | 0.55 |
| Bluetooth | name contains "tracki" | 0.50 |
| Thermal | heat **lead**: one method (R, A or S) holds a persisted spot | 0.35 |
| Thermal | heat **strong**: two or more methods agree on it | 0.55 |
| Thermal | spot linked to a radio entity at close range (§2.3) | +0.60 as its own lead |
| Later: cellular | periodic uplink bursts (~1/min) while moving | 0.75 |
| Later: lens | lens glint confirmed from two angles | 0.80 |

Bands for the user (both device screen and app):

- **< 0.30** not shown (noise)
- **0.30–0.60** "worth a look" (lilac)
- **> 0.60** "likely" (rose/alert, buzzer)

Example: TK camera = known device 0.95 → shown as likely immediately. A
generic Espressif device (0.15) that streams nearby (0.40) and passes the
motion test (0.70): 1 − 0.85·0.60·0.30 = **0.85**. A Tile with unknown owner
state alone: 0.60, "worth a look"; if it stays with you across two rooms
(persistence, §5) it rises.

## 4. Locating: hot/cold with any combination of senses

The locator already follows one target using **both radios** (board:
`noteTargetRssi()`, fused = strongest fresh RSSI, each radio smoothed by a time-based average, τ = 1 s, at most 0.5 weight per sample; see `config.h`).
Fusion adds:

1. **Per-radio calibration**: Bluetooth RSSI from a coin-cell tag runs ~10 dB
   weaker than a Wi-Fi camera at the same distance. Fuse in *distance space*:
   d ≈ 10^((P0 − RSSI) / (10·n)) with P0 = −45 dBm (Wi-Fi), −55 dBm (BLE),
   n = 2.5 indoors; take the smaller distance. Fit P0 per device class on the
   bench (TK camera, AirTag, SmartTag at 0.5/1/2/4 m).
2. **Trend, not level**: the user needs "warmer / colder". Compare the mean
   of the last 3 fused samples with the 3 before (app: `LocateScreen`), with
   a ±1.5 dB dead band. The buzzer interval follows the level; the arrow
   follows the trend.
3. **Thermal bearing at close range**: once fused distance < 1 m, the thermal
   page becomes the pointer: the persistent spot's x gives left/right (55°
   view → ~1.7° per pixel) and its growth frame-to-frame confirms approach.
   Show the circle on the app's heat view and nudge the haptic/buzzer when
   the spot is centred.
4. **Dead reckoning for quiet tags**: a tag away from its owner advertises
   every ~2 s; a camera sends continuously. Hold the last fused value up to
   5 s (`TARGET_TIMEOUT`), then show "lost" rather than a stale number.
5. **Many-device sweep**: AUTO mode follows the top-ranked entity; the app
   lists all of them. The sweep ends when every entity > 0.60 has been
   located (fused > −40 dBm at some point) or dismissed by the user.

## 5. Time: persistence and decay

- A lead decays if not re-observed: Wi-Fi/Bluetooth entities expire after
  60 s of silence (board), thermal spots after 3 s (`HOST_TIMEOUT`).
- **Following you** (trackers): if the same Bluetooth key/entity is seen in
  two places ≥ 50 m apart or across ≥ 2 sweeps 10 min apart, add a lead of
  0.70 ("it moves with you"), the AirGuard/DULT logic. Needs the phone's
  location or a sweep counter in the app.
- Address rotation: keep Apple entities by status byte + RSSI continuity for
  up to 15 min after an address change (SmartTag rotates every 15 min).

## 5b. Using the phone's Bluetooth history: what follows you

The strongest signal that something is a *threat* rather than a neighbour's
gadget is that it keeps turning up wherever the user goes. The phone is the
right place to detect this, because it is always with the user and knows
roughly where it is.

What Android gives us:

- **Bonded (paired) devices** (`BluetoothAdapter.bondedDevices`): the user's
  own earbuds, watch, car, speaker. These are an **allow-list**: never flag
  them, and use their presence to tell "the user is in their car" apart from
  "the user is in a rental".
- **Nothing else**: Android keeps no history of unpaired devices it has
  heard. The app has to build that log itself.

The log (local only, never uploaded):

1. A background scan every 5–10 min (foreground service while a sweep is
   active, WorkManager otherwise), 10 s each, passive.
2. For each advertiser keep a **stable key**, not the rotating address: the
   Find My public-key prefix (changes daily when away), the SmartTag aging
   counter, a Find Hub frame's EID, or for everything else a hash of
   (company ID, service UUIDs, name, payload shape).
3. Store (key, kind, RSSI, time, place). Place = coarse location rounded to
   ~100 m, or just a counter of "place changes" from the phone's activity
   recognition / Wi-Fi SSID changes if the user declines location.
4. Delete entries older than 14 days.

The "following you" score (added to the entity's leads, §3):

| Pattern | Lead |
|---|---|
| seen in ≥ 3 distinct places ≥ 500 m apart within 24 h, not bonded | 0.80 |
| seen in 2 places, or ≥ 3 h of continuous presence while the phone moved | 0.55 |
| seen only at home / one place | 0.00 (a neighbour's device) |
| a bonded device, or a tag whose near-owner bit is set | excluded |

This is the AirGuard / Apple "unwanted tracker" logic, extended to **any**
Bluetooth device, not only trackers: a camera or a Tracki that moves with the
user's bag would also show up. The hidden-device sweep then starts with a
ranked list of "these were with you at your last three places" before any
sensor has been pointed at anything. Caveats: it needs scan permission in the
background (Android 12+: `BLUETOOTH_SCAN` with `neverForLocation` means no
location unless the user also grants it), it costs battery (keep scans short),
and devices that only advertise when moving need the scan to happen while
walking. Build it as an app-only feature; the board is not involved.

## 5c. Co-moving sources: cellular energy that stays with you

Raw cellular I/Q (experiments/cellular_test) gives no identity, so the lead
it can contribute is *co-movement*: while the person walks ≥ 10 m away from
where they started and back, a transmitter within about a metre of them
keeps its level (±4 dB), everything else in the room falls by ≥ 6 dB and
recovers. Accept the band as the "some movement" tolerance (a bag swinging,
a coat pocket). Two targets and their extra signature:

| Target | Co-moving plus | Lead |
|---|---|---|
| Tracki-type tracker in the bag | periodic strong bursts about once a minute, only while moving | 0.75 (same as the cellular row in §3) |
| a phone recording or streaming nearby | continuous `cell-data` captures: uplink load high for minutes | 0.60; the user judges whether a companion's phone explains it |
| a device left in the room uploading | static, high uplink load, hot/cold walk points at it | 0.60 |

Reachable only on LTE B2/B25 and the low part of n41 with the ESP32-S3
receiver; carrier-dependent. The user's own phone must be in airplane mode
or left behind during the walk.

## 6. Where it runs

| Piece | Board (standalone) | Phone (paired) | Laptop (bench) |
|---|---|---|---|
| per-source leads (vendor, tags, R rule) | yes, today | mirrors board lines | yes |
| thermal A/S models | no | yes (ONNX, `Thermal.kt`) | yes |
| entity linking + noisy-OR | simplified: rank by max lead (today's `candidatesReport`) | yes (next) | yes (`engine.py`) |
| locator fusion | both radios, strongest-wins (today) | trend + distance space (next) | – |
| following-you logic | no | yes (needs location permission) | – |

The board sends everything the phone needs (DEV/LOC/STATUS/TAG lines +
thermal stream, docs/PROTOCOL.md), so the phone can hold the full model while
the board stays simple.

## 7. Fitting the weights

1. Record labelled sweeps with `tools/survey.py` and `thermal_host.py --log`:
   each device on/off, at 0.5/1/2/4 m, in three rooms, plus look-alikes
   (phone charger, laptop, smart plug, AirPods, a friend's phone).
2. For each lead type, measure precision and recall on those recordings; set
   w = precision (the share of times the lead was right).
3. Check the fused score against the labels: aim for no device > 0.60 that is
   a look-alike, and every real camera/tracker > 0.60 within 60 s.
4. Repeat after any new rule (Panasonic, glasses, Tracki) is added.

Open questions for the team: should "near its owner" tags be hidden entirely
in a car sweep (owner present)? And how much thermal evidence should count
when the room is warm (summer, radiators)?
