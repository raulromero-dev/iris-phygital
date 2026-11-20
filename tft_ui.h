// Phygital: the 2.8" touch screen (Haldzemo 240x320 IPS, ILI9341V over SPI,
// FT6336G capacitive touch over I2C), added 2026-11-19. It is the device's main
// standalone screen next to the expansion board's OLED, drawn in the app's
// language (Figma "UI Iteration - Draft v1"): an ember glow top-left fading to
// pale sky, frosted white cards, navy text, ember for anything alarming, risk
// badges, a tab bar, the signal radar.
//
// Everything is drawn into a full-screen canvas in PSRAM and pushed to the panel
// as finished rectangles, so the user never sees a clear-then-repaint flicker.
// Build with PSRAM=opi in the FQBN (CLAUDE.md); without PSRAM the screen stays off.
//
// Included from Phygital.ino just before setup()/loop(), so every global it
// draws from (page, frame[], host, cands[], target, ...) is already declared.
// Entry points: tftSetup() once Wire is up, tftLoop(newFrame) every loop pass,
// tftCommand() for the TFT,… bench commands.
//
// Wiring (Raul, 2026-11-19), screen header -> XIAO pin on the expansion board:
//   VCC 5V - GND - LCD_CS D0 - LCD_RST D6 - LCD_RS(DC) D9 - SDI D10 - SCK D8 -
//   LED n/c - SDO n/c - CTP_SCL D5 - CTP_RST D7 - CTP_SDA D4 - CTP_INT n/c - SD_CS n/c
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
#include <Fonts/FreeSansBold9pt7b.h>
#include <Fonts/FreeSansBold12pt7b.h>
#include <Fonts/FreeSansBold18pt7b.h>
#include <Fonts/FreeSansBold24pt7b.h>

// ---- pins and orientation (change here if the wiring changes)
const int8_t TFT_CS = D0, TFT_DC = D9, TFT_RST = D6;
const int8_t TOUCH_RST = D7;              // CTP_INT is not wired: the touch chip is polled
const uint8_t TOUCH_ADDR = 0x38;
const uint8_t TFT_ROTATION = 0;          // 0 = portrait, header pins at the bottom; 2 flips it
const uint32_t TFT_SPI_HZ = 40000000;    // clean on the bench harness at 40 MHz (2026-11-19); TFT,<hz> retunes live
// Touch coordinates come out in the panel's own orientation; flip here if taps land mirrored.
const bool TOUCH_SWAP_XY = false, TOUCH_FLIP_X = false, TOUCH_FLIP_Y = false;

// ---- palette (RGB565 from the app's Theme.kt)
constexpr uint16_t c565(uint8_t r, uint8_t g, uint8_t b) { return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3); }
const uint16_t C_NAVY = c565(0x0E, 0x2A, 0x5A), C_EMBER = c565(0xE8, 0x43, 0x1F), C_CREAM = c565(0xFD, 0xF3, 0xEA);
const uint16_t C_MIST = c565(0xF2, 0xF7, 0xFD), C_SKY = c565(0xDC, 0xEB, 0xFB), C_SLATE = c565(0x5B, 0x6B, 0x85);
const uint16_t C_FAINT = c565(0x8A, 0x97, 0xAD), C_LINE = c565(0xD9, 0xE2, 0xEF), C_WHITE = 0xFFFF, C_BLACK = 0;
const uint16_t C_LEAF = c565(0x2D, 0xA6, 0x6B), C_AMBER = c565(0xC9, 0x8A, 0x1C), C_SKYBLUE = c565(0x2E, 0x7B, 0xE6);
const uint16_t C_PALE_RED = c565(0xFF, 0xE0, 0xD9), C_PALE_BLUE = c565(0xE6, 0xED, 0xF7), C_PALE_AMBER = c565(0xFF, 0xF0, 0xCC);

// ---- layout (portrait, 240 x 320)
const int TW = 240, TH = 320;
const int HDR_H = 60;
const int TAB_Y = 276, TAB_H = TH - TAB_Y;
const int IMG_SCALE = 6, IMG_X = (TW - W * 6) / 2, IMG_Y_TFT = 72;   // thermal image 192 x 144
const char *const TAB_NAMES[] = {"Heat", "Sweep", "Locate", "Trackers"};   // page 0..3 in the app's words

// ---------------------------------------------------------------- canvas in PSRAM
class Canvas : public GFXcanvas16 {
 public:
  Canvas(uint16_t w, uint16_t h) : GFXcanvas16(w, h, false) {}
  bool alloc() { buffer = (uint16_t *)ps_malloc((size_t)WIDTH * HEIGHT * 2); return buffer != NULL; }   // PSRAM, in tftSetup()
  uint16_t *buf() { return buffer; }
};
Canvas cv(TW, TH);
uint16_t *bgQuiet = NULL, *bgAlert = NULL;   // the gradient pages, rendered once

Adafruit_ILI9341 tftHw(TFT_CS, TFT_DC, TFT_RST);
Adafruit_ILI9341 tftSw(TFT_CS, TFT_DC, MOSI, SCK, TFT_RST, -1);   // TFT,S: bit-banged bus (bench only)
Adafruit_ILI9341 *tftp = &tftHw;
#define tft (*tftp)
bool tftOk = false;
uint16_t heatLut[64];

