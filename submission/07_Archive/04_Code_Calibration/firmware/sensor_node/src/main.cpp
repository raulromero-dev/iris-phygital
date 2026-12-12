// Phygital sensor node.
//
// Streams raw-ish sensor observations to the host as newline-delimited JSON
// (see docs/PROTOCOL.md). All classification happens on the host; the node
// only aggregates enough to keep the serial link from saturating.
//
//   WiFi : promiscuous sniffer, channel hopping (or locked). Per transmitter
//          MAC, data-frame bytes/frames per dwell window; beacons; probes.
//   BLE  : passive NimBLE scan, raw manufacturer + service data.
//   IR   : MLX90640 32x24 frames, int16 centi-degC, base64.
//   Haptic: DRV2605L effect on host command.
//
// Host -> node commands (one per line):  hop | lock <ch> | haptic <effect> |
//                                        thermal on|off
//
// Builds with NimBLE-Arduino 2.x on arduino-esp32 3.x (Arduino IDE / arduino-cli)
// as well as PlatformIO. NimBLE 1.x crashes at boot on core 3.x (heap corruption
// in the I2C/thermal task), so don't pin it back to 1.x.

#include <Arduino.h>
#include <Wire.h>
#include <esp_wifi.h>
#include <NimBLEDevice.h>
#include <Adafruit_MLX90640.h>
#include <Adafruit_DRV2605.h>
#include <mbedtls/base64.h>

static const uint32_t DWELL_MS = 250;      // per-channel dwell while hopping
static const uint8_t MAX_CH = 13;
static const int MAX_TX = 64;               // transmitters tracked per window
static const int MAX_AP = 48;

static SemaphoreHandle_t outLock;
static portMUX_TYPE txMux = portMUX_INITIALIZER_UNLOCKED;

static volatile uint8_t curCh = 1;
static volatile bool hopping = true;
static volatile bool thermalOn = true;

static Adafruit_MLX90640 mlx;
static Adafruit_DRV2605 drv;
static bool haveMlx = false, haveDrv = false;

// ---------------------------------------------------------------- output

static void emit(const char *line) {
  xSemaphoreTake(outLock, portMAX_DELAY);
  Serial.println(line);
  xSemaphoreGive(outLock);
}

static void macStr(const uint8_t *m, char *out) {
  sprintf(out, "%02x:%02x:%02x:%02x:%02x:%02x", m[0], m[1], m[2], m[3], m[4], m[5]);
}

static void hexStr(const uint8_t *d, size_t n, char *out) {
  for (size_t i = 0; i < n; i++) sprintf(out + 2 * i, "%02x", d[i]);
  out[2 * n] = 0;
}

// JSON-escape an SSID / device name (printable ASCII only).
static void safeStr(const uint8_t *s, size_t n, char *out, size_t cap) {
  size_t j = 0;
  for (size_t i = 0; i < n && j + 2 < cap; i++) {
    char c = (char)s[i];
    if (c < 0x20 || c > 0x7e) c = '?';
    if (c == '"' || c == '\\') out[j++] = '\\';
    out[j++] = c;
  }
  out[j] = 0;
}

// ---------------------------------------------------------------- WiFi

struct TxStat {
  uint8_t mac[6], peer[6];
  uint32_t bytes, frames;
  int32_t rssiSum;
  bool used;
};
struct ApStat {
  uint8_t bssid[6];
  char ssid[33];
  int8_t rssi;
  bool used;
};

struct ProbeRec {
  uint8_t mac[6], ssid[32], slen;
  int8_t rssi;
  uint32_t ms;
};

static const int MAX_PROBES = 16;
static TxStat txTab[MAX_TX];
static ApStat apTab[MAX_AP];
static ProbeRec probes[MAX_PROBES];
static int nProbes = 0;

