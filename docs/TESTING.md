# Scenario test plan

Ten scenarios to replay with the real hardware, to see how reliable Phygital
is in situations a person could actually face. Each one says what to stage,
which devices to use and what the system should do.

This plan sits next to the bench tests in
[TECH_REPORT.md](TECH_REPORT.md#what-is-left-for-extensive-testing): those
measure one sense at a time (weights, ranges, thresholds); these replay whole
situations from start to finish.

**Status (2026-11-14):** drafted from the repo (current capabilities, bench
results and known gaps). The scenarios have not yet been checked against the
interview notes; revise them when that is done. No scenario has been run yet.

**Revised by Aaron (2026-11-14), for Raul to review:** bench findings from
the same day changed some expectations (see the 2026-11-14 entries in
[CHANGELOG.md](../CHANGELOG.md)). The ESP32-S3 can't decode Wi-Fi 6 data:
on the Pixel's Wi-Fi 6 hotspot the TK camera's video and an iPhone's data
were invisible, while the Wi-Fi 4 Blink's video came through in full. So
whether a camera is caught by its traffic depends on the network it is on,
and scenarios 3, 8 and 9 move from "should pass" to "partial". Added: which
network and antenna to record, camera states, a phone look-alike check,
repeats, and consent notes.

**Rechecked by Aaron (2026-12-04)** against the code on `main`: the board
crashes with the app linked (below), the follow check is built in both apps
(scenarios 6 and 7), and the glasses weight is 0.55. Any phone with Iris works as
the paired phone (iPhone or Android).

**Known problem (2026-12-04): the board restarts with the app linked.** While a
phone is linked and the board's tracker scan is on, the Bluetooth controller
crashes (`BLE assert rwble.c 513` on the serial log, then a reboot) within about
1 to 5 minutes. With the scan off it ran 23 minutes clean. Until this is fixed:
- runs that need the app will see restarts: write down each one (time, what was
  on screen), since a restart clears the board's lists and the locator;
- where the scenario allows it, run the board on its own and link the app only
  to read the result at the end;
- the follow check (6, 7) needs the app linked the whole time, so expect gaps in
  its record at each restart.
Details and test results: [CHANGELOG.md](../CHANGELOG.md), 2026-12-04, board/link-repair.

**Devices we have:** Meta Ray-Ban glasses, Tracki, one spy camera (the TK
camera, iWFCam app; corrected 2026-11-30, there is no second one), a Blink Mini 2K+ (mainstream plug-in camera), the
iLab's CCTV cameras, an Android phone (Pixel, also our test hotspot), an
iPhone 16 Pro (phone look-alike), AirTag, Samsung SmartTag, Tile.

## Overview

| # | Scenario | Main sense tested | Expected today |
|---|---|---|---|
| 1 | Meta glasses recording a woman in the street | Bluetooth | lead only |
| 2 | Tracki hidden in a car | cellular (experiment) | known gap |
| 3 | Spy camera hidden in a room | Wi-Fi, locator, thermal | partial (depends on the network) |
| 4 | CCTV cameras in the iLab | Wi-Fi, thermal | partial |
| 5 | Android phone recording a person | cellular (experiment) | known limit |
| 6 | AirTag slipped into a bag | Bluetooth, "following you" log | should pass |
| 7 | Person following the tester over time | Bluetooth, "following you" log, cellular | partial |
| 8 | Spy camera in the room next door | Wi-Fi, locator | partial (thresholds uncalibrated) |
| 9 | Several devices at once | all | partial |
| 10 | First-time user sweeps a rental room | whole product | should pass |

Scenarios 2, 4, 5 and 7 mostly measure things the system cannot fully do yet.
A partial fail there is the expected result and is worth recording. In 3, 8
and 9 a camera on a Wi-Fi 6 network is caught by its maker or placeholder
address, not by its video traffic; that is the main thing to learn there.

## For every run, write down

- date, place, who tested, firmware commit and app version;
- **the network each Wi-Fi device is on:** router or hotspot model, Wi-Fi
  generation (4/5/6/7), band (2.4 or 5 GHz) and channel. It decides whether
  the board can see a camera's video at all;
- **which antenna is on the board** (bench: 8 dBi dual-band rubber duck;
  product: the small XIAO antenna). Signal-strength results don't transfer
  between them;
- where each device was and what state it was in (on, off, idle, uploading
  on motion, live view, recording);
- **our own devices' Wi-Fi and Bluetooth addresses**, noted before the run,
  so recordings can be labelled afterwards;
- what the device and the app showed, with the time to the first flag;
- pass, partial or fail against "What's expected", and anything surprising.

Record a **raw serial log** of every line the board sends, timestamped, so a
run can be replayed through new rules later: `thermal/thermal_host.py
--board-log … --frames … --log …` does this (every non-frame line with its
time, plus the frames and the heat verdicts), with or without the thermal
camera. Commands, file names and the run sheet are in
[RECORDINGS.md](RECORDINGS.md).
Recordings with other people's addresses stay local (see the rules in
[CLAUDE.md](../CLAUDE.md)).

