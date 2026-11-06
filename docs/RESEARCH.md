# Related work this code builds on

| Project | What we took | Link |
|---|---|---|
| **AirGuard** (SEEMOO, TU Darmstadt) | BLE scan filters for AirTag / Find My (separated mode), Tile, Chipolo, Pebblebee, Samsung SmartTag, Google Find My Device. Constants in `signatures.py` were read from its `database/models/device/types/*.kt`. | https://github.com/seemoo-lab/AirGuard |
| **Nearby Glasses** (Y. Jeanrenaud, Feb 2026) | Smart-glasses BLE company IDs 0x01AB, 0x058E, 0x0D53, 0x03C2 | https://www.helpnetsecurity.com/2026/02/27/nearby-glasses-android-app-detect-smart-glasses/ |
| **NoPeek** | Same company-ID approach, MIT; useful second list to diff against | https://github.com/getnopeek/nopeek-android |
| **Spectacle** (ESP32-S3 keychain) | Distinguishing Ray-Ban from Quest using the payload beyond the company ID (next step for us) | https://www.hackster.io/kevin-loeffler/spectacle-a-smart-glasses-detecting-keychain-576576 |
| **flock-you** family | ESP32 promiscuous sniffer + BLE scan + OUI/SSID scoring architecture, XIAO ESP32-S3 JSON output | https://github.com/bennjordan/flock-you · https://github.com/simeononsecurity/flock-you-esp32 · https://github.com/colonelpanichacks/oui-spy |
| **SnoopDog** (Singh et al., USENIX Security '21) | Correlating a device's WiFi traffic with the user's own motion to confirm a camera is watching | https://arxiv.org/abs/2005.03068 |
| **Lumos** (Sharma et al., USENIX Security '22) | Identifying hidden IoT devices from coarse 802.11 features and localizing them by RSSI while walking | https://www.usenix.org/conference/usenixsecurity22/presentation/sharma-rahul |
| **Spying on the Spy** (2023) | Security analysis of cheap hidden cameras; their AP-mode default and app ecosystems | https://arxiv.org/abs/2306.00610 |
| A9 / V720 camera teardowns | A9 cameras default to AP mode (habr); BK7252 chipset (Home Assistant forum); "FTYC" SSID prefix and Taixin chipset in a 2024 variant (elektroda) | https://habr.com/en/articles/810291 · https://community.home-assistant.io/t/improving-performance-of-a-mini-wifi-camera-chipset-bk7252/460543 · https://www.elektroda.com/rtvforum/topic4124009.html |

## Not yet verified (do before trusting)

- Whether the Tracki advertises BLE or does WiFi probe scans at all. Bench test.
- The bench spy camera's SSID, OUI and idle/streaming bitrate. Bench test, then
  save as a learned signature.
- DULT (IETF "Detecting Unwanted Location Trackers") service UUID for
  cross-vendor trackers; not added until read from the spec itself.
