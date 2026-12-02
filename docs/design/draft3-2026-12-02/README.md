# Phygital · Draft 3 design exports

Exported from Figma file "Phygital", page "UI Development2", section "Draft3" (PNG @2x, 824 px wide phone frames). Exported 2026-12-02.

## How the names map

File names follow the repo convention in raulromero-dev/phygital `docs/design/updated-2026-11-23/`: `NN-tab-state.jpg`.

- `01` landing and pairing
- `02` Sweep tab, `02.5` Locate, `02.6` Manual check (IR / thermal)
- `03` Log tab, `03b` a single log entry (three options to choose from)
- `04` Help tab
- `05` Profile tab and settings
- `06` Hide (discreet mode; called Brick Mode in Figma)
- `components/` reusable pieces

The numbers match the app's tabs: Sweep, Log, Help, Profile, then Hide. Suggested repo location: `docs/design/draft3-2026-12-02/`.

## Files

| File | Figma frame (before rename) | Flow | What it shows |
|---|---|---|---|
| `01-landing-login.jpg` | Sign In | 01 Landing | Welcome / log-in screen (the app has no account yet; design reference only) |
| `01b-pair-no-device.jpg` | WIP Pair | 01 Pairing | Sweep tab before pairing: "No device · Pair a device to start scanning" |
| `01b-pair-searching.jpg` | WIP Pair | 01 Pairing | Looking for your device: turn it on, hold button, hold near phone |
| `01b-pair-code.jpg` | WIP Code | 01 Pairing | Enter the 6-digit code shown on the device screen |
| `02-sweep-pair.jpg` | Paired Landing | 02 Sweep | Paired and ready (Wi-Fi + BLE on): tap to start a sweep |
| `02-sweep-scanning.jpg` | Sweeping | 02 Sweep | Sweep in progress |
| `02-sweep-high-risk.jpg` | Completed Sweep | 02 Sweep | Sweep finished with a high-risk result and ranked device list |
| `02-sweep-swipe-dismiss.jpg` | Swipe to Dismiss | 02 Sweep | Swiping a device row to dismiss it |
| `02-sweep-dismissed.jpg` | Dismissed | 02 Sweep | State after a device is dismissed |
| `02-sweep-marked.jpg` | Marked | 02 Sweep | Sweep result after a device is marked as a threat |
| `02.5-locate.jpg` | Locate Signal | 02.5 Locate | Hot/cold locator for one target device |
| `02.5-locate-found-not-found.jpg` | Found/Not Found | 02.5 Locate | Did you find it? Found / can’t find it |
| `02.5-locate-mark-threat.jpg` | Mark as Threat | 02.5 Locate | Confirm marking the device as a threat |
| `02.5-locate-manual-check-start.jpg` | Initiate Manual Check | 02.5 Locate | Prompt to start a manual check (signal lost or not found) |
| `02.6-manual-check-step-1.jpg` | WIP Manual Check | 02.6 Manual check | Manual check, step 1 (targeting the suspect device) |
| `02.6-manual-check-step-2.jpg` | WIP Manual Check 4 | 02.6 Manual check | Manual check, step 2 |
| `02.6-manual-check-step-3.jpg` | WIP Manual Check 5 | 02.6 Manual check | Manual check, step 3 |
| `02.6-manual-check-ir.jpg` | WIP Manual Check IR | 02.6 Manual check | IR lens-glint check (phone flash, keep room dark) |
| `02.6-manual-check-ir-glint.jpg` | IR Glint | 02.6 Manual check | IR glint camera view |
| `02.6-manual-check-thermal.jpg` | WIP Manual Check Thermal | 02.6 Manual check | Thermal check with sweep guidance |
| `02.6-manual-check-thermal-view.jpg` | Thermal | 02.6 Manual check | Thermal camera view |
| `03-log-7d.jpg` | A4 · Original chart + device icons | 03 Log | Log tab, 7-day view: dot chart with device icons, entry list, export |
| `03b-log-entry-signal-bars.jpg` | E1 · Signal bars per sweep | 03b Log entry | Entry detail, option 1: likely device from network name, signal per sweep as 3 tiles, detected time, notes |
| `03b-log-entry-signal-table.jpg` | E2 · Signal table per sweep | 03b Log entry | Entry detail, option 2: same, signal shown as one row across sweeps |
| `03b-log-entry-minimal.jpg` | E3 · Minimal (no details card) | 03b Log entry | Entry detail, option 3: least information, one-row trend |
| `04-help.jpg` | Help (reporting iteration) | 04 Help | CURRENT Help: Call 911 + Text 911, 3 support lines (DV Hotline, SafeLink, VictimConnect), safety-plan and protective-orders links |
| `04-help-previous.jpg` | Help | 04 Help | Older Help screen (4 support lines, call only). Superseded by 04-help |
| `05-profile.jpg` | WIP Profile | 05 Profile | Profile tab |
| `05-profile-settings.jpg` | Settings | 05 Profile | Settings list |
| `05-profile-account.jpg` | Account Details | 05 Profile | Account details |
| `05-profile-account-alt.jpg` | Account Details (iteration) | 05 Profile | Account details, alternative |
| `05-profile-device.jpg` | Device Details | 05 Profile | Companion device details |
| `05-profile-device-unpair.jpg` | WIP Unpair | 05 Profile | Unpair the device |
| `05-profile-sweep-settings.jpg` | Sweep Settings | 05 Profile | Sweep settings |
| `05-profile-display-settings.jpg` | Display Settings | 05 Profile | Display settings |
| `05-profile-notification-settings.jpg` | Notif Settings | 05 Profile | Notification settings |
| `05-profile-data-privacy.jpg` | Data and Privacy Settings | 05 Profile | Data & privacy |
| `05-profile-data-privacy-alt.jpg` | Data & Privacy (iteration) | 05 Profile | Data & privacy, alternative (export report: PDF evidence report or CSV) |
| `05-profile-export-sheet.jpg` | Sheet | 05 Profile | Export report bottom sheet |
| `06-hide-hold-to-activate.jpg` | IA · Brick Mode · hold to activate | 06 Hide | Hide / discreet mode: hold to activate (repo: "Hide", "Discreet mode") |
| `06-hide-active-decoy.jpg` | IA · Brick Mode · active (decoy) | 06 Hide | Hide active: app shown as a decoy |
| `components/privacy-card.jpg` | Privacy | components | Privacy card component |

## Notes for a coding model

- `04-help` is the current Help screen; ignore `04-help-previous` unless comparing.
- `03b-log-entry-*` are three alternatives for the same screen; pick one. They show no image interpretation: the likely device comes from the network name, plus signal strength across sweeps, detected time and the user's notes.
- Phone numbers on 04-help were checked against official sites on 2026-12-01.
- Data on screen (devices, times, signal values, network name) is placeholder.
