# Changelog

What changed between commits and why, newest first, so teammates (and their
Claude sessions) can catch up after a `git pull` without reading every diff.
Add an entry with every commit: date, author, branch, what changed, why, and
anything the next person needs to do.

## 2026-12-12 · Raul (with Codex) · main · Add approved submission media, assembly and updated brief

Why: Raul approved the media and CAD proposal based on the Canvas protocol and requested a merge.
- Added eleven supplied PNGs under `01_Media_HiRes`, separating works-like studio photos,
  looks-like studio photos, renders, context images and the compact concept; retained the
  product-family image at the media root. Preserved all image bytes, resolution and transparency.
- Added the supplied works-like STEP assembly under `02_CAD_Enclosure`, with the required
  `.step` extension. New asset filenames use `STU1231_F26_P3_Sec4_Iris_` and descriptive suffixes.
- Relocated the four existing interface clips to `05_Empirical_Data/InterfaceClips` with
  matching filenames. Removed the archive builder's extra media copy and updated all clip links.
- Added media and empirical-data indexes to the generated archive and cross-linked the STEP
  from electronics documentation. The annotated mechanical drawing remains pending.
- Replaced the editable DOCX with the unchanged `IRIS - Project Brief (1).docx` download.
- Exported a matching one-page PDF under the required submission filename; preserved the
  supplied text, hero image and dashboard, hardware-workbench and team Drive hyperlinks.
- Updated the brief README to identify the current source and remove the obsolete placeholder note.
- Validation: inspected the brief PDF render, page count and hyperlinks; checked asset hashes,
  image integrity, local documentation links and archive-script syntax. Main film, dashboard
  walkthrough and commercial Rhino source bytes are unchanged.
- Next person: use the updated brief and rebuild the archive from the committed files;
  add the annotated works-like fabrication/sealing drawing when available.

## 2026-12-12 · Raul (with Codex) · main · Publish the updated Iris overview

Why: Raul approved the revised project README and requested a copy in the submission structure.
- Replaced the root README with the approved overview: current experience, works-like and
  looks-like prototypes, project deliverables, repository guide and local build entry points.
- Removed the old detailed test narrative and cellular discussion; kept technical research
  documentation linked from the overview.
- Replaced the placeholder `submission/07_Archive/README.md` with the same overview,
  portable GitHub links and a six-folder archive map; linked it from the submission index.
- Validation: checked Markdown targets and anchors, verified the copied overview matches,
  and checked whitespace. No application or firmware changes.
- Next person: keep the submission overview in sync when updating the root README.

## 2026-12-12 · Aaron (with Claude) · main · 04 Visual Sheet added

Why: deliverable 04 was the last empty main-folder item.
- Added `submission/04_VisualSheet/STU1231_F26_P3_Sec4_Iris_04_VisualSheet.pdf` (the team's
  export, renamed from `..._IRIS_Visual_Sheet.pdf` to the protocol name; contents unchanged).
- Checked: 8 landscape pages (limit 4–8), 4.8 MB (limit 30 MB). Pages: two pendant hero
  renders, three in-context pages, Alpha studio shot with straps, app + board screen views,
  process collage.
- Gap against the protocol: no full-page views of iris-phygital.vercel.app (it asks for 2–3
  inside 04), and only one clean studio shot of the physical Alpha.
- Status row in `submission/README.md` updated.

## 2026-12-12 · Aaron (with Claude) · main · 07/04 logs: masked phone log only

Why: `04_Code_Calibration/logs/` copied `data/telemetry/20261207/` straight from git, so the
archive carried the Iris phone export with 65 unmasked neighbour Wi-Fi/Bluetooth addresses,
in the CSV and again as text in the evidence PDF.
- `submission/sync_code_copies.sh` now replaces every `iris-log-*.csv` in the logs copy with
  the masked copy from `05_Empirical_Data/phone_log/` (read from HEAD, so `--check` still
  matches) and leaves out `iris-evidence-*.pdf`. It stops if a phone log has no masked copy.
- Re-ran the sync: only the 12-07 CSV changed (now identical to the masked one) and the PDF
  is gone. The source data in `data/telemetry/` is unchanged.
- Tested: address scan of the logs copy finds only the allow-listed TK and Blink and Wyze
  prefixes with hashed tails; `node dashboard/build.mjs` in a scratch copy of logs/ builds
  with all 123 phone entries.
- Next person: a new phone export needs `python3 -I submission/build_empirical_data.py`
  (writes the masked copy) and a commit before `sync_code_copies.sh` will run.

## 2026-12-12 · Aaron (with Claude) · main · Power spec: path to 24 h

Why: the 24 h duty-cycled target in `docs/HARDWARE.md` predates the touch screen; the spec
said only "not met". It now shows what would meet it.
- New "Path to 24 h" table in `Iris_Power_Specification.pdf` (now 3 pages) and `power_budget.csv`
  (`path_to_24h` rows). Same usage in every row (On demand, a 30 s sweep every 5 min):
  today ≈ 13 h; screen dark between sweeps ≈ 21 h; plus light sleep ≈ 32 h; 5000 mAh pack with
  today's firmware ≈ 26 h; both ≈ 43 h. **Estimates; none of these changes is built.**
- Fixed: the old "~25 h with the screen dark" figure left out the 30 s sweeps; with them it is ≈ 21 h.
- Tested: PDF rendered and checked page by page.
- Next person: the screen-dark option needs the screen's LED (backlight) pin wired to a free pin
  (D2 is unused) and a firmware switch; measure before quoting any of these numbers.

## 2026-12-12 · Raul (with Codex) · main · Merge concurrent electronics documentation

Why: Aaron's `a993ecf` reached main while the requested README removal was being pushed.
- Preserved both changes and both changelog entries, resolving only the changelog conflict.
- Validation: checked the merged diff and confirmed the requested README block is absent.
- Next person: no merge follow-up required.

## 2026-12-12 · Raul (with Codex) · main · Remove the old README technology table

Why: Raul requested removal of the dated "What we use for what" section.
- Removed its heading, table and following `CLAUDE.md` reference from the root README.
- Validation: reviewed the diff and checked whitespace; no code or other README sections changed.
- Next person: no follow-up required.

## 2026-12-12 · Aaron (with Claude) · main · 07/03 wiring schematic and power specification

Why: the archive's Electronics & Power folder needs an annotated schematic and a power
specification; neither existed.
- `submission/07_Archive/03_Electronics_Power/Iris_Wiring_Schematic.pdf` (2 pages, landscape):
  module wiring diagram (LiPo, USB-C, XIAO + carrier, screen pins, shared I²C bus with
  0x33/0x38/0x3C/0x70, mux channels 0/2/4/7 to the four DRV2605L at 0x5A, antenna), pin map,
  I²C address table and notes. Pins and addresses come from `tft_ui.h`, `Phygital.ino` and
  the 2026-11-29 I²C scan; it follows the firmware where Raul's `connections.csv` says CH0–CH3.
- `Iris_Power_Specification.pdf` (2 pages) + `power_budget.csv`: current by part and by mode,
  runtime on the 2500 mAh AKZYTUE LiPo (from `PURCHASES.md`), targets, risks, measurement plan.
  **Every current is a datasheet estimate**: Constant ≈ 206 mA (≈ 9.7 h), On demand with a 30 s
  sweep every 5 min ≈ 156 mA (≈ 12.8 h), VERY CLOSE haptics ≈ 526 mA (all four motors steady,
  per `hapticTask`).
- `submission/build_electronics_docs.py` writes the HTML sources (`source/electronics_docs/`)
  and the CSV; the PDFs are printed from them with headless Chrome.
- Tested: both PDFs rendered and checked page by page (no clipping, 2 pages each).
- Next person: measure the currents with a USB power meter (plan in the PDF) and check that the
  screen, whose VCC is on 5V/VBUS, still lights on battery alone.

## 2026-12-12 · Raul (with Codex) · main · Export the existing BOM spreadsheet to CSV

Why: Raul requested a CSV based on the spreadsheet already included in the BOM folder.
- Added `submission/07_Archive/06_BOM/Iris_BOM.csv` with all 13 purchases from the
  updated expense workbook, preserving source dates, descriptions, uses and amounts.
- Included purchaser, vendor, order ID and source sheet/row references. Kept bundled
  orders grouped and omitted summary rows so summing the CSV cannot double-count costs.
- Validation: compared every CSV record against the original XLSX and reconciled
  Raul $424.76 plus Lily $48.26 to $473.02. The original workbook bytes are unchanged.
- Next person: this records project purchases, including test devices and charges;
  it is not a per-device manufacturing BOM. Re-export after editing the source workbook.

## 2026-12-12 · Raul (with Codex) · main · Merge the finished brief PDF with the new submission assets

Why: Aaron's `ba919f8` added the completed brief PDF while the seven new Downloads assets were
being organized. Merged both sets of additions and resolved the submission index to show the
finished one-page brief PDF and 55-slide presentation, preserving the editable brief DOCX too.
- Updated the brief README to distinguish the final PDF from the earlier DOCX's Links placeholder.
- Checked the one-page PDF renders and retains its two clickable links. Existing main film and
  data-walkthrough blobs remain unchanged. No supplied document or media contents were edited.
- Next person: use the PDF for the brief submission; the archive/CAD export gaps documented below
  remain separate from this merge.

## 2026-12-12 · Raul (with Codex) · main · Final deck, project brief, commercial CAD and extra videos

Why: Raul asked to organize the new Downloads assets within the existing submission structure,
keeping the current main film and data walkthrough alongside the new videos.
- Added the unchanged project brief DOCX to `01_ProjectBrief/` and the supplied 55-slide final
  presentation PDF to `02_Presentation/`, using the submission filename convention.
- Added the original Rhino 8 `iris_lookslike_commercial.3dm` to `07_Archive/02_CAD_Enclosure/`.
  This is the looks-like commercial CAD source, not a commercial video or works-like assembly.
- Added four silent interface clips (pairing, sweeping, SOS and disguise mode) under
  `06_WebWalkthrough/additional/`; both previously selected videos are unchanged.
- Updated the folder indexes and explicit media allowlist. The 07 ZIP now includes the four
  clips under `01_Media_HiRes/UI_Walkthroughs/` and retains the CAD folder's documentation.
- Validation: all seven copied assets match their original SHA-256 hashes. The DOCX ZIP/XML
  opens and contains its hero image; the PDF has 55 pages. All four H.264 videos fully decode.
  Code-copy check, shell syntax, diff checks and ZIP integrity pass; new CAD/media bytes match
  inside the approximately 182 MB archive, below the 500 MB limit.
- Next person: the brief is included as supplied, with a Links placeholder still in the text;
  finish that section and export the required PDF. The STEP enclosure and exploded-view PDF
  remain pending. No presentation content, brief wording or CAD geometry was changed.


## 2026-12-12 · Aaron (with Claude) · main · 01 Project Brief added

Why: the brief was finished in the team's Google Doc; this is its PDF export under the protocol's name.
- `submission/01_ProjectBrief/STU1231_F26_P3_Sec4_Iris_01_ProjectBrief.pdf` (1 page, 3.8 MB): title,
  team, 150-word abstract, hero image, pathway (Sensor as Endpoint), links to the dashboard and the
  hardware workbench. Status table in `submission/README.md` updated.
- Checked: both links are clickable and load (HTTP 200), fonts embedded (Arial), abstract 150 words.
- Open (optional): the protocol asks for the live URL at the top of the brief with a note on
  replay data, and for the power and durability evidence (its section 4); the GitHub repo is private,
  so it is not linked.

## 2026-12-12 · Raul (with Codex) · main · Haldzemo internal assembly exports

Why: Raul requested the current Studio internals, editable render source and supporting pictures
and videos in `submission/07_Archive/03_Electronics_Power/`, as files rather than a gallery page.
- Added the exact restored Studio project JSON and active-layout GLB, an editable Blender scene,
  a reproducible render script, six 1080p PNG views, two silent eight-second 1080p animations,
  wiring CSV/resolved port metadata, source hashes and original CAD attribution.
- Documented the 161 × 78 × 69 mm component envelope (79 mm wide including concept ledges),
  the saved December 1 layout, approximate hub/thermal geometry and omitted cable clearance.
- Preserved the Studio snapshot's hub channels 0–3 and documented their difference from the
  current firmware's front/left/right/back channels 0/2/4/7. Firmware is unchanged.
- Kept the electronics README in the 07 archive and linked the folder from the submission index.
- Validation: checked source hashes, 15 part instances and 37 conductor mappings; Blender asserts
  the imported millimetre scale/envelope. Reviewed all six views and decoded the image exports.
  Both animations decode completely at 1920 × 1080, 24 fps, 192 frames each with no audio.
  The archive build and integrity check pass; all 21 electronics files are included (97 MB ZIP).
- Next person: reconcile the older Studio hub map with the wired prototype before using it as a
  connection guide. The cloud sign-in service was unavailable; this export is the saved December 1
  local layout, not a claim that unverified later cloud changes are included. Circuit schematic and
  final power validation remain separate deliverables.

## 2026-12-12 · Raul (with Claude) · submission/bom-readme · 07 zip keeps the 06_BOM README

Why: `make_archive.sh` dropped the README of every 07 folder, so the BOM's expense list (written into
`06_BOM/README.md`, with links to the receipts in `reimbursement/`) never reached the zip.
- `make_archive.sh`: folder READMEs listed in `KEEP_README` (now `06_BOM`) go into the zip; the other
  folder READMEs are to-do notes and are still dropped. READMEs inside the code copies always stay.
- Tested: built the zip (60 MB); `06_BOM/README.md` and `reimbursement/` are in it.
- Next person: add a folder to `KEEP_README` once its README is written for the archive. In the zip,
  the BOM README's links to `../../../docs/` don't resolve (docs/ sits in `04_Code_Calibration/docs/`
  there), and its Gmail links only open for Raul.

## 2026-12-12 · Aaron (with Claude) · main · 07 archive: masked phone log; unmasked export left out of the zip

Why: `make_archive.sh` copied `data/telemetry/20261207/` (the Iris phone log export) into the archive
unmasked: 63 of its 65 addresses are other people's trackers and one Wyze camera, with times, and the
evidence PDF prints the same rows. The rest of 05_Empirical_Data is masked, and the archive is shared
with the program.
- `build_empirical_data.py` step 6 writes `05_Empirical_Data/phone_log/iris-log-20261207-1748.csv`,
  masked with the same salted pseudonyms (Bluetooth leads `rr:rr:rr:…`, Wi-Fi keeps the maker prefix;
  our test devices keep their addresses).