// ---------------------------------------------------------------- colour helpers
inline void unpack(uint16_t c, int &r, int &g, int &b) { r = (c >> 8) & 0xF8; g = (c >> 3) & 0xFC; b = (c << 3) & 0xF8; }
inline uint16_t mix(uint16_t a, uint16_t b, float t) {
  int ar, ag, ab, br, bg, bb; unpack(a, ar, ag, ab); unpack(b, br, bg, bb);
  return c565(ar + (br - ar) * t, ag + (bg - ag) * t, ab + (bb - ab) * t);
}
inline uint16_t &px(int x, int y) { return cv.buf()[y * TW + x]; }

// The app's Backdrop: vertical cream -> mist -> sky, an ember glow top-left (stronger
// when something was found), a sky glow bottom-right.
void renderBackground(uint16_t *out, bool alert) {
  const float wx = TW * 0.10f, wy = TH * 0.02f, wr = TW * 1.05f, cx = TW * 0.95f, cy = TH * 1.02f, cr = TW * 0.9f;
  const uint16_t peach = c565(0xF6, 0xA7, 0x7B);
  for (int y = 0; y < TH; y++) {
    float t = y / (float)(TH - 1);
    uint16_t base = t < 0.5f ? mix(C_CREAM, C_MIST, t * 2) : mix(C_MIST, C_SKY, (t - 0.5f) * 2);
    for (int x = 0; x < TW; x++) {
      uint16_t c = base;
      float dw = sqrtf((x - wx) * (x - wx) + (y - wy) * (y - wy)) / wr;
      if (dw < 1) {   // ember core fading through peach to nothing
        float a = (1 - dw); a = a * a * (alert ? 0.95f : 0.62f);
        uint16_t glow = dw < 0.45f ? mix(C_EMBER, peach, dw / 0.45f) : peach;
        c = mix(c, glow, a);
      }
      float dc = sqrtf((x - cx) * (x - cx) + (y - cy) * (y - cy)) / cr;
      if (dc < 1) c = mix(c, C_SKYBLUE, (1 - dc) * (1 - dc) * 0.38f);
      out[y * TW + x] = c;
    }
  }
}

// Frosted card: 85 % white over whatever is behind it, rounded corners
void glass(int x, int y, int w, int h, int r = 14, float a = 0.85f, uint16_t tint = C_WHITE) {
  for (int j = 0; j < h; j++)
    for (int i = 0; i < w; i++) {
      int dx = i < r ? r - i : i >= w - r ? i - (w - r - 1) : 0;
      int dy = j < r ? r - j : j >= h - r ? j - (h - r - 1) : 0;
      if (dx && dy && dx * dx + dy * dy > r * r) continue;
      uint16_t &p = px(x + i, y + j);
      p = mix(p, tint, a);
    }
}

void textAt(int x, int y, const char *s, const GFXfont *f, uint16_t color, uint8_t size = 1) {
  cv.setFont(f); cv.setTextSize(size); cv.setTextColor(color); cv.setCursor(x, y); cv.print(s);
}
int textW(const char *s, const GFXfont *f, uint8_t size = 1) {
  int16_t x, y; uint16_t w, h;
  cv.setFont(f); cv.setTextSize(size); cv.getTextBounds(s, 0, 0, &x, &y, &w, &h);
  return w;
}
// Default 6x8 font, cut to a pixel width with "…" when needed
void small(int x, int y, const char *s, uint16_t color, int maxW = TW, uint8_t size = 1) {
  char buf[40];
  int maxChars = maxW / (6 * size);
  if ((int)strlen(s) > maxChars) { snprintf(buf, sizeof(buf), "%.*s~", max(maxChars - 1, 1), s); s = buf; }
  textAt(x, y, s, NULL, color, size);
}
// Spaced capitals, the app's eyebrow labels
void eyebrow(int x, int y, const char *s, uint16_t color) {
  char up[40]; int n = 0;
  for (const char *p = s; *p && n < 38; p++) up[n++] = toupper(*p);
  up[n] = 0;
  cv.setFont(NULL); cv.setTextSize(1); cv.setTextColor(color);
  for (int i = 0; i < n; i++) { cv.setCursor(x + i * 7, y); cv.write(up[i]); }
}
void pill(int x, int y, int w, int h, uint16_t fill, uint16_t edge = 0xFFFF) {
  cv.fillRoundRect(x, y, w, h, h / 2, fill);
  if (edge != 0xFFFF) cv.drawRoundRect(x, y, w, h, h / 2, edge);
}
// HIGH / MED / LOW badge for a rule weight (same bands as the app's riskOf)
void badge(int xRight, int y, uint8_t weight) {
  const char *t = weight >= 70 ? "HIGH" : weight >= 50 ? "MED" : "LOW";
  uint16_t fg = weight >= 70 ? C_EMBER : weight >= 50 ? C_AMBER : C_SLATE;
  uint16_t bg = weight >= 70 ? C_PALE_RED : weight >= 50 ? C_PALE_AMBER : C_PALE_BLUE;
  int w = strlen(t) * 6 + 16;
  pill(xRight - w, y, w, 18, bg);
  small(xRight - w + 8, y + 5, t, fg);
}

