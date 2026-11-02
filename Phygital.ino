// XIAO ESP32-S3 (on XIAO Expansion Board) + MLX90640 thermal + Wi-Fi sniffer + locator
// OLED pages (button D1 cycles): 1 thermal image, 2 Wi-Fi scan, 3 camera locator.
// Locator: signal bar for TARGET_MAC; buzzer clicks faster when closer.
// Serial: thermal summary, FRAME lines + TGT lines for thermal_viewer.py, Wi-Fi report every 5 s.
// Libraries (Library Manager): "Adafruit MLX90640", "U8g2"
// Board: XIAO_ESP32S3, Tools > USB CDC On Boot: Enabled

#include <Wire.h>
#include <WiFi.h>
#include <esp_wifi.h>
#include <Adafruit_MLX90640.h>
#include <U8g2lib.h>
#include <algorithm>

// ======================= Thermal settings =======================
const float HOT_DELTA_C = 4.0;   // flag pixels this many deg C above scene median

// ======================= Wi-Fi settings =========================
// Step 1: keep all channels to find the camera's channel ([TARGET] frames by ch).
// Step 2: set this to only that channel, e.g. {11}, to hear all of its traffic.
const int      CHANNELS[]   = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
const int      NUM_CH       = sizeof(CHANNELS) / sizeof(CHANNELS[0]);
const int      DWELL_MS     = 120;     // time on each channel
const uint32_t REPORT_MS    = 5000;    // Wi-Fi report window
const uint32_t UPLOAD_BYTES = 20000;   // bytes per window from one device = "streaming" (calibrate)
const int      NEAR_RSSI    = -65;     // stronger than this = probably in the room (calibrate)
const uint32_t AP_TIMEOUT   = 30000;   // forget networks not seen for 30 s

// Test camera. Its traffic is always reported as [TARGET].
const uint8_t TARGET_MAC[6] = {0x00, 0x00, 0x00, 0x13, 0x4A, 0xAE};

// Words often in the setup-mode network names of cheap cameras (UPPERCASE).
const char *CAM_SSID_HINTS[] = {"IPCAM", "WIFICAM", "HDWIFI", "LOOKCAM", "MINICAM",
                                "SPYCAM", "IPC-", "IPC_", "P2P"};

// ======================= Locator settings =======================
const bool     BEEP_LOCATOR   = true;   // buzzer clicks on the locator page
const int      RSSI_FAR       = -90;    // empty bar
const int      RSSI_CLOSE     = -30;    // full bar
const uint32_t TARGET_TIMEOUT = 5000;   // "not seen" after this many ms without a frame

// ======================= Hardware ===============================
Adafruit_MLX90640 mlx;
U8G2_SSD1306_128X64_NONAME_F_HW_I2C oled(U8G2_R0, U8X8_PIN_NONE);
const int BUTTON_PIN = D1;       // expansion board user button
const int BUZZER_PIN = A3;       // expansion board buzzer

// ======================= Thermal data ===========================
const int W = 32, H = 24, N = W * H;
float frame[N], scratch[N];
float tMin, tMax, tMed;
int   maxIdx, hotCount;
const int SCALE = 2, IMG_Y = 8;
const uint8_t PATTERN[5] = {0b0000, 0b1000, 0b1001, 0b1101, 0b1111};

// ======================= Wi-Fi data =============================
struct Station { uint8_t mac[6]; uint32_t bytes; uint32_t frames; int8_t rssi; uint8_t ch; };
struct AP      { uint8_t bssid[6]; char ssid[33]; int8_t rssi; uint8_t ch; uint32_t lastSeen; };

const int MAX_STA = 64, MAX_AP = 40;
Station sta[MAX_STA];  int staCount = 0;     // filled by sniffer
AP      aps[MAX_AP];   int apCount  = 0;
portMUX_TYPE wifiMux = portMUX_INITIALIZER_UNLOCKED;
volatile uint8_t curCh = 1;

// target counters per channel (both directions: to and from the camera)
uint32_t tgtFrames[15], tgtBytes[15];
float    tgtAvg = 0;          // smoothed signal of frames sent BY the camera
uint32_t tgtLastSeen = 0;

// results of the last report (used by the OLED)
Station top[3]; int topCount = 0;
int apTotal = 0, apCam = 0, nearUploaders = 0;
bool wifiAlert = false;

