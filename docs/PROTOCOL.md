# Protocols

Two firmwares, two protocols:

1. **`Phygital.ino`** (the handheld): plain text lines, the same over USB
   serial (laptop) and over Bluetooth (phone app). Section A.
2. **`firmware/sensor_node`** (thin sensor node for the dashboard): JSON
   lines over USB. Section B.

## A. Phygital.ino ↔ laptop / phone

Lines are ASCII, `\n`-terminated, comma-separated, no quoting; the last
field may contain spaces. Over USB serial at 115200 baud; over BLE on a
Nordic-UART-style service (`6E400001-…`): `6E400003` notify = board → phone
text, `6E400002` write = phone → board text, `6E400004` notify = thermal
chunks. The phone requests MTU 517; lines are split across notifications
and reassembled on `\n`.

**Pairing (2026-11-22).** By default the link needs pairing: on the first
connection the board shows `CODE nnnnnn` on its screen for up to 30 s and the
phone asks for it (LE Secure Connections, MITM protection, bonded, so later
reconnects need no code). Until the link is encrypted and authenticated the
board sends nothing over Bluetooth and the `6E400002` write characteristic
refuses writes (Insufficient Encryption / Authentication). Dev mode
(`DEVLINK,1` over USB) opens the link without a code for team testing.

### Board → laptop / phone

