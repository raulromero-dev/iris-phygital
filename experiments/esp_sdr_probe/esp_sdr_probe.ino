// esp_sdr_probe: can the XIAO ESP32-S3's own radio act as a crude SDR and
// tell Wi-Fi from Bluetooth by raw I/Q, the way our sniffer and BLE scan do
// by decoding? An EXPERIMENT, separate from Phygital.ino; nothing here ships.
//
// The capture path (undocumented "dump engine" that copies the receiver's raw
// I/Q into a fixed SRAM aperture) is taken from ESPARGOS/esp-sdr,
// main/targets/esp32s3/receiver.c, GPL-3.0-or-later. This file is therefore
// GPL-3.0-or-later as well, and the product firmware must not include it.
// Simplifications versus esp-sdr: hardware AGC only (no forced gain), no
// DC recalibration, Wi-Fi channel frequencies plus a PLL offset for others.
//
// Differences from esp-sdr's own firmware: that firmware reserves the SRAM
// aperture at link time. An Arduino sketch cannot, so this one fences the
// aperture out of the heap at start-up and refuses to capture if it could not.
//
// What it does: tune, grab a burst of up to 16,380 complex samples at 16, 40
// or 80 MS/s (about 1 ms at 16 MS/s), and report what the burst contains:
// noise floor, how many energy bursts, the longest one, and the occupied
// bandwidth of the strongest from a 256-point FFT. Rule of thumb at 16 MS/s:
// Bluetooth LE = about 1 MHz wide bursts of 0.1-0.4 ms; Wi-Fi = the whole
// span lit for 0.1-2 ms; a narrow steady line = a tone or an interferer.
//
// Serial commands (115200, newline):
//   f <MHz>   tune (2402 Bluetooth adv 37, 2426 adv 38, 2480 adv 39; 2412/2437/2462 Wi-Fi 1/6/11)
//   r <code>  rate: 6 = 16 MS/s (default), 1 = 40, 0 = 80
//   c         one capture + SDR report line
//   a <ms>    capture every <ms> ms (0 stops)
//   s         sweep the six frequencies above once, one report each
//   d         dump the last capture: "DATA <n> <crc32> <us>" + n x (I, -Q) int8 (esp-sdr CAP16 framing)
//   i         info
// Board: XIAO_ESP32S3, USB CDC (hwcdc). Viewer: experiments/esp_sdr_probe/view.py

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

// ---- esp-sdr S3 constants (receiver.c, how-it-works.md)
static const uintptr_t APERTURE   = 0x3fcd0000u;   // 64 KiB: 16,380 x 32-bit I/Q words
static const uint32_t  APERTURE_B = 0x10000u;
static const uint32_t  OWNER_REG  = 0x600c101cu;   // SRAM bank owner; low nibble 4 = dump engine
static const uint32_t  CTRL_REG   = 0x60033d5cu;   // dump control: enable, rate bits, count, trigger, done
static const uint32_t  LANE_REG   = 0x60033d90u;   // which signals land in the 4 lanes (I, Q, ...)
static const uint32_t  MARKER     = 0xa5a0055au;
static const unsigned  MAX_N      = 16380;
static volatile uint32_t *const IQ = (volatile uint32_t *)APERTURE;

// PHY (libphy.a) and ROM helpers the Arduino core already links
extern "C" {
  void set_chanfreq(unsigned mhz, unsigned);
  void set_rf_freq_offset(unsigned, unsigned mhz, int offset_khz);
  void stop_tx_tone(unsigned);
  void rom_pbus_workmode(void);
  void rom_pbus_xpd_rx_on(unsigned);
  void rom_pbus_xpd_tx_off(void);
  void rom_set_rxclk_en(unsigned);
}

// ---- state
unsigned freqMhz = 2426, rateCode = 6, lastN = 0;
uint32_t lastUs = 0, autoMs = 0, lastAuto = 0;
bool fenced = false, rxReady = false;
static int8_t  iq8[2 * MAX_N];    // last capture as (I, -Q) int8, for the dump and the analysis
static float   fftRe[256], fftIm[256];

