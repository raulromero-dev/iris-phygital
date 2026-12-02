# Draft 3 in the apps: what is built, how, and what is not

Raul asked on 2026-12-01 to apply Draft 3 to both apps, with these constraints:
- the iPhone app is the source of truth for anything Draft 3 doesn't show;
- Debug and Hide stay as they are;
- the screens and their behaviour should match the frames.

This file maps each frame to the code and records the decisions made where a frame needs
something the product doesn't have yet. Android and iOS follow the same spec. Each Swift file is
named after the Kotlin file it ports.

## Decisions (made without the team, easy to change)

| Topic | Decision | Why |
|---|---|---|
| `01-landing-login`, `05-profile-account*`, sign-out button, "Anna R." card | Not built | The app has no accounts (README: "design reference only"). |
| `01b-pair-code` (in-app keypad) | Not built. The board shows the code and the phone's own Bluetooth dialog asks for it, as today | iOS never lets an app type a Bluetooth passkey; Android only lets system apps. The link must not change. |
| `06-hide-*`, Display settings (disguise picker) | Not built | Hide stays as it is (Raul). The Display row isn't shown. |
| Battery "72 %" and "≈ 9 h of sweeping left" | Shown only when the board reports a battery | The board doesn't measure its battery yet (`decoyPercent()` is the decoy's fake number). |
| "Encrypted" wording (`01`, Settings footer, Data & Privacy) | Says "stored only on this phone" | The log is not encrypted; the app must not claim it. |
| Log entry detail: 3 options | **E1, signal bars per sweep** (`03b-log-entry-signal-bars`) | The clearest sweep-by-sweep view; README asks to pick one. |
| What a "sweep" is | Tap Start: the companion listens for **90 s** (`SWEEP_S`), the flower shows the share done, then the result. "Always on" (Sweep settings) keeps a rolling sweep, which is how the app behaved before | 90 s: Block A heard idle cameras only in their first minute; trackers report every few seconds. UNCALIBRATED. |
| Risk in the flower | Same rule as before: highest risk among the leads found in this sweep (weight ≥ 70 high, ≥ 50 medium) | Unchanged scoring. |
| "Strongest signal is to your right" | Shown only when the room-map walk measured a bearing for the top lead; otherwise a hint ("Hold your phone at chest height", "From your current position") | The board has no direction; only the walk's turns give one. |
| Distance words on Locate | > −55 dBm "Right here", −55…−65 "About 1 m away", −65…−75 "A few metres away", below "Far"; no LOC for 30 s "Signal lost" | −55 is the board's existing "close" line; the rest extends `signalWord()`. UNCALIBRATED. |
| Swipe to dismiss | The row leaves this sweep's list and the Log gets a "dismissed" entry (Undo from the toast's View) | As the frame says: "Dismissed signal · saved to your Log". |
| Found it | Opens "Mark it as a threat?" → Mark as threat (Log entry "threat", toast "Located threat · saved to your Log") or Dismiss signal | `02.5-locate-mark-threat`. Replaces the old "Found it" log entry. |
| Can't find it | Opens "Try a manual check." → Start check: 11 steps in Locate; the flag button opens "If you find something" | `02.5-locate-manual-check-start`, `02.6-manual-check-step-*`. |
| IR glint (`02.6-manual-check-ir*`) | **Removed** (Raul, 2026-12-01): built the same day, then taken out of both apps. The manual check's lens-glint step uses the phone's flashlight by hand | Raul's call. |
| Thermal view | The companion's frame full screen (immersive: fills the height, the sides cropped) in the board's green ramp, dark green at the cold end; it glides sideways to keep a detected spot on screen; the detectors always see the whole frame; R/A/S only in debug; Save spot stores a snapshot in the Log | `02.6-manual-check-thermal*`; Raul, 2026-12-01. |
| Help: Make a safety plan / Protective orders | Open thehotline.org's safety-planning page and mass.gov's 209A protective-order page in the browser | The frame names the links but not the targets. |
| Text 911 | Opens the SMS app with 911 filled in (the user sends it) | Works where text-to-911 exists; the frame's own copy says "if you can't talk safely". |
| Profile tab | `05-profile-settings` (Settings list: device row, Sweep, Notifications, Data & Privacy) + the app's existing rows that have no frame (Room, Discreet mode card, Debug) below | Settings is the newer frame and links every sub-screen. |
| Design's "Discreet mode" switch (Settings, Display) | Shown as **Quiet mode**: the companion makes no sound (`SOUND,0`), notifications vibrate only | Our "Discreet mode" is Hide's decoy, which stays as it is. |
| Trusted contact | The existing emergency contact (Discreet mode's help text) | Same idea; no new contact store. |
| Sweep settings: Wi-Fi + BLE scan | Shown, always on (the board can't stop scanning from the phone yet) | Honest state. |
| Notifications: Weekly summary, lock-screen preview | Preview shown (it is what a notification looks like in discreet mode); Weekly summary not built | No scheduler for a weekly job yet. |
| Data & Privacy: Auto-lock, Hide photos from gallery | Not built (photos never go to the gallery anyway) | No app lock exists. |
| Export: PDF evidence report | Built (Android `PdfDocument`, iOS `UIGraphicsPDFRenderer`): summary, timeline, notes, photos | `05-profile-export-sheet`. |
| Follow check card | Kept on Sweep below the tools | Not in Draft 3, but the walk test depends on it. |
| Tab bar | Sweep, Log, Help, Profile, then Debug (debug only) and Hide, as today | Debug and Hide stay. |
| Letter spacing | −3 % on all text, caps eyebrows and caps buttons included | Raul, 2026-12-01 (asked for −4 %, then −3 %: "a little cramped"; then "even in the caps"). |
| Room map screen, lead chips, Next/Auto, the big ring | Gone; Locate is one screen (map, signal bar, guide), the target is picked on Sweep | As the iPhone since look v2, and Draft 3's Locate. The clicks switch moved to Sweep settings (Sound). |

## Frame → code

| Frame | Android | iOS |
|---|---|---|
| 01b pair no device / searching | `SweepScreen` (no device) → `PairScreen` | same names |
| 02 sweep (pair, scanning, high risk, swipe, dismissed, marked) | `SweepScreen`, `SweepRun` (Sweep.kt) | `SweepScreen`, `SweepRun` (Sweep.swift) |
| 02.5 locate (+ found/not found, mark threat, manual start) | `LocateScreen` (Locate.kt) | `LocateScreen` (MapScreen.swift) |
| 02.6 manual check steps | `ManualCheckCard` (Locate.kt) | same |
| 02.6 thermal | `HeatScreen` | `HeatScreen` |
| 03 log, 03b entry (E1) | `LogScreen`, `EntryScreen` | same |
| 04 help | `HelpScreen` | same |
| 05 profile settings, device, unpair, sweep, notifications, data & privacy, export | `ProfileScreen`, `DeviceSettings`, `SweepSettings`, `NotifySettings`, `PrivacySettings`, `ExportSheet` (Settings.kt) | Settings.swift |
