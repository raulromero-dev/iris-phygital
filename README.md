# Phygital: surveillance detection

MDE Fall Studio 2026 · Raul, Aaron, Lily

## Objective

Help a person answer **"Am I being monitored?"** in a private space they don't
control, such as an Airbnb, a hotel room or a car. Non-consensual recording and
tracking overwhelmingly targets women. The tools to find hidden devices are
either expensive professional gear or apps that only work when you are on the
same WiFi network as the device. We want a small handheld that works
**without joining any network** and tells a non-expert, room by room, whether
something is there and where.

What it should find:

- **Hidden WiFi cameras**: mini "spy" cameras, cameras hidden in chargers,
  clocks and smoke detectors
- **GPS trackers**: cellular trackers such as Tracki placed in a bag or car
- **Bluetooth trackers**: AirTag, Tile, SmartTag and similar, when separated
  from their owner
- **Recording smart glasses**: Meta Ray-Ban and Oakley, Snap Spectacles

## Description

A handheld sensor node (Seeed XIAO ESP32-S3 with a 2.4 GHz antenna, an
MLX90640 32×24 thermal camera and a DRV2605L haptic motor) streams raw sensor
data to a laptop dashboard. The person sweeps the room. The device buzzes
faster as they get closer to a suspect ("hot or cold"), so they can watch the
room instead of the screen, and finishes with a short safety guide.

How devices are recognised:

- **WiFi, passively.** The radio listens to every WiFi frame nearby without
  connecting. Contents are encrypted, but the sender's address, frame sizes
  and timing are not. Cameras show up as devices that never sleep, send a
  steady stream of small frames, or upload video that grows when you move in
  front of them (the motion test).
- **Address patterns.** The first bytes of a device's address name the company
  that made its chip. Cheap spy cameras often carry placeholder addresses
  (`00:00:00:…`) or chips from makers common in cameras and trackers.
- **Bluetooth.** Trackers and glasses are identified by what they advertise,
  not by address, since their addresses rotate.
- **Heat.** Powered electronics are warmer than their surroundings; the thermal
  camera helps find cameras that record to an SD card and have no radio.

First bench result (2026-11-02): a 1080p WiFi mini camera (iWFCam app) was
heard in 100% of five-second windows while on and never while off. Its address,
`00:00:00:13:4A:AE`, is a firmware placeholder rather than a registered maker.

## Vendor prefix rules

[`data/vendor_prefixes.csv`](data/vendor_prefixes.csv) lists the 1,198
address prefixes we treat as evidence, built from the IEEE registry (MA-L,
MA-M and MA-S lists, November 2026). Each row gives the prefix, the registered
company, the rule group, the device category it points to and a weight.
[`docs/VENDORS.md`](docs/VENDORS.md) is the same list grouped by company.

| Rule group | Points to | Weight | Prefixes |
|---|---|---|---|
| Known device (confirmed on our bench) | camera | 0.95 | 1 |
| Placeholder (`00:00:00`, `00:11:22`, `12:34:56`, `aa:bb:cc`) | camera | 0.3–0.45 | 4 |
| Camera brands (Hikvision, Dahua, EZVIZ, Ring, Wyze, Reolink…) | camera | 0.5 | 199 |
| Camera chips (AltoBeam, iComm, Beken, Ingenic, SigmaStar…) | camera | 0.35 | 119 |
| GPS tracker makers (Teltonika, Queclink, Concox, Invoxia…) | GPS tracker | 0.45 | 18 |
| Cellular modules (Quectel, SIMCom, u-blox, Fibocom…) | GPS tracker | 0.3 | 158 |
| Smart-glasses makers (Meta Platforms, Luxottica) | glasses | 0.35 | 18 |
| Generic IoT chips (Espressif, Tuya, AzureWave, AMPAK…) | camera | 0.15 | 681 |

A prefix alone is a lead, not a verdict: many brands own no prefix and ship
their chip maker's, and the same chips power plugs and light bulbs. The weights
are starting estimates to be fitted on labelled bench recordings.