static void onPromisc(void *buf, wifi_promiscuous_pkt_type_t type) {
  const wifi_promiscuous_pkt_t *p = (wifi_promiscuous_pkt_t *)buf;
  const uint8_t *f = p->payload;
  uint16_t len = p->rx_ctrl.sig_len;
  int8_t rssi = p->rx_ctrl.rssi;
  if (len < 24) return;
  uint8_t fc0 = f[0], fc1 = f[1];
  uint8_t ftype = (fc0 >> 2) & 0x3, sub = (fc0 >> 4) & 0xf;
  const uint8_t *a1 = f + 4, *a2 = f + 10, *a3 = f + 16;

  if (ftype == 0 && sub == 8 && len > 38) {  // beacon
    uint8_t slen = f[37];
    if (f[36] != 0 || slen > 32 || 38 + slen > len) return;
    portENTER_CRITICAL_ISR(&txMux);
    int slot = -1;
    for (int i = 0; i < MAX_AP; i++) {
      if (apTab[i].used && !memcmp(apTab[i].bssid, a3, 6)) { slot = i; break; }
      if (!apTab[i].used && slot < 0) slot = i;
    }
    if (slot >= 0 && !apTab[slot].used) {
      apTab[slot].used = true;
      memcpy(apTab[slot].bssid, a3, 6);
      memcpy(apTab[slot].ssid, f + 38, slen);
      apTab[slot].ssid[slen] = 0;
    }
    if (slot >= 0) apTab[slot].rssi = rssi;
    portEXIT_CRITICAL_ISR(&txMux);
    return;
  }

  if (ftype == 0 && sub == 4) {  // probe request: queued, flushed by wifiTask
    portENTER_CRITICAL_ISR(&txMux);
    if (nProbes < MAX_PROBES) {
      ProbeRec &r = probes[nProbes++];
      memcpy(r.mac, a2, 6);
      r.rssi = rssi;
      r.ms = millis();
      r.slen = 0;
      if (len > 26 && f[24] == 0 && f[25] <= 32 && 26 + f[25] <= len) {
        r.slen = f[25];
        memcpy(r.ssid, f + 26, r.slen);
      }
    }
    portEXIT_CRITICAL_ISR(&txMux);
    return;
  }

  if (ftype != 2) return;  // data frames only from here
  bool toDS = fc1 & 1, fromDS = fc1 & 2;
  (void)toDS; (void)fromDS; (void)a3;
  // a2 is always the transmitter address for data frames.
  portENTER_CRITICAL_ISR(&txMux);
  int slot = -1;
  for (int i = 0; i < MAX_TX; i++) {
    if (txTab[i].used && !memcmp(txTab[i].mac, a2, 6)) { slot = i; break; }
    if (!txTab[i].used && slot < 0) slot = i;
  }
  if (slot >= 0) {
    TxStat &t = txTab[slot];
    if (!t.used) { t.used = true; memcpy(t.mac, a2, 6); }
    memcpy(t.peer, a1, 6);
    t.bytes += len;
    t.frames++;
    t.rssiSum += rssi;
  }
  portEXIT_CRITICAL_ISR(&txMux);
}

// Flush one dwell window's aggregates, then move to the next channel.
static void wifiTask(void *) {
  static TxStat snapTx[MAX_TX];
  static ApStat snapAp[MAX_AP];
  static ProbeRec snapPr[MAX_PROBES];
  char line[200], mac[18], peer[18], ssid[70];
  for (;;) {
    uint32_t t0 = millis();
    vTaskDelay(pdMS_TO_TICKS(DWELL_MS));
    uint32_t dur = millis() - t0;
    uint8_t ch = curCh;

    portENTER_CRITICAL(&txMux);
    memcpy(snapTx, txTab, sizeof txTab);
    memcpy(snapAp, apTab, sizeof apTab);
    int np = nProbes;
    memcpy(snapPr, probes, sizeof probes);
    nProbes = 0;
    memset(txTab, 0, sizeof txTab);
    memset(apTab, 0, sizeof apTab);
    portEXIT_CRITICAL(&txMux);

    for (int i = 0; i < np; i++) {
      macStr(snapPr[i].mac, mac);
      safeStr(snapPr[i].ssid, snapPr[i].slen, ssid, sizeof ssid);
      snprintf(line, sizeof line,
               "{\"t\":\"probe\",\"ms\":%lu,\"ch\":%u,\"mac\":\"%s\",\"rssi\":%d,\"ssid\":\"%s\"}",
               snapPr[i].ms, ch, mac, snapPr[i].rssi, ssid);
      emit(line);
    }

    for (int i = 0; i < MAX_TX; i++) {
      if (!snapTx[i].used) continue;
      macStr(snapTx[i].mac, mac);
      macStr(snapTx[i].peer, peer);
      snprintf(line, sizeof line,
               "{\"t\":\"tx\",\"ms\":%lu,\"ch\":%u,\"dur\":%lu,\"mac\":\"%s\",\"peer\":\"%s\","
               "\"bytes\":%lu,\"frames\":%lu,\"rssi\":%ld}",
               t0, ch, dur, mac, peer, snapTx[i].bytes, snapTx[i].frames,
               snapTx[i].rssiSum / (int32_t)snapTx[i].frames);
      emit(line);
    }
    for (int i = 0; i < MAX_AP; i++) {
      if (!snapAp[i].used) continue;
      macStr(snapAp[i].bssid, mac);
      safeStr((uint8_t *)snapAp[i].ssid, strlen(snapAp[i].ssid), ssid, sizeof ssid);
      snprintf(line, sizeof line,
               "{\"t\":\"ap\",\"ms\":%lu,\"ch\":%u,\"bssid\":\"%s\",\"ssid\":\"%s\",\"rssi\":%d}",
               t0, ch, mac, ssid, snapAp[i].rssi);
      emit(line);
    }
    // Empty-window marker so the host knows this channel was observed.
    snprintf(line, sizeof line, "{\"t\":\"dwell\",\"ms\":%lu,\"ch\":%u,\"dur\":%lu}", t0, ch, dur);
    emit(line);

    if (hopping) {
      curCh = curCh % MAX_CH + 1;
      esp_wifi_set_channel(curCh, WIFI_SECOND_CHAN_NONE);
    }
  }
}