// ---- heap fence: own the aperture so the dump engine cannot land on live
// data or on the allocator's own block headers. Best case: one large block
// whose payload spans the whole aperture (no headers inside it). Otherwise
// keep the block that contains the aperture start and capture only as many
// samples as fit in its payload. Kept blocks are never freed.
unsigned maxSamples = 0;   // what the fence allows
bool fenceAperture() {
  Serial.printf("heap before fence: free %u, largest block %u\n",
                (unsigned)heap_caps_get_free_size(MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT),
                (unsigned)heap_caps_get_largest_free_block(MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT));
  static void *drop[256]; int nd = 0;
  void *best = nullptr; uint32_t bestPrefix = 0, bestSize = 0;
  const uint32_t sizes[] = {192 * 1024, 160 * 1024, 128 * 1024, 96 * 1024, 80 * 1024, 72 * 1024, 68 * 1024,
                            64 * 1024, 48 * 1024, 32 * 1024, 16 * 1024, 8 * 1024, 4 * 1024};
  for (uint32_t sz : sizes) {
    for (int tries = 0; tries < 24 && nd < 256; tries++) {
      void *p = heap_caps_malloc(sz, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);
      if (!p) break;
      uintptr_t a = (uintptr_t)p, b = a + sz;
      if (a <= APERTURE && b > APERTURE) {                      // payload contains the aperture start
        uint32_t prefix = min(b, (uintptr_t)(APERTURE + APERTURE_B)) - APERTURE;
        if (prefix > bestPrefix) { if (best) drop[nd++] = best; best = p; bestPrefix = prefix; bestSize = sz; continue; }
      }
      drop[nd++] = p;
    }
    if (bestPrefix >= APERTURE_B) break;
  }
  for (int i = 0; i < nd; i++) free(drop[i]);
  maxSamples = min((uint32_t)MAX_N, bestPrefix / 4);
  Serial.printf("fence: block of %lu B at 0x%08lx covers %lu of %lu aperture bytes -> %u samples %s\n",
                (unsigned long)bestSize, (unsigned long)(uintptr_t)best, (unsigned long)bestPrefix,
                (unsigned long)APERTURE_B, maxSamples, maxSamples >= 1024 ? "OK" : "too few, capture disabled");
  return maxSamples >= 1024;
}

// ---- receiver setup, after esp-sdr's prepare_rx() minus gain forcing and recalibration
void prepareRx() {
  bool channel = (freqMhz >= 2412 && freqMhz <= 2472 && (freqMhz - 2412) % 5 == 0) || freqMhz == 2484;
  set_chanfreq(channel ? freqMhz : 2412, 0);
  if (!channel) set_rf_freq_offset(0, freqMhz, 0);
  stop_tx_tone(1);
  rom_pbus_workmode();
  rom_pbus_xpd_tx_off();
  rom_pbus_xpd_rx_on(1);
  rom_set_rxclk_en(1);
  esp_rom_delay_us(3000);
  rxReady = true;
}

// ---- one burst into the aperture (esp-sdr capture(), hardware AGC)
bool capture(unsigned n) {
  if (!fenced) { Serial.println("ERR fence"); return false; }
  if (n > maxSamples) n = maxSamples;
  if (!rxReady) prepareRx();
  for (unsigned j = 0; j < n; j++) IQ[j] = MARKER;
  uint32_t owner = REG_READ(OWNER_REG);
  int64_t start = esp_timer_get_time();
  REG_WRITE(CTRL_REG, 0);
  REG_WRITE(LANE_REG, 0u | (1u << 6) | (2u << 12) | (3u << 18));      // lanes 0..3 = I, Q, ...
  REG_WRITE(OWNER_REG, (owner & ~15u) | 4u);                          // bank to the dump engine
  uint32_t rate_bits = rateCode == 1 ? (1u << 15) : rateCode == 6 ? (1u << 16) : 0;
  uint32_t ctrl = 0x80000000u | rate_bits | n;
  REG_WRITE(CTRL_REG, ctrl);
  REG_WRITE(CTRL_REG, ctrl | (1u << 19));                             // trigger pulse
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
    iq8[2 * j]     = (int8_t)((w >> 2) & 255);    // I, upper 8 of 10 bits
    iq8[2 * j + 1] = (int8_t)((w >> 12) & 255);   // -Q
  }
  lastN = n;
  return true;
}

