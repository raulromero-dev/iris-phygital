// cellular_test: the XIAO ESP32-S3 radio as a crude SDR tuned to cellular
// uplink bands, to find devices that have no Wi-Fi or Bluetooth footprint
// (Tracki-type trackers, phones uploading video) and to tell a source that
// STAYS WITH YOU (co-moving: in your bag, a phone following you) from one
// that stays in the room. EXPERIMENT, separate from Phygital.ino.
//
// Capture path from ESPARGOS/esp-sdr (main/targets/esp32s3/receiver.c,
// rx_lo.h), GPL-3.0-or-later; this file is GPL-3.0-or-later and must never be
// merged into the product firmware. See experiments/esp_sdr_probe for the
// first version of this port and its caveats (hardware AGC only, no DC
// recalibration, heap-fenced aperture).
//
// Tuning (esp-sdr's qualified ranges for the S3 PLL):
//   2210-2650 MHz direct (Wi-Fi/BLE band, and the lower part of 5G n41 / LTE B41 at 2496+)
//   1842-2209 MHz through the 5/6 LO divider (LTE band 2/25 uplink 1850-1915 lives here)
//   Nothing below 1842 (bands 4/66/5/12/13/71 are out of reach) and nothing at 3.5 GHz.
//
// Serial (115200, newline):
//   f <MHz>    tune 1842-2650
//   r <code>   rate: 6 = 16 MS/s (default), 1 = 40, 0 = 80
//   c          one capture + SDR line
//   s          cellular sweep: 1860 1880 1900 (B2/B25) 2510 2550 2600 2640 (n41) + 2426 (BLE ref)
//   S          ISM sweep: 2402 2412 2426 2437 2462 2480
//   W <s>      band sweep across n41 (2504-2648 MHz in 16 MHz steps) for <s> seconds: one F line per slice
//   w <s>      walk/log mode for <s> seconds: back-to-back captures, one B line per capture
//              with a burst, one L line every 10 s; any serial byte stops it
//   d          dump the last capture (esp-sdr CAP16 framing)
//   g <x10>    dB per AGC gain-index step for the level estimate (default 0: level = burst power)
//   i          info
// Lines:
//   SDR,<MHz>,<rate>,<floor dB>,<bursts>,<longest us>,<peak dB>,<bw kHz>,<guess>,<gain idx>,<level dB>
//   B,<ms>,<MHz>,<bursts>,<longest us>,<bw kHz>,<peak dB>,<gain idx>,<level dB>,<guess>
//   L,<ms>,<MHz>,<captures>,<busy>,<wide>,<load %>,<mean floor dB>   (wide = cell-data: >= 480 us and >= 1 MHz)
// Host: experiments/cellular_test/walk.py

#include <WiFi.h>
#include <esp_wifi.h>
#include <esp_event.h>
#include <nvs_flash.h>
#include <esp_heap_caps.h>
#include <esp_rom_crc.h>
#include <esp_rom_sys.h>
#include <esp_timer.h>
#include <soc/soc.h>
#include <math.h>

static const uintptr_t APERTURE   = 0x3fcd0000u;
static const uint32_t  APERTURE_B = 0x10000u;
static const uint32_t  OWNER_REG  = 0x600c101cu;
static const uint32_t  CTRL_REG   = 0x60033d5cu;
static const uint32_t  LANE_REG   = 0x60033d90u;
static const uint32_t  MARKER     = 0xa5a0055au;
static const unsigned  MAX_N      = 16380;
static volatile uint32_t *const IQ = (volatile uint32_t *)APERTURE;

extern "C" {
  void set_chanfreq(unsigned mhz, unsigned);
  void set_rf_freq_offset(unsigned, unsigned mhz, int offset_khz);
  void stop_tx_tone(unsigned);
  void rom_pbus_workmode(void);
  void rom_pbus_xpd_rx_on(unsigned);
  void rom_pbus_xpd_tx_off(void);
  void rom_set_rxclk_en(unsigned);
  unsigned rom_chip_i2c_readReg(unsigned block, unsigned host, unsigned reg);
  void rom_chip_i2c_writeReg(unsigned block, unsigned host, unsigned reg, unsigned value);
}

