#!/usr/bin/env python3
"""Build the 07_Archive/03_Electronics_Power schematic and power specification (HTML -> PDF).

Why (2026-12-12): the archive needs an annotated schematic and a power specification. Every part of
Iris is a breakout module, so the schematic is a wiring diagram of modules, pins and bus addresses.
Sources: pin map in CLAUDE.md and tft_ui.h / Phygital.ino (pins, I2C addresses, haptic channels
0/2/4/7 from the 2026-11-29 I2C scan), Raul's connections.csv (harness), docs/HARDWARE.md (power
targets) and docs/PURCHASES.md (the 2500 mAh AKZYTUE LiPo actually bought). No current was ever
measured, so every current below is an ESTIMATE from datasheets or typical module values, marked so.
Run from the repo root:  python3 -I submission/build_electronics_docs.py
then print both HTML files with headless Chrome (the script prints the commands).
"""
import csv
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "submission/07_Archive/03_Electronics_Power"
SRC = OUT / "source/electronics_docs"
SRC.mkdir(parents=True, exist_ok=True)
FONT = "../../../../../docs/charts/fonts"   # from SRC to the repo's Mona Sans

# ---------------------------------------------------------------- power budget (all ESTIMATES)
BATTERY_MAH, USABLE = 2500, 0.80   # AKZYTUE 3.7 V 2500 mAh (PURCHASES.md); ~80 % usable above LDO dropout
parts = [  # key, part, mA, basis
    ("esp_on", "ESP32-S3 (XIAO), Wi-Fi sniffer + Bluetooth scan running", 100,
     "Espressif datasheet: Wi-Fi receive ≈ 88–91 mA, plus the CPU at 240 MHz"),
    ("esp_paused", "ESP32-S3 (XIAO), radios paused (On demand), phone link idle", 45,
     "datasheet modem-sleep at 240 MHz ≈ 40–66 mA; low end, CPU mostly idle"),
    ("tft", "2.8\" ILI9341V screen incl. backlight", 70,
     "typical 2.8\" module: 4 backlight LEDs at ~15 mA plus the controller"),
    ("touch", "FT6336G touch controller", 3, "datasheet active mode, a few mA"),
    ("mlx", "MLX90640 thermal camera, 8 Hz", 20, "Melexis datasheet: ≤ 23 mA supply current"),
    ("oled", "0.96\" SSD1306 OLED (expansion board)", 8, "mostly dark pages; ~10–20 mA fully lit"),
    ("drv_idle", "4 × DRV2605L drivers + TCA9548A mux, idle", 2, "datasheets: ≈ 0.5 mA per driver, mux µA"),
    ("misc", "XIAO regulator, LEDs, pull-ups", 3, "allowance"),
    ("motor", "one ERM coin motor (10 × 3 mm) while pulsing", 80, "typical rating ≈ 70–90 mA at 3 V"),
    ("buzzer", "buzzer while clicking", 25, "typical small magnetic buzzer; clicks are 40–120 ms"),
]
mA = {k: v for k, _, v, _ in parts}
base_on = mA["esp_on"] + mA["tft"] + mA["touch"] + mA["mlx"] + mA["oled"] + mA["drv_idle"] + mA["misc"]
base_paused = base_on - mA["esp_on"] + mA["esp_paused"]
sweep_share = 30 / 300           # On demand: one 30 s sweep view (SWEEP_VIEW_MS) every 5 min (assumption)
on_demand = base_paused + (base_on - base_paused) * sweep_share
duty_close = 1.0                 # VERY CLOSE: all 4 motors buzz steadily (hapticTask, count == 4)
very_close = base_on + 4 * mA["motor"] * duty_close
far = base_on + 1 * mA["motor"] * (70 / 1000)
peak = base_on + 4 * mA["motor"] + mA["buzzer"]
no_screen_paused = base_paused - mA["tft"]
# Path to 24 h (2026-12-12): every row keeps the same usage (one 30 s sweep every 5 min, screen and
# radios on during the sweep), so only the time between sweeps changes. None of this is built.
ESP_LIGHT_SLEEP = 10   # ESTIMATE: ESP32-S3 average in automatic light sleep, waking for the phone link
dark_mix = no_screen_paused + (base_on - no_screen_paused) * sweep_share
sleep_paused = no_screen_paused - mA["esp_paused"] + ESP_LIGHT_SLEEP
sleep_mix = sleep_paused + (base_on - sleep_paused) * sweep_share
hours_at = lambda ma, cap: cap * USABLE / ma
path = [  # change, battery mAh, average mA, what it takes
    ("Today: On demand, screen always on", 2500, on_demand, "nothing; this is the firmware as submitted"),
    ("Screen dark between sweeps", 2500, dark_mix,
     "wire the screen's LED (backlight) pin, now left open, to a free pin such as D2; turn it off between sweeps, a tap wakes it"),
    ("Screen dark + light sleep between sweeps", 2500, sleep_mix,
     f"firmware: automatic light sleep while the radios are paused (ESP32-S3 ≈ {ESP_LIGHT_SLEEP} mA average, rough); keep the phone link"),
    ("5000 mAh pack, today's firmware", 5000, on_demand, "hardware: a larger 1-cell pack; check it fits the 161 × 79 × 69 mm layout"),
    ("5000 mAh pack + screen dark between sweeps", 5000, dark_mix, "both of the above"),
]
modes = [  # name, mA, what it is
    ("Constant sweep (default): radios always on, screen on", base_on,
     "Settings → Constant sweep. What the device does when simply switched on."),
    ("On demand, between sweeps: radios paused", base_paused,
     "setRadiosPaused(): Wi-Fi sniffer and tracker scan off, phone link up."),
    ("On demand, one 30 s sweep every 5 min", on_demand, "time-weighted mix of the two rows above (usage assumption)"),
    ("Locating, target FAR: 1 motor, 70 ms per 1 s", far, "hot/cold haptics at the far end"),
    ("Locating, target VERY CLOSE: 4 motors, steady", very_close, "worst sustained case"),
]
hours = lambda ma: BATTERY_MAH * USABLE / ma

