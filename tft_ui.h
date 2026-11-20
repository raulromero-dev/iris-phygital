// Phygital: the 2.8" touch screen (Haldzemo 240x320 IPS, ILI9341V over SPI,
// FT6336G capacitive touch over I2C), added 2026-11-19. It is a second, larger
// standalone screen next to the expansion board's OLED, drawn in the app's
// language (Figma "UI Iteration · Draft v1"): cream-to-sky background, white
// cards, navy text, ember for anything alarming, risk badges, a tab bar.
//
// Included from Phygital.ino just before setup()/loop(), so every global it
// draws from (page, frame[], host, cands[], target, ...) is already declared.
// Entry points: tftSetup() once Wire is up, tftLoop(newFrame) every loop pass.
//
// Wiring (Raul, 2026-11-19), screen header -> XIAO pin on the expansion board:
//   VCC 5V · GND · LCD_CS D0 · LCD_RST D6 · LCD_RS(DC) D9 · SDI D10 · SCK D8 ·
//   LED n/c · SDO n/c · CTP_SCL D5 · CTP_RST D7 · CTP_SDA D4 · CTP_INT n/c · SD_CS n/c
// D8/D10 are the hardware SPI pins; D9 (hardware MISO, unused: the panel's
// SDO is not wired) carries DC, so SPI is started without a MISO pin. DC on
// D2 (GPIO3, the expansion board's SD-CS net) never reached the panel on the
// bench (2026-11-19: commands got through, pixel data did not); D9 works.
// The touch chip is polled over I2C (no INT line) and shares the bus with the
// OLED and the thermal camera (0x38 / 0x3C / 0x33).
#pragma once
#include <SPI.h>
#include <Adafruit_GFX.h>
#include <Adafruit_ILI9341.h>
#include <Fonts/FreeSans9pt7b.h>
#include <Fonts/FreeSansBold12pt7b.h>
#include <Fonts/FreeSansBold18pt7b.h>
#include <Fonts/FreeSansBold24pt7b.h>

// ---- pins and orientation (change here if the wiring changes)
const int8_t TFT_CS = D0, TFT_DC = D9, TFT_RST = D6;
const int8_t TOUCH_RST = D7;              // CTP_INT is not wired: the touch chip is polled
const uint8_t TOUCH_ADDR = 0x38;
const uint8_t TFT_ROTATION = 0;          // 0 = portrait with the header pins at the bottom; 2 flips it
const uint32_t TFT_SPI_HZ = 10000000;    // jumper wires + a 30 cm FPC garbled the panel at 27 MHz; retune live with TFT,<hz>
// Touch coordinates come out in the panel's own orientation; flip here if taps land mirrored.
const bool TOUCH_SWAP_XY = false, TOUCH_FLIP_X = false, TOUCH_FLIP_Y = false;

// ---- palette (RGB565 from the app's Theme.kt)
constexpr uint16_t c565(uint8_t r, uint8_t g, uint8_t b) { return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3); }
const uint16_t C_NAVY = c565(0x0E, 0x2A, 0x5A), C_EMBER = c565(0xE8, 0x43, 0x1F), C_CREAM = c565(0xFD, 0xF3, 0xEA);
const uint16_t C_MIST = c565(0xF2, 0xF7, 0xFD), C_SKY = c565(0xDC, 0xEB, 0xFB), C_SLATE = c565(0x5B, 0x6B, 0x85);
const uint16_t C_FAINT = c565(0x8A, 0x97, 0xAD), C_LINE = c565(0xD9, 0xE2, 0xEF), C_WHITE = 0xFFFF, C_BLACK = 0;
const uint16_t C_LEAF = c565(0x2D, 0xA6, 0x6B), C_AMBER = c565(0xC9, 0x8A, 0x1C), C_PEACH = c565(0xF6, 0xA7, 0x7B);
const uint16_t C_PALE_RED = c565(0xFF, 0xE0, 0xD9), C_PALE_BLUE = c565(0xE6, 0xED, 0xF7), C_PALE_AMBER = c565(0xFF, 0xF0, 0xCC);

