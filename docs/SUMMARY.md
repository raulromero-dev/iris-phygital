# Phygital in brief: senses, decisions, plan

2026-11-08 · Raul. A short version of the tech report, for explanations and visuals: what each sense does, how sure it makes us, and what is still to come. Shared doc with the same content: https://claude.ai/artifact/2ff92ERZpbu8SWLce4sVws

## Why several senses

No single sense covers every device: a camera that records to an SD card has no radio, a tracker with its owner nearby goes quiet, and a warm spot has no name. Each sense sees a different slice, so we blend them.

| Sense | Sees | Blind to | Devices it covers |
|---|---|---|---|
| Wi-Fi sniffer | who transmits on 2.4 GHz, their maker, how much they send | 5 GHz cameras, devices that are silent, randomised phone addresses (skipped on purpose) | Wi-Fi cameras; the Wi-Fi side of trackers |
| Bluetooth scan | what a tag advertises: family, owner state | anything that does not advertise; who owns a tag | AirTag, SmartTag, Find Hub tags, Tile, Chipolo, Pebblebee; glasses makers as a lead |
| Thermal camera | warm electronics, 55° view, 2 frames/s | cold devices, anything behind glass, identity | cameras with no radio; corroboration for the others |
| Planned: cellular, lens glint | cellular bursts; a lens reflection | | Tracki-type GPS trackers; any lens |

Everything listens. The device never joins a network, connects to a tag or transmits on cellular bands.

## Wi-Fi sniffer

The radio listens to every Wi-Fi frame nearby without joining anything, and reads only the header: who sent it, how long it is, on which channel, how strong. The content stays encrypted and is never decoded.

**Who made it.** The first bytes of every Wi-Fi address are assigned to a chip maker by the IEEE. From that public registry we keep 1,198 address prefixes that point to makers of cameras, trackers, cellular modules, glasses or generic IoT chips. The prefixes were selected offline with regular expressions over the makers' names; on the device itself the match is exact: the longest prefix that fits the address wins. So the rules cover far more than 2,000 devices: every device from those 1,198 makers' address blocks.

**Cheap cameras give themselves away.** Many ship with placeholder addresses no registered maker uses (`00:00:00:…`, `00:11:22:…`, `12:34:56:…`). Our bench camera is `00:00:00:13:4A:AE`. Placeholders are flagged at 0.30–0.45.

**Camera-like behaviour.** Every 5 s: a device uploading 20 kB or more while closer than about −65 dBm is "streaming nearby"; a network named IPCAM, LOOKCAM, SPYCAM, P2P and similar is "camera-like".