// ---- icons, drawn with primitives (Lucide-like)
void icoPhone(int x, int y, uint16_t c) { cv.drawRoundRect(x, y, 10, 16, 3, c); cv.drawFastHLine(x + 3, y + 13, 4, c); }
void icoSound(int x, int y, bool on, uint16_t c) {
  cv.fillRect(x, y + 5, 4, 6, c);
  cv.fillTriangle(x + 4, y + 5, x + 9, y + 1, x + 9, y + 15, c);
  if (on) { cv.drawCircleHelper(x + 10, y + 8, 4, 0x6, c); cv.drawCircleHelper(x + 10, y + 8, 7, 0x6, c); }
  else { cv.drawLine(x + 12, y + 2, x + 18, y + 14, C_EMBER); cv.drawLine(x + 13, y + 2, x + 19, y + 14, C_EMBER); }
}
void icoThermo(int x, int y, uint16_t c) { cv.fillRoundRect(x + 5, y, 6, 11, 3, c); cv.fillCircle(x + 8, y + 13, 4, c); cv.fillRect(x + 7, y + 4, 2, 7, C_WHITE); }
void icoRadar(int x, int y, uint16_t c) { cv.drawCircle(x + 8, y + 8, 8, c); cv.drawCircle(x + 8, y + 8, 3, c); cv.drawLine(x + 8, y + 8, x + 14, y + 2, c); }
void icoLocate(int x, int y, uint16_t c) {
  cv.drawCircle(x + 8, y + 8, 6, c); cv.fillCircle(x + 8, y + 8, 1, c);
  cv.drawFastVLine(x + 8, y, 3, c); cv.drawFastVLine(x + 8, y + 14, 3, c); cv.drawFastHLine(x, y + 8, 3, c); cv.drawFastHLine(x + 14, y + 8, 3, c);
}
void icoBt(int x, int y, uint16_t c) {
  cv.drawLine(x + 8, y, x + 8, y + 16, c); cv.drawLine(x + 8, y, x + 13, y + 4, c); cv.drawLine(x + 13, y + 4, x + 3, y + 12, c);
  cv.drawLine(x + 8, y + 16, x + 13, y + 12, c); cv.drawLine(x + 13, y + 12, x + 3, y + 4, c);
}
void icoWifi(int x, int y, uint16_t c) { cv.drawCircleHelper(x + 8, y + 12, 9, 0x3, c); cv.drawCircleHelper(x + 8, y + 12, 5, 0x3, c); cv.fillCircle(x + 8, y + 12, 1, c); }
void chevron(int x, int y, uint16_t c) { cv.drawLine(x, y, x + 4, y + 4, c); cv.drawLine(x + 4, y + 4, x, y + 8, c); cv.drawLine(x + 1, y, x + 5, y + 4, c); cv.drawLine(x + 5, y + 4, x + 1, y + 8, c); }
void iconCircle(int cx, int cy, uint16_t bg, char kind, uint16_t fg) {
  cv.fillCircle(cx, cy, 13, bg);
  if (kind == 'W') icoWifi(cx - 8, cy - 8, fg); else icoBt(cx - 8, cy - 8, fg);
}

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

// ---------------------------------------------------------------- state
uint8_t drawnPage = 255;
uint32_t contentSig = 0, headerSig = 0;
bool toastWasUp = false;
uint32_t lastTouchAt = 0, lastPoll = 0, lastDraw = 0;
bool touchDown = false;
bool tftPaused = false;
uint8_t tftRotation = TFT_ROTATION;
uint32_t sigAdd(uint32_t h, int v) { return (h ^ (uint32_t)v) * 16777619u; }   // FNV-style mix

// Push a rectangle of the canvas to the panel
void push(int x, int y, int w, int h) {
  tft.startWrite();
  tft.setAddrWindow(x, y, w, h);
  for (int row = 0; row < h; row++) tft.writePixels(cv.buf() + (y + row) * TW + x, w, true, false);
  tft.endWrite();
}
void beginFrame(bool alert) { memcpy(cv.buf(), alert ? bgAlert : bgQuiet, (size_t)TW * TH * 2); }

// ---------------------------------------------------------------- header + tabs
void renderHeader() {
  bool alert = wifiAlert || tagAlert || hostVotes() >= 1;
  const char *eb = phoneConnected ? "Scanning - app linked" : "Scanning Wi-Fi + BLE";
  cv.fillCircle(16, 17, 3, phoneConnected ? C_LEAF : C_SKYBLUE);
  eyebrow(24, 13, eb, phoneConnected ? C_LEAF : C_SKYBLUE);
  textAt(12, 48, TAB_NAMES[page], &FreeSansBold18pt7b, C_NAVY);
  // right: a glass chip with the verdict dot and the phone glyph, then the speaker
  int cx = TW - 12 - 62;
  glass(cx, 28, 62, 26, 13, 0.8f);
  cv.fillCircle(cx + 13, 41, 4, alert ? C_EMBER : C_LEAF);
  icoPhone(cx + 24, 33, phoneConnected ? C_NAVY : C_FAINT);
  icoSound(cx + 40, 33, soundOn, C_NAVY);
}