// ---- layout (portrait, 240 x 320)
const int TW = 240, TH = 320;
const int HDR_H = 56;                   // eyebrow + title + the two icons
const int TAB_Y = 276, TAB_H = TH - TAB_Y;
const int CONTENT_Y = HDR_H, CONTENT_H = TAB_Y - HDR_H;
const int IMG_SCALE = 6, IMG_X = (TW - W * 6) / 2, IMG_Y_TFT = 70;   // thermal image 192 x 144
const char *const TAB_NAMES[] = {"Heat", "Sweep", "Locate", "Trackers"};   // page 0..3 in the app's words

// Hardware SPI by default; TFT,S switches to a bit-banged bus on the same pins (bench diagnosis)
Adafruit_ILI9341 tftHw(TFT_CS, TFT_DC, TFT_RST);
Adafruit_ILI9341 tftSw(TFT_CS, TFT_DC, MOSI, SCK, TFT_RST, -1);
Adafruit_ILI9341 *tftp = &tftHw;
#define tft (*tftp)
bool tftOk = false;
uint16_t heatLut[64];

// ---------------------------------------------------------------- helpers
// The page background: cream at the top fading to pale sky at the bottom, like the app.
uint16_t bgAt(int y) {
  float t = constrain((y - 40) / 240.0f, 0.0f, 1.0f);
  uint8_t r = 0xFD + (0xDC - 0xFD) * t, g = 0xF3 + (0xEB - 0xF3) * t, b = 0xEA + (0xFB - 0xEA) * t;
  return c565(r, g, b);
}
void clearRows(int y0, int y1) { for (int y = y0; y < y1; y++) tft.drawFastHLine(0, y, TW, bgAt(y)); }

void textAt(int x, int y, const char *s, const GFXfont *f, uint16_t color, uint8_t size = 1) {
  tft.setFont(f); tft.setTextSize(size); tft.setTextColor(color); tft.setCursor(x, y); tft.print(s);
}
int textW(const char *s, const GFXfont *f, uint8_t size = 1) {
  int16_t x, y; uint16_t w, h;
  tft.setFont(f); tft.setTextSize(size); tft.getTextBounds(s, 0, 0, &x, &y, &w, &h);
  return w;
}
// Default 6x8 font, optionally cut to a pixel width with "…"
void small(int x, int y, const char *s, uint16_t color, int maxW = TW, uint8_t size = 1) {
  char buf[40];
  int maxChars = maxW / (6 * size);
  if ((int)strlen(s) > maxChars) { snprintf(buf, sizeof(buf), "%.*s~", max(maxChars - 1, 1), s); s = buf; }
  textAt(x, y, s, NULL, color, size);
}
void pill(int x, int y, int w, int h, uint16_t fill, uint16_t edge) {
  tft.fillRoundRect(x, y, w, h, h / 2, fill);
  if (edge != fill) tft.drawRoundRect(x, y, w, h, h / 2, edge);
}
// HIGH / MEDIUM / LOW badge for a rule weight (same bands as the app's riskOf)
void badge(int xRight, int y, uint8_t weight) {
  const char *t = weight >= 70 ? "HIGH" : weight >= 50 ? "MED" : "LOW";
  uint16_t fg = weight >= 70 ? C_EMBER : weight >= 50 ? C_AMBER : C_SLATE;
  uint16_t bg = weight >= 70 ? C_PALE_RED : weight >= 50 ? C_PALE_AMBER : C_PALE_BLUE;
  int w = strlen(t) * 6 + 14;
  pill(xRight - w, y, w, 16, bg, bg);
  small(xRight - w + 7, y + 4, t, fg);
}
void card(int y, int h) { tft.fillRoundRect(8, y, TW - 16, h, 14, C_WHITE); }

