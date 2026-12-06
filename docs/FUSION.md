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
  location; the board + phone plan is §5b.
- Address rotation: keep Apple entities by status byte + RSSI continuity for
  up to 15 min after an address change (SmartTag rotates every 15 min).

## 5b. What follows you: board + phone plan

Status 2026-12-01: **built on Android.** The board's SEEN/PLACE lines, the
place tracker (stops), the rule (Decisions below) and, since 2026-12-01, the
record are in place. The record holds 60 days (14 until 2026-12-06, raised by
Aaron so the Log's 30 days and All windows have data) in `files/follow/` as JSON lines
rather than SQLite, and keeps one span per stretch of sighting, not one row per
minute. The foreground service and the CSV export are also built.
Not built: the map, `TARGET` on its own (only Find it), and the iOS record (iOS
still runs the in-memory check). Cellular readings from the receiver
(§5c) go into the same record, stamped with the stop.
Status 2026-11-18 (history): **plan, nothing built**. It replaced the earlier
phone-only version of this section. All numbers are proposals; see "Open
decisions" at the end, which the team settles before any code.

The strongest sign that something is a *threat* rather than a neighbour's
gadget is that it keeps turning up wherever the user goes. Neither half can
do this alone: the board hears Wi-Fi and decodes tracker formats but has no
location, storage or notifications; the phone has GPS, storage and a screen
but cannot sniff Wi-Fi and Android keeps no history of unpaired devices. So
the **board is the sensor** and the **app holds the history and the rule**.

```
board (passive scan, Wi-Fi sniffer)          phone app (foreground service)
  SEEN lines every 5 s  ───────── BLE ──────▶  + time + current place id
  PLACE line every 5 s  ───────── BLE ──────▶  place tracker (GPS / Wi-Fi set)
                                               sighting log (SQLite, 60 days)
                        ◀──────── BLE ───────  follower rule → banner, vibration,
  TARGET,<mac> (locator homes in on it)        notification, map, CSV export
```

### Board (small change)

1. **`SEEN` lines** (docs/PROTOCOL.md, planned): one per device heard in the
   last 5 s with RSSI ≥ −85 dBm, sent with the existing 5 s report. Today's
   `DEV` lines only carry the top candidates; the rule needs everything that
   could be following. Included:
   - Bluetooth trackers in AWAY or UNKNOWN state (NEAR = with its owner,
     excluded as in the table below).
   - Bluetooth advertisers with a public or static random address (top two
     address bits `11`). Resolvable private addresses (phones, most
     earbuds) are skipped: they change every ~15 min, so time and place
     would never add up, and they are the user's and passers-by's phones.
   - Wi-Fi transmitters with a globally assigned address (locally
     administered bit clear), the same filter the board already uses.
   - At most 40 lines per batch, strongest first, so the BLE link and
     the locator stream are not crowded out.
2. **`PLACE` line** (planned): the BSSIDs of the 8 strongest access points
   heard in the last 5 s. The app uses it to tell places apart indoors,
   where GPS is off by 10–50 m. Access point BSSIDs are fixed
   infrastructure, not people's devices.
3. Nothing else changes on the board: the scan stays passive, no network
   is joined. Tracker memory (`TAG_TIMEOUT` 60 s) stays as it is; the app
   holds the long history.

**Key** (what counts as "the same device"): the address for now. That
covers fixed-address devices and AirTags away from their owner (one address
per day). Linking SmartTags (new address every 15 min) and Find Hub tags
across rotations is phase 5; until then they show as several short-lived
devices and will rarely reach the time threshold.

### App

1. **Foreground service** while a "follow check" is running: keeps the BLE
   link to the board and location updates alive with the screen off.
   Needs `ACCESS_FINE_LOCATION` (today only declared up to SDK 30),
   `FOREGROUND_SERVICE_LOCATION` + `_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`.
   Location is asked for only when the user starts a follow check.
2. **Place tracker**: the app keeps a list of the user's places. A new place
   starts when (a) GPS with accuracy ≤ D/2 is ≥ D from every known place, or
   (b) GPS is poor (indoors) and the `PLACE` set overlaps the current
   place's set by < 30 % (Jaccard). Returning near a known place reuses its
   id. D = the "spots apart" setting.
3. **Sighting log** (SQLite from the Android framework, no new library):
   one row per key per minute: key, radio, kind, name, best RSSI, place id,
   lat/lon. ~40 devices × 60 rows/h is small. Rows older than 60 days (14
   until 2026-12-06) are
   deleted. Never uploaded.
4. **Rule**, per key, over the current follow check:
   - *time with me* = sum of 5 s batches it was in, gaps ≤ 60 s bridged;
   - *spots* = distinct place ids it was seen at;
   - follower when time ≥ T **and** spots ≥ N.
5. **Exclusions**: the phone's paired devices (`bondedDevices`, matched by
   address, so only fixed-address ones), anything the user marks "this is
   mine", tags in NEAR state.
