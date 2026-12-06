// Phygital: the 2.8" touch screen (Haldzemo 240x320 IPS, ILI9341V over SPI,
// FT6336G capacitive touch over I2C), added 2026-11-19. It is the device's main
// standalone screen next to the expansion board's OLED.
//
// Look (2026-12-05, Aaron, frames in docs/design/board-ui-2026-12-05/frames.webp):
// a near-black green page, dark cards with a hairline edge, white pill buttons,
// rose for anything found, a tab bar Sweep / Thermal / Log / Settings, a header
// with the phone dot, a battery and a rose 911 pill. The screens before the UI
// (starting up, pairing code, lock code) sit on a rose-to-forest haze. Text is
// Roboto, as little of it as will do. Earlier look: docs/design/updated-2026-11-23/.
//
// The tabs map onto the board's `page` index, which the OLED, the button and the
// app's PAGE command share, so nothing in the protocol changes (Aaron, 2026-12-05):
//   Thermal tab  = page 0 (HEAT)
//   Sweep tab    = page 1 (WIFI) with its sub-screens: ready, sweeping, result,
//                  device detail; LOCATE from the detail is page 2 (LOCATOR), so the
//                  haptics still follow the locator exactly as before
//   Log tab      = page 3 (TRACKERS), now listing Wi-Fi leads and trackers together;
//                  the haptics on page 3 still follow the nearest away tracker
//   Settings tab = an overlay on the touch screen only; `page` (and so the OLED)
//                  stays where it was. Haptics and Sound are the real hapticOn / soundOn.
// Screen-only behaviour added with this look (no detection change):
//   Sweep mode   Constant (default) shows the live result with the radios always on.
//                On demand (2026-12-05, Aaron: "let's find out", a test) shows "Ready to
//                sweep"; START runs the radios for SWEEP_VIEW_MS under a radar, then they
//                pause (setRadiosPaused in Phygital.ino) and the result stays frozen. They
//                never pause while a phone is linked (the app would show a stale "Quiet"),
//                while locating, during a sweep or in discreet mode. HEALTH says radios=.
//   DISMISS / FOUND navigate only: no lead is hidden or excluded.
//   911 pill     the board cannot call: it asks the linked phone to (SOS line, see
//                docs/PROTOCOL.md) after a Cancel / Call confirm, so a stray tap
//                never calls anyone. The app decides whom to call or text.
//   Lock code    TFT_LOCK_CODE in config.h ("" = no lock): the screen asks for it at
//                boot and every time discreet mode ends. Only the touch screen is
//                locked; the OLED, the button and the phone link keep working.
//   SOS button   three quick presses of D1 send SOS,button the same way, with no sheet (the
//                phone's 10 s countdown is the cancel step); see buttonTask in Phygital.ino.
//   Hide         a tap on the battery in the header turns on discreet mode (a 3 s hold on
//                the decoy turns it off: three presses now mean SOS), whose
//                touch-screen face is now the frames' power bank: a ring and a
//                percentage, and "Charging" with a climbing number while USB is live.
//   Battery %    there is no battery gauge on the board: the header shows the same
//                made-up number as the decoy (decoyPercent()), not a measurement.
//
// Everything is drawn into a full-screen canvas in PSRAM and pushed to the panel
// as finished rectangles, so the user never sees a clear-then-repaint flicker.
// Build with PSRAM=opi in the FQBN (CLAUDE.md); without PSRAM the screen stays off.
//
// Included from Phygital.ino just before setup()/loop(), so every global it
// draws from (page, frame[], host, cands[], target, ...) is already declared.
// Entry points: tftSetup() once Wire is up, tftLoop(newFrame) every loop pass,
// tftCommand() for the TFT,... bench commands.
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
#include "tft_fonts.h"   // Roboto at 2x, downsampled for anti-aliased text (the app's typeface)

#ifndef TFT_LOCK_CODE
#define TFT_LOCK_CODE ""   // config.h sets it; "" = no lock screen
#endif

// ---- pins and orientation (change here if the wiring changes)
const int8_t TFT_CS = D0, TFT_DC = D9, TFT_RST = D6;
const int8_t TOUCH_RST = D7;              // CTP_INT is not wired: the touch chip is polled
const uint8_t TOUCH_ADDR = 0x38;
const uint8_t TFT_ROTATION = 0;          // 0 = portrait, header pins at the bottom; 2 flips it
const uint32_t TFT_SPI_HZ = 40000000;    // clean on the bench harness at 40 MHz (2026-11-19); TFT,<hz> retunes live
// Touch coordinates come out in the panel's own orientation; flip here if taps land mirrored.
const bool TOUCH_SWAP_XY = false, TOUCH_FLIP_X = false, TOUCH_FLIP_Y = false;
const char *const TFT_BUILD = __DATE__ " " __TIME__;   // printed at boot: proves which file the board runs

// ---- palette (RGB565, sampled from the 2026-12-05 frames)
constexpr uint16_t c565(uint8_t r, uint8_t g, uint8_t b) { return ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >> 3); }
const uint16_t C_ROSE = c565(0xE4, 0x55, 0x7D), C_ROSE_PILL = c565(0xD5, 0x5D, 0x7F), C_ROSE_DISC = c565(0xAB, 0x47, 0x62), C_ROSE_DEEP = c565(0x8F, 0x2A, 0x48);
const uint16_t C_BG = c565(0x01, 0x10, 0x08), C_CARD = c565(0x06, 0x12, 0x0C), C_EDGE = c565(0x24, 0x33, 0x2B), C_CARD_HI = c565(0x29, 0x35, 0x2F);
const uint16_t C_BAR = c565(0x00, 0x09, 0x02), C_PILL = c565(0x3C, 0x46, 0x40), C_BTN_DARK = c565(0x22, 0x2E, 0x28), C_TRACK = c565(0x1E, 0x2B, 0x25);
const uint16_t C_WHITE = 0xFFFF, C_BLACK = 0, C_TEXT = c565(0xF3, 0xF5, 0xF4), C_MUTED = c565(0xB4, 0xBE, 0xB8), C_DIM = c565(0x7F, 0x88, 0x84);
const uint16_t C_CIRCLE = c565(0x3A, 0x45, 0x3F), C_LINE = c565(0x2C, 0x3B, 0x33), C_LEAF = c565(0x4F, 0xC2, 0x8E), C_INK = c565(0x0A, 0x14, 0x0F);
// the haze behind the screens before the UI: rose top-left, moss in the middle, forest at the bottom
const uint16_t C_HAZE_ROSE = c565(0x84, 0x50, 0x64), C_HAZE_MOSS = c565(0x3A, 0x5E, 0x4A), C_HAZE_DARK = c565(0x0E, 0x22, 0x18);

// ---- layout (portrait, 240 x 320)
const int TW = 240, TH = 320;
const int HDR_H = 40;                     // header row; the eyebrow belongs to the content
const int SOS_X = 178, SOS_Y = 9, SOS_W = 50, SOS_H = 22;   // the 911 pill
const int BATT_X0 = 62, BATT_X1 = 110;   // the battery in the header: tap = Hide (discreet mode)
const int TAB_Y = 272, TAB_H = TH - TAB_Y;
const char *const TAB_NAMES[] = {"Sweep", "Thermal", "Log", "Settings"};
const uint32_t SWEEP_VIEW_MS = 30000;    // on-demand sweep: radios on this long (~20 Wi-Fi hop cycles, 6 reports)
// Fonts are generated at twice the size they appear at (tft_fonts.h); textAt() draws them
// into a 1-bit scratch canvas and averages 2x2 blocks, which gives 4-level anti-aliasing.
// Final sizes: small 7, text 8, bold 9, badge 7, title 11, page 13, big 20 pt.
const GFXfont *const F_SMALL = &Roboto_Regular14pt7b, *const F_TEXT = &Roboto_Regular16pt7b, *const F_BOLD = &Roboto_Medium18pt7b;
const GFXfont *const F_BADGE = &Roboto_Bold14pt7b, *const F_TITLE = &Roboto_Bold22pt7b, *const F_PAGE = &Roboto_Bold26pt7b, *const F_BIG = &Roboto_Bold40pt7b;
const int AA_W = 480, AA_H = 128;        // the 2x scratch canvas: one line of text at up to 24 pt

// ---------------------------------------------------------------- canvas in PSRAM
class Canvas : public GFXcanvas16 {
 public:
  Canvas(uint16_t w, uint16_t h) : GFXcanvas16(w, h, false) {}
  bool alloc() { buffer = (uint16_t *)ps_malloc((size_t)WIDTH * HEIGHT * 2); return buffer != NULL; }   // PSRAM, in tftSetup()
  uint16_t *buf() { return buffer; }
};
Canvas cv(TW, TH);
uint16_t *bgFlat = NULL, *bgHaze = NULL;   // the two backdrops, rendered once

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
inline void blend(int x, int y, uint16_t c, float a) { if (x >= 0 && x < TW && y >= 0 && y < TH) { uint16_t &p = px(x, y); p = mix(p, c, a); } }

void renderFlat(uint16_t *out) { for (int i = 0; i < TW * TH; i++) out[i] = C_BG; }
// The haze of the start / pairing / lock frames. Soft, so it holds up at 240 px; only these
// three screens use it (Raul, 2026-11-23: a gradient behind the working pages looked cheap).
void renderHaze(uint16_t *out) {
  for (int y = 0; y < TH; y++)
    for (int x = 0; x < TW; x++) {
      float rose = 1 - hypotf(x - 80, y + 20) / 260.0f;
      float moss = 1 - hypotf(x - 190, y - 150) / 190.0f;
      rose = constrain(rose, 0.0f, 1.0f); moss = constrain(moss, 0.0f, 1.0f);
      uint16_t c = mix(C_HAZE_DARK, C_HAZE_MOSS, moss * 0.85f);
      out[y * TW + x] = mix(c, C_HAZE_ROSE, min(1.0f, rose * 1.25f));
    }
}

