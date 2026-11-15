# Phygital Hardware Workbench

Public app: [phygital-studio.vercel.app](https://phygital-studio.vercel.app/)
— no login or password required.
The previous `phygital-hardware-studio.vercel.app` address remains available.

An internal planning page for the Phygital counter-surveillance prototype. It
helps the team assemble a discreet handheld device, identify how parts connect,
and decide what to measure, fit or purchase next. The project focuses on reducing
non-consensual surveillance, particularly of women, using passive radio and
thermal sensing.

This folder is independent of the detector, Arduino sketch and Android app. It
does not change firmware, detection rules or thresholds. **Blender creates the
editable component models; Three.js renders them in the browser.**

## Run locally

Requires Node.js 20.19+ / 22.12+ (tested with Node 25) and npm.

```sh
cd hardware-studio
npm ci
npm run dev -- --port 5178
```

Open http://localhost:5178. `npm run build` creates a static `dist/` site;
`npm run preview -- --port 5178` serves that build. Fonts, models and the reference
photo are bundled locally. No API key, account integration or backend is needed.
Vercel hosts the public workbench without login or password protection. The
`.openai/hosting.json` manifest identifies the older private Sites deployment;
Vercel excludes that manifest, Blender source files and Git metadata from uploads.

To deploy from this directory with an authenticated Vercel CLI:

```sh
vercel link --project phygital-hardware-studio --scope raul-and-yakera
npm test
vercel --prod
```

`vercel.json` builds only this app. In Vercel project settings, both Vercel
Authentication and Password Protection are disabled, as requested. This is a
static public app: visiting it does not upload local layouts or notes.

## Two views

The interface uses a minimal black-and-white palette, self-hosted Inter for the
workspace and Inter Tight for the Phygital wordmark, inspired by ChatGPT/Codex.
These are open-source alternatives, not proprietary OpenAI brand fonts. Font
licenses ship in `public/fonts/`. The sun/moon button in the
header switches between light and dark mode, including the 3D scene and cable
guides. It follows the system theme until you choose, then remembers the choice
in this browser independently of your hardware project. The initial workspace shows
only the current assembly; **Add from inventory** expands the available parts.
Select a part in the list or 3D view to open its inspector, and close it with ×.
The sliders button contains labels, cable visibility, interior visibility and
Explode. Cable records expand below the connection map. Components default to
their CAD/photo-based material colors, with deeper blue Grove boards and a dark
unpowered LCD face. **Color / Mono** compares appearances without changing the
layout. The interface and planned cables remain neutral. Source Blender/GLB
assets are unchanged; exported assemblies include the preview material colors.
Colors are visual approximations under studio lighting, not calibrated samples.

- **Layout:** select parts, add/remove optional components, orbit or use Top/Front
  views, move/rotate with handles, or edit numeric fields and **Apply placement**.
  Dimensions can be changed under Dimensions → Apply dimensions. X is width, Y
  is height, and forward is −Z. Explode changes only the view. Return to 0% to move
  parts. The XIAO moves with the carrier unless its mount is unlocked.
- **Connections:** click two contacts or use Add cable. Each record maps one
  conductor (or one coax) between named endpoints, with cable type, harness name,
  length, diagram color, status and notes. Click a wire in the diagram or list to
  edit or remove it. Multiple conductors can share a harness name. The 3D routes
  follow the same plan. Show unused contacts to expose the remaining pins.

The right inspector contains Placement, **Pins & internals**, and Notes. Internal
blocks explain the carrier's OLED, button, buzzer, I²C sockets, RTC, microSD and
charging circuit, plus subcomponents of other modules. Onboard I²C links appear
as dashed gray lines only while the XIAO is seated. They represent the documented
socket/bus relationship, not an editable cable. MicroSD chip-select, carrier
power rails, and seller breakout circuitry remain unverified.

Purchase decisions (Investigate/Hold/Approve/Skip) are local records; nothing is
ordered or sent. Custom components can have custom contacts added from Pins &
internals. Individual kit modules should be inventoried this way; the starter kit
is not a single assemblable component.

## CrowPanel Advance 2.8″ candidate

Use **Find screens & motors → Preview CrowPanel**, or search the inventory for
CrowPanel. This is an integrated ESP32-S3 display/controller; adding it keeps
existing XIAO parts and cables intact for comparison. Use **Screen** and **Rear
connectors** in its inspector for close views. **Pins & internals** exposes the
I²C, UART and battery contacts for editable cable planning.

The model reuses Elecrow's official STEP assembly through Blender, excluding the
optional acrylic housing. The bare PCB is 81 × 54 mm; the model envelope is
81 × 54.37 × 15.92 mm, including component protrusions. Published case dimensions
are a different envelope. Check the purchased revision and reserve plug/bend
clearance. See `blender/vendor/crowpanel/` for provenance and reconstruction notes.

The board includes an ESP32-S3-WROOM-1 with a PCB antenna and a capacitive screen.
It **does not include haptic motors** or a U.FL antenna socket. Phygital's current
firmware is configured for the XIAO/carrier and needs porting. The thermal camera
and haptic bus need reviewed cables, pin order and current capacity; the planner
does not auto-wire or certify this replacement controller.

## Save, share, discuss

Changes autosave in this browser's local storage. Layouts provides compact,
bench-antenna and side-by-side presets, named snapshots, and JSON import. Undo
and redo apply to layout, cable and note changes. Presets replace geometry and
cables while preserving notes, custom inventory and purchase decisions.

Export provides:

- **JSON project:** dimensions, placement, custom contacts, cables, decisions and
  notes; import it on another browser or machine.
- **GLB assembly:** the un-exploded parts, in millimetre numeric coordinates, for
  Blender. The JSON/CSV carries wiring semantics; the GLB contains component
  geometry, not an electrical netlist or a manufactured enclosure.
- **Markdown brief / Copy brief:** paste into Codex or share with the team to
  discuss the exact configuration, cables and open questions.
- **CSV connection list:** available in Connections; one record per conductor.

There is no multi-user sync or embedded AI chat. Localhost and the hosted page
have separate browser storage. Use JSON export/import to move a study between
them. Removing a component retains its cable plan as inactive; adding it back
restores the visible routes. Snapshots are limited to the most recent 20.

## Evidence and limits

The catalogue includes the eight supplied shopping screenshots, the new board
and cable photograph, and `../docs/HARDWARE.md`. Its original inventory contains 16 entries: the
controller/carrier, thermal camera, battery, bench antenna, RF detector, motor,
JST cables, headers, starter kit, three photographed cable types, and three
candidates (strip antenna, haptic driver, charger). Pack sizes are listing claims;
photo-only cable entries do not establish a physical stock count.

- The photographed 505573 LiPo is distinct from the earlier example battery in
  the repository. **55 × 73 × 5 mm is inferred from its code, not measured.** The
  protection board, leads, seams and pouch clearance need measurement.
- The carrier model was revised to resemble the bench photograph: XIAO north,
  OLED central, Grove connectors on both sides, battery connector south.
  Dimensions and component locations remain planning proxies.
- The photographed thermal seller breakout, RF module, antenna body, connector
  envelopes and cable lengths need measurement. Even verified PCB footprints
  do not verify mounted heights. The strip antenna has no selected SKU.
- Pin labels are functional names. **Physical contact order, wire colors and
  cable continuity are not inferred.** The user can record continuity mappings
  between cable-end contacts. Approximate 3D anchors do not establish physical
  pin coordinates. Default wiring is *Planned*, not claimed bench verified.
- The carrier's D4/GPIO5 SDA and D5/GPIO6 SCL bus, D1/GPIO2 button and
  A3/D3/GPIO4 buzzer come from the sketch and Seeed pin map. Carrier Grove VCC
  and seller-board regulators/pull-ups need checking. The bare MLX90640 is 3.3 V.
- ESP32-S3 uses 2.4 GHz, regardless of the antenna's dual-band listing. AD8317
  measures RF energy; it does not identify a cellular tracker. Motors require
  a suitable driver. Check the battery polarity and one designed charging path.
- Fit uses **oriented bounding boxes**, not detailed mesh interference, thermal
  simulation or manufactured tolerances. The 15 mm thermal and 10 mm antenna
  prompts are planning heuristics, not manufacturer clearance requirements.
- Cable checks catch basic direct mismatches (power/ground, differing rails,
  crossed SDA/SCL, GPIO/motor, RF use, shared/reserved contacts). They do not
  simulate a circuit, trace arbitrary nets, certify current capacity, solve pin
  multiplexing, verify connectors, or generate fabrication-ready wiring.
  *Bench checked* is a user assertion; it does not suppress mismatch warnings.
- Screenshot prices are historical November 14, 2026 listings, not live quotes.
  Original shopping screenshots are not published because they contain account
  and delivery details. The board-only bench photograph is included as evidence.

Sources are linked per part in the app. Principal references:

- [Project hardware notes](../docs/HARDWARE.md)
- [Seeed XIAO ESP32-S3 and pin map](https://wiki.seeedstudio.com/xiao_esp32s3_getting_started/)
- [Seeed XIAO Expansion Board](https://wiki.seeedstudio.com/Seeeduino-XIAO-Expansion-Board/)
- [Melexis MLX90640](https://www.melexis.com/en/documents/documentation/datasheets/datasheet-mlx90640)
- [Analog Devices AD8317](https://www.analog.com/en/products/ad8317.html)
- [TI DRV2605L](https://www.ti.com/product/DRV2605L)
- [TI BQ24074](https://www.ti.com/product/BQ24074)

## Blender assets and implementation

`blender/parts-library.blend` is the editable source library. Rebuild the proxies
with Blender installed on PATH (tested in Blender 5.2.2):

```sh
npm run models
```

The CrowPanel uses a separate reproducible importer and editable Blender file:

```sh
node blender/convert-crowpanel.cjs
blender --background --python blender/crowpanel.py
```

Its source is `blender/crowpanel-advance-28.blend`. Connector metadata from the
manufacturer Eagle files is in `src/crowpanel-ports.json`; the UI
imports it directly so the model and selectable pins share one anchor source.

The generator writes individual GLBs to `public/models/`. Blender uses Z-up;
export converts to browser Y-up. The browser normalizes each model into its
catalogue envelope. Import an exported assembly GLB into Blender and set scene
units to millimetres (`scale_length = 0.001`); the numeric geometry is in mm.
The XIAO and thermal sensor reuse manufacturer STEP geometry; carrier placements
and pads come from Seeed’s Eagle CAD. Remaining geometry is modeled for planning.
Original sources, attribution, hashes and rebuild details are in
[`blender/vendor/README.md`](blender/vendor/README.md). The viewer fits models to
the editable planning envelopes, so exported layouts are not manufacturing CAD.

The detailed library includes recessed connectors, contacts, surface components,
plated holes, underside parts and smooth lens surfaces. Planned 3D conductors
use round tubes; their thickness and curve are illustrative, not a measured
cable gauge or bend-radius simulation. All pieces remain editable in Blender;
GLBs batch meshes by material to keep the browser responsive.

| File | Responsibility |
| --- | --- |
| `src/catalog.js` | Inventory, provenance, dimensions and layout presets |
| `src/connections.js` | Contacts, internal blocks, default cables, direct mismatch checks |
| `src/engine.js` | State validation, rotated fit checks, mounting and review export |
| `src/viewer.js` | Blender GLB loading, 3D controls, cable visualization and GLB export |
| `src/main.js` | Simple two-view UI, editing, persistence and file actions |
| `src/style.css` | Responsive layout and styling |
| `blender/generate.py` | Reproducible Blender proxy library |
| `public/reference/bench-connectors.jpg` | User-supplied board/cable photo |

## Validation

```sh
npm test
npm run build
```

The tests cover rotated fit, socket seating, carrier movement, motor dependencies,
antenna conflict, import validation, state round-trips, direct cable mismatches,
reserved pins, retained inactive connections and CSV escaping. Browser QA covers
model loading, placement/undo, cable editing/persistence, responsive layout and
exports. No firmware or physical electrical validation is implied.

### Map a real cable

Click a cable route in Layout (or choose **Cables**) to inspect every conductor
and its connector at both ends. Select a row to edit its endpoint, cable type,
length, status or continuity notes. In **Map connections** mode, select a part
and click one of its contact dots or a contact in **Pins & internals**, then
select another part and contact. The Connections view provides the same workflow
without 3D. Routes can be selected by keyboard there; cable tables are keyboard
accessible. Changes use the existing local save, Undo, JSON and CSV exports.

The header diagram shows seven contacts on each side with USB at the top. The
carrier's exposed J10/J11 headers mirror the XIAO nets; J1/J4 share D4/GPIO5 SDA
and D5/GPIO6 SCL, plus 3.3 V and ground. This is based on Seeed Eagle v1.0 200824,
not proof of the photographed board revision. The antenna route shows the U.FL
pigtail and RP-SMA mating chain. The thermal harness maps four functions; trace
its seller-specific connector order before applying power.

### Battery-size screen and four plug-in motors

**Find screens & motors** recommends these exact products (manufacturer sources
checked November 14, 2026):

| Part | Footprint / connection | Role |
| --- | --- | --- |
| [Waveshare 2.8inch Capacitive Touch LCD, SKU 27579](https://www.waveshare.com/product/2.8inch-capacitive-touch-lcd.htm) | 50.54 × 73.06 mm; SPI display, separate I²C touch | Closest match to the battery’s inferred 55 × 73 mm footprint |
| [Waveshare 2.4inch LCD Module, SKU 18366](https://www.waveshare.com/product/2.4inch-lcd-module.htm) | 43.30 × 70.50 mm; SPI, included PH2.0 8-pin 20 cm cable | Slightly smaller alternative |
| [4 × Seeed Grove Haptic Motor, SKU 105020011](https://www.seeedstudio.com/Grove-Haptic-Motor-p-2546.html) | Attached motor + DRV2605L + installed Grove connector | Four complete plug-in haptic modules; no motor-lead soldering |
| [1 × Grove 8 Channel I²C Hub, TCA9548A, SKU 103020293](https://www.seeedstudio.com/Grove-8-Channel-I2C-Hub-TCA9548A-p-4398.html) | One upstream and eight downstream Grove sockets | Separates the four identical 0x5A motor addresses |

The display preset maps **eight conductors**: 3V3 → VCC, GND → GND, D10/GPIO9 →
MOSI (DIN on 18366), D8/GPIO7 → SCLK (CLK), D0/GPIO1 → CS, D2/GPIO3 → DC,
D6/GPIO43 → reset, D7/GPIO44 → backlight. Disable microSD and remove its card
before repurposing D2; keep UART unused. The 27579 MISO is unavailable and stays unwired. Touch contacts
are present for manual planning but not connected by the preset; V1 CST328 and
V2 CST3530 require different software. Both displays use 3.3 V supply and logic
in this plan. The 27579 manufacturer STEP envelope is **50.54 × 73.06 × 10 mm**,
including its rear connector and standoffs; reserve additional cable clearance.
The 18366 depth remains a provisional **8 mm allowance**. Older saved 27579
studies retain custom dimensions and receive a review notice below 10 mm;
**Dimensions → Reset dimensions** restores the corrected envelope.
The default placement needs a lid-clearance review; enclosure dimensions are
never silently expanded. The smaller Amazon/Micro Center OLED comparisons remain
under a disclosure, including the manufacturer CAD-based Adafruit 938 option.

For SKU 27579, use the **included GH1.25 13-pin harness**, whose white plug enters
the socket on the **back** of the display. Its other end separates into 13 female
2.54 mm jumper housings. The carrier's spare outer J10/J11 contacts are also
female, so the eight used leads each need a **2.54 mm male-to-male Dupont jumper**:
LCD female lead → male pin → jumper wire → male pin → carrier female socket.
The pins enter those sockets from above. No soldering is required for this
connector chain. The supplied 18-pin FPC is an alternative display interface,
not a cable that plugs directly into this carrier. Identify leads by pin number
and continuity rather than assuming colors.

Choose **See the cable & plugs** in the screen options or the display cable
inspector, or open `?guide=lcd`. The interactive guide shows the full harness,
an enlarged cutaway with insert/separate controls, and the exact carrier socket
for each of the eight proposed display wires. This guide describes the default
preset; custom edits remain visible in the live cable inspector. Firmware,
combined supply capacity and actual installed cable clearance still need review.
The unmodified manufacturer harness photo is attributed in
`public/reference/lcd-gh13-cable.source.json`; original CAD provenance is in
`blender/vendor/sources.json`.

The haptic preset uses **five standard four-wire Grove cables**: carrier spare
I²C socket → hub upstream; hub channels 0–3 → motors 1–4. Each cable maps contact
1 SCL/yellow, 2 SDA/white, 3 VCC/red, 4 GND/black. Use existing Grove cables if
length and continuity match. All four motor modules have address **0x5A**, so a
passive splitter cannot substitute for the **0x70 TCA9548A**. Firmware must select
one channel at a time and use the module’s documented **100 kHz** bus speed.
Disable haptic branches before restoring the thermal camera’s faster I²C clock.
The motors can play different effects; this is a connection plan, not firmware
implementation or a claim of synchronized playback.

**Power and fit remain unresolved.** Manufacturer maximum power is 750 mW per
haptic module: up to 3 W combined, about 0.91 A at 3.3 V before the controller,
display and camera. The carrier rail is not approved for this combined load.
The hub switches data, not power; an appropriately reviewed supply path is still
required. The hub starts outside the case, with a provisional 82 × 22 × 10 mm
envelope. Haptic boards use Seeed Eagle component origins; 42 × 24 × 10 mm is a
planning envelope around the nominal 40 × 20 mm PCB with tabs. Measure height,
connector protrusions and cable bends before approving enclosure fit.

Adding the new plug-in preset replaces the old loose-motor assembly instances
and wires, preserving inventory and notes; Undo restores the earlier study.
Existing saved projects retain the legacy Adafruit MOSFET/screw-terminal option.
The SPI display and Grove haptics can coexist without sharing individual GPIO
controls. Tests also flag shared or split mux branches and conflicts when the
legacy GPIO motor study is combined with the larger display. No firmware is
changed and no purchase is made.

### Plug-in haptics shopping and cable guide

Open **Haptic motors & cables**, the motor tab in **Find screens & motors**, or
`?guide=haptics`. The guide includes manufacturer photographs, five selectable
cable routes and a contact table for each route. The carrier is drawn with USB
up: J4 (upper-right Grove I²C) feeds the multiplexer input, and I2C0–I2C3 feed
motors 1–4. J1 remains the camera connection. The diagram is a reference preset;
the cable inspector remains the source for edited project wiring. Inspect any
haptic cable in the 3D layout to open the guide again.

**Add set & map 5 cables** reuses the existing Blender models and creates twenty
editable conductor records. It leaves the screen choice unchanged. Cable length
starts at the existing 200 mm planning allowance, editable per conductor in its
cable inspector; the shopping guide's 50 mm cable is an option, not proof of fit.
All candidate dimensions, power and enclosure checks remain visible.

The **Where to buy** tab records checks from November 14, 2026, 2:34 p.m. ET:

- Seeed: 105020011 at $4.90 each and 103020293 at $7.99, both marked in stock
  (quantity four not separately confirmed). Five-pack 5 cm cables 110990036 at
  $1.45, stock status not displayed. Total $29.04 before shipping, tax and duties.
- Amazon: NGW marketplace motor [B0GXYPQXPJ](https://www.amazon.com/dp/B0GXYPQXPJ)
  at $23.99 and hub [B0BWJCJ9HL](https://www.amazon.com/dp/B0BWJCJ9HL) at $39.99.
  Photos/descriptions match the integrated Grove design, but exact original
  Seeed SKU/authenticity is not established. Four plus hub total $135.95 before
  tax; the hub lists one cable, motors do not list cables.
- Micro Center Cambridge: no exact integrated Grove module found. Adafruit
  DRV2605L SKU 008607 is driver-only and was sold out at $7.99 with Cambridge
  selected; it does not satisfy the solder-free complete-module requirement.

Stock, delivery and prices are observations, not live inventory. Recheck the
product links before ordering. The Seeed part lists do not explicitly promise a
cable per module, so plan five total or reuse intact existing Grove cables.
The photo provenance files are `public/reference/grove-haptic.jpg.source.json`
and `public/reference/grove-haptic-hub.jpg.source.json`. `src/haptic-data.js`
contains the sourcing snapshot and route definitions; the guide-to-preset test
guards against showing cable endpoints that differ from the actual assembly.