## Repeats and calibration

One run per scenario is an anecdote. Run each condition **3 to 5 times** and
count hits, misses, false alarms and time to first flag. Recorded this way,
the runs also become the labelled set for fitting the uncalibrated
thresholds (`config.h`, and the constants marked "calibrate" in
`Phygital.ino`; Task 3), so keep the raw logs
of every run, including the failed ones.

## Scenarios

### 1. Meta glasses recording a woman in the street

**Test case description:** One person wears Meta Ray-Bans and films another
person who carries Phygital. Run it with the glasses recording and idle, at
about 1, 3 and 6 m, on a street with other people's phones around.

**Devices used:** Meta Ray-Ban glasses, Phygital, paired phone (iPhone or Android).

Use team members as the filmed person (and the wearer), not strangers.

**What's expected:** The glasses show up as a "smart glasses" lead (weight
0.55 for Meta) from their Bluetooth maker code. It is a lead, not an alert. Today we
cannot tell recording from idle, and a Meta Quest headset would look the
same. Passers-by's phones must not be flagged.

### 2. Tracki hidden in a car

**Test case description:** Hide a Tracki in a car (under a seat, in the
trunk, in the wheel arch). Sweep the car while parked, then again while
driving, because trackers report when they move.

**Devices used:** Tracki, a car, Phygital, the cellular experiment board
([`experiments/cellular_test`](../experiments/cellular_test/)).

**What's expected:** The main device will probably show nothing, because we
have not confirmed that a Tracki sends any Wi-Fi or Bluetooth. If it
advertises a name containing "tracki", it appears as a lead. The cellular
experiment should see bursts near 1877.5 MHz (T-Mobile) that stay at the
same level while the car moves. This scenario measures a known gap.

### 3. Spy camera hidden in a room

**Test case description:** Hide each camera in a room (shelf, charger,
clock). The tester enters from the door and sweeps without knowing where it
is. Run each camera in three states, because most real hidden cameras sit
idle or upload only on motion: **idle** (armed, nothing moving), **motion**
(someone walks in front of it), **live view** open. Run it on two networks if
possible: a Wi-Fi 4 router and a modern Wi-Fi 6 one (e.g. the Pixel hotspot).

**Devices used:** The TK spy camera, Blink Mini 2K+, Phygital, paired Android
phone.

**What's expected:** Each camera is listed as a suspect within 60 seconds,
but for different reasons. The TK camera scores 0.95 from its placeholder
address in every state; its video is invisible on a Wi-Fi 6 network. The
Blink scores 0.70 from its maker in every state, and also shows STREAMING
NEARBY during motion uploads and live view (its video is Wi-Fi 4); idle it
sends only ~20 B/s. Both cameras are on our maker list, so this scenario
can't show how an unlisted no-name camera does (we don't have one). The locator goes "warmer" as the tester
approaches and never shows LOST for more than 5 seconds; an idle camera
transmits rarely, so expect it to show LOST more often. Under about 30 cm the
thermal view shows a steady warm spot.

