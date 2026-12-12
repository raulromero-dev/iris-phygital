#!/usr/bin/env python3
"""Build submission/07_Archive/05_Empirical_Data from the local 2026-11-30 bench recordings.

Why (2026-12-12): the archive needs a cleaned, labelled dataset, and the protocol says to synthesize,
not dump. The raw recordings (data/recordings/, local only) hold other people's device addresses, so
this script masks them before anything leaves Aaron's laptop. Run from the repo root:
    python3 -I submission/build_empirical_data.py

Masking rule: our own test devices keep their real address (ALLOW). Every other address becomes
<first 3 bytes>:<3 bytes of a salted hash>, written in lowercase so it can't be mistaken for a real
one. A fixed (globally administered) Wi-Fi address keeps its maker prefix; random Wi-Fi addresses and
every Bluetooth address get "rr:rr:rr".
The same device keeps the same pseudonym in every file, so rows still link up. The salt is in
data/recordings/.mask_salt (local only), so the pseudonyms can't be reversed from the archive.
Bluetooth payloads of devices that aren't ours are dropped (only their length is kept): an
advertisement can carry its own identifiers.
"""
import csv, hashlib, re, secrets, shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "data/recordings"
DAY = SRC / "2026-11-30"
OUT = ROOT / "submission/07_Archive/05_Empirical_Data"
ALLOW = {  # our own test devices (bench cameras, borrowed glasses, Aaron's phone)
    "00:00:00:13:4A:AE": "TK mini spy camera",
    "3C:A0:70:2D:C3:EE": "Blink Mini 2K+",
    "56:83:7B:20:02:BD": "Meta Ray-Ban (borrowed), rotating address",
    "45:41:1B:31:FA:6B": "Meta Ray-Ban (borrowed), earlier address",
    "E2:FC:C8:70:28:C9": "Aaron's iPhone (fixed private address)",
}
MAC = re.compile(r"\b([0-9A-Fa-f]{2})(:[0-9A-Fa-f]{2}){5}\b")
salt_file = SRC / ".mask_salt"
if not salt_file.exists():
    salt_file.write_text(secrets.token_hex(16))
SALT = salt_file.read_text().strip()


# Bluetooth addresses are random by design, so none of their bytes name a maker: mask them fully.
# Collected from the logs' Bluetooth lines ([TAG], DEV/SEEN/LOC with radio B) and the surveys' ble rows.
BLE = set()
for p in DAY.glob("*/board.log"):
    for l in p.read_text(errors="ignore").splitlines():
        if "[TAG]" in l or ",B," in l or "[ADV]" in l:
            BLE.update(x.group(0).upper() for x in MAC.finditer(l))
for p in DAY.glob("glasses_*.csv"):
    for r in csv.DictReader(open(p)):
        if r["radio"] == "ble":
            BLE.add(r["mac"].upper())


def mask(m):
    mac = m.group(0).upper()
    if mac in ALLOW:
        return mac
    h = hashlib.sha256((SALT + mac).encode()).hexdigest()
    first = int(mac[:2], 16)
    prefix = "rr:rr:rr" if (first & 0x02 or mac in BLE) else mac[:8].lower()
    return f"{prefix}:{h[0:2]}:{h[2:4]}:{h[4:6]}"


def scrub(text):
    return MAC.sub(mask, text)


def hms(s):
    return int(s[0:2]) * 3600 + int(s[3:5]) * 60 + int(s[6:8])


if OUT.exists():
    for p in OUT.iterdir():
        if p.name not in ("README.md", "DATASET.md"):
            shutil.rmtree(p) if p.is_dir() else p.unlink()
OUT.mkdir(parents=True, exist_ok=True)

# 1. Run sheet ------------------------------------------------------------------------------------
# Two TK idle rows have an unquoted comma inside the state ("idle (connected, app closed)"), which
# shifts every later field by one: join fields 4 and 5 back together for any 15-field row.
raw = list(csv.reader(open(SRC / "runs.csv")))
head = raw[0]
runs = []
for r in raw[1:]:
    if len(r) == len(head) + 1:
        r = r[:4] + [r[4] + "," + r[5]] + r[6:]
    assert len(r) == len(head), r[:2]
    runs.append(dict(zip(head, r)))
with open(OUT / "runs.csv", "w", newline="") as f:
    w = csv.DictWriter(f, fieldnames=list(runs[0].keys()))
    w.writeheader()
    for r in runs:
        w.writerow({k: scrub(v or "") for k, v in r.items()})

# 2. Masked board logs (labelled by runs.csv) -----------------------------------------------------
(OUT / "board_logs").mkdir()
for d in sorted(p for p in DAY.iterdir() if p.is_dir()):
    (OUT / "board_logs" / f"{d.name}.log").write_text(scrub((d / "board.log").read_text(errors="ignore")))

# 3. Tidy per-report table: one row per run x 5 s report, about the run's target device ----------
target_of = {}
for r in runs:
    m = MAC.search(r["mac"] or "")
    if r["run"].endswith(".csv") or not m:
        continue
    target_of[r["run"].split("/")[1]] = (m.group(0).upper(), r)