// ---- icons, drawn with primitives (Lucide-like)
void icoPhone(int x, int y, uint16_t c) { tft.drawRoundRect(x, y, 10, 16, 3, c); tft.drawFastHLine(x + 3, y + 13, 4, c); }
void icoSound(int x, int y, bool on, uint16_t c) {
  tft.fillRect(x, y + 5, 4, 6, c);
  tft.fillTriangle(x + 4, y + 5, x + 9, y + 1, x + 9, y + 15, c);
  if (on) { tft.drawCircleHelper(x + 10, y + 8, 4, 0x6, c); tft.drawCircleHelper(x + 10, y + 8, 7, 0x6, c); }
  else tft.drawLine(x + 12, y + 2, x + 18, y + 14, C_EMBER);
}
void icoThermo(int x, int y, uint16_t c) { tft.fillRoundRect(x + 5, y, 6, 11, 3, c); tft.fillCircle(x + 8, y + 13, 4, c); tft.fillRect(x + 7, y + 4, 2, 7, C_WHITE); }
void icoRadar(int x, int y, uint16_t c) { tft.drawCircle(x + 8, y + 8, 8, c); tft.drawCircle(x + 8, y + 8, 3, c); tft.drawLine(x + 8, y + 8, x + 14, y + 2, c); }
void icoLocate(int x, int y, uint16_t c) {
  tft.drawCircle(x + 8, y + 8, 6, c); tft.fillCircle(x + 8, y + 8, 1, c);
  tft.drawFastVLine(x + 8, y, 3, c); tft.drawFastVLine(x + 8, y + 14, 3, c); tft.drawFastHLine(x, y + 8, 3, c); tft.drawFastHLine(x + 14, y + 8, 3, c);
}
void icoBt(int x, int y, uint16_t c) {
  tft.drawLine(x + 8, y, x + 8, y + 16, c); tft.drawLine(x + 8, y, x + 13, y + 4, c); tft.drawLine(x + 13, y + 4, x + 3, y + 12, c);
  tft.drawLine(x + 8, y + 16, x + 13, y + 12, c); tft.drawLine(x + 13, y + 12, x + 3, y + 4, c);
}
void icoWifi(int x, int y, uint16_t c) { tft.drawCircleHelper(x + 8, y + 12, 9, 0x3, c); tft.drawCircleHelper(x + 8, y + 12, 5, 0x3, c); tft.fillCircle(x + 8, y + 12, 1, c); }

// ---------------------------------------------------------------- touch (FT6336G)
bool touchPoint(int &x, int &y) {
  Wire.beginTransmission(TOUCH_ADDR); Wire.write(0x02);
  if (Wire.endTransmission(false) != 0) return false;
  if (Wire.requestFrom((uint8_t)TOUCH_ADDR, (uint8_t)5) != 5) return false;
  uint8_t n = Wire.read() & 0x0F, xh = Wire.read(), xl = Wire.read(), yh = Wire.read(), yl = Wire.read();
  if (n == 0 || n > 2) return false;
  int tx = ((xh & 0x0F) << 8) | xl, ty = ((yh & 0x0F) << 8) | yl;   // panel frame: 0..239 x 0..319
  if (TOUCH_SWAP_XY) { int t = tx; tx = ty; ty = t; }
  if (TOUCH_FLIP_X) tx = TW - 1 - tx;
  if (TOUCH_FLIP_Y) ty = TH - 1 - ty;
  x = constrain(tx, 0, TW - 1); y = constrain(ty, 0, TH - 1);
  return true;
}

// ---------------------------------------------------------------- state for partial redraws
uint8_t drawnPage = 255;
uint32_t contentSig = 0, headerSig = 0;
bool toastWasUp = false;
uint32_t lastTouchAt = 0, lastPoll = 0, lastDraw = 0;
bool touchDown = false;

uint32_t sigAdd(uint32_t h, int v) { return (h ^ (uint32_t)v) * 16777619u; }   // FNV-style mix

// ---------------------------------------------------------------- header + tabs
void drawHeader() {
  clearRows(0, HDR_H);
  bool alert = wifiAlert || tagAlert || hostVotes() >= 1;
  const char *eyebrow = phoneConnected ? "COMPANION  ·  APP LINKED" : "COMPANION  ·  STANDALONE";
  small(12, 10, eyebrow, phoneConnected ? C_LEAF : C_SLATE);
  textAt(12, 46, TAB_NAMES[page], &FreeSansBold18pt7b, C_NAVY);
  // right: verdict dot, sound, link
  tft.fillCircle(TW - 70, 40, 5, alert ? C_EMBER : C_LEAF);
  icoSound(TW - 56, 32, soundOn, C_NAVY);
  icoPhone(TW - 24, 30, phoneConnected ? C_NAVY : C_LINE);
}

