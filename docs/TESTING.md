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

**Devices we have:** Meta Ray-Ban glasses, Tracki, two spy cameras, the
iLab's CCTV cameras, an Android phone, AirTag, Samsung SmartTag, Tile.

## Overview

| # | Scenario | Main sense tested | Expected today |
|---|---|---|---|
| 1 | Meta glasses recording a woman in the street | Bluetooth | lead only |
| 2 | Tracki hidden in a car | cellular (experiment) | known gap |
| 3 | Spy camera hidden in a room | Wi-Fi, locator, thermal | should pass |
| 4 | CCTV cameras in the iLab | Wi-Fi, thermal | partial |
| 5 | Android phone recording a person | cellular (experiment) | known limit |
| 6 | AirTag slipped into a bag | Bluetooth, "following you" log | should pass |
| 7 | Person following the tester over time | Bluetooth, "following you" log, cellular | partial |
| 8 | Spy camera in the room next door | Wi-Fi, locator | should pass |
| 9 | Several devices at once | all | should pass |
| 10 | First-time user sweeps a rental room | whole product | should pass |

Scenarios 2, 4, 5 and 7 mostly measure things the system cannot fully do yet.
A partial fail there is the expected result and is worth recording.

## For every run, write down

- date, place, who tested, firmware commit and app version;
- where each device was and what state it was in (on, off, recording, idle);
- what the device and the app showed, with the time to the first flag;
- pass, partial or fail against "What's expected", and anything surprising.

Record with `tools/survey.py` and `thermal/thermal_host.py --log` where
possible, so the run can be replayed later. Recordings with other people's
addresses stay local (see the rules in [CLAUDE.md](../CLAUDE.md)).

## Scenarios

### 1. Meta glasses recording a woman in the street

**Test case description:** One person wears Meta Ray-Bans and films another
person who carries Phygital. Run it with the glasses recording and idle, at
about 1, 3 and 6 m, on a street with other people's phones around.

**Devices used:** Meta Ray-Ban glasses, Phygital, paired Android phone.

**What's expected:** The glasses show up as a "smart glasses" lead (weight
0.50) from their Bluetooth maker code. It is a lead, not an alert. Today we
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

**Test case description:** Hide each of our two spy cameras in a room
(shelf, charger, clock), streaming over Wi-Fi. The tester enters from the
door and sweeps without knowing where they are.

**Devices used:** Both spy cameras, Phygital, paired Android phone.

**What's expected:** Each camera is listed as a suspect within 60 seconds
(the bench camera scores 0.95). The locator goes "warmer" as the tester
approaches and never shows LOST for more than 5 seconds. Under about 30 cm
the thermal view shows a steady warm spot.

### 4. CCTV cameras in the iLab

**Test case description:** Walk through the iLab with Phygital and pass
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
data.

**Devices used:** Android phone (T-Mobile if possible), Phygital, the
cellular experiment board.

**What's expected:** The main device should not flag the phone, because
phones are skipped on purpose. A phone that only records locally is
invisible to us. A T-Mobile phone that is streaming may show as steady
cellular upload in the experiment; other carriers will not. This scenario
documents a limit.

### 6. AirTag slipped into a bag

**Test case description:** Put an AirTag that belongs to someone else in the
tester's bag. Its owner leaves, and the tester walks through at least three
places over a day. Repeat with a SmartTag and a Tile.

**Devices used:** AirTag, Samsung SmartTag, Tile, Phygital, paired Android
phone.

**What's expected:** The tag shows as "away from its owner" (0.85 for AirTag
and SmartTag). The locator leads the tester to the bag. The app's "following
you" log reaches 0.80 within the day. The tester's own paired devices are
never flagged.

### 7. Person following the tester over time

**Test case description:** A "follower" trails the tester through at least
three places over a day (street, café, iLab), staying 3 to 10 m away. Run it
three ways: the follower wears the Meta glasses, carries the Android phone,
or carries both. A second person who is only present in one place acts as
the control.

**Devices used:** Meta Ray-Ban glasses, Android phone (T-Mobile if
possible), Phygital, paired Android phone, the cellular experiment board.

**What's expected:** The glasses should come up as the same device seen in
every place, and the app's "following you" log should raise them as a
recurring lead. The control person, seen in one place only, is not raised.
The follower's phone on its own is missed by Wi-Fi and Bluetooth, because
phones change their address and are skipped on purpose. The cellular
experiment may show a signal that stays level as the tester moves, which is
the only sign of the phone. This scenario tells us if "the same signal keeps
turning up" works for a person and not only for a tag.

Check first: the "following you" log is specified for trackers and is still
a planned app feature ([FUSION.md](FUSION.md)), so the glasses may not be
tracked across places yet.

### 8. Spy camera in the room next door

**Test case description:** Put one spy camera, streaming, in the room on the
other side of a wall. The tester sweeps their own room, which is clean. Then
move the camera into the tester's room and repeat.

**Devices used:** One spy camera, Phygital, paired Android phone.

**What's expected:** With the camera next door, it is listed as a suspect,
but the locator stays at FAR or NEAR and never reaches CLOSE anywhere in the
tester's room. The signal gets strongest at the shared wall. The tester
should conclude "there is a camera nearby, but not in this room". With the
camera inside the room, the locator reaches VERY CLOSE and the thermal view
shows the spot. The two runs must look clearly different to the tester.

### 9. Several devices at once

**Test case description:** Stage one room with everything on our list at the
same time: both spy cameras hidden and streaming, an AirTag away from its
owner in a bag, a person wearing the Meta glasses, and a person using the
Android phone. The tester has to find them one by one.

**Devices used:** Both spy cameras, AirTag, Meta Ray-Ban glasses, Android
phone, Phygital, paired Android phone.

**What's expected:** Each device appears as its own entry, strongest lead
first: the cameras, then the AirTag (0.85), then the glasses (0.50). The
phone is not flagged. The tester can step the locator from one target to the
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

**What's expected:** At least 5 of 6 people find both devices within 10
minutes. They understand that a flag is a lead, not proof. Nobody blames
themselves for a miss.
