import asyncio

import numpy as np

from phygital.detectors.thermal import find_hotspots
from phygital.detectors.wifi import probe_periodicity
from phygital.engine import Engine, combine
from phygital.detectors import Evidence
from phygital.protocol import BleAdv, Dwell, WifiTx, encode_thermal, parse, parse_line
from phygital.signatures import OuiDb, match_ble
from phygital.simulate import (AIRTAG, CAMERA, GLASSES, PLUG, ROUTER, SIM_VENDORS, TRACKER,
                               Simulator)
from phygital.sources import Recorder, ReplaySource, SimSource


def adv(mfg="", svc=(), sd=None, name=""):
    return BleAdv(0, "aa:bb:cc:dd:ee:ff", -60, name, bytes.fromhex(mfg), list(svc), sd or {})


# ---------------------------------------------------------------- BLE
def test_airtag_separated():
    m = match_ble(adv("4c00" + "1219" + "10" + "00" * 22))
    assert [x.label for x in m] == ["AirTag (separated from owner)"]


def test_apple_nearby_info_is_not_a_tracker():
    assert match_ble(adv("4c00" + "1005" + "0b1c")) == []


def test_tile_samsung_google():
    assert match_ble(adv(svc=["feed"]))[0].label == "Tile tracker"
    assert match_ble(adv(sd={"fd5a": bytes([0x13, 0])}))[0].label == "Samsung SmartTag"
    assert match_ble(adv(sd={"fd5a": bytes([0x20])})) == []
    assert match_ble(adv(sd={"feaa": b"\x41"}))[0].category == "ble_tracker"
    assert match_ble(adv(sd={"feaa": b"\x10"})) == []  # Eddystone-URL beacon, not FMDN
    phone = adv(sd={"feaa": b"\x40"})
    phone.flags = 0x02
    assert match_ble(phone) == []  # Android phone on Find Hub, not a tag


def test_apple_status_byte_device_type():
    # status & 0x30 >> 4: 1 AirTag, 2 accessory, 3 AirPods and 0 other Apple devices ignored
    def find_my(status):
        return match_ble(adv("4c00" + "1219" + f"{status:02x}" + "00" * 22))
    assert find_my(0x10)[0].label.startswith("AirTag")
    assert find_my(0x20)[0].label.startswith("Apple Find My accessory")
    assert find_my(0x30) == []  # separated AirPods used to be labelled AirTag
    assert find_my(0x00) == []


def test_glasses_company_ids():
    assert match_ble(adv("530d0102"))[0].category == "smart_glasses"
    assert match_ble(adv("ab01"))[0].category == "smart_glasses"


def test_protocol_ble_uuid_normalization():
    obj = {"t": "ble", "mac": "AA:BB:CC:DD:EE:FF", "rssi": -50,
           "svc": ["0000feed-0000-1000-8000-00805f9b34fb"], "sd": {"0xfd5a": "10"}}
    ev = parse(obj, 1.0)
    assert ev.svc == ["feed"] and ev.sd == {"fd5a": b"\x10"} and ev.mac == "aa:bb:cc:dd:ee:ff"