void drawTabs() {
  tft.fillRect(0, TAB_Y, TW, TAB_H, C_MIST);
  tft.drawFastHLine(0, TAB_Y, TW, C_LINE);
  for (int i = 0; i < NUM_PAGES; i++) {
    int x = i * 60; bool on = i == page;
    uint16_t c = on ? C_NAVY : C_FAINT;
    if (on) pill(x + 10, TAB_Y + 4, 40, 22, C_PALE_BLUE, C_PALE_BLUE);
    int ix = x + 22, iy = TAB_Y + 7;
    if (i == 0) icoThermo(ix, iy, c); else if (i == 1) icoRadar(ix, iy, c); else if (i == 2) icoLocate(ix, iy, c); else icoBt(ix, iy, c);
    small(x + 30 - strlen(TAB_NAMES[i]) * 3, TAB_Y + 31, TAB_NAMES[i], c);
  }
}

// ---------------------------------------------------------------- pages
void heatImage() {
  float span = max(tMax - tMin, 0.1f);
  for (int y = 0; y < H; y++)
    for (int x = 0; x < W; x++) {
      int lvl = constrain((int)((frame[y * W + x] - tMin) / span * 63.99f), 0, 63);
      tft.fillRect(IMG_X + x * IMG_SCALE, IMG_Y_TFT + y * IMG_SCALE, IMG_SCALE, IMG_SCALE, heatLut[lvl]);
    }
  if (hostFresh() && host.x >= 0)
    tft.drawCircle(IMG_X + host.x * IMG_SCALE + 3, IMG_Y_TFT + host.y * IMG_SCALE + 3, 12, C_WHITE);
  else
    tft.drawRect(IMG_X + (maxIdx % W) * IMG_SCALE - 3, IMG_Y_TFT + (maxIdx / W) * IMG_SCALE - 3, 12, 12, C_WHITE);
}

void pageHeat(bool full) {
  char buf[40];
  if (full) {
    if (!thermalOk) {
      card(66, 120);
      textAt(20, 96, "No camera", &FreeSansBold12pt7b, C_NAVY);
      small(20, 110, "MLX90640 not connected. Plug it", C_SLATE);
      small(20, 122, "into a Grove I2C port; it is found", C_SLATE);
      small(20, 134, "automatically. Wi-Fi + Bluetooth run.", C_SLATE);
      return;
    }
    card(62, 164);
    heatImage();
  }
  if (!thermalOk) return;
  // temperature line inside the card (every frame), verdict pill under it (on change)
  tft.fillRect(16, 216, 208, 8, C_WHITE);
  snprintf(buf, sizeof(buf), "min %.1f   med %.1f   max %.1f", tMin, tMed, tMax);
  small(20, 216, buf, C_SLATE);
  if (!full) return;
  int v = hostVotes();
  bool board = hotCount > 0;
  const char *t = v >= 2 ? "Warm spot · strong" : v == 1 ? "Warm spot" : board ? "Hot pixels" : "Nothing warm";
  clearRows(232, 272);
  int w = textW(t, &FreeSans9pt7b) + 28;
  pill(12, 236, w, 30, v >= 1 ? C_EMBER : board ? C_PALE_AMBER : C_PALE_BLUE, v >= 1 ? C_EMBER : C_LINE);
  textAt(26, 256, t, &FreeSans9pt7b, v >= 1 ? C_WHITE : C_NAVY);
  if (hostFresh() && host.x >= 0) {
    snprintf(buf, sizeof(buf), "+%.1f C", host.dc);
    textAt(TW - 12 - textW(buf, &FreeSans9pt7b), 256, buf, &FreeSans9pt7b, C_NAVY);
  } else if (!hostFresh()) small(TW - 12 - 6 * 13, 248, "pair app: AI", C_FAINT);
}