void renderTabs() {
  cv.fillRect(0, TAB_Y, TW, TAB_H, C_MIST);
  cv.drawFastHLine(0, TAB_Y, TW, C_LINE);
  for (int i = 0; i < NUM_PAGES; i++) {
    int x = i * 60; bool on = i == page;
    uint16_t c = on ? C_NAVY : C_FAINT;
    if (on) pill(x + 9, TAB_Y + 5, 42, 24, C_PALE_BLUE);
    int ix = x + 22, iy = TAB_Y + 9;
    if (i == 0) icoThermo(ix, iy, c); else if (i == 1) icoRadar(ix, iy, c); else if (i == 2) icoLocate(ix, iy, c); else icoBt(ix, iy, c);
    small(x + 30 - strlen(TAB_NAMES[i]) * 3, TAB_Y + 33, TAB_NAMES[i], c);
  }
}

// ---------------------------------------------------------------- heat
void renderHeatImage() {
  float span = max(tMax - tMin, 0.1f);
  for (int y = 0; y < H; y++)
    for (int x = 0; x < W; x++) {
      int lvl = constrain((int)((frame[y * W + x] - tMin) / span * 63.99f), 0, 63);
      cv.fillRect(IMG_X + x * IMG_SCALE, IMG_Y_TFT + y * IMG_SCALE, IMG_SCALE, IMG_SCALE, heatLut[lvl]);
    }
  if (hostFresh() && host.x >= 0) {
    cv.drawCircle(IMG_X + host.x * IMG_SCALE + 3, IMG_Y_TFT + host.y * IMG_SCALE + 3, 13, C_WHITE);
    cv.drawCircle(IMG_X + host.x * IMG_SCALE + 3, IMG_Y_TFT + host.y * IMG_SCALE + 3, 12, C_WHITE);
  } else
    cv.drawRect(IMG_X + (maxIdx % W) * IMG_SCALE - 3, IMG_Y_TFT + (maxIdx / W) * IMG_SCALE - 3, 12, 12, C_WHITE);
  // temperatures under the image, inside the card
  char buf[40];
  cv.fillRect(16, 220, 208, 10, C_WHITE);
  snprintf(buf, sizeof(buf), "min %.1f    med %.1f    max %.1f", tMin, tMed, tMax);
  small(TW / 2 - strlen(buf) * 3, 221, buf, C_SLATE);
}

void renderHeat() {
  char buf[40];
  if (!thermalOk) {
    glass(8, 66, TW - 16, 110);
    textAt(20, 96, "No camera", &FreeSansBold12pt7b, C_NAVY);
    small(20, 110, "MLX90640 not connected. Plug it", C_SLATE);
    small(20, 122, "into a Grove I2C port; it is found", C_SLATE);
    small(20, 134, "automatically. Wi-Fi + Bluetooth run.", C_SLATE);
    return;
  }
  glass(8, 64, TW - 16, 170);
  renderHeatImage();
  int v = hostVotes();
  bool board = hotCount > 0;
  const char *t = v >= 2 ? "Warm spot - strong" : v == 1 ? "Warm spot" : board ? "Hot pixels" : "Nothing warm";
  int w = textW(t, &FreeSans9pt7b) + 30;
  pill(12, 240, w, 30, v >= 1 ? C_EMBER : board ? C_PALE_AMBER : C_PALE_BLUE);
  textAt(27, 260, t, &FreeSans9pt7b, v >= 1 ? C_WHITE : C_NAVY);
  if (hostFresh() && host.x >= 0) {
    snprintf(buf, sizeof(buf), "+%.1f C", host.dc);
    textAt(TW - 12 - textW(buf, &FreeSansBold9pt7b), 260, buf, &FreeSansBold9pt7b, C_NAVY);
  } else if (!hostFresh()) small(TW - 12 - 6 * 10, 252, "app: AI", C_FAINT);
}

// ---------------------------------------------------------------- sweep (the app's radar + list)
int sweepRows = 0; int8_t sweepIdx[5];
const int SWEEP_ROW_Y = 206, SWEEP_ROW_H = 32;

