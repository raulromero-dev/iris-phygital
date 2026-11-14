# Reused manufacturer CAD

Source files are retained unchanged. `sources.json` records URLs, authors,
SHA-256 hashes, retrieval date, and conversion changes. These assets retain their
original authorship; they are not original Phygital CAD.

- **Seeed Studio XIAO ESP32-S3 v2 STEP**: official model linked from the
  [XIAO documentation](https://wiki.seeedstudio.com/xiao_esp32s3_getting_started/).
  Replaces the custom controller model, including the USB, shield, switches,
  castellations, contacts and small components present in the supplied CAD.
- **Melexis MLX90640 55° STEP**: official sensor assembly from
  [Melexis package models](https://www.melexis.com/en/documents/documentation/packages/package-3d-models).
  Reused inside the thermal module. It describes the sensor, **not** the
  WatangTech breakout board or its connector. Copyright Melexis; provided by
  Melexis for import into technical CAD drawings. No separate open-source license
  was included in the download; it is not relicensed as Phygital code.
- **Seeed XIAO Expansion Board v1.0 200824 Eagle file**: from the
  [carrier documentation](https://wiki.seeedstudio.com/Seeeduino-XIAO-Expansion-Board/).
  Component origins, pad coordinates and mounting bores are reused directly.
  The repository does not claim an exact manufacturer 3D model for this board:
  heights, package bodies and display artwork are custom approximations.

Seeed's [documentation licensing page](https://wiki.seeedstudio.com/License/)
identifies product documents and associated images as CC BY-SA 4.0. Preserve
Seeed attribution and that license on the Seeed-derived model assets. Other
third-party content retains its own terms. Conversion and presentation changes
are listed above and in the manifest; no vendor endorsement is implied.

The remaining parts use the supplied photos and provisional catalog envelopes.
No matching manufacturer assembly was identified for the seller-specific RF
board, battery pack, antenna, motor or cable assemblies. Candidate driver,
charger and strip models remain concepts until an exact product is selected.

## Rebuild

`npm run models` first uses the pinned `occt-import-js` development dependency to
convert STEP into a local ignored `blender/.cache/` mesh cache, then Blender
imports it and builds the GLBs and editable `.blend` library. The browser needs
neither OpenCascade nor Blender. Source tessellation is 0.015 mm with 0.15 radian
angular deflection. Meshes are combined by material for browser performance;
individual CAD bodies / modeled pieces remain editable in Blender.

The viewer fits these models into the editable planning envelopes. XIAO CAD
proportions are preserved for its initial envelope. User dimension changes and
other proxy envelopes can rescale geometry; use the original STEP for native
manufacturer dimensions, not an exported planning layout. CAD revision, actual
part dimensions, connector order and installed lead lengths still need checking.