with open(OUT / "power_budget.csv", "w", newline="") as f:
    w = csv.writer(f)
    w.writerow(["kind", "item", "current_mA_estimate", "battery_hours_estimate", "basis"])
    for k, part, v, basis in parts:
        w.writerow(["part", part, v, "", basis])
    for name, v, what in modes:
        w.writerow(["mode", name, round(v), round(hours(v), 1), what])
    w.writerow(["peak", "all four motors on + buzzer + radios + screen", round(peak), "", "instantaneous"])
    for c, cap, ma, what in path:
        w.writerow(["path_to_24h", f"{c} ({cap} mAh)", round(ma), round(hours_at(ma, cap), 1), what])
print(f"base_on {base_on} paused {base_paused} on_demand {on_demand:.0f} very_close {very_close:.0f} far {far:.0f} peak {peak} dark {no_screen_paused}")

STYLE = f"""
@font-face {{ font-family: "Mona Sans"; src: url("{FONT}/MonaSans-Regular.ttf"); font-weight: 400; }}
@font-face {{ font-family: "Mona Sans"; src: url("{FONT}/MonaSans-SemiBold.ttf"); font-weight: 600; }}
:root {{ --ink:#14201a; --muted:#5b665f; --rule:#d9ddd7; --tint:#f3f5f1; --pwr:#c23a3a; --spi:#2f6fb3; --i2c:#7257c9; --ctl:#c8812b; }}
* {{ box-sizing: border-box; }}
body {{ font-family: "Mona Sans", sans-serif; color: var(--ink); margin: 0; font-size: 9pt; line-height: 1.38; }}
h1 {{ font-size: 17pt; font-weight: 600; letter-spacing: -0.015em; margin: 0 0 4pt; }}
h2 {{ font-size: 11.5pt; font-weight: 600; margin: 12pt 0 4pt; }}
p {{ margin: 0 0 6pt; }}
.meta {{ color: var(--muted); font-size: 8pt; margin-bottom: 8pt; }}
table {{ border-collapse: collapse; width: 100%; font-size: 8.2pt; margin: 3pt 0 8pt; }}
th {{ text-align: left; font-weight: 600; border-bottom: 0.9pt solid var(--ink); padding: 2.5pt 6pt 2.5pt 0; vertical-align: bottom; }}
td {{ border-bottom: 0.5pt solid var(--rule); padding: 2.4pt 6pt 2.4pt 0; vertical-align: top; }}
td.n {{ text-align: right; white-space: nowrap; }}
b {{ font-weight: 600; }}
ul {{ margin: 2pt 0 6pt; padding-left: 13pt; }} li {{ margin-bottom: 2.5pt; }}
.box {{ background: var(--tint); border-radius: 5pt; padding: 7pt 10pt; margin: 6pt 0 8pt; }}
.page {{ page-break-after: always; }} .page:last-child {{ page-break-after: auto; }}
code {{ font-size: 7.8pt; }}
"""

