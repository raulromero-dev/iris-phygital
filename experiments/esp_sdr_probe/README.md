# esp_sdr_probe: the ESP32-S3 as a crude SDR (experiment)

Question: can the board's own radio, read as raw I/Q instead of decoded
frames, tell Wi-Fi from Bluetooth the way our sniffer and BLE scan do? If it
can, it would also see things neither decoder reports: a camera on a
non-standard channel, a tracker's bursts between advertisements, jamming,
or any 2.4 GHz device that transmits without a decodable header.

Based on [ESPARGOS/esp-sdr](https://github.com/ESPARGOS/esp-sdr) (public
since September 2026): Espressif left an undocumented "dump engine" in the
ESP32 family that copies the receiver's I/Q samples into a fixed SRAM
aperture. esp-sdr is ESP-IDF firmware; this sketch ports only the S3
snapshot path into Arduino so it can run on our XIAO without changing
toolchains.

**License:** the capture sequence is derived from esp-sdr, GPL-3.0-or-later.
This folder is GPL-3.0-or-later. Keep it out of `Phygital.ino` and the app.

## What the sketch does

1. Fences the 64 KiB aperture at `0x3fcd0000` out of the heap at start-up
   (esp-sdr reserves it at link time; a sketch cannot). If the fence is
   incomplete it refuses to capture, so the dump engine never writes over
   live data.
2. Brings the radio up as esp-sdr does (Wi-Fi driver in NULL mode,
   promiscuous), then puts the receiver in a plain-RX state with the PHY/ROM
   calls esp-sdr uses, on hardware AGC.
3. On command, grabs 16,380 complex samples at 16, 40 or 80 MS/s (about 1 ms
   at 16 MS/s) and reports: noise floor, number of energy bursts (blocks more
   than 9 dB above the floor), the longest burst, the peak, and the occupied
   bandwidth of the strongest 256-sample window (bins within 10 dB of the
   peak), plus a guess:

   | bandwidth | guess | why |
   |---|---|---|
   | none | quiet | nothing above the floor |
   | < 0.4 MHz | narrow/tone | a CW interferer or a DC spur |
   | 0.4–2.5 MHz | BLE-like | Bluetooth LE is 1 MHz wide, bursts of 0.1–0.4 ms |
   | > 2.5 MHz | WiFi-like | Wi-Fi fills 16–20 MHz for 0.1–2 ms |