**Weights (changed 2026-11-08, Raul's decision):** camera brand 0.50 → **0.70**, camera chip 0.35 → **0.50**, GPS tracker maker 0.45 → **0.60**, cellular module 0.30 → **0.45**, smart-glasses maker 0.35 → **0.50**. Unchanged: known bench device 0.95, placeholder 0.30–0.45, generic IoT chip 0.15. Anything at 0.30 or above is a suspect. The weights are still estimates to be replaced by measured precision on labelled recordings.

## Bluetooth

Trackers change their address all the time (an AirTag daily when away from its owner, a SmartTag every 15 minutes), so the address is useless. We listen to what the tag broadcasts and recognise the *format*: that tells us the family, and inside the format a bit or two tells us whether the owner is nearby.

| What we read | What it tells us |
|---|---|
| Apple company code + Find My message type | AirTag, or another Find My item (AirPods and iPhones are recognised and ignored) |
| Length of the Apple message | long form = away from its owner; short form = owner's phone is near |
| Samsung service `FD5A` and its first byte | SmartTag; away, unknown or with its owner |
| Google service `FEAA` frame `0x40/0x41` + flags | Find Hub tag (Chipolo, Pebblebee, Moto Tag); phones on the same network are skipped; `0x41` = away 4 h or more |
| Service codes `FEED`, `FE33`, `FA25` | Tile, older Chipolo, Pebblebee; they do not say where the owner is |
| Company codes for Meta, Luxottica, Snap; a name containing "tracki" | leads only, not confirmed on our bench |

This list is deliberately fixed and short: unlike Wi-Fi, where a 1,198-rule registry names makers, Bluetooth recognition is a handful of exact message formats taken from the open-source AirGuard app. A tag that reports "owner nearby" is weighted 0.20; away from its owner 0.85 (AirTag, SmartTag) or 0.70; unknown 0.60.

Verified: real AirTags and Find My items in the lab, and a Pixel 11 Pro paired to the board over the same radio.

## Locator

The locator turns signal strength into "warmer / colder" for one chosen device, whichever radio it uses. A Wi-Fi camera is followed by its Wi-Fi frames, an AirTag by its Bluetooth broadcasts; a device heard on both is followed by whichever is stronger at the moment.

- Target: AUTO picks the top suspect; hold the button 0.7 s to step through the list, or tap a device in the app.
- Signal: each radio keeps a smoothed average (70% old, 30% new); the bar runs from −90 dBm (far) to −30 dBm (touching); labels VERY CLOSE / CLOSE / NEAR / FAR; the buzzer clicks faster as it rises; LOST after 5 s of silence.
- A fix from the bench: a camera on a hotspot only transmits in bursts, so the channel sweep missed it (0 of 40 samples). Once a target is heard, the radio now spends half its time on that device's channel (39 of 42 samples heard on an access point).
- The phone adds the trend arrow: the last three readings against the three before.

Not yet: fusing the two radios in distance rather than signal (a coin-cell tag is ~10 dB weaker than a camera at the same range), and using the thermal view as the pointer under 1 m.

## Heat signal

A 32×24 thermal camera (MLX90640) takes about two pictures a second. The board streams them to the laptop or the phone, which runs three independent detectors on each picture and sends back one line: which detectors see a spot, and where.

| Detector | What it is | How it works, in short |
|---|---|---|
| **R, the rule** (ours) | hand-written checks | A pixel counts if it is ≥ 2 °C above the 7×7 median around it, the blob is ≤ 12 pixels, it is ≥ 2 °C above the ring around it, it is not on the frame edge, and it is warmer than every one of the 8 surrounding 3×3 blocks (so a warm patch inside a person or radiator does not count). |
| **A, ADGFNet-Lite** | a small neural network (0.12 M parameters, MIT license), trained on infrared images of distant drones and ships | The picture is rescaled to 0–1, enlarged 8×, run through the network; the output probability map is folded back to 32×24 and thresholded at 0.5. Runs on the phone from a 0.5 MB ONNX file. |
| **S, SPIRE** | a small network (0.29 M parameters, no license: internal testing only, never shipped) | Three-channel input, enlarged 16×; returns a heatmap at quarter size; peaks above 0.35 that are local maxima become spots. |

Two filters apply to all three: a *chess* filter (the sensor reads two interleaved half-frames 0.25 s apart; anything that moved between them leaves a checkerboard and is dropped) and *persistence* (a spot counts only if seen within 1.5 px in 4 of the last 6 frames: cameras stay put, hands do not). The board chirps when 2 of 3 detectors agree.

**What has been shown so far, honestly:** one recording, the bench camera at 20–30 cm. There the camera is a 6×6-pixel block 2–3 °C warm; R held it in 19 frames, A and S never fired (they were trained on tiny distant dots, not a block). The phone's copy of R gives exactly the laptop's result. We have **not** yet tested other distances, look-alikes (chargers, bulbs) or other rooms, so "works at 30–60 cm in different circumstances" is not yet a claim we can make. A close-range rule for warm blocks is the open item.

## Sensor fusion

**What combines today.** Two small pieces already do: the candidate list merges Wi-Fi vendor matches and Bluetooth trackers into one ranking (strongest lead first), and the locator fuses both radios for one target. There is no cross-sensor scoring yet: a warm spot and a Wi-Fi address are never tied to each other, and a device seen by two senses is not scored higher for it.

**The plan, high level.**

1. One entity per physical device. Observations attach to it: same address on the same radio is trivial; Wi-Fi and Bluetooth are merged only when the makers agree or their signal strengths rise and fall together as you walk; a thermal spot attaches only when you are close (signal above −40 dBm) and the spot sits in the middle of the view.
2. Every observation is a lead with a weight. The entity's score is the noisy-OR of the best lead per source: P = 1 − ∏(1 − w). A generic chip (0.15) that streams nearby (0.40) and reacts to your movement (0.70) scores 0.85.
3. Bands: under 0.30 hidden, 0.30–0.60 "worth a look", above 0.60 "likely" and the buzzer.
4. Weights are fitted on labelled recordings (each device on and off, at four distances, with look-alikes), not guessed.
5. The board keeps the simple ranking; the phone runs the full model.

**Why thermal is the hard one.** Heat has no identity: a warm spot is just a warm spot, and chargers, bulbs and people are warm too. So thermal can only *corroborate* a radio lead (when you are on top of a device and the view shows a persistent spot there) or stand alone as "warm object, look for a lens". That is why its weights are low (0.35 alone, 0.55 when two detectors agree, 0.60 when linked to a radio device at close range) and why the close-range block rule matters.

## Tracking over time

Objective: tell the user which devices keep turning up wherever they go, without being paired to their phone. A neighbour's tag is seen in one place; a tag in your bag is seen everywhere.

Plan (phone only): a short passive Bluetooth scan every 5–10 minutes; each device keyed by something stable rather than its rotating address (Find My key prefix, SmartTag counter, Find Hub EID, otherwise a hash of company code + service codes + name); stored with time and a coarse place; deleted after 14 days. The phone's own paired (bonded) devices are an allow-list. Seen in three places 500 m apart within a day → lead 0.80; two places or three hours while moving → 0.55; only ever at home → nothing. Trackers near their owner are excluded. This extends the AirTag-style alert to any Bluetooth device, cameras and Tracki included.

## Corrections to the draft and today's decisions

| Draft said | Accurate version |
|---|---|
| "footprint of 2k+ devices" | 1,198 address prefixes from the IEEE registry; each covers a maker's whole address block, so many more than 2,000 devices |
| "regex-based rules" | regular expressions were used offline to pick makers from the registry; the device does an exact longest-prefix match |
| Bluetooth reads "tracker type, owner state and name" | type and owner state; the name is used only for the Tracki lead |
| Thermal "works best at 30–60 cm, proven in different circumstances" | tested once, at 20–30 cm; only the rule R fired; other distances and look-alikes untested |
| "Fusion not occurring yet" | the candidate ranking and the locator already fuse the two radios; cross-sensor scoring and thermal linking are not built |

Decisions 2026-11-08: vendor weights raised (brand 0.70, chip 0.50, tracker maker 0.60, cellular module 0.45, glasses 0.50); the board is not yet re-flashed with them (it is on the phone).
