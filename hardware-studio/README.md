# Phygital Hardware Workbench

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
The `.openai/hosting.json` manifest identifies the private Sites deployment.

## Two views

The interface uses a minimal black-and-white palette. The initial workspace shows
only the current assembly; **Add from inventory** expands the available parts.
Select a part in the list or 3D view to open its inspector, and close it with ×.
The sliders button contains labels, cable visibility, interior visibility and
Explode. Cable records expand below the connection map. Display colors are
monochrome; stored cable color assignments, photographs and exported Blender
materials retain their original values.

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
and cable photograph, and `../docs/HARDWARE.md`. It contains 16 entries: the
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

### Larger screen and four independent motors

**Find screens & motors** contains current product links and evidence checked
November 14, 2026. A screen preview replaces only the previous external screen
candidate and its wires; Undo restores it. The recommended 1.3″ Adafruit PID938
STEMMA QT display uses a 100 mm Grove-to-QT PID4528 cable on the spare carrier
I²C socket. Its default 0x3D address differs from the integrated OLED's 0x3C and
MLX90640's 0x33. The PID326 option also uses 0x3D, so choose one external QT screen.
Amazon alternatives are fit studies pending header, address and revision checks.
Manufacturer STEP is reused for PID938 and PID5648; other screen models are
explicitly approximate. Prices are observations, not quotes or stock promises.

The four-motor study reuses four owned 3 V coin motors, with four **Adafruit
5648 preassembled MOSFET driver boards**. Motors clamp into the installed screw
terminals. Each driver uses a STEMMA 3-pin cable (3893 male or 3894 female header
ends, depending on the actual carrier). Proposed independent channels are:

| Motor | Carrier header | XIAO GPIO | Conflict to resolve |
|---|---|---|---|
| 1 | J10 contact 1 / D0 | GPIO1 | Cannot also use D0 for the RF detector |
| 2 | J10 contact 3 / D2 | GPIO3 | Disable microSD; remove its card |
| 3 | J10 contact 7 / D6 | GPIO43 | Grove UART TX must be unused |
| 4 | J11 contact 7 / D7 | GPIO44 | Grove UART RX must be unused |

White SIG goes to the selected GPIO. Red V+ and black GND go to a separate
regulated 3 V distribution rail; the controller shares ground. **The supply is
not complete:** regulator SKU, input, solderless distribution terminals and
combined startup/stall-current budget are still missing. The named supply box
is an unconnected placeholder outside the case, not a purchasable part or a
validated power path. Do not supply motors from a GPIO, assume the carrier rail
can power four, or feed the 3 V motors directly from the LiPo. Check retention
of the very fine motor leads in the screw terminals. Firmware integration and
power measurements are still required; this app changes no firmware.

The screen and four drivers are proposed within the existing interior. Bounding
boxes test fit, while connector access, cable bends, fasteners and thermal
isolation require physical review. Alternative Grove v1.2 vibration modules are
linked but are not silently substituted into the four-owned-motor study.