// ======================= Button =================================
// Checked every 10 ms in its own task, so it works while the thermal read blocks.
volatile uint8_t page = 0;      // 0 thermal, 1 Wi-Fi, 2 locator
int buttonIdle;                 // pin level when not pressed (read at startup)

void buttonTask(void *) {
  int last = buttonIdle;
  uint32_t lastChange = 0;
  while (true) {
    int now = digitalRead(BUTTON_PIN);
    if (now != last && millis() - lastChange > 50) {
      lastChange = millis();
      last = now;
      if (now != buttonIdle) {               // pressed
        page = (page + 1) % 3;
        Serial.printf("BUTTON pressed -> page %d\n", page);
      }
    }
    vTaskDelay(pdMS_TO_TICKS(10));
  }
}

// ======================= Helpers ================================
void printMac(const uint8_t *m) {
  Serial.printf("%02X:%02X:%02X:%02X:%02X:%02X", m[0], m[1], m[2], m[3], m[4], m[5]);
}

bool camLike(const char *ssid) {
  char up[33]; int i = 0;
  for (; ssid[i] && i < 32; i++) up[i] = toupper((unsigned char)ssid[i]);
  up[i] = 0;
  for (const char *h : CAM_SSID_HINTS) if (strstr(up, h)) return true;
  return false;
}

// Current target signal. Returns true if the camera was heard recently.
bool getTarget(float &r, uint32_t &age) {
  uint32_t last;
  portENTER_CRITICAL(&wifiMux);
  r = tgtAvg;
  last = tgtLastSeen;
  portEXIT_CRITICAL(&wifiMux);
  age = last ? millis() - last : 99999;
  return last && age < TARGET_TIMEOUT;
}

const char *proximityLabel(float r) {
  if (r > -40) return "VERY CLOSE";
  if (r > -55) return "CLOSE";
  if (r > -70) return "NEAR";
  return "FAR";
}

void halt(const char *msg) {
  Serial.println(msg);
  oled.clearBuffer();
  oled.setFont(u8g2_font_6x10_tr);
  oled.drawStr(0, 12, msg);
  oled.sendBuffer();
  while (true) delay(100);
}

// ======================= Wi-Fi sniffer ==========================
// Reads only frame headers and network names. It does not decrypt any content.
void sniffer(void *buf, wifi_promiscuous_pkt_type_t type) {
  const wifi_promiscuous_pkt_t *pkt = (wifi_promiscuous_pkt_t *)buf;
  const uint8_t *p = pkt->payload;
  int len     = pkt->rx_ctrl.sig_len;
  int8_t rssi = pkt->rx_ctrl.rssi;
  uint8_t ch  = pkt->rx_ctrl.channel;
  if (len < 24 || ch > 14) return;

  if (type == WIFI_PKT_MGMT) {
    // Beacon frames: a network announces its name
    if (p[0] != 0x80 || len < 38) return;
    uint8_t ssidLen = p[37];
    if (p[36] != 0 || ssidLen > 32 || 38 + ssidLen > len) return;
    const uint8_t *bssid = p + 16;

    portENTER_CRITICAL(&wifiMux);
    int i = -1;
    for (int k = 0; k < apCount; k++) if (!memcmp(aps[k].bssid, bssid, 6)) { i = k; break; }
    if (i < 0 && apCount < MAX_AP) {
      i = apCount++;
      memcpy(aps[i].bssid, bssid, 6);
      memcpy(aps[i].ssid, p + 38, ssidLen);
      aps[i].ssid[ssidLen] = 0;
    }
    if (i >= 0) { aps[i].rssi = rssi; aps[i].ch = ch; aps[i].lastSeen = millis(); }
    portEXIT_CRITICAL(&wifiMux);

  } else if (type == WIFI_PKT_DATA) {
    const uint8_t *rx  = p + 4;    // receiver
    const uint8_t *src = p + 10;   // transmitter

    // Target camera: count traffic in both directions, per channel
    bool fromTgt = !memcmp(src, TARGET_MAC, 6);
    bool toTgt   = !memcmp(rx,  TARGET_MAC, 6);
    if (fromTgt || toTgt) {
      portENTER_CRITICAL(&wifiMux);
      tgtFrames[ch]++;
      tgtBytes[ch] += len;
      if (fromTgt) {
        tgtAvg = (tgtLastSeen == 0) ? rssi : 0.7f * tgtAvg + 0.3f * rssi;
        tgtLastSeen = millis();
      }
      portEXIT_CRITICAL(&wifiMux);
    }

    // Uploads: device -> router (toDS=1, fromDS=0)
    bool toDS = p[1] & 0x01, fromDS = p[1] & 0x02;
    if (!toDS || fromDS) return;

    portENTER_CRITICAL(&wifiMux);
    int i = -1;
    for (int k = 0; k < staCount; k++) if (!memcmp(sta[k].mac, src, 6)) { i = k; break; }
    if (i < 0 && staCount < MAX_STA) {
      i = staCount++;
      memcpy(sta[i].mac, src, 6);
      sta[i].bytes = 0;
      sta[i].frames = 0;
    }
    if (i >= 0) { sta[i].bytes += len; sta[i].frames++; sta[i].rssi = rssi; sta[i].ch = ch; }
    portEXIT_CRITICAL(&wifiMux);
  }
}