- `make_archive.sh` drops `data/telemetry/20261207/` (CSV and evidence PDF) from 05 after copying.
  The committed export in `data/telemetry/` and the dashboard's copy in `04_Code_Calibration/logs/`
  are unchanged (Raul's call: the public dashboard shows these addresses).
- `DATASET.md` updated.
- Tested: the masked CSV has 123 rows and no real address except the TK camera and the Blink; dry run
  of the data copy step shows only the 12-05/12-06 telemetry and the thermal runs. No zip built.

## 2026-12-12 · Aaron (with Claude) · main · Empirical Summary: plain section headings

Why: Aaron found the sentence-style headings odd. Headings are now plain labels: Results, Explainers,
Detection (Cameras, Glasses, Trackers), Locating, Calibration Summary, Reliability (Wi-Fi 6 cameras),
Limitations, Data Sources; the title is "Iris: Empirical Summary" and the headline claim moved to the
first sentence. No number changed. Tested: re-printed, still 4 pages, checked by eye.
## 2026-12-12 · Raul (with Claude) · submission/code-sections · 04 Code: firmware, apps and logs sections

Why: Raul asked for separate sections in `07_Archive/04_Code_Calibration/`, one each for the firmware,
the apps and the logs (the dashboard behind iris-phygital.vercel.app), as copies, with the rest of
the code left where it is.
- `04_Code_Calibration/firmware/`: `Phygital/` (the sketch and its headers, folder named for Arduino)
  and `sensor_node/` (PlatformIO). `apps/android/` (from `app/`) and `apps/ios/` (from `ios/`).
  `logs/`: `dashboard/`, `vercel.json` and the masked `data/telemetry` + `data/thermal_runs` it reads,
  so `node dashboard/build.mjs` runs inside `logs/`. 135 files, about 8 MB; tracked files only, so no
  SPIRE or weights (only the MIT `adgf.onnx`).
- `submission/sync_code_copies.sh` makes the copies from HEAD (`git archive`); `--check` fails when
  they differ from the committed code. `make_archive.sh` runs the check first, no longer adds the
  sketch, apps or dashboard a second time, and only drops the six placeholder READMEs (it used to
  delete every README under 07, including the ones inside the code).
- Tested: `logs/dashboard/build.mjs` gives the same data.json as `dashboard/build.mjs` (only the
  build time differs); `--check` passes after the commit; `make_archive.sh` built a 60 MB zip (no
  clips on this laptop) with the code once, in the new sections, and no model but `adgf.onnx`.
- Next person: never edit the copies. Change the code in its usual place, commit, run
  `submission/sync_code_copies.sh`, commit the copies (`git add -f`, the folders hold nested
  `.gitignore` rules).

## 2026-12-12 · Raul (with Codex) · main · Submission videos and reimbursement documents

Why: Raul selected the landscape film with the enhanced phone, no music and no cinematic filter,
and explicitly requested that it and `Data_walkthrough.mp4` be committed to this repository.
He also requested the reimbursement files sent to Janessa and a linked main list in the BOM section.
- Added `submission/03_Video/STU1231_F26_P3_Sec4_Iris_03_Video.mp4`, unchanged from the selected
  final export: 2:14.1, 1920 × 1080, 30 fps, H.264/AAC, 59,517,426 bytes.
- Added `submission/06_WebWalkthrough/STU1231_F26_P3_Sec4_Iris_06_WebWalkthrough.mp4`, unchanged
  from `Data_walkthrough.mp4`: 46.45 s, 3458 × 2160, 60 fps, H.264 with no audio, 77,034,918 bytes.
- Added two specific exceptions to `submission/.gitignore`, documented both files and marked
  deliverable 03 done. Other video exports remain ignored.
- Added the four exact attachments from the December 9 original and updated reimbursement
  emails under `submission/07_Archive/06_BOM/reimbursement/`, preserving filenames and contents.
  The BOM README indexes the files, purchase documentation and component inventory; the updated
  $473.02 total comprises Raul's $424.76 and Lily's $48.26, without counting the original packet twice.
- Validation: compared SHA-256 hashes with both sources, checked stream metadata and decoded
  both complete files with FFmpeg. No re-encoding or audio changes.
- Verified the sent attachment lists in Outlook, downloaded all four attachments and matched their
  SHA-256 hashes to the saved email copies. Checked the BOM totals and local document links.
- Next person: use the named MP4 for deliverable 03; it retains dialogue and Apple sounds,
  the 1:53–1:54 cut, the animated mission statement and the Iris closing. The supplied walkthrough
  is shorter than the specified 60–90 s and is not 1080p; its README records this outstanding check.

## 2026-12-12 · Aaron (with Claude) · submission/empirical-data · 07 archive: masked, labelled Empirical Data; summary counts per report

Why: Aaron takes `07_Archive/05_Empirical_Data` (Raul: README, 03, 04, 06, video, web walkthrough).
The protocol wants a cleaned, labelled dataset rather than a dump, and the 11-30 recordings hold other
people's device addresses, so they could not go in as they were.
- `submission/build_empirical_data.py` (run on Aaron's laptop, needs `data/recordings/`): writes the
  masked run sheet, 15 masked board logs, `reports.csv` (352 rows: one per run × 5 s report about the
  target), `wifi_features.csv` (99 FEAT windows), `bluetooth_tags_baseline.csv` (32 tags) and the
  masked glasses surveys. Our test devices keep their addresses; every other address becomes a
  lowercase salted-hash pseudonym (Wi-Fi keeps its maker prefix, Bluetooth gets `rr:rr:rr`); foreign
  Bluetooth payloads are reduced to their length. The salt stays in `data/recordings/.mask_salt`.
- `DATASET.md`: data dictionary with per-run detection, quirks (60 s listing memory, Wi-Fi 6 video,
  the 5 GHz iPhone miss) and the masking rule.
- Run sheet repair: the two TK idle rows had an unquoted comma in `state` that shifted every later
  field; the script joins them back.
- Empirical Summary: Fig. 1 now counts per report (the lines after each report header) instead of by
  timestamp, which had credited a report sharing its second with the next one. Cameras 100 → 99 of
  101, glasses 144 → 145 of 150 (still 97 %); PDF re-printed. The deck's `docs/charts/A_found.png` still
  uses the old count (differs by one report in two rows), left as is.
- Tested: no real address left except the five allow-listed test devices (regex scan of every output
  file); `make_archive.sh` builds a 64 MB zip with the dataset, telemetry, thermal runs and 8 clips.

## 2026-12-12 · Aaron (with Claude) · submission/package · Final submission folders; 05 Empirical Summary PDF; 07 zip builder

Why: the Canvas protocol (STU 1231 P3) wants files 01–06 plus one 07 zip with fixed subfolders, and the
team needs one place to work through it. The code does not move: Arduino needs the sketch in a folder
named `Phygital`, and Gradle, iOS and Vercel use repo-relative paths, so moving it would break every
build and every open branch.
- `submission/`: one folder per deliverable (01–06) and `07_Archive/` with the six required subfolders.
  Each README says what goes in it and where the material already is. `submission/README.md` is the
  status table; file names follow `STU1231_F26_P3_Sec4_Iris_<NN>_<Deliverable>`.
- `submission/05_EmpiricalSummary/`: the 4-page results PDF, its HTML source and `make_figs.py`
  (Figs. 1–4: detection per 5 s report, trackers, distance curve + thermal frame, crash tests + the
  57 min clean session). Every number is parsed from `data/` or copied from this CHANGELOG.
- `submission/make_archive.sh`: builds `submission/out/STU1231_F26_P3_Sec4_Iris_07_Archive.zip` from
  `07_Archive/`, a `git archive` snapshot of the code (sketch in `04_Code_Calibration/Phygital/`) and
  the masked data, after a secret scan. `submission/.gitignore` keeps MP4/MOV/ZIP and `out/` out of git.
- Tested: the PDF printed with headless Chrome to 4 Letter pages, each page checked as an image.
  `make_archive.sh` ran clean: 64 MB zip (limit 500 MB), no .env, no SPIRE or other weights except
  the MIT `adgf.onnx`, no credential strings found.
- Next person: if your `.git/info/exclude` is a whitelist, add `!/submission/`. Still to do: 01, 02,
  03, 04, 06, and the 07 contents (README, photos, CAD, schematic, BOM, masked 11-30 recordings).

## 2026-12-07 · Raul (with Claude) · dashboard/no-footer · Dashboard: no footer

Why: Raul asked to remove the text at the bottom of the page.
- Removed the footer (source file list, rebuild note, "lead, not a verdict" line) and its styles.
- Tested: script passes `node --check`; page renders with no console errors.

## 2026-12-07 · Raul (with Claude) · dashboard/header · Dashboard: flower header, dark green, grouped board devices; no Board section

Why: Raul wanted the flower at the top and the parts with no relevant data removed, keeping the rest of
the page as it was.
- Header: just the flower logo + "Iris", with the live pill on the same line (eyebrow and intro removed).
- Board section removed (tab and per-session charts). The Overview's board stats and the Log's
  "Device groups" card still use the board sessions.
- Log: new "Device groups" card (heard by the board): DEV lines from every session grouped into
  two groups, Bluetooth (AirTag, Find My, Tile…) and Wi-Fi vendors, with distinct masked devices and
  report counts.
  `build.mjs` writes them to `data.json` → `board.groups`.
- Thermal: the 2026-11-03 vendor_check run (no detector held a spot) is no longer shown; `build.mjs` keeps
  only runs where R, A or S had a hit.
- Background: flat dark green `#0F1613` (Raul's colour), no pink; header text and flower are white. Cards
  are a faint white tint (not black) so they still stand out, and the selected tab is a light pill.
- Fixes: the Thermal frames stat now counts every board session (it counted only the first); small chart
  axes use whole-number steps; "1 restart" not "1 restarts".
- A trimmed-text version pushed earlier broke the page script (a `//` comment ate the rest of a line),
  so the preview showed no data; this version is syntax-checked with `node --check`.
- Tested: screenshots at 1280 px, no console errors.

## 2026-12-07 · Raul (with Claude) · dashboard/icon · Dashboard icon: the Iris flower

Why: Raul gave the flower SVG for the site's thumbnail.
- `dashboard/public/favicon.svg`: the flower in white on a rounded square with the app icon's
  pink-to-bottle-green gradient (white alone would vanish on light tab bars).
- `apple-touch-icon.png` (180 px, home-screen icon) and `og.png` (1200 × 630 link-preview card: flower,
  "Iris", "Phygital · field data"), rendered with headless Chrome from the same SVG path.
- `index.html` head: links the icons, plus `og:`/`twitter:` tags so shared links show the card.
- Tested: checked the icon at 16, 32 and 128 px on light and dark backgrounds.

## 2026-12-07 · Raul (with Claude) · dashboard/live · Live field-data dashboard at iris-phygital.vercel.app

Why: Raul wanted one live page with everything the device has recorded, by date, in the app's look.
- `dashboard/build.mjs` (Node, standard library only) reads `data/telemetry/*/iris-log-*.csv` (Iris
  phone exports; rows merged across overlapping 7-day exports, keeping identical rows inside one export),
  `data/telemetry/*/*.ndjson` (board sessions: HEALTH, link events, devices heard per minute, restarts
  from uptime) and `data/thermal_runs/*/` (R/A/S hits, the frame in the middle of R's longest streak),
  and writes `dashboard/public/data.json` (not committed; built on Vercel).
- `dashboard/public/index.html`: Overview (stats, most-seen device, detections per day, what was
  flagged, our bench cameras' signal per sweep), Log (devices seen more than once, every entry with
  filters and search), Board (per-minute Wi-Fi/Bluetooth, free heap, phone-linked bands) and Thermal
  (frame heat map, hit strips). Look from `Theme.kt` (backdrop, frosted cards, Heather Berry, −3 %
  letter spacing, Roboto); chart colours validated with the dataviz CVD checker on the dark cards.
  Open pages re-fetch `data.json` every minute.
- Addresses in the phone log are shown unmasked, at Raul's request (the page is public).
- Vercel Web Analytics is on for the project (cookieless page views, see the Vercel dashboard →
  iris-phygital → Analytics); the page loads `/_vercel/insights/script.js`.
- `vercel.json`: no install, `node dashboard/build.mjs`, serves `dashboard/public`; skips the build when a
  push doesn't touch the data or the dashboard.
- Tested: built locally (123 entries, 1 board session, 2 thermal runs) and checked by screenshot at 1280 px
  and 390 px.
- Merged main (Aaron's 12-05 Alpha + Beta telemetry): the page now shows 7 board sessions. Sessions
  without HEALTH lines (Beta) say "N min logged" instead of claiming no restart, and charts with fewer
  than two readings or nothing above zero show a short note instead of an empty or stray line.
- Next person: to add data, put the export or telemetry file in `data/telemetry/<date>/` (`git add -f`
  if your `.git/info/exclude` doesn't whitelist `data/telemetry/`) and push to main.

## 2026-12-07 · Aaron (with Claude) · main · 12-05 telemetry session pushed; where all our test data lives

Why: Raul asked where our testing data is. Most of it is deliberately not in git, so this entry
says where each piece lives.
- Added `data/telemetry/20261205/` (Alpha + Beta, 21:50-22:16, six `.ndjson`, ~760 KB) from
  `tools/telemetry.py`. Before committing we checked it has no MAC addresses and no network names,
  [VENDOR] or PLACE lines. With it, the telemetry archive for the live dashboard covers
  12-05, 12-06 (Aaron) and 12-07 (Raul's Iris log export).
- **In git:** `data/telemetry/` (masked, shareable) and `data/thermal_runs/` (two 11-03 sessions,
  masked).
- **Only on Aaron's laptop, on purpose** (`.gitignore`, they hold other people's real device
  addresses): `data/recordings/` (11-30 bench recordings, 2.7 MB: Blink/Tracki idle/live/motion,
  iPhone Reels, glasses case/photo/video/worn/away; `runs.csv` = run sheet) and `data/surveys/`
  (survey.py / spot_walk.py recordings and the unmasked telemetry logs, 5.3 MB).
- Raul: if you need the recordings or surveys, ask Aaron. He can mask them before committing
  (like the thermal runs) or share the raw files privately, not through git.
- Tested: checked all six files with a MAC-address regex (0 hits) and searched them for
  VENDOR/PLACE/ssid (none). No code changed.

## 2026-12-06 · Aaron (with Claude) · docs/charts · Triple-press SOS GIF; updated IA in Figma

Why: the deck needs to show the emergency text in action, and the Figma information architecture
(UI Development2) still showed the old "Brick button" / "Panic button" ideas.
- `docs/charts/make_sos_gif.py` renders `sos_triple_press.gif` (1920×1080, 12.6 s loop, deck style)
  and `sos_triple_press_still.png`: three presses of D1 → "ASKING PHONE" on the board → Iris's 10 s
  "Texting <contact>" countdown (Text now / Cancel; sped up and labelled so) → Messages with the help
  message and location → sent. Wording follows the code (Phygital.ino button notes, SosOverlay and
  Sos in Discreet.kt); "Sam" is a placeholder contact.
- Figma: "Results 4 · Triple-press SOS" next to the results slides holds the still; a GIF uploaded
  through the Figma tools did not animate, so drag the GIF into that frame by hand (plays in Present).
- Figma: a copy of the Information Architecture section, "current build (2026-12-06)", above the
  original (left untouched): SOS branch on the phone, Button (D1) with its five actions, 911 pill,
  Hide and the three disguises, Settings and Help as built.
- Tested: frames checked by eye; nothing in the firmware or apps changed.

## 2026-12-06 · Aaron (with Claude) · docs/charts · First telemetry archive: Alpha crash test, 21:15-22:12

Why: the final deliverable asks for a telemetry archive. `data/telemetry/20261206/alpha-2115.ndjson`
(1.9 MB, `tools/telemetry.py`) is the whole session of the crash test below: phone link, Thermal,
three sweeps, no restart. Masked as the tool promises: checked before committing that it holds no
MAC address and no network names, [VENDOR] or PLACE lines. The unmasked log stays in data/surveys/.
The 12-05 session (`data/telemetry/20261205/`, ~25 min) stays local for now.

## 2026-12-06 · Aaron (with Claude) · docs/charts · Alpha passes the link + Thermal + sweep test (no firmware change)

Why: the BLE controller crash (`rwble.c 513`) only ever happened with the tracker scan running
while a phone was linked (CHANGELOG 12-04/12-05). The fix on main (no tracker scan while linked;
app sweeps hand the scan to the board, 6b82d0b) had not been tested on the device.
- Tested on Alpha (touch screen, MLX90640), the build from main, Aaron's iPhone with Iris, logged
  by `tools/telemetry.py` (`data/telemetry/20261206/`, masked): 21:23 iPhone linked, Thermal open
  ~5 min; three app sweeps (90 s) at ~21:30, 21:47:56 and 21:55:50, each dropped the phone and the
  phone came back by itself with SWEEP,DONE, Thermal resuming; then Thermal open again to 22:08.
- Result: **no restart** (HEALTH up=3231 s at 22:08:33, no BOOT, assert or watchdog lines). Every
  earlier build crashed with link + scan within 1-13 min.
- Seen, not fixed: USB serial went silent 21:27:26-21:36 while the board ran on (screen and app
  fine, uptime unbroken), so it is a USB logging stall, not a crash; one `PAIR retry failed
  (status 13), link still encrypted: kept` at 21:57:51 after the third sweep, harmless.
- Next person: repeat once with both boards before the demo; the app hides the sweep's drop
  (no "board disconnected" notice), which is intended.

## 2026-12-06 · Aaron (with Claude) · docs/charts · Results slides for the final presentation

Why: the final presentation needs evidence that the device finds things. Three 1920×1080 slides,
styled like the team's Figma deck ("12/2 Presentation", Section 1), now also placed in Figma below
the slides as "Results 1–3" for Raul to place.
- `docs/charts/make_charts.py` renders `A_found.png` (share of 5 s reports that flagged each
  streaming camera and the Meta glasses in every state, plus 0 camera alerts with both cameras
  unplugged), `B_trackers.png` (10 of 31 Bluetooth tags flagged in the studio baseline run) and
  `C_where.png` (distance curve and the thermal warm spot). Counts are parsed from
  `data/recordings/2026-11-30/*/board.log` (local only) and `data/thermal_runs/`; the distance curve
  is copied from `docs/HARDWARE.md`. Each slide's footer names its source.
- Left out on purpose: idle cameras (caught only on wake-up bursts, said in the footer), the TK
  camera's 0.95 weight (comes from registering our own camera), signal/mechanism charts (Blink
  traffic, receipts, lead weights, antenna A/B: still in this script's git history if wanted).
- `docs/charts/fonts/`: Mona Sans (SIL OFL, `OFL.txt`), the deck's font.
- Tested: rendered and checked each slide by eye; the Figma frames were checked by screenshot.
- Next person: re-running needs matplotlib, numpy and the local recordings; the next-room glasses
  run counts reports only up to 15:15:09, when runs.csv says the glasses stopped being heard.

## 2026-12-06 · Raul (with Claude) · experiments/cellular-sampling · Cellular receiver fixed on core 3.3.12; occasional-sampling experiment

Why: Raul wanted to test cellular on the board and to see whether one board could keep its Wi-Fi/Bluetooth
job and also listen to cellular now and then. All of it is in `experiments/`; nothing touches `Phygital.ino`.

- `experiments/cellular_test/cellular_test.ino`: crash-looped on arduino-esp32 3.3.12. The memory fence kept a
  128 kB block, so Wi-Fi got no RX buffers and `set_chanfreq` crashed. `fenceAperture()` now keeps only the
  64 kB aperture plus a 2 kB margin, leaving 143 kB free.
- `experiments/cellular_test/dash.py`: a `--raw` flag logs every serial line with wall-clock time, for long
  recordings.
- New `experiments/cellular_sampling/`:
  - `sparse.py` runs the receiver on an occasional schedule (one slice, 2 s every 30 s) through the same rule.
  - Its README covers the one-chip questions (radio, phone link, memory, GPL), what occasional sampling costs
    (about 15 min to flag with the current rule), the carrier tags (n41 = T-Mobile; PCS 1900 still unknown for
    Boston), and the 2026-12-06 runs.
- `.gitignore`: `experiments/cellular_sampling/runs/` stays local.

Tested:
- On Raul's board flashed as the receiver: 17 min continuous (16 rounds, no crash) and 12 min occasional.
- `activity.py` self-test and the 2026-11-20 replay are unchanged.
- The board was flashed back to Phygital (main `6e8355f`) afterwards and checked: Wi-Fi, Bluetooth and thermal
  frames all running, still paired.

Next: a controlled test, a phone streaming next to the antenna at known times on each carrier, to get detection
delay and real PCS carrier tags. Thresholds are unchanged and still UNCALIBRATED.
## 2026-12-06 · Aaron (with Claude) · board/sweep-handover · Phone UI to Draft 4 (decoys, hide gesture, Log per window, Help, Settings)

Why: Aaron's Draft 4 phone frames (exported 2026-12-05, `docs/design/draft4-2026-12-05/`, its
README has the frame map, the diff and the decisions). Behaviour changes were asked and answered by
Aaron on 2026-12-06; the rest follows Draft 3 as built. Both apps, one Swift file per Kotlin file.
- **Hide**: hold the Sweep tab 2 s (the page dims, a ring fills, "Keep holding…", f31) or
  double-tap it (within 0.35 s). Replaces the Hide item at the end of the tab bar. With no code
  yet it asks for one first. `TabBar` + `HideHold` in `MainActivity.kt` / `PhygitalApp.swift`.
- **Three disguises** (`Disguise` in `Discreet.kt/.swift`: Notes, Calculator, Weather; Clock in the
  frames is not built), picked in the new **Settings → Display** page (f28). New `Decoys.kt/.swift`:
  `DecoyView` switches between the Notes decoy (f32: notes kept on the phone, seeded with five
  ordinary notes; the code typed in its search + Search unlocks, the help word opens the text to the
  emergency contact), the Calculator decoy (a working calculator; the code typed as digits then =
  unlocks; no help word, as it has no text box) and the old Weather decoy. The calculator needs a
  digits-only code: picking it with a letters code (or one set before today, unknown) asks for a new
  one first (`codeDigits`). App icons: Android launcher aliases `LauncherNotes` / `LauncherCalculator`
  (with name), iOS alternate icons `NotesIcon` / `CalculatorIcon` (iOS keeps the name Iris and shows
  its own "icon changed" alert). Default for new installs: Notes; existing discreet users keep Weather.
- Notification wording while disguised comes from the disguise (`alert`, `quiet`): weather alerts
  for Weather, "Reminder · You have 1 new reminder" for Notes and Calculator (follow check, sweep,
  the board's SOS while away).
- **SOS in discreet mode**: the board's 911 countdown now looks like the disguise's own banner
  (`DisguisedSos`: Dismiss = cancel, Open = call/text now) instead of the plain Iris countdown. A buzz
  on the board is a follow-up (no firmware tonight).
- **Help** (f23): adds RAINN (1-800-656-4673) and the footnote "Calls show up in your phone's call
  history…". Text 911 and the safety-plan / protective-order links stay (Aaron).
- **Log per window** (f19-f22): 24 h a time-of-day strip, 7 days day dots, 30 days ticks plus a
  "Usually…" line from 5 days on, All "Seen with you since…", a weekly bar chart with an "N× more
  often" pill only when 4+ full weeks show at least a doubling, and stops as "Stop N". Avoids the
  word "Followed" (reads as a verdict). The follow record keeps **60 days** (was 14,
  `Follow.kt/.swift` KEEP_S). `FollowTrack` now carries its spans (`FollowBook.kt`), so the Log reads
  them instead of re-reading the record files. New `LogStatsTest` (10 tests).
- **Thermal**: one wide row (round icon, "Thermal / See warm electronics", DEVICE chip, arrow) under
  the found list on Sweep and Locate (`ToolTile` in `Draft3Ui`). It stays a normal page.
- **Settings** (f24-f30): the fourth tab is called Settings; Sweep row "N of 2 checks on"; Sweep
  settings lose "While you sweep" (Sound = Notifications' Haptics only; the device's Haptics toggle
  moved to Device); Notifications' preview follows the disguise; Data & Privacy puts the export
  choices on the page (remembered) with a DOWNLOAD MY DATA button; the Discreet mode card moved into
  Display (rows: weather cities and live weather for Weather only, emergency contact except for
  Calculator, change code, Hide now). "Help city" is now "Help word".
- Not built (as in Draft 3): accounts (Sign in, Your Account), the in-app pairing keypad, IR glint,
  full-screen thermal, Auto-lock, Hide photos from gallery, Weekly summary.
- Frames converted to JPG (37 MB → 4 MB; `full.jpg` cut to 3200 px wide).
- Tested: Android `./gradlew assembleDebug testDebugUnitTest` pass. iOS simulator build via
  `tools/bridge.py --replay … --sos-after 25`: hold and double-tap hide, Notes decoy (search 1234
  unlocks), Calculator decoy (12+3=15; 1234= unlocks), disguised SOS banner, Display page, Log 7 days
  and All, Settings tab. NOT tested: the Android screens on an emulator or phone (no emulator on this
  Mac), the icon swap on a real home screen, the Log's All view with a real 60-day follow record.
- Known: on iOS, picking a disguise and hiding at once can show the system's "icon changed" alert
  over the decoy (iOS shows it on its own schedule).
- Next: the board buzz for SOS in discreet mode; maybe Clock as a fourth disguise.

## 2026-12-05 · Aaron · merge/sweep-handover · board/sweep-handover merged into main (app SOS, scan vs phone link)

Why: Aaron asked to merge the apps' SOS handling, which lives on board/sweep-handover with the tracker-scan
rule and telemetry tools (entries below). Conflicts with the touch-screen restyle resolved keeping both:
- `bleTask`: the scan runs when `(sweeping() || (bleScanOn && !thermPause)) && !radiosPaused`; the radio
  pause never applies during a sweep.
- `tftTick` (tft_ui.h): the On demand radio pause also stays off while the app's SWEEP runs, because that
  sweep drops the phone link and the link alone no longer keeps the radios on.
- docs/PROTOCOL.md: the SOS row takes the app branch's wording (what the apps actually do).
- Tested: firmware compiles; tft simulator renders all 22 scenes. Not flashed; the app side was tested on
  its branch (iOS simulator + iPhone build, Android JVM tests).
- Open: three quick presses looked like they restart board 2 (the app session is recording serial to find
  out why).

## 2026-12-05 · Aaron · board/ui-frames-2026-12-05 · Touch screen restyled to the new board frames; 911, lock, charging decoy

Why: Aaron's new board frames (`docs/design/board-ui-2026-12-05/frames.webp`) for board 2's 2.8" screen.
- `tft_ui.h` redrawn screen by screen: Starting up, Pairing (the 6-digit BLE code full-screen with a
  countdown, was a toast), Locked (4-digit keypad), Charging, and the tabs Sweep / Thermal / Log / Settings.
  Sweep: Ready to sweep, Sweeping radar, High Risk / Quiet result with the top device, device detail
  (DISMISS / LOCATE), Locate ring (DISMISS / FOUND). Log lists Wi-Fi leads and trackers together.
- No protocol change for pages (Aaron's choice): Thermal = page 0, Sweep = page 1 (Locate = page 2, so
  haptics still follow it), Log = page 3, Settings is a touch-screen overlay. OLED and button unchanged.
- Settings toggles drive the real `hapticOn` and `soundOn`. Constant (default, not saved) keeps the radios
  on as before. On demand really pauses them, as a test (Aaron: "let's find out"): START runs the Wi-Fi
  sniffer, hopping and tracker scan for 30 s under a radar, then `setRadiosPaused()` stops them and the
  5 s reports freeze so the result stays on screen. Never paused while a phone is linked (the app would
  show a stale "Quiet"), locating, sweeping or in discreet mode. Serial says `RADIOS -> paused|on (why)`;
  `HEALTH` (now `healthLine()`, also printed while paused) ends with `radios=paused|on`. DISMISS / FOUND only
  navigate (FOUND clears the target); nothing is hidden. "Flagged" is the existing rule (weight >=
  VENDOR_ALERT_PCT, or tagSuspect()).
- 911 pill: Cancel / Call confirm, then a new board -> phone line `SOS,touch` (docs/PROTOCOL.md). The board
  can't call; the apps don't act on it yet (next: Android + iOS call/text the emergency contact).
- Three quick presses of D1 now send `SOS,button` (Aaron: "let's do 3 presses?"): no board sheet, the phone's
  10 s countdown is the cancel step; "Asking phone" / "No phone" toasts, silent in discreet mode. They no
  longer toggle discreet mode: it turns on from the touch header's battery (or DISCREET,1) and off with a
  3 s hold on the decoy (or DISCREET,0). A board without a touch screen leaves it only via DISCREET,0.
  CLAUDE.md "Device behaviour" updated to match (three presses, discreet on/off, the new tabs).
- Lock: `TFT_LOCK_CODE` in config.h ("" = off, the default): asked at boot and whenever discreet mode ends.
  Only the touch screen locks.
- Discreet mode's touch-screen face is the frames' Charging screen. `decoyPercent()` now falls off USB and
  climbs while `usbPowered()` (HWCDC::isPlugged, a USB host) is true, so "Charging" shows only when
  plugged into something that enumerates; a plain wall charger reads as battery. The header's battery %
  is that same made-up number: the board has no battery gauge.
- Tested: `tools/tft_sim/run.sh` renders 22 scenes (new keys in scenes.txt), compared side by side with the
  frames; firmware compiles for XIAO_ESP32S3 (PSRAM=opi, core 3.3.12). Not yet flashed or touched on a board.
- Next: flash board 2 (/dev/cu.usbmodem1101) and check the taps on the real panel; app side of `SOS`.
  Radio-pause test: on a board with the thermal camera (Alpha, after its crash test), 20 min Constant vs
  20 min On demand idle, phone unlinked; compare `mlx_lost` / `frames_failed` in HEALTH. Battery: no gauge
  yet, so measure current with a USB power meter, or identify the chip at 0x6B (if it is a BQ2589x its
  ADC gives battery voltage and charge state, and the % could become real).

## 2026-12-05 · Aaron (with Claude) · claude/sweet-swirles-43c21b · Apps act on the board's 911 pill (SOS line)

Why: the board's restyled touch screen has a 911 pill (branch board/ui-frames-2026-12-05). The
board has no cellular radio, so after its own Cancel / Call sheet it sends `SOS,touch` and the
linked phone must place the call. Aaron: for testing it should reach an ordinary contact, not 911.
- The board (board/ui-frames-2026-12-05) sends `SOS,touch` (911 pill) or `SOS,button` (three quick
  presses, which no longer toggle discreet mode); the apps treat both the same.
- `State.kt` / `State.swift`: parse `SOS,<source>` into `AppState.sos` (one ask at a time; a
  repeat during the countdown is ignored so it can't delay it) and `onSos`; `sosNumberOf()` picks
  the number: the setting's own number, else the trusted contact's, else none. Nothing built in.
- `Discreet.kt` / `Discreet.swift`: `Sos` (setting: call or text, optional own number), `SosOverlay`
  (full screen over everything, the weather decoy included: 10 s countdown, Call/Text now, Cancel;
  "No number set" with a way to set one) and `SosDialog` / `SosSheet`. Call opens the dialer
  (Android `ACTION_DIAL`, no CALL_PHONE permission) or `tel:` (iOS asks once more); Text opens
  Messages with the trusted-contact help message. The countdown only runs while Iris is on screen
  (neither OS lets a dialer open from the background); away, a notification brings the person back
  (worded as weather in discreet mode).
- Settings → More → "Board's 911 button" on both apps.
- New phone → board command `SOSACK,<ask|nonumber|cancel|call|text|failed>` (docs/PROTOCOL.md).
  The board ignores it for now (unknown commands are dropped); meant for a "phone is calling" toast.
- `tools/bridge.py`: lines typed into the bridge's terminal go to the app as board lines (`sos` =
  `SOS,touch`), `--replay --sos-after S` sends one automatically; SOSACK replies are printed.
- Tested: `./gradlew testDebugUnitTest` (new `SosTest`: parsing, one ask at a time, number choice)
  and `assembleDebug` pass. iOS simulator build via the bridge (`--replay`): call countdown →
  `SOSACK,ask` → `SOSACK,failed` (the simulator has no Phone app), text → Messages opened with the
  help message (`SOSACK,text`), Cancel → `SOSACK,cancel`, no number → `SOSACK,nonumber` and the
  setting sheet. NOT tested: the Android app on an emulator or phone (no emulator installed on this
  Mac), a real iPhone call, the background notification.
- Next: board side could show `SOSACK` (e.g. "Phone is calling"); `docs/PROTOCOL.md` will conflict
  with board/ui-frames-2026-12-05's own SOS row when both merge: keep this branch's wording.

## 2026-12-05 · Aaron · board/sweep-handover · Board's SOS reaches Iris while it's off screen

Why: Aaron tested board 2's 911 button with Iris in the background and nothing prompted the call:
iOS suspends an app a few seconds after it leaves the screen, so the `SOS` line never arrived.
- **iPhone (`ios/Info.plist`):** `UIBackgroundModes = bluetooth-central`, so iOS wakes Iris for each
  Bluetooth line and `Sos.arrived()` posts the "asked for help" notification (iOS never lets an app place
  a call from the background; the tap brings up the countdown). Also keeps the follow check hearing SEEN
  lines with the screen off. Cost: Iris wakes for every line while off screen, thermal frames included
  (the apps keep `THERM,1` on, which is also what keeps the board's tracker scan paused while linked).
- **Both apps (`Discreet.swift`/`Discreet.kt` SosSheet/SosDialog, `Settings.kt`):** saving "Board's 911
  button" asks for notification permission, the only way back to the countdown from the background.
- From the SOS app session's patch (made against ea6696f). Tested: Android 15 unit tests pass, iOS builds
  for device; not yet installed on the iPhone or tried with Iris off screen.

## 2026-12-05 · Aaron · board/sweep-handover · Tracker scan never runs with a phone linked; app sweeps hand the scan to the board; live telemetry

Why: Alpha's Bluetooth controller crash (`BLE assert rwble.c 513`, 2026-12-04 entries) needs the
tracker scan and a phone link at the same time. Today's tests on Alpha (normal build, iPhone linked,
Thermal streaming, screen on):

| Tracker scan + phone linked | Result |
|---|---|
| Wi-Fi parked on channel 6 (`CH,6`), repeat of 12-04's clean run | **crashed 63 s after the link** (20:47:57, param 00400100): channel 6 is not a fix, 12-04's 20 min was luck |
| Scan off (`SCAN,0`), Wi-Fi hopping | **20 min 25 s clean** (21:30-21:50), lowest free RAM 72 kB, heat view kept updating on the phone |

Every setup with the scan on has crashed (42 s to 13 min); scan off is clean twice (23 + 20 min). Aaron
(now leading engineering) chose: no scan while the app is linked, and a sweep the app starts hands the
scan to the board with the link dropped and the drop hidden.
- **Board (`Phygital.ino`, see the comment at `sweepUntil`):**
  - the scan pauses while a phone is linked with `THERM,1`. Both apps send `THERM,1` on every connection
    (the heat detector runs on the phone), so in practice the scan is off whenever the app is linked.
    Serial logs `SCAN paused: app Thermal open` / `SCAN resumed (Thermal closed)`.
  - new `SWEEP,<s>|OFF` (10-120 s, default 90): replies `SWEEP,START,<s>`; from the phone it drops the
    link 0.4 s later with no APP OFF toast, stops advertising so the phone can't reconnect into the scan,
    scans `<s>` s (overrides `SCAN,0` and the pause), then advertises again and sends `SWEEP,DONE` once the
    app is linked. From USB nothing drops and `SWEEP,DONE` follows at once. Toasts SWEEPING / SWEEP DONE.
  - `sweeping()` sits below the structs: the Arduino builder inserts its prototypes at the first function,
    and one above `struct Tag` broke every prototype taking a Tag.
- **Apps (`Sweep.kt`/`Sweep.swift`, `MainActivity.kt`/`PhygitalApp.swift`, `State.kt`/`State.swift`):**
  an on-demand sweep sends `SWEEP,90` and sets `handoff`; while it's set, a drop and the search for the
  board are not shown (the link stays "connected"), progress runs on a timer (no STATUS lines while
  dropped), and the board's return ends the hand-over. The sweep ends with the first DEV batch after
  the board is back (trackers stay listed 60 s on the board), or 6 s after `SWEEP,DONE` in a room with
  no leads; if the board isn't back 30 s after the sweep, the link gives up as before and the sweep ends
  with `lost`. Always on is unchanged (rolling, no hand-over).
- **What this changes:** with the app linked, trackers are only found during a sweep. The follow check
  (SEEN lines) and Always on get no tracker data while linked. The board alone scans as before.
- **Live telemetry (`tools/telemetry.py` + `tools/telemetry.html`, for the final deliverable's dashboard
  URL and archive):** one program holds each board's port (replaces the ad-hoc crash watchers), keeps the
  full log in `data/surveys/tele-*.log` (local), writes a masked archive to `data/telemetry/<date>/*.ndjson`
  and serves a read-only live page on 127.0.0.1:8790 (board state, phone link, uptime/memory/restarts/
  crashes, thermal image, leads, locator, events, archive downloads). Every MAC becomes `dev-xxxx` (HMAC,
  salt local in `data/surveys/.telemetry_salt`; own devices by label from `data/surveys/own_devices.csv`);
  only structured lines are kept, so network names, `[VENDOR]`/`[ADV]` text and PLACE never leave the
  laptop. A public URL comes from `cloudflared tunnel --url http://127.0.0.1:8790` (random
  trycloudflare.com address, only while it runs).
- Tested: board compiles (arduino-esp32 3.3.12); Android `assembleDebug` + 11 unit tests pass; iOS builds
  for the simulator; telemetry replayed today's channel-6 log (1 crash, 1 restart, 0 raw MACs in the
  archive) and ran live on Alpha + board 2 (thermal image shown). On-device sweep test: see below.
- Next: flash Alpha, check `SCAN paused` on link and a full sweep from the iPhone (drop hidden, results
  back); then decide whether the follow check needs periodic short sweeps while linked.

## 2026-12-05 · Codex for Raul · docs/confirmed-purchases-2026-12-05 · Confirmed purchases and uses

Why: Keep the reviewed hardware purchases and their roles with the Phygital device project.
- Added `docs/PURCHASES.md`: nine confirmed orders, sixteen item lines, one sentence per item explaining its use, product/receipt links, and the $424.76 total including the separate DHL payment.
- Linked the purchase document from the README; original receipt PDFs stay in the private local archive.
- Tested: checked quantities against the reviewed records, reconciled the $397.08 order subtotal plus $27.68 import payment, checked Markdown whitespace and repository-relative links, and confirmed no local filesystem links remain.
- Next: add the standalone XIAO board and Grove/I²C hub when their receipts are matched; no firmware or detection changes.

## 2026-12-04 · Aaron · board/coex-tests · Crash test builds; Wi-Fi hopping is part of the BLE controller crash

Why: Alpha's Bluetooth controller asserts (`BLE assert rwble.c 513`, interrupt watchdog, reboot)
when the tracker scan runs while a phone is linked. More tests on Alpha (arduino-esp32 3.3.12,
link fix from board/link-repair, iPhone linked with the screen on):

| Tracker scan + phone linked | Lasted |
|---|---|
| Wi-Fi hopping, full scan, Thermal open | 1-2.5 min |
| Wi-Fi hopping, scan bursts (1 s every 3 s), Thermal open | 5 min 19 s, then crash |
| Wi-Fi hopping, full scan, Thermal closed | about 12 min 45 s, then crash (param 00400020) |
| Wi-Fi on channel 6 (`CH,6`), full scan, Thermal open | 20 min, no crash, lowest free RAM 51.6 kB |
| Tracker scan off, hopping, Thermal open | 23 min, no crash (earlier test) |

So the heat stream only brings the crash sooner, and Wi-Fi channel hopping (a retune every 120 ms
on the radio Bluetooth shares) is part of the trigger. One clean run each so far.
- **Board (`Phygital.ino`), two experiments, off unless a compiler flag turns them on**
  (`--build-property "compiler.cpp.extra_flags=-D…"`); a normal build is unchanged:
  - `-DCOEX_PREFER_BT=1` (build A): `esp_coex_preference_set(ESP_COEX_PREFER_BT)` after
    Bluetooth starts, printed as `COEX prefer BT: …`. Detection unchanged.
  - `-DLINKED_DWELL_MS=500` (build B): `hopDwellMs()` stays 500 ms per Wi-Fi channel while a
    phone is linked (120 ms otherwise). Changes Wi-Fi coverage while linked: ask Raul before it ships.
- Not yet found: a known fix upstream. Similar `rwble.c` asserts are reported on esp-idf for years;
  Espressif lists Wi-Fi sniffer + BLE as supported but unstable on the ESP32-S3.
- Build B on Alpha (Thermal open): crashed twice, 42 s and 93 s after the phone linked
  (`rwble.c 513, param 00400100`). Slower hopping does not help; the channel-6 run's result is not
  about how often the radio retunes. Build B stays off.
- Build A on Alpha (Thermal open, `COEX prefer BT: ESP_OK`): crashed twice, about 1 min and
  1 min 51 s after the phone linked (`rwble.c 513, param 00400100`). Preferring Bluetooth does not
  help. Build A stays off.
- Tested: both builds compiled and ran on Alpha (above); Alpha is back on the normal build. The crash also left Alpha's USB serial
  silent until the cable was replugged (an RTS reset did not bring it back).
- Second channel-6 run (normal build, Thermal open), cut short when we had to leave: no crash in
  2 min 40 s linked (19:15:17-19:17:58). Normal hopping crashed in 1-2.5 min, so this proves little.
- Next: a full second channel-6 run on the normal build, to see if the first one was luck. Still clean:
  tracker scan off (23 min) and Wi-Fi on channel 6 (20 min, once).

## 2026-12-04 · Aaron · board/link-repair · Test plan rechecked against the code

Why: `docs/TESTING.md` still called the follow check a plan and quoted numbers that changed, and
said nothing about the board restarting with the app linked, which every app run will hit.
- **Known problem section:** the board crashes 1-5 min after a phone links while the tracker scan
  is on; write down each restart, run the board alone where the scenario allows, expect gaps in
  the follow record.
- **Scenario 6:** the follow check's real levels (warning at 30 min + 3 stops for a tag away from
  its owner, note at 60 min + 4 stops for a Tile, Normal preset) and the Log's "Often seen with
  you" card, instead of "reaches 0.80".
- **Scenario 7:** the follow check is built in both apps; the glasses are sent as a tracker with no
  owner state, so they can only get the note, never the warning.
- **Scenario 1:** Meta glasses weight 0.55 (`tagWeight`), not 0.50. "Paired Android phone" is now
  "paired phone (iPhone or Android)".
- Tested: read against `Phygital.ino` (`tagWeight`, the SEEN lines) and FOLLOW_TEST.md. Detection
  scope unchanged.

## 2026-12-04 · Aaron · board/link-repair · Board keeps an encrypted link after a failed pairing retry; scan-burst test

Why: testing a lower tracker-scan rate on Alpha (laptop sends `SCAN,1` for ~1 s every 3 s, about a
third of the usual scan time), the Thermal feed froze 30 s after the phone connected while the app
stayed up. Alpha had not crashed: the iPhone started a second security exchange on the already
encrypted link, it timed out (status 13, the 30 s pairing timeout) and `onAuthenticationComplete`
set `linkSecure` false, so the board stopped sending but kept the phone connected.
- **Board (`Phygital.ino` `LinkSecurity::onAuthenticationComplete`, `dropReq`):** the link's real
  state decides, not the attempt's result. A failed retry on a link that is still encrypted and
  authenticated is kept (`PAIR retry failed (status N), link still encrypted: kept`); a link that is
  not secure is dropped from `loop()` so the app reconnects instead of sitting on a silent link.
  Pairing rules are unchanged: nothing is sent before an encrypted, authenticated link.
- **Scan-burst results on Alpha (phone + Thermal open):**
  - Before the fix: Alpha ran 6 min with no reboot, but the link went silent at 30 s, so it is no test
    of the controller crash.
  - After the fix: the same timeout came at 21 s after the watch started (`kept`, the feed went on);
    0 crashes, 0 reboots in 18 min, lowest free RAM 42.5 kB. But the phone dropped at 16:23:10
    (2 min 40 s linked, phone side, no board message before it) and did not come back, so only
    2.7 min of that was with the phone linked. Full scan crashed at 1-2.5 min; this got past that
    once, which is a hint, not a result.
  - Rerun with the phone kept linked (screen on, Thermal in front): the same crash
    (`BLE assert rwble.c 513`, interrupt watchdog, reboot) at 18:03:25, after at least 5 min 19 s
    linked. Bursts delay the crash (full scan: 1-2.5 min) but do not stop it. Only the scan-off
    test has run clean with a phone linked (23 min).
- Tested: compiled and flashed on Alpha (arduino-esp32 3.3.12); serial watches above.
- Next: the tracker scan has to stop while a phone is linked (and the phone scans instead, or the
  board scans only between links), or the controller crash needs a fix in the core. Find why the
  iPhone repeats pairing on a bonded link. A burst scan while linked is a detection-scope change
  (fewer tracker sightings): ask Raul before putting it in the firmware.

## 2026-12-04 · Aaron · board/thermal-ble-chunks · iPhone follow record in the Log; board paces heat chunks

Why: the design's Log opens with a stalking summary ("Seen 5 of 7 days in 2 places"), and the
iPhone's follow check forgot everything when it stopped (Android has kept a 14-day record since
12-01). And Alpha kept restarting with `BLE assert rwble.c 513` (interrupt watchdog on core 0)
within ~2.5 min of a phone connecting with Thermal open.
- **iPhone follow record (`FollowBook.swift` new, `Follow.swift`):** port of Android's
  `FollowBook.kt` and record. Sightings fold into spans, and the Normal check saves stops, visits
  and spans in Application Support/follow/ (JSON lines, 14 days). Stops keep their numbers
  across days, and a check that was running starts again when the app opens (`resumeIfNeeded`,
  Controller init). `history` holds the whole record. Rule and numbers are unchanged; Demo stays in
  memory. Not ported: the cellular log, and running with the screen off.
- **iPhone Log (`LogScreens.swift`):** an "Often seen with you" card for the chosen window. It
  names the tracker seen on the most days and at the most places: "Seen 5 of 7 days at 3 places",
  "of 30 days", "of the last 14 days" for All, "at 2 places today" for 24 h. It shows only when that
  is more than one day or one place, and is worded as a lead. "Seen with you" now merges the
  record's trackers with the sweep finds (by address): day dots from either, time with you from the
  record. A tag away from its owner on several days or at several places shows and ranks as high.
- **Board (`Phygital.ino` `thermTxTask`):** heat chunks go out from their own task, 12 ms apart
  (7 chunks ~ 85 ms of the 250 ms between frames), and not at all for 2 s after `THERM,1` while the
  new link settles. Was: 7 notifies 3 ms apart from the loop. The backtrace showed the core stuck in
  the Bluetooth controller's interrupt (`r_rwble_isr_hack`), none of our code; the burst on a radio
  shared with Wi-Fi hopping and the tracker scan is the suspect. Detection is unchanged.

**Tested:** iPhone: builds; the Log checked in the simulator with a seeded record (7 days and All).
Installed on AaronPhone. Board: flashed on Alpha; one phone connection at 11:43 and no crash, but
pairing then failed (status 13) and Alpha left USB. Second watch (11:56-12:08, phone linked,
Thermal open): **the pacing did not fix it.** Same `BLE assert rwble.c 513` 2 min after the phone
connected (11:59:18); after the restart the new link stayed up for the remaining 9 min. Lowest free
RAM 50 kB, so not memory. The pacing stays (harmless, and the 2 s wait is still sensible); the cause
is elsewhere: next, bench tests with the tracker scan off (`SCAN,0`) or Wi-Fi parked (`CH,6`) over USB. **Scan-off test (12:19-12:46):** Alpha restarted, `SCAN,0` over USB, phone linked from 12:21:57 with
Thermal open: no crash in 22+ minutes (with the scan on, every run crashed within 1-2.5 min). So the
tracker scan running during a phone connection is the trigger. Not fixed in code yet: lowering the
scan while a phone is linked changes detection, so it waits for Raul (CLAUDE.md rules). **Still to do:** Android's Log card says "of 7 days" in every window (iPhone follows the window).

## 2026-12-04 · Aaron · board/thermal-ble-chunks · Board: big buffers in PSRAM

Why: Alpha's HEALTH line showed internal RAM sawing between ~46 kB and ~20 kB free, lowest
17 kB, with or without a phone linked. Bluetooth and Wi-Fi allocate from internal RAM, so a thin
margin is a likely cause of the restarts; Alpha also restarted once around 10:59, cause not caught.
- **`Phygital.ino` `psArray()`:** the largest of our own buffers are now allocated in PSRAM on
  first use (zeroed, like a static; internal RAM if there is no PSRAM). They are the R rule's
  state (`heatRuleP`, 22 kB, allocated at the top of `setup()`), the FRAME text line (5.4 kB),
  and the Wi-Fi device, station, Bluetooth advert and tracker snapshots. About 34 kB in all. The
  core can't place statics in PSRAM (`CONFIG_SPIRAM_ALLOW_BSS_SEG_EXTERNAL_MEMORY` is off) and
  PSRAM is only ready once `setup()` runs, hence pointers instead of arrays. `heatRule` is a
  macro for `(*heatRuleP)`, so the code using it is unchanged.
- Detection is unchanged; PSRAM is fast enough at 4 frames per second.

**Tested:** flashed on Alpha and HEALTH watched for 10 minutes with the iPhone linked and
Thermal open. Free internal RAM now runs 54-86 kB (was ~20-46 kB); lowest since boot 50 kB (was
17 kB). **Still open:** Alpha restarted twice in that window with `int-watchdog` on core 0, right
after the phone connected. That is a stuck interrupt, not memory; its backtrace has not been
decoded yet.

## 2026-12-04 · Aaron · board/thermal-ble-chunks · Thermal over Bluetooth, iPhone thermal card, old letter spacing on iPhone, flower feedback

Why: on Aaron's iPhone 16 Pro with Alpha, Thermal never showed a heat picture over Bluetooth;
the iPhone's immersive thermal view (2026-12-01) was "a mess"; and Aaron preferred the iPhone's
letter spacing from before Draft 3.
- **Board (`bleSendThermal`):** heat chunks are at most 120 pixels (243 bytes), was 200 (403 bytes).
  Alpha's log showed pairing done before HELLO/THERM,1 and an MTU of 517, so the request arrived;
  the suspected cause is the 403-byte notifies (two link-layer packets each) being dropped.
  243 bytes plus headers fit one 251-byte packet, so a frame is 7 notifies instead of 4.
- **Both apps (`Link.swift`, `Link.kt`):** a frame used to be drawn only when all 768 pixels
  arrived, so one lost chunk lost the frame. After one complete frame on the link, a frame is now
  drawn when its last chunk arrives with at least 3/4 of the pixels; missing rows keep the previous
  frame's values.
- **iPhone thermal view (`Tools.swift` `HeatScreen`):** back to a normal page with the tab bar,
  ported from Android `89d8ab1`. It has the header with the device pill, and the whole 4:3 frame in
  a card with the spot circled. Below the frame: Warm spot / Nothing warm, +x °C, the range, and
  Save spot. R/A/S show in debug only. `PhygitalApp.swift` no longer hides the tab bar on Thermal.
- **iPhone letter spacing (`Theme.swift`):** `TIGHT` is 0, so regular text uses the system font's
  own spacing. Caps (eyebrows, badges, caps buttons) are spaced out again: the eyebrow 1.4 pt as
  before, the others `CAPS` = 8 % of the size. **Android keeps Raul's −3 %**; say so if Android
  should follow.
- **Flower feedback, both apps (`Draft3Ui`, `SweepScreens`):** tapping the flower to pair reconnects
  to the remembered device in the background, and the flower kept saying "Pair a device", so the
  tap seemed to do nothing. While the link is searching, the flower now says "Connecting… · keep it
  close" (the iPhone label shrinks to stay inside the disc). Every tap on the flower also gives a
  short vibration. **iPhone only:** the Android side of this was reverted (Aaron: keep this pass iOS).
- **iPhone, long names (break-ui pass):** checked with worst-case data at the firmware limits
  (32-character device names, a 24-character board name, an empty name, 40 devices, 1,284 heard).
  Device names get two lines on Sweep, Log and the device card, and an empty name shows "Unnamed
  device". Risk badges never wrap. Log's "Seen with you" name gets its own line above the day dots,
  where two AirTags both read "AirTag…". On a Log entry the radio moved to the second line. Locate's
  signal card shows the full target name. Settings' chip and "Synced …" stack when they don't fit.
- **iPhone, press and motion (apple-design / emil-design-eng pass, `Ui.swift` `Press`):** every
  button and tappable row shrinks a little and dims as soon as it is pressed, not on release (pills
  97 %, full-width rows 98.5 %). The pair screen and the toasts had transitions that never played, so
  they popped in. Now the pair screen slides up and back down without bounce (spring 0.4 s), and toasts
  come in over 0.25 s and leave over 0.2 s. With Reduce Motion on, the flower's scanning wedge and
  the pairing ring stand still and slides become fades.
- **iPhone thermal picture (`Tools.swift` `thermalImage`, `State.swift` `shown`):** it was blurry
  with muddy browns. The 32×24 colours were drawn and iOS smoothed the picture about 12×, blending
  green into rose. Now the temperatures are blended 8× first and then coloured, as the board's
  `renderHeatImage` does. The card also draws the mean of the last two frames: the sensor's chess
  mode leaves a ±0.4 °C checkerboard that flips each frame, plus ±0.5 °C noise, and in a flat room
  that filled the 6 °C ramp (measured on Alpha's FRAME lines). Display only; the heat detector is
  unchanged. Android draws the same way; not changed (this pass is iPhone only).
- **`tools/fake_board.py` (new):** a fake board on TCP 8766 (like `bridge.py --replay`) with fixed
  data sets `demo`, `worst`, `one` and `empty`, for checking screens against worst-case data:
  `python3 tools/fake_board.py worst`, then launch the app with `-transport bridge -autoconnect YES`.

**Tested:**
- **Alpha:** flashed with this branch on main `c8c756e`; the thermal camera runs (~4 frames/s,
  `frames_failed=0`).
- **iPhone build:** builds; Thermal card and letter spacing checked in the simulator with
  `bridge.py --replay`; the long-name fixes checked with `fake_board.py worst`. Installed on
  AaronPhone. Press feedback and transitions were not checked by eye.
- **Not yet confirmed:** that the iPhone shows heat pictures from Alpha over Bluetooth. The first
  phone build (chunk fix only) was installed but not checked before the layout change.
- **Android:** builds (`assembleDebug`); not run on a phone or emulator.

**Next person:** before this flash, Alpha's app partition was saved to
`backups/alpha-app0-2026-12-04-health.bin` (local to Aaron's Mac). It is the same build as Raul's
main `57849ee`.

## 2026-12-02 · Raul · android/ios-parity · Board: device table full in busy places (TK camera not found)

Why: in real-world testing the TK camera "was always found in the past but not right now".
- **The cause:** the board heard the TK fine (FEAT: 1–10 frames per 5 s, −26 dBm, channel 1), but
  every report said `devices: 96 … vendor matches: 0`.
  - The Wi-Fi device table (`MAX_DEV = 96`) was full in that building: more than 96 fixed-address
    transmitters within the 60 s window. Last night in the studio it was ~70.
  - `noteDevice()` dropped every new device when the table was full, so the TK and the Blink were
    never added and never matched against the maker list.
- **The fix:**
  - `MAX_DEV` 96 → 160: ~3 kB more RAM for the table and its report copy.
  - When the table is still full, `noteDevice()` replaces the entry heard longest ago that matched
    no maker (or wasn't looked up yet). It never replaces a matched device.

**Tested:** flashed to the board in the same room. It reported `devices: 135–148`, and
`[VENDOR] 00:00:00:13:4A:AE 0.95 known device … SUSPECT` came back within the first report. Heap
lowest was 35 kB, with no thermal failures in the first minute.

## 2026-12-01 · Raul · android/ios-parity · Board: crash and thermal read failures from the haptic hub probe

Why: Raul saw the board misbehaving ("battery, or have we consumed all the memory?") and heat detection
not working.
- **The diagnosis:** a crash. A diagnostic build logged a Guru Meditation (StoreProhibited) with
  `BOOT reason=panic`. Decoded, it was in `i2c_isr_receive_handler` ← `i2c_master_probe` ←
  `Wire.endTransmission()` ← `hapticProbe()`.
  - On a board **without** the haptic hub, `hapticTask` probed the mux every 5 s with an empty
    write.
  - On arduino-esp32 3.3 an empty write goes through `i2c_master_probe()`. Overlapping the thermal
    camera's reads, it corrupted them (`Frame read failed (-1)`, then "MLX90640 lost") and
    sometimes crashed the board.
  - After a crash, the touch controller and the camera were missing at boot.
  - It was introduced with the haptics (2026-11-29). It wasn't seen then because the bench board
    had the hub, so it was found once at boot and never probed again.
- **Not the battery or memory:** internal heap stayed at 33–43 KB free (lowest 33 KB) with no
  downward trend, and PSRAM was 7.9 MB free. The reset reason was "panic", not "brownout".
- **The fix:**
  - The hub probe writes one byte to the mux (control = no channel), so it uses a normal write.
  - The camera probe writes its status-register address, and the touch probe a register address.
  - No empty writes remain.
  - `HAPTIC_RETRY_MS` goes from 5 s to 30 s.
- **Diagnostics kept:**
  - A `BOOT reason=… heap=… psram=…` line at start.
  - A `HEALTH` line in every 5 s report: heap now/min/biggest block, PSRAM, uptime, thermal
    failures, last error code, camera losses and restarts, and charger registers 0B/0C/14 at 0x6B
    (read only; FF = no answer).
  - The error code on "Frame read failed".

**Tested:** compiled and flashed to Lily's board. It was **not** soak-tested after the fix: Raul
needed the board for real-world testing.
**Next person:** watch the serial log for `BOOT reason=panic` and `Frame read failed`. The charger
at 0x6B did not answer during the test (FF), so its status is still unknown.

## 2026-12-01 · Raul · android/ios-parity · Android: thermal view back to the card layout

Why: Raul, after trying the immersive thermal view: "bring the screen ... more to how we had it before
(not immersive)".
- **New layout:** `HeatScreen` (Tools.kt) is a normal page with the tab bar.
  - The header is "Companion · thermal / Thermal", with the device pill.
  - The whole 32×24 frame sits in a card, smoothed, in the board's green ramp, with the detector's
    spot circled.
  - Under it come "Warm spot / Nothing warm", "+x °C" and the range, and Save spot.
  - R/A/S still show only in debug.
- **Removed:** the full-screen chrome (top bar, crosshair, bottom panel).
- **Not done:** iOS still has the immersive view from the previous commit.

**Tested:** emulator with debug off, shown with the whole frame and the tab bar. Installed on the
Pixel 11 Pro.

## 2026-12-01 · Raul · android/ios-parity · IR glint removed; thermal view and board heat colours; tab-bar overlap

Why: Raul, after trying the Draft 3 build on his Pixel. He asked to remove IR glint and saw what looked
like a heat-detection regression: the view "too zoomed in", the dark areas black instead of the dark
green he expected, and the detectors seemingly not running. He also found Export weekly report under
the tab bar, and asked to drop the call-history note on Help.
- **The detectors had not regressed.** Replay test (`bridge.py --replay` of the 2026-11-03 camera
  close-up), with the DET lines the app sends back counted:

  | Build | Frames | "Lead" | "Strong" |
  |---|---|---|---|
  | Before Draft 3 (ONNX Runtime 1.19.2) | 3770 | 15 % | 7 |
  | Now (1.22.0) | 290 | 15 % | 1 |

  The rule (R) and ADGFNet-Lite (A) fire on the same kinds of frames. On the Pixel, ONNX Runtime
  loads without errors. What hid them was the new thermal view: it cropped the 4:3 frame to fill a
  tall screen, so spots and their circle could be off screen.
- **Thermal view, both apps:**
  - Still immersive (Raul: fine "as long as we are still doing the computation on the whole frame"
    — the detectors always get the whole frame).
  - It now glides sideways to keep the detector's spot and its circle on screen.
  - Colours are the board's ramp, dark green → moss → wine → rose → white, with a 6 °C minimum span
    as on the board. It started at near-black before.
  - R/A/S stay debug-only: everyone else sees the circle.
- **Board heat page** (`tft_ui.h`): the coldest stop was 0x050D09, which read as black. It now
  starts at 0x12301F, the same five colours as the apps. Checked in the simulator; the firmware
  compiles. **Not flashed yet:** the board wasn't connected, and it runs the turn-test build.
- **IR glint removed from both apps:**
  - Android: the screen, `GlintDetector`, the tool tile, the Sweep-settings switch, CameraX, and
    the CAMERA permission. Take photo still works through the camera app, now without asking for
    camera permission.
  - iOS: the screen, `GlintDetector`, `GlintCamera.swift`, the tile and the switch. The camera
    permission text now covers photos and LiDAR only.
  - The manual check's lens-glint step now says to use the phone's flashlight by hand.
  - Old "glint" log entries still display.
- **Tab bar overlap (Android):** pages and the toast now add the phone's navigation-bar inset under
  the floating tab bar. On the Pixel, the last button sat under the bar.
- **Help (both apps):** the "Calls and texts show up in your phone's history…" line is gone.

**Tested:**
- **Android:** unit tests pass. On the emulator: thermal immersive with spot-follow, no indicators
  with debug off, and Export weekly report above the tab bar. Installed on the Pixel 11 Pro: ONNX
  Runtime loads, `pageSizeCompat=0`, no CAMERA permission.
- **iOS:** compiles in the render harness and type-checks against the iOS frameworks (only the
  known iOS 26 `glassEffect`). Not rendered or run after these changes.
- **Firmware:** compiles and renders in `tools/tft_sim`.

## 2026-12-01 · Raul · android/ios-parity · iPhone: Draft 3 screens (same as Android)

Why: the second half of the Draft 3 request. The iPhone app gets the same screens and behaviour as
Android commit 423b46d, so both apps match again. Frames and decisions:
`docs/design/draft3-2026-12-02/IMPLEMENTATION.md`. Debug and Hide are unchanged.
- **New files:** `Sweep.swift` (Prefs, SweepRun: the 90 s sweep and Always on), `Draft3Ui.swift`,
  `SweepScreens.swift` (Sweep, full-screen PairScreen), `Tools.swift` (Thermal view, IR glint and
  GlintDetector, the same algorithm as Android), `LogScreens.swift` (Log, entry detail E1),
  `Settings.swift` (Settings and its pages, export sheet), `Export.swift` (CSV, ZIP).
- **iOS-only, in small files:**
  - `GlintCamera.swift`: AVCaptureSession, torch on the back camera or the front camera, photo
    capture.
  - `ExportPDF.swift`: UIGraphicsPDFRenderer.
  - `PhotoTaker.swift`: the camera picker.
  - `SheetHost.swift`: system sheets sized to their content.
- **Changed:**
  - `Log.swift`: entries gain notes, photos, include and status; old logs still load.
  - `State.swift`: feeds the sweep.
  - `PhygitalApp.swift`: routing; tool screens without the tab bar; tab badge; the board gets the
    haptics and sound settings on connect; Text 911; links; share.
  - `MapScreen.swift`: Locate in the Draft 3 layout. The LiDAR "Scan the room" chip is kept on Pro
    iPhones.
  - `Screens.swift`: the replaced screens removed; Help rewritten.
  - `Theme.swift`, `Ui.swift`: −3 % letter spacing on all text, caps included.
  - `Icons.swift`: 11 new icons.
  - `Info.plist`: the camera permission text covers IR glint and photos.
  - `README.md`: "What differs from Android" brought up to date.
- **Not ported (Android-only):** the follow record and its "Often seen with you" card, the cellular
  receiver, USB.
- **iOS differences:** a notification can't vibrate without sound, so "Haptics only" means no sound.
  The tab bar uses Liquid Glass on iOS 26 and the frosted capsule before that.

**Tested:**
- **Compile:** there is no Xcode on this Mac. The app was compiled for macOS in the render harness
  with zero errors.
- **Renders:** 26 screens drawn at iPhone size against `bridge.py --replay`. They match the frames
  and the Android screens.
- **Type-check:** the whole `ios/Phygital` type-checks against the iOS frameworks (Mac Catalyst
  target). The only error is iOS 26's `glassEffect`, which this SDK doesn't have.

**Not tested:**
- Nothing has run on a real iPhone or in Xcode.
- Camera and torch, glint orientation, photo capture.
- PDF/ZIP export, Take photo, notifications.
- Pairing through the new screen, LiDAR inside the new layout.

**Next person (Aaron):** build in Xcode and try IR glint on a phone.

## 2026-12-01 · Raul · android/ios-parity · Android: 16 KB page-size compatible

Why: on Raul's Pixel 11 Pro the debug build warned "This app isn't 16 KB compatible". Phones with
16 KB memory pages ran it in a compatibility mode, and Google Play requires 16 KB support for new
apps.
- `onnxruntime-android` 1.19.2 → **1.22.0**: the first release whose two native libraries are both
  16 KB aligned (1.20 and 1.21 still shipped `libonnxruntime4j_jni.so` at 4 KB). Checked by
  reading the ELF LOAD alignment in each AAR.
- CameraX 1.3.4 → **1.4.1**: `libimage_processing_util_jni.so` is aligned from 1.4.0.
- `libandroidx.graphics.path.so` was already aligned. The phone's warning listed it as "unknown
  error" alongside the others.

**Tested:**
- **APK:** every `.so` in the APK has 16 KB LOAD alignment, and `zipalign -c -P 16` passes.
- **Pixel:** reports `pageSizeCompat=0`, so it no longer runs in compatibility mode.
- **Heat model:** ADGFNet-Lite still runs on ORT 1.22 (the emulator's Thermal debug flag A
  evaluates).
- **Unit tests:** 11 JVM tests pass.

## 2026-12-01 · Raul · android/ios-parity · Android: Draft 3 screens (and parity with the iPhone)

Why: Raul asked to bring Android to parity with the iPhone (iPhone as the source of truth), then to
apply the Draft 3 Figma exports (`docs/design/draft3-2026-12-02/`, legend in its README) to both
apps, leaving Debug and Hide as they are. Draft 3 redesigns most screens, so for those, building
Draft 3 on both apps is the parity. Every frame, and every decision a frame needed, is mapped in
`docs/design/draft3-2026-12-02/IMPLEMENTATION.md`. **This entry is Android; the iPhone follows in the
next commit.** Stacked on `follow/record-cellular` (both change the same screens).

- **Sweep** (`SweepScreens.kt`, `Sweep.kt`): the flower is the Start button.
  - **Sweep session:** a sweep listens for 90 s (`SWEEP_S`, UNCALIBRATED). The flower shows the
    share done, then High/Medium/Low risk and the count, with "Found in this room" (or "Your last
    sweep" while idle).
  - **Rows:** swipe a row left to dismiss it (logged as dismissed), tap a row to Locate it.
  - **Rest of the screen:** the tab shows the count, there are IR glint and Thermal tool cards, and
    the follow-check card is kept.
  - **Always on:** set in Sweep settings, this is the old continuous behaviour.
  - **Log sessions:** the Log's sweeps are now these sessions, not connections.
- **Pairing** (`PairScreen`): a full-screen "Pair device" replaces the picker dialog. The code is
  still typed in the phone's own Bluetooth dialog, so the link is unchanged.
- **Locate** (`Locate.kt`): one screen, as on the iPhone. It holds the room map (the old room-map
  screen is now `RoomMap()`), a 10-step signal bar with distance words, and the four-step Sweep
  guide ending in "Have you found it?".
  - **Found it:** opens "Mark it as a threat?" (Mark as threat / Dismiss signal).
  - **Can't find it:** opens "Try a manual check": 11 steps, a flag button for "If you find
    something", and Take photo.
  - **Signal lost:** after 30 s the manual check is offered.
  - **Removed:** the big ring, Next/Auto and the lead chips.
- **IR glint** (`Tools.kt`, new, CameraX 1.3.4 Apache-2.0, CAMERA permission asked on first use):
  the camera and torch (or the front camera for IR LEDs). Small bright spots that stay put are
  marked "Possible lens" (thresholds UNCALIBRATED). Save glint stores the photo with the target's
  Log entry.
- **Thermal** (`Tools.kt`): the companion's frame full screen in the dark style. Save spot logs a
  snapshot. The Thermal switch in Sweep settings turns the heat detector off.
- **Log** (`LogScreens.kt`):
  - **Often seen with you:** comes from the follow record.
  - **Seen with you:** a dot per day, with the time nearby.
  - **Entries:** shown as rows with signal bars.
  - **Entry detail:** option E1, with photos (+ Take photo), the device's match, signal over the
    last 3 sweeps, details, notes, include-in-report, Mark as found / Not a threat, and Share.
  - **Storage:** entries gain notes, photos (files/photos/), include and status. The fields are
    optional, so old logs load.
- **Help:** "Get Help", Call 911 + Text 911 (opens the SMS app, the user sends), the three lines from
  the frame, and links to thehotline.org safety planning and mass.gov's abuse-prevention order page.
- **Profile → Settings** (`Settings.kt`):
  - **Settings list:** the device row, then Sweep, Notifications and Data & Privacy, plus
    "More" (room, My devices, trusted contact = the emergency contact, Debug).
  - **Discreet mode card:** unchanged.
  - **Device page:** About, the board's own screen, Find device, and an Unpair sheet (forget +
    how to clear both sides).
  - **Sweep settings:** Thermal, IR glint, Haptics (`HAPTIC,0|1`), Sound (`SOUND`), and On demand /
    Always on.
  - **Notifications:** lock-screen preview, allow, haptics only (a silent channel), sweep finished,
    and device seen again.
  - **Data & Privacy:** counts, Export sheet (PDF evidence report via `PdfDocument`, CSV, range,
    photos, notes), Download my data (ZIP), Erase all data. Files are shared through a FileProvider.
- **Shared** (`Draft3Ui.kt`): `Header` with back chevron, device pill (battery left out: the board
  doesn't report one), signal bars, the petal flower, tool cards, toast, caps buttons, sheets, and 11
  new icons.
- **Letter spacing −3 %** on all text, caps eyebrows, tags and buttons included (Raul; `TIGHT` in
  Theme.kt).
- **Parity fixes:** the Debug header no longer runs under the status bar.
- **Not built (see IMPLEMENTATION.md):**
  - sign-in and account pages, and the in-app pairing keypad;
  - Display (disguise picker) and Hide frames;
  - battery %, Auto-lock and Weekly summary;
  - the log's calendar button.

**Tested:**
- **Unit tests:** 11 JVM tests pass.
- **Emulator** (bridge replay):
  - **Sweep:** ready → Start → 43 % → High risk, 4 devices, and "Your last sweep" afterwards.
  - **Locate:** map, signal bar, guide to step 4, Found it → sheet → Mark as threat → pink toast on
    Sweep.
  - **Other screens:** Thermal live, Log, entry (E1), Help, Settings, and Sweep settings.
- **Pixel 11 Pro:** installed. The no-device Sweep matches 01b, and IR glint ran on the real camera.
- **Not tested on hardware:** swipe-to-dismiss by finger, Take photo, the PDF/ZIP exports, and
  pairing through the new screen with a powered board.
- **16 KB warning:** Android shows a debug-only "not 16 KB aligned" warning for `libonnxruntime` and
  CameraX's `libimage_processing_util_jni`. The app runs; newer versions of both fix it.

## 2026-12-01 · Raul · follow/record-cellular · follow check keeps a record; cellular receiver listens alongside

Why: Raul asked for the follow check to build a real record, not only run a demo. He also asked for
the ESP-SDR receiver (experiments/cellular_test) to listen in parallel. It should name the bands and
carriers and flag only real uploading, not noise.

- **Follow record (Android):** the Normal check (**Start**) now builds a saved record.
  - **Storage:** it keeps stops, visits and each tracker's spans in `files/follow/` as JSON lines,
    for 14 days. That makes it the FUSION.md §5b sighting log.
  - **Restarts:** it resumes by itself after the app is closed. Stops keep their numbers across
    days.
  - **Screen off:** a foreground service (`FollowService.kt`, location plus connected-device types)
    keeps it running with the screen off.
  - **History:** a new Record and history screen lists trackers over all days (minutes, stops, days
    seen), your stops and cellular uploads. It also has CSV export and Clear.
  - **Rule unchanged:** the rule and every number are Aaron's 2026-11-22 decisions. "Days seen" is
    shown only. Demo stays in memory as before.
  - **Spans:** `FollowBook.kt` folds the 5 s sightings into spans. A JVM test checks that the spans
    give exactly the old hit list's time and stops over 200 random walks.
- **Cellular receiver on the phone:** `Cellular.kt` reads the second XIAO on USB-C as text lines
  (`f`/`w`/`L`), the same way `dash.py` does. The board needs no new firmware, and the GPL sketch
  stays a separate program.
  - **Record:** each slice reading is stamped with the current stop and saved in the record.
  - **Own phone:** slices measured while the phone itself sent mobile data are skipped
    (TrafficStats).
  - **Cable sharing:** the main board stays on Bluetooth. `UsbLink` skips the receiver's device, and
    hands the cable over if it opens the receiver by mistake.
- **"Heavy upload" rule:** `CellDetect.kt` in the app and `activity.py` for `dash.py` hold the same
  rule.
  - **Highlight:** 25 points of busy share over the slice's own baseline, where the quietest third
    of its band doesn't rise, held for two full scans in a row.
  - **Labels:** band, FCC PCS block and carriers. n41 is T-Mobile. PCS says "AT&T, T-Mobile or
    Verizon, depends on the area" until a guided test teaches it (`carriers.json`).
  - **Device type in words:** a phone on a call or uploading, or a camera streaming. If heard at two
    or more stops: something with you keeps sending.
  - **Dashboard:** `dash.py` gains a Heavy uploads card, band and block labels, "Save as carrier"
    after a guided test, and `runs/activity_<date>.jsonl` with wall-clock times.
- **Thresholds, UNCALIBRATED, need the team's OK:**
  - The 25/15 points and two scans come from the guided test.
  - The locality rule, the 6 dB floor rise, the baseline window and the own-phone limit (16 kB per
    dwell) are new proposals.
  - The highlight is shown and logged only. It is not fused into any score or weight.

**Tested:**
- **App unit tests:** 11 JVM tests pass. They cover spans against the old rule, the window,
  warning vs note, reload and merge, sustained vs one-off, band-wide leakage, the own phone, stops
  across an upload, the band table, and a replay of the real 2026-11-20 desk test, which highlights
  2616/2632 and nothing below.
- **`activity.py`:** the self-test passes. Its replay highlights 2616/2632/2648 on 4 of 5 seeds and
  2616/2632 on the fifth.
- **Emulator** (bridge replay plus a debug-only simulated receiver, `--ez cellsim true`):
  - The record started and survived a force-stop, resuming on its own.
  - The foreground service ran with both types.
  - A GPS stop formed, was saved, and was reused after a restart.
  - The simulated upload was highlighted at 2616 MHz (T-Mobile) and shown in History.
  - A visit open at shutdown was being lost. It is now filed once on load.
- **`dash.py`:** tested against a fake receiver on a pty. It highlighted the fake upload, labelled
  the slices, wrote the activity log, and its page script ran in Node.

**Not tested:** the real receiver on the phone's USB-C, a real walk with the record, and screen-off
behaviour on the Pixel (it wasn't authorized for adb). iOS has neither the record nor the receiver.

**Next person:**
- Run FOLLOW_TEST.md with Start, then export the CSV.
- Run one guided test per carrier phone you have and Save as each carrier.
- Confirm or change the cellular thresholds.

## 2026-11-30 · Aaron · docs/block-a-results · Block A camera results (Wi-Fi 6 hotspot)

Why: first labelled camera recordings (RECORDINGS.md Block A), so the next
sessions and any rule change start from measured numbers. **Docs only; no
rule, threshold or weight changed.**
- **`docs/RECORDINGS.md` "Block A results":** TK and Blink, idle / live
  (Blink also motion clips), 1–2 runs each, on Raul's Wi-Fi 6 hotspot, with
  a both-off baseline. Findings: idle cameras are heard once and dropped
  after 60 s; the TK's live video is invisible (all empty frames, 0.2–0.3
  kB/s, no STREAMING) but its receipts are 50–61/s vs 0 idle; the Blink's
  clips and live view are caught (STREAMING in 2/3 of reports, 74–78 kB/s);
  the camera's Wi-Fi generation decides, not the network's; the TK was
  helped by being the locator's AUTO target (channel favoured). Phone
  look-alike attempt: the iPhone joined 5 GHz and was never heard.
- Three proposals written down, not built (Aaron's call): keep
  maker-matched cameras listed longer than 60 s, a receipt rule for Wi-Fi 6
  cameras once look-alikes are measured on 2.4 GHz, extra listening on
  channels where maker-matched devices were heard.
- Status line updated. Raw logs and `runs.csv` stay local
  (`data/recordings/2026-11-30/`).
**Next person:** the Wi-Fi 4 / 2.4 GHz router session (look-alikes and the
other half of Block A), repeats, Block 0 with the glasses out.

## 2026-11-30 · Aaron · board/touch-hide · touch screen: a Hide (lock) button in the header

Why: the app has Hide one tap away (tab bar), but the board's touch screen
could only be disguised with three quick presses of the physical button,
which a user under stress may not remember. Aaron asked for Hide on the
touch screen too.
- **`tft_ui.h`:** a lock button (`icoLock`, a 28 px round pill) in every
  page's header, left of the dot/phone/speaker pill (`HIDE_X`). A tap calls
  `setDiscreet(true, "touch")`: the same as three presses or `DISCREET,1`
  (power bank decoy, silent, "Power Bank" Bluetooth name, saved in flash).
- **Turning it off is unchanged:** three quick presses, or unlocking the app.
  The decoy shows no way back on purpose; a tap on it only lights the battery.
- `tools/tft_sim/sim.cpp`: a `setDiscreet()` stand-in so the simulator builds.
- CLAUDE.md "Device behaviour" mentions the button.
**Tested:** simulator renders all pages with the lock fitting beside the
titles (on Sweep the eyebrow ends right at the lock's corner); firmware
compiles (39 % of flash). **Not flashed or tapped on a real screen yet**
(Alpha not connected). Note: `tools/tft_sim/run.sh` is zsh and its PNG step
needs Pillow, which `.venv` doesn't have; the PNGs were converted with the
system Python.

## 2026-11-30 · Aaron · ios/smooth-locator-ring · Android: follow check (port of the iOS one); walk test for the team

Why: the follow check (FUSION.md §5b, built 2026-11-22) existed on iOS only
and had never run with a real tracker; Raul and Lily will walk-test it
tomorrow, possibly on Android. **No rule, threshold or weight changed:** same
presets and numbers as `Follow.swift`.
- **New `Follow.kt`:** line-by-line port of `Follow.swift`: Normal / Demo
  presets, stops by GPS (accuracy ≤ 50 m, `LocationManager` GPS + network)
  else by the board's PLACE set (Jaccard ≥ 0.3), time with you (gaps ≤ 60 s
  bridged), stops, warning for `away` tags / note for `tag`, Mine skipped,
  vibration + notification worded as a lead (a weather alert in discreet mode).
- **`State.kt`:** parses `SEEN` and `PLACE`; `FollowCheck.onBatch()` on every
  STATUS (as iOS).
- **`Screens.kt`:** Follow check card on Sweep (Start / Demo; while running:
  trackers, stops, moving/stopped, Details / Stop) and the Following screen
  (time, stops, FOLLOWING? / NOTE; tap → Find it or It's mine).
- **`MainActivity.kt`:** location and (Android 13+) notification permission
  asked when a check starts; it starts either way (no location → Wi-Fi
  places; no notifications → vibration and screen). Manifest:
  `POST_NOTIFICATIONS`.
- **`tools/bridge.py --replay`:** PLACE now cycles through three made-up
  places, 45 s each, so a phone on the bench can reach 3 stops.
- **New `docs/FOLLOW_TEST.md`:** the walk test for the team (Demo and Normal,
  what to bring, checks before starting, what to write down, troubleshooting).
  Linked from TESTING.md scenario 6 and CLAUDE.md.
**Tested:** built and installed on Aaron's OnePlus (CPH2583), fake board over
USB (`adb reverse`), location refused on purpose so stops came from the fake
places, Demo preset: 1 stop at 60 s, 2 at 90 s, **3 stops at 120 s**, AirTag
and Tile both at 1 min with you; then the phone locked itself (~150 s) before
the 2 min threshold, so **the warning itself is not yet seen on Android**.
Not run with a real tracker on either app.
**Next person:** the walk test; set the screen timeout long first. Still not
built on either app: background running, keeping the check across restarts.

## 2026-11-30 · Aaron · ios/smooth-locator-ring · survey mode lists recognised tags; first glasses recordings

Why: the first Block F recording (Meta Ray-Ban glasses, borrowed) showed the
survey couldn't see the glasses at all: `TagScan` sent an advert to the
survey only if `classifyTag()` did *not* recognise it, so anything already
counted as a tag (trackers, glasses) never reached `[ADV]` and the on/off diff
couldn't learn its full advertisement.
- **`Phygital.ino` `TagScan::onResult`:** in survey mode every advert goes to
  `noteAdv()`, recognised tags included. **Bench tool only:** what counts as
  a tag or a suspect, and every weight, is unchanged.
- **`docs/RECORDINGS.md`:** Block F results. The Meta company-ID rule flagged
  the glasses in every state (in the case, worn, ~5 m, through a wall);
  **photos and video leave no trace over the air** (same advert rate, RSSI and
  Wi-Fi as idle), so the board can say "glasses near you" but not "recording";
  ~14 adverts/s in the case vs ~1.2 when out; a head costs about as much as
  several metres; the address rotates; the board keeps listing a silent tag
  with its last RSSI for minutes. Full advert: company 0x01AB + service UUID
  0xFD5F (a possible tighter rule, not changed).
**Tested:** compiled and flashed to Aaron's board (core 3.3.12, 39 % of
flash); a 2 min survey with the glasses worn then showed their advert
(`co=01AB:80 svc=FD5F`, 54 % of windows, −70 dBm) where the earlier survey
showed nothing. Raw logs stay local (`data/recordings/2026-11-30/`).
**Next person:** Alpha still runs the firmware without this fix (only matters
for surveys). Media import untested (not our glasses).

## 2026-11-30 · Aaron · ios/smooth-locator-ring · docs: labelled bench recordings plan

Why: camera finding works for known makers and Wi-Fi 4 streams, but every
weight and threshold is still a guess, receipts (the Wi-Fi 6 camera signal)
were never checked on a live stream, Confirm never ran on a camera, and heat
was tested once at 20–30 cm. Aaron asked to plan the recordings that fit them
(FUSION.md §7). **Docs only; no rule, threshold or weight changed.**
- **New `docs/RECORDINGS.md`:** blocks 0 (empty room), A (camera states, on a
  Wi-Fi 6 and a Wi-Fi 4 network), B (distance), C (look-alikes), D (heat
  only), E (Confirm), F (Meta Ray-Ban glasses, which we have now: which states
  the company-ID rule sees, Wi-Fi while importing, range), about 6 h; what each fits (`UPLOAD_BYTES`, `NEAR_RSSI`,
  a receipt rule, P0/n, heat weights, Confirm's weight); setup checklist; the
  run command (`thermal_host.py --board-log --frames --log`, which already
  records every board line with its time, so no new logger is needed); the
  run sheet `data/recordings/runs.csv`; what the scoring script will measure.
- **Only one spy camera** (Aaron, 2026-11-30): TESTING.md listed two; fixed
  there (devices list, scenarios 3 and 9) and in the plan. Both cameras we
  have are on the maker list, so an unlisted camera is untested; buying a
  cheap unbranded one is an open decision.
- `.gitignore`: `data/recordings/` (neighbours' addresses stay local).
- `docs/TESTING.md`: the "logger still has to be written" note now points to
  the existing recorder and RECORDINGS.md. CLAUDE.md lists the new doc.
**Next person:** borrow a smart plug and a Wi-Fi 4 (or b/g/n-mode) router;
record Block 0 and Block A first; then the scoring script.

## 2026-11-30 · Aaron · ios/smooth-locator-ring · Android: the iPhone's look v2, named Iris

Why: Aaron saw the Android app still in the v1 navy look (kept on purpose since
2026-11-22 "until the team settles") next to the iPhone's v2, and asked for the
restyle. **Look only: no screen, flow, rule or threshold changed.**
- **`Theme.kt`:** the iPhone palette under the same names and values as
  `Theme.swift` (CocoBlack, HeatherBerry, TextHi/Mid/Lo, HeadInk, Card, Tile,
  Rule, Solid, Good, Warn, LightPill…). The v1 names the screens use (Navy,
  Glass, Ember, Slate, Faint, Line, Leaf, Amber, Sky, Mist) now point at their
  v2 roles, so every screen restyled without renaming hundreds of uses: read
  Navy as "ink", Glass as "card". Type scale as on iOS (medium titles, white
  on cards, dark ink for page titles). Dark colour scheme, so dialogs and text
  fields are dark with white text. **Backdrop** = the iPhone's gradient, four
  glows and the same film grain (same LCG and seed).
- **`Ui.kt`:** components as in `Ui.swift`: 26 dp dark cards, caps tracked
  eyebrows, the dark header pill, white selected chips, segmented control on a
  card, caps risk badges in the iPhone's colours, 50 dp pill buttons
  (`filled = false` = the faint tile; `color = LightPill` gets dark text), tile
  icon circles, 17 sp row titles, a pink switch.
- **Tab bar (`MainActivity.kt`):** a dark capsule with white icons (no blur in
  Compose without a library, so a dark tint, not frosted).
- **Edge to edge:** the backdrop runs under the status bar (dark icons on the
  pink top) and the navigation bar, as on iOS; pages pad themselves.
- **Screens:** page titles and back arrows in dark ink on the pink top;
  numbered steps and call buttons white with dark text; the week bars' "today"
  in pink; dialogs on Solid.
- **Iris:** launcher label "Iris" and an adaptive icon made from the iPhone's
  `AppIcon.png` (`drawable-nodpi/ic_iris_bg/fg.png`, `mipmap-anydpi-v26/ic_iris.xml`);
  text the user reads says Iris ("Iris companion", the export subject, the
  room-map guide). The board's Bluetooth name is still "Phygital", so the
  "forget Phygital in Bluetooth settings" lines keep it.
- **Unchanged on purpose:** the weather decoy (`Discreet.kt`, `Weather.kt`)
  keeps its own colours and the "Weather" launcher alias.
- Comments in `Theme.swift` and the `app/` line in CLAUDE.md updated.
**Tested:** built and installed on Aaron's OnePlus (CPH2583): Sweep, Log, Help
and Profile checked by screenshot. Not checked on the phone yet: Locate (needs
the board paired), dialogs, the room map, the decoy (not opened: Hide would
change discreet-mode state).

## 2026-11-30 · Aaron · ios/smooth-locator-ring · apps: Locate laid out like the board, with Found it / Not found

Why: the board's touch-screen Locate page and the apps' Locate looked different
(Aaron asked the app to match the board), and the team's information
architecture has Locate end in "Signal found → Mark as threat → recorded in the
log" or "Signal not found → Suggest manual check → Manual sweep guide", which
the apps didn't have. Design pass with the apple-design skill (hierarchy,
undo, feedback, reduced motion). **No detection rule, threshold or weight
changed; the on-device buttons are unchanged (Aaron's call).**
- **Locate card (`Screens.swift` FindCard, `Screens.kt` LocateScreen):** the
  board's layout (`tft_ui.h` renderLocate): the target's name, a 200 pt ring
  with the board's inner glow (leaf green, rose/ember above −55 dBm), the
  number, the distance word, then **Next** (wide, rose) and **Auto**. Next does
  what the board's does (`cycleTarget`): the next candidate in the board's own
  DEV order, AUTO after the last, sent as `TARGET,<mac>` / `TARGET,AUTO` (no new
  command). Kept from the old card: Warmer/Colder, Wi-Fi and Bluetooth readings,
  the clicks switch, and the ring glide (now on Android too).
- **"What is this?" link** under the target's name opens the device card it came from.
- **Did you find it?** **Found it** writes a log entry marked found by you
  (`found: "locate"`), with a success haptic and an alert offering Open Log,
  **Undo** (removes that entry) or OK. **Not found** offers Check by hand,
  It's mine (the existing "My devices"), or Keep looking.
- **Check by hand** (new sheet/screen): where small cameras hide, a flashlight
  lens-glint check (the manual stand-in for the IR glint that isn't built),
  warmth; "I found something" logs it as found by hand (`found: "hand"`).
- **Log (`Log.swift` / `Log.kt`):** optional `found` field (older lines still
  load), rows say "Found by you", CSV gets a `found_by_you` column at the end.
- **iOS Locate** opens on the card now (it was below the room map); the lead
  picker and map follow for the walk.
- **iOS tab bar fix:** with Debug on, six tabs needed ~444 pt and pushed every
  page off both edges of a 402 pt iPhone 18 Pro. The selection pill narrows
  with more than five tabs. Not a problem without Debug.
- **Reduced Motion (iOS):** the ring steps instead of gliding.
- `docs/TESTING.md` scenario 10: what to count now that Locate has an ending.
**Tested:** iOS builds and runs in the simulator against Alpha over
`tools/bridge.py` (port 8767; 8766 was taken): Next moved the target, the ring
filled rose at −47 dBm "Close", Found it → alert → Open Log showed "Found by
you", Not found → Check by hand opened the guide; pages fit with six tabs.
Android builds (needed `./gradlew clean` after a stale-cache failure); **not
yet run on an Android phone** (Aaron will test). Undo and It's mine not yet tapped.
**Next person:** Android colours are the old palette (Ember/Leaf/Navy on
white) until the app restyle; the layout already matches.

## 2026-11-30 · Aaron · ios/smooth-locator-ring · merge main (Raul's haptics) into the locator-ring branch

Why: to bring PR #2 up to date with Raul's vibration motors before flashing the
touch-screen board. Only conflict: both entries below were added at the top of
this file; kept both, newest first. No code conflicts.
**Tested:** the combined sketch builds with core 3.3.12 (39% of flash). Not
flashed yet.
**Next person:** Raul's board ("Alpha") runs a newer build than his commit
(built 21:41, with a `TURN` command and "Ahead / To your left / To your right /
Behind you" direction guidance, found by reading its flash). That code isn't in
git yet; don't flash Alpha from this branch until it's pushed, or it's lost.

## 2026-11-29 · Raul · main · board: four vibration motors, hot/cold by touch

**`Phygital.ino` + `config.h`. No detection rule, threshold or weight changed.**
- Hardware (Raul): a haptic hub on the Grove I2C bus, a TCA9548A multiplexer at
  0x70 with one DRV2605L driver and motor per channel: **0 front, 2 left,
  4 right, 7 back**. An I2C scan on the board confirmed it (DRV2605L device
  id 7 on those four channels; the throwaway scanner is not committed).
- `hapticTask()`: on LOCATE it follows the locator target, on TRACKERS the
  nearest away-from-owner tracker (the same two cases the buzzer clicks for).
  Closer = stronger (RTP amplitude from `HAPTIC_MIN_AMP` up to full), faster
  (pulses every 1000 ms down to 120 ms, the clicks' rhythm) and more motors,
  one per distance band from the screen's words, added in Raul's wiring order:
  FAR front only, NEAR + left, CLOSE + right, VERY CLOSE all four, steady.
  Other pages are still. It ignores SOUND and discreet mode on purpose:
  vibration is the silent cue.
- Drivers are run in real-time playback (one register = strength), no effect
  library and no new Arduino library. ERM motors in open loop by default, as
  the sensor-node firmware used them (`HAPTIC_LRA = true` in `config.h` for
  linear resonant motors). Only this task selects mux channels; the screen,
  OLED and thermal camera sit upstream of the mux, so they're never hidden.
  If the hub is missing or a motor stops answering, the task keeps probing
  every 5 s and the rest of the board carries on.
- `HAPTIC,0|1` vibration off/on (default on, not saved), `HAPTIC,T` buzzes
  front, left, right, back in turn to check the placement
  (docs/PROTOCOL.md). Docs: HARDWARE.md part 5, CLAUDE.md.
- Build: this Mac's esp32 core is now 3.3.12 (the pin from 2026-11-23); its
  package index had to be refreshed first (`core update-index`).
**Tested:** built with core 3.3.12 and flashed to the screen board: all four
drivers found and set to RTP (`HAPTIC -> test, motors 0xF`), `HAPTIC,T` ran
through front, left, right, back. With the motors running on LOCATE for 15 s
the thermal camera kept its normal ~4 frames/s with no failed reads and LOC
lines kept their 4/s. **Not yet confirmed by touch** (Claude can't feel it):
whether each motor buzzes, sits where its name says, and whether ERM is the
right motor type.
**Next:** feel `HAPTIC,T`; tune `HAPTIC_MIN_AMP` / `HAPTIC_PULSE_MS` in the
hand. The four positions could later carry direction (vibrate the side the
signal is stronger on) once the board knows which way it faces; today it
doesn't, so all bands count up from the front. 0x6B on the bus is not
identified yet.

## 2026-11-29 · Aaron · ios/smooth-locator-ring · iOS: the locator ring glides between readings

Why: on Locate, the hot/cold ring in `FindCard` jumped on every `LOC` line
(one every 250 ms, `LOC_MS` in Phygital.ino), so "warmer" read as flicker
rather than a trend. Found in a motion review of the iOS app.
- **`Screens.swift` `FindCard`:** the ring now glides to each new reading over
  250 ms at a steady speed (`.animation(.linear(duration: 0.25), value: pct)`),
  matched to the LOC rate so it keeps moving without falling behind. The colour
  change at arm's reach (above −55 dBm) fades over 0.2 s instead of flashing.
- The dBm number stays instant on purpose: rolling digits at 4 updates a
  second never settle long enough to read.
- **iOS only for now (Aaron's call):** `Screens.kt` `FindCard` is unchanged, so
  the two apps differ here. The Compose version is
  `animateFloatAsState(pct, tween(250, easing = LinearEasing))` for the ring
  and `animateColorAsState(..., tween(200))` for its colour.

Tested: the iOS app builds for the simulator (Xcode 27.2, iPhone 18 Pro). Not
yet watched with live LOC data; check on Locate with the board, or with
`tools/bridge.py --replay` and the app's bridge transport.

## 2026-11-24 · Aaron · main · discreet mode: each city's own time and climate, live weather for saved cities

Why: on Aaron's phone the weather didn't match the cities. Every city used
the phone's clock and one temperate climate (Tokyo showed day at night,
Los Angeles was as cold as Boston), and nothing matched the sky outside.
Aaron chose the middle option: live weather for saved cities, built-in data
for everything else.
- **New `Weather.swift` / `Weather.kt`** (the old FakeWeather moved out of
  Discreet.*):
  - A table of 71 big cities: time zone, coordinates, mean daily high per
    month, day–night range, and rain-day tenths per month, plus other names
    (NYC, LA, São Paulo, Cambridge → Boston). Rounded typical values from
    memory, not a dataset.
  - Built-in model: each city's local clock drives "Now", the hour labels and
    day or night. Sunrise/sunset come from its latitude (NOAA approximation).
    Weather is drawn from its month's climate (snow below ~2 °C), and UV from
    latitude and season. Cities not in the table get the old generic climate
    on the phone's clock.
  - Live: Open-Meteo (`api.open-meteo.com/v1/forecast`, free, no account) for
    saved cities that are in the table. Only the coordinates (2 decimals) and
    time zone are sent: no city name, nothing typed, no identifiers;
    ephemeral session on iOS. Fetched when the weather screen opens (at most
    every 30 min per city), when a city is added, and on pull to refresh.
    The cache is used for 6 h, then the built-in model takes over again. No
    signal or an error falls back silently. WMO weather codes map to the same
    words and icons as the built-in model.
- **Weather screen:** the background follows the city on screen (blue by
  day, grey when cloudy or wet, navy at night). A city in another time zone
  shows its local time under its name. UV and precipitation come from the
  forecast. "Updated n min ago" shows the real fetch time for live cities.
- **Profile → Discreet mode → Live weather** switch (on by default): "Real
  weather for saved cities. Goes online" / "Built-in weather only. Never
  goes online".
- Privacy trade-off (discussed with Aaron): with live weather on, the app
  goes online; Open-Meteo sees the phone's IP and which saved cities, and the
  phone's own network reports list Iris contacting it. Searches, the unlock
  code and the help city are never sent.
**Tested:** both apps build. iOS Simulator with saved Boston, Tokyo, London,
Sydney: all four fetched and cached. Boston at 6:34 PM shows a navy night sky
and live temperatures. Tokyo shows "8:34 AM", a day sky, and a forecast
starting Thursday (already Wednesday there). On Aaron's iPhone it looks
right (Aaron checked). Android not run.

## 2026-11-24 · Aaron · main · discreet mode: the unlock code can be a word

Why: Aaron asked for it. Typing digits into a city search looks a little odd;
a word looks like any other search.
- **Apps (iOS + Android):** the code is now 4–20 letters and/or digits
  ("sunflower", "blue42"). It's compared without case or surrounding spaces,
  because the search box capitalises words. Existing digit codes still work
  (same hash) and don't need setting again. "Choose a code" uses the normal
  keyboard, with no auto-capitalise or autocorrect.
- The code can't be the help city or one of the weather cities, and the help
  city can't be the code (checked against the stored hash). Either would
  clash with what that search already does.
- A real city name as the code would unlock Iris for anyone who searched it,
  so the dialog's placeholder just says "A word or number" and the choice is
  the user's.
**Tested:** both apps build. On Aaron's iPhone a word code works (Aaron checked). Android not run.

## 2026-11-24 · Aaron · main · discreet mode: the board's Bluetooth name becomes "Power Bank"

Why: in discreet mode the screens looked like a power bank, but anyone with a
Bluetooth scanner still saw "Phygital".
- **Firmware:** while discreet mode is on, the board advertises as
  `DISCREET_BLE_NAME` = "Power Bank", and sets the GAP device-name
  characteristic to match. Back to "Phygital" when it's off. It switches right
  away (loop context, `saveDiscreet()` → `applyAdvert()`); if a phone is
  connected, the new name is used from the next disconnect. At boot the saved
  mode decides the name before advertising starts.
- The advert is now built by hand (`applyAdvert()`): flags + NUS service UUID
  in the packet, the name in the scan response (phones request it). The
  library's own rebuild appends the service UUID again on every rebuild, which
  would overflow the 31-byte packet after a rename.
- The apps find the board by the NUS service UUID, not by name, so they
  connect either way. A phone that already paired keeps showing the name it
  saved ("Phygital") in its Bluetooth settings; the board can't change that.
**Tested:** compiles; flashed on the base board. Over USB, `DISCREET,1` logs
`BLE name -> Power Bank` and `DISCREET,0` logs `BLE name -> Phygital`, with no
errors. **Not checked over the air:** the Mac's Bluetooth scan (bleak) was
refused by macOS privacy settings, so the name a phone sees still needs a check
with nRF Connect or LightBlue, and so does the app connecting while it's
"Power Bank".

## 2026-11-24 · Aaron · main · discreet mode: Hide disguises the board, help city, better weather app

Why: Aaron asked for the app's Hide to disguise the board as well, a more
convincing weather app, and a discreet way to reach an emergency contact.
- **Hide → board (iOS + Android):** Hide (tab bar, Profile → Hide now, Save
  and hide) now sends `DISCREET,1`, so the board becomes its power bank.
  Typing the unlock code sends `DISCREET,0`, but only if Hide was what
  disguised the board (`boardHidden`, saved). A board the user disguised with
  three presses stays disguised. Going to the background still hides only the
  app, because that also happens on every screen lock and the board shouldn't
  flip each time. If no board is connected when Hide is tapped, the board
  isn't disguised (three presses do it).
- **Emergency contact + help city (iOS + Android):** Profile → Discreet mode →
  Emergency contact: name, number, a message (default "I need help. Please
  call me or come find me."), "Add my location", and a **help city** (letters
  only, not one of the weather cities). Typing the help city in the weather
  search opens a text to the contact with the message, plus a Google Maps
  link to the last location (under an hour old) if allowed. The user still
  presses Send. The screen then shows that city's weather like any search.
  iOS uses the in-app Messages composer, so the user stays inside the weather
  app. Where that isn't available (the Simulator), it falls back to the
  Messages app, which shows "◂ Iris" in the status bar. Android opens the
  Messages app (`ACTION_SENDTO smsto:`). Location permission is asked for
  only when the toggle is turned on in that dialog, never from the weather
  screen. While the decoy shows, one fresh location fix is requested in the
  background. Android: `ACCESS_FINE_LOCATION` lost its `maxSdkVersion="30"`,
  and `ACCESS_COARSE_LOCATION` was added. iOS: the location usage string
  mentions the help text.
- **Weather app:** saved cities you swipe between (page dots), seeded as
  your old city + New York + Los Angeles and editable in Profile → Weather
  cities. A searched city shows Cancel / Add. Also new: pull to refresh with
  "Updated n min ago", chance of rain per hour and per day, a 10-day forecast
  with each day's bar placed on the week's range, and sunrise/sunset,
  pressure, visibility and precipitation tiles. Still fake, seeded by
  city + date, no network.
- **Home-screen icon/name:** Android has two launcher `activity-alias`es
  (`LauncherDefault`, `LauncherWeather` = "Weather" + weather icon).
  Discreet mode on/off swaps which one is enabled; the launcher may take a
  few seconds, and a home-screen shortcut has to be re-added. iOS gets an
  alternate icon `WeatherIcon` (asset + `ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES`).
  iOS can't rename the app, and it shows its own alert naming "Iris" on every
  icon change. So the icon only changes while Iris is showing (Profile's
  switch, or the first unlock after a first-time Save and hide), never over
  the decoy. Icon art is generated in code (sun + cloud), copied from nothing.
- `tools/bridge.py --replay` prints `DISCREET -> on/off` when the app sends it.
**Tested:** both apps build. iOS Simulator (iPhone Air) against
`bridge.py --replay --tcp 8769`: Hide asks for a code → weather screen, the
bridge logs `DISCREET -> on`, the icon changes (this run showed the "Iris"
alert over the decoy, which led to the only-while-showing fix above). The
code unlocks and the bridge logs `DISCREET -> off`. Emergency contact sheet
saved; Hide now → `DISCREET -> on`; searching "lisbon" opens Messages with
the number and message filled in. Not checked: the in-app composer (needs a
real iPhone), the location link (no permission given), swiping cities and
pull to refresh by hand. **Android not run** (no emulator or phone on this
Mac): the launcher alias swap, the pager, pull to refresh and the SMS intent
are compile-checked only.
**Next:** run the Android build on a phone. Note: on this Mac `brew` isn't on
the shell's PATH, so use `JAVA_HOME=$(/usr/libexec/java_home -v 17)` for gradle.

## 2026-11-24 · Aaron · main · discreet mode on the board: it poses as a power bank

Why: pinup feedback asked what happens if the person you're hiding from finds
the device. The apps already pose as a weather app; this does the same for the board.
- **Firmware:** **three quick presses** (or `DISCREET,1`) switch the board to a
  power bank decoy. The OLED (and the touch screen, when fitted) show a battery
  and a percentage for 10 s after a press or a tap, then go dark. While it's on,
  the buzzer is silent whatever `SOUND` says, no toasts are drawn (so no
  pairing code and no "APP LINKED"), the link glyph is hidden, and touches and
  holds do nothing except light the battery (so no next target and no 5 s
  forget). One or two presses only light the battery. The radios, the reports
  and a bonded phone's link keep running. A new phone can't pair, because the
  code isn't shown. The mode is saved in flash (`discreet` in the `phygital`
  namespace) and read before the screens start, so a board left in discreet
  mode boots straight to the battery, never to the "phygital" splash. Three
  presses again (or `DISCREET,0`) bring the normal screens back with a
  "DISCREET OFF" toast.
- Button timing: the press window is now measured from the **last** press,
  not the first, so three presses fit comfortably. A single press still acts
  450 ms after it. A double press now acts 450 ms after its second press
  (before, 450 ms after the first).
- A power bank, not a clock: the board has no clock without a phone or
  network. The percentage is made up but steady (86 %, −1 % every 7 min,
  stops at 17 %; red under 20 %).
- `DISCREET,<0|1>` is accepted from USB and from the paired phone (PROTOCOL.md),
  so the app's Hide can disguise the board later. The apps don't send it yet.
- `tools/tft_sim`: new `discreet` / `decoy` scene keys, scenes 20–22.
**Tested:** the sketch compiles (core 3.3.12) and is flashed on the base
board (no touch screen). `DISCREET,1` over USB is logged as on. Touch-screen
decoy checked in tft_sim (86 %, 18 %, dark). Aaron checked the OLED decoy
on the base board and it looks and behaves right.
**Next:** a generic Bluetooth name while discreet (the advert still says
"Phygital"; the apps scan by the UART service UUID, not the name, so
renaming should not break them). Have the apps' Hide send
`DISCREET,1`. Note: `.venv` has no Pillow, so `tools/tft_sim/run.sh` fails at
the PNG step (system `python3` has it).

## 2026-11-23 · Aaron · main · discreet mode: Hide in the tab bar

Why: Aaron wanted hiding to be reachable from anywhere, not only after turning
discreet mode on in Profile.
- **Apps (iOS + Android):** the floating tab bar now ends with **Hide** (lock
  icon). It's on every screen, sub-screens included. With discreet mode set
  up it turns Iris into the weather app at once; without a code it asks for
  one ("Save and hide"), turns discreet mode on and hides. The Sweep header
  lock button from the previous commit is gone (the tab bar covers it, and the
  companion pill gets its full width back).
- The code dialog is shared: `DiscreetCodeAlert` (Screens.swift) /
  `DiscreetCodeDialog` (Screens.kt), used by Profile and by Hide.
**Tested:** both apps build. iOS Simulator: Hide with discreet mode on hides
at once; with it off, asks for a code, then hides; the code still unlocks.
Android not run.

## 2026-11-23 · Aaron · main · discreet mode: the app disguises itself as a weather app

Why: pinup feedback asked what happens if the person you're hiding from picks
up your phone. The board's own decoy screen comes next (planned 2026-11-24).
- **Apps (iOS + Android):** Profile → Discreet mode. Turning it on asks for a
  4–8 digit code. From then on Iris opens as a plain weather app, and goes back
  to it every time it goes to the background (iOS scenePhase .background,
  Android onStop; not on inactive/pause, because the Bluetooth pairing prompt
  and permission dialogs cause those too). The way back in is typing the code
  into the weather app's "Search for a city" box. A word shows that city's
  "weather", anything else shows "No results". Profile also has Weather city,
  Change code and Hide now. Sweep gets a lock button in the header while it's
  on. The board link keeps running underneath.
- The weather is fake but steady (seeded by city + date, seasonal highs, daily
  curve), with no network calls. Its own look: sky blue, SF Symbols on iOS,
  emoji on Android, nothing from Iris's palette or wording.
- iOS follow-check notifications read "Weather alert / Conditions are changing
  near you" while discreet mode is on. Android has no follow notifications yet.
- The old Profile row "Discreet mode" (companion sound off) is now called
  "Silent companion", so the name means one thing.
- Code: salted SHA-256 in UserDefaults / SharedPreferences. This is not a
  security boundary against someone with the phone's files (a short PIN can be
  brute-forced offline); it is for a glance over the shoulder. Forgotten code:
  reinstall (also deletes the log), which Profile says.
- Files: `Discreet.swift` / `Discreet.kt` (state, code, fake weather, decoy
  screen); `DiscreetCard` in both Screens files.
**Tested:** both apps build. iOS Simulator: set code 2468; Home → reopen shows
the weather; "Chicago" shows Chicago; "1111" shows No results; "2468" opens
Profile where it was, link still synced; fresh launch opens on the weather;
the Sweep lock button hides. Android not run (no emulator on this Mac).
**Next:** the app's icon and home-screen name still say Iris (iOS alternate
icons can change the icon but not the name; Android can do both with an
activity-alias). The board's decoy screen.

## 2026-11-23 · Aaron · main · "What is this?" device cards (pinup feedback)

Why: pinup feedback asked, "if we know a Blink is watching me, tell me what it
can see and what it sends". A list of vendor names doesn't tell a non-expert
what to do next.
- **Apps (iOS + Android):** tapping a lead on Sweep now opens a "What is this?"
  card instead of going straight to Locate. It shows: what kind of device it
  is and how we know (the maker of its radio, never the model; Aaron asked to
  drop the "A lead, not proof." suffix on this card); **Sending now** from the board's own FEAT measurement (quiet /
  some / a lot, with kB/s; Wi-Fi only); for cameras, a typical field of view
  drawn as a fan (e.g. Blink about 110°, mini spy cameras 90–150°) with "we
  can't tell which way it points"; picture, sound, where its data goes, what
  it looks like; and numbered "what you can do" steps (photograph it, cover
  rather than unplug, report to the platform, leave if unsafe; for trackers:
  check bags/car, NFC tap, battery). Find it / Confirm camera / This is mine
  are buttons on the card.
- Profiles live in `DeviceGuide.kt` / `DeviceGuide.swift` (same wording, same
  match order; change both). Matched on the DEV name: trackers by tag name,
  then camera brands (Blink, Ring, Wyze, Hikvision, Dahua, EZVIZ, Imilab, YI,
  plus one card for other brands), spy-camera chips, glasses, cellular
  modules, then generic Wi-Fi chips (says "most likely not a camera").
  Field of view / audio / storage are typical figures from product pages,
  written as ranges, not measured. The Swift type is `DeviceGuide` because
  `DeviceInfo` already means the board's INFO line there.
- "Sending now" levels (30 kB/s = a lot, 2 kB/s = some) are display only and
  UNCALIBRATED; they don't change what counts as a suspect (weights and
  thresholds on the board are untouched).
- `tools/bridge.py --replay` now also fakes a Blink camera and sends FEAT
  lines (spy camera ~60 kB/s, Blink uploading a clip 10 s on / 10 s off,
  AMPAK chip idle) so the card can be demoed without a board.
**Tested:** both apps build. iOS Simulator (iPhone 17) against
`bridge.py --replay --tcp 8768`: Blink card (quiet state, 110° fan, steps),
spy-camera card ("sending a lot", 76 kB/s, 90–150° fan), Tile card (no
Sending-now card for Bluetooth), Find it → Locate targeting the Tile, back
to Sweep. Android not run (no emulator installed on this Mac); the Compose
screen is a straight port and builds, but nobody has looked at it yet.
**Next:** check the Android screen on a phone or emulator; measure real
upload rates from the TK camera and a Blink to calibrate the two levels.

## 2026-11-23 · Aaron · feat/companion-picker-demo-reset → main · demo reset: 5 s button hold forgets phones; apps forget + auto-reconnect

Why: for a demo we want to show the whole pairing (picker, code on the
board, code typed on the phone), but a bonded phone reconnects silently, and
undoing that needed a laptop (`PAIR,FORGET`). Also a drop (board reboot,
out of range) left the app on "Not paired" until tapped.
- **Firmware:** holding the button 5 s on any page forgets every bonded
  phone and drops the connected one (`forgetPhones()`, shared with
  `PAIR,FORGET`, run in loop context from a flag the button task sets).
  At 0.7 s on a non-locator page the board toasts "KEEP HOLDING: FORGET" so
  the long hold is never a surprise; LOCATOR keeps its 0.7 s next-target.
  Holding the board is the same proof as reading its code, so this adds no
  remote way in. Not offered in dev mode (no pairing to forget).
- **Apps (iOS + Android):** Profile → "Forget this companion" (confirm)
  stops remembering the board, then explains the two steps the app can't do:
  the 5 s hold, and forgetting "Phygital" in the phone's Bluetooth settings.
  The Bluetooth link now reconnects to the same board after a drop; after 3
  drops in a row that never reached the text lines (pairing failed or
  cancelled) it stops, so a refused code doesn't loop.
- Demo script: Profile → Forget this companion; hold the board's button 5 s;
  Settings → Bluetooth → Phygital → Forget This Device; Sweep → tap the
  flower → pick the board → type the code.
**Tested:** firmware and both apps build; board flashed. Not yet tested on
the phone: the hold, the forget flow and auto-reconnect (iPhone was locked).

## 2026-11-23 · Aaron · feat/companion-picker-demo-reset → main · firmware: 1 s Bluetooth scan rounds (pairing failed for lack of RAM)

**`Phygital.ino`: `BLE_SCAN_S` 5 → 1. One constant; no detection rule changed.**
- Symptom: the board showed the pairing code but the iPhone never asked for
  it, and dropped ~28 s later (`PAIR failed (status 7/13)`); the board
  logged `BLE_INIT: Malloc failed` at every connect. Renaming then failed too.
- Cause, measured with a throwaway build printing `heap_caps` (not
  committed): internal RAM sat at 0-5 kB (PSRAM 7.9 MB free). With the
  tracker scan paused (`SCAN,0`) it held at ~56 kB, so it is not the
  thermal camera, Wi-Fi or the screen: the core's `BLEScan` stores a heap
  copy of every advertiser heard until the round ends (its `m_maxResults`
  is private, no setter), and this room has 30+ trackers and phones. A 5 s
  round filled internal RAM, leaving nothing for pairing (Secure
  Connections needs a few kB).
- 1 s rounds: low point 17-21 kB, median ~27 kB. Our own tag tables are
  filled from `onResult` and don't depend on the round length; 19-31
  trackers still reported in the same room.
**Tested:** screen board, iPhone 16 Pro with the new Iris build: code
prompt shown, `PAIR ok: link encrypted`, then `NAME -> "Alpha"` from the
Profile pencil. Board flashed with this build (app partition only).
**Next:** the margin is still thin in a very busy place; if `Malloc failed`
comes back, the real fix is a scan that doesn't keep results (NimBLE-Arduino
directly with `setMaxResults(0)`). Moving more compute to the phone would not
help this one; it's the Bluetooth library's cache, not our processing.

## 2026-11-23 · Aaron · feat/companion-picker-demo-reset → main · apps: choose your companion, its name on Sweep, tap the flower to pair

**Both apps (iOS + Android). No firmware or protocol change.**
- Why: the apps paired with the first board they heard. With two boards on
  the bench (and teammates' boards in the studio) that is a coin toss, and
  the board's name was only visible behind a hidden tap in Profile.
- **Companion picker:** Pair (header pill, Profile, or the flower) reconnects
  to the board this phone remembers; with none remembered it opens a list of
  every companion advertising nearby, closest first (signal in words). Boards
  still advertise only "Phygital", so a board paired before shows its
  remembered name and the rest "Iris companion · <4 chars of the id>"
  (iOS: CoreBluetooth identifier; Android: the board's address).
  `Companions` + `BoardScanner` in `Link.swift`/`Link.kt`, `CompanionPicker`
  in `Screens.swift`/`Screens.kt`. The phone stores the chosen board and the
  name each board reported in INFO (UserDefaults / SharedPreferences), never
  sent anywhere. `BleLink` now connects only to the chosen board.
- **Profile:** "Switch companion" opens the picker; the name has a pencil
  (tap to rename, as before) and shows the remembered name while away.
- **Sweep:** the header pill shows the board's name while connected (cut to
  14 characters); not connected, tapping the flower (iOS) / the radar card
  (Android) pairs, and it reads "Tap here to pair" (was "Tap Pair to start").
  While searching it names the board it is looking for.
- The picker ends with a hint for the failure seen today: an iPhone that
  still holds a pairing the board forgot (Raul's reflash wiped the board's
  bonds) connects and drops after ~11 s (`PAIR failed (status 7)`) without
  asking for a code; forgetting "Phygital" in Bluetooth settings fixes it.
**Tested:** both apps build (Xcode, `./gradlew assembleDebug`); iOS simulator:
the flower reads "Tap here to pair" and opens the picker ("Looking for
companions…": the simulator has no Bluetooth). Not yet tested: the list
with real boards on the iPhone, and the Android app on a phone.
**Next:** test the picker with two boards in range; first launch after this
update asks once which board to use (nothing was remembered before).

## 2026-11-23 · Aaron · main · build: pin arduino-esp32 core to 3.3.12 (3.3.11 build crashes on an unpaired write)

**Docs only (`CLAUDE.md` build section). No code change.**
- Why: the board running Raul's build of `2affe28` (arduino-esp32 3.3.11)
  was tested from a Mac with no pairing (bleak: connect, subscribe to TX
  and the thermal characteristic for 12 s, then write `HELLO` to RX). The
  pairing gate held (0 notifications), but the write made the board
  `abort()` on core 0 and reboot. Anyone in Bluetooth range could keep
  rebooting the device that way.
- The same commit built here with 3.3.12 and flashed (app partition only,
  settings and bonds kept) was tested twice the same way: the Mac could not
  discover services before pairing, pairing timed out after 30 s
  (`PAIR failed (status 7)`), clean disconnect, no crash. So the crash
  follows the 3.3.11 core (its BLE library, the one whose
  `onAuthenticationComplete` signature differs), not our code. Without the
  3.3.11 ELF the backtrace was not decoded.
- Every security feature from 2026-11-22 is present in `2affe28`: pairing
  with a code on screen (bond, MITM, Secure Connections), nothing sent and
  no command accepted before pairing, serial-only bench commands, CONFIRM
  refused in dev mode, backups excluded in both apps, bridge on localhost.
**Tested:** as above, on the screen board (/dev/cu.usbmodem101), board log
over USB during each run.
**Next:** Raul: `arduino-cli core install esp32:esp32@3.3.12` (or Boards
Manager) and rebuild before flashing. Open: on 3.3.12 the board prints
`BLE_INIT: Malloc failed` twice when anything connects (connection still
works); likely internal RAM is tight with Wi-Fi + BLE + screen, not yet
looked into. Pairing from a real phone is still untested on this firmware.

## 2026-11-23 · Raul · main · device: touch-screen pages restyled to the "Phygital-updated" Figma export

**Device screen only (`tft_ui.h`). No detection, protocol or app changes.**
- `docs/design/updated-2026-11-23/`: the nine screens from Phygital-updated.zip
  (landing, three Sweep states, Sweep with devices found, Locate, Log, Help,
  Profile), renamed to plain ASCII. The device follows them; the app still
  follows the 2026-11-19 set and has not been restyled yet.
- Palette: rose `#E4557D` for anything found, dark green cards (`#14271E`),
  white type, near-black tab bar with a pill on the active tab. The backdrop
  is one flat colour, very dark green next to black (`#06110B`), no gradient:
  Raul tried the export's rose-to-forest gradient in three strengths and
  found any rose field looks cheap at 240x320, so on the device rose appears
  only on what was found. (The gradient stays in the app.)
- Header: a one-line eyebrow ("Scanning Wi-Fi + BLE", "Warm electronics",
  "Targeting", "Away from owner"), the title, a dark status chip (dot, phone,
  speaker). Eyebrows are sentence case, not the export's caps (team rule).
- Sweep: the export's four-lobe clover replaces the round radar. The centre
  disc turns rose with "High risk / n found"; quiet reads "Quiet / n devices"
  (devTotal). Leads sit on the lobes by RSSI. The lead row shows four signal
  bars and "Very close, Wi-Fi" instead of a badge and dBm, as in the export.
- Heat: the thermal map uses the page's own ramp (dark green cold, moss, rose,
  near-white hot) instead of inferno, so rose only ever means warm/found. The
  ramp spans at least 6 C, so a flat room stays green and only a spot a few
  degrees above its surroundings glows rose. Display only; `heat_rule.h` is
  untouched. The verdict sits in a card; the strong verdict reads "Likely
  camera" (was "Possible camera, strong") so it fits beside the temperature.
- Locate: rose ring and Next pill on a translucent card, dark Auto pill.
  Trackers: the verdict in its own dark card (white on black), rows with
  rose/grey icon circles and High/Med/Low badges.
- Touch targets, page indices, toasts, the self-heal and the OLED/app link
  are unchanged.
- `Phygital.ino`: Aaron's `LinkSecurity::onAuthenticationComplete` did not
  compile on Raul's arduino-esp32 3.3.11, whose `BLESecurityCallbacks`
  declares it as `(ble_gap_conn_desc *)` with no status argument (Aaron's
  core has `(desc, int status)`). Both forms are now defined without
  `override`, so whichever the core declares is the real override and the
  other is an unused overload. No behaviour change on either core.
**Tested:** every scene in `tools/tft_sim/scenes.txt` rendered through the
simulator (gallery on :8793) and reviewed with Raul over four rounds; flashed
to the screen board on /dev/cu.usbmodem1101 (PSRAM=opi) together with Aaron's
2026-11-22 firmware (pairing, CONFIRM), `HELLO` answered `INFO,phygital,0.3,1,23`.
Pairing itself was not re-tested from a phone after the callback change.
**Next:** restyle the app (`Theme.kt`, `Ui.kt`, `Screens.kt`) to the same
export if the team adopts it; the screen's VCC still has to move from 5V to
3V3 for battery use (see the 2026-11-23 note in docs/HARDWARE.md once done).
## 2026-11-22 · Aaron · `main` · "Confirm this camera": light-stimulus test (both apps + CONFIRM)

Integration step 3: the phone gives the stimulus, the board measures, the
phone decides. A camera that sees a scene change sends more data, so the
torch blinks a slow rhythm (6 s off, then 6 × 3 s on / 3 s off) toward
where the user thinks the camera is, and the app checks whether that
device's traffic follows.
- **Firmware:** `CONFIRM,<mac>` looks up the device's channel (vendor table,
  this window's uploaders, or a new 60 s channel memory for quiet and
  randomized devices), parks there, pauses the BLE scan, and sends that
  device's `WATCH` line to the phone each second. Auto-release 20 s after
  the last CONFIRM; `CONFIRM,OFF` at once. Allowed from a **paired** phone or
  USB, refused in dev mode; `CH`/`SCAN`/`WATCH` themselves stay USB-only.
  Replies `CONFIRM,ON|NOCH|OFF|REFUSED`. `docs/PROTOCOL.md` updated.
- **Apps:** `Confirm.swift` / `Confirm.kt` + Confirm screen, from the
  long-press menu on a Wi-Fi lead. Per second: bytes, frames, receipts
  (ACK + BlockAck to it); best Pearson r over those and lags 0–2 s, plus
  mean activity light-on / light-off. Verdicts: **reacts** (r ≥ 0.5 and
  on/off ≥ 1.3, UNCALIBRATED), **no clear reaction** (not proof it isn't a
  camera), **too quiet** (< 2 frames or receipts/s). Live bar chart.
**Tested:** on the board over USB: unknown device → `NOCH`; a quiet nearby
device → `CONFIRM,ON,…,11`, `WATCH` lines, `CONFIRM,OFF,timeout` after
20 s. Both apps build. **Not yet tested with a camera**: needs the TK or
Blink streaming, and the board in paired mode for the iPhone over Bluetooth
(over the laptop bridge it works in dev mode).

## 2026-11-22 · Aaron · `main` · follow check (time + stops), iOS first; "Not mine" fix

**Detection-scope change, approved by Aaron** (FUSION §5b "Decisions"):
a tracker that stays with the user across separate stops for long enough.
- **Firmware:** `SEEN` (trackers not with their owner, RSSI ≥ −85, kind
  `away` / `tag`) and `PLACE` (8 strongest APs) every 5 s, after DEV.
  `docs/PROTOCOL.md` updated (no longer "planned").
- **iOS:** `Follow.swift` (new). Stops = stayed ≥ 3 min within 100 m (GPS
  with accuracy ≤ 50 m, else the PLACE set, Jaccard ≥ 0.3); per tracker:
  sightings (one per report), time with you (gaps ≤ 60 s bridged), distinct
  stops, all within 3 h. `away` ≥ 30 min + ≥ 3 stops → **warning** (haptic,
  local notification "may be following you", worded as a lead); `tag`
  ≥ 60 min + ≥ 4 stops → **note**. Demo preset: 20 s / 15 m stops, 2 min,
  3 stops, 10 min. Skips the Mine list. Sweep gets a Follow check card
  (Start / Demo), `FollowScreen` lists trackers with time and stops; tap →
  Find it (sends `TARGET`) or "It's mine (or a friend's)". Location: when in
  use (`NSLocationWhenInUseUsageDescription` added).
- **`tools/bridge.py --replay`** fakes `SEEN` (its AirTag away and a new
  Tile) and `PLACE`.
- **Fix (both apps): "Not mine" and rename didn't work** once a Mine device
  had been heard again: they matched the entry by value / identity, and
  `lastSeen` changes every batch. Now matched by address.
**Tested:** iOS simulator, fake board, simulated GPS walk between three
spots 60 m apart, Demo preset: the AirTag reached FOLLOWING? (2 min, 3 stops)
and the Tile a NOTE; "Not mine" verified. On the real board no tracker was
≥ −85 dBm, so no `SEEN` yet; `PLACE` lines verified.
**Not done:** Android port of the follow check (parsing, engine, screens);
running with the app in the background / screen off (iOS background modes
+ "Always" location, Android foreground service); persistence across app
restarts; other static Bluetooth and Wi-Fi devices; rotation linking.

## 2026-11-22 · Aaron · `main` · receipts per device in FEAT; glass tab bar; finding: screen self-heal stalls the loop

**Receipts per device (integration, step 2; measurement only).**
- The default promiscuous filter now also takes **ACKs and BlockAcks**
  (control subtype filter `ACK | BA` only, not every control frame).
  `FILTER,ALL` still adds every control subtype and MISC.
- The control-frame path counts receipts addressed to each station already
  in the window's table (`Station::acks` / `bas`, matched by a 32-bit key
  then the full MAC). `FEAT` gains `<acks>,<bas>` at the end and is ranked by
  frames + receipts. Apps parse them (`Feat.acks/bas`, default 0 for older
  firmware) and Debug shows a `rcpt/s` column.
- Why: on 2026-11-14 receipts were the one signal that separated a streaming
  Wi-Fi 6 camera (TK ~190/s) from idle (~1/s) and from a busy phone (~25/s),
  even though the board can't decode the video. No rule uses them yet.
- **Tested:** compiled, flashed; `FEAT` carries the new fields. The room was
  nearly silent (1.7 data, 0.2 control frames/s), so **receipt counts on a
  live stream are not yet verified**: rerun with the TK camera or a phone
  streaming. Loop timing: HELLO→INFO median 12 ms, unchanged.
**Finding (not changed): the touch screen's self-heal stalls the loop.**
`tftLoop()` re-sends the panel init and pushes the whole canvas every 2 s
(`tft_ui.h`, 2026-11-20). Command replies that hit it took 35–110 ms (vs a
12 ms median), every 2–4 s. Suggest pushing only when a panel reset is
detected, or less often; left to whoever owns the screen code.
**Glass tab bar.** iOS: the tab bar is a floating capsule of Liquid Glass
(`.glassEffect(.regular.tint(black 35%).interactive())` on iOS 26, frosted
`.ultraThinMaterial` before), and pages scroll underneath it
(`safeAreaInset` of `TabBar.height`). Android: a floating translucent
capsule (72% paper, white edge, shadow) over the pages, which keep
`TAB_BAR_SPACE` free at their end (Page, Debug, MapScreen). Compose has no
backdrop blur without a library, so Android is see-through, not frosted.
**Tested:** iOS simulator (looks right, content visible through the bar);
Android builds, **not looked at** (no emulator installed on this Mac).

## 2026-11-22 · Aaron · `main` · FEAT: per-device traffic to the phone (integration, step 1)

First piece of the board ↔ phone integration (board measures, phone thinks).
**Measurement only: no alert, weight or threshold changes.**
- **Firmware:** each Wi-Fi uploader in the station table now also counts
  empty Null/QoS-Null frames (`nulls`) and frames ≥ 1000 B (`big`); the
  hopper counts dwells per channel (`dwellsOn`). Every 5 s report emits up
  to 8 `FEAT,<mac>,<ch>,<rssi>,<frames>,<bytes>,<nulls>,<big>,<dwells>,<windowMs>`
  lines (top by frame count, raw counts), on serial and to the paired phone.
- **Apps (Android + iOS):** `Feat` parsed and published as one batch with
  the next STATUS (`AppState.feats`); rates are per second of listening on
  that channel (`dwells × 0.12 s`). Shown only in the Debug screen for now
  (frames/s, empty frames/s, kB/s).
**Why:** Task 2's features (upload rate, empty-frame rate, burstiness) can
then be computed, logged and tuned on the phone without reflashing boards,
and laptop recordings get the same data. Includes nearby phones' random
addresses: shown in Debug only, not stored.
**Tested:** board flashed, `FEAT` lines on serial (quiet room: 1–2 devices,
4 dwells per channel per 5 s); iOS simulator on the real board through the
bridge showed the Debug table. Android builds, not run.
**Next (needs a decision):** receipts per device (ACK/BlockAck counts, the
best Wi-Fi 6 camera signal) need control frames on by default; letting the
paired app park the radio on a lead (`CH`/`SCAN` are USB-only today); phone-
side feature log for calibration.

## 2026-11-22 · Aaron · `main` · per-board names

So a team can tell boards apart (Aaron's, Raul's, Lily's).
- **Firmware:** `NAME,<text>` saves the board's name in flash (Preferences
  `phygital/name`) and answers with an `INFO` line; `INFO` gains `<name>` as
  its last field. `setBoardName()` keeps printable ASCII, drops commas,
  trims, caps at 24 characters; empty clears it. Accepted from the phone
  only over a paired link (or in dev mode), like every phone command.
  **Never advertised:** the Bluetooth name stays the generic `Phygital`.
- **Apps (Android + iOS):** `Info` / `DeviceInfo` parse `<link>` and
  `<name>` (older firmware: both empty). Profile shows the name as the
  companion's title (fallback "Phygital companion" / "Iris companion");
  tap it while connected to rename. `boardNameOf()` turns curly quotes from
  phone keyboards into straight ones and applies the board's rules before
  sending. The Link row now says `· paired` or `· dev access`.
**Tested:** over USB, messy input (`NAME,  Aaron's, bench  board ’x`) saved
as `Aaron's bench  board x`; renamed to `Aaron's` from the iOS app in the
simulator against the real board through `tools/bridge.py`, and Profile
updated from the reply; name still there after a restart. Android builds,
not run. **Aaron's bench board is now named "Aaron's".**

## 2026-11-22 · Aaron · `main` · phone link: passkey pairing, with a dev-access switch

Step 2 of the link-security plan. **Firmware:**
- **Pairing by default.** The board is display-only: when a phone connects
  it starts pairing at once and shows `CODE nnnnnn` (a new random code each
  time) on the OLED and touch screen for up to 30 s; the phone asks for it.
  LE Secure Connections with MITM protection, bonded, so a paired phone
  reconnects without a code. The RX characteristic needs an encrypted,
  authenticated link (`PROPERTY_WRITE_ENC | PROPERTY_WRITE_AUTHEN`), and the
  board sends nothing (`bleSend`, `bleSendThermal`) until it has one
  (`linkSecure`, set in `LinkSecurity::onAuthenticationComplete`). Toasts:
  `CODE …`, then `APP LINKED` or `PAIRING FAILED`.
- **Dev access:** `DEVLINK,1` over USB saves `devlink` in flash
  (Preferences, namespace `phygital`) and restarts; the link is then open as
  before (toast `DEV LINK OPEN` at boot, `APP LINKED DEV` on connect).
  `DEVLINK,0` restores pairing. Both, and `PAIR,FORGET` (forget every paired
  phone, `ble_store_clear()`), are serial only; bench commands stay refused
  over Bluetooth in both modes.
- `INFO` gains `<link>` (`paired` / `dev`) at the end. Toast duration is now
  per message (`showToast(msg, ms)`, `toastMs`; also in `tft_ui.h` and the
  touch-screen simulator stub).
- `docs/PROTOCOL.md`, `CLAUDE.md` updated.
**Tested on hardware (iPhone 16 Pro + Mac):**
- iPhone: asked for the code, paired, linked (log: code shown → `PAIR ok:
  link encrypted` 15 s later).
- Stranger (Mac, unpaired, Cancel at the prompt): all writes refused
  (Insufficient Encryption / Authentication), **0 bytes** received in 6 s.
- `PAIR,FORGET` works; `DEVLINK,1` → restart → `INFO,…,dev`, and the same
  unpaired Mac then connected, wrote and received data with no prompt.
**Left in dev mode:** Aaron's bench board (`DEVLINK,1`), on purpose for now.
A freshly flashed board starts in **paired** mode.
**Next person:**
- Boards flashed with this firmware need pairing: enter the code shown on the
  board, or send `DEVLINK,1` over USB for dev access.
- After `PAIR,FORGET`, also forget "Phygital" in the phone's Bluetooth
  settings, or it won't reconnect.
- **Android not tested:** iOS retries the app's first `HELLO`/`THERM,1` after
  pairing; Android may drop a write that triggered bonding. If an Android
  phone pairs but shows no INFO / heat stream, the app should resend `HELLO`
  and `THERM,1` once lines start arriving.
- Not done yet: a rotating private address and generic name (step 3), the app
  connecting only to its own bonded board, per-board names.

## 2026-11-22 · Aaron · `main` · security quick wins: phone data out of backups, bridge on localhost

Steps 4 and 5 of the link-security plan (pairing is still to come).
- **iOS:** `privateDataDir()` (`Log.swift`) marks Application Support as
  excluded from iCloud/computer backups; the evidence log and the "Mine" list
  (`known.json`) live there. The flag is set on the folder, so files rewritten
  atomically stay covered. Checked in the simulator: `isExcludedFromBackup`
  true, `tmutil isexcluded` says Excluded.
- **Android:** `android:allowBackup="false"`, so Auto Backup no longer copies
  the files dir (log, sweeps, `known.json`) to Google Drive. Device-to-device
  transfer on Android 12+ is not covered by this flag (left as is: it is
  user-initiated, phone to phone).
- **`tools/bridge.py`:** listens on `127.0.0.1` by default instead of
  `0.0.0.0`. It forwards every command to the board unchecked, so on all
  interfaces anyone on the same Wi-Fi could connect and send radio commands.
  The Android emulator still works (`10.0.2.2` is the Mac's localhost); a
  real phone on Wi-Fi needs `--host 0.0.0.0`. Checked: `lsof` shows
  `127.0.0.1:<port>`.
**Why:** where the user has been and what they own should stay on their
phone. **Tested:** iOS simulator build + flag check; Android `assembleDebug`;
bridge started and its socket checked. **Next person:** using the bridge
from a real phone? Add `--host 0.0.0.0`.

## 2026-11-22 · Aaron · `main` · apps: "My devices" (Around you / Mine on Sweep)

**Detection-scope change, approved by Aaron (app only).** Android and iOS:
- `Known.kt` / `Known.swift` (new): addresses the user marks as their own,
  stored on the phone (`known.json` in files dir / Application Support).
  **Never sent to the board:** the link has no pairing yet, so a board-side
  list would let anyone add their tracker and hide it.
- Sweep gets two chips, **Around you** and **Mine**. Hold a device under
  Around you (Android long press; iOS context menu "This is mine") to name it
  and move it to Mine. Tap one under Mine to rename it or "Not mine". Mine
  shows whether each is heard now and its RSSI.
- Own devices leave the Around you list, the radar/flower and the count, and
  are not written to the evidence log (`Log.note`). They are **still heard**
  and always listed under Mine (never hidden silently).
- Alert: the Bluetooth alert is suppressed only when every Bluetooth lead is
  one of the user's own (every tracker is in the DEV list). The Wi-Fi alert
  is left as the board sends it, because it can also come from streaming or
  camera-like network names that DEV doesn't list.
- Rotating trackers (AirTag, SmartTag, Find Hub: address changes about every
  15 min) match only until the address rotates, then show up again; the
  dialog says so. Their entries are dropped after a day unheard. Fixed
  addresses (Tile, Wi-Fi gear) are remembered for good.
- `RowItem` (both apps) gains an optional long press.
**Unchanged:** the board, its screen and buzzer still alert on the user's own
devices (the board knows nothing of the list).
**Tested:** Android `assembleDebug` and iOS simulator build succeed. **Not
yet tried on a phone with the board.**

## 2026-11-22 · Aaron · `main` · bench commands refused over Bluetooth

`handleLine()` gains a `fromPhone` flag (set for lines from the BLE queue).
Over Bluetooth it now refuses `SURVEY`, `CH`, `SCAN`, `FAVOR`, `FILTER`,
`WATCH`, `RADIO` and `TFT`, logging `BLE: refused serial-only command …` on
serial. **Why:** the link has no pairing yet, so any nearby phone can connect
and write commands; `SCAN,0` + `CH,13` would silently stop tracker detection
and park Wi-Fi on an empty channel. Neither app sends these (checked
`app/` and `ios/`), and `tools/bridge.py` reaches the board over USB serial,
so nothing the team uses changes. `docs/PROTOCOL.md` updated.
**Tested:** compiled and flashed (`PSRAM=opi`). Over Bluetooth, from the
Mac with `bleak` as a stranger's phone would: `SCAN,0`, `CH,13`, `FILTER,ALL`,
`TFT,x` all logged `BLE: refused …`; `PING` and `HELLO` (INFO reply) still
work. Over USB, `CH,6`, `SCAN,0`, `SCAN,1`, `CH,0` still work.
**Next (team decision):** passkey pairing with encrypted characteristics,
then per-board names (stored on the board, set from the app after pairing,
reported in `INFO`, never advertised).

## 2026-11-22 · Aaron · `main` · finding: an idle phone link costs Wi-Fi no measurable listening time

No code change. Question: the board's one 2.4 GHz radio serves the Wi-Fi
sniffer, the BLE scan and the phone link; does the link take listening time
from Wi-Fi?
**Test:** board on USB (firmware 0.3 as flashed, `RADIO` with `<misc>`),
parked on ch 6 with the BLE scan off, `RADIO` every 1 s; `HELLO` every 1 s,
INFO's MTU (517 linked / 23 not) labels each second. Beacons from fixed APs
arrive at a steady rate, so lost airtime shows as fewer management frames/s.
Phone app linked / unlinked / linked / unlinked, ~40–70 s each, app open
while linked. No thermal camera, so no thermal frames on the link.
**Result:** unlinked 49.5 beacons/s (82 s), linked 51.0 (110 s), sd ~8.5 per
second; blocks drifted 57 → 50 → 47 → 48 over time, independent of the link.
So an idle link (STATUS 1/s, LOC 4/s, DEV every 5 s) costs less than ~5%
of listening time (the resolution of this run).
**Not tested:** the link with thermal frames streaming (~4 frames/s of ~1.5 kB
over BLE), the heaviest case; rerun with the camera attached
(scratch script `linkcost.py`: park, label seconds by INFO's MTU).
**Security note (same day, no change made):** the link has no pairing or
encryption, and `handleLine()` accepts the laptop-only radio commands
(`CH`, `SCAN`, `FILTER`, …) over Bluetooth too, so any nearby phone could
read results or switch tracker detection off. Proposed: radio commands
serial-only, then passkey pairing (code on the board's screen) with
encrypted characteristics, a rotating address and a generic name. Team
decision before code.

## 2026-11-22 · Aaron · `main` · iPhone app: LiDAR room map (RoomPlan scan + ARKit position), prototype

**iOS only, Pro iPhones.** Locate gets **Scan the room**: RoomPlan scans the
room into walls, doors, windows and labelled furniture. The same ARSession then
keeps tracking, so ARKit gives the phone's position (a few cm) and heading in the
scan's frame.
- Spots land where you stood, with no taps or step length.
- The arrows and the "turn left/right" hint use the camera's heading.
- The map draws the real room.
- The verdict can name the nearest furniture ("near the TV").

**Why:** step counting drifts about 10% of the distance walked, and the room was
a hand-set rectangle. A scan fixes both and stays on the phone (unlike the
Gemini-photo sketch in `docs/MAP.md`).

**What it doesn't change:** the board still measures. Lead rules, thresholds
and the walk's guidance constants are untouched. Phones without LiDAR keep
the sketch and step counting.

**Code:**
- New `RoomScan.swift`: plan model and builder, `ARTracker` polling the
  session at 15 Hz, and the scan screen.
- `Walk.swift` gets an AR mode: `plan`, `useAR`/`dropAR`, `onPose`. Steps and
  taps are ignored in it, and the plan is saved with the walk.
- `Motion.swift` stands down in AR mode.
- `MapScreen.swift`: scan button, plan drawing, tracking status.
- `Info.plist`: camera permission (only used while scanning and mapping;
  nothing recorded or sent).

**Tested:**
- Builds clean.
- Simulator (no LiDAR): Locate unchanged.
- Aaron's iPhone 16 Pro: scan and walk worked.

**Next:**
- The map's top is set by the longest wall, not by "the far wall".
- After leaving Locate, ARKit has to relocalise (point at the walls).
- Compare it against a step-counting walk on the same camera, as in MAP.md.

## 2026-11-22 · Aaron · `main` · iPhone app: in-app text says Iris too

**iOS only.** Everything the user reads now says Iris:
- welcome logo
- "Iris companion" (Profile)
- room-map guide and verdict text
- "Files › Iris" (the Files folder takes the app's name)
- the exported `iris_evidence_log.csv`
- the Bluetooth permission prompt

Code, the bundle ID (`app.phygital.ios`), the repo and the docs still say
Phygital. `Walk.swift`'s verdict now differs from `Walk.kt` by the name only.
**Tested:** builds with no warnings; installed on Aaron's iPhone; welcome
screen checked in the simulator.

## 2026-11-22 · Aaron · `main` · iPhone app: new look (Figma slide v2), app icon, named "Iris"

**iOS only.** The Android app keeps the v1 navy look until the team settles on this one.

**Look:** taken from the Figma slide exports (kept locally in
`Studio/Phygital/Design`, not in the repo) and the palette slide (Coco's Black,
Bottle Green, Heather Berry and the rest; values in `Theme.swift`).
- A grainy pink-to-green backdrop, dark frosted cards with white text, and
  Heather Berry pink for risk.
- A dark tab bar with the lead count on Sweep.
- Changed in `Theme.swift`, `Ui.swift`, `Screens.swift`, `MapScreen.swift`
  and `PhygitalApp.swift`.

**Screens:**
- **Sweep** uses the main layout (petals straight on the backdrop). The
  flower shows "High/Medium/Low risk · N leads to check" when something is
  found, and otherwise the share of the sweep guide done ("25% complete").
  The guide card stays on Sweep because it drives that percentage.
- **Locate** is now one screen: room map and walk guide as designed, with
  the hot/cold dial kept below (the design drops it). The old separate Room
  map card is gone.
- **Thermal, Log, Help and Profile** are restyled to match.

**Where it departs from the design, and why:**
- Text the exports had in navy on dark green (Help) or as faint badges
  (Log) is made readable.
- Profile uses dark cards like every other screen.
- The flower says "leads to check", not "devices found": a lead is a place
  to look, not a verdict.
- Heat in the flower: a strong verdict counts as a high lead, a
  single-method one as medium. Display only; no change to what counts as a
  lead.
- **Left out, because they're new features rather than looks:** sign-in and
  the account card, battery % (the board doesn't report it), disguised app
  icon, trusted contact, and IR glint (the Locate card takes its place).

**Icon and name:** the app is called **Iris** on the home screen for now
(`CFBundleDisplayName`; the bundle ID and in-app wording are unchanged). Its
icon is the Sweep flower, drawn by `tools/make_ios_icon.swift` into
`ios/Phygital/Assets.xcassets`.

**Tested:**
- Simulator against `bridge.py --replay`: every screen.
- Installed on Aaron's iPhone 16 Pro.
- Builds with no warnings.

## 2026-11-21 · Aaron · `main` · iPhone app (SwiftUI port of the Android app)

**Code:** new `ios/`, an Xcode project with one Swift file per Kotlin file:
`State`, `Link` (CoreBluetooth + laptop bridge), `Thermal` (R rule, ADGFNet-Lite
through the ONNX Runtime Swift package, SPIRE in Debug only), `Log`
(`EvidenceLog`), `Walk`/`Motion`/`MapScreen` (CoreMotion), `Screens`/`Ui`/
`Icons`/`Theme`, and `PhygitalApp` (MainActivity's job). Same screens, protocol,
constants and wording.
**ONNX Runtime is gone from GitHub:** `microsoft/onnxruntime` and
`microsoft/onnxruntime-swift-package-manager` both return 404 (mirrors say
since 2026-11-18). I didn't take the library from an unknown mirror, so the
project has no package. `Thermal.swift` builds without it (`#if canImport`),
and the phone runs the R rule only: "Warm spot", never "strong", like the
board on its own. Add the package back once there's a trusted source.
**Differences:** there is no USB-C link, because iOS can't host the board's
serial port. The log exports as a CSV through the share sheet, and walks save
to Files › Phygital › walks. `Persistence` uses Double for the 2/3 share, as
`thermal_host.py` does. **Android's Float version needs 5 of 6 frames instead
of 4.** I didn't change Android because that's a threshold; decide as a team.
The models stay in `app/…/assets`, and a build phase copies them into the iOS
app.
**Why:** so the board can be tested from an iPhone.
**Tested:**
- Xcode 27.2 builds it with no warnings.
- iPhone 18 Pro simulator, against `bridge.py --replay` (camera_closeup):
  Sweep shows the leads, Heat streams frames, the app sends `DET` back, and
  the log records readings.
- Installed on Aaron's iPhone 16 Pro (free Personal Team), where it
  **connected to the real board over Bluetooth**.
- The Swift R rule, smoother and persistence give the same result as
  `thermal_host.py` on every frame of both `data/thermal_runs` recordings
  (45/382 and 0/78 frames with a hit).

**Next:**
- On a room-map walk, check that heading goes up when you turn right. The
  CoreMotion matrix is mapped to Android's by transposing it, which has only
  been checked on paper.
- The project carries Aaron's team ID (`DEVELOPMENT_TEAM`). Teammates pick
  their own team under Signing & Capabilities.
- On this Mac, port 8766 is taken, so the simulator bridge used
  `--tcp 8767` with `-bridge 127.0.0.1:8767`.

## 2026-11-20 · Aaron · `main` · app: guided room-map walk (start in the middle, follow the arrow, Find when close)

**Code:** `Walk.kt` adds `guide()` and its values (`CLOSE_DBM` −50, `RISE_DB` 3,
`GUIDE_STEP_M` 1.5 m, `AHEAD_DEG` 20°); `start()` puts "you" in the middle when
nothing was tapped. `MapScreen.kt` walk guide card shows the next step, a live
"turn left/right" line toward the arrow, and *Find* once the best spot is
≥ −50 dBm. The "about the same" verdict now says to try an unvisited side
instead of opposite corners.
**Why:** the first saved walk (corner start, along one wall) found the right
area but stopped ~2.8 m short (best spot −45 dBm); the FXP70 curve changes
only ~9 dB past 1 m, so the walk has to get close. −50 dBm was approved by
Aaron as a starting value; the others are proposals. Guidance only, no change
to what counts as a suspect.
**Tested:** `assembleDebug` clean; installed on the OnePlus test phone, app
starts without errors. The saved walk replayed through the rule gives
follow / follow / go back / Find. **Not yet tried on a walk.**
Also today: the cellular_test board (Raul's) was re-flashed with Phygital for
the walk; re-flash `experiments/cellular_test/` when it's needed again.
**Next:** walk from the middle with the room size set to the real room; save it.

## 2026-11-20 · Aaron · `main` · FXP70 distance curve: ~−51 dBm at 1 m, n ≈ 1.2 (docs only)

**Docs:** `docs/MAP.md` new section "Second measurement: FXP70 distance curve"
(table, fit, what it means for the map; status line updated);
`docs/HARDWARE.md` #3 gets the curve in one line.
**Test:** board fixed, FXP70 on the shell wall, TK camera in live view moved
to 1, 2, ~3 and 5–6 m (clear path) and to 2 and ~3 m behind a column; 30 s of
`LOC` per point. Clear path: −52, −53, −56, −61 dBm. Column: −55, −57.
**Why it matters:** the app's distance estimate uses P0 = −45 dBm, n = 2.5;
this room gives ~−51 dBm and n ≈ 1.2 (the 2026-11-16 bench-antenna run gave
1.1–1.6). Only ~9 dB across the whole room after the first metre, so the map
can point clearly only when a spot is within ~1 m of the camera; the column
cost ~1–2 dB. A run where live view had dropped (55 of 115 lost) was left out.
**Not changed:** P0, n and the 6 dB value; they wait for the wall test
(scenario 8: no hard wall in this room) and Aaron's OK.
**Next:** wall test in a room with a real wall; an app walk with *Save walk*.

## 2026-11-20 · Aaron · `main` · antenna A/B: FXP70 on the shell wall beats taped on the board by ~11 dB

**Docs only:** `docs/HARDWARE.md` #3 records the test and the mount (the FXP70
now sits on the inside wall of the printed shell).
**Test:** TK spy camera in iWFCam live view ~3 m from the board, board
unmoved, locator locked on the TK (`TARGET`), 30 s of `LOC` per position
(scratch script, not committed):

| FXP70 position | median | SD | range | fresh / lost |
|---|---|---|---|---|
| inside the shell wall | −57 dBm | 1.0 dB | −59…−55 | 113 / 0 |
| taped on the back of the expansion board | −68 dBm | 0.9 dB | −70…−67 | 113 / 0 |

Right next to the camera: −28 dBm. An idle TK was not heard at all until live
view was opened.
**Why it matters:** ~11 dB is about a body's worth of loss; on the board, a
camera at 6 m or behind a wall would fall toward the edge of what the board
hears. Moving the antenna also shifts and turns it, so the exact gap depends
on the mount; the direction is clear. Against the 8 dBi bench antenna the
FXP70 on the wall reads roughly 8–11 dB weaker.
**Next:** a 1 m reading on the wall mount to check the P0 = −45 dBm used by
"estimated distance" (changing it needs Aaron's OK); then an app walk with
*Save walk*.

## 2026-11-20 · Aaron · `main` · docs: Taoglas FXP70 antenna; room map status (built, first walk)

**Docs only:**
- `docs/HARDWARE.md` #3: the device antenna is now the **Taoglas
  FXP70.07.0053A** flexible 2.4 GHz patch (IPEX). Datasheet Rev F: tuned for a
  plastic mount (2 mm ABS: ~64 % efficiency, 1.1 dBi peak; free space ~31 %,
  −1.9 dBi). It is currently taped to the back of the expansion board; the
  entry asks for a repeatable stand-in mount (plastic card, 5–10 mm spacer)
  until the enclosure exists. All RSSI numbers before today used the 8 dBi
  bench antenna.
- `docs/MAP.md`: status now says the walk is built in the app (merged into
  Draft v1 on 2026-11-19, opened from the Room map card on Sweep) and records
  the first app walk (TK camera, pointed near but not at it, not saved).
  The antenna note explains that with a weaker antenna P0 = −45 dBm places
  cameras farther than they are, so "maybe next door" would fire too often.
**Why:** the antenna change moves every absolute RSSI value the map and the
locator labels rely on; the old status line said nothing was built.
**Tested:** nothing to test. Also today: app rebuilt and installed on the
OnePlus test phone, board flashed from `main` with `PSRAM=opi`.
**Next:** mount the FXP70 on a stand-in, run `tools/spot_walk.py` at 1 / 3 / 6 m
from the TK (live view open) for its P0 and n; P0 changes need Aaron's OK.
Open idea (not started): add the last-frame age to `LOC` so the map ignores
held readings from bursty or idle cameras (Blink).

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · app map tab compiles; build tools on Aaron's Mac

- `./gradlew assembleDebug` succeeds with no compiler errors or warnings (APK
  ~28 MB). It was built on Aaron's Mac, which now has Temurin JDK 17.0.21
  (`~/Library/Java/JavaVirtualMachines`, checksum verified against Adoptium)
  and the Android SDK (`~/Library/Android/sdk`: cmdline-tools, platform 35,
  build-tools 35.0.0, platform-tools). Aaron accepted the Android SDK
  licenses. There's no Homebrew on this Mac, so build with
  `JAVA_HOME=$(/usr/libexec/java_home -v 17) ANDROID_HOME=~/Library/Android/sdk`.
- `.gitignore`: `.gradle/` (the build's local cache).
**Tested:** compiled only. Not yet run on a phone.

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · app: room-map walk with the phone (map tab), NOT YET COMPILED

**App only. No firmware, protocol or detection changes.**
- New **map** tab (`MapScreen.kt`):
  - pick a lead (sends the existing `TARGET`);
  - set the rough room size and step length;
  - tap where you are, face the far wall, press *start*, then walk;
  - *measure here* at each spot and turn once;
  - read the shaded sketch, the bearing arrows and one calm sentence;
  - *find* goes to the locate tab, and *save walk* writes a JSON log on the
    phone.
- `Walk.kt`: walk state and rules. The same 6 dB / 0.8 m / 2.5 m / ≥ 3-fine
  rules as the mock. Spots are called `WalkSpot` because `Spot` is the thermal
  hotspot class in `Thermal.kt`. The JSON log holds every reading with its
  heading.
- `Motion.kt`: the **game rotation vector** (gyroscope, no compass) gives the
  heading, the turn progress and the bearing arrows. An **accelerometer peak
  detector** counts steps and moves a "you" dot with a growing error circle;
  a tap always corrects it. No permissions.
- `State.kt`: every `LOC` line and each `DEV` batch is also passed to `Walk`.
  The `loc` StateFlow drops repeated equal values, and a turn needs every
  reading.
- `MainActivity.kt`: the map tab, haptic tick every 90° (`VIBRATE` added to
  the manifest), saving the walk.
- `docs/MAP.md`: new "In the app" section. CLAUDE.md layout updated.
**Why:** Aaron wants to do the walk with the phone, using its accelerometer and
direction sensors to help the mapping and keep turns even.
**Needs Aaron's OK:** the new guidance values (MAP.md: 360° turn, 6–25 s,
70°/s, arrow at ≥ 5 dB and ≥ 300°, 0.7 m step, error 0.3 m + 15%). They're
display and guidance only.
**Tested:** **not compiled.** This Mac has no JDK or Android SDK. Checked by
reading: the name clash with `Thermal.kt` was fixed, no other top-level
duplicates, and the heading sign checked by hand for a phone held flat and
upright (clockwise positive, up = the far wall).
**Next person:** build with `./gradlew assembleDebug` on a machine with JDK 17
and the Android SDK, fix any compile errors, install on a real phone (the
emulator has no gyroscope walk), and do a walk with the spy camera.

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · spot walk: camera distances, turn shapes, paced turns

- `docs/MAP.md` "First measurement" now records where the camera was (nearest
  the whiteboard: ~4.5 m, door ~8 m, desk A ~10.5 m) and the antenna (8 dBi
  bench). **The strongest spot was the nearest, in distance order.**
- Signal fell off slowly (n ≈ 1.1–1.6 in the open studio, not the assumed 2.5),
  so the app's distance estimate read ~1.5 m for a camera ~4.5 m away. The
  "maybe next door" sentence would rarely fire with this antenna. Noted only;
  no threshold changed.
- Per-second turn shapes: a clear peak near the camera, flat at the far desks;
  one turn ended still rising (stopped facing the camera, so it read low).
- `tools/spot_walk.py`: turns are paced (terminal bell and "quarter k/4" every
  quarter; start and end facing the same wall). It prints each turn's
  per-second shape and flags "peak in the last second" or "little change
  while turning" against the still test's noise.
- MAP.md proposal: the phone's game rotation vector sensor measures and paces
  the turn in the app (vibrate every 90°, ask for a full 360°) and labels each
  reading with a heading, giving a bearing arrow per spot.
**Why:** Aaron noticed the turns weren't consistent and asked whether the phone
could help.
**Tested:** dry run against `bridge.py --replay`: cues, per-second shapes and
flags print, and the summary still works. Not yet re-run with the board.

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · first spot-walk measurement (studio)

First real run of `tools/spot_walk.py`: the TK mini spy camera, streaming, in
the studio, 5 spots, board on `/dev/cu.usbmodem3101`. Results are in
`docs/MAP.md`, section "First measurement" (spot names anonymised).
- **Spot-to-spot spread: 10 dB** (strongest of each turn; 9 dB with medians,
  same order). That's above the 6 dB "about the same" value, so the map can
  tell sides apart here.
- **Body shadow: 8 dB** (chest turn) against 3 dB of noise holding still.
  Keep "turn once at each spot".
- The coarse `DEV` values pointed to the same strongest spot in this run.
  The "≥ 3 fine readings" rule stays until more runs agree.
**Why:** the two measurements MAP.md asked for before building the app screen.
**Tested:** this is the test. One run, one device, an open studio rather than
a hotel room. The raw file stays local (`data/surveys/`, ignored).
**Next:** record where the camera was, the distance from each spot, and the
antenna. Repeat in a smaller room, and with the camera behind a wall
(test plan scenario 8).

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · photo-hint values approved as starting values

Aaron approved the photo-hint values as starting values: objects are named and
ringed within 1.3 m of the strongest spot, at most 3 of them. `docs/MAP.md` and
the comments in `phygital/web/map.html` now say so. The values are unchanged
and still UNCALIBRATED (display only; no weights or suspect rules involved).
**Why:** the previous entry left them open for his decision.
**Tested:** documentation and comments only. No behaviour changed.

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · room map mock starts from one photo (Gemini Flash, saved answer)

**Mock and docs only. No app, firmware or detection changes, and no network calls.**
- `phygital/web/map.html` now begins with the room photo:
  1. "take photo" (an illustration drawn from the same made-up room stands in
     for the photo).
  2. A consent notice: only the photo goes to Google; no addresses, readings
     or location. The choice is "send and sketch" or "draw it myself".
  3. "Gemini's answer", saved in the file, has the same shape we would ask
     the real API for: room size, furniture on a 0–1 grid, objects with
     `box_2d` and a `hiding_spot` flag. It becomes a draft sketch that you can
     drag to fix. The armchair is about 1 m wrong on purpose.
  4. The walk works as before.
  5. Results (step 2): for Wi-Fi (camera-type) leads that point into the
     room, it names up to 3 flagged objects within 1.3 m of the strongest spot
     and rings them on the photo. For trackers it says to check bags and
     under or behind furniture instead.
  "Draw it myself" gives an empty room and a palette of furniture to drag in.
  New team toggle: show Gemini's saved answer as JSON.
- `docs/MAP.md`: a new "From one photo" section covers the steps, the response
  shape, the wording rules, the API key (in `local.properties` for the
  prototype, a server for a release) and the privacy of the photo.
**Why:** Aaron's idea. One photo replaces drawing the room, the hardest step
for a non-expert, and lets the result point at objects instead of only furniture.
**Needs Aaron's OK:** the 1.3 m distance and the 3-object cap (display only,
UNCALIBRATED). The objects never change weights or what counts as a suspect.
**Tested:** in the browser at desktop and 375 px width. Checked the photo →
consent → sketch flow, dragging the armchair back into place, and the "draw it
myself" palette. With the v2 toggle on, the replayed walk gives: desk camera →
"the plant, the USB charger and the desk lamp" ringed on the photo; AirTag →
the tracker sentence with no photo; next-door camera → "maybe not in this room".
An earlier version said the AirTag was near "the smoke detector, a common place
to hide a camera"; fixed by limiting the objects to Wi-Fi leads.

## 2026-11-16 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · tools/spot_walk.py for the room-map measurements

- `tools/spot_walk.py` guides the two measurements in `docs/MAP.md`
  ("Before building"):
  - You pick the hidden device from the board's `DEV` list, and it becomes the
    locator target.
  - At each spot you turn slowly once (8 s). A chest turn (16 s) measures how
    much the body blocks the signal. An optional still test measures the noise
    at one spot.
  - It prints the spot-to-spot spread, compares it with the approved 6 dB
    value, says whether the coarse `DEV` values point to the same spot, and
    gives the body shadow.
  - It sends only `HELLO` and `TARGET`, and puts `TARGET,AUTO` back at the end.
  - It takes `socket://host:port` as well as a serial port, so it can be tried
    against `tools/bridge.py --replay` without hardware.
- `.gitignore` now lists `data/surveys/`. The folder was described as local
  only but wasn't actually ignored (the exclude-file whitelist in CLAUDE.md is
  out of date), so recordings with other people's addresses could have been
  committed.
- MAP.md step 1 now uses the strongest reading of each turn, matching the
  app design, instead of the median.
**Why:** Aaron is in studio with the board; measuring before building the app
screen decides whether the map is worth it in a real room.
**Tested:** dry run against `bridge.py --replay` (fake board). It listed the
candidates, followed the picked target, recorded 2 spots plus the body and
still tests, printed the summary and saved the CSV. The dry-run file was
deleted. Not yet run with the real board.

## 2026-11-15 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · room map thresholds approved as starting values

Aaron approved the room map's display thresholds as starting values: 6 dB for
"about the same", 0.8 m for "by the wall" and 2.5 m for "weak there too".
`docs/MAP.md` and the comment in `phygital/web/map.html` now say so. The
numbers are unchanged and still UNCALIBRATED, to be fitted on real walks.
**Why:** the earlier entry left them open for his decision.
**Tested:** documentation and comment only. No behaviour changed.

## 2026-11-14 · Aaron (Claude session) · `claude/great-bartik-0e7a3b` · room map proposal + clickable mock

**Docs/mock only, no firmware or app changes.**
- `docs/MAP.md`: how the app could show *where* a lead is in a room. It
  compares three options: (a) a heat trail from phone dead reckoning, (b) spots
  tapped on a room sketch, (c) turning in place to use the body as a shield. It
  recommends (b) with a slow turn at each spot. v1 needs no new protocol lines
  (`LOC` + `DEV` + `STATUS`). An optional v2 `MARK`/`SPOT` pair is described,
  but not built.
- `phygital/web/map.html`: static, phone-sized mock in the app's style. Every
  reading is simulated (log-distance, n = 2.5, plus noise) from three devices:
  a camera in the desk, an AirTag under the bed, and a camera next door. The
  page has a "replay a walk" button, a truth overlay and a v2 toggle. Open the
  file directly, or run `python3 -m http.server 8790 --directory phygital/web`.
**Why:** Aaron wants to explore mapping camera locations. The mock showed
that coarse `DEV` readings (Wi-Fi = last frame) can point to the wrong side of
the room, so the proposal only names a place from ≥ 3 fine (`LOC`) readings.
**Needs Aaron's decision:** the display thresholds in MAP.md (6 dB "about the
same", 0.8 m "by the wall", 2.5 m "weak there too") are UNCALIBRATED proposals.
They aren't suspect rules, but they decide what the user is told.
**Tested:** in the browser at desktop and 375 px width. The replayed walk gives
"look near the desk" (camera with v2 readings), "look near the bed" (AirTag) and
"maybe not in this room" (next-door camera, once it is followed). With coarse
readings only, it gives "rough so far". No board was used.
**Next:** before building `MapScreen` in `app/`, take two measurements in a room
you control (MAP.md, "Before building"): the spread from spot to spot, and how
much the body blocks the signal.


## 2026-11-20 · Raul · main · cellular test: first guided result, an iPhone on Mint found on n41

- With `dash.py`'s guided test: airplane mode vs phone uploading next to the
  antenna. Streaming a video showed nothing (downlink). A video call / upload
  raised the busy share of the three top n41 slices (2616 / 2632 / 2648 MHz)
  from 30 / 23 / 35 % to 70 / 50 / 60 % while every other slice stayed flat;
  only one capture earned the `cell-data` label. Details and the reading of
  it in `experiments/cellular_test/README.md` ("First guided result").
- Consequence for the classifier: the ≥ 480 µs rule is LTE-shaped; 5G NR
  uplink bursts are shorter. The dashboard's "rose" test uses busy share too,
  which is what caught it. Next: an NR-aware label (≥ 240 µs, ≥ 1 MHz) and
  the walk-away step to confirm the source moves with the phone.

## 2026-11-20 · Raul · main · second board on the esp-sdr cellular test, with a one-button dashboard

- The second XIAO (MAC 14:c1:9f:c5:0d:90, `/dev/cu.usbmodem1101`) now runs
  `experiments/cellular_test/cellular_test.ino` (GPL-3 experiment, never
  merged into the product). One sketch change: a walk prints its summary
  `L` line at the end as well, so 4 s walks report (they used to need 10 s).
- New `experiments/cellular_test/dash.py`: a page that drives the board.
  *Scan all bands* loops the reachable uplink slices (B2/B25 ×4, n41 ×10,
  2426 reference) 4 s each and draws uplink-load / busy bars; the banner
  gives a verdict in words ("Phone-like uplink at 1890 MHz…", "Only 2.4 GHz
  activity…", "Quiet…"); *Watch <MHz>* for one slice; latest bursts table;
  the three-step test (baseline, phone on a video call next to the antenna,
  walk away) written on the page. Colour thresholds: load ≥ 20 % phone-like,
  busy ≥ 40 % activity, UNCALIBRATED display values for the experiment.
- **Guided test** on the page: 1 · baseline with the phone in airplane mode,
  2 · phone active next to the antenna, each two full rounds; then a table of
  every slice, airplane vs active (load, busy, floor), and one sentence naming
  the slice that rose (≥ 15 load points or ≥ 25 busy points, UNCALIBRATED).
- README of the experiment updated. The first board keeps the Phygital
  firmware (touch screen, Bluetooth link).
**Tested:** flashed; `f 1890` + `w 4` → `L,4023,1890,42,5,0,0,28.5` (42
captures, 5 busy, no cell data at the desk); the dashboard scans and serves
`/state`; opened in Raul's browser at http://localhost:8796.

## 2026-11-20 · Raul · main · first Bluetooth test on real hardware: Pixel 11 Pro ↔ board, both ways

- No code change. The app (build of 13:3x, shorter copy) installed on Raul's
  Pixel 11 Pro over adb; Sweep → Pair → Android's Bluetooth permission → the
  app found the board by its link-service UUID and connected: green companion
  chip on the phone, "App linked" toast on the device. Profile showed
  "Bluetooth · synced … ago" and Firmware v0.3 (the `INFO` reply), and *Find
  device* made the board chirp and show "App: here" (`PING`). So lines flow
  board → phone and commands phone → board over BLE, as designed in
  docs/PROTOCOL.md section A. Until today the BLE path had only been exercised
  through the USB bridge.
- For a fully remote session the board still needs its own power: a LiPo in
  the expansion board's socket, or a USB power bank. The laptop bridge is not
  involved over Bluetooth.

## 2026-11-20 · Raul · main · device: colour inversion on (the "old colours" were the panel's)

- `tft_ui.h`: `invertDisplay(true)` after the panel init, `0x21` in the 2 s
  self-heal, and on `TFT,I` / `TFT,S` / `TFT,H`. This IPS ILI9341V shows every
  colour inverted without it: cream as dark navy, ember as cyan, which is what
  Raul had been seeing since 2026-11-19 and calling "old colours". Found with
  `TFT,V` live: "it now matches". `docs/HARDWARE.md` notes it.
**Tested:** flashed; Raul confirmed the panel matches the simulator gallery.

## 2026-11-20 · Raul · main · device: Roboto anti-aliased text, bilinear heat image, the R rule on the board ("Possible camera"); a laptop simulator of the screen

- **Simulator** `tools/tft_sim/` (Raul: "simulate the dimensions of the screen
  here to double-check the output"): `run.sh` compiles the real `tft_ui.h` and
  `heat_rule.h` with stub Arduino headers (`stubs/`) and the real Adafruit_GFX,
  emulates the ILI9341's address window + pixel pushes, renders eight scripted
  screens (heat quiet / lead, sweep alert / quiet, locate close / none,
  trackers, toast) to `out/*.png` at 2x. The scenes come from `scenes.txt`
  (page, frame, host verdict, candidates, target, readings, tags, alerts,
  toast), so anyone can script a situation without touching C++; `view.html`
  (served with `python3 -m http.server 8793 --directory tools/tft_sim`) shows
  the PNGs at panel size and refreshes itself. Every layout change today was
  checked there first; `out/` is ignored.
- **Icons** anti-aliased the same way (`aaDraw`: drawn at 2x into the scratch
  canvas, averaged down), with ~1.5 px strokes.
- **Text**: `tft_fonts.h`, Roboto (the app's typeface, Apache 2.0) converted
  with Adafruit's fontconvert at twice the final size; `textAt()` draws into a
  1-bit scratch canvas and averages 2×2 blocks, giving 4-level anti-aliasing.
  Sizes a notch smaller than the morning build: page 13, title 11, bold 9,
  text 8, small 7, big number 20 pt.
- **Heat image**: bilinear upscale of the 32×24 frame to 224×168 instead of
  7×7 blocks.
- **Camera, not "hot pixels"** (Raul): `heat_rule.h` runs the R rule on the
  board on every frame (1 s mean, ≥ 2 °C over the 7×7 median, blob ≤ 12 px,
  ring delta, border, isolation, chess filter, persistence 2/3 of 1.5 s), the
  same numbers as `thermal_host.py` / `Thermal.kt`. `heatLevel()` = the host's
  verdict when fresh (R + A + S, can say strong), else the board's rule (lead
  only). The screen says "Possible camera" / "Possible camera, strong" /
  "Nothing warm"; the OLED box says `CAMERA?` / `CAMERA!`; the chirps follow
  `heatLevel()`, so the device chirps standalone too. The old
  median + 4 °C "HOTSPOT" is gone from the UI (`hotCount` still feeds the
  serial line).
- Docs: CLAUDE.md (layout, table, build file list), README (HEAT page row).
**Decision to confirm:** the board's own rule counts as a *lead* (same as one
method on the phone); only the phone/laptop can say *strong*. Same thresholds
as the host, so nothing new to calibrate.
**Tested:** simulator PNGs for all pages; flashed, boot stamp on serial; the
rule holds a synthetic 3 °C spot in the simulator ("Possible camera, +3.9 C").
Raul to confirm the panel on the desk.

## 2026-11-20 · Raul · main · device: FreeSans text, sentence case, big-type pages, 2 s self-heal; app: shorter copy, no all-caps labels

- `tft_ui.h`: all text is FreeSans (9/12/18/24 pt), no 6×8 bitmap font; labels and
  badges in sentence case ("High", "Next"); pages rebuilt around one idea each
  with big type: header = title + status chip; Heat = 224×168 image + one
  verdict line; Sweep = verdict (18 pt) + large radar + the top lead row;
  Locate = big number in a ring, proximity word, Next / Auto; Trackers =
  verdict + up to three rows. The boot line prints the build stamp
  (`build Nov 20 2026 09:59:12`) so the running file can be checked.
- **Self-heal** (`tftLoop`): on the bench the UI showed after boot and later
  went blank until a `TFT,I` re-init. Cause not found (suspects: the reset line
  on D6 = GPIO43 / UART0 TX, the unconnected backlight pin). Every 2 s the
  board now re-sends sleep-out, pixel format, MADCTL and display-on and pushes
  the whole canvas again (~30 ms, identical pixels, nothing visible when the
  panel is fine). Raul, 13:40: "stays on, looks right" over 20 s.
- App (`Theme.kt`, `Ui.kt`, `Screens.kt`, `MapScreen.kt`): eyebrows and pill
  buttons no longer upper-cased, risk badges "High / Medium / Low", most
  subtitles and captions cut to one short sentence (minimum valuable text).
- The board enumerated as `/dev/cu.usbmodem2101` today (was …101).
- Still wanted (Raul, 2026-11-19 23:35): the device's colours and fonts closer
  to the app's, type a notch smaller than this build; a photo of the panel
  would settle what "old colours" means.
**Tested:** flashed by a plug-in watcher at 13:39, boot stamp as above, UI stable;
app `assembleDebug` clean, installed on the emulator (the Pixel has not been
seen on adb since it was authorised; install pending).
(Entry added one commit late: f2e56dc went in without it.)

## 2026-11-19 · Raul · main · merge Aaron's room map (`claude/great-bartik-0e7a3b`) into the new UI; trim what is not ready

- Merged Aaron's branch (docs/MAP.md, `phygital/web/map.html`, `tools/spot_walk.py`,
  `Walk.kt`, `Motion.kt`, `MapScreen.kt`, VIBRATE permission, `.gitignore`).
  Conflicts in `MainActivity.kt`, `State.kt` and `CLAUDE.md` resolved by hand:
  the new Sweep / Log / Help / Profile shell stays, Aaron's `Motion`, `buzz()`
  and `saveWalk()` are added, `State.kt` feeds both the log and `Walk`.
- `MapScreen.kt` rewritten in the Draft v1 look while keeping Aaron's logic
  and wording untouched (`Walk.kt` is byte-for-byte his): opened from a new
  **Room map** card on Sweep (not a fifth tab), back arrow, lead chips,
  the ROOM MAP card from the Figma Sweep screen (half-metre grid, corner marks
  that fill when a spot was measured within 1 m, "you" dot with a facing cone,
  ember shading), pill steppers for room size and step length, a "Walk guide"
  card with the start / measure / turn states, the verdict card with *Find*,
  *Save walk*. Display values (6 dB / 0.8 m / 2.5 m / 1.5 m, turn guidance)
  are Aaron's, unchanged.
- Cut as not ready: the Log's calendar button (no date picker) and chevrons on
  log rows (they open nothing). Everything else on the four tabs drives the
  board or the on-phone log.
- Device: chevrons on the tappable Sweep / Trackers rows; reflashed.
**Why:** Raul asked for Aaron's mapping in the new UI and no decorative controls.
**Tested:** `assembleDebug` clean; emulator on the live board bridge: Sweep
shows the Room map card, the map opens, a tap places "you", the emulator's
rotation vector drives the heading. A real walk with the spy camera is still
Aaron's next step (MAP.md).

## 2026-11-19 · Raul · main · design exports in the repo; app rows and tool cards per the component sheet

- `docs/design/`: the Figma Draft v1 exports Raul downloaded (`Phygital.zip`):
  01 landing/log-in, 02 sweep, 03 log, 04 help, 05 profile & settings, the
  Lucide-style icon sheet, tab bar, toggle, risk badge, log / contact /
  settings rows. Whitelisted in `.git/info/exclude`; CLAUDE.md points to them.
- App, from the component sheet: rows end in a chevron (new `Ic.CHEVRON`),
  not an arrow; settings rows and the Sweep tool cards use a rounded-square
  icon tile (`IconCircle(square = true)`), log and signal rows keep the
  circle; new icons `LOGOUT`, `USERS`, `SCAN` for later (account, trusted
  contact, IR glint are still not built).
- Device: the touch-screen pages already follow the same exports (header,
  cards, badges, tab bar with the pale pill); no change tonight.
**Tested:** `assembleDebug` clean; emulator on the live board bridge, Sweep and
Profile screenshotted.

## 2026-11-19 · Raul · main · touch screen: canvas in PSRAM (no flicker), pages redrawn to the Figma look

- `tft_ui.h` now renders every page into a full-screen 240×320 canvas in PSRAM
  (`Canvas`, a `GFXcanvas16` with a `ps_malloc` buffer) and pushes finished
  rectangles with `writePixels` at 40 MHz: a tab change is one clean swap, the
  heat image repaints alone on each frame. The old direct drawing cleared and
  repainted row by row, which Raul saw as flicker on every tap.
- The look follows the app's `Theme.kt`/`Backdrop`: two pre-rendered gradient
  backgrounds (quiet / alert) with the ember glow top-left and the sky glow
  bottom-right, `glass()` frosted cards (85 % white blended over the gradient,
  rounded), spaced-capital eyebrows, bold navy titles, pale badges, a header
  chip with the verdict dot and phone glyph, the speaker icon, the tab bar.
- **Sweep** has the app's radar (dark disc, rings, facing cone, "you" arrow,
  a dot per signal placed by RSSI; angles mean nothing) with a legend, then
  the two top rows. **Locate** has an anti-aliased ring gauge with a glow that
  grows with the signal. **Heat** and **Trackers** keep their layout in cards.
- `TFT_SPI_HZ` 40 MHz (clean on the harness once DC was on D9); the bench
  commands stay (`TFT,T` now pushes through the canvas).
- Build flag: `PSRAM=opi` in the FQBN (CLAUDE.md). Without it the splash
  stays and serial prints `TFT: no PSRAM for the canvas`.
**Tested:** flashed; boot `TFT started (ILI9341 240 x 320, canvas in PSRAM),
touch found at 0x38`; Raul: "Looks good, no flicker". 37 % flash, 30 % RAM.

## 2026-11-19 · Raul · main · 2.8" touch screen on the device, in the app's design

- New `tft_ui.h` (included by `Phygital.ino` before `setup()`): driver and UI for
  the Haldzemo 2.8" 240×320 IPS touch module (ILI9341V over SPI, FT6336G touch
  over the shared I2C bus). Wiring and the pin constants are at the top of the
  file and in `docs/HARDWARE.md`: VCC 5V, CS D0, **DC D9**, RST D6, MOSI D10,
  SCK D8, touch on D4/D5 with reset D7, CTP_INT unconnected (polled at 25 Hz).
  SPI is started without MISO (the panel's SDO is not wired) so D9 is free.
- Four pages, the same `page` index as the OLED and `PAGE,n`, in the app's
  words and look: **Heat** (thermal image at 6×, inferno palette, host spot
  circle, min/med/max, verdict pill "Warm spot" / "Warm spot · strong" /
  "Nothing warm"), **Sweep** (the ranked candidate list the app shows, with
  HIGH / MED / LOW badges; suspects first, the rest greyed), **Locate** (ring
  gauge, big dBm, proximity label, W/B, NEXT TARGET and AUTO buttons),
  **Trackers** (tags with owner state and badge). Header: eyebrow with the
  link state, title, verdict dot, speaker icon, phone glyph; a tab bar with
  icons; toasts shared with the OLED.
- Touch: tab bar switches page; speaker toggles sound (same as one button
  press); a row on Sweep / Trackers calls `setTarget(...)` and opens Locate;
  Locate buttons set `nextTarget` / AUTO. Every tap prints `TOUCH …` on serial.
- Partial redraws: a per-page signature of the visible state decides when the
  content repaints (≤ 5 Hz); the heat image and temperatures repaint on every
  new frame; header only on state change. ~37 % flash, 30 % RAM.
- Serial bench commands (`TFT,<hz>` SPI clock, `TFT,R,<n>` rotation, `TFT,I`
  re-init, `TFT,T` test pattern, `TFT,S`/`TFT,H` software/hardware SPI,
  `TFT,P` pause the UI, `TFT,V` invert): they found the fault below without
  reflashing and stay in for the next harness.
- Docs: README (Using the device), CLAUDE.md (table, layout, build, pages),
  HARDWARE.md (wiring table). Whitelisted `tft_ui.h`; the upload copy needs it.

**Why:** the industrial design keeps a screen on the sensor itself; Raul fitted
the touch module on 2026-11-19 and asked for the device UI to follow the app.
**Bench (Raul + Claude, 2026-11-19 evening):** first wiring had VCC on 3V3 and
DC on D2 (GPIO3): backlight on, black/white screen, random lines on a tap. Not
the SPI clock (27 → 10 MHz, and bit-banged SPI, same), not the power (5 V,
same). The reset "flash" showed commands reached the panel while pixel data
did not, which only the DC line explains; DC moved to D9 and the test pattern
came up readable at once. GPIO3 is the expansion board's SD-CS net; left as a
warning in HARDWARE.md rather than explained.
**Tested:** compiles (Adafruit ILI9341 1.6.3 + GFX 1.12.6 already installed);
flashed; boot log `TFT started (ILI9341 240 x 320), touch found at 0x38`;
`HELLO` answered; the test pattern readable, right way up, at 10 MHz; OLED,
thermal, Wi-Fi and BLE unchanged. Touch orientation: see the entry's follow-up
or the `TOUCH_*` constants if taps needed flipping.
**Next person:** `TFT_SPI_HZ` can go to 40 MHz on a short harness; the backlight
LED pin is unconnected (always on), wire it to a GPIO for discreet mode.

## 2026-11-19 · Raul · main · app redesigned after the Figma "Draft v1" screens; companion (device) screen; board shows the app link

**App** (`app/`), keeping every working piece (BLE / USB / bridge transports,
`HeatDetector`, the DET line, debug tab) under the new design
([Figma: ID + UI Development → Inspiration: Screen+App](https://www.figma.com/design/rUijuXiOjS0ACWTTL6JNNC/Phygital?node-id=795-3272)
and the "UI Iteration" page, Draft v1 core screens + components):
- `Theme.kt`: navy ink, ember alerts, leaf "connected", warm-to-cool gradient
  `Backdrop`, frosted `Glass` cards; sans typography replaces the cursive.
- `Icons.kt`: 27 Lucide-style line icons drawn on a 24-unit grid (no icon font).
- `Ui.kt`: `GlassCard`, `Eyebrow`, `StatusChip`, `Chip`, `Segmented`,
  `RiskBadge` (`riskOf`: HIGH ≥ 70, MEDIUM 50–69, LOW 30–49 rule weight),
  `PillButton`, `RowItem`, `Toggle`.
- `Screens.kt`: **Sweep** (room name, companion chip, signal radar, ranked
  list with badges, Locate + Heat tool cards, 4-step sweep guide), **Locate**
  and **Heat** as sub-screens of Sweep (back arrow / system back), **Log**,
  **Help** (Call 911 + four support lines through the dialer), **Profile**
  with the companion-device card, **Welcome** on first launch, **Debug** kept.
- `Log.kt`: on-phone detection history (`log.jsonl` + `sweeps.txt` in
  `filesDir`), CSV export through the share sheet.
- `State.kt`: parses `INFO` into `Info(fw, thermal, mtu)`, keeps `lastLineAt`,
  `room`, `sweepStep`; feeds the log on every DEV batch.
- `MainActivity.kt`: tabs Sweep / Log / Help / Profile (+ Debug), sub-screen
  state, one sweep per connected session, dial and export intents,
  SharedPreferences for the welcome flag and room name. Scripted launches
  (`--es transport …`) skip the welcome screen.

**The companion's own screen, reflected both ways:**
- Profile → companion card shows the link state, transport, "synced n s ago",
  model, firmware (`INFO`), sensors, MTU, and the page the board's OLED is on
  (from `STATUS`); tapping a page sends `PAGE,n`. *Find device* sends the new
  `PING`; *Discreet mode* is `SOUND,0`.
- `Phygital.ino`: `PING` command (toast `APP: HERE` + a 2.6 kHz chirp unless
  sound is off; prints `PING -> …`), toasts `APP LINKED` / `APP OFF` on phone
  connect/disconnect, and `drawLinkGlyph()` (a 6×9 phone outline) in the
  top-right of every page while the app is connected (bottom-right on HEAT;
  the HOTSPOT box is 50 px wide now to make room). The LOCATOR title no
  longer says ` +app`; the glyph replaces it on every page.
- `docs/PROTOCOL.md` (`PING`), README (Using the device, Phone app), CLAUDE.md.

**Why:** the team's Figma design matured (Draft v1), and the industrial
design keeps a screen on the sensor itself, so the app and the device had to
speak the same language: the app shows what the device's standalone screen
shows and can drive it, and the device shows that the app is there.

**Decisions to confirm (Raul / Aaron / Lily):**
- Risk badge bands 70 / 50 / 30 on the existing rule weight (30 = the board's
  suspect threshold; 70 = known camera or a tracker away from its owner).
- A device is logged once per sweep (connected session) at weight ≥ 30; a
  strong heat verdict once per minute. Change in `Log.kt`.
- The radar spreads signal angles evenly; only the distance (RSSI) carries
  meaning, and the legend says so. If that still reads as direction, a list
  or rings-only layout is a small change in `Radar()`.
- Not built from the design: accounts / log-in, "disguised app icon",
  "trusted contact", IR glint (phone camera), battery % (no battery sense on
  the board). The design's brand name "LARp" is not used; the app still says
  Phygital.
- The room map stays with Aaron (`claude/great-bartik-0e7a3b`); the Sweep
  card uses the Inspiration frame's radar instead of a map.

**Tested:** `./gradlew assembleDebug` clean; emulator (`phygital` AVD) against
`tools/bridge.py --replay …camera_closeup/frames.csv`: every tab and both
sub-screens screenshotted; the replay's TK camera and AirTag log as HIGH,
export button enabled, dialer intent not tried in the emulator. Board on
`/dev/cu.usbmodem101` reflashed; `HELLO` → `INFO,phygital,0.3,1,23` and
`PING` → `PING -> toast APP: HERE` over serial. The OLED glyph and toasts
are drawn with the same calls as the existing toast; not photographed.
**Next person:** on a real phone over BLE check the companion card's
"synced" age and the page chips; Aaron's map branch touches
`MainActivity.kt` and `CLAUDE.md`, both will conflict on merge (keep
`HeatDetector`, add his `Motion`/`Walk` lines; the map tab would go next to
Sweep's tool cards).

## 2026-11-18 · Aaron · `main` · plan: follower detection with the phone (docs only)

**Docs:** `docs/FUSION.md` §5b rewritten as a board + phone plan for "what
follows you": the board sends a `SEEN` line per device heard (RSSI ≥ −85,
fixed addresses and trackers not near their owner) and a `PLACE` line (top 8
access points); the app adds time and location, keeps a 14-day local log,
applies "seen ≥ T min at ≥ N places ≥ D m apart", alerts, hands the device
to the locator, draws a map and exports CSV. Both lines are listed in
`docs/PROTOCOL.md` as **planned, not built**. TESTING.md scenario 7 note
updated.
**Why:** the board has no GPS, storage or notifications and the phone can't
sniff Wi-Fi or decode trackers as the board does, so neither can do it alone.
Indoors GPS is too coarse for the demo's 30 m spacing, hence the Wi-Fi
`PLACE` fingerprint.
**Tested:** nothing to test; no code changed.
**Next:** the team settles the open decisions at the end of FUSION §5b
(thresholds: 10 min / 3 places / 200 m vs the earlier 500 m / 24 h; scope;
lead weight; automatic locator hand-off) before phase 1 starts.

## 2026-11-14 · Codex for Raul · `main` · reference component colors

Enabled CAD/photo-based component colors in the hardware studio, with a
Color / Mono comparison switch and the existing neutral interface. Darkened
Grove board soldermask to match the reference photos more closely and replaced
the Waveshare CAD's generic gray glass/bezel with a dark unpowered appearance.
Why: distinguish physical materials while planning the assembly. Source CAD and
GLB files remain unchanged; exported layouts include the preview materials.

Validation: production build and diff checks pass; local browser checks covered
Color / Mono, both themes, and the darker blue revision without console errors.
Raul approved the local experiment for main. No firmware, wiring or saved-layout
migration is required. Material colors remain visual approximations.


## 2026-11-14 · Codex for Raul · `main` · typography and shorter public URL

Replaced DM Sans/Manrope with self-hosted variable Inter for the hardware studio
and a lighter Inter Tight Phygital wordmark. Adjusted wordmark size and spacing
for a ChatGPT/Codex-inspired feel; retained both themes and existing interactions.
The font licenses are bundled alongside the static app.

Added `phygital-studio.vercel.app` to the existing Vercel project as a production
domain. The requested `phygital.vercel.app` was already assigned to another
project. The previous longer URL remains available, with public access unchanged.
Validation: production build passes, browser checks confirm both font families
and light/dark rendering, and the new domain and font assets respond publicly.
No firmware changes or new runtime configuration are required.


## 2026-11-14 · Codex for Raul · `main` · connector metadata source placement

Moved CrowPanel connector JSON into `hardware-studio/src` and updated its import
and documentation. Vite reserves `public` for URL-served assets; keeping the
shared model/connector metadata in source removes the development warning while
preserving the same pin map and production bundle. Validation: all 34 tests and
production build pass; public Vercel deployment updated. No layout migration is
required, and the CrowPanel GLB is unchanged.


## 2026-11-14 · Codex for Raul · `main` · CrowPanel CAD, themes and public Vercel hosting

Added the CrowPanel Advance 2.8″ as a separate controller candidate in
`hardware-studio`. Reused Elecrow mechanical CAD and Espressif ESP32-S3-WROOM-1
geometry through Blender, excluding the optional acrylic case and replacing the
coarse overlapping module placeholder. Screen/rear inspection views and sixteen
selectable connector contacts share the schematic-derived anchor data. Existing
XIAO parts and cables remain intact when comparing this board. Why: compare an
integrated screen/controller and plan its real connectors before ordering.

Added persistent light/dark themes across the workspace, 3D scene and both cable
guides. Published to https://phygital-hardware-studio.vercel.app with Vercel
Authentication and Password Protection disabled at Raul's explicit request.
Vercel builds only this app; Blender source and private Sites metadata are
excluded from deployment. The older Sites deployment is unchanged.

Validation: 34 Node tests pass; production builds pass locally and on Vercel.
Browser QA covered both themes, saved theme after reload, both model faces,
contact selection, saving/inspecting/undoing a CrowPanel-to-camera conductor,
and the public production app with no console errors. Anonymous HTTP requests
returned the app/assets without login; deployed GLB hash matches the local file.
Next: export/import JSON to migrate browser-local layouts to the new domain.
Measure the delivered board and cable clearances; CrowPanel requires a firmware
port and reviewed power/cable design. Small model components and docking anchors
are illustrative; no haptic motors or external antenna socket are implied.


## 2026-11-14 · Codex for Raul · `main` · plug-in haptic sourcing and cable guide

Added an interactive haptics guide to `hardware-studio`: manufacturer photos,
five selectable Grove cable routes, keyed-plug illustrations and contact-level
mapping from carrier J4 through the TCA9548A hub to four complete DRV2605L/motor
modules. The set reuses the existing Blender assets and adds the editable cable
preset without choosing a screen. Model loading finishes before the camera is
fitted to the added set. The guide is available from the sidebar, parts finder,
haptic cable inspectors and `?guide=haptics`.

Added a dated supplier comparison: official Seeed parts and a short cable pack,
Amazon NGW marketplace equivalents (original Seeed identity not verified), and
Micro Center Cambridge's sold-out driver-only alternative. Why: Raul needs a
complete solder-free module and a clear way to trace every plug before buying.

Validation: all 31 Node tests pass, including guide/preset endpoint agreement;
production build passes. Browser checks covered all five route selections,
shopping cards, keyboard tabs, adding the set, and returning from a live cable
inspector. Published privately to the existing workbench Site. Next: recheck
stock, measure cable lengths and module heights, resolve the carrier power
budget, and implement mux-aware motor firmware before physical assembly. Four
modules' 3 W maximum is not approval to power them from the carrier rail.

## 2026-11-16 · Raul · `main` · heat: one detector (R, A, S inside), 8 Hz sensor, 1 s smoothing, time-based persistence

**What changed.** Heat is now one detector with one verdict instead of three
separate detector flags.
- `Phygital.ino`: MLX90640 at 8 Hz chess mode (4 full frames/s, measured
  3.93). `DET` accepts an optional 7th field `heat` (0 none, 1 lead, 2
  strong); without it the old 2-of-3 rule applies. Thermal page: one chirp on
  a lead, two when strong (before: double chirp at 2 of 3 only, which a
  release build without S almost never reached).
- `thermal/thermal_host.py`: `HeatDetector` = `Smoother` (mean of the last
  1 s of frames) → R/A/S on the smoothed frame → `Persistence` per method
  (now time-based: two thirds of the frames of the last 1.5 s, at least two
  = 4 of 6 at 4 fps, 2 of 3 at 2 fps) → vote. Prints `HEAT` / `HEAT strong`,
  sends `DET,r,a,s,x,y,dC,heat`, logs a `heat` column.
- `app/…/Thermal.kt`: same `Smoother`, `Persistence` and vote, class renamed
  `HeatDetector`; `Det.heat`. Heat tab shows one "heat" flag (R/A/S dots
  only in debug); home card and "something's here" use the verdict.
- Docs: README, thermal/README, TECH_REPORT, SUMMARY, FUSION weights table,
  flows page, PROTOCOL `DET`, CLAUDE.md.

**Why.** Raul asked for the detection optimisations and for the three
algorithms to be presented as one. Smoothing recovers the noise the faster
sensor adds and holds a still camera longer; time-based persistence makes
the confirmation ~1 s instead of 2 and survives rate changes.

**Tested.** Replay of the 382-frame close-up (2 fps): R holds the camera 45
frames (was 19) at the same spot, A 16 (was 0), heat verdict in 16 % of
frames, 1 strong; the 79-frame camera-free recording still 0. Board on
`/dev/cu.usbmodem2101` re-flashed: 3.93 fps over USB; host ran live against
it; emulator build installed, heat tab checked against `bridge.py --replay`.

**Decision to confirm.** "One method holding a persisted spot = lead" is
the starting definition of a heat detection (FUSION.md weight 0.35; strong
0.55). Change `votes` in both `HeatDetector`s if we want two.

**Not in this commit.** A room-map tab built to docs/MAP.md option (b) was
prototyped and parked locally; Aaron owns mapping
(`claude/great-bartik-0e7a3b`). Nothing map-related is on main.

## 2026-11-14 · Raul · `main` · cellular_test: n41 band sweep, phone band confirmed, LO check

Added `W <s>` (band sweep) to `cellular_test.ino`: cycles ten 16 MHz slices
2504–2648 MHz, 15 captures each, one `F` line per slice with mean/max floor
and max peak; `live.py` gets a "n41 band sweep 3 min" button and shows `F`
rows. Why: the phone's uplink frequency inside n41 was unknown, so a single
16 MHz window could simply miss it.

Result (README table): a 3-minute sweep during a second WhatsApp video call
at 0.5 m left every slice at the idle baseline. The phone (Pixel 11 Pro,
Google Fi/T-Mobile, NR SA) reported serving cell NR-ARFCN 502110 =
2510.55 MHz (n41) at RSRP −105 dBm, with an n25 neighbour at 1986 MHz.
Tuning check with Bluetooth channel 39 (2480 MHz): tunings 2476/2480/2484/
2486 put it at +4/0/−4/−6 MHz, so the direct path tunes correctly near 2480.

Tested: board 14:c1:9f:c5:0d:90 over the live viewer on :8795. Next person:
run a call while capturing 1906 MHz (n25 uplink of the neighbour cell) before
concluding the receiver cannot hear phones; the only reachable bands remain
B2/B25 uplink (1850–1915) and n41. GPL-3 code stays under `experiments/`.

## 2026-11-14 · Aaron · `main` · FILTER,ALL no longer lets in corrupted frames; RADIO counts MISC; load check

**Code (measurement only):**
- `FILTER,ALL` was `WIFI_PROMIS_FILTER_MASK_ALL`, which also delivers frames
  that failed their checksum. Now management + data + control + MISC only.
- MISC packets (transmissions the radio detected but couldn't decode, no
  payload or addresses) are counted on their own and appended to `RADIO` as
  `<misc>`; before, they would have been counted as data.
`docs/PROTOCOL.md` updated.
**Why:** an A/B load test (default filter vs `FILTER,ALL`, hopping, BLE scan
on, quiet room) showed "data" jumping from 0.6/s to ~46/s under `ALL`. After
the fix it is 0.2–0.3/s with MISC at 0, so the extra frames were corrupted
ones. They were counted as data and their (possibly garbage) addresses went
into the device and uploader tables while `FILTER,ALL` was on.
- Earlier `FILTER,ALL` control counts (this morning's `RADIO` ~4,000–5,000/s)
  may include some corrupted frames. Per-device receipts in `WATCH` need an
  exact address match, so they should be little affected.
**Load result (quiet room only):** no measurable cost of control frames:
HELLO→INFO median 12 ms (p95 19–24, max 19–34) in both modes, 0 of 116
commands lost, LOC ~3.9–4.1/s, Wi-Fi report every 5.01–5.02 s, `RADIO`
cadence kept. Hopping met only 3–7 control frames/s. Parked on ch 6, the
busiest campus channel at the time (~150 mgmt, ~10 data, ~30 control
frames/s; ch 1 and 11 quieter, MISC 0 everywhere): again no difference,
HELLO→INFO median 17–18 ms, p95 24, 0 of 58 lost. The heavy case
(4,000+ control frames/s, e.g. parked next to a busy hotspot) is **not yet
tested**; the campus 2.4 GHz band is nearly idle.
**Tested:** compiled, flashed, A/B run twice before and after the fix, and
twice parked on ch 6.
**Next:** stress test parked on ch 1 with a phone streaming video on the
hotspot, `ALL` vs default.

## 2026-11-14 · Codex for Raul · `main` · detailed LCD cable guide and manufacturer model

The hardware workbench now explains the Waveshare 27579 connector chain:
included GH1.25 13-pin harness → individual female leads → eight male-to-male
2.54 mm Dupont jumpers → the carrier's spare outer female sockets. Three
interactive views show the whole cable, an insert/separate cutaway and each
proposed board socket. An attributed manufacturer photo accompanies the guide.
The guide describes the default display-only preset; edited wiring remains in
the live cable inspector. Open it from the screen option, its cable inspector,
or `?guide=lcd`.

Replaced the screen proxy with Waveshare's official STEP assembly, including
rear GH connector and standoffs; corrected its depth from 8 to 10 mm and moved
cable anchors to the rear socket. Older custom dimensions survive import and
receive a review notice. Added source hashes, attribution and assembly guidance.
The implementation was included in concurrent commit 8054ad4; this follow-up
records its scope, provenance and the saved-project regression check.

Validation: all 30 Node tests pass; production build passes. Browser checks cover
all three guide views, pin selection, plug insertion, and light/dark layouts at
736 and 320 px. No firmware, detection rules, purchases or sharing changes.

Next: confirm hardware revision, pin numbering/continuity, installed cable bend
clearance and the combined power budget before physical assembly. Disable
microSD/remove its card and leave UART unused for the proposed SPI assignment.

## 2026-11-14 · Raul · `main` · cellular_test: phone test, no detection on either reachable band

Pixel 11 Pro on a WhatsApp video call 0.5 m from the board: no change in
busy count, uplink load or noise floor on 2550 MHz (n41) or 1880 MHz (B2)
versus idle and airplane mode (table in the experiment README). The phone's
band is still to be read (`*#*#4636#*#*`); unless it was on B2/25 or n41 the
null result is a band limit, not a sensitivity one. Sketch: bursts that start
after a third of the capture and run to its end are labelled `step?` (AGC
gain step / full-span artifact, the source of the uniform 480–496 µs
"cell-data" hits); `L` lines carry the mean floor; the viewer shows it.

## 2026-11-14 · Aaron · `main` · docs: test plan revised after the Wi-Fi 6 findings (for Raul to review)

`docs/TESTING.md`, Raul's plan below, edited (no scenario removed, still ten):
- Scenarios 3, 8, 9: "should pass" → **partial**. On a Wi-Fi 6 network a
  camera's video is invisible to the ESP32-S3 (TK camera, 2026-11-14), so it
  is caught by its maker or placeholder address only; 8 rests on
  uncalibrated locator levels set with the bench antenna.
- Every run now records the network (router model, Wi-Fi generation, band,
  channel), the antenna, our own devices' addresses, and a raw serial log
  (logger not written yet: `survey.py` keeps only survey lines).
- New "Repeats and calibration" section: 3–5 runs per condition, counted,
  doubling as the labelled set for the uncalibrated thresholds (Task 3).
- 3: three camera states (idle, motion, live view), two networks, Blink
  added. 5: false-alarm run with phones busy on the same 2.4 GHz Wi-Fi.
  9: phone on the cameras' Wi-Fi.
- Consent and permission notes (1, 4, 10); 6 records how long the tag took
  to switch to "away from owner"; 10 gets measures and a questionnaire.
Why: the plan predates this morning's measurements. **Raul:** review,
revert or reword anything that doesn't fit the interview notes.
Tested: docs only.

## 2026-11-14 · Codex for Raul · `main` · battery-size display and plug-in haptics

Added Waveshare 2.8-inch SKU 27579 (50.54 × 73.06 mm) and 2.4-inch SKU 18366
screen options with eight-conductor SPI plans. Replaced the primary raw-motor
study with four assembled Seeed Grove Haptic Motor 105020011 modules, a Grove
TCA9548A 103020293 hub and five individually inspectable Grove cables. This
matches Raul’s battery-size-screen and no-motor-soldering request while retaining
older inventory and saved studies. UI stays monochrome and keeps smaller OLEDs
behind a disclosure. Reused Seeed Eagle motor-board placement data and added
four editable Blender models, source attribution and README guidance.

Validation: 29 Node tests pass, including SPI mapping, fixed-address mux branch
separation, edited-route errors, legacy GPIO conflicts and state round-trips.
Production build passes. Browser checked screen/motor addition, all five Grove
bundles, contact inspection, conductor editing/Undo and loaded 3D models.

Next: measure module depths, hub dimensions and cable clearance; resolve the
combined supply budget (four haptics can require up to 3 W). Implement channel
selection at 100 kHz, display firmware and optional touch separately. Proposed
SPI pins require microSD disabled/card removed and UART unused. No firmware,
detection scope or purchases changed. Private workbench publication uses Sites.

## 2026-11-14 · Raul · `main` · docs: scenario test plan

`docs/TESTING.md`: ten scenarios to replay with the real hardware (Meta
glasses in the street, Tracki in a car, spy camera in a room, iLab CCTV,
Android phone recording, AirTag in a bag, a person following the tester,
camera next door, several devices at once, first-time user in a rental
room). Each has a description, the devices used and what is expected.
README has a short section and a row in the Code table; CLAUDE.md lists the
file.

**Why:** the bench tests in TECH_REPORT.md measure one sense at a time; we
also need whole situations replayed end to end to judge reliability.

**Tested:** documentation only; no scenario has been run. The expectations
come from the repo's current capabilities and known gaps, not yet from the
interview notes (NotebookLM and Granola were not readable in the session
that drafted this).

**Next person:** check the scenarios against the interviews and revise;
confirm whether the "following you" log covers glasses before running
scenario 7; `docs/TESTING.md` needs the `!/docs/TESTING.md` line in your
own `.git/info/exclude` if you edit the whitelist locally.

## 2026-11-14 · Aaron · `main` · WATCH counts control frames; FILTER,ALL fixed; finding: Wi-Fi 6 data is invisible to the board

**Code (measurement only, no detection change):**
- `FILTER,ALL` now also sets `esp_wifi_set_promiscuous_ctrl_filter(ALL)`.
  Before, it delivered **zero** control frames (noted 2026-11-13); now
  ~4,000–5,000/s on a busy ch 1, ~2,000 of them BlockAcks. `RADIO`'s
  `<ctrl>`/`<blockack>` fields only now carry real numbers.
- `WATCH` line gains three fields **after** `<bytes>` (older parsers keep
  working): `<ba_rx>` BlockAcks addressed to the watched device, `<ack_rx>`
  ACKs addressed to it, `<ctl_tx>` RTS/BlockAckReq/BlockAck it sends. Only
  count with `FILTER,ALL`. `docs/PROTOCOL.md` updated.

**Why:** an iPhone 16 Pro on the Pixel hotspot's 2.4 GHz side (ch 1,
randomized address) showed **only empty frames and zero data frames**, even
scrolling Instagram, the same signature as the TK camera streaming:

| iPhone (WATCH, parked ch 1, BLE scan off) | Null/s | BlockAcks to it/s | ACKs to it/s | ctrl sent/s | data frames |
|---|---|---|---|---|---|
| locked, run 1 (2 min, before the fix) | 4.25 (bursts to 63) | – | – | – | 0 |
| scrolling, run 1 (1 min, before the fix) | 24.8 (bursts to 102) | – | – | – | 0 |
| locked, run 2 (1 min) | 16.05 | 4.83 | 8.25 | 12.47 | 0 |
| scrolling, run 2 (1 min) | 28.98 (busiest 142) | 9.63 (busiest 53) | 15.69 | 24.19 | 0 |

All the iPhone's frames were sent at pre-802.11n rates (HT = 0); the TK
camera's empty frames were 802.11n.
**Meaning:** BlockAcks to the iPhone prove it sends aggregated data on ch 1
that the board cannot decode. Leading explanation: the data goes in
**802.11ax (Wi-Fi 6, HE) frames, which the ESP32-S3 (802.11b/g/n only)
can't demodulate**; empty frames and control receipts go in older formats and
get through. This likely also explains the TK camera (same Pixel hotspot):
only its empty frames were visible, while the Wi-Fi 4 Blink's video came
through in full. It replaces the LDPC/STBC guess; not yet tested on the TK.
**Consequences for Task 2:**
- Byte counts are blind to any Wi-Fi 6 device on a Wi-Fi 6 network (most
  new phones, laptops and some new cameras). BlockAcks addressed to a device
  are a visible stand-in for its uploads.
- Empty-frame rate alone can't separate a phone from the TK camera (24.8 vs
  24/s). Candidate tells: randomized address (phones) vs fixed factory
  address (cameras), and 802.11n vs older rate on the empty frames. Both
  are scope decisions, not made.
- The ESP32-C5 on the roadmap speaks Wi-Fi 6: a second reason for it.

**Tested:** compiled and flashed; `RADIO` with `FILTER,ALL` shows control
frames; WATCH on the iPhone gives the table above. `FILTER,DEFAULT` restores
the old mask, which excludes control frames, so normal operation should be
unchanged (by code; the OLED pages weren't re-checked by eye).
**TK camera, same day** (Pixel hotspot ch 1, iWFCam live view with hand
waving 175 s, then live view closed 87 s; WATCH + `FILTER,ALL`):

| TK (per second) | Null | data decoded | ACKs to it | BlockAcks to it | ctrl it sent |
|---|---|---|---|---|---|
| live view | 20.75 (5–44), all 802.11n | 0 | **192** (35–384) | 6.9 (one burst of 203, else 0) | 118 (16–257) |
| idle | 0.47 | 0 | **0.76** | 0 | 0.31 |

The camera's video is on ch 1: ~190 frames/s, each acknowledged
singly (ACK, not BlockAck) and mostly preceded by a control frame it sends
(probably RTS), yet none decoded. Same pattern as the iPhone, so the Wi-Fi 6
explanation now covers the TK too (likely, not proven: the board can't tell
which format it failed to decode).
**Receipts addressed to a device (ACK + BlockAck) worked on every device so
far:** TK ~200/s streaming vs ~0.8/s idle (~250×), iPhone ~25/s scrolling
vs ~13/s locked. This is the strongest Task 2 feature candidate; one camera
and one phone, so nothing is decided. Still to check: the board's load with
control frames on while hopping, and the Blink with the new counters.

## 2026-11-14 · Aaron · `main` · finding: an idle Blink sends only tiny heartbeats on exact timers

No code change. Completes the "true idle capture" left open in the entry below.
**Test:** Blink Mini 2K+ (`3C:A0:70:2D:C3:EE`, plug-in camera), armed, live
view closed, facing a blank wall; board parked on ch 1, BLE scan paused,
`WATCH` on the camera, 5 min of 1 s rows (scratch script, not committed).
**Idle result:** one **94 B** QoS data frame every **~20.5 s** and a
**3-frame ~420 B** exchange every **30.0 s** (probably keep-alives to its
cloud; payload encrypted, so a guess). Average 0.16 frames/s, **20 B/s**;
traffic in 26 of 292 s; zero Null frames, zero management frames, nothing
≥ 1000 B.
**Same camera with motion** (30 s check just before, people moving nearby):
clip uploads in 5–10 s bursts at up to ~1,190 frames/s / ~940 kB/s
(~800 B average, all aggregated QoS data), silent in between.
**Meaning for Task 2 (camera traffic rule):**
- Three camera states, three signatures: TK streaming = steady stream of
  28 B Null frames; Blink clip = large bursts; Blink idle = tiny periodic
  heartbeats. One byte-rate threshold can't cover them all.
- An idle Blink is below any sensible upload threshold; at rest only its
  vendor prefix (0.70) flags it.
- The exact periods are a possible feature, but seeing a 30 s period needs
  ≥ 60 s on the camera's channel, which normal hopping doesn't give.
- `WATCH` counts frames *sent by* the watched address only (transmitter
  match, as `docs/PROTOCOL.md` says), so its fromDS column is always 0 for
  a client camera; the zero downlink in the Blink captures is expected, not
  a missed signal.

## 2026-11-14 · Raul · `main` · experiment: cellular_test (co-moving transmitters)

`experiments/cellular_test/`: the esp-sdr capture path tuned to cellular
uplink: 1842–2209 MHz through esp-sdr's 6/5 LO divider (LTE B2/B25, where
the NYU Tracki transmitted) and 2496–2650 direct (lower n41). Labels outside
the ISM band need LTE/5G timing (`cell-data` ≥ 0.5 ms and ≥ 1 MHz,
`cell-ctrl` ≥ 0.5 ms narrow); shorter hits are `short/leak`, 2.4 GHz traffic
through the unfiltered front end. Walk/log mode (`w`): ~10 captures/s, a `B`
line per burst with peak, AGC gain index and level, an `L` line per 10 s with
uplink load. `walk.py` runs the walk protocol with Enter-key markers and
gives a co-moving / static / unclear verdict (±4 dB band). FUSION.md §5c
records the idea and proposed leads. GPL-3, separate from the product.

**Tested on the second XIAO ESP32-S3:** divider path tunes and captures
(fence OK as one 128 KB block); all commands exercised. Idle room, 20 s on
1880 and 2550 MHz: ~100 and ~170 `short/leak` hits, 2 `cell-data` each,
uplink load ~1%. The AGC gain-index level correction is off by default (1
dB/step gave −13…+105 dB nonsense; scale unknown). Before the label
tightening, 2.4 GHz leakage was being called cellular.

`live.py`: localhost page with the live log, per-10 s windows and a command
box (port 8795; 8790/8791 were taken on Raul's Mac).

**Not tested:** any known cellular source. Next: Pixel (carrier?) airplane
→ idle → 2-minute upload at 0.5 m and 3 m on 1880 and 2550; then the walk
with it in a bag; then the Tracki. Antenna on the second board: confirm.

## 2026-11-14 · Codex for Raul · `main` · selectable cables and purchase studies

- Made 3D cable routes and keyboard-accessible connection paths open a harness
  inspector with every connector-to-connector conductor, editing and highlights.
  Added a two-contact mapping tool and the actual seven-per-side XIAO/carrier
  header order, using Seeed's Eagle contact nets and pad positions.
- Refined the photographed flat paddle antenna, hinge and RP-SMA base and showed
  its U.FL coax adapter. Added larger-screen comparisons with Amazon/Micro Center
  links and a solderless Grove-to-QT wiring preset. Reused Adafruit's PID938 OLED
  and PID5648 driver STEP models with attribution and original files.
- Added an undoable four-channel study using the owned coin motors, one installed
  screw-terminal driver per motor, and separate D0/D2/D6/D7 control paths.
  Explicitly left the 3 V regulator, input and distribution as unresolved hardware;
  surfaced SD/UART sharing, address conflicts and multiple driver-signal sources.
- Validation: 25 Node tests; production build; Blender regeneration; browser
  checks of cable picking, conductor editing/saving, two-contact mapping, keyboard
  paths, screen/motor addition, Undo and reload. No firmware changes or purchases.
  Next: measure motor stall current, choose supply/distribution and verify board
  revision, jumper gender, thermal pin order and mechanical cable clearance.

## 2026-11-14 · Codex for Raul · `main` · detailed CAD-backed workbench

- Reused Seeed's XIAO ESP32-S3 STEP, Melexis's 55° MLX90640 sensor STEP and
  Seeed's expansion-board Eagle placements/pads instead of recreating those
  available details. Retained source files, attribution, checksums and a
  repeatable STEP-to-Blender conversion. Seller breakouts remain estimates.
- Refined remaining models with connector contacts, small components, plated
  holes and smoother surfaces; added studio reflections and round planned
  cable geometry to the simplified monochrome interface. Batched GLB meshes
  for efficient rendering while keeping the Blender library editable.
- Validation: Node tests, production build, CAD/GLB geometry checks and browser
  checks of part selection, inventory, cable editing and responsive layout.
  Rebuild with `npm ci && npm run models` and Blender on PATH. Original CAD
  dimensions remain in the source STEP; browser envelopes are editable studies.

## 2026-11-14 · Codex for Raul · `main` · minimal monochrome workbench

- Simplified the hardware workbench to one header, the current parts list and
  the active Layout / Connections view. Inventory, component details, view
  settings and the cable list now expand on demand.
- Replaced the green palette with white surfaces, black controls and neutral
  borders. The 3D canvas and connection diagram use monochrome presentation;
  saved wire-color assignments and exported GLB materials remain intact.
- Validation: existing 19 Node tests and production build; browser checks for
  opening/closing the inspector, adding inventory parts, view settings, cable
  editing and narrow-screen layout. No new setup or data migration required.

## 2026-11-14 · Codex for Raul · `main` · hardware assembly and connection workbench

- Added the independent `hardware-studio/` folder for planning the discreet
  enclosure, optional parts and purchase decisions without changing detection
  firmware or rules. Includes its own setup, evidence and limitations README.
- Created an editable Blender proxy library and a simple Layout / Connections
  web app. Models use screenshot/repository provenance and explicitly provisional
  dimensions; the carrier arrangement follows the supplied bench photograph.
- Added 16 inventory entries, mounted core movement, dimension/rotation editing,
  oriented envelope checks, custom parts/contacts, notes and decision records.
- Mapped functional contacts, documented onboard blocks and editable conductors
  with cable type, harness, length, status and routing notes. The 3D view and
  connection diagram share this plan; direct electrical mismatches are flagged.
- Added browser autosave, snapshots, undo/redo, JSON/GLB/Markdown export, CSV
  connection lists and JSON import. Original shopping screenshots remain local;
  only the supplied board/cable photo is included.
- Validation: 19 Node tests pass; production build passes; browser checks cover
  model loading, numeric placement and undo, cable editing and reload persistence.
- Next: measure actual parts and cable lengths, meter connector order/polarity,
  verify carrier rails and seller breakouts, and select the exact strip antenna.
  This workbench is a planning aid, not a certified schematic or manufacturing CAD.

## 2026-11-14 · Raul · `main` · experiment: ESP32-S3 raw I/Q (esp-sdr) probe

`experiments/esp_sdr_probe/`: a separate sketch that ports the S3 snapshot
capture of ESPARGOS/esp-sdr (undocumented dump engine, raw I/Q into SRAM at
`0x3fcd0000`) into Arduino, to test whether raw I/Q can tell Wi-Fi from
Bluetooth bursts. Reports bursts, duration and occupied bandwidth per 1 ms
capture with a BLE-like / WiFi-like guess; `view.py` sweeps or plots. GPL-3
derived: never part of `Phygital.ino` or the app. Arduino cannot reserve the
aperture at link time, so the sketch fences it out of the heap at start-up
and refuses to capture if the fence is incomplete. Hardware AGC only, no DC
recalibration (those need PHY internals pinned to esp-sdr's IDF commit).

**Tested on a second XIAO ESP32-S3 (14:c1:9f:c5:0d:90):** fence OK as one
192 KB heap block; captures work. Two analysis fixes from the run: the
bandwidth is measured against the capture's own per-bin median spectrum
(the DC line and a fixed spur near +3 MHz otherwise read as "narrow/tone"),
and the burst trigger is window total power > 2x median (single-bin
exceedances tripped on noise). Result: BLE-like hits ~0.75 MHz wide, up to
430 µs, mostly on BLE adv channels; WiFi-like hits 4-7 MHz wide on Wi-Fi
channels. Table in the experiment README. **This board hears almost nothing
with Phygital.ino (1 device, 1 tracker in 60 s): its antenna is probably
not connected; redo with the antenna on.** The probe is left flashed on it;
the first board keeps Phygital.ino.

## 2026-11-13 · Aaron · `sense/radio-measure` · vendor list: Blink by Amazon (camera brand, 0.70)

- **Detection-scope change, approved by Aaron:** `phygital/signatures.py`
  camera-brand regex gains `^blink by amazon`. The IEEE registry has six
  Blink prefixes (`3C:A0:70`, `70:AD:43`, `74:13:48`, `74:AB:93`, `C8:19:D8`,
  `F0:74:C1`), now rules at 0.70 like Ring. Blink sells only cameras,
  doorbells and their Sync Module hub, so this doesn't flag Echo/Fire TV
  (Amazon's general prefixes stay out).
- Why: a Blink Mini 2K+ on the bench (`3C:A0:70:2D:C3:EE`) was not flagged
  by maker, only by its traffic.
- Regenerated with `phygital vendors --write` against the registry downloaded
  today (`phygital update-oui`). The fresh registry also added **six newly
  issued prefixes matching existing rules** (no rule change): AltoBeam
  `F0:27:6E` (camera chip 0.50), Espressif `9C:E0:87`, `D8:23:32`, FN-LINK
  `10:D6:05`, Tuya `2C:1D:BB`, `A8:AB:18` (generic IoT 0.15).
  `vendor_prefixes.h` regenerated: 1,198 → **1,210** prefixes; count updated
  in README, SUMMARY, TECH_REPORT, flows page; `docs/VENDORS.md` regenerated.

**Tested:** pytest 29 passed; flashed: the Blink now shows
`[VENDOR] 3C:A0:70:2D:C3:EE 0.70 camera brand -> camera Blink by Amazon
<-- SUSPECT` and a `DEV` line (weight 70) to the app.
**Blink traffic seen:** live view 231–287 frames/s of aggregated 802.11n
QoS data, ~1.1 kB average, ~260 kB/s; it kept uploading ~25 s after the live
view was closed (probably a motion clip), then 0–2 frames/s. A true idle
capture (after a few quiet minutes) is still to do.

## 2026-11-13 · Aaron · `sense/radio-measure` · finding: the board cannot see camera video, only the empty frames around it

No code change. Settles the open question from the Task 0 entry below.
**Test:** TK camera on the Android hotspot (ch 1), iWFCam live view open,
hand waving in front of it. Self-triggering capture: parked on ch 1, BLE
scan paused, `WATCH` on the camera, 20 s recorded once it sent ≥ 5 frames/s.
**Result:** 483 frames from the camera in 20 s (24/s, ranging 8–57/s), and
**every one was an empty Null data frame** (28 bytes, 802.11n, upload
direction). Zero frames carrying data, zero ≥ 1000 bytes, zero reported
inside an A-MPDU.
**Meaning:**
- This camera's video never reaches the promiscuous callback; only its
  single empty frames do. Byte-rate rules ("streaming nearby", Task 2's
  rate features) are blind to *this* camera's video.
- **Not an ESP32 limit (checked the same day on a Blink Mini 2K+):** the
  Blink's live view came through in full: 231 frames/s, all 802.11n
  aggregates (A-MPDU), all QoS data with payload, average 1109 B, ~256 kB/s,
  and the existing rule flagged it STREAMING NEARBY even while hopping. So
  the board does receive aggregated video. Why the TK's video is
  undecodable is open (guess: a coding option the ESP32-S3 can't
  demodulate, such as LDPC or STBC; unverified).
- Empty-frame rate tracks activity: ~0.5/s idle vs 8–57/s streaming (devices
  send them around each burst for power-save signalling). It is the usable
  stand-in for upload volume: Task 2 should measure the steadiness of that
  rate, and the flash test (Task 4) can look for the blink rhythm in it.
**Blink Mini 2K+ (new test camera):** Wi-Fi address `3C:A0:70:…`, which the
IEEE registry lists as **"Blink by Amazon"**. It is **not in
`data/vendor_prefixes.csv`**, so the vendor check does not flag it today
(Ring's 13 prefixes are there). Adding it is a detection-scope decision.

## 2026-11-13 · Aaron · `sense/radio-measure` · locator: time-based RSSI smoothing (Task 1)

- **New `config.h`** (sketch folder) for tuning constants, every one marked
  `// UNCALIBRATED` until fitted on the labelled sweep. Raul: add `!/config.h`
  to your `.git/info/exclude` whitelist.
- `Phygital.ino` `noteTargetRssi()`: the locator's per-radio average is now
  time-based, `α = min(1 − e^(−Δt/τ), α_max)`, `r̄ += α·(r − r̄)`, with
  Δt from `micros()` (many Wi-Fi frames share a millisecond), capped at 5 s.
  τ = 1 s for Wi-Fi and Bluetooth, α_max = 0.5. `Target` gains `wifiUs`/`bleUs`;
  the 5 s "heard" timeout still uses `wifiLast`/`bleLast`. The per-tracker
  average used for ranking (`noteTag`) is unchanged.
- Why: the old per-sample `0.7·r̄ + 0.3·r` settled in milliseconds for a
  streaming camera but ~10–30 s for a tag heard every few seconds.
- **The cap was not in the plan; Aaron chose it after the bench test:** with
  τ = 1 s alone, a Tile heard every ~6 s got ~99% weight per advert and showed
  raw RSSI.

**Tested** (bench, fixed positions, 30 s per target; Bluetooth tracker
addresses rotate, so the same two trackers were measured back to back on both builds):

| Target | Old 0.7/0.3 | τ = 1 s, no cap | τ = 1 s, cap 0.5 (kept) |
|---|---|---|---|
| Wi-Fi AP `00:4E:35:C8:42:82` (−62 dBm) | spread 1.1–1.8 dB | 0.7–1.35 dB | 2.4 dB (this AP varied 0.7–2.4 dB between runs) |
| Tile (heard every ~6–7 s, −55 to −59 dBm) | spread 0.8 dB, moved 2× in 30 s | **10.5 dB, range −82..−51, one 29 dB jump** | 1.0 dB, moved 5×, max jump 2 dB |

Settle time to within 2 dB after a 10 dB step, worked out from the formula
and the measured sample rates (not measured with a real step yet): streaming
camera 0.05 s → ~1.6 s; Wi-Fi target with favouring ~0.25 s samples →
~1.6–2 s; AP heard once per sweep (1.3 s) 6.5 → ~3.9 s; tag heard every 6 s
30 → ~18 s. The plan's pass criterion (camera and tag settle in about the
same time) **is not met for sparse tags and can't be by smoothing alone**:
a tag heard every 6 s can't be both fast and calm. More tag samples need
more Bluetooth scan time; Task 0 showed that costs Wi-Fi airtime one for one.
**Not tested:** a physical step (walking toward a target); the camera as
target (it wasn't streaming).
Docs updated: `TECH_REPORT.md` (formula), `FUSION.md`, `docs/flows/index.html`.

## 2026-11-13 · Aaron · `sense/radio-measure` · radio measurement commands; airtime and favouring measured

- `Phygital.ino`: laptop-only measurement commands `CH,<n>` (park on a
  channel, 0 = hop), `SCAN,0|1` (pause the Bluetooth tracker scan at the end
  of its 5 s round; phone link stays up), `FAVOR,0|1` (channel favouring),
  `RADIO,0|1` (a `RADIO,<mgmt>,<data>,<ch>,<scan>,<favour>` line every second
  with Wi-Fi frames heard). Defaults keep normal behaviour; nothing in normal
  use sends them. `docs/PROTOCOL.md` updated.
- Why: Task 0 of the sensing plan. How Wi-Fi and Bluetooth share the one
  radio, and whether favouring helps a bursty camera, decide how Task 2's
  per-device traffic features can be designed.

**Airtime** (parked on ch 6, the busiest at ~60 frames/s; 20 s per phase,
on/off/on): BLE scan on 66.9 frames/s, **off 137.5**, on 67.3. The tracker
scan (50 ms window / 100 ms interval) takes half of Wi-Fi's listening time.
With hopping, Wi-Fi listens to any one channel only ~4–5% of the time.

**Channel favouring, TK camera as target** (joined to a phone hotspot on ch 1,
20 s per phase, on/off/on). "Heard" = LOC shows a Wi-Fi value (5 s hold);
"fresh" = the value changed, i.e. new frames arrived:

| Run | Favour on | Favour off | Favour on |
|---|---|---|---|
| 1: keep-alives only | heard 79/79, fresh 29 | 67/78, fresh 5 | 78/78, fresh 30 |
| 2: app live view open | 78/78, fresh 24 | 77/78, fresh 4 | invalid: the camera went silent mid-phase (dropped off the hotspot) |

Favouring gives ~6× more fresh readings. The 5 s "heard" ratio hides this
(86–99% either way), so locator tests should report fresh readings, not just
heard/LOST.
**Open question:** with the live view open the camera uploaded only
0.8–1.4 kB per 5 s as heard by the board, far below video rates. Either the
app wasn't really pulling video, or the board misses the camera's video
frames (e.g. 802.11n aggregated or HT40 frames the promiscuous mode doesn't
deliver). This matters for Task 2's byte-rate rule; check with the camera
clearly streaming (video moving in the app) before relying on byte counts.
Follow-up, same session (diagnostics `FILTER,ALL`, `WATCH,<mac>`, `CH,<n>,+|-`;
`RADIO` also counts 802.11n `HT`, `HT40`, control and BlockAck frames):
- The board **does** receive 802.11n data: later runs saw 35–126 data
  frames/s on ch 1 and ch 6, a third of them HT. An earlier all-zero sweep
  was a quiet moment, not a limitation.
- With the iWFCam live view moving (camera on an Android hotspot, ch 1), the
  camera sent **~10 frames/s, all upload (toDS), all 802.11n, every one
  exactly 28 bytes**, i.e. empty data frames (header + checksum). No frame of
  1000 bytes or more in 28 s. The video frames themselves were never seen.
- Leading hypothesis: the video goes out in 802.11n aggregates (A-MPDU) that
  the ESP32-S3's promiscuous mode drops, while single small frames get
  through. Not confirmed: the live view times out after ~1–2 min and stopped
  before the aggregation counters (`agg`, `ampdu_sub`, `null`, `qos` in
  `WATCH`) could run on a live stream. HT40 listening (`CH,1,+`) did not help.
  `FILTER,ALL` delivered no control frames either (may need
  `esp_wifi_set_promiscuous_ctrl_filter`).
- **Consequence if confirmed:** byte-rate rules ("streaming nearby", Task 2's
  rate features) cannot see this camera's video. The usable signature is
  timing: a steady ~10/s of small upload frames while it streams, ~0.5/s idle.
- Next: rerun `WATCH` within a minute of opening the live view (no reflash
  in between), then test a phone on the hotspot playing video as a second source.

## 2026-11-13 · Aaron · `perf/thermal-task` · loop no longer waits on the thermal camera

- **Problem (measured on the board):** `loop()` ran at a fixed 517 ms period.
  The MLX90640 library's `getFrame()` busy-waits ~250 ms per half-frame for
  the sensor's data-ready bit, and it ran inside `loop()`, so the OLED,
  `LOC` lines (spec 250 ms, delivered 2.1/s), button toasts and command
  handling (up to ~0.5 s) were all held to the 2 fps heat rate.
- `Phygital.ino`
  - `thermalTask` (core 1, own 8 kB stack) reads the camera and publishes
    each frame to `thermShared` + `frameSeq` under `thermMux`; `loop()` copies
    it with `takeFrame()`. The unplug/replug retry logic moved there unchanged.
    `thermalOk` is now `volatile`.
  - `readFrame()` replaces `mlx.getFrame()`: the same two half-frames,
    emissivity 0.95 and Ta − 8 °C reflected temperature, but it polls the
    status register every 10 ms with `vTaskDelay` instead of back to back.
    The nonstop polling kept the shared I2C bus busy and made each OLED
    redraw ~110 ms instead of ~25 ms. It needs the library's private
    per-half-frame functions, opened with `#define private public` around
    that one `#include` (commented in the code).
  - `loop()` runs every 10 ms (`LOOP_MS`), redraws the OLED every 100 ms
    (`OLED_MS`) or on a new heat frame. `TGT` is still once per frame
    (as in PROTOCOL.md).
  - `formatFrame()`: integer formatting for the `FRAME` line, 13.5 ms → 1.1 ms
    per frame, byte-identical to the old `snprintf("%.1f")` output (checked
    on the board on 7 frames); out-of-range or NaN pixels are clamped to
    ±999.9 so the line can't overflow its buffer.
- No detection logic, threshold or protocol change.
- `docs/HARDWARE.md`: bench note on the antenna row. Every RSSI number so far
  was taken with a dual-band 2.4/5.8 GHz SMA rubber duck labelled 8 dBi
  (probably ~3–5 dBi at 2.4 GHz), not the XIAO's small flexible antenna,
  so the RSSI thresholds need re-checking on the final antenna.

**Tested** (board on USB, MLX90640 attached, 30 s runs, before → after):
heat 2.03 → 2.03 fps; `LOC` 2.13 → 4.00/s; `STATUS` 1.07/s unchanged;
HELLO→INFO round trip up to ~517 → 12 ms median (68 max); OLED redraw
109 → 40 ms avg (196 → 75 max); main-loop iterations ~2/s → ~60/s; FRAME
lines parse (768 values, 22–25 °C); Wi-Fi and Bluetooth reports unchanged.
Camera unplugged while running (bench, Aaron): 5 × `Frame read failed` then
`MLX90640 lost` within 0.2 s, `thermalOk=0`, LOC held 4/s for the 40 s it was
out; replugged → `MLX90640 found.` and back to 2 fps within the 5 s retry.
OLED checked by eye on all four pages (Aaron): redraws cleanly.
**Not tested:** booting with the camera unplugged; the phone's BLE thermal
stream.
**Next:** I2C at 1 MHz could cut the remaining OLED/camera overlap but the
SSD1306 is only rated for 400 kHz; try it on the bench before adopting it.

## 2026-11-09 · Raul · `main` · model provenance checked

- SPIRE: paper "Rethinking IRSTD: Single-Point Supervision Guided
  Encoder-only Framework is Enough for Infrared Small Target Detection" (Ni et
  al., NUDT), arXiv 2604.05363, v1 7 Apr 2026, v2 1 Aug 2026; the repo's
  BibTeX cites ECCV 2026 (Springer LNCS). README row updated from "ECCV'26".
- ADGFNet: "Anomaly-Driven Gated Fusion Network for Infrared Small Target
  Detection" (Han et al.); no paper published yet ("formal citation will be
  added once the paper is accepted"); code v1.0.0 released 14 Jul 2026
  (Zenodo 10.5281/zenodo.21359995, MIT), repo created 12 Jul 2026.
- Also recorded: on the 2026-11-03 close-up, A and S do fire on the camera
  (A up to p = 1.0 on 11 frames, S peaks 0.40–0.65 on 6) but only in isolated
  frames, so the 4-of-6 persistence drops them; tuning options listed in the
  session notes, not applied.

## 2026-11-08 · Raul · `main` · vendor weights raised; summary doc

- **Weights (Raul's decision):** camera brand 0.50→0.70, camera chip
  0.35→0.50, GPS tracker maker 0.45→0.60, cellular module 0.30→0.45,
  smart-glasses maker 0.35→0.50, in `data/vendor_prefixes.csv` (512 rows),
  `vendor_prefixes.h` (regenerated), `phygital/signatures.py`, README,
  FUSION.md, TECH_REPORT.md and the flows page. Sketch compiles; **not
  flashed** (board on the phone). pytest 29 passed.
- `docs/SUMMARY.md`: short-form report for explanations and visuals, with the
  corrections to the draft summary (1,198 prefixes not "2k devices"; exact
  prefix match on the device, regex only offline; thermal tested at one
  distance only; the two radios already fuse in the ranking and locator).

## 2026-11-08 · Raul · `main` · flows page

`docs/flows/index.html`: a static localhost page (no build, no scripts) with
one flow per sense (Wi-Fi, Bluetooth, thermal), the locator and the fusion
model, plus the overall sensor flow. Each step carries its threshold or
formula and links to the function or paper it comes from. Serve with
`python3 -m http.server 8787 --directory docs/flows`. Keep it in step with
the tech report when a rule changes.

## 2026-11-08 · Raul · `main` · app: USB-C cable transport

- `app/.../UsbLink.kt`: third transport. The phone is the USB host: it
  powers the board over USB-C and reads the same serial lines the laptop
  does (`FRAME` included), via `usb-serial-for-android` 3.8.0 (MIT, from
  jitpack). `pair` prefers the cable only when a board is attached; Bluetooth
  stays the default and is unchanged. The manifest offers to open the app
  when the board (Espressif USB Serial/JTAG 0x303A:0x1001) is plugged in,
  which also grants USB permission. DTR/RTS are left asserted, the idle state
  pyserial uses, so the board does not reset.
- APK built for arm64 only (`abiFilters`): 28.8 MB instead of 84 MB. The
  emulator is arm64 on Apple silicon, so it still runs there.
- Why: the battery is not charged yet, and a cable makes the phone both power
  source and screen. Temporary testing step; Bluetooth remains the product path.

**Tested:** builds; runs on the emulator (no crash, `usb` button in debug).
Installed on Raul's Pixel 11 Pro (Android 17) over adb: the app's **Bluetooth
path works on a real phone** against the board (`INFO,phygital,0.3,1,517`,
DEV/LOC/STATUS streaming, "paired"), with `pm grant` for the two Bluetooth
permissions.
**Not tested:** the cable itself with the board on the phone: next step. First check on a phone: the attach prompt appears, `INFO` arrives, heat
at 2 fps, and the board is not reset by the DTR/RTS state.

## 2026-11-07 · Raul · `main` · tech report

`docs/TECH_REPORT.md` (and a shared Claude doc with the same content): each
sense and its rules, the formulas (RSSI smoothing, bar, R rule steps, model
preprocessing and thresholds, noisy-OR, distance model), the fusion model and
what runs where, bench results to date, and a 12-item test plan with pass
criteria. No code change.

## 2026-11-07 · Raul · `main` · locator: favour the target's Wi-Fi channel

- `Phygital.ino`: `hopTask()` alternates between the target's channel and the
  normal 1–11 sweep once a Wi-Fi target has been heard (`Target.ch`, set in
  `noteTargetRssi`). Half the airtime goes to the locator, half to the scan.
  Why: with 120 ms per channel every 1.3 s, a client device that transmits in
  bursts (the TK camera on a hotspot) was heard by the device list (60 s
  memory) but almost never within the locator's 5 s window: 0 of 40 LOC
  samples in one 20 s stretch while `DEV` showed it 2 s old.
- Device names in `DEV`/`STATUS`/the locator page are no longer cut at 23
  characters (`name[33]`).

**Tested:** flashed; with the busiest access point as target (`TARGET,<bssid>`
over the bridge) the locator heard it in 39 of 42 samples over 20 s. The
camera went quiet during the test and this Mac is not on Wi-Fi, so the bursty
client case (the reason for the change) is **not yet measured**: next time the
camera is streaming, compare LOC heard-ratio with it as target.

## 2026-11-07 · Raul · `main` · flashed and tested on the board; address bug fixed

**Board test (XIAO ESP32-S3 on USB, MLX90640 attached, Raul's bench):**

- Flashed `Phygital.ino` (upload needs a retry after esptool's reset: the
  port drops for a few seconds, then comes back as `/dev/cu.usbmodem1101`).
- Serial: `HELLO` → `INFO,phygital,0.3,1,23`; `DEV`/`STATUS`/`LOC` every
  5 s / 1 s / 250 ms; AUTO picked the TK camera (−25 dBm). Real trackers in
  the room: an AirTag away (−92), several Find My items near (phones).
- **Bug fixed:** `TagScan::onResult` read `dev.getAddress().getNative()`, a
  pointer into a temporary: tracker addresses came out as palindromes
  (`DD:4D:12:12:4D:DD`) and a Bluetooth target could never match. The
  `BLEAddress` is now copied first. Present since 9ab8320, never seen because
  nothing had run on hardware.
- **BLE link from the Mac (bleak):** advertises as `Phygital` with the link
  service; connect → MTU 517; `INFO`, `DEV`, `STATUS`, `LOC` lines; thermal
  34 frames in 18 s (1.9 fps, 4 chunks each, values 21–27 °C); `DET`,
  `PAGE,2`, `THERM,0` accepted. While connected the board still heard 17 of
  19 trackers and the camera within 10 s: scanning continues during a
  connection (the unverified assumption from the last entry holds).
- **App in the emulator via `bridge.py --port`:** real device list, real
  thermal at 2 fps, home counts. R/A did not fire on the camera at close
  range (known: it is a block, not a spot).
- App: the *around* list hides devices under weight 30 (generic chips, tags
  next to their owner) unless debug is on; with real traffic the list was a
  dozen "Find My item near" phones. Rebuilt and verified.

**Not tested:** the app's own BLE transport (no Android phone on the bench);
the hold-to-cycle button (not pressable remotely). Names in `DEV` lines are
cut at 23 characters (`Cand.name[24]`).

**Battery:** the firmware cannot read it (no divider to A0 yet); use the
XIAO's red charge LED.

## 2026-11-07 · Raul · `main` · app palette: white

`app/` theme switched from cream/rose to white paper, charcoal ink and grey
lines (`Theme.kt`: `Paper`, `Ink`, `Line`, `Faint`, `Soft`); coral `Alert` is
the only colour, used for alerts, the close-range locator number and the
"warmer" trend; mint for "paired"/ok. Cursive headings unchanged. Verified in
the emulator (home, around, locate). Raul's request, 2026-11-07.

## 2026-11-07 · Raul · `main` · phone pairing, locator for any device, app, fusion plan

**Pivot: the device works alone or paired with a phone app.**

- `Phygital.ino`
  - Locator follows **any target** (Wi-Fi transmitter or Bluetooth
    advertiser): both radios' callbacks update one `Target` (`noteTargetRssi`),
    fused RSSI = strongest fresh one, per-radio values shown as `W`/`B`.
    AUTO mode = top-ranked candidate; hold the button 0.7 s on LOCATOR to
    step through candidates; the phone sends `TARGET,<mac>`. `TARGET_MAC`,
    the per-channel target counters and the `[TARGET]` lines are gone.
  - Candidates (`candidatesReport()`): Wi-Fi vendor matches + Bluetooth
    trackers ranked by weight (`tagWeight()`: away 85, unknown 60, near 20)
    then RSSI, sent every 5 s as `DEV` lines; `STATUS` every 1 s, `LOC` every
    250 ms while a target is set (docs/PROTOCOL.md section A).
  - BLE phone link (`startLink()`): Nordic-UART-style service, text lines
    both ways on `6E400003`/`6E400002`, thermal frames as int16 chunks on
    `6E400004` after `THERM,1`. Commands from the phone go through a queue to
    loop context (`handleLine`), same parser as the serial commands. Button
    presses now count on release so a hold does not toggle the sound.
- `app/`: Android app (Kotlin, Compose, minSdk 26; light, cursive display
  font, minimal text). Screens home / around / locate / heat (+ debug). BLE
  transport and a TCP "bridge" transport for the emulator. Heat detectors on
  the phone: R rule ported (`Thermal.kt`), ADGFNet-Lite via ONNX Runtime
  (`assets/adgf.onnx`, MIT, committed), SPIRE via ONNX only in debug mode
  and only if `assets/spire.onnx` exists (not committed: no license; Raul's
  call 2026-11-07, internal testing only, must never ship). The phone answers
  the board with the same `DET` line the laptop sends.
- `thermal/export_onnx.py`: exports both models with upsampling and
  post-processing baked into the graph; verified against torch (max diff
  1e-7).
- `tools/bridge.py`: serial ↔ TCP relay; `--replay` plays a recording and
  fakes three devices so the app runs with no board.
- `docs/FUSION.md`: fusion plan (noisy-OR per entity, proposed weights to be
  fitted, entity linking across radios and thermal, locating with any mix of
  senses, and a "following you" design that uses the phone's own Bluetooth
  log and bonded-device list). `docs/HARDWARE.md`: parts inventory for
  enclosure design.
- Dev setup on Raul's Mac: Homebrew `openjdk@17`, `gradle`, Android
  command-line tools + SDK (platform 35, build-tools 35, emulator, ARM
  system image) in `~/Library/Android/sdk`, AVD `phygital` (Pixel 6, API 35).

**Tested:** sketch compiles (arduino-cli, core 3.3.11, 35% flash); not
flashed (no board connected), so the BLE link, the hold-to-cycle button and
the new locator page are **untested on hardware**. App built with Gradle 8.9 /
AGP 8.5.2 and run in the emulator (Pixel 6, API 35) against `bridge.py
--replay` of the 2026-11-03 close-up recording: all screens show the frames
and the fake devices at 2 fps; the phone's R rule fired on exactly the same
19 frames, pixels and contrasts as the laptop pipeline (frames 229, 271,
281–292, 346–359), and A never fired, as on the laptop. BLE path of the app
not tried (no board, no phone).

**Next person:** flash the sketch and pair a real Android phone (Android
12+); check the board keeps scanning for trackers while connected (NimBLE
observer + peripheral at the same time, not verified), that the MTU reaches
517 (INFO line shows it) and that thermal frames arrive at ~2 fps. If BLE
notifications drop, raise the delay in `bleSend()`/`bleSendThermal()`.

## 2026-11-06 · Raul · `main` · Bluetooth rules aligned between board and dashboard

**Same tracker rules on the board (`Phygital.ino`) and the dashboard
(`phygital/signatures.py`).** They had drifted apart.

- Dashboard, `match_ble()`:
  - **Bug fix:** the Apple status byte was read with `& 0x18` instead of
    AirGuard's `& 0x30 >> 4`, so separated **AirPods (0x30) were labelled
    AirTag** and other Apple devices (0x00) "Find My accessory". Now: 1 AirTag,
    2 accessory, 0 and 3 ignored.
  - Google Find Hub: Android phones (advertising flags `0x02`) are skipped, as
    on the board. Needs the new `flags` field below; older firmware sends none
    (`-1`) and behaves as before.
- Sensor node (`firmware/sensor_node/src/main.cpp`): `ble` lines now carry
  `flags` (advertising flags byte, `-1` if absent). `phygital/protocol.py`
  parses it; `docs/PROTOCOL.md` documents it.
- Board, `classifyTag()`:
  - SmartTag now needs AirGuard's check (first service-data byte `& 0xF8 ==
    0x10`), as on the dashboard; `FD5A` alone no longer counts.
  - Adopted the dashboard's leads: glasses company IDs (Meta `01AB`/`058E`,
    Luxottica `0D53`, Snap `03C2`) and an advertised name containing "tracki".
    Shown on the TRACKERS page with owner state `?`.

**Tested:** pytest 29 passed (new tests for the Apple status byte and Find Hub
phones). Board rules run on the laptop against 12 sample advertisements (AirTag,
AirPods, SmartTag good/bad, FD5A in UUID list, Find Hub phone, Meta,
Luxottica, Snap, Tracki name, unrelated name, Tile): all as expected.
`Phygital.ino` compiles (arduino-cli, core 3.3.11). Sensor node: `pio run -e
xiao_esp32s3` succeeds before and after the change (answers Aaron's request
below). Not flashed: no board connected.

**Next person:**
- `pio run` for the `xiao_esp32c6` env fails with `Unknown board ID
  'seeed_xiao_esp32c6'`: the pinned pioarduino 51.03.07 platform has no board
  file for it. This predates Aaron's change.
- Not built with the Arduino IDE/core 3.x after adding `flags` (NimBLE-Arduino
  isn't installed in Raul's Arduino libraries); `getAdvFlags()` exists in
  NimBLE-Arduino 2.x, so it should build.
- The glasses and Tracki rules are leads; confirm them with
  `tools/survey.py` on the bench.

## 2026-11-06 · Raul · `main` · earlier commits today (summary)

- `9ab8320` Bluetooth tracker scan in `Phygital.ino`: passive scan, AirGuard
  rules, TRACKERS page (4th), `[TAG]` serial lines, TAG ALERT on the heat page.
- `c461bc3` `CLAUDE.md` and a "What we use for what" table in the README.
- `86ced1f` Added the dashboard (`phygital/`), `firmware/sensor_node/`, tests
  and design docs to the repo; real device addresses in tests masked.
- `c6ccf58` Survey mode (`SURVEY,1`, `[ADV]`/`[DEV]` lines) and
  `tools/survey.py` for on/off tests; thermal camera optional (no halt, retried
  every 5 s, I2C probe before `mlx.begin()` because it allocates on every call).

## 2026-11-06 · Aaron · merged `fix/sensor-node-esp32-core3` into `main`

Merged on top of Raul's `c6ccf58` (survey mode, optional thermal camera); no
conflicts. **Raul: please run `pio run` in `firmware/sensor_node/` once** to
confirm the NimBLE 2.x change builds with PlatformIO (only the Arduino CLI build
was tested). The entry below has the details.

## 2026-11-06 · Aaron · `fix/sensor-node-esp32-core3`

**Sensor-node firmware runs on arduino-esp32 3.x (Arduino IDE), BLE included.**

- `firmware/sensor_node/src/main.cpp`
  - `wifiBegin()`: calls `esp_event_loop_create_default()` before
    `esp_wifi_init()`. Core 3.x no longer creates the default event loop, so the
    board logged `wifi:failed to post WiFi event=43` and reboot-looped.
  - BLE scan ported to NimBLE-Arduino 2.x: `NimBLEScanCallbacks` +
    `onResult(const NimBLEAdvertisedDevice*)`, `setScanCallbacks()`,
    `setMaxResults(0)` (stream, don't store), `start(0, false)`. Same behaviour
    as before: passive scan, every advertisement reported, same JSON `ble` line.
- `firmware/sensor_node/platformio.ini`: `NimBLE-Arduino@^2.3.0` (was `^1.4.2`).

**Why:** flashed from the Arduino IDE (core 3.3.12), the old firmware crashed at
boot. After the event-loop fix it still crashed (`assert failed: xQueueGenericSend`
in the thermal task's I2C read, plus `block_locate_free` heap corruption). With
BLE disabled it ran fine, so NimBLE 1.4 is incompatible with core 3.x; 2.x fixes it.

**Tested:** Arduino CLI 3.3.12 on a XIAO ESP32-S3 + MLX90640. ~200 `ble`
messages/s plus `ap`, `tx`, `probe`, `dwell` and `ir` lines, no reboots. The
dashboard (`phygital serve --source serial:...`) shows live thermal and flags
Find My / Tile tags. **Not tested with PlatformIO**: please run `pio run` once.

**Build with the Arduino CLI** (copy `src/main.cpp` to `sensor_node/sensor_node.ino`):
`--fqbn esp32:esp32:XIAO_ESP32S3:CDCOnBoot=default,USBMode=hwcdc`, libraries
NimBLE-Arduino 2.x, Adafruit MLX90640, Adafruit DRV2605. If upload can't connect
because the board is crash-looping, hold B while plugging in USB.
