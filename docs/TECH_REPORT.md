# Phygital sensing tech report

2026-11-07 · Raul (with Claude). Shared doc: https://claude.ai/artifact/NHepz2QDnNz5Hc3mUCSVZE (edit or comment there; this file is the repo copy).

## Scope

Phygital finds hidden cameras and trackers with three senses on one XIAO ESP32-S3: a passive Wi-Fi sniffer, a passive Bluetooth scan, and a 32×24 thermal camera (MLX90640). Everything listens; nothing joins a network, connects to a tag or transmits on cellular bands. The device works standalone (OLED + buzzer) or paired with the Android app, which adds a screen, picks the locator target and runs the thermal models.

| Sense | Finds | Identifies by | Locates by | Where it runs |
|---|---|---|---|---|
| Wi-Fi (2.4 GHz, ch 1–11) | Wi-Fi cameras, trackers' Wi-Fi side | transmitter address → maker (vendor prefix rules); traffic pattern | smoothed RSSI, hot/cold | board |
| Bluetooth LE | AirTag, SmartTag, Find Hub, Tile, Chipolo, Pebblebee; glasses makers (lead) | advertisement contents (AirGuard rules) + owner state | smoothed RSSI, hot/cold | board |
| Thermal (MLX90640) | warm electronics, incl. cameras with no radio | small warm spot that stays put (rule R; models A, S) | bearing in a 55° view | board streams; laptop or phone detects |
| Not built yet | cellular GPS trackers (Tracki), lens glint, 5 GHz cameras | see test plan | | |

Verified on the bench as of 2026-11-07: the Wi-Fi vendor check on the TK camera, the Bluetooth rules on real AirTags in the lab, the R rule on a recorded close-up (phone and laptop give identical results), the BLE phone link (MTU 517, 1.9 fps thermal). Not yet verified: the fusion weights (proposed, unfitted), the A/S models at close range, the app's own Bluetooth path, Tracki and glasses rules.

## Wi-Fi: who is transmitting, and how much

The radio sits in promiscuous mode and reads only frame headers: the transmitter address (addr2), frame length, channel and RSSI of every management and data frame. Payloads are encrypted and never decoded. It hops channels 1–11, 120 ms each (one sweep every 1.3 s). Randomised addresses (phones, laptops: bit 1 of the first byte set) are skipped.

**Maker from the address.** The first 24/28/36 bits of an address name the chip maker (IEEE registry). 1,210 prefixes are compiled into the sketch with a rule group and a weight; the longest matching prefix wins. Weight ≥ 0.30 counts as a suspect.

| Rule group | Weight | Examples |
|---|---|---|
| known device (bench-confirmed) | 0.95 | TK mini spy camera `00:00:00:13:4A:AE` |
| placeholder address | 0.30–0.45 | `00:00:00`, `00:11:22`, `12:34:56`, `aa:bb:cc` |
| camera brand | 0.70 | Hikvision, Dahua, Wyze, Reolink |
| camera chip | 0.50 | AltoBeam, Beken, Ingenic, SigmaStar |
| GPS tracker maker | 0.60 | Teltonika, Queclink, Invoxia |
| cellular module | 0.45 | Quectel, SIMCom, u-blox |
| smart-glasses maker | 0.50 | Meta Platforms, Luxottica |
| generic IoT chip | 0.15 | Espressif, Tuya, AMPAK |

**Traffic rules** (per 5 s window, scaled to a full window): a device is "streaming nearby" when its uplink bytes ≥ 20 kB and RSSI > −65 dBm; a network name is "camera-like" when it contains IPCAM, WIFICAM, LOOKCAM, SPYCAM, IPC-, P2P and similar. Either raises the Wi-Fi alert, as does any suspect.

**Signal smoothing and the hot/cold bar.** Each device keeps its last RSSI; the locator target keeps a time-based exponential average per radio (since 2026-11-13; it was a per-sample 0.7/0.3 average) and a bar from −90 (empty) to −30 dBm (full):

    α = min(1 − e^(−Δt/τ), α_max)    r̄ ← r̄ + α · (r − r̄)    bar = (r̄ + 90) / 60