// The candidate list the app shows: Wi-Fi vendor matches + Bluetooth trackers, ranked
int sweepRows = 0; int8_t sweepIdx[5];
void pageSweep() {
  char buf[40];
  int suspects = 0; for (int i = 0; i < candCount; i++) if (cands[i].weight >= VENDOR_ALERT_PCT) suspects++;
  bool alert = suspects > 0;
  textAt(12, 82, alert ? "Something is here" : candCount ? "Looks quiet so far" : "Listening...", &FreeSansBold12pt7b, alert ? C_EMBER : C_NAVY);
  snprintf(buf, sizeof(buf), "%d devices heard · %d lead%s · tap one to locate", devTotal, suspects, suspects == 1 ? "" : "s");
  small(12, 92, buf, C_SLATE, TW - 24);
  // suspects first, then the rest greyed, five rows
  sweepRows = 0;
  for (int pass = 0; pass < 2 && sweepRows < 5; pass++)
    for (int i = 0; i < candCount && sweepRows < 5; i++)
      if ((cands[i].weight >= VENDOR_ALERT_PCT) == (pass == 0)) sweepIdx[sweepRows++] = i;
  if (sweepRows == 0) {
    card(108, 60);
    small(20, 124, "Nothing heard yet. Hold the", C_SLATE); small(20, 136, "companion at chest height.", C_SLATE);
    return;
  }
  card(106, sweepRows * 32 + 8);
  for (int r = 0; r < sweepRows; r++) {
    const Cand &c = cands[sweepIdx[r]];
    int y = 110 + r * 32; bool lead = c.weight >= VENDOR_ALERT_PCT;
    if (r) tft.drawFastHLine(20, y - 2, TW - 40, C_LINE);
    uint16_t ic = lead && c.weight >= 70 ? C_EMBER : lead ? C_NAVY : C_FAINT;
    if (c.radio == 'W') icoWifi(18, y + 4, ic); else icoBt(18, y + 4, ic);
    small(42, y + 5, c.name, lead ? C_NAVY : C_FAINT, 120);
    snprintf(buf, sizeof(buf), "%s · %d dBm", c.radio == 'W' ? "Wi-Fi" : "Bluetooth", c.rssi);
    small(42, y + 16, buf, C_FAINT, 120);
    if (lead) badge(TW - 20, y + 6, c.weight);
    else { snprintf(buf, sizeof(buf), "%d", c.weight); small(TW - 20 - strlen(buf) * 6, y + 10, buf, C_FAINT); }
  }
}

void ringArc(int cx, int cy, int r, float pct, uint16_t c) {
  for (int a = -90; a < -90 + (int)(360 * pct); a += 3) {
    float t = a * DEG_TO_RAD;
    tft.fillCircle(cx + r * cosf(t), cy + r * sinf(t), 4, c);
  }
}

void pageLocate() {
  char buf[40];
  float r, w, b; bool ws, bs;
  bool seen = getTarget(r, w, b, ws, bs);
  snprintf(buf, sizeof(buf), "%s TARGET", MODE_NAMES[target.mode]);
  for (char *p = buf; *p; p++) *p = toupper(*p);
  small(12, 64, buf, C_SLATE);
  if (!target.has) {
    textAt(12, 92, target.mode == TM_NONE ? "No target set" : "No suspect yet", &FreeSansBold12pt7b, C_NAVY);
    small(12, 104, "Tap a signal on Sweep, or NEXT below.", C_SLATE);
  } else {
    snprintf(buf, sizeof(buf), "%.22s", target.name);
    textAt(12, 100, buf, &FreeSans9pt7b, C_NAVY);
  }
  // ring gauge
  int cx = TW / 2, cy = 170, rad = 54;
  float pct = seen ? constrain((r - RSSI_FAR) / (float)(RSSI_CLOSE - RSSI_FAR), 0.0f, 1.0f) : 0;
  bool close = seen && r > -55;
  ringArc(cx, cy, rad, 1.0f, C_LINE);
  if (pct > 0) ringArc(cx, cy, rad, pct, close ? C_EMBER : C_NAVY);
  if (seen) snprintf(buf, sizeof(buf), "%d", (int)lroundf(r)); else strcpy(buf, "...");
  textAt(cx - textW(buf, &FreeSansBold24pt7b) / 2, cy + 12, buf, &FreeSansBold24pt7b, close ? C_EMBER : C_NAVY);
  small(cx - 9, cy + 20, "dBm", C_FAINT);
  const char *lab = !target.has ? "" : seen ? proximityLabel(r) : "not heard (5 s): move slowly";
  small(cx - strlen(lab) * 3, cy + rad + 12, lab, close ? C_EMBER : C_NAVY);
  if (ws) snprintf(buf, sizeof(buf), "W %d", (int)lroundf(w)); else strcpy(buf, "W --");
  small(12, 120, buf, C_SLATE);
  if (bs) snprintf(buf, sizeof(buf), "B %d", (int)lroundf(b)); else strcpy(buf, "B --");
  small(TW - 12 - 6 * strlen(buf), 120, buf, C_SLATE);
  // buttons
  pill(12, 240, 130, 30, C_NAVY, C_NAVY); small(12 + 65 - 33, 251, "NEXT TARGET", C_WHITE);
  pill(152, 240, 76, 30, C_WHITE, C_LINE); small(152 + 38 - 12, 251, "AUTO", target.mode == TM_AUTO ? C_FAINT : C_NAVY);
}

