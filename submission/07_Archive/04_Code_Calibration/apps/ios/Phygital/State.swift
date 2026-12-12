import Foundation
import Observation

// What the board tells us (docs/PROTOCOL.md, "Phone link"). Port of app/…/State.kt:
// same line parser, same batching of DEV lines. Everything here is touched on the
// main thread only (CoreBluetooth and the bridge both deliver there), so no locks.

struct Cand: Equatable, Hashable {
    let mac: String; let radio: Character; let rssi: Int; let weight: Int; let age: Int; let name: String
}
struct Loc: Equatable { let mac: String; let wifi: Int?; let ble: Int?; let fused: Int?; let label: String }
struct Status: Equatable {
    let page: Int; let sound: Bool; let thermal: Bool; let wifiAlert: Bool; let tagAlert: Bool
    let devTotal: Int; let cands: Int; let mode: String; let mac: String; let name: String
}
// heat: the one thermal verdict (0 nothing, 1 lead = one method holds a spot, 2 strong = two or more agree); r/a/s are its internals
struct Det { let r: Bool; let a: Bool; let s: Bool?; let x: Int; let y: Int; let dc: Float; let at: Int64; let heat: Int }
// INFO,phygital,<fw>,<thermal>,<mtu>,<link>,<name>: the companion's answer to HELLO.
// link "paired" (code required) or "dev" (open); name = the board's own name (NAME
// command), may be empty. Both added 2026-11-22; older firmware sends neither.
struct DeviceInfo { let fw: String; let thermal: Bool; let mtu: Int; var link = ""; var name = "" }

/// What the board accepts as a name (setBoardName() in Phygital.ino): printable ASCII,
/// no commas, 24 characters. Curly quotes from the iOS keyboard become straight ones.
func boardNameOf(_ v: String) -> String {
    let s = v.replacingOccurrences(of: "\u{2019}", with: "'").replacingOccurrences(of: "\u{2018}", with: "'")
        .replacingOccurrences(of: "\u{201C}", with: "\"").replacingOccurrences(of: "\u{201D}", with: "\"")
    let kept = String(String.UnicodeScalarView(s.unicodeScalars.filter { $0.value >= 0x20 && $0.value <= 0x7E && $0 != "," }))
    return String(kept.trimmingCharacters(in: .whitespaces).prefix(24))
}

// FEAT,<mac>,<ch>,<rssi>,<frames>,<bytes>,<nulls>,<big>,<dwells>,<windowMs>,<acks>,<bas> (2026-11-22):
// raw upload traffic of one busy transmitter in the board's last 5 s report window.
// Measurement only: the phone's place to compute traffic features (docs/FUSION.md,
// Task 2) instead of the board. Rates are per second of listening on that channel,
// because a hopping board hears any one channel only a fraction of the time.
struct Feat: Hashable {
    let mac: String; let ch: Int; let rssi: Int; let frames: Int; let bytes: Int; let nulls: Int
    let big: Int; let dwells: Int; let windowMs: Int
    var acks = 0; var bas = 0                                 // receipts addressed to it (its uploads, even Wi-Fi 6 ones)
    var receipts: Int { acks + bas }
    static let DWELL_S: Float = 0.12                          // DWELL_MS in Phygital.ino
    var listenS: Float { Float(dwells) * Feat.DWELL_S }       // seconds actually spent on ch
    func perS(_ n: Int) -> Float { listenS > 0 ? Float(n) / listenS : 0 }
}

// SOS,<source> (2026-12-05): the person asked for help on the board (the 911 pill on its touch
// screen, after the board's own Cancel / Call sheet). The board has no cellular radio, so the
// phone places the call or text (Sos in Discreet.swift). source = "touch" today; kept so a button
// press or another trigger can be told apart later.
struct SosAsk: Equatable { let source: String; let at: Int64 }

/// The number the board's 911 pill reaches: the setting's own number if one is set, else the
/// trusted contact's (Discreet). Only digits and +; "" when it has fewer than 3 digits, which the
/// app shows as "no number set". Never a built-in emergency number: Aaron tests with an ordinary
/// contact, and someone who wants 911 types it in (2026-12-05).
func sosNumberOf(own: String, contact: String) -> String {
    let n = (own.trimmingCharacters(in: .whitespaces).isEmpty ? contact : own).filter { $0.isNumber || $0 == "+" }
    return n.filter(\.isNumber).count >= 3 ? n : ""
}

enum LinkState { case off, searching, connected }

func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

/// Kotlin's split(',') keeps empty fields; so does this.
func fields(_ line: String) -> [String] { line.split(separator: ",", omittingEmptySubsequences: false).map(String.init) }

@Observable
final class AppState {
    static let shared = AppState()

    var link = LinkState.off
    var transport = "ble"                 // "ble" or "bridge" (iOS has no USB serial host, so no "usb")
    // Simulator → laptop is the same machine; on a phone use the laptop's LAN address
    // and start the bridge with --host 0.0.0.0 (it listens on localhost only by default).
    var bridgeHost = "127.0.0.1:8766"
    var debug = false
    var runSpire = false                  // debug only: SPIRE has no license
    var cands: [Cand] = []
    var feats: [Feat] = []                // last FEAT batch (Debug only for now)
    var loc: Loc?
    var status: Status?
    var frame: [Float]?
    /// What the Thermal card draws: the mean of the last two frames. The sensor's chess mode
    /// refreshes alternate pixels on alternate frames, so one frame shows a checkerboard (±0.4 °C,
    /// flipping sign each frame) plus ±0.5 °C noise; in a flat room the 6 °C ramp made that most of
    /// the picture (2026-12-04, Alpha). Two frames cancel the checkerboard. Display only: the heat
    /// detector keeps its own 1 s mean of `frame`.
    var shown: [Float]?
    var det: Det?
    var lines: [String] = []
    var info = ""
    var device: DeviceInfo?
    var fps: Float = 0
    var lastLineAt: Int64 = 0             // when the companion last said anything ("synced 2 s ago")
    var room = "This room"                // the user's name for where they are; goes into the log
    var toast: String?                    // iOS has no Toast: a short message over the tab bar
    var picking = false                   // the companion picker is open (Controller.pair / switchCompanion)
    var sos: SosAsk?                      // the board asked for help; the countdown is up until call/text/cancel
    /// Set by the Controller: a new SOS arrived (reply to the board, notify if the app is away).
    @ObservationIgnored var onSos: ((SosAsk) -> Void)?