Δt = seconds since that radio's previous sample of the target (capped at 5 s), τ = 1 s for both radios, α_max = 0.5 (all in `config.h`, uncalibrated). A camera sending hundreds of frames a second now settles in about τ instead of milliseconds; a tag heard every few seconds hits the cap, so one advert moves the level at most halfway. Without the cap a Tile heard every ~6 s showed raw single-advert RSSI (10.5 dB spread, a 29 dB jump); with it, 1.0 dB.

Labels: VERY CLOSE above −40 dBm, CLOSE above −55, NEAR above −70, else FAR; LOST after 5 s without a frame. The buzzer interval maps the same range linearly from 1000 ms to 80 ms.

**Channel favouring (added 2026-11-07).** A client device transmits in bursts, so 120 ms per sweep on its channel missed it: 0 of 40 locator samples in 20 s while the device list had heard it 2 s earlier. Once a Wi-Fi target has been heard, the hopper alternates its channel with the normal sweep, giving the target half the airtime. With an access point as target the locator then heard it in 39 of 42 samples.

## Bluetooth: what the device says it is

Tracker addresses rotate (an AirTag away from its owner changes daily, a SmartTag every 15 min), so Bluetooth devices are recognised by the contents of their advertisement, not by address. The board scans passively (never sends scan requests), 100 ms interval with a 50 ms window, so Wi-Fi keeps half the radio. The rules are the open-source AirGuard app's (github.com/seemoo-lab/AirGuard, Apache 2.0); the dashboard, the board and the app use the same set.

| Family | Match | Owner state |
|---|---|---|
| Apple Find My (AirTag, accessories) | manufacturer data company `0x004C`, type `0x12`; status byte bits 4–5 `(s & 0x30) >> 4`: 1 = AirTag, 2 = accessory; 0 (Apple device) and 3 (AirPods) ignored | length byte `0x19` = away from owner, else near |
| Samsung SmartTag | service data `FD5A`, first byte `& 0xF8 == 0x10` | low 3 bits: 2 or 3 = away, 1 = unknown, else near |
| Google Find Hub tags | service data `FEAA`, first byte `0x40`/`0x41`; advertising flags `0x02` = a phone, skipped (`0x06` = tag) | `0x41` = away 4 h or more, else unknown |
| Tile, Chipolo, Pebblebee | service UUID `FEED`, `FE33`, `FA25` | not advertised |
| Smart glasses (lead) | company ID `01AB`/`058E` (Meta, also Quest), `0D53` (Luxottica), `03C2` (Snap) | unknown |
| Tracki (lead) | advertised name contains "tracki" | unknown |

**Weight for ranking** next to the Wi-Fi rules: a tag away from its owner 0.85 (AirTag, SmartTag) or 0.70 (Find My accessory, Find Hub); unknown owner state 0.60; near its owner 0.20; glasses 0.55; Tracki name 0.50. Anything not reporting "near" counts as a suspect, which fits a rental or car sweep where the owner is absent. The same RSSI average and bar formula as Wi-Fi apply.

**Phone link.** The same radio also runs a small server (Nordic-UART-style service `6E400001…`): text lines to the phone on one characteristic, commands back on another, thermal frames as 16-bit centi-degree chunks on a third (4 chunks per frame at MTU 517). Verified 2026-11-07 from a laptop: MTU 517, 1.9 frames/s, and the scan kept finding 17 of 19 trackers while connected.

Limits: a tag next to its owner advertises differently and is down-weighted; the board cannot tell who owns a tag; one tag can reappear under a new address after rotation.

## Thermal: a small warm spot that stays put

The MLX90640 gives 32×24 temperatures at 8 Hz in chess mode (two interleaved half-frames 0.125 s apart, so 4 full frames/s; measured 3.93). The board sends every frame to the laptop (USB) or the phone (BLE), where **one heat detector** runs. It averages the frames of the last 1 s (the 8 Hz readout adds ~1.4× pixel noise; a 4-frame mean brings it below the old level and blurs anything that moves), runs three methods on the smoothed frame, applies persistence to each, and votes: 0 nothing, 1 *lead* (one method holds a spot), 2 *strong* (two or more agree on it). It answers `DET,r,a,s,x,y,dC,heat`; the board draws the spot and chirps once for a lead, twice for strong. On the board itself only a coarse hotspot count exists: pixels more than 4 °C above the scene median.