# ---------------------------------------------------------------- schematic SVG (landscape page 1)
def box(x, y, w, h, title, lines=(), fill="#ffffff", stroke="#14201a", r=6, tsize=11):
    s = f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{fill}" stroke="{stroke}" stroke-width="1.2"/>'
    s += f'<text x="{x+10}" y="{y+18}" font-size="{tsize}" font-weight="600">{title}</text>'
    for i, t in enumerate(lines):
        s += f'<text x="{x+10}" y="{y+33+i*13}" font-size="9" fill="#5b665f">{t}</text>'
    return s

def wire(x1, y1, x2, y2, color, label="", lx=None, ly=None, anchor="middle", dash=False):
    d = ' stroke-dasharray="4 3"' if dash else ""
    s = f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="1.6"{d}/>'
    if label:
        s += f'<text x="{lx if lx is not None else (x1+x2)/2}" y="{ly if ly is not None else y1-4}" font-size="8.5" text-anchor="{anchor}" fill="{color}">{label}</text>'
    return s

def dot(x, y, c): return f'<circle cx="{x}" cy="{y}" r="2.8" fill="{c}"/>'

PWR, SPI, I2C, CTL, GND = "#c23a3a", "#2f6fb3", "#7257c9", "#c8812b", "#14201a"
g = []
# power in
g.append(box(30, 150, 180, 62, "LiPo 3.7 V · 2500 mAh", ["AKZYTUE, 1 cell · JST-PH 2.0", "→ BAT socket on the carrier"], fill="#fbefef", stroke=PWR))
g.append(box(30, 250, 180, 50, "USB-C 5 V", ["charging, laptop serial, flashing"], fill="#fbefef", stroke=PWR))
g.append(wire(210, 181, 285, 181, PWR, "BAT + / −", 248, 175))
g.append(wire(210, 275, 285, 275, PWR, "VBUS", 248, 269))
# antenna
g.append(box(300, 64, 250, 46, "Taoglas FXP70 · 2.4 GHz antenna", ["flex patch on the inside of the shell wall"], fill="#f3f5f1"))
g.append(wire(420, 110, 420, 160, GND, "U.FL", 432, 138, "start"))
# carrier + XIAO
g.append(box(285, 140, 330, 380, "XIAO Expansion Board (carrier)", [], fill="#f7f8f6", r=8))
g.append(box(300, 160, 165, 150, "Seeed XIAO ESP32-S3", ["dual-core 240 MHz, 8 MB PSRAM", "Wi-Fi 2.4 GHz (listen only)", "Bluetooth LE (passive scan,", "  paired phone link)", "LiPo charger on board", "3.3 V regulator → 3V3 rail"], fill="#ffffff"))
g.append(box(480, 160, 120, 62, "OLED 128×64", ["SSD1306 · I²C 0x3C"], fill="#ffffff"))
g.append(box(480, 232, 120, 44, "Button", ["D1 · GPIO2"], fill="#ffffff"))
g.append(box(480, 286, 120, 44, "Buzzer", ["A3 · GPIO4"], fill="#ffffff"))
g.append(box(300, 330, 300, 106, "Rails and notes", ["3V3: XIAO regulator → OLED, Grove parts, haptics", "5V/VBUS: USB 5 V → screen VCC (see note 1)", "Charger probe at I²C 0x6B: no valid ID (no gauge)", "Pin D2 (GPIO3) not used by Iris"], fill="#ffffff"))
g.append(box(300, 450, 300, 52, "2 × Grove I²C sockets", ["SDA D4/GPIO5 · SCL D5/GPIO6 · 3V3 · GND"], fill="#ffffff"))
# screen
SX = 790
g.append(box(SX, 140, 236, 270, "Haldzemo 2.8\" IPS touch screen", ["ILI9341V display, 240 × 320, SPI", "FT6336G touch, I²C 0x38 (polled)", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "open: LED, MISO, CTP_INT, SD_CS"], fill="#ffffff"))
pins = [  # y, carrier label, screen label, color
    (200, "5V/VBUS", "1 VCC", PWR), (218, "GND", "2 GND", GND), (236, "D0 · GPIO1", "3 LCD_CS", SPI),
    (254, "D6 · GPIO43", "4 LCD_RST", CTL), (272, "D9 · GPIO8", "5 LCD_RS / DC", SPI), (290, "D10 · GPIO9", "6 SDI / MOSI", SPI),
    (308, "D8 · GPIO7", "7 SCK", SPI), (326, "D7 · GPIO44", "11 CTP_RST", CTL),
    (344, "D4 · GPIO5 (SDA)", "12 CTP_SDA", I2C), (362, "D5 · GPIO6 (SCL)", "10 CTP_SCL", I2C)]
