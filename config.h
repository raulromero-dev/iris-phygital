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

// ---- Haptics (2026-11-29): four DRV2605L motor drivers behind a TCA9548A mux ----
// Motor type: false = ERM (eccentric/coin, open loop, what the sensor node used),
// true = LRA (linear resonant, open loop). Wrong type = weak or no vibration.
const bool     HAPTIC_LRA      = false;
// Weakest strength used when the target is at the far end (RTP 0..127). Below ~30
// an ERM may not start spinning at all. UNCALIBRATED
const uint8_t  HAPTIC_MIN_AMP  = 45;
// Length of one pulse; the gap between pulses follows the buzzer's 1000 -> 120 ms rhythm.
// An ERM needs ~40-60 ms to spin up, so shorter pulses feel like nothing. UNCALIBRATED
const uint32_t HAPTIC_PULSE_MS = 70;
// How often to look for the hub again when it isn't answering (plugged in later, or lost).
const uint32_t HAPTIC_RETRY_MS = 30000;   // look for a missing haptic hub this often (was 5 s: less bus traffic, 2026-12-01)

// ---- Touch-screen lock (2026-12-05, Aaron's "Locked" frame) ----
// A 4-digit code the touch screen asks for at boot and every time discreet mode ends.
// "" = no lock. Only the touch screen locks: the OLED, the button and the phone link keep
// working (so a lost code is never a bricked board: reflash with "" or use the app).
#define TFT_LOCK_CODE ""