**R, the rule** (ours; ported to Kotlin and verified identical to the Python on a recording). For a frame T:

1. Local background = median of the 7×7 window around each pixel (edge-padded). Candidate pixels: T − background ≥ 2 °C.
2. Group candidates into 8-connected blobs; drop blobs larger than 12 pixels; take each blob's hottest pixel (x, y).
3. Ring contrast: the hottest value within Chebyshev distance 1 minus the median of the ring at distance 3–4; keep if ≥ 2 °C.
4. Not on the outermost row or column (it may be the edge of something larger).
5. Local contrast (Chen et al. 2014): the pixel must beat the mean of every one of the 8 surrounding 3×3 blocks at offsets ±3 by ≥ 2 °C, so a warm patch inside a person or radiator does not count.

    T(x,y) − max_k mean(block_k) ≥ 2 °C,  k over the 8 surrounding 3×3 blocks

**Chess-mode filter** (all detectors): anything that moved between the two half-frames leaves a checkerboard. Over the 5×5 window around the spot, split pixels by parity of (x + y); the spot is an artifact if the two means differ by more than 1.5 °C.

**Persistence** (each method): a spot counts once it has been seen within 1.5 px in two thirds of the frames of the last 1.5 s, at least two (4 of 6 at 4 fps). Time-based, so a sensor-rate change does not change behaviour; confirms in about 1 s. A camera stays put; hands and reflections move.

**Effect of the 1 s smoothing** on the 382-frame close-up recording (2 fps, so a 2-frame mean): R held the camera in 45 frames instead of 19 at the same spot, A in 16 instead of 0; the heat verdict fired in 16 % of frames; the camera-free recording still gave zero.

**A, ADGFNet-Lite** (0.12 M parameters, MIT, IRSTD-1K weights). Input: the frame scaled to 0–1 between its 1st percentile and its maximum (span at least 0.5 °C), then (u · 255 − 87.47) / 39.72, upsampled ×8 bilinearly to 256×192. Output: sigmoid probability map, max-pooled back to 32×24; blobs where p ≥ 0.5, spot at the blob's maximum. On the phone the upsampling and pooling live inside the ONNX graph.

**S, SPIRE** (0.29 M parameters, no license, research use only). Same 0–1 image repeated to three channels, ImageNet normalisation, upsampled ×16; the network returns a heatmap at 1/4 size (128×96). Peaks: cells equal to their 3×3 max-pool and ≥ 0.35, best 8, mapped back with x = (i + 0.5) · 0.25 − 0.5.

Both models were trained on tiny, distant targets (drones, ships). On the 2026-11-03 close-up the camera is a 6×6-pixel block 2–3 °C warm; R held it in 19 frames, A scored 0.00, S 0.04. A close-range rule for blocks, or a model trained on our own frames, is the open item.

## Fusion: weighted leads combined per device

The fusion is **decision-level, evidence-based**: each sense produces leads with a weight in 0–1, leads are attached to one entity per physical device, and the entity's probability is the noisy-OR of the best lead per source. It is not a Kalman-style state estimate: the observations are categorical (a maker, a tag type, a persistent spot) and arrive on different clocks, and a lead-based model stays explainable on a small screen ("TK camera: known device + streaming").

    Wi-Fi sniffer ─┐
    Bluetooth scan ─┼─► one entity per device ─┬─► score: noisy-OR (show > 0.30, alert > 0.60)
    Thermal camera ─┘  (same address · co-varying   └─► locator: strongest fresh RSSI, trend
                        RSSI · spot at close range)
    Board today: rank by the strongest single lead; locator takes the strongest fresh RSSI.
    Phone next: noisy-OR score, entity linking, distance-space fusion, following-you history.

**Score.** Over the best lead per source (so two readings of the same kind never double count):

    P(device) = 1 − Π_i (1 − w_i)