// Translucent rounded rectangle over whatever is behind it (keys and tiles on the haze)
void glass(int x, int y, int w, int h, int r, float a, uint16_t tint) {
  for (int j = 0; j < h; j++)
    for (int i = 0; i < w; i++) {
      int dx = i < r ? r - i : i >= w - r ? i - (w - r - 1) : 0;
      int dy = j < r ? r - j : j >= h - r ? j - (h - r - 1) : 0;
      if (dx && dy && dx * dx + dy * dy > r * r) continue;
      blend(x + i, y + j, tint, a);
    }
}
// The frames' dark card: a fill a shade off the page and a hairline edge
void card(int x, int y, int w, int h, int r = 12, uint16_t fill = C_CARD, uint16_t edge = C_EDGE) {
  cv.fillRoundRect(x, y, w, h, r, fill);
  cv.drawRoundRect(x, y, w, h, r, edge);
}

// ---- text: anti-aliased. y is the baseline in screen pixels. Long strings are cut with "..." to a width.
GFXcanvas1 *aa = NULL;
void textAt(int x, int y, const char *s, const GFXfont *f, uint16_t color) {
  if (!aa || !*s) return;
  int16_t bx, by; uint16_t bw, bh;
  aa->setFont(f); aa->setTextSize(1); aa->setTextWrap(false);
  aa->getTextBounds(s, 0, 0, &bx, &by, &bw, &bh);
  if (bw == 0 || bh == 0) return;
  int cx = 2 - bx, cy = 2 - by;                       // cursor that puts the ink box at (2, 2)
  if (cx & 1) cx++;
  if (cy & 1) cy++;                                   // even, so 2x2 blocks line up with screen pixels
  int W2 = min(cx + bx + (int)bw + 2, AA_W), H2 = min(cy + by + (int)bh + 2, AA_H);
  uint8_t *buf = aa->getBuffer();
  const int stride = (AA_W + 7) / 8;
  memset(buf, 0, (size_t)stride * H2);
  aa->setCursor(cx, cy); aa->setTextColor(1); aa->print(s);
  for (int py = 0; py + 1 < H2; py += 2) {
    int sy = y + (py - cy) / 2;
    if (sy < 0 || sy >= TH) continue;
    const uint8_t *r0 = buf + py * stride, *r1 = r0 + stride;
    for (int px2 = 0; px2 + 1 < W2; px2 += 2) {
      int sx = x + (px2 - cx) / 2;
      if (sx < 0 || sx >= TW) continue;
      uint8_t m0 = 0x80 >> (px2 & 7), m1 = m0 >> 1;
      int i = px2 >> 3;
      int n = ((r0[i] & m0) != 0) + ((r0[i] & m1) != 0) + ((r1[i] & m0) != 0) + ((r1[i] & m1) != 0);
      if (!n) continue;
      uint16_t &p = px(sx, sy);
      p = n == 4 ? color : mix(p, color, n * 0.25f);
    }
  }
}
int textW(const char *s, const GFXfont *f) {
  if (!aa) return 0;
  int16_t x, y; uint16_t w, h;
  aa->setFont(f); aa->setTextSize(1); aa->getTextBounds(s, 0, 0, &x, &y, &w, &h);
  return (w + 1) / 2;
}
void textFit(int x, int y, const char *s, const GFXfont *f, uint16_t color, int maxW) {
  char buf[40];
  snprintf(buf, sizeof(buf), "%s", s);
  int n = strlen(buf);
  while (n > 1 && textW(buf, f) > maxW) { buf[--n] = 0; if (n > 3) { buf[n - 1] = '.'; buf[n - 2] = '.'; buf[n - 3] = '.'; } }
  textAt(x, y, buf, f, color);
}
void textRight(int xRight, int y, const char *s, const GFXfont *f, uint16_t color) { textAt(xRight - textW(s, f), y, s, f, color); }
void textCenter(int cx, int y, const char *s, const GFXfont *f, uint16_t color) { textAt(cx - textW(s, f) / 2, y, s, f, color); }
// Letter-spaced capitals for the eyebrows ("WI-FI / BLE", "SWEEPING"): one glyph at a time,
// advancing by the font's own advance plus `sp` pixels. Cut with "..." at maxX.
int spacedW(const char *s, const GFXfont *f, int sp) {
  int w = 0;
  for (const char *p = s; *p; p++) if (*p >= f->first && *p <= f->last) w += f->glyph[*p - f->first].xAdvance / 2 + sp;
  return w;
}
void textSpaced(int x, int y, const char *s, const GFXfont *f, uint16_t color, int sp, int maxX = TW) {
  char one[2] = {0, 0};
  for (const char *p = s; *p; p++) {
    if (*p < f->first || *p > f->last) continue;
    int adv = f->glyph[*p - f->first].xAdvance / 2 + sp;
    if (x + adv > maxX - 12 && p[1]) { textAt(x, y, "...", f, color); return; }
    one[0] = *p; textAt(x, y, one, f, color);
    x += adv;
  }
}
void eyebrow(const char *s, int maxX = TW - 12) {
  char up[40]; int i = 0;
  for (; s[i] && i < 39; i++) up[i] = toupper((unsigned char)s[i]);
  up[i] = 0;
  textSpaced(12, 54, up, F_BADGE, C_MUTED, 2, maxX);
}
// "A · B": the fonts are 7-bit, so the middle dot is drawn
int textDot(int x, int y, const char *a, const char *b, const GFXfont *f, uint16_t color) {
  textAt(x, y, a, f, color);
  x += textW(a, f) + 4;
  cv.fillCircle(x, y - 3, 1, color);
  x += 5;
  textAt(x, y, b, f, color);
  return x + textW(b, f);
}

void pill(int x, int y, int w, int h, uint16_t fill, uint16_t edge = 0xFFFF) {
  cv.fillRoundRect(x, y, w, h, h / 2, fill);
  if (edge != 0xFFFF) cv.drawRoundRect(x, y, w, h, h / 2, edge);
}
// Four signal bars from an RSSI (the frames show bars next to each device)
void bars(int x, int yBottom, int rssi, uint16_t on) {
  int lit = rssi > -50 ? 4 : rssi > -62 ? 3 : rssi > -75 ? 2 : 1;
  for (int i = 0; i < 4; i++) cv.fillRect(x + i * 4, yBottom - 3 - i * 2, 2, 3 + i * 2, i < lit ? on : C_LINE);
}
const char *nearWord(int rssi) { return rssi > -50 ? "Very close" : rssi > -62 ? "Close" : rssi > -75 ? "Nearby" : "Far"; }

// ---- icons: drawn at 2x into the scratch canvas and downsampled, like the text (Lucide-like)
template <typename F>
void aaDraw(int x, int y, int w, int h, uint16_t color, F draw) {
  if (!aa) return;
  int W2 = min(2 * w, AA_W), H2 = min(2 * h, AA_H);
  uint8_t *buf = aa->getBuffer();
  const int stride = (AA_W + 7) / 8;
  memset(buf, 0, (size_t)stride * H2);
  draw(*aa);
  for (int py = 0; py + 1 < H2; py += 2) {
    int sy = y + py / 2;
    if (sy < 0 || sy >= TH) continue;
    const uint8_t *r0 = buf + py * stride, *r1 = r0 + stride;
    for (int px2 = 0; px2 + 1 < W2; px2 += 2) {
      int sx = x + px2 / 2;
      if (sx < 0 || sx >= TW) continue;
      uint8_t m0 = 0x80 >> (px2 & 7), m1 = m0 >> 1;
      int i = px2 >> 3;
      int n = ((r0[i] & m0) != 0) + ((r0[i] & m1) != 0) + ((r1[i] & m0) != 0) + ((r1[i] & m1) != 0);
      if (!n) continue;
      uint16_t &p = px(sx, sy);
      p = n == 4 ? color : mix(p, color, n * 0.25f);
    }
  }
}
// a 2x-space line about 1.5 px thick after downsampling
static void thick(GFXcanvas1 &g, int x0, int y0, int x1, int y1) { g.drawLine(x0, y0, x1, y1, 1); g.drawLine(x0 + 1, y0, x1 + 1, y1, 1); g.drawLine(x0, y0 + 1, x1, y1 + 1, 1); }
static void ring2(GFXcanvas1 &g, int cx, int cy, int r) { g.drawCircle(cx, cy, r, 1); g.drawCircle(cx, cy, r - 1, 1); }

