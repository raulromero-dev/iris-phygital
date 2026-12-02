# Follow check: walk test

How to test "is a tracker following me?" with a real tracker on a real walk
(written 2026-11-30 for the team to run without Aaron). The rule and its
numbers are in [FUSION.md §5b](FUSION.md) ("Decisions"); this is
[TESTING.md](TESTING.md) scenario 6 made concrete. Until now the follow check
has only run against the fake board.

## What it does, in one paragraph

The board hears every tracker that is **away from its owner** (AirTag, Find My
item, SmartTag, Google tag) or has no owner state (Tile, Chipolo) and is
stronger than −85 dBm, and sends it to the app every 5 s (`SEEN`), with the
nearby Wi-Fi access points (`PLACE`). The app works out your **stops** (you
stayed in one place for a while: by GPS, or by the access points indoors) and
adds up, per tracker, **time with you** and **how many of your stops** it was
at. A tag away from its owner that passes both numbers gives a **warning**
("FOLLOWING?", vibration, notification). A Tile-like tag only gets a quiet
**NOTE**. Tags near their owner never count.

| Preset | A stop is | Warning (tag away from owner) | Note (Tile etc.) | Window |
|---|---|---|---|---|
| **Demo** | 20 s within 15 m | 2 min with you + 3 stops | 2 min + 3 stops | 10 min |
| **Normal** | 3 min within 100 m | 30 min + 3 stops | 60 min + 4 stops | 3 h |

## You need

- **A phone with Iris** (iPhone or Android, latest `main` build) and the
  **companion board** paired to it. The board runs on its LiPo or a small
  power bank, in a pocket or bag.
- **The tracker that "follows":** an AirTag (or SmartTag) whose **owner's
  phone stays behind**, at least another room or building away, so the tag
  reports "away". Check it on Sweep before you start: it must show as
  **"AirTag away"** (or "SmartTag away"), not "near". If it still says near,
  wait; it can take a while after the owner's phone leaves.
- **A control tracker** (a second tag, or a Tile) that **stays behind** in
  the first room. It must not be flagged.
- Someone to carry the "following" tag 3–10 m behind you, or just put it in
  your own bag (a tag slipped into a bag is the real-life case).

## Before you start

1. Discreet mode **off** (otherwise the warning shows as a weather alert and
   the app opens on the decoy).
2. On Sweep, check the board is connected and both tags show up.
3. Note the "following" tag's name and signal on Sweep.
4. Phone **screen stays on, app open** for the whole check. It does not run
   in the background yet. **Set the screen timeout to 10 min or more** first
   (Settings → Display); on 2026-11-30 the bench test stopped when the phone
   locked itself after ~2 min.
5. When the app asks: location **"While using the app"** (stops need GPS
   outdoors), notifications **Allow**.

## Test 1: Demo walk (about 10 min)

1. Tag in the bag (or carried behind you). Control tag stays in room A.
2. Sweep → **Follow check → Demo**.
3. Walk to **three separate places**, ≥ 15 m apart (better: different floors,
   or outside with ≥ 30 m between). Indoors the app tells places apart by the
   Wi-Fi access points around, so pick spots with different Wi-Fi (different
   floor or wing). **Stay ~30 s at each.** The card shows "stopped" once a
   stop counts.
4. Take a **screenshot of the Following screen at each stop**.

**Expected:** within about 3–5 min the tag shows **FOLLOWING?** with ≥ 2 min
and 3 stops, the phone vibrates and a notification says "An unknown tracker
may be following you". The control tag is at 1 stop, no warning. Tap the tag
→ **Find it** opens Locate on it.

## Test 2: Normal, real life (40+ min)

Same setup, **Start** instead of Demo, then a real trip: e.g. room → café →
library → back, staying ≥ 3 min at each place, ≥ 30 min in total.
**Expected:** a warning after ≥ 30 min and 3 stops; nothing for the control.

## Write down

For each test, in a shared note (or a new row in TESTING.md scenario 6):

- date, who, phone (iPhone / Android, model), app build, board
- the tags used and their state before starting ("away" / "near")
- each stop: where, how long, whether the card said "stopped"
- when the warning came (or didn't), the time and stops it showed
- the control tag's time and stops at the end
- screenshots; anything odd (stops not counting, tag disappearing)

## The record (Start, since 2026-12-01)

**Start** no longer just runs a check. It builds a record on the phone, which
**Demo** does not.

- **What it keeps:** stops, visits and each tracker's time with you, for 14 days.
- **Restarts:** if the app is closed while recording, it picks up again on the
  next open. Going back to a place reuses its stop number, even on a later day.
- **Screen off:** it keeps running with the screen off, with an ongoing
  notification. Swiping Iris away from recents still stops it.
- **History:** **Record and history** on the Following screen lists trackers
  over all days, your stops and cellular uploads. It also has **Export CSV**
  and **Clear**.
- **Days seen:** a tracker's detail now says on how many days it was around.
  This is only shown, not part of the rule. The rule and its numbers are
  unchanged.

## Optional: the cellular receiver in parallel

With the second board (cellular_test) on the phone's USB-C port, press
**Listen** on the Following screen. Put the phone in airplane mode with
Bluetooth and location on. Expect about 4 minutes of "Learning this place"
first.

A heavy upload shows only after about 2.5 minutes of steady sending. One
example is a phone on a video call next to you. If it was heard at two or more
of your stops, it is logged as something with you that keeps sending. Only
T-Mobile 5G and the 1900 MHz band are reachable. Details are in
`experiments/cellular_test/README.md`. Write down when you started and
stopped any test upload.

## If something doesn't work

- **Tag never appears in the list:** it isn't "away", or it's weaker than
  −85 dBm. Check Sweep; move the bag closer to the board.
- **Stops stay at 0 or 1:** indoors with poor GPS and the same Wi-Fi
  everywhere, places look alike. Go further apart, change floors, or go
  outside. The card says "location off, using Wi-Fi places" if location was
  refused.
- **Time doesn't grow:** gaps over 60 s between sightings aren't counted.
  The board must stay connected and the screen on.
- **Two entries for one tag:** SmartTags and Google tags change address
  about every 15 min; linking them isn't built yet. AirTags away from their
  owner keep one address for the day.

## Known limits (not bugs)

Runs only with the app open; nothing is kept if the app restarts; it finds
what is carried or planted (a tag), not a person (phones change addresses);
Wi-Fi trackers and cameras are not in the follow check yet.
