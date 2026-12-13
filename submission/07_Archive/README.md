# Iris — Phygital

**A discreet companion for women facing stalking.**

Iris helps people check whether they may be tracked or watched in places such as
their home, a rental room, a bag or a car. It combines a handheld sensing device
with a phone app: notice a signal, investigate it, keep a record and reach out for
support. The device listens for nearby Wi-Fi and Bluetooth activity without
joining the networks being checked, and uses thermal sensing to help inspect
warm electronics.

MDE Fall Studio 2026 · Raul Romero, Aaron dela Cruz, Lily Liu

## Explore the project

| Resource | What you’ll find |
| --- | --- |
| [Project film](https://github.com/raulromero-dev/phygital/blob/main/submission/03_Video/STU1231_F26_P3_Sec4_Iris_03_Video.mp4) | **Text me when you get home**: the story and an in-person check with Iris. |
| [Project brief](https://github.com/raulromero-dev/phygital/blob/main/submission/01_ProjectBrief/STU1231_F26_P3_Sec4_Iris_01_ProjectBrief.pdf) | A one-page introduction to the problem, approach and prototype. |
| [Final presentation](https://github.com/raulromero-dev/phygital/blob/main/submission/02_Presentation/STU1231_F26_P3_Sec4_Iris_02_Presentation.pdf) | Research, design development, hardware, interaction and findings. |
| [App and data walkthroughs](https://github.com/raulromero-dev/phygital/blob/main/submission/06_WebWalkthrough/README.md) | Pairing, sweeping, SOS, discreet mode and the data dashboard. |
| [Recorded-data dashboard](https://iris-phygital.vercel.app/) | Project recordings and exported observations; not a live scan of your surroundings. |
| [Hardware workbench](https://phygital-studio.vercel.app/) | Explore component placement and planned connections in 3D. |
| [Research findings](https://github.com/raulromero-dev/phygital/blob/main/submission/05_EmpiricalSummary/STU1231_F26_P3_Sec4_Iris_05_EmpiricalSummary.pdf) | Measured results, with [dataset notes](https://github.com/raulromero-dev/phygital/blob/main/submission/07_Archive/05_Empirical_Data/DATASET.md). |

The [submission folder](https://github.com/raulromero-dev/phygital/blob/main/submission/README.md) brings together the final documents,
videos, CAD, electronics, code and BOM.

## The experience

- **Check a space.** Start a sweep and review nearby camera and tracker leads.
  The current sensing combines 2.4 GHz Wi-Fi observations, Bluetooth advertisements
  and a thermal view.
- **Locate a lead.** Select a device and move through the space. Changing signal
  strength and haptic feedback help guide a closer inspection; the thermal view
  can highlight warm objects nearby.
- **Recognize repeated sightings.** The phone’s follow check and Log organize
  observations across time and stops, helping the user review what keeps appearing.
- **Document what happened.** Add notes and photos, record what was found or
  dismissed, and export selected observations as PDF, CSV or a ZIP package.
- **Stay discreet.** Iris can appear as Notes, Calculator or Weather on the phone.
  The handheld has a power-bank-style display mode. The current phone interface
  uses **Sweep, Log, Help and Settings**.
- **Reach out.** Help and trusted-contact features provide routes to support.
  The handheld’s SOS control relies on a connected phone to place a call or text.

The phone apps run on **Android and iPhone**. The handheld can also be used on its
own for sweeping, locating and thermal inspection. Observation records are stored
locally on the phone and shared through the export flow; no Iris account is required.

## Two prototypes

**Works-like: the functional handheld.** The current build uses a Seeed XIAO
ESP32-S3 and expansion board, a Haldzemo 2.8-inch capacitive touchscreen, an
MLX90640 thermal camera, a compact Taoglas antenna and four Grove haptic modules
connected through an I²C multiplexer. A 2500 mAh LiPo is the specified battery.
The standalone touchscreen uses **Sweep, Thermal, Log and Settings**.

The [electronics folder](https://github.com/raulromero-dev/phygital/blob/main/submission/07_Archive/03_Electronics_Power/README.md)
contains the wiring schematic, power specification, Blender scene, GLB, render
code, connection CSV and assembly views. Power and runtime figures there are
estimates, with measurement work still to do.

**Looks-like: the compact flower accessory.** The 43.5 mm flower form explores
Iris as a wrist accessory or bag charm, with pink cords threaded through the
petals. It demonstrates the intended appearance and ways to wear it. Integrating
the working electronics into this compact form with a custom PCB is a future
iteration. The [Rhino model](https://github.com/raulromero-dev/phygital/blob/main/submission/07_Archive/02_CAD_Enclosure/README.md)
is included separately from the working handheld’s internal assembly.

## Repository guide

| Location | Purpose |
| --- | --- |
| [Phygital.ino](https://github.com/raulromero-dev/phygital/blob/main/Phygital.ino), [tft_ui.h](https://github.com/raulromero-dev/phygital/blob/main/tft_ui.h), [config.h](https://github.com/raulromero-dev/phygital/blob/main/config.h) | Main handheld firmware, touchscreen UI and configuration. |
| [app/](https://github.com/raulromero-dev/phygital/tree/main/app/) · [ios/](https://github.com/raulromero-dev/phygital/tree/main/ios/) | Android and iPhone companion apps. |
| [dashboard/](https://github.com/raulromero-dev/phygital/tree/main/dashboard/) | Web dashboard built from committed project recordings. |
| [hardware-studio/](https://github.com/raulromero-dev/phygital/blob/main/hardware-studio/README.md) | Browser-based hardware layout and connection workbench. |
| [tools/tft_sim/](https://github.com/raulromero-dev/phygital/tree/main/tools/tft_sim/) | Local simulator that renders the firmware’s touchscreen UI. |
| [thermal/](https://github.com/raulromero-dev/phygital/blob/main/thermal/README.md) · [phygital/](https://github.com/raulromero-dev/phygital/tree/main/phygital/) | Thermal-processing tools and the Python development dashboard. |
| [docs/](https://github.com/raulromero-dev/phygital/tree/main/docs/) | Protocol, design decisions, technical reports and research documentation. |
| [submission/](https://github.com/raulromero-dev/phygital/blob/main/submission/README.md) | Final presentation materials and the submission archive. |
| [BOM and purchase records](https://github.com/raulromero-dev/phygital/blob/main/submission/07_Archive/06_BOM/README.md) | Component uses, receipts, the expense spreadsheet and its [CSV export](https://github.com/raulromero-dev/phygital/blob/main/submission/07_Archive/06_BOM/Iris_BOM.csv). |

## Build and explore locally

- **Firmware:** follow the [build and upload instructions](https://github.com/raulromero-dev/phygital/blob/main/CLAUDE.md#build-and-upload),
  including the ESP32 core and PSRAM settings.
- **Android:** with JDK 17 and the Android SDK configured, run
  `cd app && ./gradlew assembleDebug`.
- **iPhone:** open `ios/Phygital.xcodeproj` in Xcode; see the
  [build and simulator setup](https://github.com/raulromero-dev/phygital/blob/main/ios/README.md#build-and-run).
- **Hardware workbench:** follow its [local setup](https://github.com/raulromero-dev/phygital/blob/main/hardware-studio/README.md#run-locally).
- **Touchscreen simulator:** run `tools/tft_sim/run.sh` from the repository root.

For a hardware-free Python dashboard with simulated observations:

```sh
python3 -m venv .venv
source .venv/bin/activate
pip install -e .
phygital serve --source sim --no-record
```

Open <http://127.0.0.1:8765>. This simulation is separate from the recorded-data
dashboard linked above. Development history is in [CHANGELOG.md](https://github.com/raulromero-dev/phygital/blob/main/CHANGELOG.md).

## Archive contents

This submission copy contains the same project overview as the repository README.
Project links above open the source repository; the folders below are included in
this archive. The source repository retains the build layout used by the commands above.

| Folder | Contents |
| --- | --- |
| [01_Media_HiRes/](01_Media_HiRes/) | Product imagery and supporting media. |
| [02_CAD_Enclosure/](02_CAD_Enclosure/) | Works-like STEP assembly and looks-like enclosure CAD. |
| [03_Electronics_Power/](03_Electronics_Power/) | Internal assembly, wiring, power specification and renders. |
| [04_Code_Calibration/](04_Code_Calibration/) | Firmware, companion apps, dashboard and development tools. |
| [05_Empirical_Data/](05_Empirical_Data/) | Masked recordings, dataset documentation and interface clips. |
| [06_BOM/](06_BOM/) | Component inventory, expense spreadsheet, CSV and purchase documentation. |