void icoLock(int x, int y, uint16_t c) {   // 12 x 16
  aaDraw(x, y, 12, 16, c, [](GFXcanvas1 &g) {
    g.drawRoundRect(5, 0, 14, 20, 7, 1); g.drawRoundRect(6, 1, 12, 18, 6, 1);   // shackle
    g.drawRoundRect(1, 13, 22, 19, 4, 1); g.drawRoundRect(2, 14, 20, 17, 3, 1);  // body
  });
}
void icoThermo(int x, int y, uint16_t c) {   // 10 x 16
  aaDraw(x, y, 10, 16, c, [](GFXcanvas1 &g) { g.fillRoundRect(6, 0, 8, 22, 4, 1); g.fillCircle(10, 25, 6, 1); });
}
void icoRadar(int x, int y, uint16_t c) {    // 16 x 16
  aaDraw(x, y, 16, 16, c, [](GFXcanvas1 &g) { ring2(g, 16, 16, 15); ring2(g, 16, 16, 9); g.fillCircle(16, 16, 3, 1); thick(g, 16, 16, 27, 5); });
}
void icoDoc(int x, int y, uint16_t c) {      // 14 x 16
  aaDraw(x, y, 14, 16, c, [](GFXcanvas1 &g) {
    g.drawRoundRect(2, 0, 22, 32, 4, 1); g.drawRoundRect(3, 1, 20, 30, 3, 1);
    thick(g, 8, 12, 17, 12); thick(g, 8, 18, 17, 18); thick(g, 8, 24, 14, 24);
  });
}
void icoGear(int x, int y, uint16_t c) {     // 16 x 16
  aaDraw(x, y, 16, 16, c, [](GFXcanvas1 &g) {
    for (int k = 0; k < 8; k++) { float a = k * PI / 4; g.fillCircle(16 + 12 * cosf(a), 16 + 12 * sinf(a), 3, 1); }
    g.fillCircle(16, 16, 11, 1); g.fillCircle(16, 16, 8, 0); ring2(g, 16, 16, 5);
  });
}
void icoHandset(int x, int y, uint16_t c) {  // 10 x 10
  aaDraw(x, y, 10, 10, c, [](GFXcanvas1 &g) {
    for (int r = 12; r <= 14; r++) g.drawCircleHelper(16, 4, r, 0x8, 1);   // the body, bottom-left quarter
    g.fillRoundRect(1, 0, 7, 9, 2, 1); g.fillRoundRect(11, 11, 9, 7, 2, 1);   // ear and mouth pieces
    g.fillTriangle(2, 4, 8, 4, 4, 12, 1);
  });
}
void icoBattery(int x, int y, int pct, uint16_t c) {   // 13 x 7
  cv.drawRoundRect(x, y, 11, 7, 1, c);
  cv.fillRect(x + 11, y + 2, 2, 3, c);
  cv.fillRect(x + 2, y + 2, max(1, 7 * pct / 100), 3, c);
}
void icoFlower(int x, int y, uint16_t c) {   // 30 x 30: the brand mark of the start frame
  aaDraw(x, y, 30, 30, c, [](GFXcanvas1 &g) {
    g.fillCircle(30, 15, 11, 1); g.fillCircle(30, 45, 11, 1); g.fillCircle(15, 30, 11, 1); g.fillCircle(45, 30, 11, 1);
    g.fillCircle(30, 30, 10, 0); g.fillCircle(30, 30, 7, 1);
  });
}
void icoBolt(int x, int y, uint16_t c) {     // 12 x 16
  aaDraw(x, y, 12, 16, c, [](GFXcanvas1 &g) { thick(g, 14, 0, 2, 18); thick(g, 2, 18, 13, 18); thick(g, 13, 18, 9, 32); thick(g, 9, 32, 22, 13); thick(g, 22, 13, 11, 13); thick(g, 11, 13, 14, 0); });
}
void icoBell(int x, int y, uint16_t c) {     // 14 x 16
  aaDraw(x, y, 14, 16, c, [](GFXcanvas1 &g) {
    for (int r = 9; r <= 10; r++) g.drawCircleHelper(14, 12, r, 0x3, 1);
    thick(g, 4, 12, 4, 22); thick(g, 24, 12, 24, 22); thick(g, 1, 24, 27, 24); thick(g, 4, 22, 1, 24); thick(g, 24, 22, 27, 24);
    g.fillCircle(14, 28, 3, 1);
  });
}
void icoVibrate(int x, int y, uint16_t c) {  // 18 x 14
  aaDraw(x, y, 18, 14, c, [](GFXcanvas1 &g) {
    g.drawRoundRect(12, 2, 12, 24, 3, 1); g.drawRoundRect(13, 3, 10, 22, 2, 1);
    thick(g, 7, 8, 7, 20); thick(g, 2, 11, 2, 17); thick(g, 29, 8, 29, 20); thick(g, 34, 11, 34, 17);
  });
}
void icoNav(int x, int y, uint16_t c) {      // 12 x 16: the on-demand sweep's arrow
  aaDraw(x, y, 12, 16, c, [](GFXcanvas1 &g) { g.fillTriangle(12, 0, 0, 30, 24, 30, 1); g.fillTriangle(12, 22, 2, 32, 22, 32, 0); });
}
void icoCheck(int x, int y, uint16_t c) {    // 14 x 10
  aaDraw(x, y, 14, 10, c, [](GFXcanvas1 &g) { thick(g, 1, 10, 9, 18); thick(g, 2, 10, 10, 18); thick(g, 9, 18, 26, 1); thick(g, 10, 18, 27, 1); });
}
void icoBackspace(int x, int y, uint16_t c) {   // 18 x 12
  aaDraw(x, y, 18, 12, c, [](GFXcanvas1 &g) {
    thick(g, 10, 1, 34, 1); thick(g, 34, 1, 34, 22); thick(g, 34, 22, 10, 22); thick(g, 10, 22, 1, 12); thick(g, 1, 12, 10, 1);
    thick(g, 16, 6, 26, 17); thick(g, 26, 6, 16, 17);
  });
}
void icoBt(int x, int y, uint16_t c) {       // 10 x 14
  aaDraw(x, y, 10, 14, c, [](GFXcanvas1 &g) { thick(g, 10, 0, 10, 27); thick(g, 10, 0, 17, 7); thick(g, 17, 7, 3, 20); thick(g, 10, 27, 17, 20); thick(g, 17, 20, 3, 7); });
}
void icoWifi(int x, int y, uint16_t c) {     // 14 x 12
  aaDraw(x, y, 14, 12, c, [](GFXcanvas1 &g) {
    for (int r = 16; r <= 17; r++) g.drawCircleHelper(14, 21, r, 0x3, 1);
    for (int r = 9; r <= 10; r++) g.drawCircleHelper(14, 21, r, 0x3, 1);
    g.fillCircle(14, 21, 3, 1);
  });
}
void iconCircle(int cx, int cy, int r, uint16_t bg, char kind, uint16_t fg) {
  cv.fillCircle(cx, cy, r, bg);
  if (kind == 'W') icoWifi(cx - 7, cy - 6, fg); else icoBt(cx - 5, cy - 7, fg);
}

// White or dark pill button with a label (START SWEEP, LOCATE, DISMISS, FOUND)
void button(int x, int y, int w, int h, const char *label, bool primary) {
  pill(x, y, w, h, primary ? C_WHITE : C_BTN_DARK);
  textSpaced(x + (w - spacedW(label, F_BOLD, 1)) / 2, y + h / 2 + 5, label, F_BOLD, primary ? C_INK : C_TEXT, 1);
}

