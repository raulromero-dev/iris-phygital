import CoreMotion
import Foundation

// Phone motion for the room-map walk (Walk.swift). Port of app/…/Motion.kt. Device
// motion needs no permission prompt (only the pedometer / activity APIs do).
//
// Heading: device motion in the .xArbitraryZVertical frame (gyroscope + accelerometer,
// no compass), the iOS twin of Android's game rotation vector. Its north is arbitrary,
// but turns are accurate and steel or electronics don't bend it the way they bend the
// compass, which is what a room sweep needs: "how far have I turned" and "which way am
// I walking relative to when I started".
//
// Steps: the same peak detector as Android, on |gravity + user acceleration| in m/s²,
// at the same ~50 Hz so the filter constants mean the same thing.
final class Motion {
    private let mm = CMMotionManager()
    private var last: Float?
    private var unwrapped: Float = 0

    // step detector (UNCALIBRATED starting values, same as Android: check against counted steps)
    private var gravity: Float = 9.80665
    private var smooth: Float = 0
    private var armed = true
    private var lastStep: Int64 = 0
    private let STEP_UP: Float = 1.2       // m/s² above gravity: a footfall
    private let STEP_DOWN: Float = 0.2     // must drop below this before the next one counts
    private let STEP_MIN_MS: Int64 = 300   // no one walks faster than ~3 steps a second

    func start() {
        Walk.shared.hasRotation = mm.isDeviceMotionAvailable
        guard mm.isDeviceMotionAvailable, !mm.isDeviceMotionActive else { return }
        mm.deviceMotionUpdateInterval = 1.0 / 50
        mm.startDeviceMotionUpdates(using: .xArbitraryZVertical, to: .main) { [weak self] m, _ in
            if let m { self?.handle(m) }
        }
    }

    func stop() { mm.stopDeviceMotionUpdates(); last = nil }

    private func handle(_ dm: CMDeviceMotion) {
        if Walk.shared.arMode { return }      // LiDAR walk: ARKit gives position and heading (RoomScan.swift)
        let now = nowMs()
        // CMRotationMatrix maps the reference frame to the device frame: the transpose of
        // Android's getRotationMatrix (device → world). So Android's r[row*3+col] is m(col+1)(row+1):
        //   r[1]=m21 r[2]=m31 r[4]=m22 r[5]=m32 r[7]=m23
        let m = dm.attitude.rotationMatrix
        // "Forward" = where the user faces. Held flat, that's the top edge of the phone
        // (device Y); held upright, it's out of the back (device −Z). Blend by how upright
        // the phone is, so the heading doesn't jump in between.
        let up = Float(min(1, abs(m.m23)))
        let fx = Float(m.m21) * (1 - up) - Float(m.m31) * up
        let fy = Float(m.m22) * (1 - up) - Float(m.m32) * up
        if hypotf(fx, fy) >= 0.2 {                                   // not pointing at the floor or ceiling
            let h = atan2f(fx, fy) * 180 / .pi                       // clockwise from the frame's arbitrary north
            if let p = last { unwrapped += norm180(h - p) } else { unwrapped = h }   // keep counting past ±180°
            last = h
            Walk.shared.onYaw(unwrapped, now)
        }

        let g = dm.gravity, a = dm.userAcceleration
        let ax = g.x + a.x, ay = g.y + a.y, az = g.z + a.z
        let mag = Float((ax * ax + ay * ay + az * az).squareRoot() * 9.80665)
        gravity += 0.02 * (mag - gravity)               // slow: follows gravity and tilt
        smooth += 0.3 * ((mag - gravity) - smooth)      // fast: one bump per footfall
        if armed && smooth > STEP_UP && now - lastStep > STEP_MIN_MS {
            armed = false; lastStep = now; Walk.shared.onStep()
        } else if !armed && smooth < STEP_DOWN { armed = true }
    }
}