for y, a, b, c in pins:
    g.append(wire(615, y, SX, y, c))
    g.append(dot(615, y, c)); g.append(dot(SX, y, c))
    g.append(f'<text x="622" y="{y-3}" font-size="8.5" fill="{c}">{a}</text>')
    g.append(f'<text x="{SX+8}" y="{y+3}" font-size="8.5" fill="{c}">{b}</text>')
g.append(f'<text x="700" y="385" font-size="8" fill="#5b665f" text-anchor="middle">2.54 mm jumpers, ~100 mm</text>')
# I2C bus
BY1, BY2 = 560, 576
g.append(wire(330, BY1, 1010, BY1, I2C)); g.append(wire(330, BY2, 1010, BY2, I2C))
g.append(f'<text x="985" y="{BY1-6}" font-size="9" fill="{I2C}" text-anchor="end" font-weight="600">I²C bus · SDA (upper) · SCL (lower) · 3V3 and GND ride along in every Grove cable</text>')
g.append(wire(350, 502, 350, BY1, I2C)); g.append(dot(350, BY1, I2C))
g.append(wire(366, 502, 366, BY2, I2C)); g.append(dot(366, BY2, I2C))
g.append(f'<text x="372" y="470" font-size="8.5" fill="{I2C}" transform="rotate(-90 372 470)"> </text>')
# MLX
g.append(box(300, 610, 190, 64, "MLX90640 thermal camera", ["I²C 0x33 · 3V3 · Grove, ~150 mm", "32 × 24 px, 55° view, faces forward"], fill="#ffffff"))
g.append(wire(380, BY1, 380, 610, I2C)); g.append(dot(380, BY1, I2C))
g.append(wire(396, BY2, 396, 610, I2C)); g.append(dot(396, BY2, I2C))
# TCA
g.append(box(520, 610, 170, 64, "TCA9548A I²C mux", ["address 0x70 · 3V3 · Grove", "one channel open at a time"], fill="#ffffff"))
g.append(wire(590, BY1, 590, 610, I2C)); g.append(dot(590, BY1, I2C))
g.append(wire(606, BY2, 606, 610, I2C)); g.append(dot(606, BY2, I2C))
# drivers 2x2
drv = [(300, "ch0 · front"), (480, "ch2 · left"), (660, "ch4 · right"), (840, "ch7 · back")]
g.append(f'<path d="M605 674 L605 690 M382 690 L922 690" fill="none" stroke="{I2C}" stroke-width="1.4"/>')
g.append(f'<text x="612" y="685" font-size="8.5" fill="{I2C}">mux channels 0, 2, 4, 7 (SDA + SCL each)</text>')
for x, t in drv:
    g.append(f'<line x1="{x+82}" y1="690" x2="{x+82}" y2="704" stroke="{I2C}" stroke-width="1.4"/>')
    g.append(box(x, 704, 165, 58, t, ["DRV2605L 0x5A + ERM coin", "motor 10 × 3 mm · 3V3"], fill="#ffffff", tsize=10))
