#!/bin/sh
# Build STU1231_F26_P3_Sec4_Iris_07_Archive.zip from submission/07_Archive plus a clean snapshot of
# the code and the masked data.
#
# Why (2026-12-12): the protocol wants code, data and media in one zip with fixed subfolders, but the
# code has to stay where it builds (Arduino needs the sketch in a folder named Phygital; Gradle, iOS
# and Vercel use repo-relative paths). So the zip is assembled here instead of moving files.
# Only committed files go in (git archive), which keeps out spire.onnx, model weights, .venv,
# node_modules, .env files and the local-only recordings. A secret scan runs before zipping.
set -eu
ROOT=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$ROOT"
NAME=STU1231_F26_P3_Sec4_Iris_07_Archive
OUT=submission/out
STAGE=$OUT/$NAME
rm -rf "$STAGE" "$OUT/$NAME.zip"
mkdir -p "$STAGE"

# 0. The code copies in 04_Code_Calibration/{firmware,apps,logs} must match the committed code.
submission/sync_code_copies.sh --check

# 1. Hand-curated content of 07_Archive (README, media, CAD, schematic, BOM, code copies ...). The
#    placeholder README of each of the six folders is dropped; READMEs inside the code copies stay.
cp -R submission/07_Archive/. "$STAGE/"
find "$STAGE" -mindepth 2 -maxdepth 2 -name README.md -delete

# 2. Code snapshot of HEAD for everything not already in the copies (2026-12-12: the firmware, the two
#    apps and the dashboard now come from 04_Code_Calibration/{firmware,apps,logs}, step 1).
CODE=$STAGE/04_Code_Calibration
git archive HEAD README.md CHANGELOG.md pyproject.toml \
    thermal tools phygital tests experiments hardware-studio docs data/vendor_prefixes.csv \
  | tar -x -C "$CODE"
# Big media and the large design exports are elsewhere in the zip or not needed to run the code.
rm -rf "$CODE/docs/media"

# 3. Data: masked telemetry, masked thermal runs, interface clips.
DATA=$STAGE/05_Empirical_Data
mkdir -p "$DATA/clips"
git archive HEAD data/telemetry data/thermal_runs | tar -x -C "$DATA"
cp docs/media/*.mp4 "$DATA/clips/" 2>/dev/null || true

# 4. Secret scan: stop if anything looks like a key, token or Wi-Fi password.
if grep -rIlE "(sk-[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}|ghp_[A-Za-z0-9]{30,}|-----BEGIN [A-Z ]*PRIVATE KEY|(password|passwd|wifi_pass|api_key|secret)[\"' ]*[:=][\"' ]*[A-Za-z0-9!@#\$%^&*]{6,})" "$STAGE" >"$OUT/secret_hits.txt"; then
  echo "Possible secrets found, not zipping. Check $OUT/secret_hits.txt" >&2
  exit 1
fi
rm -f "$OUT/secret_hits.txt"

(cd "$OUT" && zip -qr "$NAME.zip" "$NAME" -x "*.DS_Store")
du -h "$OUT/$NAME.zip"
echo "Limit is 500 MB. Contents: $STAGE"
