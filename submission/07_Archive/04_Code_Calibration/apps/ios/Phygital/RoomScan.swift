import ARKit
import RoomPlan
import SwiftUI

// LiDAR room map (iOS only, prototype 2026-11-22). Two things the step-counting walk can't do:
//  1. RoomPlan scans the room (~1 min) into walls, doors, windows and furniture boxes, in metres.
//  2. The same ARSession keeps running after the scan, so ARKit gives the phone's position
//     (a few cm) and heading in the scan's frame: spots land where you stood, no taps or step length.
// The board still does the measuring; the phone only says where it was. Nothing is recorded or
// sent: the camera feeds ARKit on the phone and the plan stays in memory (and in a saved walk).
// Pro iPhones only (LiDAR); other phones keep the sketch + step counting in Walk.swift.

/// A wall, door or window: a segment in map metres (x right, y down, origin at the room's top-left).
struct PlanSeg { let x1: Float, y1: Float, x2: Float, y2: Float }

/// A piece of furniture: its footprint corners and a plain name ("TV", "bed").
struct PlanObject { let label: String; let corners: [(Float, Float)]; let cx: Float; let cy: Float }

struct FloorPlan {
    let walls: [PlanSeg], doors: [PlanSeg], windows: [PlanSeg]
    let objects: [PlanObject]
    let w: Float, h: Float

    /// For the saved walk (Walk.toJson).
    var json: [String: Any] {
        func segs(_ s: [PlanSeg]) -> [[Double]] { s.map { [Double($0.x1), Double($0.y1), Double($0.x2), Double($0.y2)] } }
        return ["size_m": [Double(w), Double(h)], "walls": segs(walls), "doors": segs(doors), "windows": segs(windows),
                "objects": objects.map { ["label": $0.label, "corners": $0.corners.map { [Double($0.0), Double($0.1)] }] as [String: Any] }]
    }
}

/// ARKit world (metres, y up) → map: rotate so the longest wall runs left-right, then shift so
/// the room's box starts at (0, 0). Map y is world z after the rotation (down on the screen).
struct MapFrame {
    let c: Float, s: Float, minX: Float, minZ: Float
    func dir(_ x: Float, _ z: Float) -> (Float, Float) { (c * x + s * z, -s * x + c * z) }
    func map(_ x: Float, _ z: Float) -> (Float, Float) { let (rx, rz) = dir(x, z); return (rx - minX, rz - minZ) }
}

enum PlanBuilder {
    static func build(_ room: CapturedRoom) -> (FloorPlan, MapFrame)? {
        guard let longest = room.walls.max(by: { $0.dimensions.x < $1.dimensions.x }) else { return nil }
        // a surface's x axis runs along it; its width is dimensions.x
        func ends(_ t: simd_float4x4, _ width: Float) -> ((Float, Float), (Float, Float)) {
            let cx = t.columns.3.x, cz = t.columns.3.z, dx = t.columns.0.x * width / 2, dz = t.columns.0.z * width / 2
            return ((cx - dx, cz - dz), (cx + dx, cz + dz))
        }
        let theta = atan2(longest.transform.columns.0.z, longest.transform.columns.0.x)
        let rot = MapFrame(c: cos(theta), s: sin(theta), minX: 0, minZ: 0)
        let wallEnds = room.walls.map { ends($0.transform, $0.dimensions.x) }
        let pts = wallEnds.flatMap { [rot.dir($0.0.0, $0.0.1), rot.dir($0.1.0, $0.1.1)] }
        let minX = pts.map(\.0).min()!, maxX = pts.map(\.0).max()!
        let minZ = pts.map(\.1).min()!, maxZ = pts.map(\.1).max()!
        let f = MapFrame(c: rot.c, s: rot.s, minX: minX, minZ: minZ)
        func seg(_ e: ((Float, Float), (Float, Float))) -> PlanSeg {
            let a = f.map(e.0.0, e.0.1), b = f.map(e.1.0, e.1.1)
            return PlanSeg(x1: a.0, y1: a.1, x2: b.0, y2: b.1)
        }
        let objects: [PlanObject] = room.objects.map { o in
            let t = o.transform
            let cx = t.columns.3.x, cz = t.columns.3.z
            let ax = (t.columns.0.x * o.dimensions.x / 2, t.columns.0.z * o.dimensions.x / 2)
            let az = (t.columns.2.x * o.dimensions.z / 2, t.columns.2.z * o.dimensions.z / 2)
            let corners = [(-1, -1), (1, -1), (1, 1), (-1, 1)].map { (i, j) in
                f.map(cx + Float(i) * ax.0 + Float(j) * az.0, cz + Float(i) * ax.1 + Float(j) * az.1)
            }
            let c = f.map(cx, cz)
            return PlanObject(label: name(o.category), corners: corners, cx: c.0, cy: c.1)
        }
        let plan = FloorPlan(walls: wallEnds.map(seg),
                             doors: room.doors.map { seg(ends($0.transform, $0.dimensions.x)) },
                             windows: room.windows.map { seg(ends($0.transform, $0.dimensions.x)) },
                             objects: objects, w: maxX - minX, h: maxZ - minZ)
        return (plan, f)
    }

