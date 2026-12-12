#!/bin/sh
# Refresh the code copies in submission/07_Archive/04_Code_Calibration/ from the committed code.
#
# Why (2026-12-12): the archive's code section is split into firmware/, apps/ and logs/ (Raul's
# request), but the real code has to stay where it builds (Arduino, Gradle, Xcode and Vercel use
# repo-relative paths). So these folders are copies, never edited by hand: change the code in its
# usual place, commit, then run this script and commit the copies.
#
#   submission/sync_code_copies.sh           refresh the copies from HEAD
#   submission/sync_code_copies.sh --check   exit 1 if the committed copies differ from HEAD's code
#
# Only tracked files are copied (git archive), so spire.onnx, model weights, build output and the
# local recordings never land here.
set -eu
ROOT=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$ROOT"
DEST=submission/07_Archive/04_Code_Calibration

build() {  # build <dir>: write the three sections into <dir>
  d=$1
  mkdir -p "$d/firmware/Phygital" "$d/apps/android" "$d/apps/ios" "$d/logs"
  # firmware/Phygital: the board sketch (Arduino wants the folder named like the .ino)
  git archive HEAD Phygital.ino config.h vendor_prefixes.h tft_ui.h tft_fonts.h heat_rule.h | tar -x -C "$d/firmware/Phygital"
  # firmware/sensor_node: the PlatformIO sensor node
  git archive HEAD:firmware sensor_node | tar -x -C "$d/firmware"
  # apps: Iris for Android (app/) and iPhone (ios/)
  git archive HEAD:app | tar -x -C "$d/apps/android"
  git archive HEAD:ios | tar -x -C "$d/apps/ios"
  # logs: the dashboard behind iris-phygital.vercel.app, with the masked data it reads, laid out
  # like the repo so `node dashboard/build.mjs` works inside logs/
  git archive HEAD dashboard vercel.json data/telemetry data/thermal_runs | tar -x -C "$d/logs"
  # Why (2026-12-12): the Iris phone exports in data/telemetry hold neighbours' Wi-Fi and Bluetooth
  # addresses unmasked. The archive gets the masked copy that build_empirical_data.py writes to
  # 05_Empirical_Data/phone_log/ (taken from HEAD, so --check stays deterministic), and the
  # export's evidence PDF is left out (same addresses as plain text; the dashboard never reads it).
  for f in "$d"/logs/data/telemetry/*/iris-log-*.csv; do
    [ -e "$f" ] || continue
    masked=submission/07_Archive/05_Empirical_Data/phone_log/$(basename "$f")
    if ! git cat-file -e "HEAD:$masked" 2>/dev/null; then
      echo "no masked copy of $(basename "$f"): run submission/build_empirical_data.py and commit $masked" >&2
      exit 1
    fi
    git show "HEAD:$masked" > "$f"
  done
  rm -f "$d"/logs/data/telemetry/*/iris-evidence-*.pdf
}

if [ "${1:-}" = "--check" ]; then
  TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
  build "$TMP"
  for s in firmware apps logs; do
    # compare against the committed copies, not the working tree
    mkdir -p "$TMP/committed"
    git archive HEAD "$DEST/$s" 2>/dev/null | tar -x -C "$TMP/committed" || true
    if ! diff -rq "$TMP/$s" "$TMP/committed/$DEST/$s" >/dev/null 2>&1; then
      echo "04_Code_Calibration/$s is out of date: run submission/sync_code_copies.sh and commit" >&2
      exit 1
    fi
  done
  echo "code copies match HEAD"
  exit 0
fi

rm -rf "$DEST/firmware" "$DEST/apps" "$DEST/logs"
build "$DEST"
echo "copied into $DEST: firmware/ apps/ logs/ (commit them with: git add -f $DEST)"