// (defined before any function: the Arduino prototype generator needs them first)
struct LoPlan { unsigned mhz; int offsetKhz; bool alternate; };
struct Result { int bursts; float longestUs, peakDb, bwKhz, floorDb, levelDb; unsigned gain; const char *guess; int bStart, bEnd, nw; };

unsigned freqMhz = 1880, rateCode = 6, lastN = 0, maxSamples = 0, lastGain = 0;
uint32_t lastUs = 0;
int gainDbX10 = 0;               // dB per AGC gain-index step, x10. 0 = ignore the index (its scale is
                                 // unknown; first runs gave nonsense with 1 dB/step). Logged raw for calibration.
bool fenced = false, rxReady = false;
static int8_t iq8[2 * MAX_N];
static uint8_t gainIdx[MAX_N / 64 + 1];
static float fftRe[256], fftIm[256];
static float spec[63][256];

// ---- heap fence (see esp_sdr_probe): own the aperture as one block
bool fenceAperture() {
  static void *drop[256]; int nd = 0;
  void *best = nullptr; uint32_t bestPrefix = 0, bestSize = 0;
  const uint32_t sizes[] = {192 * 1024, 160 * 1024, 128 * 1024, 96 * 1024, 80 * 1024, 72 * 1024, 68 * 1024, 64 * 1024, 32 * 1024, 16 * 1024, 8 * 1024, 4 * 1024};
  for (uint32_t sz : sizes) {
    for (int tries = 0; tries < 24 && nd < 256; tries++) {
      void *p = heap_caps_malloc(sz, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);
      if (!p) break;
      uintptr_t a = (uintptr_t)p, b = a + sz;
      if (a <= APERTURE && b > APERTURE) {
        uint32_t prefix = min(b, (uintptr_t)(APERTURE + APERTURE_B)) - APERTURE;
        if (prefix > bestPrefix) { if (best) drop[nd++] = best; best = p; bestPrefix = prefix; bestSize = sz; continue; }
      }
      drop[nd++] = p;
    }
    if (bestPrefix >= APERTURE_B) break;
  }
  for (int i = 0; i < nd; i++) free(drop[i]);
  // Trim (2026-12-06): the winning block can start up to ~60 kB below the aperture. On core 3.3.12
  // keeping all of it left Wi-Fi without RX buffers ("Expected to init 8 rx buffer, actual is 0"),
  // esp_wifi_init failed and set_chanfreq crashed. Re-take only the aperture: free the block, hold
  // the part below the aperture with a pad, allocate the aperture block right after it, free the pad.
  uintptr_t a0 = (uintptr_t)best;
  if (best && bestPrefix >= APERTURE_B && APERTURE - a0 > 8192) {
    free(best);
    bool ok = false;
    // the allocator puts a few hundred bytes of overhead between blocks: try wider margins until the
    // second block starts at or before the aperture and still covers all of it
    for (uint32_t margin : {1024u, 2048u, 4096u, 8192u}) {
      void *pad = heap_caps_malloc(APERTURE - a0 - margin, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);
      void *ap = heap_caps_malloc(APERTURE_B + margin, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);
      uintptr_t s = (uintptr_t)ap;
      Serial.printf("fence trim: margin %u, pad 0x%08lx, aperture block 0x%08lx\n", (unsigned)margin,
                    (unsigned long)(uintptr_t)pad, (unsigned long)s);
      if (pad) free(pad);
      if (ap && s <= APERTURE && s + APERTURE_B + margin >= APERTURE + APERTURE_B) {
        best = ap; bestSize = APERTURE_B + margin; ok = true; break;
      }
      if (ap) free(ap);
    }
    if (!ok) {                                // layout moved: fall back to the whole block
      best = heap_caps_malloc(bestSize, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);
      if ((uintptr_t)best != a0) bestPrefix = 0;
    }
  }
  maxSamples = min((uint32_t)MAX_N, bestPrefix / 4);
  Serial.printf("fence: internal heap left %u B, largest %u B\n", (unsigned)heap_caps_get_free_size(MALLOC_CAP_INTERNAL),
                (unsigned)heap_caps_get_largest_free_block(MALLOC_CAP_INTERNAL));
  Serial.printf("fence: block of %lu B at 0x%08lx covers %lu of %lu -> %u samples %s\n", (unsigned long)bestSize,
                (unsigned long)(uintptr_t)best, (unsigned long)bestPrefix, (unsigned long)APERTURE_B, maxSamples,
                maxSamples >= 1024 ? "OK" : "too few, capture disabled");
  return maxSamples >= 1024;
}