### 4. CCTV cameras in the iLab

**Test case description:** Ask the iLab first, since the recordings will
hold its cameras' addresses. Walk through the iLab with Phygital and pass
under each fixed CCTV camera. Write down each camera's model and how it
connects (cable, 2.4 GHz or 5 GHz Wi-Fi) first.

**Devices used:** The iLab's CCTV cameras, Phygital.

**What's expected:** A camera on 2.4 GHz Wi-Fi from a known camera brand is
flagged at 0.70. A cabled or 5 GHz camera is invisible to the Wi-Fi sniffer,
so only the thermal view can catch it, and only up close. This scenario
tells us how much of real CCTV we miss.

### 5. Android phone recording a person

**Test case description:** One person films another with an Android phone.
Run it two ways: recording to the phone only, and live-streaming over mobile
data. Then a third, **false-alarm check:** a phone (the iPhone 16 Pro and the
Android) on the same 2.4 GHz Wi-Fi as a camera, scrolling a feed and on a
video call, 2 minutes each, 1 m from Phygital.

**Devices used:** Android phone (T-Mobile if possible), Phygital, the
cellular experiment board.

**What's expected:** The main device should not flag the phone, because
phones are skipped on purpose. A phone that only records locally is
invisible to us. A T-Mobile phone that is streaming may show as steady
cellular upload in the experiment; other carriers will not. This scenario
documents a limit. In the Wi-Fi run, the phone must not be flagged. On the
bench a busy iPhone on Wi-Fi 6 looked like the streaming TK camera by its
empty frames (~25/s); only the count of receipts addressed to it was lower
(~25/s vs ~200/s). This run tells us whether a traffic rule can tell phones
from cameras.

### 6. AirTag slipped into a bag

Step-by-step for the follow check (both apps since 2026-11-30): [FOLLOW_TEST.md](FOLLOW_TEST.md).

**Test case description:** Put an AirTag that belongs to someone else in the
tester's bag. Its owner leaves, and the tester walks through at least three
places over a day. Repeat with a SmartTag and a Tile.

**Devices used:** AirTag, Samsung SmartTag, Tile, Phygital, paired Android
phone.

**What's expected:** The tag shows as "away from its owner" (0.85 for AirTag
and SmartTag). How soon a tag switches to that state is up to Apple and
Samsung, so record the time it took instead of assuming it. The locator leads the tester to the bag. The app's follow check (Normal
preset) gives a **warning** once the tag has been with the tester 30 minutes
and at 3 of their stops; a Tile, which has no owner state, gets only a quiet
**note** after 60 minutes and 4 stops. The Log's "Often seen with you" card
names the tag ("Seen at 3 places today"; on iPhone since 2026-12-04, from the
14-day record). The tester's own paired devices are
never flagged. The tester can mark their own tags as "Mine" in the app
(2026-11-22): a Tile stays there for good, an AirTag or SmartTag only until
its address rotates (about 15 min); the planted tag must still alert, and the
board's own screen still alerts on everything (the list is phone only).

### 7. Person following the tester over time

**Test case description:** A "follower" trails the tester through at least
three places over a day (street, café, iLab), staying 3 to 10 m away. Run it
three ways: the follower wears the Meta glasses, carries the Android phone,
or carries both. A second person who is only present in one place acts as
the control.

**Devices used:** Meta Ray-Ban glasses, Android phone (T-Mobile if
possible), Phygital, paired phone (iPhone or Android), the cellular experiment board.

