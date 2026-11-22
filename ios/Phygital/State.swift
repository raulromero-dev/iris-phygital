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
// INFO,phygital,<fw>,<thermal>,<mtu>: the companion's answer to HELLO
struct DeviceInfo { let fw: String; let thermal: Bool; let mtu: Int }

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
    var loc: Loc?
    var status: Status?
    var frame: [Float]?
    var det: Det?
    var lines: [String] = []
    var info = ""
    var device: DeviceInfo?
    var fps: Float = 0
    var lastLineAt: Int64 = 0             // when the companion last said anything ("synced 2 s ago")
    var room = "This room"                // the user's name for where they are; goes into the log
    var sweepStep = 0                     // sweep guide position (manual: tap "next")
    var toast: String?                    // iOS has no Toast: a short message over the tab bar

    @ObservationIgnored private var pending: [Cand] = []
    @ObservationIgnored private var lastBatch: Int64 = 0

    func onLine(_ line: String) {
        lines = Array((lines + [line]).suffix(60))
        lastLineAt = nowMs()
        let f = fields(line)
        switch f[0] {
        case "DEV" where f.count >= 7:
            pending.append(Cand(mac: f[1], radio: f[2].first ?? "?", rssi: Int(f[3]) ?? -100,
                                weight: Int(f[4]) ?? 0, age: Int(f[5]) ?? 0, name: f.dropFirst(6).joined(separator: ",")))
        case "STATUS" where f.count >= 11:
            // DEV lines come in a batch every 5 s, STATUS every 1 s: publish a batch
            // when one has arrived, and drop the list if the board stops sending them
            let now = nowMs()
            if !pending.isEmpty {
                cands = pending
                Walk.shared.onDevBatch(pending)                     // room map: coarse readings during a turn (Walk.swift)
                KnownDevices.shared.onBatch(pending)                // "My devices": keep lastSeen fresh (Known.swift)
                EvidenceLog.shared.note(cands, room: room)          // detection history (Log.swift)
                pending.removeAll(); lastBatch = now
            } else if now - lastBatch > 15000 { if !cands.isEmpty { cands = [] } }
            let s = Status(page: Int(f[1]) ?? 0, sound: f[2] == "1", thermal: f[3] == "1", wifiAlert: f[4] == "1", tagAlert: f[5] == "1",
                           devTotal: Int(f[6]) ?? 0, cands: Int(f[7]) ?? 0, mode: f[8], mac: f[9], name: f.dropFirst(10).joined(separator: ","))
            if s != status { status = s }
        case "LOC" where f.count >= 6:
            let l = Loc(mac: f[1], wifi: Int(f[2]), ble: Int(f[3]), fused: Int(f[4]), label: f[5])
            if l != loc { loc = l }
            // every LOC line, even one equal to the last: the room-map turn needs
            // each reading with the phone's heading at that moment
            Walk.shared.onLoc(nowMs(), l)
        case "INFO":
            info = line
            if f.count >= 5 { device = DeviceInfo(fw: f[2], thermal: f[3] == "1", mtu: Int(f[4]) ?? 0) }
        default: break
        }
    }

    func clear() {
        cands = []; loc = nil; status = nil; frame = nil; det = nil; device = nil
        pending.removeAll()
    }
}