// Dark disc, rings, the facing cone, the "you" arrow; a dot per signal whose distance from
// the centre follows RSSI (angles are spread evenly and mean nothing: no bearing on the board)
void radar(int cx, int cy, int R, bool alert) {
  const uint16_t inner = c565(0x5A, 0x47, 0x45), outer = c565(0x2E, 0x26, 0x26);
  for (int y = -R; y <= R; y++)
    for (int x = -R; x <= R; x++) {
      float d = sqrtf(x * x + y * y);
      if (d > R + 0.5f) continue;
      float t = d / R;
      uint16_t c = mix(inner, outer, t);
      float ang = atan2f(y, x);                        // -pi..pi, 0 = right, -pi/2 = up
      if (ang > -2.0944f && ang < -1.0472f) c = mix(c, C_WHITE, 0.16f);   // cone, up ± 30°
      if (alert) c = mix(c, C_EMBER, 0.45f * (1 - t));
      float ring = fabsf(d - R / 3.0f); ring = min(ring, fabsf(d - 2 * R / 3.0f)); ring = min(ring, fabsf(d - R));
      if (ring < 0.7f) c = mix(c, C_WHITE, 0.5f);
      else if (d > R - 0.7f) c = mix(c, C_WHITE, 0.3f);
      px(cx + x, cy + y) = c;
    }
  for (int i = 0; i < 12; i++) {
    float a = i * PI / 6;
    cv.drawLine(cx, cy, cx + R * cosf(a), cy + R * sinf(a), mix(outer, C_WHITE, 0.14f));
  }
  int n = min(candCount, 8);
  for (int i = 0; i < n; i++) {
    const Cand &c = cands[i];
    float a = -PI / 2 + 2 * PI * i / n + (n > 1 ? 0.3f : 0);
    float dist = R * (0.18f + 0.76f * (1 - constrain((c.rssi + 90) / 60.0f, 0.0f, 1.0f)));
    int dx = cx + dist * cosf(a), dy = cy + dist * sinf(a);
    uint16_t col = c.weight >= 70 ? C_EMBER : c.weight >= VENDOR_ALERT_PCT ? C_AMBER : c565(0xBF, 0xC7, 0xD5);
    if (c.weight >= 70) cv.fillCircle(dx, dy, 7, mix(outer, C_EMBER, 0.4f));
    cv.fillCircle(dx, dy, c.weight >= VENDOR_ALERT_PCT ? 4 : 3, col);
  }
  int s = 7;
  cv.fillTriangle(cx, cy - s * 1.4f, cx + s, cy + s, cx, cy + s * 0.45f, C_WHITE);
  cv.fillTriangle(cx, cy - s * 1.4f, cx - s, cy + s, cx, cy + s * 0.45f, C_WHITE);
}

void renderSweep() {
  char buf[48];
  int suspects = 0; for (int i = 0; i < candCount; i++) if (cands[i].weight >= VENDOR_ALERT_PCT) suspects++;
  bool alert = suspects > 0;
  glass(8, 64, TW - 16, 134);
  eyebrow(20, 76, "Signals around you", C_SLATE);
  snprintf(buf, sizeof(buf), "%d nearby", suspects);
  small(TW - 20 - strlen(buf) * 6, 76, buf, alert ? C_EMBER : C_SLATE);
  textAt(20, 104, alert ? "Something is here" : candCount ? "Looks quiet so far" : "Listening...", &FreeSansBold12pt7b, alert ? C_EMBER : C_NAVY);
  small(20, 112, alert ? "A place to look, not proof." : "Corners, walls, then warm spots.", C_SLATE, 200);
  radar(62, 160, 36, alert);
  // legend
  cv.fillCircle(116, 138, 3, C_WHITE); cv.drawCircle(116, 138, 3, C_NAVY); small(124, 135, "you", C_SLATE);
  cv.fillCircle(116, 152, 3, C_EMBER); small(124, 149, "strong lead", C_SLATE);
  cv.fillCircle(116, 166, 3, C_AMBER); small(124, 163, "lead", C_SLATE);
  small(110, 180, "nearer centre =", C_FAINT); small(110, 189, "stronger signal", C_FAINT);
  // suspects first, then the rest greyed, two rows
  sweepRows = 0;
  for (int pass = 0; pass < 2 && sweepRows < 2; pass++)
    for (int i = 0; i < candCount && sweepRows < 2; i++)
      if ((cands[i].weight >= VENDOR_ALERT_PCT) == (pass == 0)) sweepIdx[sweepRows++] = i;
  if (sweepRows == 0) {
    glass(8, 202, TW - 16, 70);
    small(20, 226, "Nothing heard yet. Hold the", C_SLATE); small(20, 238, "companion at chest height.", C_SLATE);
    return;
  }
  glass(8, 202, TW - 16, sweepRows * SWEEP_ROW_H + 6);
  for (int r = 0; r < sweepRows; r++) {
    const Cand &c = cands[sweepIdx[r]];
    int y = SWEEP_ROW_Y + r * SWEEP_ROW_H; bool lead = c.weight >= VENDOR_ALERT_PCT;
    if (r) cv.drawFastHLine(20, y - 2, TW - 40, C_LINE);
    bool hot = lead && c.weight >= 70;
    iconCircle(30, y + 14, hot ? C_PALE_RED : C_PALE_BLUE, c.radio, hot ? C_EMBER : lead ? C_NAVY : C_FAINT);
    small(50, y + 5, c.name, lead ? C_NAVY : C_FAINT, 112);
    snprintf(buf, sizeof(buf), "%s - %d dBm", c.radio == 'W' ? "Wi-Fi" : "Bluetooth", c.rssi);
    small(50, y + 17, buf, C_FAINT, 112);
    if (lead) badge(TW - 34, y + 5, c.weight);
    else { snprintf(buf, sizeof(buf), "%d", c.weight); small(TW - 34 - strlen(buf) * 6, y + 10, buf, C_FAINT); }
    chevron(TW - 26, y + 10, C_FAINT);
  }
}

// ---------------------------------------------------------------- locate
void ring(int cx, int cy, int R, float pct, uint16_t on, uint16_t off) {
  float lim = -PI / 2 + 2 * PI * pct;
  for (int y = -R - 6; y <= R + 6; y++)
    for (int x = -R - 6; x <= R + 6; x++) {
      float d = sqrtf(x * x + y * y);
      float e = fabsf(d - R);
      if (e > 5.5f) continue;
      float ang = atan2f(y, x); if (ang < -PI / 2) ang += 2 * PI;
      uint16_t c = ang <= lim && pct > 0 ? on : off;
      uint16_t &p = px(cx + x, cy + y);
      p = e > 4.5f ? mix(p, c, 5.5f - e) : c;    // 1 px soft edge
    }
}