**What's expected:** The glasses should come up as the same device seen in
every place, and the app's "following you" log should raise them as a
recurring lead. The control person, seen in one place only, is not raised.
The follower's phone on its own is missed by Wi-Fi and Bluetooth, because
phones change their address and are skipped on purpose. The cellular
experiment may show a signal that stays level as the tester moves, which is
the only sign of the phone. This scenario tells us if "the same signal keeps
turning up" works for a person and not only for a tag.

The follow check is built in both apps (Android 2026-11-30, 14-day record
2026-12-01; iPhone record and Log summary 2026-12-04; rule in
[FUSION.md](FUSION.md) §5b, steps in [FOLLOW_TEST.md](FOLLOW_TEST.md)). The board
sends the glasses as a tracker with no owner state (`SEEN,…,tag`), so they can
get only the quiet **note** (60 minutes with the tester and 4 stops, Normal
preset), never the warning. Check first: it only keeps devices with a fixed
address, so the glasses are raised only if their Bluetooth or
Wi-Fi address stays the same between places; check that in a survey first
(`tools/survey.py`). If it rotates, they are missed like the phone.

### 8. Spy camera in the room next door

**Test case description:** Put one spy camera, streaming, in the room on the
other side of a wall. The tester sweeps their own room, which is clean. Then
move the camera into the tester's room and repeat.

**Devices used:** One spy camera, Phygital, paired phone (iPhone or Android).

Record which antenna is on the board: the locator's FAR/NEAR/CLOSE levels
were set with the 8 dBi bench antenna and are uncalibrated.

**What's expected:** With the camera next door, it is listed as a suspect,
but the locator stays at FAR or NEAR and never reaches CLOSE anywhere in the
tester's room. Partial is likely: a wall may cost only a few dB, so CLOSE at
the shared wall is a real risk, and the result feeds the threshold fit. The signal gets strongest at the shared wall. The tester
should conclude "there is a camera nearby, but not in this room". With the
camera inside the room, the locator reaches VERY CLOSE and the thermal view
shows the spot. The two runs must look clearly different to the tester.

### 9. Several devices at once

**Test case description:** Stage one room with everything on our list at the
same time: the TK spy camera and the Blink hidden and streaming, an AirTag away from its
owner in a bag, a person wearing the Meta glasses, and a person using the
Android phone. The tester has to find them one by one.

**Devices used:** TK spy camera, Blink Mini 2K+, AirTag, Meta Ray-Ban glasses, Android
phone, Phygital, paired phone (iPhone or Android).

Put the Android phone on the same Wi-Fi as the cameras, actively in use.

**What's expected:** Each device appears as its own entry, strongest lead
first: the cameras, then the AirTag (0.85), then the glasses (0.50). The
phone is not flagged. Partial is likely while the cameras' traffic is
invisible on Wi-Fi 6: they then rest on their addresses alone. The tester can step the locator from one target to the
next (hold the button 0.7 s, or tap in the app), and each one leads to the
right object without jumping to another device. No device hides another, and
the tester finds both cameras and the AirTag within 10 minutes.

### 10. First-time user sweeps a rental room

**Test case description:** Stage a room like an Airbnb with two hidden
devices (one Wi-Fi camera, one tracker). Six to eight people with no
technical background sweep it, once with the device alone and once with the
app.

**Devices used:** One spy camera, one AirTag, Phygital, paired Android
phone.

Measure, per person: time to find each device and whether they found it.
Afterwards, a short questionnaire: did they understand that a flag is a lead,
not proof, and how did they feel about any miss. Check whether the course
needs a consent form for outside participants.

**What's expected:** At least 5 of 6 people find both devices within 10
minutes. They understand that a flag is a lead, not proof. Nobody blames
themselves for a miss.
With the app (2026-11-30): each person ends Locate with **Found it** (the
Log shows "Found by you" with the time, room and signal) or **Not found**
(the "Check by hand" guide). Count how many reach Found it, and how many
open the hand check after a miss.