// ---- tuning, after esp-sdr's rx_lo_plan / s3_tune / prepare_rx
// Below 2210 MHz the ordinary receive LO is divided by 6/5: program the PLL
// at 1.2x the wanted frequency and select the divider after RX setup.
LoPlan loPlan(unsigned mhz) {
  bool alt = mhz >= 1842 && mhz < 2210;
  unsigned khz = mhz * (alt ? 1200u : 1000u);
  return {khz / 1000u, (int)(khz % 1000u), alt};
}
bool loSelect(bool alternate) {   // 0x65 host 1 reg 0, bit 0x10 (S3)
  unsigned old = rom_chip_i2c_readReg(0x65, 1, 0);
  unsigned val = (old & ~0x10u) | (alternate ? 0x10u : 0u);
  if (val != old) rom_chip_i2c_writeReg(0x65, 1, 0, val);
  return val != old;
}
void prepareRx() {
  LoPlan plan = loPlan(freqMhz);
  bool channel = !plan.alternate && ((freqMhz >= 2412 && freqMhz <= 2472 && (freqMhz - 2412) % 5 == 0) || freqMhz == 2484);
  loSelect(false);
  set_chanfreq(channel ? freqMhz : 2412, 0);
  if (!channel) set_rf_freq_offset(0, plan.mhz, plan.offsetKhz);
  stop_tx_tone(1);
  rom_pbus_workmode();
  rom_pbus_xpd_tx_off();
  rom_pbus_xpd_rx_on(1);
  rom_set_rxclk_en(1);
  loSelect(plan.alternate);
  esp_rom_delay_us(3000);
  rxReady = true;
}

// ---- capture (esp-sdr capture(), hardware AGC); keeps the AGC gain index per 64 samples
bool capture(unsigned n) {
  if (!fenced) { Serial.println("ERR fence"); return false; }
  if (n > maxSamples) n = maxSamples;
  if (!rxReady) prepareRx();
  for (unsigned j = 0; j < n; j++) IQ[j] = MARKER;
  uint32_t owner = REG_READ(OWNER_REG);
  int64_t start = esp_timer_get_time();
  REG_WRITE(CTRL_REG, 0);
  REG_WRITE(LANE_REG, 0u | (1u << 6) | (2u << 12) | (3u << 18));
  REG_WRITE(OWNER_REG, (owner & ~15u) | 4u);
  uint32_t rate_bits = rateCode == 1 ? (1u << 15) : rateCode == 6 ? (1u << 16) : 0;
  uint32_t ctrl = 0x80000000u | rate_bits | n;
  REG_WRITE(CTRL_REG, ctrl);
  REG_WRITE(CTRL_REG, ctrl | (1u << 19));
  REG_WRITE(CTRL_REG, ctrl);
  while (!(REG_READ(CTRL_REG) & (1u << 18)) && esp_timer_get_time() - start < 20000) {}
  bool done = REG_READ(CTRL_REG) & (1u << 18);
  lastUs = esp_timer_get_time() - start;
  REG_WRITE(CTRL_REG, 0);
  REG_WRITE(OWNER_REG, owner);
  if (!done) { Serial.println("ERR capture_timeout"); return false; }
  for (unsigned j = 0; j < n; j++) {
    uint32_t w = IQ[j];
    if (w == MARKER) { Serial.println("ERR unwritten"); return false; }
    iq8[2 * j] = (int8_t)((w >> 2) & 255);
    iq8[2 * j + 1] = (int8_t)((w >> 12) & 255);
    if ((j & 63) == 0) gainIdx[j / 64] = (w >> 20) & 255;
  }
  lastN = n;
  return true;
}