| Line | Fields | When |
|---|---|---|
| `DEV,<mac>,<W\|B>,<rssi>,<weight>,<age_s>,<name>` | one candidate device: radio, smoothed RSSI, rule weight 0–100, seconds since last heard, name (vendor or tracker type + owner state) | every 5 s, one per candidate, ranked by weight then RSSI |
| `STATUS,<page>,<sound>,<thermal>,<wifiAlert>,<tagAlert>,<devTotal>,<cands>,<mode>,<mac>,<name>` | device state; `mode` = auto/fixed/none; `mac` = locator target or `-` | every 1 s (also marks the end of a DEV batch) |
| `LOC,<mac>,<wifi>,<ble>,<fused>,<label>` | locator: per-radio RSSI (`-` if not heard in 5 s), fused (strongest), label VERY CLOSE/CLOSE/NEAR/FAR or LOST | every 250 ms while a target is set |
| `INFO,phygital,<fw>,<thermal>,<mtu>,<link>,<name>` | answer to HELLO (and to `NAME`); `<link>` (added 2026-11-22) is `paired` (code required) or `dev` (open, `DEVLINK,1`); `<name>` (added 2026-11-22) is the board's own name, may be empty, always last | |
| `TGT,<fused>,<age>` | legacy locator line for thermal_host.py's bar | every frame |
| `FRAME,<768 × temp>` | thermal frame in °C, row-major | every frame, **serial only** (BLE uses the thermal characteristic) |
| `RADIO,<mgmt>,<data>,<ch>,<scan>,<favour>,<ht>,<ht40>,<ctrl>,<blockack>,<misc>` | Wi-Fi frames heard in the last ~1 s (management, data), current channel, BLE scan on (1/0), channel favouring on (1/0), 802.11n frames, 40 MHz frames, control frames and BlockAcks, and MISC packets (transmissions the radio detected but couldn't decode; no addresses). The last three only count with `FILTER,ALL`; `<misc>` was added 2026-11-14 and older parsers can ignore it. Measurement only | every 1 s after `RADIO,1`, **serial only** |
| `WATCH,<beacon>,<mgmt>,<toDS>,<fromDS>,<noDS>,<big>,<ht>,<agg>,<ampdu_sub>,<null>,<qos>,<bytes>,<ba_rx>,<ack_rx>,<ctl_tx>` | frames sent by the `WATCH` device in the last ~1 s: beacons, other management, data by direction, frames ≥ 1000 B, 802.11n, inside an A-MPDU (and their subframe count), empty Null/QoS-Null, QoS data with payload, total bytes. Then control frames (only with `FILTER,ALL`): BlockAcks and ACKs addressed **to** it, and RTS/BlockAckReq/BlockAck it sends. BlockAcks to a device show its aggregated uploads even when the data frames themselves can't be decoded (Wi-Fi 6). The last three fields were added 2026-11-14; older parsers can ignore them. Measurement only | every 1 s while `WATCH,<mac>` is set; serial only, except during a `CONFIRM` (then also to the phone) |
| `FEAT,<mac>,<ch>,<rssi>,<frames>,<bytes>,<nulls>,<big>,<dwells>,<windowMs>,<acks>,<bas>` | upload traffic of one busy Wi-Fi transmitter in the last report window, as heard (not normalized): frames, bytes, empty Null/QoS-Null frames, frames ≥ 1000 B, dwells on its channel in the window (listening time = dwells × 120 ms), window length, then the ACKs and BlockAcks addressed to it (receipts for its uploads, visible even when the uploads are Wi-Fi 6). Top 8 by frames + receipts, so a camera that only shows empty frames still appears. Includes randomized (phone) addresses. Measurement only: no rule uses it yet (added 2026-11-22) | every 5 s, before STATUS |
| `SEEN,<mac>,B,<kind>,<rssi>,<name>` | follow check (FUSION §5b, built 2026-11-22): one tracker heard in the last 5 s with RSSI ≥ −85 that is **not** with its owner; `kind` = `away` (a tag that reports its owner is absent: AirTag, Find My item, SmartTag, Google/Find Hub tag) or `tag` (trackers without that signal: Tile, Chipolo, Pebblebee, UNKNOWN state); name = tracker type + owner state. Tags NEAR their owner are left out. At most 40, other static Bluetooth and Wi-Fi not yet | every 5 s, after the DEV batch |
| `PLACE,<bssid>,…` | up to 8 strongest access point BSSIDs heard in the last 5 s, so the app can tell stops apart indoors (built 2026-11-22) | every 5 s |
| `SOS,<source>` | the person asked for help on the board (2026-12-05): `source` = `touch` (the 911 pill on the touch screen, after its Cancel / Call confirm) or `button` (three quick presses of button D1, no board sheet; silent in discreet mode). The board cannot call; the app shows a 10 s countdown (Cancel / Call now) and then opens the phone's dialer or Messages to the number in Settings → "Board's 911 button" (its own number, else the trusted contact; nothing built in, never 911 unless typed). One ask at a time: a repeat during the countdown is ignored. The app answers with `SOSACK` | on request |
| `[VENDOR] …`, `[TAG] …`, `[ADV] …`, `[DEV] …`, `--- WiFi ---`, `min … max …` | human-readable reports and survey lines | serial and BLE |

Thermal characteristic chunks: `[seq u8][offset u16 LE][int16 LE centi-°C × n]`,
`n` fitted to the MTU (200 pixels at MTU 517 → 4 chunks per frame). A frame
is complete when 768 pixels of one `seq` have arrived. Sent only after
`THERM,1`; with an MTU under 134 only every 4th frame is sent.

### Laptop / phone → board

```
HELLO                 reply INFO
PING                  "find device": toast APP: HERE on the OLED and a chirp (unless SOUND,0)
HAPTIC,<0|1|T>        vibration motors (2026-11-29) off / on (default on, not saved), or T = buzz front, left, right,
                      back in turn (placement check). Vibration follows the locator on LOCATE and the nearest away
                      tracker on TRACKERS, independent of SOUND and DISCREET. USB or the phone; no reply line
CONFIRM,<mac>|OFF     "confirm this camera": park on that Wi-Fi device's channel (looked up by the board), pause the
                      BLE scan, stream its WATCH line to the phone every second. Releases itself 20 s after the last
                      CONFIRM (the app renews it every 8 s). Paired phone or USB only; refused in dev mode.
                      Replies CONFIRM,ON,<mac>,<ch> | CONFIRM,NOCH,<mac> (channel unknown) | CONFIRM,OFF,<app|timeout> |
                      CONFIRM,REFUSED,dev
NAME,<text>           the board's own name, saved in flash, reported in INFO; printable ASCII, commas
                      dropped, 24 characters; empty clears it. Never advertised over Bluetooth
TARGET,<mac>          locator follows this device (Wi-Fi or Bluetooth address)
TARGET,AUTO           follow the top-ranked suspect (default)
TARGET,NONE           no target
PAGE,<0-3>            OLED page: 0 heat, 1 wifi, 2 locator, 3 trackers
SOUND,<0|1>           buzzer on/off
DISCREET,<0|1>        discreet mode (2026-11-24): the board poses as a power bank (battery + % on both screens,
                      silent, no toasts, Bluetooth name "Power Bank" instead of "Phygital"), saved in flash; on the board, the touch screen's header turns it on and a 3 s hold on the decoy turns it off (three quick presses did both until 2026-12-05; they now send `SOS,button`). USB or the paired phone (the apps'
                      Hide sends 1; the unlock code sends 0 if Hide sent the 1). No reply
SOSACK,<state>        the app's answer to SOS (2026-12-05): ask (countdown showing), nonumber (no number set: the app
                      says so), cancel (cancelled on the phone), call / text (dialer or Messages opened; the person
                      still presses Call / Send), failed (it could not open). The board ignores it for now (unknown
                      commands are dropped); meant for an "Asking phone" → "Phone is calling" toast
THERM,<0|1>           stream thermal frames over BLE
                      (2026-12-05) also pauses the board's tracker scan while a phone is linked and THERM is 1;
                      the apps send THERM,1 on every connection, so in practice the scan is off whenever a phone
                      is linked (the Bluetooth controller crashes with scan + link: CHANGELOG 2026-12-04/05).
                      Serial logs SCAN paused: app Thermal open / SCAN resumed (Thermal closed)
SWEEP,<s>|OFF         (2026-12-05) on-demand sweep: scan for trackers for <s> s (10-120, default 90), overriding
                      SCAN,0 and the THERM pause. Replies SWEEP,START,<s>. From the phone the board then drops the
                      link (no APP OFF toast), stops advertising until the sweep ends so the app can't reconnect
                      mid-scan, then advertises again and sends SWEEP,DONE once the app is linked (given up after
                      60 s). From USB nothing is dropped and SWEEP,DONE follows at once. The apps expect the drop
                      and keep showing "connected" (Sweep.kt / Sweep.swift handoff). OFF ends a sweep early
SURVEY,<0|1>          survey mode ([ADV]/[DEV] lines for tools/survey.py); USB serial only
DET,<r>,<a>,<s>,<x>,<y>,<dC>,<heat>   heat detector result from the laptop or phone: heat 0 none, 1 lead, 2 strong;
                                   r/a/s are the methods inside it (debug). Old hosts omit <heat>; the board then uses 2 of 3

# radio measurement (laptop only; never sent in normal use; defaults restore normal behaviour)
# USB serial only since 2026-11-22: over Bluetooth these, SURVEY and TFT are refused (logged as "BLE: refused ...")
CH,<0-13>[,+|-]       0 = hop as usual (default), n = stay on channel n; ,+ / ,- = listen 40 MHz wide (secondary above/below)
SCAN,<0|1>            pause/resume the Bluetooth tracker scan (takes effect when the current 5 s round ends; phone link stays up)
FAVOR,<0|1>           channel favouring for a Wi-Fi target off/on (default on)
RADIO,<0|1>           RADIO line every second off/on (default off)
FILTER,<ALL|DEFAULT>  promiscuous filter: DEFAULT = management + data + ACK/BlockAck (receipts, on at boot since 2026-11-22);
                      ALL adds every control subtype and MISC packets; never frames with a failed checksum
WATCH,<mac>|OFF       WATCH line for one transmitter

# phone link (USB serial only; refused over Bluetooth)
DEVLINK,<0|1>         1 = dev access: phones connect without a code; 0 = pairing required (default).
                      Saved in flash; the board restarts to apply it
PAIR,FORGET           forget every paired phone (each must pair again with a new code)
                      and drop the connected one; also a 5 s hold of the board's button
```

## B. Sensor node ↔ host protocol

USB CDC serial, 921600 baud, one JSON object per line. Lines not starting with
`{` (boot logs) are ignored. `ms` is node uptime; the host stamps its own `ts`
(unix seconds) on receipt and stores it in recordings.

## Node → host

| `t` | Fields | Meaning |
|---|---|---|
| `hello` | `fw, ir, haptic` | boot; which peripherals were found |
| `tx` | `ch, dur, mac, peer, bytes, frames, rssi` | data frames sent by transmitter `mac` (802.11 addr2) during one dwell of `dur` ms on `ch`; `peer` = last receiver |
| `ap` | `ch, bssid, ssid, rssi` | beacon seen this dwell |
| `probe` | `ch, mac, ssid, rssi` | probe request (empty `ssid` = wildcard scan) |
| `dwell` | `ch, dur` | end of a dwell window; transmitters on `ch` not reported had 0 bytes |
| `ble` | `mac, atype, rssi, name, mfg, svc, sd, conn, flags` | one advertisement; `mfg` hex incl. 2-byte LE company ID; `svc` UUID list; `sd` {uuid: hex}; `flags` advertising flags byte (-1 if absent; tells Find Hub phones `0x02` from tags `0x06`) |
| `ir` | `w, h, d` | MLX90640 frame; `d` = base64 of `w*h` little-endian int16 centi-°C, row-major |
| `ack` | `cmd, ch, hop` | command echo |

## Host → node

```
hop              resume channel hopping 1–13
lock <ch>        stay on one channel (used by the motion test)
haptic <effect>  DRV2605 ROM effect id (1 = click, 14 = strong buzz)
thermal on|off
```
