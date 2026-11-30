# Labelled bench recordings

Plan for the recordings that turn our camera-finding guesses into measured
numbers (Aaron, 2026-11-30). Every weight in [FUSION.md](FUSION.md) and every
threshold marked *calibrate* or *UNCALIBRATED* in `Phygital.ino` / `config.h`
is a starting estimate. These recordings are the labelled set they get fitted
on (FUSION.md §7), and they also answer the open questions from
[CHANGELOG.md](../CHANGELOG.md): do receipts separate a Wi-Fi 6 camera from a
phone on a live stream, does Confirm work, how far can heat see.

**Status (2026-11-30):** Block A partly recorded on the Wi-Fi 6 hotspot (TK and Blink, one or two runs per state) and Block F (glasses) partly recorded; results below. Block 0 (clean, glasses out), the Wi-Fi 4 half of A, and B–E not recorded yet.

## What each block answers

| Block | What we record | Answers / fits | Time |
|---|---|---|---|
| **0. Empty room** | no test devices, 10 min, twice (day, evening) | the background: neighbours' devices that already look like leads (false alarms we can't blame on our devices) | 20 min |
| **A. Camera states** | TK and Blink: off / idle / live view (Blink also: motion clip), board 1 m away, 3 repeats | `UPLOAD_BYTES` (20 kB / 5 s), the **receipt rule** for Wi-Fi 6 cameras (FEAT `acks`/`bas`, empty frames), idle signatures, vendor flag time | ~1.5 h |
| **B. Distance** | TK and Blink in live view at 0.5 / 1 / 2 / 4 m, 1 repeat | `NEAR_RSSI` (−65), the room-map distance curve (P0, n) with the product antenna, how far heat sees a camera | 45 min |
| **C. Look-alikes** | a phone streaming video, a laptop on a call, a smart plug, a phone charger, AirPods | false alarms: the traffic rule must not flag the phone, the vendor rule the plug, the heat rule the charger | ~1 h |
| **D. Heat only** | camera and charger at 0.5 / 1 / 2 m, in a cool and a warm room; camera with Wi-Fi off (SD card mode, if the TK allows) | heat lead/strong weights (0.35 / 0.55), `HOT_DELTA_C`, whether models A/S ever help at room scale | 45 min |
| **E. Confirm** | Confirm this camera on the TK, the Blink, and a look-alike (phone streaming), 3 runs each | whether the light-blink test confirms a real camera and never a look-alike; its weight (planned 0.70, "motion test") | 45 min |
| **F. Smart glasses** | Meta Ray-Ban: in the case, worn idle, taking a photo, recording video, importing media to the phone, (livestreaming if set up), at 1 / 3 / 6 m, 3 repeats at 1 m; plus a `tools/survey.py` on/off pair to learn their full signature | whether the Meta company-ID rule (`TAG_META`, 0x01AB / 0x058E) sees them in every state or only while pairing/importing; whether recording or importing shows on Wi-Fi (Meta Platforms prefixes, 0.50) or in Bluetooth traffic; the glasses weight (planned 0.55); range; test plan scenario 1 | 1 h |

About **6 h** of recording in total, best split over two or three sessions
(A + 0 first). Each condition is **2 minutes** (24 of the board's 5 s
reports: enough for FEAT to visit the camera's channel several times while
hopping) unless the block says otherwise.

## Devices

From [TESTING.md](TESTING.md), what we have:

- **TK mini spy camera** (iWFCam app; our only "known device", `00:00:00:13:4A:AE`, weight 0.95). Video is invisible on a Wi-Fi 6 network (2026-11-14).
- **Blink Mini 2K+** (`3C:A0:70:2D:C3:EE`, "Blink by Amazon", 0.70). Idle = 20 B/s heartbeats; motion = clip bursts; live view = ~256 kB/s.
- There is **no second spy camera**. Both cameras we have are on the maker list (TK as a known device, Blink as a camera brand), so these recordings can't show how a camera that is *not* on the list does; that needs a cheap unbranded camera (see Open decisions).
- **Meta Ray-Ban glasses** (here now). Flagged today only by the Bluetooth company IDs in their advertisements, a lead (Meta's IDs also appear on Quest headsets). Note their Bluetooth and Wi-Fi addresses from the Meta AI app before the run; the phone they pair with is part of the setup, so note it too.
- Look-alikes: Pixel (also the hotspot), iPhone 16 Pro, a laptop, a phone charger, AirPods.
- **To borrow:** one **smart plug or bulb** on an Espressif or Tuya chip (the classic look-alike for camera chips), and if possible a **Wi-Fi 4 router** or a router that can be set to "b/g/n only".

## Networks: the most important variable

Whether the board can see a camera's video depends on the network, so Blocks
A and C are recorded on **two networks**:

1. **Wi-Fi 6, 2.4 GHz:** the Pixel hotspot, as in the 2026-11-14 findings. Here only the empty frames and receipts are visible.
2. **Wi-Fi 4, 2.4 GHz:** a router set to b/g/n only (borrowed). Here the video should be visible, so the byte-rate rule can be fitted.

Note the channel. Cameras on **5 GHz** are invisible to the board (ESP32-S3 is
2.4 GHz only); record one 5 GHz run anyway to document the miss.

## Before each session

- [ ] Board: **Alpha** (thermal camera, touch screen, motors), firmware from
  `main` at the commit noted in the run sheet; `PAIR` as usual. Note **which
  antenna** is fitted.
- [ ] Laptop: `.venv` ready, port free (`lsof /dev/cu.usbmodem*`).
- [ ] Every test device's Wi-Fi and Bluetooth addresses written down
  (phones: turn off private/random addresses for that network, or note what
  they show).
- [ ] Devices not under test **off or out of the room**.
- [ ] Thermal camera on for 2 minutes before Block B or D (warm-up).
- [ ] A tape measure; marks on the floor at 0.5 / 1 / 2 / 4 m in a straight
  line, board at chest height on a stand, pointed at the device.

## One run

```sh
RUN=data/recordings/$(date +%F)/A_tk_live_1m_r1        # block_device_state_distance_repeat
mkdir -p $RUN
.venv/bin/python thermal/thermal_host.py --port /dev/cu.usbmodem3101 \
  --board-log $RUN/board.log --frames $RUN/frames.csv --log $RUN/det.csv
# start the device state, wait 2 min, Ctrl-C
```

`board.log` keeps every line the board sends (DEV, FEAT with receipts, STATUS,
LOC, SEEN, [VENDOR], [TAG]) with the time. `frames.csv` keeps the thermal
frames and `det.csv` the heat verdict per frame, so the same run can later be
replayed through new rules. For Block E, also note what the app's Confirm
result said.

Then add one row to `data/recordings/runs.csv`:

| column | example |
|---|---|
| run | `2026-12-02/A_tk_live_1m_r1` |
| block | A |
| device | TK |
| mac | `00:00:00:13:4A:AE` |
| state | off / idle / live / motion / streaming / charging |
| distance_m | 1 |
| network | pixel-wifi6-ch1 |
| room | studio |
| antenna | XIAO stock |
| firmware | `9a08d45` |
| start, end | 14:02:10, 14:04:10 |
| app_showed | "Medium · TK mini spy camera" at 0:08 |
| notes | anything odd |

`data/recordings/` is local only (`.gitignore`): it holds neighbours'
addresses. Masked excerpts can go to `data/thermal_runs/` like the 2026-11-03
ones.

## Afterwards: what gets fitted

A scoring script (to write once Block A exists) replays each `board.log`
against `runs.csv` and measures, per lead:

1. **Hit rate** (the labelled device got the lead while on) and **false
   alarms** (any lead on a look-alike or in Block 0). The FUSION.md weight
   becomes the measured precision.
2. **Time to first flag** per device and state.
3. **The receipt rule:** receipts/s and empty frames/s for TK live vs idle vs
   phone streaming vs laptop. Proposed only once the numbers separate; it
   changes what counts as a suspect, so it goes to Aaron before any code.
4. **Distance:** RSSI per metre for each camera with the product antenna
   (P0, n), and the largest distance at which heat still holds the camera.
5. **Targets** (FUSION.md §7): no look-alike above 0.60, every real camera
   above 0.60 within 60 s, on both networks. Whatever misses stays listed as
   a known limit in the README rather than hidden.

## Block F notes (glasses)

- The wearer is a team member, and so is anyone in view (TESTING.md
  scenario 1 consent note).
- Record the glasses' own states one at a time, with the paired phone in the
  room: what we want to know is which state is visible, not just "glasses
  present". Write the moment each photo or video starts and stops in the run
  sheet's notes (the white capture light is on while recording).
- Do one `tools/survey.py` pair (glasses in the case, then worn and recording)
  so the diff shows everything they advertise, not only what the current
  rule matches.
- A Quest headset or another Meta device in range would be the look-alike, if
  anyone has one.

## Block A results (2026-11-30, Wi-Fi 6 hotspot)

Aaron and Raul, studio, Aaron's OLED board (no thermal camera) with the
Taoglas FXP70 flex antenna, firmware `93e5442`, cameras about 1 m from the
board. Network: Raul's Pixel hotspot (Wi-Fi 6; the cameras on 2.4 GHz,
channel 1; the band can't be forced on this Pixel). TK viewed in iWFCam on
the hotspot phone itself; Blink viewed in the Blink app on Aaron's phone over
cellular. The borrowed Meta glasses lay in the same place for every run.
Rates are **per second of listening on the camera's channel** (FEAT dwells ×
0.12 s); "receipts" = ACKs + BlockAcks addressed to the camera.