Tag tftTags[SHOW_TAG]; int tftTagCount = 0;
void pageTrackers() {
  char buf[40];
  tftTagCount = tagSnapshot(tftTags, SHOW_TAG);
  int away = 0; for (int i = 0; i < tftTagCount; i++) if (tagSuspect(tftTags[i])) away++;
  textAt(12, 82, away ? "A tracker is here" : tftTagCount ? "Only tags with their owners" : "No trackers heard", &FreeSansBold12pt7b, away ? C_EMBER : C_NAVY);
  snprintf(buf, sizeof(buf), "%d in the last minute · %d away from owner", tftTagCount, away);
  small(12, 92, buf, C_SLATE, TW - 24);
  if (tftTagCount == 0) {
    card(108, 60);
    small(20, 124, "AirTag, SmartTag, Tile, Chipolo...", C_SLATE); small(20, 136, "A tag away from its owner is a lead.", C_SLATE);
    return;
  }
  int n = min(tftTagCount, 5);
  card(106, n * 32 + 8);
  for (int i = 0; i < n; i++) {
    const Tag &t = tftTags[i]; int y = 110 + i * 32; bool sus = tagSuspect(t);
    if (i) tft.drawFastHLine(20, y - 2, TW - 40, C_LINE);
    icoBt(18, y + 4, sus ? C_EMBER : C_FAINT);
    small(42, y + 5, TAG_NAMES[t.kind], sus ? C_NAVY : C_FAINT, 120);
    snprintf(buf, sizeof(buf), "%s · %d dBm · %lus", STATE_NAMES[t.state], t.rssi, (unsigned long)((millis() - t.lastSeen) / 1000));
    small(42, y + 16, buf, C_FAINT, 120);
    badge(TW - 20, y + 6, tagWeight(t));
  }
}

// ---------------------------------------------------------------- toast
void drawToast() {
  bool up = toastAt && millis() - toastAt < TOAST_MS;
  if (up) {
    int w = textW(toastMsg, &FreeSansBold12pt7b) + 36;
    pill((TW - w) / 2, 140, w, 40, C_NAVY, C_NAVY);
    textAt((TW - w) / 2 + 18, 167, toastMsg, &FreeSansBold12pt7b, C_WHITE);
  }
  if (toastWasUp && !up) contentSig = 0;   // it covered the content: redraw underneath
  toastWasUp = up;
}

// ---------------------------------------------------------------- redraw policy
uint32_t contentSignature() {
  uint32_t h = 2166136261u;
  h = sigAdd(h, page);
  switch (page) {
    case 0: h = sigAdd(h, thermalOk); h = sigAdd(h, hostVotes()); h = sigAdd(h, hotCount > 0); h = sigAdd(h, hostFresh()); break;
    case 1: h = sigAdd(h, candCount); h = sigAdd(h, devTotal);
            for (int i = 0; i < candCount && i < 5; i++) { h = sigAdd(h, cands[i].weight); h = sigAdd(h, cands[i].rssi); h = sigAdd(h, cands[i].mac[5]); } break;
    case 2: { float r, w, b; bool ws, bs; bool seen = getTarget(r, w, b, ws, bs);
            h = sigAdd(h, target.has); h = sigAdd(h, target.mode); h = sigAdd(h, seen); h = sigAdd(h, seen ? (int)lroundf(r) : 0);
            h = sigAdd(h, ws ? (int)lroundf(w) : -1); h = sigAdd(h, bs ? (int)lroundf(b) : -1); h = sigAdd(h, target.mac[5]); } break;
    default: { Tag l[SHOW_TAG]; int n = tagSnapshot(l, SHOW_TAG); h = sigAdd(h, n);
            for (int i = 0; i < n && i < 5; i++) { h = sigAdd(h, l[i].kind); h = sigAdd(h, l[i].state); h = sigAdd(h, l[i].rssi / 3); } } break;
  }
  return h;
}