// ---- analysis: bursts in time, bandwidth of the strongest by FFT
void fft256() {   // in place, radix-2, decimation in time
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

// Spur-robust analysis. The receiver has fixed lines (DC, a strong one near
// +3 MHz at 16 MS/s) that sit in every capture, so a raw "bins near the peak"
// bandwidth would measure them. Instead every 256-sample window gets a
// spectrum, the per-bin median over all windows is the baseline, and only
// power above 10x that baseline counts as signal.
static float spec[63][256];
void report() {
  const int BLK = 64, NW = 256;
  int nw = lastN / NW; if (nw > 63) nw = 63;
  for (int w = 0; w < nw; w++) {
    for (int k = 0; k < NW; k++) {
      float win = 0.5f - 0.5f * cosf(2 * M_PI * k / 255);
      fftRe[k] = iq8[2 * (w * NW + k)] * win; fftIm[k] = -iq8[2 * (w * NW + k) + 1] * win;
    }
    fft256();
    for (int k = 0; k < NW; k++) spec[w][k] = fftRe[k] * fftRe[k] + fftIm[k] * fftIm[k];
  }
  // baseline per bin = median over windows
  static float base[256], col[63];
  for (int k = 0; k < NW; k++) {
    for (int w = 0; w < nw; w++) col[w] = spec[w][k];
    std::sort(col, col + nw);
    base[k] = max(col[nw / 2], 1.0f);
  }
  // bursts in time: a window is "on" when its total power (DC and the two bins
  // beside it excluded) is more than 2x the median window power (+3 dB).
  // Chance fluctuation of a 256-sample total is a few percent, so this does
  // not trip on noise, unlike counting single bins.
  static float tot[63], srt[63];
  for (int w = 0; w < nw; w++) { float t = 0; for (int k = 2; k < NW - 1; k++) t += spec[w][k]; tot[w] = t; }
  memcpy(srt, tot, nw * sizeof(float)); std::sort(srt, srt + nw);
  float medTot = max(srt[nw / 2], 1.0f), thr = 2 * medTot;
  int bursts = 0, longest = 0, run = 0, best = -1; float exMax = 0;
  for (int w = 0; w <= nw; w++) {
    bool on = w < nw && tot[w] > thr;
    if (on) { if (!run) bursts++; run++; if (tot[w] - medTot > exMax) { exMax = tot[w] - medTot; best = w; } }
    else if (run) { if (run > longest) longest = run; run = 0; }
  }
  if (best < 0) best = 0;
  // occupied bandwidth of the strongest window: bins above 10x baseline, contiguous span around the peak
  int wide = 0;
  for (int k = 1; k < NW; k++) if (spec[best][k] > 10 * base[k]) wide++;
  float binHz = rateHz() / NW, bwKhz = wide * binHz / 1e3f;
  float usPerWin = NW * 1e6f / rateHz();
  float floorDb = 10 * log10f(medTot / NW), peakDb = 10 * log10f(max((medTot + exMax) / NW, 1.0f));
  const char *guess = bursts == 0 ? "quiet" : bwKhz < 400 ? "narrow/tone" : bwKhz <= 2500 ? "BLE-like" : "WiFi-like";
  Serial.printf("SDR,%u,%u,%.1f,%d,%.0f,%.1f,%.0f,%s\n", freqMhz, rateCode, floorDb, bursts,
                longest * usPerWin, peakDb, bwKhz, guess);
}

void dump() {
  if (!lastN) { Serial.println("ERR nodata"); return; }
  uint32_t crc = esp_rom_crc32_le(0, (const uint8_t *)iq8, 2 * lastN);
  Serial.printf("DATA %u %08lx %lu\n", lastN, (unsigned long)crc, (unsigned long)lastUs);
  Serial.write((const uint8_t *)iq8, 2 * lastN);
  Serial.println();
}

void handle(const char *line) {
  unsigned v;
  if (sscanf(line, "f %u", &v) == 1 && v >= 2300 && v <= 2600) { freqMhz = v; rxReady = false; Serial.printf("OK freq %u\n", v); }
  else if (sscanf(line, "r %u", &v) == 1 && (v == 0 || v == 1 || v == 6)) { rateCode = v; Serial.printf("OK rate %u (%.0f MS/s)\n", v, rateHz() / 1e6); }
  else if (!strcmp(line, "c")) { if (capture(MAX_N)) report(); }
  else if (sscanf(line, "a %u", &v) == 1) { autoMs = v; Serial.printf("OK auto %u ms\n", v); }
  else if (!strcmp(line, "s")) {
    const unsigned fs[] = {2402, 2412, 2426, 2437, 2462, 2480};
    for (unsigned f : fs) { freqMhz = f; rxReady = false; if (capture(MAX_N)) report(); }
  }
  else if (!strcmp(line, "d")) dump();
  else if (!strcmp(line, "i")) Serial.printf("INFO esp_sdr_probe S3 freq %u rate %u fence %d samples %u (%.0f us at this rate)\n",
                                            freqMhz, rateCode, fenced, maxSamples, maxSamples * 1e6f / rateHz());
  else Serial.println("ERR command (f r c a s d i)");
}

void setup() {
  Serial.setTxBufferSize(8192);
  Serial.begin(115200);
  Serial.setTxTimeoutMs(50);
  delay(1500);
  Serial.println("esp_sdr_probe: raw I/Q experiment (GPL-3 derived from ESPARGOS/esp-sdr)");
  fenced = fenceAperture();                   // before Wi-Fi takes its buffers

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
  Serial.printf("ready: %u MHz, %.0f MS/s. Commands: f r c a s d i\n", freqMhz, rateHz() / 1e6);
  Serial.println("report: SDR,<MHz>,<rate>,<floor dB>,<bursts>,<longest us>,<peak dB>,<bw kHz>,<guess>");
}

void loop() {
  static char line[32]; static int n = 0;
  while (Serial.available()) {
    char c = Serial.read();
    if (c == '\n' || c == '\r') { if (n) { line[n] = 0; handle(line); } n = 0; }
    else if (n < 31) line[n++] = c;
  }
  if (autoMs && millis() - lastAuto >= autoMs) { lastAuto = millis(); if (capture(MAX_N)) report(); }
  delay(5);
}
