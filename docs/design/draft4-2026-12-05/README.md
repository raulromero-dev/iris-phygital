# Phygital · Draft 4 phone UI (exported 2026-12-05)

Aaron's "Updated Phone UI" canvas, cut into 33 phone frames (`f00`–`f32`, 412×917) plus contact
sheets, converted to JPG (quality 85; `full.jpg`, the whole canvas, cut to 3200 px wide) to take the
folder from 37 MB to 4 MB. Most of Draft 4 is Draft 3 again (`../draft3-2026-12-02/`, built 2026-12-01); this file lists
only what changed, and what the apps do about it.

## Frames

| Frame | Shows |
|---|---|
| f00 | Sign in |
| f01 | Sweep, no device: "Pair a device" |
| f02 | Pair · Searching (found board row + PAIR, three steps) |
| f03 | Pair · Enter code (in-app keypad) |
| f04 | Locate · Found it → "Mark it as a threat?" sheet |
| f05 | Sweep · High risk + "Located threat · saved to your Log" toast |
| f06 / f07 | Sweep · Start / 48 % scanning |
| f08 | Sweep · High risk, 3 found (list scrolls) |
| f09 / f10 | Locate · Sweep guide step 2 / step 4 "Have you found it?" |
| f11 | "Try a manual check." sheet |
| f12 / f13 / f15 | Manual check step 2 / "If you find something" + Take photo / Done + View log |
| f14 / f16 | Thermal · live, full screen black, with and without the Sweep guidance card |
| f17 / f18 | Sweep · swipe to dismiss / "Dismissed signal" toast |
| f19 / f20 / f21 / f22 | Log · 7 days / 24 h / 30 days / All |
| f23 | Get Help |
| f24 | Settings |
| f25 / f26 / f27 / f28 / f29 / f30 | Your Account / Device / Sweep / Display / Notifications / Data & Privacy |
| f31 | Sweep · "Keep holding…" (hold Sweep 2 s, or double-tap, to hide) |
| f32 | Notes decoy |

## What is new against the apps (Draft 3 as built)

Looks only:
- **Thermal card**: one wide row under the found list on Sweep and Locate (round icon, "Thermal / See
  warm electronics", DEVICE chip, arrow) instead of the square tile.
- **Fourth tab named Settings** (most frames; a few still say Profile).
- **Sweep settings**: no "While you sweep" (Haptics, Sound) section; IR glint row shown off.
- **Device** wording "IRIS device" ("Type the 6-digit code shown on your IRIS device's screen").
  "LARp device 01" is placeholder: the apps show the board's own name.
- **Data & Privacy**: export choices as toggles on the page, Protection (Auto-lock, Hide photos from
  gallery), DOWNLOAD MY DATA.
- **Notifications**: Weekly summary row; lock-screen preview reads "Notes · You have 1 new reminder".

Behaviour (asked, see decisions):
- **Log per window**: 24 h shows a time-of-day strip ("Near you today", 10 PM / 10 AM / Now), 30 days
  a tick strip per device plus "Usually weekdays, 8–9 AM and 5–7 PM", All a "Days seen per week" bar
  chart, "Seen in 4 places" and "Followed for almost 6 weeks". The follow record keeps 14 days today.
- **Help**: Call 911 only (Text 911 gone), four lines (adds RAINN 1-800-656-4673), no safety-plan or
  protective-order links, footnote "Calls show up in your phone's call history…".
- **Hide**: hold the Sweep tab 2 s or double-tap it; a ring fills ("Keep holding…"), then Iris looks
  like a Notes app (f31, f32). Display (f28) picks Weather instead; Notes, Calculator, Clock are offered.
- **Thermal live** full screen (Draft 3 had it; it went back to a normal page on 2026-12-01/04).
- **Accounts** (Sign in, Your Account, sign-out button, Anna R. card, Two-step, fingerprint, Delete
  account) and the **in-app code keypad**: not built, as in Draft 3 (no accounts; iOS and Android don't
  let an app type a Bluetooth passkey).

## Decisions

Asked and answered by Aaron, 2026-12-06:

| Topic | Decision |
|---|---|
| Hide | Hold the Sweep tab 2 s (ring fills, "Keep holding…") or double-tap it. Replaces the Hide item in the tab bar |
| Decoy | Three disguises, picked in Settings → Display: **Notes** (new), **Calculator** (new), **Weather** (as before). Clock not built |
| Help | Add RAINN and the call-history footnote; keep Text 911 and the safety-plan / protective-order links |
| Log | Build the per-window views; the follow record keeps 60 days instead of 14 |
| SOS in discreet mode | The phone's countdown looks like the disguise's own alert. A buzz on the board is a follow-up (no firmware tonight) |

Kept from Draft 3 without asking (easy to change): no accounts (Sign in, Your Account, sign-out button,
Anna R. card not built); no in-app code keypad; IR glint stays removed (no row in Sweep settings);
Thermal stays a normal page, not full screen; Auto-lock, Hide photos from gallery and Weekly summary not
built (no app lock, photos never reach the gallery, no weekly job).