static void wifiBegin() {
  // Core 3.x no longer creates the default event loop for us; without it
  // esp_wifi_init logs "failed to post WiFi event" and the board reboots.
  // Harmless on core 2.x (returns ESP_ERR_INVALID_STATE if it already exists).
  esp_event_loop_create_default();
  wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
  esp_wifi_init(&cfg);
  esp_wifi_set_storage(WIFI_STORAGE_RAM);
  esp_wifi_set_mode(WIFI_MODE_NULL);
  esp_wifi_start();
  wifi_promiscuous_filter_t filt = {.filter_mask = WIFI_PROMIS_FILTER_MASK_MGMT |
                                                   WIFI_PROMIS_FILTER_MASK_DATA};
  esp_wifi_set_promiscuous_filter(&filt);
  esp_wifi_set_promiscuous_rx_cb(onPromisc);
  esp_wifi_set_promiscuous(true);
  esp_wifi_set_channel(curCh, WIFI_SECOND_CHAN_NONE);
  xTaskCreatePinnedToCore(wifiTask, "wifi", 6144, nullptr, 2, nullptr, 0);
}

// ---------------------------------------------------------------- BLE

// NimBLE 2.x API: NimBLEScanCallbacks with a const device pointer
// (1.x was NimBLEAdvertisedDeviceCallbacks / non-const).
class AdvCb : public NimBLEScanCallbacks {
  void onResult(const NimBLEAdvertisedDevice *d) override {
    static char line[700];
    char mac[18], name[70] = "", mfg[130] = "", svc[200] = "", sd[260] = "";
    strncpy(mac, d->getAddress().toString().c_str(), sizeof mac);
    if (d->haveName()) {
      std::string n = d->getName();
      safeStr((const uint8_t *)n.data(), n.size(), name, sizeof name);
    }
    if (d->haveManufacturerData()) {
      std::string m = d->getManufacturerData();
      hexStr((const uint8_t *)m.data(), min((size_t)m.size(), (size_t)62), mfg);
    }
    size_t o = 0;
    for (int i = 0; i < d->getServiceUUIDCount() && o < sizeof svc - 48; i++)
      o += snprintf(svc + o, sizeof svc - o, "%s\"%s\"", i ? "," : "",
                    d->getServiceUUID(i).toString().c_str());
    o = 0;
    for (int i = 0; i < d->getServiceDataCount() && o < sizeof sd - 120; i++) {
      std::string v = d->getServiceData(i);
      char hx[65];
      hexStr((const uint8_t *)v.data(), min((size_t)v.size(), (size_t)32), hx);
      o += snprintf(sd + o, sizeof sd - o, "%s\"%s\":\"%s\"", i ? "," : "",
                    d->getServiceDataUUID(i).toString().c_str(), hx);
    }
    snprintf(line, sizeof line,
             "{\"t\":\"ble\",\"ms\":%lu,\"mac\":\"%s\",\"atype\":%u,\"rssi\":%d,\"name\":\"%s\","
             "\"mfg\":\"%s\",\"svc\":[%s],\"sd\":{%s},\"conn\":%s,\"flags\":%d}",
             millis(), mac, d->getAddressType(), d->getRSSI(), name, mfg, svc, sd,
             d->isConnectable() ? "true" : "false",
             // advertising flags tell Find Hub phones (0x02) from tags (0x06);
             // getAdvFlags() returns 0 when the field is absent, sent as -1
             d->getAdvFlags() ? d->getAdvFlags() : -1);
    emit(line);
  }
};