void hopTask(void *) {
  int i = 0;
  while (true) {
    curCh = CHANNELS[i];
    esp_wifi_set_channel(curCh, WIFI_SECOND_CHAN_NONE);
    i = (i + 1) % NUM_CH;
    vTaskDelay(pdMS_TO_TICKS(DWELL_MS));
  }
}

void startWiFiSniffer() {
  WiFi.mode(WIFI_STA);
  WiFi.disconnect();
  wifi_promiscuous_filter_t filt;
  filt.filter_mask = WIFI_PROMIS_FILTER_MASK_MGMT | WIFI_PROMIS_FILTER_MASK_DATA;
  esp_wifi_set_promiscuous_filter(&filt);
  esp_wifi_set_promiscuous_rx_cb(&sniffer);
  esp_wifi_set_promiscuous(true);
  xTaskCreatePinnedToCore(hopTask, "hop", 2048, NULL, 1, NULL, 0);
}

// ======================= Locator buzzer =========================
// Clicks faster as the signal gets stronger (only on the locator page).
void beepTask(void *) {
  while (true) {
    float r; uint32_t age;
    bool seen = getTarget(r, age);
    if (BEEP_LOCATOR && page == 2 && seen) {
      tone(BUZZER_PIN, 2500, 15);
      int interval = map(constrain((int)r, RSSI_FAR, RSSI_CLOSE), RSSI_FAR, RSSI_CLOSE, 1000, 80);
      vTaskDelay(pdMS_TO_TICKS(interval));
    } else {
      vTaskDelay(pdMS_TO_TICKS(100));
    }
  }
}

// ======================= Wi-Fi report ===========================
// Every REPORT_MS: rank devices by upload bytes, list camera-like network names
void wifiReport() {
  static uint32_t lastReport = 0;
  static Station snap[MAX_STA];
  static AP apSnap[MAX_AP];
  uint32_t now = millis();
  if (now - lastReport < REPORT_MS) return;
  uint32_t elapsed = now - lastReport;
  lastReport = now;

  int n, na;
  uint32_t tf[15], tb[15];
  float tr;
  portENTER_CRITICAL(&wifiMux);
  n = staCount;
  memcpy(snap, sta, n * sizeof(Station));
  staCount = 0;                                             // new window
  int k = 0;
  for (int i = 0; i < apCount; i++)
    if ((int32_t)(now - aps[i].lastSeen) < (int32_t)AP_TIMEOUT) aps[k++] = aps[i];
  apCount = na = k;
  memcpy(apSnap, aps, na * sizeof(AP));
  memcpy(tf, tgtFrames, sizeof(tf)); memset(tgtFrames, 0, sizeof(tgtFrames));
  memcpy(tb, tgtBytes,  sizeof(tb)); memset(tgtBytes,  0, sizeof(tgtBytes));
  tr = tgtAvg;
  portEXIT_CRITICAL(&wifiMux);

  // normalize to bytes per REPORT_MS and sort, largest first
  for (int i = 0; i < n; i++) {
    snap[i].bytes  = (uint64_t)snap[i].bytes  * REPORT_MS / elapsed;
    snap[i].frames = (uint64_t)snap[i].frames * REPORT_MS / elapsed;
  }
  std::sort(snap, snap + n, [](const Station &a, const Station &b) { return a.bytes > b.bytes; });

  nearUploaders = 0;
  for (int i = 0; i < n; i++)
    if (snap[i].bytes >= UPLOAD_BYTES && snap[i].rssi > NEAR_RSSI) nearUploaders++;
  topCount = min(3, n);
  memcpy(top, snap, topCount * sizeof(Station));

  apTotal = na; apCam = 0;
  for (int i = 0; i < na; i++) if (camLike(apSnap[i].ssid)) apCam++;
  wifiAlert = (nearUploaders > 0) || (apCam > 0);

  // ---- Serial report ----
  Serial.printf("\n--- WiFi --- networks: %d  cam-like names: %d  streaming near: %d\n",
                apTotal, apCam, nearUploaders);

  // target camera
  uint32_t totF = 0, totB = 0; int bestCh = 0;
  for (int c = 1; c <= 14; c++) { totF += tf[c]; totB += tb[c]; if (tf[c] > tf[bestCh]) bestCh = c; }
  if (totF == 0) {
    Serial.println("  [TARGET] not seen");
  } else {
    Serial.printf("  [TARGET] %lu frames  %.1f kB  %d dBm  busiest ch %d\n",
                  (unsigned long)totF, totB / 1000.0, (int)tr, bestCh);
    Serial.print("  [TARGET] frames by ch:");
    for (int c = 1; c <= 14; c++) if (tf[c]) Serial.printf(" %d:%lu", c, (unsigned long)tf[c]);
    Serial.println();
  }

  for (int i = 0; i < na; i++) {
    if (!camLike(apSnap[i].ssid)) continue;
    Serial.printf("  [CAM NAME] %-24s ch%2d %4d dBm  ", apSnap[i].ssid, apSnap[i].ch, apSnap[i].rssi);
    printMac(apSnap[i].bssid); Serial.println();
  }
  for (int i = 0; i < min(5, n); i++) {
    Serial.print("  ");
    printMac(snap[i].mac);
    Serial.printf("  %6.1f kB/5s %4lu fr %4d dBm ch%2d", snap[i].bytes / 1000.0,
                  (unsigned long)snap[i].frames, snap[i].rssi, snap[i].ch);
    if (snap[i].mac[0] & 0x02) Serial.print("  (random MAC: likely phone/laptop)");
    if (snap[i].bytes >= UPLOAD_BYTES && snap[i].rssi > NEAR_RSSI) Serial.print("  <-- STREAMING NEARBY");
    Serial.println();
  }
}