void drawContent() {
  clearRows(CONTENT_Y, TAB_Y);
  switch (page) {
    case 0: pageHeat(true); break;
    case 1: pageSweep(); break;
    case 2: pageLocate(); break;
    default: pageTrackers(); break;
  }
}

// ---------------------------------------------------------------- touch handling
void tftTap(int x, int y) {
  if (y >= TAB_Y) {                                   // tab bar: switch page (same as PAGE,n / the button)
    int p = constrain(x / 60, 0, NUM_PAGES - 1);
    if (p != page) { page = p; Serial.printf("TOUCH tab -> page %s\n", PAGE_NAMES[page]); }
    return;
  }
  if (y < HDR_H && x >= TW - 64 && x < TW - 32) {     // header: sound icon
    soundOn = !soundOn; showToast(soundOn ? "SOUND ON" : "SOUND OFF");
    if (soundOn) tone(BUZZER_PIN, 2000, 40);
    Serial.printf("TOUCH sound -> %s\n", soundOn ? "on" : "off");
    return;
  }
  if (page == 1 && y >= 110 && y < 110 + sweepRows * 32) {   // sweep row: locate it
    int r = (y - 110) / 32, i = sweepIdx[r];
    if (i < candCount) {
      setTarget(cands[i].mac, cands[i].name, TM_FIXED, i);
      page = 2; showToast(cands[i].name);
      Serial.printf("TOUCH sweep row %d -> TARGET %s\n", r, cands[i].name);
    }
    return;
  }
  if (page == 3 && y >= 110 && y < 110 + min(tftTagCount, 5) * 32) {   // tracker row: locate it
    const Tag &t = tftTags[(y - 110) / 32];
    setTarget(t.mac, TAG_NAMES[t.kind], TM_FIXED, -1);
    page = 2; showToast(TAG_NAMES[t.kind]);
    Serial.printf("TOUCH tracker -> TARGET %s\n", TAG_NAMES[t.kind]);
    return;
  }
  if (page == 2 && y >= 236 && y < 274) {             // locate buttons
    if (x < 146) { nextTarget = true; Serial.println("TOUCH next target"); }
    else { target.mode = TM_AUTO; target.has = false; showToast("AUTO"); Serial.println("TOUCH auto target"); }
    return;
  }
  if (page == 2) { nextTarget = true; return; }        // anywhere else on locate: next target, like the button hold
}

void tftPollTouch() {
  uint32_t now = millis();
  if (now - lastPoll < 40) return;
  lastPoll = now;
  int x, y;
  bool down = touchPoint(x, y);
  if (down && !touchDown && now - lastTouchAt > 250) { lastTouchAt = now; tftTap(x, y); contentSig = 0; }
  touchDown = down;
}

// ---------------------------------------------------------------- serial tuning
// TFT,<hz>  SPI clock (e.g. TFT,4000000) · TFT,R,<0-3> rotation · TFT,I re-run the panel init
// TFT,T test pattern (red / green / blue bands + big text) · TFT,S bit-banged SPI · TFT,H hardware SPI
// All force a full redraw, so a flaky harness can be diagnosed without reflashing.
uint8_t tftRotation = TFT_ROTATION;
bool tftPaused = false;   // TFT,P: stop the UI redraws (bench: does a test pattern survive on its own?)
void tftTestPattern() {
  tft.fillRect(0, 0, TW, 100, c565(255, 0, 0)); tft.fillRect(0, 100, TW, 100, c565(0, 255, 0)); tft.fillRect(0, 200, TW, 120, c565(0, 0, 255));
  tft.drawRect(0, 0, TW, TH, C_WHITE); tft.drawRect(4, 4, TW - 8, TH - 8, C_BLACK);
  textAt(20, 70, "TOP", &FreeSansBold24pt7b, C_WHITE); textAt(20, 170, "phygital", &FreeSansBold24pt7b, C_BLACK);
  textAt(20, 270, "BOTTOM", &FreeSansBold24pt7b, C_WHITE);
  Serial.println("TFT test pattern: red TOP, green phygital, blue BOTTOM");
}
void tftCommand(const char *arg) {
  if (arg[0] == 'R' && arg[1] == ',') { tftRotation = constrain(atoi(arg + 2), 0, 3); tft.setRotation(tftRotation); Serial.printf("TFT rotation %d\n", tftRotation); }
  else if (arg[0] == 'I') { tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); Serial.println("TFT re-init"); }
  else if (arg[0] == 'T') { tftTestPattern(); return; }
  else if (arg[0] == 'P') { tftPaused = !tftPaused; Serial.printf("TFT ui %s\n", tftPaused ? "paused" : "running"); return; }
  else if (arg[0] == 'V') { static bool inv = false; inv = !inv; tft.invertDisplay(inv); Serial.printf("TFT invert %d\n", inv); return; }
  else if (arg[0] == 'S') { tftp = &tftSw; tft.begin(); tft.setRotation(tftRotation); Serial.println("TFT software SPI"); }
  else if (arg[0] == 'H') { tftp = &tftHw; tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); Serial.println("TFT hardware SPI"); }
  else { long hz = atol(arg); if (hz >= 1000000) { tft.setSPISpeed(hz); Serial.printf("TFT spi %ld Hz\n", hz); } }
  tft.fillScreen(C_CREAM);
  drawnPage = 255; headerSig = 0; contentSig = 0;
}