Example: a generic Espressif chip (0.15) that streams nearby (0.40) and passes the motion test (0.70) scores 1 − 0.85 · 0.60 · 0.30 = 0.85. Bands: below 0.30 hidden, 0.30–0.60 "worth a look", above 0.60 "likely" (alert, buzzer).

| Source | Lead | Weight |
|---|---|---|
| Wi-Fi vendor | known device / brand / chip / tracker maker / cellular module / generic | 0.95 / 0.70 / 0.50 / 0.60 / 0.45 / 0.15 |
| Wi-Fi traffic | streaming nearby; motion test positive (upload ≥ 2× when you move) | 0.40; 0.70 |
| Wi-Fi names | camera-like network name | 0.30 |
| Bluetooth | tag away from owner (AirTag, SmartTag) / (Find My, Find Hub) | 0.85 / 0.70 |
| Bluetooth | unknown owner state (Tile, Chipolo…); near its owner | 0.60; 0.20 |
| Bluetooth | glasses maker; name contains tracki | 0.55; 0.50 |
| Thermal | R spot persistent; R + A agree; spot linked to a radio entity at close range | 0.35; 0.55; 0.60 |
| Phone history | seen in ≥ 3 places ≥ 500 m apart in 24 h; 2 places or 3 h while moving | 0.80; 0.55 |
| Later | cellular bursts every ~1 min while moving; lens glint from two angles | 0.75; 0.80 |

All weights are proposals to be replaced by measured precision on labelled recordings (see the test plan). What runs today on the board is the simplified form: candidates ranked by their strongest single lead, then RSSI.

**Linking observations to one entity.** Same address and radio: trivially the same. Wi-Fi + Bluetooth: merge only when the makers agree, the two RSSI traces co-vary (correlation > 0.7 over the last 20 s of a locator walk), or the user says so. Thermal spot + radio device: attach only during a locator walk, when the fused RSSI peaks above −40 dBm while a persistent spot sits near the image centre (0.60; 0.80 if repeated from another direction). Wrong merges hide devices, so the default is to keep entities apart.

**Locating with any mix of senses.** Today the fused level is the strongest fresh RSSI of the two radios, each smoothed by the time-based average above and held 5 s. Planned: fuse in distance space, because a coin-cell tag runs about 10 dB weaker than a camera at the same range:

    d ≈ 10^((P0 − r̄) / (10 n)),  P0 = −45 dBm (Wi-Fi), −55 dBm (BLE), n = 2.5

Take the smaller distance of the two radios. The arrow follows the trend, not the level: mean of the last 3 samples minus the mean of the 3 before, with a ±1.5 dB dead band. Below about 1 m the thermal view becomes the pointer (about 1.7° per pixel; the spot grows as you approach). A tag away from its owner advertises every ~2 s, a camera sends continuously, so the last value is held 5 s and then shown as lost rather than stale.

**Time.** Radio entities expire after 60 s of silence, thermal spots after 3 s. The phone's own Bluetooth log adds the "following you" lead: a stable key per device (Find My key prefix, SmartTag counter, Find Hub EID, else a hash of company ID + service UUIDs + name), place and time, deleted after 14 days; bonded devices are an allow-list.

## Results so far

Every number below comes from one bench (a campus lab, one camera, whatever trackers happened to be in the room); none is a measured detection rate yet.

| Date | Test | Result |
|---|---|---|
| 2026-11-07 | Board + BLE link from a laptop | MTU 517; 1.9 thermal frames/s; `DET`, `PAGE`, `THERM` commands accepted; 17 of 19 trackers still heard while connected |
| 2026-11-07 | Locator, access point as target, channel favouring on | heard in 39 of 42 samples over 20 s (first second is warm-up) |
| 2026-11-07 | Locator, TK camera as target, plain hopping | 0 of 40 samples in 20 s while the device list showed it 2 s old (reason for channel favouring; not re-measured with the camera yet) |
| 2026-11-07 | Bluetooth rules on live traffic | AirTag away (−92 dBm) and Find My item away found; about a dozen Find My items near (phones) correctly weighted 0.20 |
| 2026-11-07 | R rule, phone vs laptop, 382-frame close-up recording | identical: same 19 persisted frames, pixels and contrasts |
| 2026-11-03 | Thermal close-up, camera at 20–30 cm | R held it in 19 frames (longest 143.5–149 s); A 0.00, S 0.04 |
| 2026-11-03 | On-board vendor check | TK camera flagged 0.95 at −37 dBm; AMPAK and Espressif chips at 0.15 |
| 2026-11-02 | Wi-Fi presence, 5 s windows | camera heard in 100% of windows while on, never while off |

