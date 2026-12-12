import CoreBluetooth
import Foundation
import Network

// One link to the board. Lines in both directions; thermal frames in.
// Port of app/…/Link.kt. The Android USB-C cable link has no iOS equivalent
// (iOS can't host a CDC-ACM serial device without MFi), so it's Bluetooth or the
// laptop bridge.
protocol Link: AnyObject {
    func connect()
    func disconnect()
    func send(_ line: String)
}

protocol LinkListener: AnyObject {
    func onState(_ s: LinkState)
    func onLine(_ line: String)
    func onFrame(_ frame: [Float])
}

// ---------------------------------------------------------------- BLE
// Nordic-UART style service on the board (Phygital.ino: startLink()).
let NUS_SERVICE = CBUUID(string: "6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
let NUS_RX = CBUUID(string: "6E400002-B5A3-F393-E0A9-E50E24DCCA9E")     // phone → board: command lines
let NUS_TX = CBUUID(string: "6E400003-B5A3-F393-E0A9-E50E24DCCA9E")     // board → phone: text lines (notify)
let THERM = CBUUID(string: "6E400004-B5A3-F393-E0A9-E50E24DCCA9E")      // board → phone: thermal chunks (notify)

// ---------------------------------------------------------------- which companion (2026-11-23)
// Several boards can be in range (the team has more than one), and they all advertise the
// same generic "Phygital": a board's own name (NAME) is deliberately not broadcast. So the
// user picks one once from a list (PairScreen in SweepScreens.swift), and the phone remembers
// it by CoreBluetooth's identifier for that board, plus the name it reported (INFO) after
// pairing, to show in the list and on Sweep/Profile while it is away.
// The identifier is per phone (iOS makes it up), so this stays on the phone. Same as Link.kt.
final class Companions {
    static let shared = Companions()
    private let d = UserDefaults.standard

    var chosen: UUID? {
        get { d.string(forKey: "companion").flatMap(UUID.init) }
        set { d.set(newValue?.uuidString, forKey: "companion") }
    }

    func name(_ id: UUID) -> String? {
        let n = (d.dictionary(forKey: "companionNames") as? [String: String])?[id.uuidString] ?? ""
        return n.isEmpty ? nil : n
    }

    func setName(_ id: UUID, _ n: String) {
        var m = d.dictionary(forKey: "companionNames") as? [String: String] ?? [:]
        m[id.uuidString] = n
        d.set(m, forKey: "companionNames")
    }
}

/// Lists the companions advertising nearby, for the picker. Its own short-lived central:
/// started when the picker opens, stopped when it closes (BleLink is stopped first, so a
/// board this phone was connected to advertises again and shows up too).
@Observable
final class BoardScanner: NSObject, CBCentralManagerDelegate {
    struct Found: Identifiable { let id: UUID; var rssi: Int; let first: Int64 }
    var found: [Found] = []
    @ObservationIgnored private var central: CBCentralManager?

    func start() { found = []; central = CBCentralManager(delegate: self, queue: nil) }
    func stop() { central?.stopScan(); central = nil }

    func centralManagerDidUpdateState(_ c: CBCentralManager) {
        // duplicates on: the signal keeps updating while the list is open
        if c.state == .poweredOn {
            c.scanForPeripherals(withServices: [NUS_SERVICE], options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
        }
    }

    func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
        let r = rssi.intValue
        guard r < 0 else { return }                  // 127 = "not available"
        if let i = found.firstIndex(where: { $0.id == p.identifier }) {
            // smoothed so the order doesn't jump with every advertisement
            found[i].rssi = (found[i].rssi * 3 + r) / 4
        } else {
            found.append(Found(id: p.identifier, rssi: r, first: nowMs()))
        }
    }
}

final class BleLink: NSObject, Link, CBCentralManagerDelegate, CBPeripheralDelegate {
    private weak var l: LinkListener?
    private let target: UUID                         // the companion the user picked (Companions.chosen)
    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var rx: CBCharacteristic?
    private var text = [UInt8]()
    private var pixels = [Float](repeating: 0, count: 768)
    private var seq = -1
    private var filled = 0
    private var hadFull = false   // one complete thermal frame seen on this link
    private var writes: [Data] = []
    private var wantScan = false
    private var announced = false
    // Auto-reconnect (2026-11-23): a dropped link (board rebooted, walked out of range) searches
    // for the same board again instead of going to "Not paired". Only when the user didn't stop
    // it, and not after 3 tries in a row that never got as far as the text lines (a failed or
    // cancelled pairing would otherwise reconnect and ask for a code forever).
    private var misses = 0
    private static let MAX_MISSES = 3

    init(listener: LinkListener, target: UUID) {
        l = listener
        self.target = target
        super.init()
        // queue nil = main: every callback lands on the main thread, where AppState lives
        central = CBCentralManager(delegate: self, queue: nil)
    }

    func connect() {
        l?.onState(.searching)
        wantScan = true
        misses = 0
        if central.state == .poweredOn { scan() }    // otherwise centralManagerDidUpdateState starts it
    }

    private func scan() {
        central.scanForPeripherals(withServices: [NUS_SERVICE], options: nil)
    }

    func disconnect() {
        wantScan = false
        if central.isScanning { central.stopScan() }
        if let p = peripheral { central.cancelPeripheralConnection(p) }
        reset()
        l?.onState(.off)
    }

    private func reset() {
        peripheral = nil; rx = nil; writes.removeAll(); text.removeAll(); announced = false; seq = -1; filled = 0; hadFull = false
    }

    // iOS negotiates the MTU on its own (usually 185+); the board reads it and sizes its
    // chunks to it. Our writes are split to what the link takes; the board joins them
    // until '\n' (Phygital.ino LinkRx::onWrite).
    func send(_ line: String) {
        guard let p = peripheral, rx != nil else { return }
        let data = Data((line + "\n").utf8)
        let per = max(20, p.maximumWriteValueLength(for: .withoutResponse))
        var off = 0
        while off < data.count { writes.append(data.subdata(in: off..<min(data.count, off + per))); off += per }
        pump()
    }

    private func pump() {
        guard let p = peripheral, let c = rx else { return }
        while !writes.isEmpty && p.canSendWriteWithoutResponse {
            p.writeValue(writes.removeFirst(), for: c, type: .withoutResponse)
        }
    }

    // ---- central
    func centralManagerDidUpdateState(_ c: CBCentralManager) {
        switch c.state {
        case .poweredOn: if wantScan && peripheral == nil { scan() }
        case .unknown, .resetting: break
        default: reset(); l?.onState(.off)          // off, unauthorized, unsupported (the simulator)
        }
    }

    func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
        // only the chosen board: another companion in range is someone else's (was: the first one heard)
        guard peripheral == nil, p.identifier == target else { return }
        c.stopScan()
        peripheral = p
        p.delegate = self
        c.connect(p, options: nil)
    }

    func centralManager(_ c: CBCentralManager, didConnect p: CBPeripheral) {
        p.discoverServices([NUS_SERVICE])
    }

    func centralManager(_ c: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) { dropped() }

    func centralManager(_ c: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) { dropped() }

    private func dropped() {
        misses = announced ? 0 : misses + 1
        reset()
        if wantScan && misses < BleLink.MAX_MISSES && central.state == .poweredOn {
            l?.onState(.searching); scan()
        } else {
            wantScan = false; l?.onState(.off)
        }
    }

    // ---- peripheral
    func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        for s in p.services ?? [] where s.uuid == NUS_SERVICE {
            p.discoverCharacteristics([NUS_RX, NUS_TX, THERM], for: s)
        }
    }

    func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor s: CBService, error: Error?) {
        for c in s.characteristics ?? [] {
            if c.uuid == NUS_RX { rx = c }
            if c.uuid == NUS_TX || c.uuid == THERM { p.setNotifyValue(true, for: c) }
        }
    }

    // Connected once the text lines are on (THERM may follow a moment later; frames repeat).
    func peripheral(_ p: CBPeripheral, didUpdateNotificationStateFor c: CBCharacteristic, error: Error?) {
        if c.uuid == NUS_TX && c.isNotifying && !announced {
            announced = true
            l?.onState(.connected)
            send("HELLO"); send("THERM,1")
        }
    }

    func peripheralIsReady(toSendWriteWithoutResponse p: CBPeripheral) { pump() }

    func peripheral(_ p: CBPeripheral, didUpdateValueFor c: CBCharacteristic, error: Error?) {
        guard let v = c.value else { return }
        if c.uuid == NUS_TX {
            for b in v {
                if b == 0x0A {
                    var s = String(decoding: text, as: UTF8.self)
                    if s.hasSuffix("\r") { s.removeLast() }
                    l?.onLine(s); text.removeAll(keepingCapacity: true)
                } else if text.count < 400 { text.append(b) }
            }
        } else if c.uuid == THERM && v.count >= 5 {
            // [seq][offset lo][offset hi][int16 LE centi-degrees ...]
            let b = [UInt8](v)
            let s = Int(b[0])
            let off = Int(b[1]) | (Int(b[2]) << 8)
            if s != seq { seq = s; filled = 0 }
            let n = (b.count - 3) / 2
            for i in 0..<n {
                let p = off + i
                if p < 768 { pixels[p] = Float(Int16(bitPattern: UInt16(b[3 + 2 * i]) | (UInt16(b[4 + 2 * i]) << 8))) / 100 }
            }
            filled += n
            // A dropped chunk used to lose the whole frame (and every frame, when the link
            // dropped one each time: 2026-12-04, Alpha + iPhone at MTU 517). Now the frame's
            // last chunk shows it if at least 3/4 arrived; the missing rows keep the previous
            // frame's values. Only after one complete frame, so a gap is never drawn as 0 °C.
            let last = off + n >= 768
            if filled >= 768 || (last && hadFull && filled >= 576) {
                if filled >= 768 { hadFull = true }
                l?.onFrame(pixels); filled = 0
            }
        }
    }
}