# touch tap down from the screen pins to the bus
g.append(wire(1000, 410, 1000, BY1, I2C, "")); g.append(dot(1000, BY1, I2C))
g.append(wire(1012, 410, 1012, BY2, I2C, "")); g.append(dot(1012, BY2, I2C))
g.append(f'<text x="992" y="490" font-size="8" fill="{I2C}" text-anchor="end">touch shares the bus (same D4/D5 pins)</text>')
# legend
lg = [(PWR, "power"), (GND, "ground / RF"), (SPI, "SPI display"), (I2C, "I²C"), (CTL, "reset lines")]
for i, (c, t) in enumerate(lg):
    g.append(f'<line x1="{30+i*105}" y1="790" x2="{56+i*105}" y2="790" stroke="{c}" stroke-width="2.4"/><text x="{62+i*105}" y="793" font-size="9">{t}</text>')
svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="20 55 1020 750" style="height:6.45in;width:auto;display:block;margin:0 auto" font-family="Mona Sans, sans-serif" fill="#14201a">{"".join(g)}</svg>'

table_rows = [
    ("Screen VCC", "5V/VBUS", "–", "Haldzemo pin 1", "power", "5 V from USB; see note 1"),
    ("Screen GND", "GND", "–", "pin 2", "ground", ""),
    ("LCD chip select", "D0", "GPIO1", "pin 3 LCD_CS", "SPI", "TFT_CS in tft_ui.h"),
    ("LCD reset", "D6", "GPIO43", "pin 4 LCD_RST", "control", "TFT_RST"),
    ("LCD data/command", "D9", "GPIO8", "pin 5 LCD_RS", "SPI", "TFT_DC"),
    ("SPI data", "D10", "GPIO9", "pin 6 SDI/MOSI", "SPI", "hardware SPI"),
    ("SPI clock", "D8", "GPIO7", "pin 7 SCK", "SPI", "hardware SPI"),
    ("Touch reset", "D7", "GPIO44", "pin 11 CTP_RST", "control", "TOUCH_RST; CTP_INT not wired (polled)"),
    ("I²C data", "D4", "GPIO5", "CTP_SDA, Grove SDA", "I²C", "shared by touch 0x38, OLED 0x3C, MLX 0x33, mux 0x70"),
    ("I²C clock", "D5", "GPIO6", "CTP_SCL, Grove SCL", "I²C", "same bus"),
    ("Button", "D1", "GPIO2", "carrier button", "input", "1 press sound, 2 page, 3 SOS, 5 s hold forget phones"),
    ("Buzzer", "A3", "GPIO4", "carrier buzzer", "output", "tone() clicks; silent in discreet mode"),
    ("Antenna", "U.FL", "–", "Taoglas FXP70", "RF", "on the shell wall: ~11 dB better than on the board"),
    ("Battery", "BAT", "–", "LiPo JST-PH 2.0", "power", "check pack polarity before plugging"),
    ("Haptic front/left/right/back", "via mux", "–", "TCA9548A ch 0/2/4/7", "I²C", "each DRV2605L at 0x5A; I²C scan 2026-11-29"),
]
trs = "".join(f"<tr><td>{a}</td><td>{b}</td><td>{c}</td><td>{d}</td><td>{e}</td><td>{f}</td></tr>" for a, b, c, d, e, f in table_rows)
schematic_html = f"""<!DOCTYPE html><html><head><meta charset="utf-8"><title>Iris wiring schematic</title>
<style>{STYLE} @page {{ size: Letter landscape; margin: 0.4in 0.45in; }} .page {{ height: 7.6in; overflow: hidden; }}</style></head><body>
<section class="page">
<h1>Iris: Wiring Schematic</h1>
<p class="meta">STU 1231 · Project 3 · Sec4 · Alpha prototype as built, December 2026 · every part is a breakout module, so this shows modules, pins and bus addresses, not a PCB. Sources: tft_ui.h and Phygital.ino (pins, addresses), connections.csv (harness), I²C scan of 2026-11-29 (haptic channels).</p>
{svg}
</section>
<section class="page">
<h1>Pin Map and Notes</h1><style>.tight td{{padding:1.3pt 6pt 1.3pt 0;font-size:7.9pt}} .tight li{{margin-bottom:1.5pt}}</style><div class="tight">
<table><tr><th>Signal</th><th>XIAO pin</th><th>GPIO</th><th>Goes to</th><th>Type</th><th>Notes</th></tr>{trs}</table>
<h2>I²C Addresses</h2>
<table><tr><th>Address</th><th>Part</th><th>Where</th></tr>
<tr><td>0x33</td><td>MLX90640 thermal camera</td><td>Grove; optional at runtime (the sketch retries every 5 s)</td></tr>
<tr><td>0x38</td><td>FT6336G touch</td><td>on the screen module, polled</td></tr>
<tr><td>0x3C</td><td>SSD1306 OLED</td><td>on the carrier</td></tr>
<tr><td>0x70</td><td>TCA9548A mux</td><td>Grove; only <code>hapticTask()</code> switches its channels</td></tr>
<tr><td>0x5A (×4)</td><td>DRV2605L haptic drivers</td><td>behind the mux on channels 0, 2, 4, 7, so the same address never collides</td></tr>
<tr><td>0x6B</td><td>charger probe</td><td>read-only probe in the HEALTH line; returned no valid part ID, so there is no battery gauge</td></tr></table>
<h2>Notes</h2>
<ul>
<li><b>1 · Screen supply.</b> The harness takes the screen's VCC from the carrier's 5V/VBUS pin. On the XIAO that pin carries USB 5 V. Check with a meter that the screen still gets power when the board runs on the battery alone; if it doesn't, the screen needs a boost converter or a 3.3 V supply.</li>
<li><b>2 · Haptic channels.</b> The firmware and the 2026-11-29 I²C scan use mux channels 0, 2, 4, 7. The Studio harness export (<code>connections.csv</code>) lists CH0–CH3; this drawing follows the hardware.</li>
<li><b>3 · Haptic current.</b> Four ERM motors draw about 320 mA together at the VERY CLOSE level, where they buzz steadily, all from the 3V3 rail (see the power specification). The harness notes flag this path as "not approved"; confirm it against the XIAO's 3.3 V regulator rating.</li>
<li><b>4 · Listen only.</b> The radio never joins a network or transmits on cellular bands; the only transmission is the encrypted Bluetooth link to a paired phone.</li>
</ul></div>
</section></body></html>"""
(SRC / "schematic.html").write_text(schematic_html)