    /// Plain names for the verdict ("near the TV"). Cameras hide in TVs, shelves, bedside tables.
    static func name(_ c: CapturedRoom.Object.Category) -> String {
        switch c {
        case .storage: return "shelf or cabinet"
        case .television: return "TV"
        case .bed: return "bed"
        case .sofa: return "sofa"
        case .table: return "table"
        case .chair: return "chair"
        case .refrigerator: return "fridge"
        case .stove: return "stove"
        case .oven: return "oven"
        case .sink: return "sink"
        case .washerDryer: return "washer"
        case .toilet: return "toilet"
        case .bathtub: return "bathtub"
        case .dishwasher: return "dishwasher"
        case .fireplace: return "fireplace"
        case .stairs: return "stairs"
        @unknown default: return "furniture"
        }
    }
}

/// Owns the ARSession: RoomPlan scans with it, then it keeps tracking in the same frame and
/// feeds Walk ~15×/s (polling currentFrame, so RoomPlan keeps the session's delegate).
@Observable
final class ARTracker {
    static let shared = ARTracker()
    static var supported: Bool { RoomCaptureSession.isSupported }

    @ObservationIgnored let session = ARSession()
    var tracking = "off"                     // "good", "limited", "lost", "off": shown in the walk guide
    @ObservationIgnored private var frame: MapFrame?
    @ObservationIgnored private var timer: Timer?
    @ObservationIgnored private var last: Float?
    @ObservationIgnored private var unwrapped: Float = 0

    /// After a scan: the walk switches to the plan and tracking starts.
    func begin(_ plan: FloorPlan, _ f: MapFrame) {
        frame = f; last = nil
        Walk.shared.useAR(plan)
        resume()
    }

    /// Locate open: poll the session. Re-running without a reset keeps the world frame
    /// (ARKit relocalises after a pause if it recognises the room).
    func resume() {
        guard frame != nil else { return }
        if timer == nil {
            session.run(ARWorldTrackingConfiguration())
            timer = Timer.scheduledTimer(withTimeInterval: 1.0 / 15, repeats: true) { [weak self] _ in self?.tick() }
        }
    }

    /// Locate closed: camera off. The plan stays.
    func pause() {
        timer?.invalidate(); timer = nil
        if frame != nil { session.pause() }
        set("off")
    }

    /// Back to the sketch.
    func drop() { pause(); frame = nil; Walk.shared.dropAR() }

    private func set(_ s: String) { if tracking != s { tracking = s } }