// ======================= Thermal ================================
void analyzeThermal() {
  tMin = tMax = frame[0]; maxIdx = 0;
  for (int i = 1; i < N; i++) {
    if (frame[i] < tMin) tMin = frame[i];
    if (frame[i] > tMax) { tMax = frame[i]; maxIdx = i; }
  }
  memcpy(scratch, frame, sizeof(frame));
  std::nth_element(scratch, scratch + N / 2, scratch + N);
  tMed = scratch[N / 2];
  hotCount = 0;
  for (int i = 0; i < N; i++) if (frame[i] > tMed + HOT_DELTA_C) hotCount++;
}

// ======================= OLED pages =============================
void drawThermal() {
  char buf[24];
  oled.clearBuffer();
  float span = max(tMax - tMin, 0.1f);
  for (int y = 0; y < H; y++) {
    for (int x = 0; x < W; x++) {
      int lvl = constrain((int)((frame[y * W + x] - tMin) / span * 4.99f), 0, 4);
      uint8_t p = PATTERN[lvl];
      int px = x * SCALE, py = IMG_Y + y * SCALE;
      if (p & 0b1000) oled.drawPixel(px,     py);
      if (p & 0b0100) oled.drawPixel(px + 1, py);
      if (p & 0b0010) oled.drawPixel(px,     py + 1);
      if (p & 0b0001) oled.drawPixel(px + 1, py + 1);
    }
  }
  oled.drawFrame((maxIdx % W) * SCALE - 2, IMG_Y + (maxIdx / W) * SCALE - 2, 6, 6);

  oled.setFont(u8g2_font_6x10_tr);
  if (wifiAlert) oled.drawStr(68, 9, "WIFI ALERT");
  snprintf(buf, sizeof(buf), "max %.1fC", tMax); oled.drawStr(68, 20, buf);
  snprintf(buf, sizeof(buf), "med %.1fC", tMed); oled.drawStr(68, 31, buf);
  snprintf(buf, sizeof(buf), "min %.1fC", tMin); oled.drawStr(68, 42, buf);
  if (hotCount > 0) {
    oled.drawBox(68, 48, 58, 14);
    oled.setDrawColor(0);
    oled.drawStr(74, 59, "HOTSPOT");
    oled.setDrawColor(1);
  }
  oled.sendBuffer();
}