6. **Screens** (new FOLLOW tab in `Screens.kt`):
   - list sorted by time with me: name/kind, RSSI, time, spots; a "watch by
     name" field highlights a device (default `SHADOW-BEACON`);
   - settings: T, N, D, with presets *Normal* and *Demo*;
   - on a new follower: banner + vibration + notification, worded as a
     lead ("seen with you at 3 places over 12 min"), not a verdict; the
     app sends `TARGET,<mac>` so the board's locator homes in on it;
   - map: the user's path and pins where the flagged device was seen,
     drawn on a canvas in local metres (no map tiles, no API key;
     osmdroid later if tiles are wanted);
   - CSV export of the log through the share sheet (`FileProvider`).

### Lead weight

| Pattern | Lead |
|---|---|
| follower rule met (T and N, Normal preset) | 0.80 |
| seen at 2 places, or ≥ T while the user moved | 0.55 |
| seen at one place only | 0.00 (a neighbour's device) |
| paired with the phone, marked "mine", or a tag in NEAR state | excluded |

Added to the entity's leads (§3). A camera or a Tracki carried in the bag
would show up too, not only trackers, as long as it advertises with a
fixed address.

### Test beacon

A second XIAO ESP32-S3 running `tools/shadow_beacon/` (planned) that
advertises as `SHADOW-BEACON` with a static random address, name in the
advertisement itself (the board's scan is passive and never asks for scan
responses). This board transmits Bluetooth only; it is test equipment, not
part of Phygital, so the "listen only" rule is unaffected. A phone running
nRF Connect's advertiser works too.

### Phases

1. Board: `SEEN` + `PLACE`; `tools/bridge.py --replay` fakes them;
   `State.kt` parses them. Protocol doc updated.
2. App: foreground service, place tracker, sighting log, rule, FOLLOW list.
3. App: alerts, `TARGET` hand-off, map, CSV, settings with presets.
4. Beacon sketch; walk tests: the demo walk (below) and TESTING.md
   scenarios 6 and 7.
5. Rotation linking for SmartTag / Find Hub (FUSION §5, address rotation).

**Demo walk:** start a follow check with the Demo preset; a teammate carries
the beacon 3–10 m behind for 2+ min through three rooms or corridors ≥ 30 m
apart. Expected: beacon flagged; a second beacon left in the first room
(control) not flagged.

### Limits

- Phones (including a human follower's) and most earbuds rotate their
  address and are skipped on purpose; this does not find a person, only
  what they carry with a fixed address. Test 7 expects this.
- Devices that advertise only when moving, or rarely, need the board to
  be running while walking; tags near their owner go quiet.
- 2.4 GHz Wi-Fi only (the board's radio); 5 GHz cameras are not seen.

### Decisions (Aaron, 2026-11-22)

Settled after feedback that time should count, not only places, and that
co-travellers (a bus, a friend walking to class) must not trigger it:

1. **Places are stops**, not distance: a stop is where the user stayed
   ≥ 3 min within ~100 m (or, indoors with poor GPS, the same set of access
   points, `PLACE` Jaccard ≥ 0.3). Riding a bus adds time but only the stops
   where the user got on and off.
2. **Two kinds, two thresholds** (all within the last 3 h, gaps ≤ 60 s
   bridged when adding up time):

   | | Tags away from their owner (AirTag, Find My item, SmartTag, Google/Find Hub tag in AWAY state) | Other fixed-address devices (Tile, Chipolo, Pebblebee, tags in UNKNOWN state; later other static Bluetooth) |
   |---|---|---|
   | Time with the user | ≥ 30 min | ≥ 60 min |
   | Separate stops | ≥ 3 | ≥ 4 |
   | Result | warning: banner, vibration, notification, "Find it" | quiet note in the list, no notification |

   Owner state already removes most co-travellers: a friend's or a
   passenger's tag is NEAR its owner and never counts. Devices with no owner
   state need more time and stops, and get a "That's my friend's" button
   (adds them to the known list).
3. **Demo preset** (for showing it): stop = 20 s within 15 m, time ≥ 2 min,
   ≥ 3 stops, within 10 min.
4. **Locator hand-off** only when the user taps "Find it".
5. **Scope:** trackers first (from the board's tracker table); other static
   Bluetooth and Wi-Fi later. Phones are out of reach (they rotate their
   addresses); this finds what a follower plants or carries, not the person.
6. Lead weight 0.80 for a met warning rule stays a proposal (not fitted).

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
| following-you logic (planned, §5b) | sends SEEN/PLACE lines | log, places, rule, alerts (needs location) | – |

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
