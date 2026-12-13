# Haldzemo internal electronics assembly

The supplied [works-like mechanical STEP assembly](../02_CAD_Enclosure/STU1231_F26_P3_Sec4_Iris_WorksLike_Assembly.step)
is in the CAD folder. This folder retains the internal layout, electrical documentation
and its Blender/GLB source and renders.

## Schematic and power specification

| File | What it is |
| --- | --- |
| [Iris_Wiring_Schematic.pdf](Iris_Wiring_Schematic.pdf) | 2 pages: wiring diagram of every module (pins, rails, I²C bus and addresses, mux channels), then the pin map and four wiring notes. |
| [Iris_Power_Specification.pdf](Iris_Power_Specification.pdf) | 3 pages: power architecture, current by part and by mode, runtime on the 2500 mAh LiPo, the path to 24 h, risks and a measurement plan. |
| [power_budget.csv](power_budget.csv) | The power tables in machine-readable form. |
| [source/electronics_docs/](source/electronics_docs/) | HTML sources of both PDFs. |

**All currents are datasheet estimates; none were measured on Alpha.** Estimated runtime is about 9.7 h in the default Constant mode (206 mA) and 12.8 h in On demand mode. The 24 h target needs a change that is not built yet: screen dark plus light sleep between sweeps (~32 h) or a 5000 mAh pack (~26 h). Regenerate with `python3 -I submission/build_electronics_docs.py` from the repo root, then print the two HTML files to PDF (headless Chrome, Letter).

[Studio project JSON](source/haldzemo-project.json) · [Blender scene](source/haldzemo-render.blend) · [3D geometry](source/haldzemo-internals.glb)

The **Raised haptics · side hub · 70 mm** alternative, exported from the locally restored Phygital Studio project on December 12, 2026. It preserves the December 1 layout: the Haldzemo display beneath the XIAO/carrier, four raised haptic modules, a vertical hub on the left, the small Taoglas antenna and the front-facing thermal camera. There are 11 components and four conceptual support ledges; there is no outer casing.

The rendered envelope is **161 mm long × 79 mm wide × 69 mm high**, including the support ledges. Components alone occupy **161 × 78 × 69 mm**. The saved proposed interior is **161 × 79 × 70 mm**; that is a planning allowance, not the dimension of a finished enclosure.

## Pictures

| View | File |
| --- | --- |
| Overall assembled internals | [01_internal_overview.png](renders/01_internal_overview.png) |
| Top layout | [02_top_layout.png](renders/02_top_layout.png) |
| Front camera and USB access | [03_front_ports.png](renders/03_front_ports.png) |
| Left-side hub and battery | [04_left_hub_and_battery.png](renders/04_left_hub_and_battery.png) |
| Display underside | [05_screen_underside.png](renders/05_screen_underside.png) |
| Separated layers | [06_exploded_layers.png](renders/06_exploded_layers.png) |

## Videos

Both clips are silent H.264 MP4s, 1920 × 1080, 24 fps, eight seconds long.

- [360° assembly orbit](videos/01_assembly_orbit.mp4)
- [Separate and reassemble the layers](videos/02_exploded_layers.mp4)

The animated separation is a viewing aid, not a manufacturing or disassembly sequence. Cables are omitted from the geometry exports so the components remain visible; the saved project and CSV retain the electrical connections.

## Source and regeneration

| File | Purpose |
| --- | --- |
| [haldzemo-project.json](source/haldzemo-project.json) | Exact Studio project export, including all five alternatives and the active raised-haptics layout. |
| [haldzemo-internals.glb](source/haldzemo-internals.glb) | Exact geometry exported from the active layout, including the four support concepts. |
| [render_assembly.py](source/render_assembly.py) | Blender script that imports the source, sets physical scale, lights the assembly and generates the six views and two animations. |
| [haldzemo-render.blend](source/haldzemo-render.blend) | Editable assembled scene with imported part hierarchy, camera and studio lights. |
| [connections.csv](source/connections.csv) | The 37 conductor mappings from the saved Studio project. |
| [connection-ports.json](source/connection-ports.json) | The corresponding resolved connector and pin metadata. |
| [render-verification.json](source/render-verification.json) | Imported part count, scale and measured geometry envelope. |
| [provenance.json](source/provenance.json) | Export origin, source hashes and geometry limitations. |
| [CAD attribution](source/CAD-ATTRIBUTION.md) · [Studio license](source/STUDIO-LICENSE.txt) | Original model attribution and code license; manufacturer geometry retains its source terms. |

With Blender 5.2 and FFmpeg installed, run these commands from this folder:

```sh
blender --background --python source/render_assembly.py -- --mode stills
blender --background --python source/render_assembly.py -- --mode videos
```

On this Mac, the Blender executable is `/Applications/Blender.app/Contents/MacOS/Blender`. Still images use Cycles; the videos use consistent technical shading to avoid noise flicker on small PCB details. The exported GLB stores millimetre coordinates; the script converts these once to metres without resizing individual parts. Rendering creates the images and MP4s directly, with temporary frames removed after encoding.

## Wiring status

This is an assembly-planning snapshot, not a fabrication-ready PCB or a verified electrical schematic. The layout's display map matches the current code: VCC → 5V/VBUS, GND → GND, CS → D0, RST → D6, DC → D9, MOSI → D10, SCK → D8; touch SCL → D5, SDA → D4, RST → D7, interrupt unconnected.

**The hub channel assignment in the older Studio snapshot differs from the current firmware.** It has been preserved in the exported source rather than silently changed:

| Motor position / Studio part | Saved Studio channel | Current firmware channel |
| --- | ---: | ---: |
| Front / grove-haptic-1 | 0 | 0 |
| Left / grove-haptic-4 | 3 | 2 |
| Right / grove-haptic-2 | 1 | 4 |
| Rear / grove-haptic-3 | 2 | 7 |

Current firmware: [Phygital.ino](../04_Code_Calibration/firmware/Phygital/Phygital.ino), `HAPTIC_CH = {0, 2, 4, 7}` in front/left/right/back order; TCA9548A hub address 0x70 and individual DRV2605L driver address 0x5A. Firmware and app submission copies live separately under [04_Code_Calibration](../04_Code_Calibration/).

The layout includes a nominal 3.7 V, 2500 mAh LiPo; the model does not verify runtime, rail regulation, simultaneous motor current or charging behavior. Refer to [HARDWARE.md](https://github.com/raulromero-dev/phygital/blob/main/docs/HARDWARE.md) for the electrical/power context. The [wiring schematic](Iris_Wiring_Schematic.pdf) and [power specification](Iris_Power_Specification.pdf) above cover those points, with estimated currents.

## Geometry provenance and limits

The mesh combines manufacturer-derived geometry with dimensioned planning models from Phygital Studio. The carrier's side-entry Grove mouths and upward-facing outer female headers are the corrected December 1 model. The XIAO mesh remains manufacturer-derived. Hub and thermal breakout housings are approximations; the hub proxy still shows two socket rows although the physical module has one. Supports are conceptual. Cable plugs/bends, mounting screws, adhesive, battery swelling clearance and enclosure walls are not included in the reported envelope.

The original cloud project is [Haldzemo · final compact](https://phygitalstudio.app/projects/cloud-e2fd1c38-c037-4706-98c6-1fa552cf23c9?view=compact). Its sign-in service was unavailable during this export, so the saved December 1 project was restored locally; these are not claimed to include any unverified newer cloud edits.