rep_rows, feat_rows = [], []
for run, (mac, meta) in sorted(target_of.items()):
    lines = (DAY / run / "board.log").read_text(errors="ignore").splitlines()
    t0 = hms(lines[0])
    reps, cur = [], None  # one row per report; lines after a header belong to it (two reports can share a second)
    for l in lines:
        t = l[:8]
        if "--- WiFi ---" in l:
            m = re.search(r"networks: (\d+).*streaming near: (\d+)\s+devices: (\d+)\s+vendor matches: (\d+)", l)
            cur = dict(run=run, block=meta["block"], device=meta["device"], state=meta["state"],
                       distance_m=meta["distance_m"], t_s=hms(t) - t0, target=mac,
                       wifi_devices=m[3], vendor_matches=m[4], streaming_devices=m[2],
                       listed=0, weight="", rssi_dbm="", kB_per_5s="", streaming_flag=0,
                       bt_trackers="", bt_away_or_unknown="")
            reps.append(cur)
        elif "--- Bluetooth ---" in l and cur:
            m = re.search(r"trackers: (\d+) \(away/unknown: (\d+)\)", l)
            if m: cur.update(bt_trackers=m[1], bt_away_or_unknown=m[2])
        elif cur and mac in l.upper():
            row = cur
            if "[VENDOR]" in l:
                m = re.search(r"\]\s+\S+\s+([\d.]+).*?(-\d+) dBm", l)
                row.update(listed=1, weight=m[1], rssi_dbm=m[2])
            elif "[TAG]" in l:
                m = re.search(r"(-\d+) dBm", l)
                row.update(listed=1, weight="0.55" if "Meta" in l else "", rssi_dbm=m[1])
            elif "kB/5s" in l:
                m = re.search(r"([\d.]+) kB/5s", l)
                row.update(kB_per_5s=m[1], streaming_flag=int("STREAMING" in l))
        if l[10:].startswith("FEAT,") and mac in l.upper():
            f = l[10:].split(",")
            ch, rssi, fr, by, nul, big, dw, win, acks, bas = map(int, f[2:12])
            feat_rows.append(dict(run=run, t_s=hms(t) - t0, target=mac, channel=ch, rssi_dbm=rssi,
                                  frames=fr, bytes=by, null_frames=nul, big_frames=big, dwells=dw,
                                  window_ms=win, acks_to_it=acks, blockacks_to_it=bas,
                                  frames_per_s=round(fr / win * 1000, 2), kB_per_s=round(by / win, 2),
                                  receipts_per_s=round((acks + bas) / win * 1000, 1)))
    rep_rows += reps

for name, rows in (("reports.csv", rep_rows), ("wifi_features.csv", feat_rows)):
    with open(OUT / name, "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader(); w.writerows(rows)

# 4. Bluetooth tags in the baseline run (Fig. 2 of the Empirical Summary) -------------------------
tags = {}
for l in (DAY / "A_both_off_r1/board.log").read_text(errors="ignore").splitlines():
    m = re.match(r"\S+\s+\[TAG\] (\S+)\s+(.+?)\s+(-?\d+) dBm\s+seen (\S+)\s+(\d+) adv(.*?(<-- TRACKER))?", l)
    if m:
        kind = re.sub(r"\s+", " ", m[2]).strip()
        tags[m[1].upper()] = dict(address=scrub(m[1].upper()), kind=kind, last_rssi_dbm=m[3], seen_for=m[4],
                                  adverts=m[5], flagged=int(bool(m[7])))
with open(OUT / "bluetooth_tags_baseline.csv", "w", newline="") as f:
    w = csv.DictWriter(f, fieldnames=["address", "kind", "last_rssi_dbm", "seen_for", "adverts", "flagged"])
    w.writeheader(); w.writerows(sorted(tags.values(), key=lambda r: (-r["flagged"], r["kind"])))

# 5. Survey recordings (glasses on/off diff): masked, foreign payloads reduced to their length ----
(OUT / "surveys").mkdir()
for p in sorted(DAY.glob("glasses_*.csv")):
    rows = list(csv.DictReader(open(p)))
    with open(OUT / "surveys" / p.name, "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        for r in rows:
            ours = r["mac"].upper() in ALLOW or r["key"].startswith("co=01AB")
            if r["radio"] == "ble" and not ours:
                r["detail"] = f"payload {len(r['detail']) // 2} B (dropped)"
            w.writerow({k: scrub(v) for k, v in r.items()})


# 6. Iris phone log export (7 Dec): masked copy for the archive. The committed export in
#    data/telemetry/20261207/ is unmasked (the public dashboard shows it, Raul's call), so
#    make_archive.sh leaves that folder out and ships this copy instead; the evidence PDF prints the
#    same rows with addresses and can't be masked, so it stays out. Same pseudonyms as above; every
#    Bluetooth lead gets "rr:rr:rr".
(OUT / "phone_log").mkdir()
for p in sorted((ROOT / "data/telemetry/20261207").glob("iris-log-*.csv")):
    rows = list(csv.DictReader(open(p)))
    BLE.update(r["address"].upper() for r in rows if r["kind"] == "ble")
    with open(OUT / "phone_log" / p.name, "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        for r in rows:
            w.writerow({k: scrub(v) for k, v in r.items()})
    print(f"phone log {p.name}: {len(rows)} leads, {len({r['address'] for r in rows})} addresses")

print(f"runs {len(runs)}, logs {len(list((OUT / 'board_logs').iterdir()))}, reports {len(rep_rows)}, "
      f"wifi features {len(feat_rows)}, baseline tags {len(tags)} ({sum(t['flagged'] for t in tags.values())} flagged)")
