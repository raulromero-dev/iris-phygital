# 04_Code_Calibration

**The code stays where it is in the repo** so the Arduino, Android, iOS and dashboard builds keep working. `submission/make_archive.sh` copies a clean snapshot here when it builds the zip:

| Snapshot folder | From the repo |
|---|---|
| `Phygital/` | the sketch (`Phygital.ino`, `config.h`, `vendor_prefixes.h`, `tft_ui.h`, `tft_fonts.h`, `heat_rule.h`); the folder name must stay `Phygital` for Arduino |
| `app/`, `ios/` | Android and iPhone apps (Iris) |
| `thermal/` | laptop heat detector; weights via `thermal/fetch_models.sh` |
| `tools/`, `phygital/`, `tests/`, `firmware/`, `experiments/` | bench tools, laptop dashboard package, tests, PlatformIO sensor node, cellular experiments |
| `dashboard/` + `vercel.json` | web dashboard source (iris-phygital.vercel.app) with `data/telemetry/` as its sample payload |
| `docs/` | protocol, design, fusion, testing, tech report |

Calibration: the tuning constants are in `config.h` (each marked UNCALIBRATED until fitted); the measurements are in the CHANGELOG and `05_EmpiricalSummary`. Only tracked files go in (`git archive`), so `spire.onnx`, model weights, `.venv`, `node_modules` and local recordings are never copied.