| Run | Repeats | Listed | Data | Empty frames/s | Receipts/s | STREAMING NEARBY |
|---|---|---|---|---|---|---|
| Both cameras off (baseline) | 1 | – | – | – | – | 0 |
| TK idle | 2 | once, then **dropped after 60 s** | 0 | 0 | 0 | 0 |
| TK live view | 2 | every report (weight 95) | **0.2–0.3 kB/s** | 7.3–8.9 (every frame) | **50–61** | **0** |
| Blink idle | 1 | twice (one 94 B heartbeat), **dropped after 60 s** | heartbeat only | 0 | ~2 | 0 |
| Blink motion clips | 1 | every report (weight 70) | 74 kB/s, 47 big frames/s | 0 | ~92 | 15 of 24 reports |
| Blink live view | 1 | every report (weight 70) | 78 kB/s, 48 big frames/s | 0 | ~155 | 17 of 25 reports |

What it means (two runs at most per state: leads for the next sessions, not
fitted numbers):

1. **Idle cameras disappear.** Both were heard once or twice right after they
   connected, then not at all for the rest of the 2 minutes, so the board's
   60 s memory dropped them. A sweep of a few minutes can miss an idle
   camera entirely. The vendor rule would flag them (0.95 / 0.70) *if* the
   board heard one frame, but while hopping 11 channels it rarely does.
2. **The TK's video is invisible, its receipts aren't.** Every frame heard
   was an empty frame; the byte-rate rule never fired (as on 2026-11-14).
   Receipts were 50–61/s live vs 0 idle, steady in every 5 s report.
3. **The Blink is caught while it sends.** Its clips and live view came
   through as real data and STREAMING NEARBY fired in two thirds of reports,
   even with only 3–4 dwells per report on its channel.
4. **The camera's own Wi-Fi generation decides, not only the network's.**
   Same Wi-Fi 6 hotspot: the Blink sends Wi-Fi 4 frames (decodable), the TK
   Wi-Fi 6 data frames (not).
5. **Part of the TK's visibility was the locator.** As the top candidate it
   became the AUTO target and the board favoured its channel (23 dwells per
   5 s report vs 3–4 for the Blink). A camera that isn't the target gets
   about a fifth of that listening time.
6. **Background:** with both cameras off, no Wi-Fi lead at all. Bluetooth
   had other people's trackers: four AirTags "away" (one at −63 dBm), a Find
   My item, three Tiles, a Google tag.

**Phone look-alike (Block C, attempted):** Aaron's iPhone on the same hotspot
scrolling Instagram Reels for 2 min was **never heard**: it joined on 5 GHz,
the cameras on 2.4 GHz. So on a dual-band network a phone doesn't look like a
camera (and a 5 GHz camera is just as invisible). Whether a phone's receipts
overlap the TK's 50–61/s needs everything on 2.4 GHz: the borrowed Wi-Fi 4
router session. On 2026-11-14 an iPhone that happened to be on 2.4 GHz showed
~25 receipts/s while scrolling.