// ---- analysis (esp_sdr_probe's, plus gain and a level estimate)
void fft256() {
  for (int i = 1, j = 0; i < 256; i++) {
    int bit = 128;
    for (; j & bit; bit >>= 1) j ^= bit;
    j ^= bit;
    if (i < j) { float t = fftRe[i]; fftRe[i] = fftRe[j]; fftRe[j] = t; t = fftIm[i]; fftIm[i] = fftIm[j]; fftIm[j] = t; }
  }
  for (int len = 2; len <= 256; len <<= 1) {
    float ang = -2 * M_PI / len, wr = cosf(ang), wi = sinf(ang);
    for (int i = 0; i < 256; i += len) {
      float cr = 1, ci = 0;
      for (int k = 0; k < len / 2; k++) {
        int a = i + k, b = a + len / 2;
        float xr = fftRe[b] * cr - fftIm[b] * ci, xi = fftRe[b] * ci + fftIm[b] * cr;
        fftRe[b] = fftRe[a] - xr; fftIm[b] = fftIm[a] - xi; fftRe[a] += xr; fftIm[a] += xi;
        float t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t;
      }
    }
  }
}
float rateHz() { return rateCode == 1 ? 40e6f : rateCode == 6 ? 16e6f : 80e6f; }
bool ism() { return freqMhz >= 2400 && freqMhz <= 2484; }

Result analyse() {
  const int NW = 256;
  int nw = lastN / NW; if (nw > 63) nw = 63;
  for (int w = 0; w < nw; w++) {
    for (int k = 0; k < NW; k++) {
      float win = 0.5f - 0.5f * cosf(2 * M_PI * k / 255);
      fftRe[k] = iq8[2 * (w * NW + k)] * win; fftIm[k] = -iq8[2 * (w * NW + k) + 1] * win;
    }
    fft256();
    for (int k = 0; k < NW; k++) spec[w][k] = fftRe[k] * fftRe[k] + fftIm[k] * fftIm[k];
  }
  static float base[256], col[63], tot[63], srt[63];
  for (int k = 0; k < NW; k++) {
    for (int w = 0; w < nw; w++) col[w] = spec[w][k];
    std::sort(col, col + nw);
    base[k] = max(col[nw / 2], 1.0f);
  }
  for (int w = 0; w < nw; w++) { float t = 0; for (int k = 2; k < NW - 1; k++) t += spec[w][k]; tot[w] = t; }
  memcpy(srt, tot, nw * sizeof(float)); std::sort(srt, srt + nw);
  float medTot = max(srt[nw / 2], 1.0f), thr = 2 * medTot;
  int bursts = 0, longest = 0, run = 0, best = -1, lStart = 0, lEnd = 0; float exMax = 0;
  for (int w = 0; w <= nw; w++) {
    bool on = w < nw && tot[w] > thr;
    if (on) { if (!run) bursts++; run++; if (tot[w] - medTot > exMax) { exMax = tot[w] - medTot; best = w; } }
    else if (run) { if (run > longest) { longest = run; lStart = w - run; lEnd = w; } run = 0; }
  }
  if (best < 0) best = 0;
  int wide = 0;
  for (int k = 1; k < NW; k++) if (spec[best][k] > 10 * base[k]) wide++;
  Result r;
  r.bursts = bursts;
  r.longestUs = longest * NW * 1e6f / rateHz();
  r.bwKhz = wide * rateHz() / NW / 1e3f;
  r.floorDb = 10 * log10f(medTot / NW);
  r.peakDb = 10 * log10f(max((medTot + exMax) / NW, 1.0f));
  // AGC gain index at the strongest window (bits 20-27 of the captured words).
  // A lower index means the AGC turned the gain down for a strong signal, so
  // the level estimate adds back gain: level = peak + k * (gain at noise - gain here).
  unsigned g = gainIdx[(best * NW) / 64];
  static uint8_t gs[MAX_N / 64 + 1]; int ng = (lastN + 63) / 64;
  memcpy(gs, gainIdx, ng); std::sort(gs, gs + ng);
  unsigned gNoise = gs[ng / 2];
  r.gain = g;
  r.bStart = lStart; r.bEnd = lEnd; r.nw = nw;
  r.levelDb = r.peakDb + (gainDbX10 / 10.0f) * ((int)gNoise - (int)g);
  // A burst that begins mid-capture and runs to its end is most often the AGC
  // stepping its gain (a flat full-span rise), not a transmitter: never cellular.
  bool stepLike = lEnd >= nw && lStart >= nw / 3;
  if (bursts == 0) r.guess = "quiet";
  else if (ism()) r.guess = r.bwKhz < 400 ? "narrow/tone" : r.bwKhz <= 2500 ? "BLE-like" : "WiFi-like";
  // Outside the ISM band only bursts with LTE/5G timing count: 0.5-1 ms subframes.
  // Shorter hits here are 2.4 GHz Wi-Fi/BLE leaking through the unfiltered front end.
  else if (stepLike) r.guess = "step?";
  else if (r.longestUs < 480) r.guess = "short/leak";
  else r.guess = r.bwKhz >= 1000 ? "cell-data" : "cell-ctrl";
  return r;
}