# ---------------------------------------------------------------- WiFi
def _feed(engine, mac, kbps, seconds, ch=6, frame=1100, move_boost=None):
    t = engine.now
    for i in range(int(seconds * 4)):
        ts = t + i * 0.25
        k = kbps
        if move_boost:
            mt = engine.wifi.active_motion_test(ts)
            if mt and mt.phase_at(ts) == "move":
                k *= move_boost
        b = int(k * 250)
        engine.ingest(WifiTx(ts, mac, "a0:00:00:00:00:01", ch, 0.25, b, b // frame + 1, -50))
        engine.ingest(Dwell(ts, ch, 0.25))


def test_streaming_uplink_flags_camera():
    e = Engine(OuiDb(), learned=[])
    _feed(e, "b0:00:00:00:00:01", 40, 30)
    f = e.findings()
    assert f and f[0].category == "camera" and f[0].confidence >= 0.3


def test_light_iot_traffic_not_flagged():
    e = Engine(OuiDb(), learned=[])
    _feed(e, "b0:00:00:00:00:01", 0.5, 30, frame=120)
    assert e.findings() == []


def test_motion_correlation():
    e = Engine(OuiDb(), learned=[])
    _feed(e, "b0:00:00:00:00:01", 30, 10)
    e.start_motion_test("b0:00:00:00:00:01", still_s=5, move_s=5, cycles=3)
    assert e.outbox[-1] == "lock 6"
    _feed(e, "b0:00:00:00:00:01", 30, 31, move_boost=2.0)
    res = e.wifi.motion_results["b0:00:00:00:00:01"]
    assert res["r"] > 0.5 and res["ratio"] > 1.5
    assert e.findings()[0].confidence > 0.9
    assert e.outbox[-1] == "hop"  # auto-lock released after the test


def test_motion_test_negative_for_unrelated_stream():
    e = Engine(OuiDb(), learned=[])
    _feed(e, "b0:00:00:00:00:01", 30, 10)
    e.start_motion_test("b0:00:00:00:00:01", still_s=5, move_s=5, cycles=3)
    _feed(e, "b0:00:00:00:00:01", 30, 31)  # does not react
    assert e.wifi.motion_results["b0:00:00:00:00:01"]["r"] < 0.3


def test_probe_periodicity():
    regular = [b + d for b in range(0, 600, 60) for d in (0, 0.2, 0.4)]
    assert probe_periodicity(regular)["period"] == 60
    rng = np.random.default_rng(0)
    irregular = sorted(rng.uniform(0, 600, 12))
    assert probe_periodicity(list(irregular)) is None


# ---------------------------------------------------------------- thermal
def test_thermal_hotspot_classes():
    t = np.full((24, 32), 22.0)
    t[5, 5] = 30  # pinhole module
    t[10:24, 15:22] = 33  # person
    amb, hs = find_hotspots(t)
    kinds = sorted(h.kind for h in hs)
    assert kinds == ["compact", "large"]
    compact = next(h for h in hs if h.kind == "compact")
    assert (compact.x, compact.y) == (5, 5)


def test_thermal_roundtrip():
    t = np.random.default_rng(1).normal(25, 2, (24, 32)).astype(np.float32)
    ev = parse(encode_thermal(t), 0.0)
    assert np.allclose(ev.temps, t, atol=0.006)


# ---------------------------------------------------------------- fusion
def test_combine_counts_each_source_once():
    cat, c = combine([Evidence("camera", "a", 0.5, "x"), Evidence("camera", "b", 0.5, "x"),
                      Evidence("camera", "c", 0.5, "y")])
    assert cat == "camera" and abs(c - 0.75) < 1e-9


# ---------------------------------------------------------------- end to end
def run_sim(seconds, motion=False, seed=7):
    e = Engine(OuiDb(), learned=[])
    sim = Simulator(engine=e, seed=seed)

    async def go():
        for dur in ([seconds, seconds + 65] if motion else [seconds]):
            if dur != seconds:
                e.start_motion_test()
            async for obj, ev in SimSource(sim, speed=0, duration=dur).events():
                if ev:
                    e.ingest(ev)
                while e.outbox:
                    sim.command(e.outbox.pop(0))

    asyncio.run(go())
    return e


def test_sim_sweep_finds_everything():
    e = run_sim(80)
    by_mac = {f.mac: f for f in e.findings()}
    assert by_mac[CAMERA].category == "camera"
    assert by_mac[AIRTAG].category == "ble_tracker"
    assert by_mac[GLASSES].category == "smart_glasses"
    assert ROUTER not in by_mac and PLUG not in by_mac  # no false positives
    assert e.verdict(e.findings()) == "detected"


def test_sim_gps_tracker_after_four_scans():
    e = run_sim(260)
    by_mac = {f.mac: f for f in e.findings()}
    assert by_mac[TRACKER].category == "gps_tracker"


def test_sim_motion_test_confirms_camera():
    e = run_sim(40, motion=True)
    cam = next(f for f in e.findings() if f.mac == CAMERA)
    assert any(ev.source == "motion-test" and ev.weight == 0.9 for ev in cam.evidence)
    assert cam.confidence > 0.95


def test_record_and_replay(tmp_path):
    e = Engine(OuiDb(), learned=[])
    sim = Simulator(engine=e)
    rec = Recorder(tmp_path)

    async def go():
        async for obj, ev in SimSource(sim, speed=0, duration=20).events():
            rec.write(obj, obj["ts"])
            if ev:
                e.ingest(ev)

    asyncio.run(go())
    rec.close()
    e2 = Engine(OuiDb(), learned=[])
    for prefix, vendor in SIM_VENDORS.items():
        e2.oui.add(prefix, vendor)

    async def replay():
        async for obj, ev in ReplaySource(rec.path, speed=0).events():
            if ev:
                e2.ingest(ev)

    asyncio.run(replay())
    assert e2.counts == e.counts
    assert {f.key for f in e2.findings()} == {f.key for f in e.findings()}


def test_parse_line_ignores_boot_noise():
    assert parse_line("ESP-ROM:esp32s3-20210327", 0) is None
    assert parse_line("{broken", 0) is None


# ---------------------------------------------------------------- footprints / debug
def test_footprints_attached_and_consistent():
    e = run_sim(80)
    by_mac = {f.mac: f for f in e.findings()}
    tag = by_mac[AIRTAG]
    assert tag.profile["id"] == "airtag" and tag.profile["thermal"] == "cold"
    assert all(r["match"] is not False for r in tag.footprint)
    cam = by_mac[CAMERA]
    assert cam.profile["thermal"] == "hot"
    assert next(r for r in cam.footprint if r["modality"] == "wifi")["match"] is True


def test_debug_health_checks_pass_on_sim():
    e = run_sim(30)
    checks = {c["name"]: c["status"] for c in e.debug()["checks"]}
    assert checks["WiFi sniffer"] == checks["BLE scanner"] == checks["Thermal camera"] == "ok"
    assert checks["Channel hopping"] == "ok"


# ---------------------------------------------------------------- find mode (hot/cold)
from phygital.finder import distance_m, heat, level


def test_distance_and_levels():
    assert abs(distance_m(-60, -60) - 1.0) < 1e-9
    assert distance_m(-85, -60) == 10.0
    assert level(0.3) == "burning" and level(2) == "warm" and level(20) == "cold"
    assert heat(0.3) == 1.0 and heat(10) == 0.0


def _run_find(key_mac, radio, seconds=60):
    e = Engine(OuiDb(), learned=[])
    sim = Simulator(engine=e, seed=3)
    cmds = []

    async def go(dur):
        async for obj, ev in SimSource(sim, speed=0, duration=dur).events():
            if ev:
                e.ingest(ev)
            while e.outbox:
                c = e.pop_command()
                cmds.append(c)
                sim.command(c)

    asyncio.run(go(30))
    e.track(f"{radio}:{key_mac}")
    start = e.finder.state(e)
    asyncio.run(go(30 + seconds))
    return e, start, e.finder.state(e), cmds


def test_find_airtag_gets_hot():
    e, start, end, cmds = _run_find(AIRTAG, "ble")
    assert end["distance_m"] < start["distance_m"]
    assert end["level"] in ("burning", "hot")
    assert any(c.startswith("haptic") for c in cmds)


def test_find_wifi_camera_locks_channel():
    e, start, end, cmds = _run_find(CAMERA, "wifi")
    assert "lock 6" in cmds and e.locked_ch == 6
    assert end["level"] in ("burning", "hot")
    e.untrack()
    assert e.locked_ch is None and e.outbox[-1] == "hop"


# ---------------------------------------------------------------- known devices / vendors
from phygital.known_devices import known_device, placeholder_mac
from phygital.protocol import WifiAp
from phygital.signatures import vendor_rule

BENCH_CAM = "00:00:00:13:4a:ae"  # TK mini camera, bench test 2026-11-02


def bench_cam_session(e, mac, seconds=60):
    """The bench camera's footprint: beacons on ch 1 plus small keep-alives (~7 frames/s, ~90 B)."""
    for i in range(int(seconds / 0.25)):
        ts = 1000 + i * 0.25
        if i % 4 == 0:
            e.ingest(WifiAp(ts, mac, "", 1, -43))
        e.ingest(WifiTx(ts, mac, "ff:ff:ff:ff:ff:ff", 1, 0.25, 150, 2, -43))
        e.ingest(Dwell(ts, 1, 0.25))


def test_placeholder_prefix():
    assert placeholder_mac(BENCH_CAM)[1] == 0.45
    assert placeholder_mac("00:00:00:00:00:00") is None  # malformed frame, not a device
    assert placeholder_mac("aa:bb:cc:01:02:03")  # checked before the randomized bit
    assert placeholder_mac("7c:9e:bd:00:00:01") is None  # Espressif, real
    assert OuiDb().vendor(BENCH_CAM) == "(placeholder address)"  # not "XEROX CORPORATION"


def test_known_bench_camera_detected_by_name():
    e = Engine(OuiDb(), learned=[])
    bench_cam_session(e, BENCH_CAM)
    f = next(f for f in e.findings() if f.mac == BENCH_CAM)
    assert f.title == known_device(BENCH_CAM).label
    assert f.category == "camera" and f.confidence >= 0.95
    assert {"known device", "mac-pattern"} <= {ev.source for ev in f.evidence}


def test_unknown_placeholder_device_is_possible_camera():
    e = Engine(OuiDb(), learned=[])
    other = "00:00:00:aa:bb:cc"  # same no-name pattern, not on the known list
    bench_cam_session(e, other)
    f = next(f for f in e.findings() if f.mac == other)
    assert f.category == "camera" and 0.3 <= f.confidence < 0.6  # listed as possible


def test_cam_off_baseline_flags_nothing():
    """Devices from the Cam off recording: none should be reported."""
    e = Engine(OuiDb(), learned=[])
    for i in range(240):
        ts = 1000 + i * 0.5
        if i % 10 == 0:
            e.ingest(WifiTx(ts, "02:dd:e2:00:00:01", "a0:00:00:00:00:01", 6, 0.25, 40, 1, -92))
            e.ingest(WifiTx(ts, "3c:84:6a:00:00:02", "a0:00:00:00:00:01", 11, 0.25, 60, 1, -42))
        e.ingest(Dwell(ts, 6, 0.25))
    assert e.findings() == []


def test_vendor_rules():
    assert vendor_rule("Hangzhou Hikvision Digital Technology Co.,Ltd.")[:2] == ("camera brand", "camera")
    assert vendor_rule("AltoBeam Inc.")[0] == "camera chip"
    assert vendor_rule("Queclink Wireless Solutions Co., Ltd.")[1] == "gps_tracker"
    assert vendor_rule("Quectel Wireless Solutions Co.,Ltd.")[0] == "cellular module"
    assert vendor_rule("Meta Platforms, Inc.")[1] == "smart_glasses"
    assert vendor_rule("Espressif Inc.")[2] == 0.15
    assert vendor_rule("INGENICO TERMINALS SAS") is None  # payment terminals, not Ingenic
    assert vendor_rule("Sage Electronic Engineering LLC") is None  # not Ring LLC
    assert vendor_rule("Apple, Inc.") is None