// ---------------------------------------------------------------- entry points
void tftSetup() {
  // touch controller reset, then the panel; SPI without MISO (D9 is the DC line)
  pinMode(TOUCH_RST, OUTPUT); digitalWrite(TOUCH_RST, LOW); delay(10); digitalWrite(TOUCH_RST, HIGH);
  SPI.begin(SCK, -1, MOSI, -1);
  tft.begin(TFT_SPI_HZ);
  tft.setRotation(TFT_ROTATION);
  tft.fillScreen(C_CREAM);
  for (int i = 0; i < 64; i++) {   // inferno-like ramp, the app's STOPS
    static const uint8_t st[5][3] = {{0x1B, 0x0C, 0x41}, {0x78, 0x1C, 0x6D}, {0xCF, 0x44, 0x46}, {0xF9, 0x9E, 0x1B}, {0xFC, 0xFF, 0xA4}};
    float v = i / 63.0f * 4; int k = min((int)v, 3); float t = v - k;
    heatLut[i] = c565(st[k][0] + (st[k + 1][0] - st[k][0]) * t, st[k][1] + (st[k + 1][1] - st[k][1]) * t, st[k][2] + (st[k + 1][2] - st[k][2]) * t);
  }
  delay(200);                                        // FT6336 needs ~200 ms after reset before it answers
  Wire.beginTransmission(TOUCH_ADDR);
  bool touchOk = Wire.endTransmission() == 0;
  if (touchOk) { Wire.beginTransmission(TOUCH_ADDR); Wire.write(0xA4); Wire.write(0x00); Wire.endTransmission(); }   // polling mode
  tftOk = true;
  Serial.printf("TFT started (ILI9341 %d x %d), touch %s at 0x%02X\n", TW, TH, touchOk ? "found" : "NOT found", TOUCH_ADDR);
  // splash in the app's words
  textAt(24, 150, "phygital", &FreeSansBold24pt7b, C_NAVY);
  small(24, 166, "COMPANION  ·  LISTENING, NEVER JOINING", C_SLATE);
}

void tftLoop(bool newFrame) {
  if (!tftOk) return;
  tftPollTouch();
  if (tftPaused) return;
  uint32_t now = millis();
  bool full = drawnPage != page;
  uint32_t hs = sigAdd(sigAdd(sigAdd(sigAdd(2166136261u, page), soundOn), phoneConnected), (wifiAlert || tagAlert || hostVotes() >= 1));
  if (full || hs != headerSig) { drawHeader(); headerSig = hs; }
  if (full) { drawTabs(); drawContent(); contentSig = contentSignature(); drawnPage = page; lastDraw = now; drawToast(); return; }
  if (now - lastDraw >= 200) {
    lastDraw = now;
    uint32_t cs = contentSignature();
    if (cs != contentSig) { drawContent(); contentSig = cs; }
  }
  if (page == 0 && thermalOk && newFrame && !toastWasUp) { heatImage(); pageHeat(false); }   // image + temps only
  drawToast();
}