void renderLocate() {
  char buf[40];
  float r, w, b; bool ws, bs;
  bool seen = getTarget(r, w, b, ws, bs);
  glass(8, 64, TW - 16, 168);
  snprintf(buf, sizeof(buf), "Companion - %s target", MODE_NAMES[target.mode]);
  eyebrow(20, 76, buf, C_SLATE);
  if (!target.has) {
    textAt(20, 102, target.mode == TM_NONE ? "No target set" : "No suspect yet", &FreeSansBold12pt7b, C_NAVY);
    small(20, 110, "Tap a signal on Sweep, or NEXT.", C_SLATE);
  } else {
    snprintf(buf, sizeof(buf), "%.20s", target.name);
    textAt(20, 102, buf, &FreeSansBold12pt7b, C_NAVY);
    if (ws) snprintf(buf, sizeof(buf), "Wi-Fi %d", (int)lroundf(w)); else strcpy(buf, "Wi-Fi --");
    small(20, 110, buf, C_SLATE);
    if (bs) snprintf(buf, sizeof(buf), "Bluetooth %d", (int)lroundf(b)); else strcpy(buf, "Bluetooth --");
    small(TW - 20 - 6 * strlen(buf), 110, buf, C_SLATE);
  }
  int cx = TW / 2, cy = 176, R = 46;
  float pct = seen ? constrain((r - RSSI_FAR) / (float)(RSSI_CLOSE - RSSI_FAR), 0.0f, 1.0f) : 0;
  bool close = seen && r > -55;
  // soft glow inside the ring grows with the signal
  for (int y = -R; y <= R; y++) for (int x = -R; x <= R; x++) {
    float d = sqrtf(x * x + y * y) / R; if (d >= 1) continue;
    uint16_t &p = px(cx + x, cy + y); p = mix(p, close ? C_EMBER : C_SKYBLUE, (1 - d) * (0.05f + 0.28f * pct));
  }
  ring(cx, cy, R, pct, close ? C_EMBER : C_NAVY, C_LINE);
  if (seen) snprintf(buf, sizeof(buf), "%d", (int)lroundf(r)); else strcpy(buf, "...");
  textAt(cx - textW(buf, &FreeSansBold24pt7b) / 2, cy + 10, buf, &FreeSansBold24pt7b, close ? C_EMBER : C_NAVY);
  small(cx - 9, cy + 18, "dBm", C_FAINT);
  const char *lab = !target.has ? "" : seen ? proximityLabel(r) : "not heard: move slowly";
  if (*lab) { int lw = textW(lab, &FreeSansBold9pt7b); textAt(cx - lw / 2, cy + R - 2, lab, &FreeSansBold9pt7b, close ? C_EMBER : C_NAVY); }
  pill(12, 238, 132, 32, C_NAVY); small(78 - 33, 250, "NEXT TARGET", C_WHITE);
  glass(152, 238, 76, 32, 16, 0.9f); small(190 - 12, 250, "AUTO", target.mode == TM_AUTO ? C_FAINT : C_NAVY);
}

// ---------------------------------------------------------------- trackers
Tag tftTags[SHOW_TAG]; int tftTagCount = 0;
const int TAG_ROW_Y = 128, TAG_ROW_H = 34;
void renderTrackers() {
  char buf[48];
  tftTagCount = tagSnapshot(tftTags, SHOW_TAG);
  int away = 0; for (int i = 0; i < tftTagCount; i++) if (tagSuspect(tftTags[i])) away++;
  eyebrow(12, 72, "Bluetooth trackers", C_SLATE);
  textAt(12, 100, away ? "A tracker is here" : tftTagCount ? "Only tags with owners" : "No trackers heard", &FreeSansBold12pt7b, away ? C_EMBER : C_NAVY);
  snprintf(buf, sizeof(buf), "%d in the last minute - %d away from owner", tftTagCount, away);
  small(12, 108, buf, C_SLATE, TW - 24);
  if (tftTagCount == 0) {
    glass(8, 124, TW - 16, 64);
    small(20, 142, "AirTag, SmartTag, Tile, Chipolo...", C_SLATE); small(20, 156, "A tag away from its owner is a lead.", C_SLATE);
    return;
  }
  int n = min(tftTagCount, 4);
  glass(8, 124, TW - 16, n * TAG_ROW_H + 6);
  for (int i = 0; i < n; i++) {
    const Tag &t = tftTags[i]; int y = TAG_ROW_Y + i * TAG_ROW_H; bool sus = tagSuspect(t);
    if (i) cv.drawFastHLine(20, y - 2, TW - 40, C_LINE);
    iconCircle(30, y + 15, sus ? C_PALE_RED : C_PALE_BLUE, 'B', sus ? C_EMBER : C_FAINT);
    small(50, y + 6, TAG_NAMES[t.kind], sus ? C_NAVY : C_FAINT, 112);
    snprintf(buf, sizeof(buf), "%s - %d dBm - %lus ago", STATE_NAMES[t.state], t.rssi, (unsigned long)((millis() - t.lastSeen) / 1000));
    small(50, y + 18, buf, C_FAINT, 112);
    badge(TW - 34, y + 7, tagWeight(t));
    chevron(TW - 26, y + 11, C_FAINT);
  }
}