# ---------------------------------------------------------------- power specification (portrait)
prow = "".join(f'<tr><td>{p}</td><td class="n">{v}</td><td>{b}</td></tr>' for k, p, v, b in parts)
mrow = "".join(f'<tr><td>{n}</td><td class="n">{v:.0f} mA</td><td class="n"><b>{hours(v):.1f} h</b></td><td>{w}</td></tr>' for n, v, w in modes)
power_html = f"""<!DOCTYPE html><html><head><meta charset="utf-8"><title>Iris power specification</title>
<style>{STYLE} @page {{ size: Letter; margin: 0.55in 0.6in; }} .page {{ height: 9.85in; overflow: hidden; }}</style></head><body>
<section class="page">
<h1>Iris: Power Specification</h1>
<p class="meta">STU 1231 · Project 3 · Sec4 · untethered, hand-carried device · <b>all currents are estimates</b> from datasheets and typical module values; none were measured on Alpha (no battery gauge, no meter log).</p>
<div class="box"><b>Summary.</b> Iris runs from one 3.7 V, 2500 mAh LiPo. In its default Constant mode we estimate about <b>{base_on} mA</b>, or <b>~{hours(base_on):.0f} h</b> per charge, just under the 10 h target in <code>docs/HARDWARE.md</code>. On demand mode pauses the radios between sweeps and stretches that to <b>~{hours(on_demand):.0f} h</b>. The screen backlight is the largest load after the radio, so dimming it between sweeps is the next step toward the 24 h duty-cycled target.</div>
<h2>Architecture</h2>
<ul>
<li><b>Source:</b> AKZYTUE 1-cell LiPo, 3.7 V nominal, 2500 mAh, JST-PH 2.0, into the carrier's battery socket (bought 2026-11-03, <code>PURCHASES.md</code>).</li>
<li><b>Charging:</b> through USB-C by the XIAO ESP32-S3's on-board charger. <code>HARDWARE.md</code> notes it is slow for a 2500 mAh pack; a bq24074 charger board was planned and not fitted.</li>
<li><b>Rails:</b> the XIAO's regulator makes 3.3 V for the ESP32-S3, OLED, thermal camera, mux and haptic drivers. The screen's VCC is on 5V/VBUS (see schematic note 1).</li>
<li><b>Duty cycling in firmware:</b> <i>On demand</i> (touch-screen Settings) turns the Wi-Fi sniffer and the tracker scan off between sweeps (<code>setRadiosPaused()</code>); a sweep keeps them on for 30 s. It never pauses while a phone is linked, while locating or in discreet mode. Haptics pulse for 70 ms, from once per second at FAR to faster when closer; at VERY CLOSE all four motors buzz steadily.</li>
<li><b>No sleep mode yet:</b> the CPU stays at 240 MHz; there is no light or deep sleep and no backlight control.</li>
</ul>
<h2>Current by Part</h2>
<table><tr><th>Part</th><th style="text-align:right">mA (est.)</th><th>Basis</th></tr>{prow}</table>
</section>
<section class="page">
<h2 style="margin-top:0">Current and Runtime by Mode</h2>
<table><tr><th>Mode</th><th style="text-align:right">Current</th><th style="text-align:right">Runtime</th><th>What it is</th></tr>{mrow}</table>
<p class="meta">Runtime = 2500 mAh × 80 % usable ÷ current. The regulator is linear, so battery current ≈ load current. Peak with all four motors and the buzzer on at once: about <b>{peak} mA</b>, 0.2 C for this pack.</p>

<h2>Against the Targets</h2>
<table><tr><th>Target (docs/HARDWARE.md)</th><th>Estimate</th><th>Status</th></tr>
<tr><td>≥ 10 h always on</td><td>~{hours(base_on):.1f} h (Constant)</td><td>just short; within the error of these estimates</td></tr>
<tr><td>≥ 24 h duty-cycled</td><td>~{hours(on_demand):.0f} h (On demand, screen on)</td><td>not met with today's firmware; see Path to 24 h below</td></tr>
<tr><td>Locating a device for a few minutes</td><td>{very_close:.0f} mA at worst</td><td>fine: 10 min of VERY CLOSE haptics costs ~{very_close/6:.0f} mAh, ~{very_close/6/2500*100:.0f} % of the pack</td></tr></table>
<h2>Path to 24 h</h2>
<p>Same usage in every row: On demand, one 30 s sweep every 5 min, screen and radios on during each sweep. Only the time between sweeps or the battery changes. <b>None of these changes is built</b>, and the currents are estimates.</p>
<table><tr><th>Change</th><th style="text-align:right">mAh</th><th style="text-align:right">Average</th><th style="text-align:right">Runtime</th><th>What it takes</th></tr>{"".join(f'<tr><td>{c}</td><td class="n">{cap}</td><td class="n">{ma:.0f} mA</td><td class="n"><b>{hours_at(ma, cap):.0f} h</b></td><td>{w}</td></tr>' for c, cap, ma, w in path)}</table>
<p>Turning the screen off alone gets close (~{hours_at(dark_mix, 2500):.0f} h). Adding light sleep, or the 5000 mAh pack, clears 24 h. The firmware route is cheaper: no new part, and the pack stays 2500 mAh. Fewer sweeps only pay off once the time between them is cheap: one sweep every 10 min instead of 5 adds ~{hours_at(sleep_paused + (base_on - sleep_paused) * 30 / 600, 2500) - hours_at(sleep_mix, 2500):.0f} h with light sleep, but under 1 h today.</p>
</section>
<section class="page">
<h2 style="margin-top:0">Risks and Checks</h2>
<ul>
<li><b>Screen on battery.</b> Its VCC comes from 5V/VBUS, which on the XIAO is USB power. Verify it lights with the USB cable unplugged.</li>
<li><b>Haptic peak on 3.3 V.</b> About 320 mA of motors plus ~{base_on} mA of everything else, all through the XIAO's regulator. Check the regulator's rating and the voltage dip at VERY CLOSE (a dip shows as thermal-camera read failures, <code>frames_failed</code> in HEALTH).</li>
<li><b>Heat.</b> The battery and the XIAO warm the inside of the shell; keep the thermal camera away from them so it doesn't see its own electronics.</li>
<li><b>No fuel gauge.</b> The battery percentage on the discreet-mode decoy is not measured. The probe at 0x6B found no charger IC that reports charge state.</li>
<li><b>Pack safety.</b> Use a pack with a protection circuit, check JST polarity before plugging (packs differ), and don't charge it inside a closed bag.</li>
</ul>
<h2>How to Measure (Not Yet Done)</h2>
<ol>
<li>Unplug the battery. Power Alpha through a USB-C inline power meter from a power bank.</li>
<li>For 5 min each, log the meter while the board is in: Constant; On demand idle; locating at FAR; locating at VERY CLOSE (hold the target next to it). The HEALTH line's <code>radios=on|paused</code> confirms the mode.</li>
<li>Replace the "mA (est.)" column in <code>power_budget.csv</code> with the measured values. USB power is 5 V, so scale by 5 / 3.7 V for battery current, then recompute runtime.</li>
<li>Run one full discharge in Constant mode with the HEALTH log on. The time to shutdown is the real runtime.</li>
</ol>
<p class="meta">Files: <code>power_budget.csv</code> (the tables above, machine-readable); <code>source/electronics_docs/</code> (HTML sources); <code>submission/build_electronics_docs.py</code> in the repo regenerates both PDFs.</p>
</section></body></html>"""
(SRC / "power_spec.html").write_text(power_html)
print(f"path: dark {dark_mix:.0f} sleep {sleep_mix:.0f}"); print("wrote", SRC / "schematic.html", SRC / "power_spec.html", OUT / "power_budget.csv")
