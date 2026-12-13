# Final submission package (STU 1231 · Project 3 · Sec4 · Iris)

One folder per item in the Canvas protocol. The code does **not** move: it stays where it builds,
and `make_archive.sh` copies a clean snapshot into the 07 zip. Deadline on the protocol: 11 Dec 2026, 11:59 PM EST.

Every uploaded file is named `STU1231_F26_P3_Sec4_Iris_<NN>_<Deliverable>.<ext>`.

| Folder | Deliverable | Status (12 Dec) |
|---|---|---|
| `01_ProjectBrief/` | 1–2 page PDF: abstract, hero, pathway **Endpoint**, links | **done** (1-page final PDF plus editable DOCX) |
| `02_Presentation/` | final deck as PDF, videos replaced by stills | **final PDF added** (55 slides) |
| `03_Video/` | 1.5–3 min film, MP4 | **done** (final landscape film committed) |
| `04_VisualSheet/` | 4–8 page visual portfolio | **added** (8 pages, 4.8 MB); no full-page dashboard views yet |
| `05_EmpiricalSummary/` | 4-page results PDF | **done** (draft for team review) |
| `06_WebWalkthrough/` | 60–90 s screen recording of iris-phygital.vercel.app | **added**, plus four additional UI clips; original 46.45 s source retained |
| `07_Archive/` | technical appendix, six subfolders, built into one zip | media, STEP assembly, electronics, code, data and BOM added; annotated mechanical drawing pending |

Each folder's README says what goes in it and where the material already is in the repo.

The [archive README](07_Archive/README.md) includes a copy of the main project overview,
build entry points and a map of the six archive folders. Its project links also work
when the archive is downloaded separately.

The [BOM and reimbursement index](07_Archive/06_BOM/README.md) links the submitted expense
documents, purchase receipts and component inventory. The updated request totals $473.02.

The [electronics assembly folder](07_Archive/03_Electronics_Power/) contains the
Blender scene, GLB, render code, wiring CSV, six still views and two short animations;
[its README](07_Archive/03_Electronics_Power/README.md) records dimensions and wiring differences.
It also holds the [wiring schematic](07_Archive/03_Electronics_Power/Iris_Wiring_Schematic.pdf) and the
[power specification](07_Archive/03_Electronics_Power/Iris_Power_Specification.pdf) (estimated currents, not measured).

The December 12 downloads are organized as follows, preserving every supplied file's contents:

- [Final project brief PDF](01_ProjectBrief/STU1231_F26_P3_Sec4_Iris_01_ProjectBrief.pdf) and [editable DOCX](01_ProjectBrief/STU1231_F26_P3_Sec4_Iris_01_ProjectBrief.docx)
- [Final presentation PDF](02_Presentation/STU1231_F26_P3_Sec4_Iris_02_Presentation.pdf)
- [Additional pairing, sweeping, SOS and disguise-mode videos](06_WebWalkthrough/README.md#additional-interface-walkthroughs)
- [Looks-like commercial Rhino model](07_Archive/02_CAD_Enclosure/iris_lookslike_commercial.3dm)
- [Works-like STEP assembly](07_Archive/02_CAD_Enclosure/STU1231_F26_P3_Sec4_Iris_WorksLike_Assembly.step)
- [Eleven product photographs and concept images](07_Archive/01_Media_HiRes/README.md),
  grouped by works-like and looks-like, using the submission filename prefix
- [Supporting interface clips](07_Archive/05_Empirical_Data/README.md#interface-clips),
  stored with empirical data as the protocol specifies; duplicate downloads are omitted

The project brief DOCX now matches the latest team download, with a regenerated one-page
submission PDF. The main film and dashboard walkthrough retain their existing filenames and bytes.

## Build the 07 zip

    submission/make_archive.sh

It writes `submission/out/STU1231_F26_P3_Sec4_Iris_07_Archive.zip` (ignored by git), with
the files in `07_Archive/` plus a code snapshot of the current commit and the masked data.
Commit your changes first: the snapshot takes committed files only.

`07_Archive/04_Code_Calibration/` holds committed copies of the code in three sections:
`firmware/`, `apps/` (Android, iOS) and `logs/` (the dashboard behind iris-phygital.vercel.app).
After changing that code, refresh them with `submission/sync_code_copies.sh` and commit; the zip
build stops if they are out of date.

## Rules for this folder

- The approved main film, data walkthrough, four additional UI walkthroughs and two electronics animations are tracked in git. Other MP4, MOV and ZIP files stay out of git (`.gitignore`); share them in the team drive.
- No raw recordings or unmasked MAC addresses (`data/recordings/`, `data/surveys/`).
- No passwords, tokens or keys; the build script refuses to zip if it finds one.
- If your `.git/info/exclude` is a whitelist, add `!/submission/` to it.
