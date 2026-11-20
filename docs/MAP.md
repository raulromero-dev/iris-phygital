# Room map: showing where a lead is

Status 2026-11-20: **built in the app, not yet tested on a real walk.** The walk
(`Walk.kt`, `Motion.kt`, `MapScreen.kt`) compiles and was merged into the
Draft v1 UI on 2026-11-19 (opened from the **Room map** card on Sweep). It has
only run on the emulator through the bridge; the next step is a real walk with
a phone, the board and a camera. No firmware or protocol change.
One bench spot walk so far (2026-11-16, below). First walk with the app
(2026-11-20, TK camera): it pointed near the camera but not at it; the walk
wasn't saved, so there are no numbers. FXP70 distance curve measured the same
day (section below): ~−51 dBm at 1 m, n ≈ 1.2. Next: the wall test (scenario 8,
needs a room with a real wall). First saved app walk the same day: right area,
~2.8 m short; the app now guides the walk from the middle of the room (section
"Guided walk" below), not yet walked.
Mock: `phygital/web/map.html` (open the file in a browser, or
`python3 -m http.server 8790 --directory phygital/web` → `localhost:8790/map.html`).
The display thresholds below (6 dB, 0.8 m, 2.5 m) were approved by Aaron on
2026-11-15 as **starting values**. They are still UNCALIBRATED and are to be
fitted on real walks, like `config.h`.

## The question

Today the locator answers "warmer or colder?" for one target. A person in a
hotel room would rather see *where in the room* to look, for every lead at once,
and know when a lead is probably **not in this room** (camera next door,
test plan scenario 8). The map must stay honest: RSSI gives a region, never a
point, and a lead is not a verdict.

## What we can build it from today

| Input | Rate | Quality for a map |
|---|---|---|
| `LOC,<mac>,<wifi>,<ble>,<fused>,<label>` (target only) | ~4/s | best: time-smoothed per radio (τ = 1 s, α ≤ 0.5, `config.h`); a streaming camera's channel is favoured |
| `DEV,<mac>,<W\|B>,<rssi>,…` (every candidate) | one batch / 5 s | coarse: Wi-Fi `rssi` is the **last frame** heard (no smoothing, `Phygital.ino` `devs[i].rssi = rssi`); Bluetooth a 0.7/0.3 per-advert average. A Wi-Fi device is only heard while the hopper is on its channel |
| `STATUS` | 1/s | which device is the target, mode |
| Phone: rotation-vector sensor (heading) | 50 Hz | no permission needed; indoors off by 10–30° near steel and electronics |
| Phone: step detector | per step | misses short shuffling steps in a small room; step length ±10% |
| Phone: ARCore | 30 Hz | cm-level path, but the camera must see the room, phone held up, supported phones only |

Accuracy we have to live with:

- **Noise at one spot.** Measured on the bench after smoothing: an AP spread
  0.7–2.4 dB, a Tile 1.0 dB (CHANGELOG 2026-11-13). Moving a few cm (half a
  wavelength is 6 cm) adds multipath fades of ±5 dB or more; a wall costs only a
  few dB (TESTING.md §8).
- **The body.** Holding the board against the chest typically shadows 2.4 GHz
  by 10–20 dB (literature figure, **not measured on our board**). That is as big
  as the whole across-room signal, so *which way the user faces* can matter as
  much as *where they stand*.
- **Signal across a room.** With n ≈ 2.5, going from 1 m to 4 m costs
  ~15 dB. Against ±5 dB per reading, that is enough to say *which part of the
  room*, not *which object*.