    @ObservationIgnored private var pending: [Cand] = []
    @ObservationIgnored private var pendingFeat: [Feat] = []
    @ObservationIgnored private var lastBatch: Int64 = 0

    func onLine(_ line: String) {
        lines = Array((lines + [line]).suffix(60))
        lastLineAt = nowMs()
        let f = fields(line)
        switch f[0] {
        case "DEV" where f.count >= 7:
            pending.append(Cand(mac: f[1], radio: f[2].first ?? "?", rssi: Int(f[3]) ?? -100,
                                weight: Int(f[4]) ?? 0, age: Int(f[5]) ?? 0, name: f.dropFirst(6).joined(separator: ",")))
        case "FEAT" where f.count >= 10:
            let n = f[2...9].compactMap { Int($0) }
            if n.count == 8 {
                pendingFeat.append(Feat(mac: f[1], ch: n[0], rssi: n[1], frames: n[2], bytes: n[3], nulls: n[4], big: n[5], dwells: n[6], windowMs: n[7],
                                        acks: f.count > 10 ? Int(f[10]) ?? 0 : 0, bas: f.count > 11 ? Int(f[11]) ?? 0 : 0))
            }
        case "SEEN" where f.count >= 6:                        // follow check (Follow.swift)
            FollowCheck.shared.onSeen(mac: f[1], kind: f[3], rssi: Int(f[4]) ?? -100, name: f.dropFirst(5).joined(separator: ","))
        case "PLACE":
            FollowCheck.shared.onPlace(Array(f.dropFirst()))
        case "SWEEP": if f.count > 1 && f[1] == "DONE" { SweepRun.shared.onBoardDone() }   // sweep hand-over (Sweep.swift)
        case "CONFIRM": ConfirmRun.shared.onConfirm(f)        // "Confirm this camera" (Confirm.swift)
        case "WATCH": ConfirmRun.shared.onWatch(f)
        case "STATUS" where f.count >= 11:
            // FEAT lines come with the 5 s report, before this STATUS: publish them as one batch
            if !pendingFeat.isEmpty { feats = pendingFeat; pendingFeat.removeAll() }
            FollowCheck.shared.onBatch()                       // stop + sightings + rule, once a second
            // DEV lines come in a batch every 5 s, STATUS every 1 s: publish a batch
            // when one has arrived, and drop the list if the board stops sending them
            let now = nowMs()
            if !pending.isEmpty {
                cands = pending
                Walk.shared.onDevBatch(pending)                     // room map: coarse readings during a turn (Walk.swift)
                KnownDevices.shared.onBatch(pending)                // "My devices": keep lastSeen fresh (Known.swift)
                EvidenceLog.shared.note(cands, room: room)          // detection history (Log.swift)
                SweepRun.shared.onBatch(pending)                    // this sweep's devices (Sweep.swift, Draft 3)
                pending.removeAll(); lastBatch = now
            } else if now - lastBatch > 15000 { if !cands.isEmpty { cands = [] } }
            let s = Status(page: Int(f[1]) ?? 0, sound: f[2] == "1", thermal: f[3] == "1", wifiAlert: f[4] == "1", tagAlert: f[5] == "1",
                           devTotal: Int(f[6]) ?? 0, cands: Int(f[7]) ?? 0, mode: f[8], mac: f[9], name: f.dropFirst(10).joined(separator: ","))
            if s != status { status = s }
            SweepRun.shared.tick()                                  // the sweep's progress (Draft 3)
        case "LOC" where f.count >= 6:
            let l = Loc(mac: f[1], wifi: Int(f[2]), ble: Int(f[3]), fused: Int(f[4]), label: f[5])
            if l != loc { loc = l }
            // every LOC line, even one equal to the last: the room-map turn needs
            // each reading with the phone's heading at that moment
            Walk.shared.onLoc(nowMs(), l)
        // SOS,<source>: one ask at a time. A repeat while the countdown is up is ignored, so a
        // second tap on the board can't restart (and so delay) a countdown already running.
        case "SOS":
            if sos == nil {
                let a = SosAsk(source: f.count > 1 && !f[1].isEmpty ? f[1] : "?", at: nowMs())
                sos = a; onSos?(a)
            }
        case "INFO":
            info = line
            if f.count >= 5 {
                device = DeviceInfo(fw: f[2], thermal: f[3] == "1", mtu: Int(f[4]) ?? 0,
                                    link: f.count > 5 ? f[5] : "", name: f.dropFirst(6).joined(separator: ","))
            }
        default: break
        }
    }

    func clear() {
        cands = []; loc = nil; status = nil; frame = nil; shown = nil; det = nil; device = nil
        pending.removeAll(); pendingFeat.removeAll(); feats = []
    }
}
