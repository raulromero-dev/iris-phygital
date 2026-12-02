# Phygital for iPhone

A SwiftUI port of the Android app in [`../app/`](../app/): same screens (Draft 3 since
2026-12-01: Sweep, Log, Help, Profile/Settings, Debug; Pair, Locate, Thermal, IR glint and a
Log entry opened from them), same board protocol ([`docs/PROTOCOL.md`](../docs/PROTOCOL.md)),
same heat detector and room-map rules. Each Swift file is named after the Kotlin file it ports,
so a change to one should be made in both. Frames and decisions:
[`docs/design/draft3-2026-12-02/IMPLEMENTATION.md`](../docs/design/draft3-2026-12-02/IMPLEMENTATION.md).

| Swift | Kotlin | What |
|---|---|---|
| `State.swift` | `State.kt` | line parser, app state |
| `Link.swift` | `Link.kt` | Bluetooth (CoreBluetooth) and laptop-bridge links |
| `Thermal.swift` | `Thermal.kt` | heat detector: R rule, ADGFNet-Lite (ONNX), SPIRE (debug only) |
| `Log.swift` | `Log.kt` | detection history with notes, photos and "include in report" (`EvidenceLog`) |
| `Sweep.swift` | `Sweep.kt` | `Prefs` (Sweep and Notification settings), `SweepRun` (the 90 s sweep, Always on) |
| `SweepScreens.swift` | `SweepScreens.kt` | Sweep (the flower, found list, swipe to dismiss), Pair device |
| `Walk.swift`, `Motion.swift` | same names | room-map walk (CoreMotion instead of Android sensors) |
| `MapScreen.swift` | `Locate.kt` + `MapScreen.kt` | Locate: room map (`RoomMap`), signal bar, Sweep guide, manual check, Mark as threat |
| `Tools.swift` | `Tools.kt` | Thermal view, IR glint screen and `GlintDetector` |
| `GlintCamera.swift` | (CameraX part of `Tools.kt`) | iOS only: AVFoundation camera, torch and photo for IR glint |
| `LogScreens.swift` | `LogScreens.kt` | Log, entry detail (E1) |
| `Settings.swift` | `Settings.kt` | Profile tab = Settings and its pages, export sheet |
| `Export.swift`, `ExportPDF.swift` | `Export.kt` | CSV, ZIP; the PDF report (`UIGraphicsPDFRenderer`) |
| `PhotoTaker.swift`, `SheetHost.swift` | (in `MainActivity.kt`, `Draft3Ui.kt`) | iOS only: the system camera for Take photo; how Draft 3 sheets are shown |
| `Draft3Ui.swift`, `Screens.swift`, `Ui.swift`, `Icons.swift`, `Theme.swift` | same names | UI |
| `PhygitalApp.swift` | `MainActivity.kt` | app entry, link ownership, tab bar, routing, share/photo/SMS |
| `RoomScan.swift` | (none, iOS only) | LiDAR room scan (RoomPlan) and ARKit position for the room map, Pro iPhones |

What differs from Android, and why (both apps have the Draft 3 look since 2026-12-01):

- **LiDAR room scan (iPhone only).** On Pro iPhones, Locate's ROOM MAP card offers "Scan the
  room" (RoomPlan) and ARKit tracks where you stand. Android sketches the room by hand.
- **Android only: the follow check's 14-day record and history screen, the cellular receiver,
  and the USB-C cable link.** The iPhone's follow check runs only while it is on (the Sweep card
  and Following screen work as before). So the Log has no "Often seen with you" card, "Time
  nearby" comes from the running check, "Download my data" holds the log and photos only, and
  iOS can't act as a USB host for the board's serial port (use Bluetooth, or the laptop bridge
  in the simulator).
- **The heat detector runs the R rule only for now.** See "Heat models" under Build and run.
- **Sheets and notifications.** Draft 3's bottom sheets are iOS sheets. "Haptics only" turns a
  notification's sound off; iOS doesn't let an app ask for vibration alone. Sweep notifications
  also show while Iris is open.
- **Files.** Exports open the iOS share sheet; photos stay in the app's private folder (never the
  photo library).
- **Persistence** uses `Double` for the 2/3 share, as `thermal_host.py` does.
  (Android computes it in `Float`, where 6 × 2/3 rounds up to 5 instead of 4.)
- On the home screen the app is called **Iris** for now, with the icon drawn by
  `tools/make_ios_icon.swift`.

## Build and run

You need Xcode 16 or newer (it reads the `objectVersion 77` project).

**Heat models:** for now the app has no ONNX Runtime library. Microsoft's GitHub
repositories for it have returned 404 since 2026-11-18, and we don't take binaries
from unknown mirrors. The phone runs the R rule only. Once there's a trusted source,
add it as a Swift package (product `onnxruntime`, module `onnxruntime_objc`), and
ADGFNet-Lite switches back on with no code change.

1. Open `ios/Phygital.xcodeproj` in Xcode.
2. Select the Phygital target, open *Signing & Capabilities*, and pick your team (a
   free Apple ID works). If Xcode says the bundle ID is taken, change
   `app.phygital.ios` to something unique.
3. **On a phone:** plug in the iPhone and trust the Mac. Turn on Developer Mode
   (Settings › Privacy & Security). Pick the phone as the run destination and press Run.
   With a free Apple ID, the first launch also needs Settings › General ›
   VPN & Device Management › trust your developer certificate. The app stops
   opening after 7 days; run it from Xcode again to reinstall.
4. **In the simulator:** the simulator has no Bluetooth, so use the bridge:

   ```sh
   python3 tools/bridge.py --port /dev/cu.usbmodem1101   # or --replay to fake a board
   xcrun simctl launch booted app.phygital.ios -debug YES -transport bridge -autoconnect YES
   ```

   The simulator reaches the laptop at `127.0.0.1:8766`. If something else already
   listens on 8766, run the bridge with `--tcp 8767` and launch with
   `-bridge 127.0.0.1:8767`. On a phone, the Debug tab's bridge field takes the
   laptop's LAN address.

The heat models are not copied into `ios/`. A build phase copies `adgf.onnx` and its
license from `app/app/src/main/assets/`. `spire.onnx` is copied only in Debug builds,
and only if it exists on your machine.