static void bleBegin() {
  NimBLEDevice::init("");
  NimBLEScan *scan = NimBLEDevice::getScan();
  scan->setScanCallbacks(new AdvCb(), true /* report duplicates */);
  scan->setMaxResults(0);       // stream each advertisement; 2.x would otherwise store every result
  scan->setActiveScan(false);  // passive: never transmit scan requests
  scan->setInterval(100);
  scan->setWindow(60);          // leave airtime for WiFi coexistence
  scan->setDuplicateFilter(false);
  scan->start(0, false);        // 0 = scan forever (2.x dropped the callback argument)
}

// ---------------------------------------------------------------- thermal

static void thermalTask(void *) {
  static float frame[32 * 24];
  static int16_t cdeg[32 * 24];
  static unsigned char b64[2100];
  static char line[2200];
  for (;;) {
    if (!thermalOn) { vTaskDelay(pdMS_TO_TICKS(200)); continue; }
    if (mlx.getFrame(frame) != 0) { vTaskDelay(pdMS_TO_TICKS(50)); continue; }
    for (int i = 0; i < 768; i++) cdeg[i] = (int16_t)lroundf(frame[i] * 100.0f);
    size_t outLen = 0;
    mbedtls_base64_encode(b64, sizeof b64, &outLen, (const unsigned char *)cdeg, sizeof cdeg);
    b64[outLen] = 0;
    snprintf(line, sizeof line, "{\"t\":\"ir\",\"ms\":%lu,\"w\":32,\"h\":24,\"d\":\"%s\"}",
             millis(), b64);
    emit(line);
  }
}

static void thermalBegin() {
  haveMlx = mlx.begin(MLX90640_I2CADDR_DEFAULT, &Wire);
  if (!haveMlx) return;
  mlx.setMode(MLX90640_CHESS);
  mlx.setResolution(MLX90640_ADC_18BIT);
  mlx.setRefreshRate(MLX90640_4_HZ);
  xTaskCreatePinnedToCore(thermalTask, "ir", 8192, nullptr, 1, nullptr, 1);
}

// ---------------------------------------------------------------- commands

static void haptic(uint8_t effect) {
  if (!haveDrv) return;
  drv.setWaveform(0, effect);
  drv.setWaveform(1, 0);
  drv.go();
}

static void handleCmd(String c) {
  c.trim();
  if (c == "hop") hopping = true;
  else if (c.startsWith("lock ")) {
    int ch = c.substring(5).toInt();
    if (ch >= 1 && ch <= MAX_CH) {
      hopping = false;
      curCh = ch;
      esp_wifi_set_channel(curCh, WIFI_SECOND_CHAN_NONE);
    }
  } else if (c.startsWith("haptic ")) haptic(c.substring(7).toInt());
  else if (c == "thermal on") thermalOn = true;
  else if (c == "thermal off") thermalOn = false;
  char line[120];
  snprintf(line, sizeof line, "{\"t\":\"ack\",\"ms\":%lu,\"cmd\":\"%s\",\"ch\":%u,\"hop\":%s}",
           millis(), c.c_str(), curCh, hopping ? "true" : "false");
  emit(line);
}

// ---------------------------------------------------------------- main

void setup() {
  Serial.begin(921600);
  outLock = xSemaphoreCreateMutex();
  Wire.begin();
  Wire.setClock(800000);  // MLX90640 needs fast I2C for 4 Hz

  haveDrv = drv.begin();
  if (haveDrv) { drv.selectLibrary(1); drv.setMode(DRV2605_MODE_INTTRIG); }
  thermalBegin();
  wifiBegin();
  bleBegin();

  char line[160];
  snprintf(line, sizeof line,
           "{\"t\":\"hello\",\"ms\":%lu,\"fw\":\"phygital-0.1\",\"ir\":%s,\"haptic\":%s}",
           millis(), haveMlx ? "true" : "false", haveDrv ? "true" : "false");
  emit(line);
  haptic(1);
}

void loop() {
  static String buf;
  while (Serial.available()) {
    char ch = Serial.read();
    if (ch == '\n') { handleCmd(buf); buf = ""; }
    else if (buf.length() < 64) buf += ch;
  }
  delay(10);
}