void report() {
  Result r = analyse();
  Serial.printf("SDR,%u,%u,%.1f,%d,%.0f,%.1f,%.0f,%s,%u,%.1f\n", freqMhz, rateCode, r.floorDb, r.bursts, r.longestUs,
                r.peakDb, r.bwKhz, r.guess, r.gain, r.levelDb);
}

// ---- walk / log mode
void walk(unsigned seconds) {
  uint32_t t0 = millis(), lastL = t0; unsigned caps = 0, busy = 0, wide = 0; float floorSum = 0;
  Serial.printf("WALK start %u MHz %u s\n", freqMhz, seconds);
  while (millis() - t0 < seconds * 1000UL) {
    if (Serial.available()) { while (Serial.available()) Serial.read(); Serial.println("WALK stopped by host"); break; }
    if (!capture(MAX_N)) break;
    Result r = analyse();
    caps++; floorSum += r.floorDb;
    if (r.bursts) {
      busy++;
      if (r.longestUs >= 480 && r.bwKhz >= 1000) wide++;
      Serial.printf("B,%lu,%u,%d,%.0f,%.0f,%.1f,%u,%.1f,%s\n", (unsigned long)(millis() - t0), freqMhz, r.bursts,
                    r.longestUs, r.bwKhz, r.peakDb, r.gain, r.levelDb, r.guess);
    }
    if (millis() - lastL >= 10000) {
      Serial.printf("L,%lu,%u,%u,%u,%u,%.0f,%.1f\n", (unsigned long)(millis() - t0), freqMhz, caps, busy, wide, 100.0f * wide / max(caps, 1u), floorSum / max(caps, 1u));
      lastL = millis(); caps = busy = wide = 0; floorSum = 0;
    }
  }
  // the remainder, so short walks (dash.py uses 4 s per slice) still get their summary line
  if (caps) Serial.printf("L,%lu,%u,%u,%u,%u,%.0f,%.1f\n", (unsigned long)(millis() - t0), freqMhz, caps, busy, wide, 100.0f * wide / max(caps, 1u), floorSum / max(caps, 1u));
  Serial.println("WALK end");
}

// Band sweep: step across the reachable n41 range in 16 MHz slices (one capture
// window each), ~15 captures per slice, and report each slice:
//   F,<ms>,<MHz>,<captures>,<busy>,<cell>,<mean floor dB>,<max floor dB>,<max peak dB>
// A phone's uplink sits somewhere inside a carrier up to 100 MHz wide, so one
// slice rarely sees it; the floor and peak of the slice that does will jump.
void bandSweep(unsigned seconds) {
  const unsigned fs[] = {2504, 2520, 2536, 2552, 2568, 2584, 2600, 2616, 2632, 2648};
  uint32_t t0 = millis();
  Serial.printf("BANDSWEEP start %u s\n", seconds);
  while (millis() - t0 < seconds * 1000UL) {
    for (unsigned f : fs) {
      if (Serial.available()) { while (Serial.available()) Serial.read(); Serial.println("BANDSWEEP stopped by host"); Serial.println("BANDSWEEP end"); return; }
      freqMhz = f; rxReady = false;
      unsigned caps = 0, busy = 0, cell = 0; float fsum = 0, fmax = -100, pmax = -100;
      for (int i = 0; i < 15; i++) {
        if (!capture(MAX_N)) break;
        Result r = analyse();
        caps++; fsum += r.floorDb; if (r.floorDb > fmax) fmax = r.floorDb; if (r.peakDb > pmax) pmax = r.peakDb;
        if (r.bursts) busy++;
        if (!strncmp(r.guess, "cell", 4)) cell++;
      }
      Serial.printf("F,%lu,%u,%u,%u,%u,%.1f,%.1f,%.1f\n", (unsigned long)(millis() - t0), f, caps, busy, cell, fsum / max(caps, 1u), fmax, pmax);
      if (millis() - t0 >= seconds * 1000UL) break;
    }
  }
  Serial.println("BANDSWEEP end");
}

