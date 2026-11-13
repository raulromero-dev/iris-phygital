// Phygital tuning constants that are expected to be fitted on the labelled
// sweep set (docs/TECH_REPORT.md, test plan). Everything marked UNCALIBRATED
// is a starting guess, not a measured value. Keep docs/flows/index.html and
// the tech report in step when one changes.
#pragma once

// ---- Locator RSSI smoothing (Task 1, 2026-11-13) ----
// Time-based exponential average per radio:
//   alpha = 1 - exp(-dt / TAU),  avg += alpha * (rssi - avg)
// dt = seconds since this radio's previous sample of the target. Replaces the
// per-sample 0.7/0.3 average, which settled in milliseconds for a streaming
// camera (hundreds of frames/s) but ~10 s for a tag advertising every 2 s.
// With a time constant both settle in about the same time, at the cost of
// more noise for sparse transmitters (fewer samples per TAU).
const float LOC_TAU_WIFI_S = 1.0f;   // UNCALIBRATED
const float LOC_TAU_BLE_S  = 1.0f;   // UNCALIBRATED
// Longest gap counted as dt: after a long silence the next sample would
// otherwise replace the average outright (alpha -> 1).
const float LOC_DT_MAX_S   = 5.0f;   // UNCALIBRATED
// Most weight one sample can get. Bench, 2026-11-13: with TAU = 1 s and no
// cap, a Tile heard every ~6 s showed raw single-advert RSSI (spread 10.5 dB,
// one 29 dB jump; the old smoothing gave 0.8 dB). Dense sources (camera, AP)
// never reach the cap and stay time-based; sparse tags fall back to at most
// this weight per advert, so one bad advert cannot take over.
const float LOC_ALPHA_MAX  = 0.5f;   // UNCALIBRATED