- **Antenna.** All numbers up to 2026-11-16 used the 8 dBi bench antenna. The
  device antenna is now the **Taoglas FXP70** flexible patch (2026-11-20,
  HARDWARE.md #3): ~1 dBi peak on plastic, so expect readings ~7–10 dB weaker
  (estimate) and possibly a flatter turn profile (weaker bearing arrows). A map
  built from **differences between spots** cancels a constant offset; absolute
  labels (CLOSE/NEAR) and the P0 used for "estimated distance" don't. With a
  weaker antenna, P0 = −45 dBm would place cameras **farther** than they are, so
  "maybe next door" would fire too often (the bench antenna had the opposite
  problem). Measure the FXP70's 1 m reading and n before changing P0 (needs
  Aaron's OK).

## Three options

| | (a) Heat trail along the walked path | (b) Spots on a room sketch | (c) Turn in place |
|---|---|---|---|
| How | phone dead reckoning (steps + heading, or ARCore) places every `LOC` sample; colour the path | user sketches the room, stands somewhere, taps "I'm here"; the app attaches readings to that spot | user turns once slowly; RSSI vs compass heading; weakest = body between user and source |
| Gives | a trail with warm stretches | a shaded room with "strongest near here" | a bearing ("roughly that way") |
| Position error | steps+heading: 1–3 m drift over a room walk (as big as the room); ARCore: small | none: the user says where they are | – |
| Covers all leads | target only (`LOC`) | yes: one `DEV` batch per spot covers every candidate | target only |
| Sparse tags (advert every 2–6 s) | few points along the path | fine if the user stands ~8 s | 2–6 samples per turn: too few |
| Non-expert burden | walk naturally (steps) or hold phone up and scan (ARCore) | tap a sketch 4–6 times | turn slowly, board against chest, phone in the same hand |
| Honesty risk | a smooth trail looks precise when it isn't | low: the user sees exactly where they measured | indoor reflections can point the wrong way (±45° or worse) |
| New dependencies | ARCore (camera, supported phone) | none | heading sensor only |

## Recommendation: (b) spots on a sketch, with a slow turn at each spot

1. **Sketch.** One photo of the room, sketched by Gemini Flash (see
   "From one photo" below), which the user corrects by dragging. Or, without
   the photo, "draw it yourself": a rectangle plus labels from a small palette
   (bed, desk, TV, nightstand, armchair, wardrobe). Labels are what the result
   sentence points at.
2. **Stand and turn.** The user walks to a spot, taps where they are, and
   turns once slowly (~8 s) holding the board out in front. The app keeps the
   **maximum** reading of the turn per device: the max is the direction the body
   didn't block, so the reading reflects *where* they stand, not *which way they
   face*. This borrows (c)'s motion without relying on its bearing.
3. **What is stored per spot** (phone only, deleted with the sweep):
   - target: max and median of all `LOC` fused values in the window, count;
   - every other candidate: the `DEV` values that arrived in the window
     (one or two), marked "coarse"; not heard = recorded as not heard.
4. **Map.** Per device, shade the sketch by inverse-distance weighting of the
   spot readings, **relative to that device's strongest spot** (cancels the
   antenna and per-device power offsets). Shade only within ~1.5 m of a spot;
   the rest stays blank, labelled "not measured". No device icon, no pin: a
   soft region and a ring around the strongest spot.
5. **Sentence (calm, lead-not-verdict).**

   | Situation | Text |
   |---|---|
   | fewer than 3 spots | "Mark a few more spots, far apart." |
   | not heard at any spot | "Not heard here yet." |
   | strongest − weakest < **6 dB** | "About the same everywhere you stood. Try opposite corners." |
   | strongest spot within **0.8 m** of a wall, and even there the estimated distance is over **2.5 m** | "Strongest by the window wall, but weak there too. It may be on the other side of that wall." |
   | otherwise | "Strongest near the desk. That's a place to look, not proof. Use Find for the last metre." |

   "Estimated distance" uses FUSION.md §4.1 (P0 = −45 dBm Wi-Fi, −55 dBm
   Bluetooth, n = 2.5), so a weak coin-cell tag isn't mistaken for "next door"
   the way one fixed dBm level would. The 6 dB, 0.8 m and 2.5 m numbers are
   display thresholds, not suspect rules. Aaron approved them as starting values
   on 2026-11-15, and they need fitting like every other number in `config.h`. The test-plan scenario 8 run (camera next door)
   is the check for the wall sentence.
   **Only fine readings name a place.** In the mock's simulation (assumed
   scatter: σ ≈ 2.5–3.5 dB for `LOC`, ≈ 6 dB for a Wi-Fi `DEV` last-frame value),
   coarse readings alone pointed the next-door camera at the desk on the wrong
   side of the room. So a device whose spots carry fewer than 3 fine readings
   gets grey shading and "Only rough readings for this one. Phygital is following
   it now: stand at N more spots." Choosing a device on the map makes it the
   locator target, so the next spots are fine. Shading is alert pink only for
   "look near…"; "maybe not in this room" shades grey.