// ---------------------------------------------------------------- toast
const int TOAST_Y = 136;
bool toastUp() { return toastAt && millis() - toastAt < TOAST_MS; }
void renderToast() {
  int w = textW(toastMsg, &FreeSansBold12pt7b) + 40;
  pill((TW - w) / 2, TOAST_Y + 4, w, 40, C_NAVY);
  textAt((TW - w) / 2 + 20, TOAST_Y + 31, toastMsg, &FreeSansBold12pt7b, C_WHITE);
}

// ---------------------------------------------------------------- frame
void renderAll() {
  beginFrame(wifiAlert || tagAlert || hostVotes() >= 1);
  renderHeader();
  switch (page) { case 0: renderHeat(); break; case 1: renderSweep(); break; case 2: renderLocate(); break; default: renderTrackers(); break; }
  renderTabs();
  if (toastUp()) renderToast();
}

uint32_t contentSignature() {
  uint32_t h = 2166136261u;
  h = sigAdd(h, page);
  switch (page) {
    case 0: h = sigAdd(h, thermalOk); h = sigAdd(h, hostVotes()); h = sigAdd(h, hotCount > 0); h = sigAdd(h, hostFresh()); break;
    case 1: h = sigAdd(h, candCount); h = sigAdd(h, devTotal);
            for (int i = 0; i < candCount && i < 8; i++) { h = sigAdd(h, cands[i].weight); h = sigAdd(h, cands[i].rssi); h = sigAdd(h, cands[i].mac[5]); } break;
    case 2: { float r, w, b; bool ws, bs; bool seen = getTarget(r, w, b, ws, bs);
            h = sigAdd(h, target.has); h = sigAdd(h, target.mode); h = sigAdd(h, seen); h = sigAdd(h, seen ? (int)lroundf(r) : 0);
            h = sigAdd(h, ws ? (int)lroundf(w) : -1); h = sigAdd(h, bs ? (int)lroundf(b) : -1); h = sigAdd(h, target.mac[5]); } break;
    default: { Tag l[SHOW_TAG]; int n = tagSnapshot(l, SHOW_TAG); h = sigAdd(h, n);
            for (int i = 0; i < n && i < 4; i++) { h = sigAdd(h, l[i].kind); h = sigAdd(h, l[i].state); h = sigAdd(h, l[i].rssi / 3); h = sigAdd(h, (millis() - l[i].lastSeen) / 5000); } } break;
  }
  return h;
}
uint32_t headerSignature() {
  return sigAdd(sigAdd(sigAdd(sigAdd(2166136261u, page), soundOn), phoneConnected), (wifiAlert || tagAlert || hostVotes() >= 1));
}

