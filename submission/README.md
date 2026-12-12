# Final submission package (STU 1231 · Project 3 · Sec4 · Iris)

One folder per item in the Canvas protocol. The code does **not** move: it stays where it builds,
and `make_archive.sh` copies a clean snapshot into the 07 zip. Deadline on the protocol: 11 Dec 2026, 11:59 PM EST.

Every uploaded file is named `STU1231_F26_P3_Sec4_Iris_<NN>_<Deliverable>.<ext>`.

| Folder | Deliverable | Status (12 Dec) |
|---|---|---|
| `01_ProjectBrief/` | 1–2 page PDF: abstract, hero, pathway **Endpoint**, links | **done** (1 page, from the team Google Doc) |
| `02_Presentation/` | final deck as PDF, videos replaced by stills | to do (export from Figma) |
| `03_Video/` | 1.5–3 min film, MP4 | **done** (final landscape film committed) |
| `04_VisualSheet/` | 4–8 page visual portfolio | to do |
| `05_EmpiricalSummary/` | 4-page results PDF | **done** (draft for team review) |
| `06_WebWalkthrough/` | 60–90 s screen recording of iris-phygital.vercel.app | **added** (46.45 s source; duration/resolution differ from specification) |
| `07_Archive/` | technical appendix, six subfolders, built into one zip | folders + build script; content in progress |

Each folder's README says what goes in it and where the material already is in the repo.

The [BOM and reimbursement index](07_Archive/06_BOM/README.md) links the submitted expense
documents, purchase receipts and component inventory. The updated request totals $473.02.

The [electronics assembly folder](07_Archive/03_Electronics_Power/) contains the
Blender scene, GLB, render code, wiring CSV, six still views and two short animations;
[its README](07_Archive/03_Electronics_Power/README.md) records dimensions and wiring differences.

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

- The approved `03_Video/STU1231_F26_P3_Sec4_Iris_03_Video.mp4` and `06_WebWalkthrough/STU1231_F26_P3_Sec4_Iris_06_WebWalkthrough.mp4` are tracked in git. Other MP4, MOV and ZIP files stay out of git (`.gitignore`); share them in the team drive.
- No raw recordings or unmasked MAC addresses (`data/recordings/`, `data/surveys/`).
- No passwords, tokens or keys; the build script refuses to zip if it finds one.
- If your `.git/info/exclude` is a whitelist, add `!/submission/` to it.