void dump() {
  if (!lastN) { Serial.println("ERR nodata"); return; }
  uint32_t crc = esp_rom_crc32_le(0, (const uint8_t *)iq8, 2 * lastN);
  Serial.printf("DATA %u %08lx %lu\n", lastN, (unsigned long)crc, (unsigned long)lastUs);
  Serial.write((const uint8_t *)iq8, 2 * lastN);
  Serial.println();
}

void sweep(const unsigned *fs, int n) {
  for (int i = 0; i < n; i++) { freqMhz = fs[i]; rxReady = false; if (capture(MAX_N)) report(); }
}

void handle(const char *line) {
  unsigned v; int iv;
  if (sscanf(line, "f %u", &v) == 1 && v >= 1842 && v <= 2650) { freqMhz = v; rxReady = false; LoPlan p = loPlan(v); Serial.printf("OK freq %u (%s)\n", v, p.alternate ? "LO divider path" : "direct"); }
  else if (sscanf(line, "r %u", &v) == 1 && (v == 0 || v == 1 || v == 6)) { rateCode = v; Serial.printf("OK rate %u\n", v); }
  else if (!strcmp(line, "c")) { if (capture(MAX_N)) report(); }
  else if (!strcmp(line, "s")) { const unsigned fs[] = {1860, 1880, 1900, 2510, 2550, 2600, 2640, 2426}; sweep(fs, 8); }
  else if (!strcmp(line, "S")) { const unsigned fs[] = {2402, 2412, 2426, 2437, 2462, 2480}; sweep(fs, 6); }
  else if (sscanf(line, "w %u", &v) == 1 && v >= 1 && v <= 3600) walk(v);
  else if (sscanf(line, "W %u", &v) == 1 && v >= 1 && v <= 3600) bandSweep(v);
  else if (!strcmp(line, "d")) dump();
  else if (sscanf(line, "g %d", &iv) == 1 && iv >= 0 && iv <= 50) { gainDbX10 = iv; Serial.printf("OK gain step %.1f dB\n", iv / 10.0); }
  else if (!strcmp(line, "i")) Serial.printf("INFO cellular_test S3 freq %u rate %u fence %d samples %u gainstep %.1f\n", freqMhz, rateCode, fenced, maxSamples, gainDbX10 / 10.0);
  else Serial.println("ERR command (f r c s S w W d g i)");
}

void setup() {
  Serial.setTxBufferSize(8192);
  Serial.begin(115200);
  Serial.setTxTimeoutMs(50);
  delay(1500);
  Serial.println("cellular_test: raw I/Q on cellular uplink bands (GPL-3 derived from ESPARGOS/esp-sdr)");
  fenced = fenceAperture();
  nvs_flash_init();
  esp_event_loop_create_default();
  wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
  esp_wifi_init(&cfg);
  esp_wifi_set_storage(WIFI_STORAGE_RAM);
  esp_wifi_set_mode(WIFI_MODE_NULL);
  esp_wifi_start();
  esp_wifi_set_ps(WIFI_PS_NONE);
  esp_wifi_set_promiscuous(true);
  esp_wifi_set_channel(1, WIFI_SECOND_CHAN_NONE);
  prepareRx();
  Serial.printf("ready: %u MHz (%s). Commands: f r c s S w d g i\n", freqMhz, loPlan(freqMhz).alternate ? "LO divider path" : "direct");
}

void loop() {
  static char line[32]; static int n = 0;
  while (Serial.available()) {
    char c = Serial.read();
    if (c == '\n' || c == '\r') { if (n) { line[n] = 0; handle(line); } n = 0; }
    else if (n < 31) line[n++] = c;
  }
  delay(5);
}