**Proposals from these results (not built; each changes what the user sees,
so Aaron's call):**
- Keep a camera listed longer than 60 s once a maker rule has matched it
  (e.g. 10 min, "last heard 3 min ago"), so an idle camera heard once stays
  on the list for the rest of the sweep.
- A receipt rule for Wi-Fi 6 cameras, e.g. "≥ 40 receipts/s with ≥ 5 empty
  frames/s and almost no data = possibly streaming", once the phone and
  laptop look-alikes are measured on 2.4 GHz.
- Spend some extra listening on the channels where maker-matched devices
  were heard, not only on the locator target's.

**Still to do in Block A:** Blink idle and live repeats, a third repeat of
everything, the Wi-Fi 4 router half, Block 0 with the glasses out of the room.

## Block F results (2026-11-30)

Aaron, borrowed Meta Ray-Ban glasses (no Meta AI app: not ours, so media
import and livestream untested), Aaron's OLED board (no thermal camera), the
Taoglas FXP70 flex antenna, board on a table, one run each (no repeats yet).
Raw logs and `runs.csv` stay local in `data/recordings/2026-11-30/`.

| Run | Distance | Adverts/s | RSSI (dBm) | Flagged |
|---|---|---|---|---|
| In the closed case | 1 m | ~14 | −44 … −59 | yes, "Meta glasses ?" (weight 55) |
| In the case, another room | 10 m+, through a wall | ~10, then **silent** after ~1.5 min | −72 … −82 | yes, until silent |
| Worn, idle | 1 m | ~1.3 | −58 … −72 | yes |
| Worn, taking 3–4 photos | 1 m | ~1.2 | −62 … −76 | yes |
| Worn, recording video | 1 m | ~1.1 | −63 … −76 | yes |
| Lying out, not worn | ~5 m (7 steps) | ~1.1 | −70 … −77 | yes |
| Worn, facing away (survey) | ~1 m | | −70 | yes |

What it means:

1. **The company-ID rule saw them in every state**: in the case, worn, at
   5 m, through a wall.
2. **Photos and video are invisible over the air.** Advert rate, RSSI and
   Wi-Fi were the same as idle (media stays on the glasses until it is
   imported). The board can say "Meta glasses are near you", not "they are
   recording". Recording shows only as the white capture light: a job for the
   lens/light sense that isn't built.
3. **In the case they advertise ~10× faster** than when out (charging or
   update mode), and in another room they went silent after ~1.5 min.
4. **A head costs about as much as several metres:** worn at 1 m read about
   what lying out at 5 m did. Hot/cold works better on glasses lying in a room
   than on a person wearing them.
5. **The address rotates** (two different random addresses within 15 min);
   the rule follows the content, so it keeps matching.
6. **Stale listing:** after the glasses went silent the board kept listing
   them with their last RSSI for minutes.
7. **Full advertisement** (needed the survey fix, see CHANGELOG): flags
   `02 01 0A`, manufacturer data for company **0x01AB** (Meta) starting
   `80 02 01 FF …`, and the 16-bit service UUID **0xFD5F** (Meta). Today's
   rule matches the company ID only; requiring FD5F too, or the first data
   bytes, might separate glasses from Quest headsets. Needs a Quest advert to
   compare, and it is a rule change (Aaron's call).

Still to do in Block F: repeats, media import and livestream (need our own
glasses or the owner's phone), a Quest as the look-alike, one survey with the
glasses in the case.

## Open decisions

- Borrow a smart plug and a Wi-Fi 4 router (or a router with a b/g/n mode)?
- Buy one cheap unbranded Wi-Fi camera (no maker match, generic chip)? Without
  it, nothing tests the case the traffic and receipt rules exist for: a camera
  only its behaviour can give away.
- Who records which block, and when? Block A + Block 0 first.
- Is a second, smaller room needed for Block B (the studio measured only
  ~9 dB across the room on 2026-11-20)?
