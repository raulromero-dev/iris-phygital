# Sensor node ↔ host protocol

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
