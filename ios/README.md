# Phygital for iPhone

A SwiftUI port of the Android app in [`../app/`](../app/): same screens (Sweep, Log,
Help, Profile, Debug; Heat, Locate and Room map opened from Sweep), same board
protocol ([`docs/PROTOCOL.md`](../docs/PROTOCOL.md)), same heat detector and room-map
rules. Each Swift file is named after the Kotlin file it ports, so a change to one
should be made in both.

| Swift | Kotlin | What |
|---|---|---|
| `State.swift` | `State.kt` | line parser, app state |
| `Link.swift` | `Link.kt` | Bluetooth (CoreBluetooth) and laptop-bridge links |
| `Thermal.swift` | `Thermal.kt` | heat detector: R rule, ADGFNet-Lite (ONNX), SPIRE (debug only) |
| `Log.swift` | `Log.kt` | detection history, CSV export (`EvidenceLog`) |
| `Walk.swift`, `Motion.swift`, `MapScreen.swift` | same names | room-map walk (CoreMotion instead of Android sensors); `MapScreen.swift` is now the whole Locate screen |
| `Screens.swift`, `Ui.swift`, `Icons.swift`, `Theme.swift` | same names | UI |
| `PhygitalApp.swift` | `MainActivity.kt` | app entry, link ownership, tab bar |
| `RoomScan.swift` | (none, iOS only) | LiDAR room scan (RoomPlan) and ARKit position for the room map, Pro iPhones |

What differs from Android, and why:

- **Look v2.** The iPhone app has the pink-and-green look from the 2026-11-22
  Figma slide, and Android still has the v1 navy look. Locate is one screen
  (room map + walk guide + hot/cold dial). On the home screen the app is called
  **Iris** for now, with the icon drawn by `tools/make_ios_icon.swift`.

- **No USB-C cable link.** iOS can't act as a USB host for the board's serial port.
  Use Bluetooth, or the laptop bridge in the simulator.
- **Exporting the log** opens the iOS share sheet with a CSV file.
- **Saved walks** go to Files › On My iPhone › Phygital › walks.
- **The heat detector runs the R rule only for now.** See "Heat models" under
  Build and run.
- **Persistence** uses `Double` for the 2/3 share, as `thermal_host.py` does.
  (Android computes it in `Float`, where 6 × 2/3 rounds up to 5 instead of 4.)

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