// ---------------------------------------------------------------- bridge
// Debug path: tools/bridge.py relays the board's USB serial over TCP, so the app in
// the simulator (which has no Bluetooth) sees the real board. The same text lines
// arrive; thermal comes as the serial FRAME line. `bridge.py --replay` fakes a board.
final class BridgeLink: Link {
    private weak var l: LinkListener?
    private let hostPort: String
    private var conn: NWConnection?
    private var buf = Data()

    init(hostPort: String, listener: LinkListener) { self.hostPort = hostPort; l = listener }

    func connect() {
        l?.onState(.searching)
        let parts = hostPort.split(separator: ":")
        let host = parts.first.map(String.init) ?? "127.0.0.1"
        let port = parts.count > 1 ? UInt16(parts[1]) ?? 8766 : 8766
        guard let nwPort = NWEndpoint.Port(rawValue: port) else { l?.onState(.off); return }
        let c = NWConnection(host: NWEndpoint.Host(host), port: nwPort, using: .tcp)
        conn = c
        c.stateUpdateHandler = { [weak self] st in
            guard let self else { return }
            switch st {
            case .ready:
                self.l?.onState(.connected)
                self.send("HELLO")
                self.receive()
            case .failed, .cancelled: self.l?.onState(.off)
            case .waiting: c.cancel()                  // refused / unreachable: give up like Android does
            default: break
            }
        }
        c.start(queue: .main)
    }

    private func receive() {
        conn?.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, done, err in
            guard let self else { return }
            if let data { self.buf.append(data); self.drain() }
            if done || err != nil { self.conn?.cancel(); return }
            self.receive()
        }
    }

    private func drain() {
        while let nl = buf.firstIndex(of: 0x0A) {
            var line = String(decoding: buf[buf.startIndex..<nl], as: UTF8.self)
            buf.removeSubrange(buf.startIndex...nl)
            if line.hasSuffix("\r") { line.removeLast() }
            if line.hasPrefix("FRAME,") {
                let v = line.dropFirst(6).split(separator: ",", omittingEmptySubsequences: false)
                if v.count == 768 { l?.onFrame(v.map { Float($0) ?? 0 }) }
            } else if !line.trimmingCharacters(in: .whitespaces).isEmpty { l?.onLine(line) }
        }
        if buf.count > 64_000 { buf.removeAll() }       // no newline in sight: not our protocol
    }

    func disconnect() {
        conn?.cancel(); conn = nil
        l?.onState(.off)
    }

    func send(_ line: String) {
        conn?.send(content: Data((line + "\n").utf8), completion: .contentProcessed { _ in })
    }
}
