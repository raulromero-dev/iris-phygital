import Foundation
import Observation

// "My devices": addresses the user has marked as their own (Aaron, 2026-11-22).
// Port of app/…/Known.kt. App only, on purpose: the list lives in Application
// Support and is never sent to the board, because the Bluetooth link has no pairing
// yet and anyone could otherwise add their own tracker to the board's list and hide it.
// The board still hears and reports these devices; the app only moves them out of
// "Around you", out of the alert and out of the evidence log. They stay visible in
// the "Mine" list (never hidden silently), so a tracker someone added there by hand
// can still be seen.
// Trackers that change their address (AirTag, SmartTag, Find Hub tags: about every
// 15 min) cannot be remembered for good: the entry matches until the address
// rotates, then the tag shows up again (its owner state usually keeps it quiet while
// the owner's phone is near). Such entries are dropped after a day unheard.
struct Known: Codable, Equatable, Hashable {
    let mac: String; let radio: String; var label: String; let kind: String; let added: Int64; var lastSeen: Int64
    var rotates: Bool { Known.rotating(radio, kind) }
    var key: String { KnownDevices.key(mac, radio) }
    // tracker types whose Bluetooth address rotates (names come from the board's classifyTag())
    static func rotating(_ radio: String, _ kind: String) -> Bool {
        radio == "B" && ["airtag", "find my", "smarttag", "find hub"].contains { kind.lowercased().contains($0) }
    }
}

@Observable
final class KnownDevices {
    static let shared = KnownDevices()
    static let FORGET_MS: Int64 = 24 * 3600_000     // rotating tags: drop an entry not heard for a day

    var list: [Known] = []
    @ObservationIgnored private let url: URL

    static func key(_ mac: String, _ radio: String) -> String { (radio + mac).uppercased() }
    static func key(_ c: Cand) -> String { key(c.mac, String(c.radio)) }

    init() {
        url = privateDataDir().appendingPathComponent("known.json")   // kept out of backups (Log.swift)
        if let d = try? Data(contentsOf: url), let l = try? JSONDecoder().decode([Known].self, from: d) { list = l }
        prune()
    }

    func isKnown(_ c: Cand) -> Bool { list.contains { $0.key == Self.key(c) } }

    func add(_ c: Cand, label: String) {
        let now = nowMs()
        list.removeAll { $0.key == Self.key(c) }
        list.append(Known(mac: c.mac, radio: String(c.radio), label: label.isEmpty ? c.name : label, kind: c.name, added: now, lastSeen: now))
        save()
    }

    // by key, not by value: lastSeen changes every batch, so the copy a dialog holds
    // never equals the stored entry for long
    func rename(_ k: Known, _ label: String) {
        guard let i = list.firstIndex(where: { $0.key == k.key }) else { return }
        list[i].label = label.isEmpty ? k.kind : label; save()
    }

    func remove(_ k: Known) { list.removeAll { $0.key == k.key }; save() }

    // each DEV batch: refresh lastSeen so rotating entries are only forgotten once really gone
    func onBatch(_ cands: [Cand]) {
        let heard = Set(cands.map(Self.key))
        guard list.contains(where: { heard.contains($0.key) }) else { return }
        let now = nowMs()
        for i in list.indices where heard.contains(list[i].key) { list[i].lastSeen = now }
        save()
    }

    private func prune() {
        let now = nowMs()
        let keep = list.filter { !$0.rotates || now - $0.lastSeen < Self.FORGET_MS }
        if keep.count != list.count { list = keep; save() }
    }

    private func save() { if let d = try? JSONEncoder().encode(list) { try? d.write(to: url, options: .atomic) } }
}
