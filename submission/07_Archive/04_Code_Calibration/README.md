# 04_Code_Calibration

Three sections, each a **copy** of code that stays in its usual place in the repo (Arduino, Gradle,
Xcode and Vercel build from there). Never edit the copies: change the original, commit, then run
`submission/sync_code_copies.sh` and commit the refreshed copies. `make_archive.sh` refuses to build
the zip while a copy is out of date.

| Section | What it is | Copied from |
|---|---|---|
| `firmware/Phygital/` | the board sketch: `Phygital.ino`, `config.h`, `vendor_prefixes.h`, `tft_ui.h`, `tft_fonts.h`, `heat_rule.h`. The folder name must stay `Phygital` for the Arduino IDE | repo root |
| `firmware/sensor_node/` | PlatformIO sensor node | `firmware/sensor_node/` |
| `apps/android/` | Iris for Android (Gradle project) | `app/` |
| `apps/ios/` | Iris for iPhone (Xcode project) | `ios/` |
| `logs/` | the dashboard behind https://iris-phygital.vercel.app: `dashboard/` (page + `build.mjs`), `vercel.json`, and the masked data it reads (`data/telemetry/`, `data/thermal_runs/`). Run `node dashboard/build.mjs` inside `logs/` to rebuild `dashboard/public/data.json` | `dashboard/`, `vercel.json`, `data/` |

When the zip is built, `make_archive.sh` adds the rest of the code next to these sections from a
`git archive` snapshot: `thermal/` (laptop heat detector; weights via `thermal/fetch_models.sh`),
`tools/`, `phygital/`, `tests/`, `experiments/`, `hardware-studio/` and `docs/`.

Calibration: the tuning constants are in `config.h` (each marked UNCALIBRATED until fitted); the
measurements are in the CHANGELOG and `05_EmpiricalSummary`. Only tracked files are copied, so
`spire.onnx`, model weights, `.venv`, `node_modules` and local recordings never land here; the only
model is the MIT-licensed `apps/android/app/src/main/assets/adgf.onnx`.