// Ring: a band of thickness `t` at radius R, the part up to `pct` (clockwise from the top) in `on`
void ring(int cx, int cy, int R, int t, float pct, uint16_t on, uint16_t off) {
  float lim = -PI / 2 + 2 * PI * pct;
  for (int y = -R - t; y <= R + t; y++)
    for (int x = -R - t; x <= R + t; x++) {
      float d = sqrtf(x * x + y * y);
      float e = fabsf(d - R) - t / 2.0f;
      if (e > 1) continue;
      float ang = atan2f(y, x); if (ang < -PI / 2) ang += 2 * PI;
      uint16_t c = ang <= lim && pct > 0 ? on : off;
      blend(cx + x, cy + y, c, e > 0 ? 1 - e : 1);
    }
}
// Anti-aliased circle outline / disc
void circleAA(int cx, int cy, float R, uint16_t c, float w = 1.2f, float a = 1) {
  for (int y = -R - 2; y <= R + 2; y++)
    for (int x = -R - 2; x <= R + 2; x++) {
      float e = fabsf(sqrtf(x * x + y * y) - R) - w / 2;
      if (e < 1) blend(cx + x, cy + y, c, a * (e > 0 ? 1 - e : 1));
    }
}
void discAA(int cx, int cy, float R, uint16_t c, float a = 1) {
  for (int y = -R - 1; y <= R + 1; y++)
    for (int x = -R - 1; x <= R + 1; x++) {
      float e = sqrtf(x * x + y * y) - R;
      if (e < 1) blend(cx + x, cy + y, c, a * (e > 0 ? 1 - e : 1));
    }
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
uint32_t drawnScreen = 0xFFFFFFFF;
uint32_t contentSig = 0, headerSig = 0;
bool toastWasUp = false;
uint32_t lastTouchAt = 0, lastPoll = 0, lastDraw = 0;
bool touchDown = false;
bool tftPaused = false;
uint8_t tftRotation = TFT_ROTATION;
uint32_t sigAdd(uint32_t h, int v) { return (h ^ (uint32_t)v) * 16777619u; }   // FNV-style mix

// Screen-only UI state (touch screen; none of it is sent anywhere or saved)
enum SweepView : uint8_t { SV_READY, SV_SWEEPING, SV_RESULT, SV_DETAIL };
uint8_t sweepView = SV_RESULT;
bool sweepConstant = true;               // Settings: Constant sweep (live) or On demand (START)
uint32_t sweepStartAt = 0;               // on-demand sweep: radar view started
uint32_t lastSweepAt = 0;                // last finished sweep (0 = none since boot)
int lastSweepFlagged = 0;
uint8_t detailMac[6]; char detailName[33] = "";
bool settingsOpen = false; uint8_t settingsPage = 0;   // overlay; closes if `page` moves under it
bool sosAsk = false;                     // the 911 confirm sheet is up
uint32_t sosAskAt = 0;
const char *lockCode = TFT_LOCK_CODE;
bool locked = false;
char lockEntry[5] = ""; uint8_t lockLen = 0;
bool wasDiscreet = false;

bool pairingUp() { return toastAt && millis() - toastAt < toastMs && !strncmp(toastMsg, "CODE ", 5); }
bool toastUp() { return toastAt && millis() - toastAt < toastMs && !pairingUp(); }
uint32_t pairLeftMs() { uint32_t ms = toastMs, el = millis() - toastAt; return el >= ms ? 0 : ms - el; }
int activeTab() { return settingsOpen ? 3 : page == 0 ? 1 : page == 3 ? 2 : 0; }

// Push a rectangle of the canvas to the panel
void push(int x, int y, int w, int h) {
  tft.startWrite();
  tft.setAddrWindow(x, y, w, h);
  for (int row = 0; row < h; row++) tft.writePixels(cv.buf() + (y + row) * TW + x, w, true, false);
  tft.endWrite();
}
void beginFrame(bool haze) { memcpy(cv.buf(), haze ? bgHaze : bgFlat, (size_t)TW * TH * 2); }

// What counts as flagged is the board's existing rule, unchanged: a candidate at or above
// VENDOR_ALERT_PCT (the Wi-Fi alert's weight) or a tracker tagSuspect() calls away / unknown.
Tag tftTags[SHOW_TAG]; int tftTagCount = 0;
int flaggedCands() { int n = 0; for (int i = 0; i < candCount; i++) if (cands[i].weight >= VENDOR_ALERT_PCT) n++; return n; }

// ---------------------------------------------------------------- header + tabs
void renderHeader(bool showLink) {
  int p = decoyPercent();   // no battery gauge on the board: the decoy's number (see the top of this file)
  int x = 10;
  if (showLink) {
    cv.fillCircle(x + 2, 20, 2, phoneConnected ? C_LEAF : C_DIM);
    textAt(x + 8, 24, "Phone", F_SMALL, phoneConnected ? C_TEXT : C_DIM);
    x = BATT_X0;
  }
  icoBattery(x, 17, p, C_MUTED);
  char buf[8]; snprintf(buf, sizeof(buf), "%d%%", p);
  textAt(x + 17, 24, buf, F_SMALL, C_MUTED);
  pill(SOS_X, SOS_Y, SOS_W, SOS_H, C_ROSE_PILL);
  icoHandset(SOS_X + 9, SOS_Y + 6, C_WHITE);
  textAt(SOS_X + 23, SOS_Y + 15, "911", F_BADGE, C_WHITE);
}

void renderTabs() {
  cv.fillRect(0, TAB_Y, TW, TAB_H, C_BAR);
  cv.drawFastHLine(0, TAB_Y, TW, C_LINE);
  int on = activeTab();
  for (int i = 0; i < 4; i++) {
    int x = i * 60; bool a = i == on;
    uint16_t c = a ? C_WHITE : C_DIM;
    if (a) pill(x + 10, TAB_Y + 7, 40, 20, C_PILL);
    int cx = x + 30, iy = TAB_Y + 9;
    if (i == 0) icoRadar(cx - 8, iy, c); else if (i == 1) icoThermo(cx - 5, iy, c); else if (i == 2) icoDoc(cx - 7, iy, c); else icoGear(cx - 8, iy, c);
    textCenter(cx, TAB_Y + 42, TAB_NAMES[i], F_SMALL, a ? C_WHITE : C_DIM);
  }
}

// ---------------------------------------------------------------- thermal: the image, then one pill
const int IMG_X = 12, IMG_Y_TFT = 62, IMG_W = 216, IMG_H = 150, IMG_R = 12;
// Bilinear upscale of the 32x24 frame into the rounded card (any size: each output pixel
// blends its four nearest readings), then the corners are cut back to the page colour.
void renderHeatImage() {
  // The ramp spans at least 6 C: a flat room stays in the greens and only something a few
  // degrees warmer than its surroundings climbs into rose (rose means "found" on every page).
  float span = max(tMax - tMin, 6.0f);
  for (int oy = 0; oy < IMG_H; oy++) {
    float v = constrain((oy + 0.5f) * H / IMG_H - 0.5f, 0.0f, H - 1.0f);
    int y0 = (int)v, y1 = min(y0 + 1, H - 1); float fy = v - y0;
    const float *r0 = frame + y0 * W, *r1 = frame + y1 * W;
    for (int ox = 0; ox < IMG_W; ox++) {
      float u = constrain((ox + 0.5f) * W / IMG_W - 0.5f, 0.0f, W - 1.0f);
      int x0 = (int)u, x1 = min(x0 + 1, W - 1); float fx = u - x0;
      float t = (r0[x0] * (1 - fx) + r0[x1] * fx) * (1 - fy) + (r1[x0] * (1 - fx) + r1[x1] * fx) * fy;
      int lvl = constrain((int)((t - tMin) / span * 63.99f), 0, 63);
      px(IMG_X + ox, IMG_Y_TFT + oy) = heatLut[lvl];
    }
  }
  int hx, hy; float hdc;
  if (heatSpot(hx, hy, hdc)) {           // the heat detector's spot (the app's, or the board's own rule)
    int cx = IMG_X + (hx + 0.5f) * IMG_W / W, cy = IMG_Y_TFT + (hy + 0.5f) * IMG_H / H;
    discAA(cx, cy, 22, C_ROSE, 0.35f);
    circleAA(cx, cy, 10, C_WHITE, 2);
    discAA(cx, cy, 7, C_ROSE);
  }
  for (int j = 0; j < IMG_R; j++)        // round the corners
    for (int i = 0; i < IMG_R; i++) {
      float d = hypotf(IMG_R - i - 0.5f, IMG_R - j - 0.5f) - IMG_R;
      if (d < 0) continue;
      float a = min(1.0f, d + 0.5f);
      blend(IMG_X + i, IMG_Y_TFT + j, C_BG, a); blend(IMG_X + IMG_W - 1 - i, IMG_Y_TFT + j, C_BG, a);
      blend(IMG_X + i, IMG_Y_TFT + IMG_H - 1 - j, C_BG, a); blend(IMG_X + IMG_W - 1 - i, IMG_Y_TFT + IMG_H - 1 - j, C_BG, a);
    }
}

void renderThermal() {
  char buf[32];
  eyebrow("Thermal");
  if (!thermalOk) {
    card(IMG_X, IMG_Y_TFT, IMG_W, IMG_H);
    textCenter(120, 130, "No camera", F_TITLE, C_TEXT);
    textCenter(120, 152, "Plug it into a Grove port.", F_SMALL, C_MUTED);
    return;
  }
  renderHeatImage();
  // one verdict about cameras: the board's own R rule standalone, the phone's R/A/S when linked.
  // (The frame says "Possible tracker"; the heat rule looks for cameras, so it says camera.)
  int v = heatLevel();
  const char *t = v >= 2 ? "Likely camera" : v == 1 ? "Possible camera" : "Nothing warm";
  int hx, hy; float hdc;
  bool sp = heatSpot(hx, hy, hdc);
  if (sp) snprintf(buf, sizeof(buf), "+%.1f C", hdc); else snprintf(buf, sizeof(buf), "%.0f C", tMax);
  bool lead = v >= 1;
  pill(12, 222, 216, 40, lead ? C_WHITE : C_BTN_DARK);
  int rw = textW(buf, F_TEXT);
  textFit(28, 247, t, F_BOLD, lead ? C_INK : C_TEXT, 216 - 32 - rw - 10);
  textRight(212, 247, buf, F_TEXT, lead ? C_INK : C_TEXT);
}

// ---------------------------------------------------------------- sweep
// Where a device sits on the radar: distance follows RSSI (close = near the centre); the
// angle is fixed per address so a dot does not jump around between redraws. The angle means nothing.
float dotAngle(const uint8_t *mac) { return (mac[5] * 37 + mac[4] * 11) % 360 * DEG_TO_RAD; }
float dotDist(int rssi, int R) { return R * (0.25f + 0.7f * (1 - constrain((rssi + 90) / 55.0f, 0.0f, 1.0f))); }

void renderReady() {
  char buf[24];
  eyebrow("Wi-Fi / BLE");
  glass(12, 66, 26, 26, 8, 0.18f, C_WHITE);
  icoRadar(17, 71, C_WHITE);
  textAt(46, 85, "Ready to sweep", F_TITLE, C_WHITE);
  card(12, 104, 216, 96);
  const char *lab[3] = {"LAST SWEEP", "FLAGGED", "NEARBY"};
  for (int i = 0; i < 3; i++) textSpaced(26, 132 + i * 26, lab[i], F_SMALL, C_MUTED, 1);
  if (!lastSweepAt) strcpy(buf, "Not yet");
  else {
    uint32_t m = (millis() - lastSweepAt) / 60000;
    if (m < 1) strcpy(buf, "Just now"); else if (m < 60) snprintf(buf, sizeof(buf), "%u min ago", (unsigned)m); else snprintf(buf, sizeof(buf), "%u h ago", (unsigned)(m / 60));
  }
  textRight(214, 132, buf, F_TEXT, C_TEXT);
  if (!lastSweepAt) strcpy(buf, "-"); else snprintf(buf, sizeof(buf), "%d device%s", lastSweepFlagged, lastSweepFlagged == 1 ? "" : "s");
  textRight(214, 158, buf, F_TEXT, lastSweepFlagged ? C_ROSE : C_TEXT);
  int near = devTotal + tftTagCount;
  snprintf(buf, sizeof(buf), "%d signal%s", near, near == 1 ? "" : "s");
  textRight(214, 184, buf, F_TEXT, C_TEXT);
  pill(12, 218, 216, 42, C_WHITE);
  int w = 18 + 8 + spacedW("START SWEEP", F_BOLD, 1);
  icoRadar(120 - w / 2, 231, C_INK);
  textSpaced(120 - w / 2 + 26, 245, "START SWEEP", F_BOLD, C_INK, 1);
}

void renderSweeping() {
  eyebrow("Sweeping");
  const int cx = 120, cy = 160, R = 84;
  circleAA(cx, cy, R, C_DIM, 1.4f); circleAA(cx, cy, R * 0.66f, C_LINE, 1.2f); circleAA(cx, cy, R * 0.33f, C_LINE, 1.2f);
  float beam = (millis() - sweepStartAt) / 2000.0f * 2 * PI;   // one turn every 2 s
  float a1 = fmodf(beam, 2 * PI);
  for (int y = -R; y <= R; y++)                                // the lit wedge trailing the beam
    for (int x = -R; x <= R; x++) {
      if (x * x + y * y > R * R) continue;
      float a = atan2f(x, -y); if (a < 0) a += 2 * PI;          // clockwise from the top, like the beam
      float behind = a1 - a; if (behind < 0) behind += 2 * PI;
      if (behind < 0.9f) blend(cx + x, cy + y, C_WHITE, 0.16f * (1 - behind / 0.9f));
    }
  float ex = cx + R * sinf(a1), ey = cy - R * cosf(a1);
  for (int k = 0; k <= 80; k++) { float t = k / 80.0f; discAA(cx + (ex - cx) * t, cy + (ey - cy) * t, 0.9f, C_WHITE); }
  discAA(cx, cy, 4, C_WHITE);
  int n = min(candCount, 10);
  for (int i = 0; i < n; i++) {                                // a device shows once the beam has passed it
    const Cand &c = cands[i];
    float a = dotAngle(c.mac);
    if (beam < a) continue;
    float d = dotDist(c.rssi, R);
    discAA(cx + d * sinf(a), cy - d * cosf(a), 5, c.weight >= VENDOR_ALERT_PCT ? C_ROSE : C_DIM);
  }
}

// One device row: the result's top device, and the Log rows
void deviceRow(int y, char radio, const char *name, const char *sub, int rssi, bool flagged) {
  iconCircle(30, y + 20, 13, flagged ? C_ROSE : C_CIRCLE, radio, C_WHITE);
  textFit(52, y + 17, name, F_BOLD, C_TEXT, 136);
  textDot(52, y + 33, nearWord(rssi), sub, F_SMALL, C_MUTED);
  bars(198, y + 22, rssi, C_TEXT);
}

int resultRowIdx = -1;
void renderResult() {
  char buf[24];
  eyebrow("Sweeping");
  int flagged = flaggedCands();
  bool alert = flagged > 0;
  const int cx = 120, cy = 132, R = 70;
  circleAA(cx, cy, R, C_DIM, 1.6f);
  if (alert) discAA(cx, cy, 50, C_ROSE_DISC);
  else { discAA(cx, cy, 50, C_CARD); circleAA(cx, cy, 50, C_EDGE, 1.2f); }
  int n = min(candCount, 8);
  for (int i = 0; i < n; i++) {                                 // devices on the outer ring
    float a = dotAngle(cands[i].mac);
    discAA(cx + R * sinf(a), cy - R * cosf(a), 4, cands[i].weight >= VENDOR_ALERT_PCT ? C_ROSE : C_DIM);
  }
  int seen = devTotal > candCount ? devTotal : candCount;
  textCenter(cx, cy - 2, alert ? "High Risk" : candCount || devTotal ? "Quiet" : "Listening", F_TITLE, C_WHITE);
  if (alert) snprintf(buf, sizeof(buf), "%d Found", flagged); else snprintf(buf, sizeof(buf), "%d devices", seen);
  textCenter(cx, cy + 16, buf, F_TEXT, C_WHITE);
  // the top lead (or, quiet, the strongest device), tap for its detail
  resultRowIdx = -1;
  for (int i = 0; i < candCount && resultRowIdx < 0; i++) if (cands[i].weight >= VENDOR_ALERT_PCT) resultRowIdx = i;
  if (resultRowIdx < 0 && candCount) resultRowIdx = 0;
  if (resultRowIdx < 0) return;
  const Cand &c = cands[resultRowIdx];
  card(12, 214, 216, 50);
  deviceRow(219, c.radio, c.name, c.radio == 'W' ? "Wi-Fi" : "Bluetooth", c.rssi, c.weight >= VENDOR_ALERT_PCT);
  int total = max(1, alert ? flagged : candCount);
  cv.fillRoundRect(220, 222, 3, max(8, 34 / total), 1, C_WHITE);   // where this row sits in the list
}

int detailRssi(bool &heard) {
  for (int i = 0; i < candCount; i++) if (!memcmp(cands[i].mac, detailMac, 6)) { heard = true; return cands[i].rssi; }
  heard = false; return -90;
}
void renderDetail() {
  eyebrow(detailName);
  const int cx = 120, cy = 134, R = 72;
  circleAA(cx, cy, R, C_DIM, 1.4f); circleAA(cx, cy, R * 0.6f, C_LINE, 1.2f); circleAA(cx, cy, R * 0.22f, C_LINE, 1.2f);
  discAA(cx, cy, 3, C_WHITE);
  for (int i = 0; i < min(candCount, 8); i++) {                 // the others, faint
    if (!memcmp(cands[i].mac, detailMac, 6)) continue;
    float a = dotAngle(cands[i].mac), d = dotDist(cands[i].rssi, R);
    discAA(cx + d * sinf(a), cy - d * cosf(a), 3.5f, C_DIM);
  }
  bool heard; int r = detailRssi(heard);
  float a = dotAngle(detailMac), d = dotDist(r, R);
  int dx = cx + d * sinf(a), dy = cy - d * cosf(a);
  discAA(dx, dy, 11, C_ROSE, heard ? 0.35f : 0.15f);
  discAA(dx, dy, 6, heard ? C_ROSE : C_DIM);
  button(12, 220, 102, 42, "DISMISS", false);
  button(124, 220, 104, 42, "LOCATE", true);
}

// ---------------------------------------------------------------- locate (page 2)
void renderLocate() {
  char buf[24];
  float r, w, b; bool ws, bs;
  bool seen = getTarget(r, w, b, ws, bs);
  eyebrow(target.has ? target.name : "Locate");
  card(12, 64, 216, 142, 14, C_CARD_HI, C_CARD_HI);
  const int cx = 120, cy = 135, R = 52;
  float pct = seen ? constrain((r - RSSI_FAR) / (float)(RSSI_CLOSE - RSSI_FAR), 0.0f, 1.0f) : 0;
  discAA(cx, cy, R - 4, C_BTN_DARK);
  circleAA(cx, cy, R - 8, C_LINE, 1.2f);
  ring(cx, cy, R, 7, pct, C_ROSE, C_TRACK);
  if (!target.has) {
    textCenter(cx, cy + 2, target.mode == TM_NONE ? "No target" : "No lead", F_TITLE, C_WHITE);
    textCenter(cx, cy + 18, "Pick one on Sweep", F_SMALL, C_MUTED);
  } else if (!seen) {
    textCenter(cx, cy + 2, "Not heard", F_TITLE, C_WHITE);
    textCenter(cx, cy + 18, "Move slowly", F_SMALL, C_MUTED);
  } else {
    snprintf(buf, sizeof(buf), "%s", proximityLabel(r));
    for (char *p = buf + 1; *p; p++) *p = tolower(*p);          // "VERY CLOSE" reads "Very close"
    textCenter(cx, cy + 3, buf, F_PAGE, C_WHITE);
    snprintf(buf, sizeof(buf), "%d dBm", (int)lroundf(r));
    textCenter(cx, cy + 20, buf, F_TEXT, C_WHITE);
  }
  button(12, 220, 102, 42, "DISMISS", false);
  button(124, 220, 104, 42, "FOUND", true);
}

// ---------------------------------------------------------------- log (page 3): leads and trackers together
struct LogItem { uint8_t mac[6]; char radio; const char *name; int rssi; bool flagged; };
LogItem logItems[3]; int logShown = 0;
const int LOG_Y = 116, LOG_H = 48;
void renderLog() {
  char buf[40];
  eyebrow("Log");
  // Wi-Fi leads from the candidates (Bluetooth candidates are the trackers, listed from tags)
  LogItem all[MAX_CAND + SHOW_TAG]; int n = 0, flagged = 0; bool tagAway = false, wifiLead = false;
  for (int i = 0; i < candCount; i++) {
    const Cand &c = cands[i];
    if (c.radio != 'W' || c.weight < VENDOR_ALERT_PCT) continue;
    LogItem &it = all[n++]; memcpy(it.mac, c.mac, 6); it.radio = 'W'; it.name = c.name; it.rssi = c.rssi; it.flagged = true;
    flagged++; wifiLead = true;
  }
  for (int i = 0; i < tftTagCount; i++) {
    const Tag &t = tftTags[i];
    LogItem &it = all[n++]; memcpy(it.mac, t.mac, 6); it.radio = 'B'; it.name = TAG_NAMES[t.kind]; it.rssi = t.rssi; it.flagged = tagSuspect(t);
    if (it.flagged) { flagged++; tagAway = true; }
  }
  for (int i = 1; i < n; i++) for (int j = i; j > 0; j--) {     // flagged first, then the strongest
    const LogItem &a = all[j - 1], &b = all[j];
    if ((b.flagged && !a.flagged) || (b.flagged == a.flagged && b.rssi > a.rssi)) { LogItem t = all[j]; all[j] = all[j - 1]; all[j - 1] = t; } else break;
  }
  card(12, 62, 216, 46, 12, C_CARD_HI, C_CARD_HI);
  const char *title = tagAway ? "A tracker is here" : wifiLead ? "Possible camera" : n ? "Nothing flagged" : "Nothing found yet";
  textAt(24, 83, title, F_TITLE, C_WHITE);
  snprintf(buf, sizeof(buf), "%d found, %d unflagged", n, n - flagged);
  textAt(24, 99, buf, F_SMALL, C_MUTED);
  logShown = min(n, 3);
  for (int i = 0; i < logShown; i++) logItems[i] = all[i];
  if (!logShown) return;
  card(12, LOG_Y - 2, 216, 6 + logShown * LOG_H, 12, C_CARD_HI, C_CARD_HI);
  for (int i = 0; i < logShown; i++) {
    const LogItem &it = logItems[i]; int y = LOG_Y + i * LOG_H;
    if (i) cv.drawFastHLine(24, y, 192, C_DIM);
    snprintf(buf, sizeof(buf), "%d dBm", it.rssi);
    deviceRow(y + 3, it.radio, it.name, buf, it.rssi, it.flagged);
  }
}

// ---------------------------------------------------------------- settings (overlay)
const int SET_X[2] = {12, 124}, SET_Y[2] = {62, 168}, SET_W = 104, SET_H = 100;
void toggle(int x, int y, bool on) {
  pill(x, y, 40, 22, on ? C_ROSE : C_PILL);
  discAA(on ? x + 29 : x + 11, y + 11, 8, on ? C_INK : C_MUTED);
  if (on) discAA(x + 29, y + 11, 7, C_ROSE_DEEP);
}
void radioMark(int cx, int cy, bool on) {
  if (on) { discAA(cx, cy, 9, C_ROSE); icoCheck(cx - 6, cy - 4, C_WHITE); }
  else circleAA(cx, cy, 9, C_DIM, 1.4f);
}
void renderSettings() {
  eyebrow("Settings");
  for (int k = 0; k < 4; k++) {
    int x = SET_X[k % 2], y = SET_Y[k / 2];
    bool sel = (k == 2 && sweepConstant) || (k == 3 && !sweepConstant);
    card(x, y, SET_W, SET_H, 12, C_CARD, sel ? C_DIM : C_EDGE);
  }
  int x = SET_X[0], y = SET_Y[0];
  icoVibrate(x + 10, y + 14, C_WHITE); toggle(x + 54, y + 10, hapticOn);
  textAt(x + 10, y + 64, "Haptics", F_BOLD, C_WHITE); textAt(x + 10, y + 82, hapticOn ? "On" : "Off", F_SMALL, C_MUTED);
  x = SET_X[1];
  icoBell(x + 10, y + 13, C_WHITE); toggle(x + 54, y + 10, soundOn);
  textAt(x + 10, y + 64, "Sound", F_BOLD, C_WHITE); textAt(x + 10, y + 82, soundOn ? "On" : "Off", F_SMALL, C_MUTED);
  x = SET_X[0]; y = SET_Y[1];
  icoRadar(x + 10, y + 12, C_WHITE); radioMark(x + 84, y + 20, sweepConstant);
  textAt(x + 10, y + 56, "Constant", F_BOLD, C_WHITE); textAt(x + 10, y + 72, "sweep", F_BOLD, C_WHITE); textAt(x + 10, y + 88, "Always on", F_SMALL, C_MUTED);
  x = SET_X[1];
  icoNav(x + 12, y + 12, C_WHITE); radioMark(x + 84, y + 20, !sweepConstant);
  textAt(x + 10, y + 56, "On demand", F_BOLD, C_WHITE); textAt(x + 10, y + 72, "sweep", F_BOLD, C_WHITE); textAt(x + 10, y + 88, "You start it", F_SMALL, C_MUTED);
}

// ---------------------------------------------------------------- 911 confirm
// The board has no way to call. It asks the linked phone to (SOS line); the app then calls or
// texts the emergency contact it keeps. A confirm sheet first, so a pocket tap calls no one.
const int SOS_CALL_X = 124, SOS_BTN_Y = 192;
void renderSosAsk() {
  for (int i = 0; i < TW * TH; i++) cv.buf()[i] = mix(cv.buf()[i], C_BLACK, 0.7f);
  card(12, 78, 216, 170, 16, C_CARD_HI, C_CARD_HI);
  pill(24, 92, 50, 22, C_ROSE_PILL); icoHandset(33, 98, C_WHITE); textAt(47, 107, "911", F_BADGE, C_WHITE);
  textAt(24, 140, phoneConnected ? "Call for help?" : "No phone linked", F_PAGE, C_WHITE);
  textAt(24, 160, phoneConnected ? "Your phone calls your" : "Link the app to call", F_SMALL, C_MUTED);
  textAt(24, 174, phoneConnected ? "emergency contact." : "from here.", F_SMALL, C_MUTED);
  if (phoneConnected) {
    button(24, SOS_BTN_Y, 90, 42, "CANCEL", false);
    pill(SOS_CALL_X, SOS_BTN_Y, 92, 42, C_ROSE);
    textSpaced(SOS_CALL_X + (92 - spacedW("CALL", F_BOLD, 1)) / 2, SOS_BTN_Y + 26, "CALL", F_BOLD, C_WHITE, 1);
  } else button(24, SOS_BTN_Y, 192, 42, "OK", false);
}

// ---------------------------------------------------------------- before the UI: start, pairing, lock
void renderSplash() {
  beginFrame(true);
  glass(82, 100, 76, 76, 20, 0.22f, C_WHITE);
  icoFlower(105, 123, C_WHITE);
  textCenter(120, 212, "Starting up", F_TITLE, C_WHITE);
  pill(60, 228, 120, 3, mix(C_HAZE_MOSS, C_WHITE, 0.25f));
  pill(60, 228, 48, 3, C_WHITE);
}

void renderPairing() {
  beginFrame(true);
  renderHeader(false);
  eyebrow("Pairing");
  glass(12, 66, 36, 36, 10, 0.2f, C_WHITE);
  aaDraw(20, 74, 20, 20, C_WHITE, [](GFXcanvas1 &g) { for (int r = 24; r <= 28; r++) g.drawCircleHelper(32, 8, r, 0x8, 1); g.fillRoundRect(2, 0, 12, 16, 4, 1); g.fillRoundRect(22, 22, 16, 12, 4, 1); });
  textAt(12, 134, "Pair with your phone", F_TITLE, C_WHITE);
  textAt(12, 151, "Enter this code in the IRIS app", F_SMALL, C_MUTED);
  const char *code = toastMsg + 5;                               // "CODE 123456"
  for (int i = 0; i < 6 && code[i]; i++) {
    int x = 12 + i * 34 + (i >= 3 ? 10 : 0);
    glass(x, 166, 30, 44, 6, 0.14f, C_WHITE);
    char d[2] = {code[i], 0};
    textCenter(x + 15, 200, d, F_BIG, C_WHITE);
  }
  uint32_t left = pairLeftMs();
  pill(12, 226, 216, 3, mix(C_HAZE_DARK, C_WHITE, 0.25f));
  pill(12, 226, max(3, (int)(216.0f * left / toastMs)), 3, C_WHITE);
  textAt(12, 250, "Waiting for your phone...", F_SMALL, C_MUTED);
  char buf[8]; snprintf(buf, sizeof(buf), "%u:%02u", (unsigned)(left / 60000), (unsigned)(left / 1000 % 60));
  textRight(228, 250, buf, F_SMALL, C_MUTED);
}

const int KEY_X[3] = {12, 86, 160}, KEY_Y0 = 152, KEY_W = 68, KEY_H = 32, KEY_DY = 40;
void renderLocked() {
  beginFrame(true);
  renderHeader(false);
  eyebrow("Locked");
  icoLock(216, 43, C_MUTED);
  textAt(12, 84, "Enter your code", F_TITLE, C_WHITE);
  for (int i = 0; i < 4; i++) {
    if (i < lockLen) discAA(18 + i * 24, 104, 5, C_WHITE); else circleAA(18 + i * 24, 104, 5, C_MUTED, 1.2f);
  }
  textAt(12, 132, "4-digit security code", F_SMALL, C_MUTED);
  const char *keys = "123456789<0>";
  for (int k = 0; k < 12; k++) {
    int x = KEY_X[k % 3], y = KEY_Y0 + (k / 3) * KEY_DY;
    if (keys[k] == '>') { cv.fillRoundRect(x, y, KEY_W, KEY_H, 8, C_WHITE); icoCheck(x + KEY_W / 2 - 7, y + 11, C_INK); continue; }
    glass(x, y, KEY_W, KEY_H, 8, 0.16f, C_WHITE);
    if (keys[k] == '<') icoBackspace(x + KEY_W / 2 - 9, y + 10, C_WHITE);
    else { char d[2] = {keys[k], 0}; textCenter(x + KEY_W / 2, y + 23, d, F_TITLE, C_WHITE); }
  }
}

// ---------------------------------------------------------------- toast
const int TOAST_Y = 136;
void renderToast() {
  char buf[40];
  snprintf(buf, sizeof(buf), "%s", toastMsg);
  for (char *p = buf + 1; *p; p++) *p = tolower(*p);   // the OLED's "SOUND OFF" reads "Sound off" here
  int w = min(textW(buf, F_TITLE) + 40, TW - 16);
  pill((TW - w) / 2, TOAST_Y + 4, w, 40, C_CARD_HI, C_DIM);
  textFit((TW - w) / 2 + 20, TOAST_Y + 31, buf, F_TITLE, C_WHITE, w - 40);
}

// ---------------------------------------------------------------- discreet mode: a power bank
// (2026-11-24, see setDiscreet in Phygital.ino; face redrawn 2026-12-05 from the frames'
// "Charging" screen, Aaron: "the battery charging is the hide / discreet mode"). Off USB it is
// a ring and a percentage that slowly falls, like a power bank in a bag; on USB it says
// Charging and the number climbs (decoyPercent(), usbPowered() in Phygital.ino). Dark when
// asleep. No phygital words, tabs or 911 pill.
void renderDecoy() {
  if (!decoyAwake()) { for (int i = 0; i < TW * TH; i++) cv.buf()[i] = C_BLACK; return; }
  for (int i = 0; i < TW * TH; i++) cv.buf()[i] = C_BG;
  int p = decoyPercent();
  bool usb = usbPowered();
  int cy = usb ? 122 : 150;                                       // alone, the ring sits in the middle
  ring(120, cy, 72, 6, p / 100.0f, C_WHITE, C_TRACK);
  char buf[24]; snprintf(buf, sizeof(buf), "%d", p);
  int w = textW(buf, F_BIG), w2 = textW("%", F_TEXT);
  textAt(120 - (w + w2 + 3) / 2, cy + 14, buf, F_BIG, C_WHITE);
  textAt(120 - (w + w2 + 3) / 2 + w + 3, cy + 14, "%", F_TEXT, C_WHITE);
  if (!usb) return;
  const char *t = p >= 100 ? "Charged" : "Charging";
  int tw = textW(t, F_TITLE) + 18;
  icoBolt(120 - tw / 2, 222, C_WHITE);
  textAt(120 - tw / 2 + 18, 236, t, F_TITLE, C_WHITE);
  textDot(120 - (textW("USB-C", F_SMALL) + 9 + textW("20 W", F_SMALL)) / 2, 256, "USB-C", "20 W", F_SMALL, C_MUTED);
  int mins = (100 - p) * DECOY_CHARGE_S_PER_PCT / 60;
  if (p >= 100) strcpy(buf, "Full");
  else if (mins >= 60) snprintf(buf, sizeof(buf), "Full in %d h %d m", mins / 60, mins % 60);
  else snprintf(buf, sizeof(buf), "Full in %d m", max(1, mins));
  textCenter(120, 274, buf, F_SMALL, C_MUTED);
}

// ---------------------------------------------------------------- frame
// Which screen is up: a change repaints everything (tabs, header, content)
uint32_t screenId() {
  if (discreet) return 900;
  if (locked) return 800 + (sosAsk ? 1000 : 0);
  if (pairingUp()) return 700 + (sosAsk ? 1000 : 0);
  uint32_t s = page * 10 + (page == 1 ? sweepView : 0);
  if (settingsOpen) s = 500;
  if (sosAsk) s += 1000;
  return s;
}

void renderAll() {
  if (discreet) { renderDecoy(); return; }
  tftTagCount = tagSnapshot(tftTags, SHOW_TAG);
  if (locked) renderLocked();
  else if (pairingUp()) renderPairing();
  else {
    beginFrame(false);
    renderHeader(true);
    if (settingsOpen) renderSettings();
    else switch (page) {
      case 0: renderThermal(); break;
      case 1: if (sweepView == SV_READY) renderReady(); else if (sweepView == SV_SWEEPING) renderSweeping(); else if (sweepView == SV_DETAIL) renderDetail(); else renderResult(); break;
      case 2: renderLocate(); break;
      default: renderLog(); break;
    }
    renderTabs();
  }
  if (sosAsk) renderSosAsk();
  if (toastUp()) renderToast();
}

uint32_t contentSignature() {
  uint32_t h = sigAdd(2166136261u, screenId());
  if (sosAsk) return sigAdd(h, phoneConnected);
  if (locked) return sigAdd(h, lockLen);
  if (pairingUp()) return sigAdd(h, pairLeftMs() / 1000);
  if (settingsOpen) return sigAdd(sigAdd(sigAdd(h, hapticOn), soundOn), sweepConstant);
  switch (page) {
    case 0: { int hx, hy; float hdc; bool sp = heatSpot(hx, hy, hdc); h = sigAdd(h, thermalOk); h = sigAdd(h, heatLevel()); h = sigAdd(h, sp); h = sigAdd(h, sp ? (int)(hdc * 10) : 0); h = sigAdd(h, (int)tMax); } break;
    case 1:
      if (sweepView == SV_SWEEPING) { h = sigAdd(h, millis() / 100); break; }   // the beam turns
      if (sweepView == SV_READY) { Tag l[SHOW_TAG]; h = sigAdd(h, lastSweepAt ? (millis() - lastSweepAt) / 60000 : 0); h = sigAdd(h, devTotal); h = sigAdd(h, tagSnapshot(l, SHOW_TAG)); break; }
      h = sigAdd(h, candCount); h = sigAdd(h, devTotal);
      for (int i = 0; i < candCount && i < 8; i++) { h = sigAdd(h, cands[i].weight); h = sigAdd(h, cands[i].rssi); h = sigAdd(h, cands[i].mac[5]); } break;
    case 2: { float r, w, b; bool ws, bs; bool seen = getTarget(r, w, b, ws, bs);
            h = sigAdd(h, target.has); h = sigAdd(h, target.mode); h = sigAdd(h, seen); h = sigAdd(h, seen ? (int)lroundf(r) : 0); h = sigAdd(h, target.mac[5]); } break;
    default: { Tag l[SHOW_TAG]; int n = tagSnapshot(l, SHOW_TAG); h = sigAdd(h, n); h = sigAdd(h, candCount);
            for (int i = 0; i < n && i < 4; i++) { h = sigAdd(h, l[i].kind); h = sigAdd(h, l[i].state); h = sigAdd(h, l[i].rssi / 3); }
            for (int i = 0; i < candCount && i < 8; i++) { h = sigAdd(h, cands[i].weight); h = sigAdd(h, cands[i].rssi / 3); } } break;
  }
  return h;
}
uint32_t headerSignature() { return sigAdd(sigAdd(2166136261u, phoneConnected), decoyPercent()); }

// ---------------------------------------------------------------- touch handling
bool in(int x, int y, int x0, int y0, int w, int h) { return x >= x0 && x < x0 + w && y >= y0 && y < y0 + h; }

void lockTap(int x, int y) {
  const char *keys = "123456789<0>";
  for (int k = 0; k < 12; k++) {
    if (!in(x, y, KEY_X[k % 3] - 3, KEY_Y0 + (k / 3) * KEY_DY - 4, KEY_W + 6, KEY_H + 8)) continue;
    char c = keys[k];
    if (c == '<') { if (lockLen) lockEntry[--lockLen] = 0; }
    else if (c != '>' && lockLen < 4) { lockEntry[lockLen++] = c; lockEntry[lockLen] = 0; }
    if (c == '>' || lockLen == 4) {
      if (!strcmp(lockEntry, lockCode)) { locked = false; Serial.println("TOUCH lock -> unlocked"); }
      else { showToast("WRONG CODE"); Serial.println("TOUCH lock -> wrong code"); }
      lockLen = 0; lockEntry[0] = 0;
    }
    return;
  }
}

void finishSweep() {
  sweepView = SV_RESULT; lastSweepAt = millis(); lastSweepFlagged = flaggedCands();
  for (int i = 0; i < tftTagCount; i++) if (tagSuspect(tftTags[i])) lastSweepFlagged++;
  if (soundOn && !discreet) tone(BUZZER_PIN, 2400, 60);
  Serial.printf("TOUCH sweep done: %d flagged\n", lastSweepFlagged);
}

void tftTap(int x, int y) {
  if (discreet) { decoyWakeAt = millis(); return; }   // power bank: a tap only lights the battery
  if (sosAsk) {                                        // the confirm sheet takes every tap
    if (phoneConnected && in(x, y, SOS_CALL_X - 4, SOS_BTN_Y - 4, 100, 50)) {
      emitLine("SOS,touch");                           // the app calls / texts the emergency contact
      showToast("ASKING PHONE", 3000);
      Serial.println("TOUCH 911 -> SOS sent to the phone");
    } else Serial.println("TOUCH 911 -> cancelled");
    sosAsk = false;
    return;
  }
  if (in(x, y, SOS_X - 6, 0, SOS_W + 12, HDR_H)) {    // 911 pill (also on the lock and pairing screens)
    sosAsk = true; sosAskAt = millis(); Serial.println("TOUCH 911 -> confirm");
    return;
  }
  if (locked) { lockTap(x, y); return; }
  if (pairingUp()) return;
  if (y < HDR_H && x >= BATT_X0 - 4 && x < BATT_X1) {  // the battery: Hide -> the power bank decoy
    Serial.println("TOUCH hide");
    setDiscreet(true, "touch");
    return;
  }
  if (y >= TAB_Y) {                                    // tabs (same pages as PAGE,n / the button)
    int t = constrain(x / 60, 0, 3);
    if (t == 3) { settingsOpen = true; settingsPage = page; Serial.println("TOUCH tab -> settings"); return; }
    bool wasHere = !settingsOpen && activeTab() == t;
    settingsOpen = false;
    uint8_t p = t == 0 ? 1 : t == 1 ? 0 : 3;
    if (t == 0 && (wasHere || page == 2)) sweepView = sweepConstant ? SV_RESULT : SV_READY;   // Sweep again = its first screen
    page = p;
    Serial.printf("TOUCH tab -> page %s\n", PAGE_NAMES[page]);
    return;
  }
  if (settingsOpen) {
    for (int k = 0; k < 4; k++) {
      if (!in(x, y, SET_X[k % 2], SET_Y[k / 2], SET_W, SET_H)) continue;
      if (k == 0) { hapticOn = !hapticOn; Serial.printf("TOUCH haptics -> %s\n", hapticOn ? "on" : "off"); }
      else if (k == 1) { soundOn = !soundOn; if (soundOn) tone(BUZZER_PIN, 2000, 40); Serial.printf("TOUCH sound -> %s\n", soundOn ? "on" : "off"); }
      else {
        sweepConstant = k == 2;
        sweepView = sweepConstant ? SV_RESULT : SV_READY;
        Serial.printf("TOUCH sweep mode -> %s\n", sweepConstant ? "constant" : "on demand");
      }
    }
    return;
  }
  if (page == 1) {
    if (sweepView == SV_READY && in(x, y, 12, 214, 216, 50)) { sweepView = SV_SWEEPING; sweepStartAt = millis(); Serial.println("TOUCH start sweep"); return; }
    if (sweepView == SV_SWEEPING) { finishSweep(); return; }   // a tap ends the radar early
    if (sweepView == SV_RESULT && resultRowIdx >= 0 && resultRowIdx < candCount && in(x, y, 12, 210, 216, 58)) {
      const Cand &c = cands[resultRowIdx];
      memcpy(detailMac, c.mac, 6); snprintf(detailName, sizeof(detailName), "%s", c.name);
      sweepView = SV_DETAIL; Serial.printf("TOUCH sweep row -> %s\n", c.name);
      return;
    }
    if (sweepView == SV_DETAIL && y >= 214 && y < 268) {
      if (x < 119) { sweepView = SV_RESULT; Serial.println("TOUCH dismiss"); }
      else {
        int idx = -1; for (int i = 0; i < candCount; i++) if (!memcmp(cands[i].mac, detailMac, 6)) idx = i;
        setTarget(detailMac, detailName, TM_FIXED, idx);
        page = 2; Serial.printf("TOUCH locate -> TARGET %s\n", detailName);
      }
    }
    return;
  }
  if (page == 2 && y >= 214 && y < 268) {              // DISMISS: back to the result; FOUND: stop locating
    if (x < 119) { page = 1; sweepView = SV_RESULT; Serial.println("TOUCH locate dismiss"); }
    else { clearTarget(TM_NONE); page = 1; sweepView = SV_RESULT; showToast("FOUND"); Serial.println("TOUCH found -> target none"); }
    return;
  }
  if (page == 3 && y >= LOG_Y && y < LOG_Y + logShown * LOG_H) {   // a log row: locate it
    const LogItem &it = logItems[(y - LOG_Y) / LOG_H];
    int idx = -1; for (int i = 0; i < candCount; i++) if (!memcmp(cands[i].mac, it.mac, 6)) idx = i;
    setTarget(it.mac, it.name, TM_FIXED, idx);
    page = 2; Serial.printf("TOUCH log row -> TARGET %s\n", it.name);
  }
}

void tftPollTouch() {
  uint32_t now = millis();
  if (now - lastPoll < 40) return;
  lastPoll = now;
  int x, y;
  bool down = touchPoint(x, y);
  static uint32_t downAt = 0; static bool holdFired = false;
  if (down && !touchDown) { downAt = now; holdFired = false; }
  if (down && !touchDown && now - lastTouchAt > 250) { lastTouchAt = now; tftTap(x, y); contentSig = 0; }
  // The way out of discreet mode on the board (2026-12-05): hold the decoy 3 s. Taps only light it.
  if (down && touchDown && discreet && !holdFired && now - downAt >= 3000) { holdFired = true; Serial.println("TOUCH hold 3 s -> discreet off"); setDiscreet(false, "touch hold"); }
  touchDown = down;
}

// State that moves on its own, checked every loop pass
void tftTick() {
  uint32_t now = millis();
  if (settingsOpen && page != settingsPage) settingsOpen = false;   // the button or the app moved the page
  if (sweepView == SV_SWEEPING && now - sweepStartAt >= SWEEP_VIEW_MS) finishSweep();
  if (sosAsk && now - sosAskAt > 15000) sosAsk = false;              // an unanswered sheet goes away
  // the lock comes back whenever discreet mode ends (someone may have picked up the "power bank")
  if (wasDiscreet && !discreet && strlen(lockCode) == 4) { locked = true; lockLen = 0; lockEntry[0] = 0; }
  if (discreet) sosAsk = false;
  wasDiscreet = discreet;
  // On demand: the radios rest unless something needs them (see the top of this file)
  // sweeping(): the app's SWEEP drops the phone while the board scans (board/sweep-handover), so the
  // link alone would not keep the radios on for it
  const char *why = sweepConstant ? "constant sweep" : phoneConnected ? "phone linked" : sweeping() ? "app sweep" : discreet ? "discreet"
                  : page == 2 ? "locating" : (page == 1 && sweepView == SV_SWEEPING) ? "sweep" : NULL;
  setRadiosPaused(!why, why ? why : "on-demand idle");
}

// ---------------------------------------------------------------- serial bench commands
// TFT,<hz> SPI clock - TFT,R,<0-3> rotation - TFT,I re-init - TFT,T test pattern -
// TFT,S / TFT,H software / hardware SPI - TFT,P pause the UI - TFT,V invert
void tftTestPattern() {
  cv.fillRect(0, 0, TW, 100, c565(255, 0, 0)); cv.fillRect(0, 100, TW, 100, c565(0, 255, 0)); cv.fillRect(0, 200, TW, 120, c565(0, 0, 255));
  cv.drawRect(0, 0, TW, TH, C_WHITE); cv.drawRect(4, 4, TW - 8, TH - 8, C_BLACK);
  textAt(20, 70, "TOP", F_BIG, C_WHITE); textAt(20, 170, "phygital", F_BIG, C_BLACK); textAt(20, 270, "BOTTOM", F_BIG, C_WHITE);
  push(0, 0, TW, TH);
  Serial.println("TFT test pattern: red TOP, green phygital, blue BOTTOM");
}
void tftCommand(const char *arg) {
  if (!tftOk) { Serial.println("TFT not running (no PSRAM?)"); return; }
  if (arg[0] == 'R' && arg[1] == ',') { tftRotation = constrain(atoi(arg + 2), 0, 3); tft.setRotation(tftRotation); Serial.printf("TFT rotation %d\n", tftRotation); }
  else if (arg[0] == 'I') { tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); tft.invertDisplay(true); Serial.println("TFT re-init"); }
  else if (arg[0] == 'T') { tftTestPattern(); return; }
  else if (arg[0] == 'P') { tftPaused = !tftPaused; Serial.printf("TFT ui %s\n", tftPaused ? "paused" : "running"); return; }
  else if (arg[0] == 'V') { static bool inv = true; inv = !inv; tft.invertDisplay(inv); Serial.printf("TFT invert %d\n", inv); return; }
  else if (arg[0] == 'S') { tftp = &tftSw; tft.begin(); tft.setRotation(tftRotation); tft.invertDisplay(true); Serial.println("TFT software SPI"); }
  else if (arg[0] == 'H') { tftp = &tftHw; tft.begin(TFT_SPI_HZ); tft.setRotation(tftRotation); tft.invertDisplay(true); Serial.println("TFT hardware SPI"); }
  else { long hz = atol(arg); if (hz >= 1000000) { tft.setSPISpeed(hz); Serial.printf("TFT spi %ld Hz\n", hz); } }
  drawnScreen = 0xFFFFFFFF;
}