// ---------------------------------------------------------------- touch handling
void tftTap(int x, int y) {
  if (y >= TAB_Y) {                                   // tab bar: switch page (same as PAGE,n / the button)
    int p = constrain(x / 60, 0, NUM_PAGES - 1);
    if (p != page) { page = p; Serial.printf("TOUCH tab -> page %s\n", PAGE_NAMES[page]); }
    return;
  }
  if (y < HDR_H && x >= TW - 46) {                    // header: speaker
    soundOn = !soundOn; showToast(soundOn ? "SOUND ON" : "SOUND OFF");
    if (soundOn) tone(BUZZER_PIN, 2000, 40);
    Serial.printf("TOUCH sound -> %s\n", soundOn ? "on" : "off");
    return;
  }
  if (page == 1 && y >= SWEEP_ROW_Y - 4 && y < SWEEP_ROW_Y + sweepRows * SWEEP_ROW_H) {   // sweep row: locate it
    int r = (y - SWEEP_ROW_Y + 4) / SWEEP_ROW_H, i = sweepIdx[min(r, sweepRows - 1)];
    if (i < candCount) {
      setTarget(cands[i].mac, cands[i].name, TM_FIXED, i);
      page = 2; showToast(cands[i].name);
      Serial.printf("TOUCH sweep row %d -> TARGET %s\n", r, cands[i].name);
    }
    return;
  }
  if (page == 3 && y >= TAG_ROW_Y - 4 && y < TAG_ROW_Y + min(tftTagCount, 4) * TAG_ROW_H) {   // tracker row: locate it
    const Tag &t = tftTags[(y - TAG_ROW_Y + 4) / TAG_ROW_H];
    setTarget(t.mac, TAG_NAMES[t.kind], TM_FIXED, -1);
    page = 2; showToast(TAG_NAMES[t.kind]);
    Serial.printf("TOUCH tracker -> TARGET %s\n", TAG_NAMES[t.kind]);
    return;
  }
  if (page == 2 && y >= 234 && y < 274) {             // locate buttons
    if (x < 148) { nextTarget = true; Serial.println("TOUCH next target"); }
    else { target.mode = TM_AUTO; target.has = false; showToast("AUTO"); Serial.println("TOUCH auto target"); }
    return;
  }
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

// ---------------------------------------------------------------- serial bench commands
// TFT,<hz> SPI clock - TFT,R,<0-3> rotation - TFT,I re-init - TFT,T test pattern -
// TFT,S / TFT,H software / hardware SPI - TFT,P pause the UI - TFT,V invert
void tftTestPattern() {
  cv.fillRect(0, 0, TW, 100, c565(255, 0, 0)); cv.fillRect(0, 100, TW, 100, c565(0, 255, 0)); cv.fillRect(0, 200, TW, 120, c565(0, 0, 255));
  cv.drawRect(0, 0, TW, TH, C_WHITE); cv.drawRect(4, 4, TW - 8, TH - 8, C_BLACK);
  textAt(20, 70, "TOP", &FreeSansBold24pt7b, C_WHITE); textAt(20, 170, "phygital", &FreeSansBold24pt7b, C_BLACK);
  textAt(20, 270, "BOTTOM", &FreeSansBold24pt7b, C_WHITE);
  push(0, 0, TW, TH);
  Serial.println("TFT test pattern: red TOP, green phygital, blue BOTTOM");
}
void tftCommand(const char *arg) {
  if (!tftOk) { Serial.println("TFT not running (no PSRAM?)"); return; }
  if (arg[0] == 'R' && arg[1] == ',') { tftRotation = constrain(atoi(arg + 2), 0, 3); tft.setRotation(tftRotation); Serial.printf("TFT rotation %d\n", tftRotation); }
  else if (arg[0] == 'I') { tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); Serial.println("TFT re-init"); }
  else if (arg[0] == 'T') { tftTestPattern(); return; }
  else if (arg[0] == 'P') { tftPaused = !tftPaused; Serial.printf("TFT ui %s\n", tftPaused ? "paused" : "running"); return; }
  else if (arg[0] == 'V') { static bool inv = false; inv = !inv; tft.invertDisplay(inv); Serial.printf("TFT invert %d\n", inv); return; }
  else if (arg[0] == 'S') { tftp = &tftSw; tft.begin(); tft.setRotation(tftRotation); Serial.println("TFT software SPI"); }
  else if (arg[0] == 'H') { tftp = &tftHw; tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); Serial.println("TFT hardware SPI"); }
  else { long hz = atol(arg); if (hz >= 1000000) { tft.setSPISpeed(hz); Serial.printf("TFT spi %ld Hz\n", hz); } }
  drawnPage = 255;
}

// ---------------------------------------------------------------- entry points
void tftSetup() {
  pinMode(TOUCH_RST, OUTPUT); digitalWrite(TOUCH_RST, LOW); delay(10); digitalWrite(TOUCH_RST, HIGH);
  SPI.begin(SCK, -1, MOSI, -1);                     // no MISO: D9 is the DC line
  tft.begin(TFT_SPI_HZ);
  tft.setRotation(TFT_ROTATION);
  tft.fillScreen(C_CREAM);
  cv.alloc();
  bgQuiet = (uint16_t *)ps_malloc((size_t)TW * TH * 2);
  bgAlert = (uint16_t *)ps_malloc((size_t)TW * TH * 2);
  if (!cv.buf() || !bgQuiet || !bgAlert) {
    Serial.printf("TFT: no PSRAM for the canvas (psram %u bytes); build with PSRAM=opi\n", (unsigned)ESP.getPsramSize());
    return;
  }
  renderBackground(bgQuiet, false);
  renderBackground(bgAlert, true);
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
  Serial.printf("TFT started (ILI9341 %d x %d, canvas in PSRAM), touch %s at 0x%02X\n", TW, TH, touchOk ? "found" : "NOT found", TOUCH_ADDR);
  // splash in the app's words
  beginFrame(false);
  glass(24, 118, TW - 48, 84, 18, 0.85f);
  textAt(40, 160, "phygital", &FreeSansBold24pt7b, C_NAVY);
  eyebrow(40, 176, "Listening, never joining", C_SLATE);
  push(0, 0, TW, TH);
}

void tftLoop(bool newFrame) {
  if (!tftOk) return;
  tftPollTouch();
  if (tftPaused) return;
  uint32_t now = millis();
  bool full = drawnPage != page;
  bool toastNow = toastUp();
  bool hdr = headerSignature() != headerSig;
  bool content = false;
  if (!full && now - lastDraw >= 200) {
    lastDraw = now;
    uint32_t cs = contentSignature();
    if (cs != contentSig) { contentSig = cs; content = true; }
  }
  if (toastNow != toastWasUp) content = true;         // the toast sits on the content: repaint under it
  toastWasUp = toastNow;
  if (full || hdr || content) {
    renderAll();
    if (full) { push(0, 0, TW, TH); drawnPage = page; contentSig = contentSignature(); headerSig = headerSignature(); lastDraw = now; }
    else {
      if (hdr) { push(0, 0, TW, HDR_H); headerSig = headerSignature(); }
      if (content) push(0, HDR_H, TW, TAB_Y - HDR_H);
    }
    return;
  }
  // a new thermal frame: repaint only the image and the temperature line
  if (page == 0 && thermalOk && newFrame && !toastNow) {
    renderHeatImage();
    push(IMG_X, IMG_Y_TFT, W * IMG_SCALE, H * IMG_SCALE);
    push(16, 220, 208, 10);
  }
}