void drawWiFi() {
  char buf[24];
  oled.clearBuffer();
  oled.setFont(u8g2_font_6x10_tr);
  snprintf(buf, sizeof(buf), "WIFI ch%-2d  %s", curCh, wifiAlert ? "ALERT" : "ok");
  oled.drawStr(0, 9, buf);
  snprintf(buf, sizeof(buf), "networks %d  cam %d", apTotal, apCam);
  oled.drawStr(0, 20, buf);
  snprintf(buf, sizeof(buf), "streaming near %d", nearUploaders);
  oled.drawStr(0, 31, buf);
  for (int i = 0; i < topCount; i++) {
    bool flag = top[i].bytes >= UPLOAD_BYTES && top[i].rssi > NEAR_RSSI;
    snprintf(buf, sizeof(buf), "%c%02X%02X%02X %4luk %d", flag ? '*' : ' ',
             top[i].mac[3], top[i].mac[4], top[i].mac[5],
             (unsigned long)(top[i].bytes / 1000), top[i].rssi);
    oled.drawStr(0, 41 + i * 11, buf);
  }
  oled.sendBuffer();
}

void drawLocator() {
  char buf[24];
  float r; uint32_t age;
  bool seen = getTarget(r, age);

  oled.clearBuffer();
  oled.setFont(u8g2_font_6x10_tr);
  snprintf(buf, sizeof(buf), "LOCATOR %02X%02X%02X", TARGET_MAC[3], TARGET_MAC[4], TARGET_MAC[5]);
  oled.drawStr(0, 9, buf);

  if (!seen) {
    oled.drawStr(0, 32, "target not seen");
    oled.drawStr(0, 44, "check power/channel");
  } else {
    oled.setFont(u8g2_font_logisoso20_tn);
    snprintf(buf, sizeof(buf), "%d", (int)lroundf(r));
    oled.drawStr(0, 34, buf);
    oled.setFont(u8g2_font_6x10_tr);
    oled.drawStr(56, 34, "dBm");
    oled.drawStr(0, 45, proximityLabel(r));
    int pct = constrain((int)((r - RSSI_FAR) * 100 / (RSSI_CLOSE - RSSI_FAR)), 0, 100);
    oled.drawFrame(0, 49, 128, 14);
    oled.drawBox(2, 51, pct * 124 / 100, 10);
  }
  oled.sendBuffer();
}

// ======================= Setup / loop ===========================
void setup() {
  Serial.begin(115200);
  while (!Serial && millis() < 3000) delay(10);

  pinMode(BUTTON_PIN, INPUT_PULLUP);
  delay(5);
  buttonIdle = digitalRead(BUTTON_PIN);
  Serial.printf("Button idle level: %s\n", buttonIdle ? "HIGH" : "LOW");
  xTaskCreatePinnedToCore(buttonTask, "btn", 2048, NULL, 1, NULL, 1);

  oled.begin();               // also starts Wire on the default pins (SDA=D4, SCL=D5)
  oled.setBusClock(400000);
  Wire.setClock(400000);

  if (!mlx.begin(MLX90640_I2CADDR_DEFAULT, &Wire)) halt("MLX90640 not found");
  Serial.println("MLX90640 found.");
  mlx.setMode(MLX90640_CHESS);
  mlx.setResolution(MLX90640_ADC_18BIT);
  mlx.setRefreshRate(MLX90640_4_HZ);

  startWiFiSniffer();
  Serial.println("WiFi sniffer started.");

  xTaskCreatePinnedToCore(beepTask, "beep", 2048, NULL, 1, NULL, 1);
}

void loop() {
  bool ok = (mlx.getFrame(frame) == 0);
  if (ok) analyzeThermal();
  else { Serial.println("Frame read failed"); delay(50); }

  wifiReport();

  if (page == 0)      drawThermal();
  else if (page == 1) drawWiFi();
  else                drawLocator();

  if (ok) {
    Serial.printf("min %.1f  med %.1f  max %.1f C at (x=%d, y=%d)  hot px: %d%s\n",
                  tMin, tMed, tMax, maxIdx % W, maxIdx / W, hotCount,
                  hotCount > 0 ? "  <-- HOTSPOT" : "");
    Serial.print("FRAME");
    for (int i = 0; i < N; i++) { Serial.print(','); Serial.print(frame[i], 1); }
    Serial.println();
  }

  // target signal for the viewer's locator bar
  float r; uint32_t age;
  getTarget(r, age);
  Serial.printf("TGT,%.1f,%lu\n", r, (unsigned long)age);
}