// ---------------------------------------------------------------- entry points
void tftSetup() {
  pinMode(TOUCH_RST, OUTPUT); digitalWrite(TOUCH_RST, LOW); delay(10); digitalWrite(TOUCH_RST, HIGH);
  SPI.begin(SCK, -1, MOSI, -1);                     // no MISO: D9 is the DC line
  delay(150);                                        // let the panel's own reset finish before the init sequence
  tft.begin(TFT_SPI_HZ);
  tft.setRotation(TFT_ROTATION);
  tft.invertDisplay(true);                          // this IPS panel shows inverted colours without INVON (Raul, 2026-11-20)
  tft.fillScreen(C_BG);
  cv.alloc();
  bgFlat = (uint16_t *)ps_malloc((size_t)TW * TH * 2);
  bgHaze = (uint16_t *)ps_malloc((size_t)TW * TH * 2);
  if (!cv.buf() || !bgFlat || !bgHaze) {
    Serial.printf("TFT: no PSRAM for the canvas (psram %u bytes); build with PSRAM=opi\n", (unsigned)ESP.getPsramSize());
    return;
  }
  aa = new GFXcanvas1(AA_W, AA_H);                  // 7.7 kB internal RAM
  renderFlat(bgFlat);
  renderHaze(bgHaze);
  for (int i = 0; i < 64; i++) {   // the page's own ramp: cold is a dark green, warm climbs through rose to white
    // 2026-12-01 (Raul): the coldest stop was 0x050D09, which read as black; it now starts at a visible dark
    // green, the same five stops as the phone's thermal view (app Tools.kt / iOS Tools.swift)
    static const uint8_t st[5][3] = {{0x12, 0x30, 0x1F}, {0x3C, 0x55, 0x48}, {0x8F, 0x2A, 0x48}, {0xE4, 0x55, 0x7D}, {0xFF, 0xE6, 0xEE}};
    float v = i / 63.0f * 4; int k = min((int)v, 3); float t = v - k;
    heatLut[i] = c565(st[k][0] + (st[k + 1][0] - st[k][0]) * t, st[k][1] + (st[k + 1][1] - st[k][1]) * t, st[k][2] + (st[k + 1][2] - st[k][2]) * t);
  }
  delay(200);                                        // FT6336 needs ~200 ms after reset before it answers
  Wire.beginTransmission(TOUCH_ADDR); Wire.write(0x00);   // a register address, not an empty write (see hapticProbe)
  bool touchOk = Wire.endTransmission() == 0;
  if (touchOk) { Wire.beginTransmission(TOUCH_ADDR); Wire.write(0xA4); Wire.write(0x00); Wire.endTransmission(); }   // polling mode
  tftOk = true;
  locked = strlen(lockCode) == 4;                   // TFT_LOCK_CODE: ask for it at boot
  wasDiscreet = discreet;
  Serial.printf("TFT started (ILI9341 %d x %d, canvas in PSRAM, build %s), touch %s at 0x%02X, lock %s\n", TW, TH, TFT_BUILD,
                touchOk ? "found" : "NOT found", TOUCH_ADDR, locked ? "on" : "off");
  if (discreet) { renderDecoy(); push(0, 0, TW, TH); return; }   // booted in discreet mode: no splash
  renderSplash();
  push(0, 0, TW, TH);
}