6. **Hand-off.** "Find" opens today's hot/cold screen on that device, and the
   heat view for the last metre (FUSION.md §4.3). The map says where to start
   looking; hot/cold and thermal finish the job.

Bearing from (c) can be added later as an arrow on each spot once the body
shadow is measured; ARCore (a) is a possible v3 for teams with a supported
phone, reusing the same per-spot storage.

### From one photo (Gemini Flash), added 2026-11-16

Aaron's idea: one photo per room replaces drawing the room, which is the
hardest step for a non-expert. Mocked with a saved example answer (no network
calls, no key): `phygital/web/map.html`.

**Step 1: photo → editable sketch.**
1. The user takes one wide photo from the doorway or a corner.
2. Before anything is sent: "This photo goes to Google (Gemini) to sketch the
   room. Nothing else is sent: no device addresses, readings or location."
   Two choices: *send and sketch* or *draw it myself*.
3. The app sends **only the photo** and asks for structured output:
   - `room`: rough width and depth in metres;
   - `furniture[]`: label plus a top-down rectangle on a 0–1 grid;
   - `objects[]`: label, `box_2d` in the photo (`[ymin, xmin, ymax, xmax]`,
     0–1000, Gemini's box format), a 0–1 floor position, and `hiding_spot`
     (a common camera disguise: clock, smoke detector, USB charger, lamp,
     plant, picture frame, speaker…).
4. The app draws the sketch as a **draft**: "Draft from your photo. Drag
   anything that's wrong." The photo shows Gemini's boxes, so the user can
   compare. The mock's saved answer puts the half-visible armchair ~1 m wrong
   on purpose. Gemini sees only what is in frame, guesses distances, and can
   invent objects.

**Step 2: name and circle likely hiding places in the result.**
- Only when the verdict points into the room ("look near…") and only for
  **Wi-Fi (camera-type) leads**. The flagged objects are camera disguises.
  For a Bluetooth tracker it says instead: "Trackers are small: check bags,
  pockets, and under and behind furniture there."
- Up to 3 flagged objects within **1.3 m** of the strongest spot, nearest
  first: "In your photo, close by: the plant, the USB charger and the desk
  lamp. These are common places to hide a camera, so check them first." The
  result shows the photo with those objects ringed.
- If none is near: "Nothing in your photo there looks like a usual hiding
  place: check under and behind things." (The AirTag under the bed is the
  mock's example of something no photo shows.)
- **The objects never change a device's weight or what counts as a suspect.**
  They only choose the wording and what to ring. Using them as a lead would
  change detection scope, which needs Aaron's approval first.
- The 1.3 m distance and the 3-object cap were approved by Aaron on
  2026-11-16 as **starting values** (display only, still UNCALIBRATED).

**Building it for real.** The Gemini API key can't ship inside the APK. For
the studio prototype, keep it in `local.properties` (not committed) and read it
via `BuildConfig`. A release would need a small server holding the key. The
radio readings still decide *where*; Gemini only shapes the sketch and the
wording. With no data connection or no consent, use "draw it yourself".

### Data flow

```
phone ── one photo ──(consent)──▶ Gemini Flash ──▶ draft sketch + objects ──▶ user drags fixes
board ── LOC (target, 4/s), DEV batch (5 s), STATUS ──▶ AppState (State.kt, unchanged)
phone ── tap "I'm here" ──▶ capture window 8 s ──▶ Spot{x, y, t, readings[mac]}
         heading sensor (optional, v2: bearing of the max)
Spot list ──▶ per-device relative IDW grid ──▶ MapScreen (sketch + shading + sentence)
         └─▶ "Find" ──▶ TARGET,<mac> (existing) ──▶ LocateScreen
```

### Protocol

**v1 needs no new lines.** `LOC`, `DEV` and `STATUS` are enough; the app only
needs a new screen and a `Spot` store.

Optional v2 (firmware, not in this proposal's scope; needs approval):

```
MARK,<n>                                         phone → board: start spot n
SPOT,<n>,<mac>,<W|B>,<max>,<median>,<count>     board → phone: per candidate, raw RSSI since MARK,<n>
```

Why: `DEV` gives one coarse value per 5 s and Wi-Fi's is the last frame only.
Per-candidate max/median/count over the exact capture window would make every
lead as good as the target is today. It does not change what counts as a
suspect.

## Before building: two measurements (≈15 min, a room you control)

`tools/spot_walk.py` guides both and prints the numbers (board on USB:
`.venv/bin/python tools/spot_walk.py --port /dev/cu.usbmodem1101 --label studio`;
dry run without hardware: `tools/bridge.py --replay … --tcp 8799`, then
`--port socket://localhost:8799`). Raw lines go to `data/surveys/` (local only).

1. **Spot-to-spot spread.** Camera hidden in the room, 5–6 spots spread out,
   ~8 s each, board held out in front, turning slowly once. Each spot's value
   is the strongest `LOC` fused reading of its turn, as the app would do. If
   the room's spread is under ~6 dB, the map can't tell sides apart. The script
   also records the coarse `DEV` values to check whether they point the same way.
2. **Body shadow.** At one spot, a slow full turn with the board against the
   chest: max − min of `LOC` fused. If it is small (< 5 dB), the turn can be
   dropped from the instructions; if it is 10–20 dB, the max-of-turn step is
   essential and the bearing idea (c) is worth trying.

Record which antenna was on the board. Repeat 1 with the camera on the other
side of a wall (scenario 8) to check the "other side of that wall" sentence.

## First measurement: studio, 2026-11-16

One run with `tools/spot_walk.py` in the MDE studio. Target: the TK mini spy
camera (weight 95; heard at −62 to −68 dBm before the walk), streaming. Five
spots, 8 s turn each, board held out in front. Spot names are anonymised here
(two were classmates' desks). The raw file stays local in `data/surveys/`.

| Spot | Strongest of turn | Median | Weakest | Readings | Coarse `DEV` |
|---|---|---|---|---|---|
| whiteboard ("board") | **−49** | −52 | −57 | 31 | −54, −50 |
| door | −52 | −56 | −62 | 32 | −59, −53 |
| desk A | −55 | −58 | −61 | 32 | −59 |
| desk B | −57 | −60 | −61 | 31 | −62 |
| crit desk | **−59** | −61 | −64 | 32 | −56, −60 |

| Test | Result |
|---|---|
| Spot-to-spot spread (strongest of each turn) | **10 dB**, above the 6 dB "about the same" value |
| Same, using medians | 9 dB, same order of spots |
| Coarse `DEV` alone | strongest at the same spot (whiteboard) in this run |
| Body shadow (chest turn, 16 s) | **8 dB** (−58 … −66) |
| Holding still, 8 s | 3 dB (−64 … −67) |

What it says:
- **The map can tell sides apart, at least here.** 10 dB between strongest and
  weakest spot. The spots fall in the same order whether we use the strongest
  reading of each turn or the median, so the ranking isn't one lucky reading.
- **Keep "turn once at each spot".** Turning changed the reading by 4–10 dB at
  each spot and 8 dB in the chest test, against 3 dB when holding still. The
  still test (strongest −64) also came out 5 dB below that spot's turn, so
  facing one way would have under-read it. The body blocks less than the
  10–20 dB we assumed from published figures, but still more than the noise.
- **Coarse `DEV` values agreed this time**, unlike the simulation (which assumed
  ±6 dB scatter). One run isn't enough to relax the "≥ 3 fine readings" rule.
- **Limits:** one run, one device, a large open studio rather than a hotel
  room, and 5 spots.

**Where the camera was (Aaron, same day).** The camera was nearest the
whiteboard, between it and the door. Distances in steps (about 0.75 m each):
whiteboard 6 (~4.5 m), door 11 (~8 m), desk A 14 (~10.5 m); desk B and the crit
desk were farther. The antenna was the **8 dBi bench antenna**.
- **The strongest spot was the nearest one, and the order matches distance**
  (whiteboard > door > desk A). So the map would have pointed the right way.
- **Signal fell off more slowly with distance than we assumed.** About 3 dB
  from 4.5 to 8 m and 6 dB from 4.5 to 10.5 m gives a path-loss exponent of
  n ≈ 1.1–1.6, not the 2.5 in FUSION.md. That's plausible in an open studio
  with line of sight. With n ≈ 1.6 and −49 dBm at 4.5 m, the camera would read
  about −39 dBm at 1 m with this antenna, against the −45 dBm we assumed.
- **What this means for the "weak there too" sentence.** The app estimates
  distance from P0 = −45 dBm and n = 2.5. Here that put the camera at ~1.5 m
  when it was ~4.5 m away. It errs toward "in this room", so with the bench
  antenna the "maybe next door" sentence would rarely fire. Re-check with the
  device antenna (now the FXP70, in a fixed stand-in mount) and the scenario 8 wall test before changing anything (a
  threshold change needs Aaron's OK).

**The turns were uneven.** Aaron noticed afterwards that the turns may not
have covered the same "field of view". Readings for each second of each turn:

| Spot | Per second (dBm) | Reading |
|---|---|---|
| whiteboard | −53 −54 −51 −50 −49 −49 −52 −55 | one clear peak mid-turn: a full sweep |
| door | −61 −60 −58 −56 −55 −54 −54 −52 −53 | rising until the end: the turn ended near the camera's direction |
| desk A | −57 −60 −58 −59 −58 −56 −58 −59 | almost flat |
| desk B | −61 −61 −58 −58 −59 −59 −60 −60 | almost flat |
| crit desk | −61 −60 −59 −60 −59 −62 −64 −62 | small dip near the end |

- Near the camera, turning matters (5–9 dB). At the far desks it hardly does
  (3–5 dB, close to the 3 dB of noise). Far away, the signal arrives from many
  directions at once after bouncing around a big room.
- LOC is smoothed over about 1 s, so a turn that stops just as you face the
  camera reads a little low (the door spot). Turns should end where they
  started.
- `tools/spot_walk.py` now paces turns: start facing the same wall, a quarter
  turn at each beep, end facing that wall again. It prints each turn's
  per-second shape and flags "peak in the last second" or "little change
  while turning".

### The phone can check the turn (proposal)

The phone is already in the user's hand, so the app can do what the beeps only
approximate:
- **Measure the turn.** Use Android's *game rotation vector* sensor (gyroscope
  + accelerometer, no compass, no permission). It tracks how far you have
  turned to within a few degrees over 10 s, and isn't thrown off by steel or
  electronics the way the compass is. The app counts degrees: "keep turning…
  270°… done". If the user stops short, it asks for one more turn.
- **Pace it.** A short vibration every 90°, plus "slower" if the turn is faster
  than ~45°/s. The 1 s smoothing needs about 2 s per quarter turn.
- **Label each reading with a direction.** Every `LOC` reading gets the heading
  it was taken at. The spot's value is still the strongest reading, but the
  direction of that reading gives a **bearing arrow** at each spot for free:
  option (c) without asking for a separate turn-in-place step. Near the source
  (whiteboard: one clear peak) the arrow is meaningful. Where the turn is flat
  (far desks) the app hides it.
- **How to hold it.** Hold the phone and the board together in one hand,
  facing the same way, with the board's antenna a few centimetres above the
  phone. The phone is metal and would shadow the antenna if it were between
  them.
- **For the next bench run,** before the app exists: a phone sensor-logging
  app with remote access (e.g. phyphox) could stream the phone's rotation to
  the laptop over Wi-Fi, so `spot_walk.py` could record heading next to `LOC`.
  The phone and laptop use the network; the board still only listens.

## Second measurement: FXP70 distance curve, 2026-11-20

**Setup.** Board fixed on a desk in the studio, **Taoglas FXP70 on the inside
wall of the printed shell** (HARDWARE.md #3). TK spy camera in iWFCam live view,
moved to each distance; locator locked on it (`TARGET`), 30 s of `LOC` per point
(~114 lines, scratch script, not committed). Distances are rough (paced by eye).
One camera, one room, one run per point.

| Distance | Path | Median (dBm) | SD (dB) | Fresh / lost |
|---|---|---|---|---|
| right beside it | clear | −28 | 1.7 | 79 / 35 (camera reconnecting) |
| 1 m | clear | −52 | 3.1 | 113 / 1 |
| 2 m | clear | −53 | 1.8 | 114 / 0 |
| ~3 m | clear | −56 | 1.4 | 114 / 0 |
| 5–6 m (near the room's wall) | clear | −61 | 1.2 | 114 / 0 |
| 2 m | column between | −55 | 0.8 | 74 / 40 |
| ~3 m | column between | −57 | 1.0 | 113 / 0 |

Left out: a first ~3 m clear run (−61, 55 of 115 lost) where live view had
dropped; the rerun above had none lost. Earlier the same day, with the camera
idle (live view closed), the board heard nothing from it at all.

What it says:
- **Fit, 1–5.5 m clear:** about **−51 dBm at 1 m, n ≈ 1.2**, against the
  P0 = −45 dBm and n = 2.5 the app uses (FUSION.md §4.1). The 2026-11-16 bench
  antenna run gave n ≈ 1.1–1.6: indoors, past 1 m, reflections keep the level
  nearly flat.
- **Almost all the change is in the first metre:** ~24 dB from beside the camera
  to 1 m, then only ~9 dB from 1 m to 5.5 m across the whole room.
- **What the app's estimate would say today:** −52 → ~1.9 m (real 1 m), −56 →
  ~2.8 m (real ~3 m), −61 → ~4.4 m (real 5–6 m). Within about a metre inside
  this room; the slope, not the offset, is the problem.
- **The column cost ~1–2 dB**, inside the noise; at ~3 m the camera's exact spot
  mattered more than the column.
- **For the map:** spots 2–3 m apart will often differ by only 3–5 dB, under the
  6 dB "about the same everywhere" value. The map points clearly only when one
  spot gets within ~1 m of the camera; otherwise it should say it can't tell,
  which it already does. The hot/cold and heat view remain the tools for the
  last metre.
- **"Maybe next door" is not validated.** With a curve this flat, a camera
  across a large room and one behind a wall could read alike. No hard wall in
  this room, so the wall test (TESTING.md scenario 8) is still open.

**Not changed:** P0, n and the 6 dB value stay as they are until the wall test
(and ideally a second room) is done; any change needs Aaron's OK.

## Guided walk: start in the middle, follow the arrow (built 2026-11-20)

**Why.** The first saved app walk (2026-11-20, TK camera, FXP70 on the shell
floor) started in a corner and went along one wall. Four spots: strongest
−55, −54, −59 and **−45 dBm** (spot 4), so the app said "look near spot 4"
(14 dB spread) with a bearing arrow; the camera was 4 steps (~2.8 m) to the
left of spot 4. Right area, but no spot got within ~1 m, and the distance curve
above says that is where the reading actually changes. The sketch was also
set to 4.5 × 3.5 m while the camera was ~6 m from the start, and the user may
have faced the near wall at *Start*, which turns the drawing (not the readings)
by 180°.

**How it works now** (`Walk.guide`, `MapScreen.kt` walk guide card):
1. *Start the walk* without a tap puts "you" in the middle of the sketch.
2. After each turn the guide says one of:
   - **Follow the arrow**: walk about 1.5 m that way, measure again. A live
     line says "Turn left 40°" / "Straight ahead" from the phone's heading,
     shown only near the spot the arrow was measured at.
   - **Weaker here: go back to spot N** (this spot is ≥ 3 dB below the best),
     then follow that spot's arrow, or try another direction if it has none.
   - **No clear direction here** (the turn changed the reading < 5 dB).
   - **Close to spot N** once the best spot reads **≥ −50 dBm** (FXP70 read −52
     at 1 m): a *Find* button hands off to hot/cold for the last metre.
3. The map, shading and verdict card are unchanged.

Values: `CLOSE_DBM` −50 (approved by Aaron 2026-11-20 as a starting value),
`RISE_DB` 3, `GUIDE_STEP_M` 1.5 m, `AHEAD_DEG` 20° (proposals). Display and
guidance only; nothing about what counts as a suspect changed. Replaying the
saved walk through the rule: spots 1–2 "follow the arrow", spot 3 "weaker,
go back to spot 2", spot 4 "close, use Find".

**Not yet checked on a walk.** Built and installed on the test phone; the next
walk should start in the middle with the room size set to the real room.

## In the app: walk with the phone (written 2026-11-16, built; not yet walked)

Opened from the **Room map** card on the Sweep tab (it was a *map* tab until
the 2026-11-19 Draft v1 merge). Code:
`app/.../Walk.kt` (state and rules, same as the web mock), `Motion.kt` (phone
sensors), `MapScreen.kt` (UI). It uses only existing lines (`LOC`, `DEV`,
`STATUS`) and the existing `TARGET` command. **No firmware or protocol change.**

**How a walk goes**
1. Pair the board, open *Room map*, pick the lead (this sends `TARGET`, so its
   readings are fine). Set the rough room size and your step length.
2. Tap where you are on the sketch, face the far wall (the top of the sketch),
   and press *start*. That direction becomes "up".
3. Walk. **The accelerometer counts steps and the rotation sensor gives the
   walking direction**, so a dot follows you on the sketch with an error circle
   that grows as you walk (0.3 m plus 15% of the distance; proposal). Step
   counting drifts, so a tap on the sketch always moves the dot to where you
   really are.
4. *Measure here*: turn once. The rotation sensor counts the degrees. The phone
   vibrates every 90°, says "slower" above 70°/s, and finishes after 360° (at
   least 6 s; 25 s at most; *stop here* keeps what was measured). Without a
   rotation sensor it falls back to a timed 8 s turn and tapped spots.
5. Each spot keeps every `LOC` reading with the phone's heading at that moment,
   plus the `DEV` values of the other leads. The map, shading and sentence
   follow the same rules as the mock (6 dB, 0.8 m, 2.5 m, ≥ 3 fine readings).
   Spots are named by number and wall ("far / near / left / right wall")
   because there is no photo or furniture in this version.
6. **Bearing arrow**: when a turn went ≥ 300° and changed the reading by ≥ 5 dB
   (1-second means), the spot shows an arrow toward the heading of its
   strongest reading, looked up 1 s earlier because `LOC` is smoothed with τ = 1 s.
7. *Save walk* writes the whole walk as JSON on the phone (readings, headings,
   turns, step-counted vs tapped positions). Get it with
   `adb pull /sdcard/Android/data/app.phygital/files/walks/`. It holds other
   people's addresses (the `DEV` values), so it stays local like `data/surveys/`.

**Sensors (no permissions needed).** Heading comes from the *game rotation
vector* (gyroscope + accelerometer, no compass), so steel and electronics
don't bend it. Its "north" is arbitrary, which is why the walk starts by
facing the far wall. "Forward" is the top edge of the phone when held flat,
and out of the back when held upright, blended by tilt. Steps come from our
own accelerometer peak detector (1.2 m/s² above gravity, ≥ 300 ms apart), not
Android's step detector, which needs the activity-recognition permission and
reports late. The phone vibrates at each quarter turn (`VIBRATE`, a normal
permission with no prompt).

**Hold the phone and the board together, facing the same way,** with the
board's antenna a few centimetres above the phone (the phone is metal).

**New values (proposals, UNCALIBRATED, display and guidance only):** 360° per
turn, 6 s minimum, 25 s maximum, 70°/s "slower", arrow at ≥ 5 dB and ≥ 300°,
1 s lag, step length 0.7 m, error 0.3 m + 15% of distance walked. None of these
changes what counts as a suspect.

**Not in this version:** the room photo and Gemini sketch (needs an API key),
furniture labels, saving several rooms.

## Privacy

Spot readings include third-party addresses; they stay on the phone, are
never uploaded, and are deleted with the sweep (same rule as FUSION.md §5b).

The room photo is the **one thing that leaves the phone**, and only after the
user agrees. It can show the user's belongings, documents or other people.
Send the photo alone (no addresses, readings or location), keep it on the
phone only for the current sweep, and always offer "draw it myself".