Two defects were found only on hardware: tracker addresses were read from a freed temporary (palindromes such as `DD:4D:12:12:4D:DD`), and the locator missed bursty clients because of the hop schedule. Both are fixed on main.

## What is left for extensive testing

The gap between "works on the bench" and "works in a rental" is labelled data: every weight above is a guess until each lead's precision has been measured on recordings where we know what was there. In priority order:

| # | Test | Protocol | Metric and pass criterion |
|---|---|---|---|
| 1 | Labelled sweep set | 3 rooms × each device (TK camera, AirTag, SmartTag, Tile, Tracki, glasses) on and off, at 0.5 / 1 / 2 / 4 m; plus look-alikes: phone charger, laptop, smart plug, AirPods, a friend's phone. Record with `tools/survey.py` and `thermal_host.py --log` | precision and recall per lead; set each weight = measured precision; no look-alike above 0.60; every real device above 0.60 within 60 s |
| 2 | Locator on bursty clients | camera streaming on the hotspot as target; 20 s samples with and without channel favouring; repeat at 1, 3, 6 m | locator heard-ratio ≥ 80% at 3 m; LOST never longer than 5 s while the device transmits |
| 3 | Hot/cold walk | approach each device from 4 m to 0.5 m at 0.5 m/s, three directions, both radios | monotonic fused level in ≥ 80% of walks; "warmer" shown within 2 s of starting; fit P0 per device class for the distance model |
| 4 | Thermal at range and against look-alikes | camera at 20 cm, 50 cm, 1 m, 2 m; charger, bulb, laptop vent, hand, radiator; 2 min warm-up first | R/A/S true-positive and false-positive rates per distance; decide the close-range rule (block instead of spot) and whether A/S stay |
| 5 | Thermal-to-radio linking | locator walk to the camera while recording thermal; check the spot is centred when RSSI peaks | linking rule fires on the camera in ≥ 2 of 3 walks and never on the charger |
| 6 | App over Bluetooth on a real phone | Android 12+; pair, 10 min session, walk 10 m away and back | MTU 517, thermal ≥ 1.5 fps, no disconnects, commands within 1 s; the board keeps scanning |
| 7 | Tracki and glasses rules | on/off survey, device moving (trackers report on motion); glasses recording and idle | a signature seen in ≥ 30% of "on" windows and never "off", repeated in a second pair; then promote the lead to a rule |
| 8 | Panasonic 4K and other misses | survey with the camera on and off | decide a rule (low-weight brand prefix vs traffic-based) without flagging Panasonic TVs |
| 9 | Standalone button | hold 0.7 s on LOCATOR, single and double presses, 50 tries each | ≥ 95% correct actions; no sound toggle on a hold |
| 10 | Battery and duty cycle | A0 divider fitted; 10 h always-on and 24 h duty-cycled runs with the OLED on | runtime meets the power plan; thermal re-warm-up after sleep measured |
| 11 | Following-you log (app) | two days of background scans across ≥ 3 places with one tag planted in the bag | the planted tag reaches 0.80 within the day; no bonded device flagged; battery cost under 5%/day |
| 12 | Non-expert usability | 6–8 participants sweep a staged room with 2 hidden devices, device-only and paired | both found within 10 min by ≥ 5 of 6; no participant blames themselves for a miss (SOUPS 2026 finding) |

Open decisions for the team: hide tags that are near their owner entirely in a car sweep; how much thermal evidence counts in a warm room; whether SPIRE stays at all once A is retrained on our frames.