void tftLoop(bool newFrame) {
  if (!tftOk) return;
  tftPollTouch();
  tftTick();
  if (tftPaused) return;
  uint32_t now = millis();
  // Self-heal (2026-11-20): on the bench the UI showed after boot and later went blank until a
  // re-init. Whatever resets or sleeps the panel, every 2 s re-send the four commands that
  // bring an ILI9341 back from its reset state and push the whole canvas again. Identical
  // pixels, so nothing visible happens when the panel was fine; ~30 ms at 40 MHz.
  static uint32_t lastHeal = 0;
  if (now - lastHeal >= 2000) {
    lastHeal = now;
    uint8_t fmt = 0x55;                                 // 16-bit pixels
    tft.sendCommand(0x11);                              // sleep out
    tft.sendCommand(0x3A, &fmt, 1);                     // pixel format
    tft.setRotation(tftRotation);                       // MADCTL
    tft.sendCommand(0x21);                              // inversion on (IPS panel)
    tft.sendCommand(0x29);                              // display on
    renderAll();
    push(0, 0, TW, TH);
    contentSig = contentSignature(); headerSig = headerSignature(); drawnScreen = screenId(); lastDraw = now;
    toastWasUp = toastUp();
    return;
  }
  if (discreet) {                                       // power bank: repaint when it wakes, sleeps, (un)plugs or the % changes
    static uint32_t decoySig = 0;
    uint32_t s = sigAdd(sigAdd(sigAdd(2166136261u, decoyAwake()), decoyPercent()), usbPowered());
    if (s != decoySig || drawnScreen != 900) { decoySig = s; renderAll(); push(0, 0, TW, TH); drawnScreen = 900; }
    return;
  }
  bool full = drawnScreen != screenId();
  bool toastNow = toastUp();
  bool hdr = headerSignature() != headerSig;
  bool content = false;
  uint32_t every = sweepView == SV_SWEEPING && page == 1 ? 100 : 200;   // the radar beam moves
  if (!full && now - lastDraw >= every) {
    lastDraw = now;
    uint32_t cs = contentSignature();
    if (cs != contentSig) { contentSig = cs; content = true; }
  }
  if (toastNow != toastWasUp) content = true;         // the toast sits on the content: repaint under it
  toastWasUp = toastNow;
  bool fullScreen = locked || pairingUp() || sosAsk;  // these draw over the header too
  if (full || hdr || content) {
    renderAll();
    if (full || fullScreen) { push(0, 0, TW, TH); drawnScreen = screenId(); contentSig = contentSignature(); headerSig = headerSignature(); lastDraw = now; }
    else {
      if (hdr) { push(0, 0, TW, HDR_H); headerSig = headerSignature(); }
      if (content) push(0, HDR_H, TW, TAB_Y - HDR_H);
    }
    return;
  }
  // a new thermal frame: repaint only the image
  if (page == 0 && !settingsOpen && !sosAsk && thermalOk && newFrame && !toastNow) {
    renderHeatImage();
    push(IMG_X, IMG_Y_TFT, IMG_W, IMG_H);
  }
}