    private func tick() {
        guard let f = frame, let cam = session.currentFrame?.camera else { set("lost"); return }
        switch cam.trackingState {
        case .normal: set("good")
        case .limited: set("limited")
        case .notAvailable: set("lost"); return
        }
        let t = cam.transform
        let (x, y) = f.map(t.columns.3.x, t.columns.3.z)
        // Facing, as in Motion.swift: held upright it's out of the back (camera −z); held flat it's
        // the top edge (camera −x: the camera frame is the sensor's landscape frame). Blend by uprightness.
        let back = SIMD3(-t.columns.2.x, -t.columns.2.y, -t.columns.2.z)
        let top = SIMD3(-t.columns.0.x, -t.columns.0.y, -t.columns.0.z)
        let up = min(1, abs(top.y))
        let fw = top * (1 - up) + back * up
        let (fx, fz) = f.dir(fw.x, fw.z)
        if hypotf(fx, fz) >= 0.2 {
            let h = atan2f(fx, -fz) * 180 / .pi                    // clockwise from the plan's top
            if let p = last { unwrapped += norm180(h - p) } else { unwrapped = h }   // keep counting past ±180°
            last = h
            Walk.shared.onYaw(unwrapped, nowMs())
        }
        Walk.shared.onPose(min(Walk.shared.roomW, max(0, x)), min(Walk.shared.roomH, max(0, y)))
    }
}

// ---------------------------------------------------------------- the scan screen
/// Full-screen RoomPlan capture with Apple's own coaching, plus Cancel / Done.
struct RoomScanView: View {
    let onDone: (FloorPlan, MapFrame) -> Void
    let onCancel: () -> Void
    @State private var ctl = ScanController()
    @State private var finishing = false
    @State private var error: String?

    var body: some View {
        ZStack(alignment: .top) {
            ScanViewRep(ctl: ctl).ignoresSafeArea()
            VStack(spacing: 10) {
                HStack {
                    PillButton("Cancel", { ctl.cancel(); onCancel() }, style: .ghost)
                    Spacer()
                    PillButton(finishing ? "Building…" : "Done", { finishing = true; ctl.finish() }, style: .light, enabled: !finishing)
                }
                Text("Walk around slowly and point the phone at every wall. Hold the companion with the phone.")
                    .ts(.bodySmall, TextHi).multilineTextAlignment(.center)
                    .padding(.horizontal, 14).padding(.vertical, 10).background(Solid.opacity(0.8), in: Capsule())
                if let error { Text(error).ts(.bodySmall, AccentText).padding(10).background(Solid.opacity(0.9), in: Capsule()) }
            }
            .padding(16)
        }
        .background(Color.black)
        .onAppear {
            ctl.onResult = { room in
                if let (plan, f) = PlanBuilder.build(room) { onDone(plan, f) }
                else { finishing = false; error = "No walls found. Scan again, slowly." }
            }
            ctl.onError = { msg in finishing = false; error = msg }
        }
    }
}

private struct ScanViewRep: UIViewRepresentable {
    let ctl: ScanController
    func makeUIView(context: Context) -> RoomCaptureView { ctl.start(); return ctl.view }
    func updateUIView(_ v: RoomCaptureView, context: Context) {}
}

/// RoomCaptureViewDelegate must be NSCoding; nothing here needs archiving.
final class ScanController: NSObject, RoomCaptureViewDelegate {
    var onResult: ((CapturedRoom) -> Void)?
    var onError: ((String) -> Void)?
    lazy var view: RoomCaptureView = {
        // the shared session, so tracking can continue in the scan's frame after Done
        let v = RoomCaptureView(frame: .zero, arSession: ARTracker.shared.session)
        v.delegate = self
        return v
    }()

    override init() { super.init() }
    required init?(coder: NSCoder) { nil }
    func encode(with coder: NSCoder) {}

    func start() { ARTracker.shared.pause(); view.captureSession.run(configuration: RoomCaptureSession.Configuration()) }
    func finish() { view.captureSession.stop(pauseARSession: false) }   // keep the session for tracking
    func cancel() { view.captureSession.stop() }

    func captureView(shouldPresent roomDataForProcessing: CapturedRoomData, error: Error?) -> Bool { error == nil }

    func captureView(didPresent processedResult: CapturedRoom, error: Error?) {
        DispatchQueue.main.async {
            if let error { self.onError?("Scan failed: \(error.localizedDescription)") } else { self.onResult?(processedResult) }
        }
    }
}