4. `d` dumps the last burst in esp-sdr's CAP16 framing (`DATA <n> <crc32>
   <us>` + int8 I, −Q pairs) for `view.py` to plot.

## Run

    # flash (board on USB, nothing else holding the port)
    CLI="/Applications/Arduino IDE.app/Contents/Resources/app/lib/backend/resources/arduino-cli"
    "$CLI" compile --upload -p /dev/cu.usbmodem1101 \
      --fqbn esp32:esp32:XIAO_ESP32S3:CDCOnBoot=default,USBMode=hwcdc experiments/esp_sdr_probe
    # sweep Bluetooth adv channels (2402/2426/2480) and Wi-Fi 1/6/11, three rounds
    .venv/bin/python experiments/esp_sdr_probe/view.py --port /dev/cu.usbmodem1101 sweep
    # plot one burst: power vs time, spectrum, spectrogram
    .venv/bin/python experiments/esp_sdr_probe/view.py --port /dev/cu.usbmodem1101 plot --mhz 2426

Serial commands: `f <MHz>`, `r <0|1|6>`, `c`, `a <ms>`, `s`, `d`, `i`.

## What to expect, and what to compare

- A capture is a 1 ms window every time you ask; Bluetooth advertisements
  are ~0.4 ms long every 20 ms to 2 s per tag, so one capture on 2426 MHz
  catches an advertisement only now and then. Use `a 50` (20 captures/s) and
  count BLE-like reports per minute against the `[TAG]` count from
  `Phygital.ino` on the same bench.
- On a Wi-Fi channel with the TK camera streaming, most captures should be
  WiFi-like; compare the share of WiFi-like captures with the camera's frame
  counts from the sniffer.
- The AGC changes gain between captures, so "peak dB" is not calibrated.
  esp-sdr says the same.

## First bench run (2026-11-14, second XIAO ESP32-S3, MAC 14:c1:9f:c5:0d:90)

Fence: one 192 KB heap block spanned the whole aperture, so no allocator
headers sit inside it; captures return 16,380 samples with no timeouts.

20 captures/s for 12 s per frequency, 16 MS/s, hardware AGC. Guess per
capture; bandwidth = bins more than 10x above the capture's own per-bin
median spectrum (removes the DC line and a fixed spur near +3 MHz):

| MHz | what it is | quiet | BLE-like | WiFi-like | BLE bw (median) | WiFi bw (median) | longest burst |
|---|---|---|---|---|---|---|---|
| 2402 | BLE adv 37 | 98 | 19 | 3 | 0.81 MHz | 4.9 MHz | 448 µs |
| 2426 | BLE adv 38 | 108 | 7 | 5 | 0.75 MHz | 4.6 MHz | 432 µs |
| 2480 | BLE adv 39 | 103 | 11 | 5 | 0.75 MHz | 4.2 MHz | 432 µs |
| 2412 | Wi-Fi 1 | 103 | 9 | 7 | 0.69 MHz | 4.1 MHz | 432 µs |
| 2437 | Wi-Fi 6 | 114 | 2 | 4 | 0.66 MHz | 7.1 MHz | 224 µs |
| 2462 | Wi-Fi 11 | 118 | 0 | 2 | – | 7.0 MHz | 160 µs |

Reading: the raw I/Q path does separate the two shapes. BLE hits are
~0.7–0.8 MHz wide and up to ~430 µs long, matching a 1 MHz BLE advertisement
of 0.1–0.4 ms; Wi-Fi hits are several MHz wide (the AGC flattens the rest of
the 20 MHz) and dominate on Wi-Fi channels. BLE-like hits on Wi-Fi channels
are plausible too: BLE data channels (phone to earbuds) hop across the band.

**Caveat on the absolute rates:** the same board running `Phygital.ino` for
60 s in the same spot heard 1 network, 1 Wi-Fi device and 1 tracker at
−95 dBm, where the first board hears 24–41 devices and ~20 trackers. This
board's U.FL antenna is most likely not connected. Repeat the run with the
antenna on before comparing hit rates with the decoders.

`example_ble_adv_2402.png` is one dumped capture on 2402 MHz: a burst about
1 MHz wide from 0.47 to 0.85 ms (~380 µs), a Bluetooth LE advertisement on
channel 37, with the fixed DC line and a spur at −2 MHz visible in the
baseline. All serial commands (`f r c a s d i`) and the three rates (16, 40,
80 MS/s) have been exercised on the board.

Also seen: the noise floor at 2402 MHz is ~10 dB above the others (47 vs
36 dB), on the non-channel tuning path; 2426 and 2480 do not show it.

## Known limits of this port

- Runs on hardware (above). On a new core version the fence line is the
  first thing to check: it must say OK before `c` works.
- No DC recalibration and no forced gain: esp-sdr's versions use private PHY
  table offsets pinned to one ESP-IDF commit; the Arduino core ships a
  different PHY build, so those were left out. Expect a DC spur in the
  centre bin (the analysis skips bin 0) and uncalibrated levels.
- Snapshots only, no continuous stream: a few percent duty cycle. For gapless
  I/Q use esp-sdr's own firmware over native USB (`IQS`, 250 kS/s) with
  their viewer, then flash `Phygital.ino` back.
- The aperture fence depends on the heap handing out those addresses; if a
  future core change puts static data there, the fence reports INCOMPLETE and
  the sketch does nothing dangerous.
