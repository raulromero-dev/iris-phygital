import AVFoundation
import SwiftUI
import UIKit

// The camera behind IR glint (Draft 3, 2026-12-01; Android uses CameraX in Tools.kt). iPhone only:
// the macOS render harness replaces this file with a stub, so keep the API narrow:
//   authorized, glints, aspect, requestAccess(_:), start(front:), stop(), capture(to:_:), GlintPreview.
// Back camera with the torch on ("Lens glint · flash": a lens throws the light straight back), or the
// front camera ("IR LEDs · front cam": most front cameras see a camera's IR LEDs). Each video frame's
// luma plane (420f, full range) goes to GlintDetector (Tools.swift); nothing is recorded unless the
// user taps Save glint, and then the photo goes to the log's photos/ folder, never the photo library.

@Observable
final class GlintCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, AVCapturePhotoCaptureDelegate {
    var authorized = AVCaptureDevice.authorizationStatus(for: .video) == .authorized
    var glints: [CGPoint] = []                    // 0..1 of the upright (unmirrored) image
    var aspect: CGFloat = 3.0 / 4.0               // upright image width / height

    @ObservationIgnored let session = AVCaptureSession()
    @ObservationIgnored weak var previewLayer: AVCaptureVideoPreviewLayer?
    // everything below is touched on `queue` only
    @ObservationIgnored private let queue = DispatchQueue(label: "phygital.glint")
    @ObservationIgnored private let video = AVCaptureVideoDataOutput()
    @ObservationIgnored private let photo = AVCapturePhotoOutput()
    @ObservationIgnored private var detector = GlintDetector()
    @ObservationIgnored private var rotation = 90           // degrees that turn a buffer upright (portrait app)
    @ObservationIgnored private var pending: (URL, (Bool) -> Void)?
    @ObservationIgnored private var coordinator: AVCaptureDevice.RotationCoordinator?   // main thread

    /// First use asks iOS; after a "no", only Settings can change it, so it opens there.
    func requestAccess(_ done: @escaping (Bool) -> Void) {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: authorized = true; done(true)
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { ok in DispatchQueue.main.async { self.authorized = ok; done(ok) } }
        default:
            if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) }
            done(false)
        }
    }

    /// (Re)starts on the back camera with its torch, or on the front camera.
    func start(front: Bool) {
        guard authorized else { return }
        queue.async { [self] in
            session.beginConfiguration()
            for i in session.inputs {
                // switching cameras: the back camera's torch goes off with it
                if let d = (i as? AVCaptureDeviceInput)?.device, d.hasTorch, d.torchMode != .off, (try? d.lockForConfiguration()) != nil {
                    d.torchMode = .off; d.unlockForConfiguration()
                }
                session.removeInput(i)
            }
            if session.canSetSessionPreset(.hd1280x720) { session.sessionPreset = .hd1280x720 }   // plenty for pinpoints, light on the CPU
            guard let dev = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: front ? .front : .back),
                  let input = try? AVCaptureDeviceInput(device: dev), session.canAddInput(input) else { session.commitConfiguration(); return }
            session.addInput(input)
            if !session.outputs.contains(video) {
                video.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange]
                video.alwaysDiscardsLateVideoFrames = true
                video.setSampleBufferDelegate(self, queue: queue)
                if session.canAddOutput(video) { session.addOutput(video) }
                if session.canAddOutput(photo) { session.addOutput(photo) }
            }
            session.commitConfiguration()
            detector = GlintDetector()
            if !session.isRunning { session.startRunning() }
            // the flash that the lens reflects; the front camera has none
            if dev.hasTorch, (try? dev.lockForConfiguration()) != nil { dev.torchMode = front ? .off : .on; dev.unlockForConfiguration() }
            DispatchQueue.main.async { self.orient(dev) }
        }
    }

    func stop() {
        queue.async { [self] in
            if let dev = (session.inputs.first as? AVCaptureDeviceInput)?.device, dev.hasTorch, (try? dev.lockForConfiguration()) != nil {
                dev.torchMode = .off; dev.unlockForConfiguration()
            }
            if session.isRunning { session.stopRunning() }
            DispatchQueue.main.async { self.glints = [] }
        }
    }

    /// The rotation iOS says makes this camera's pictures upright (portrait only, as the app is):
    /// the preview and saved photo are turned by the connection, the analysed frames by the detector.
    private func orient(_ dev: AVCaptureDevice) {
        let c = AVCaptureDevice.RotationCoordinator(device: dev, previewLayer: previewLayer)
        coordinator = c
        let preview = c.videoRotationAngleForHorizonLevelPreview, capture = c.videoRotationAngleForHorizonLevelCapture
        if let pc = previewLayer?.connection, pc.isVideoRotationAngleSupported(preview) { pc.videoRotationAngle = preview }
        queue.async { [self] in
            rotation = Int(capture.rounded()) % 360
            if let pc = photo.connection(with: .video), pc.isVideoRotationAngleSupported(capture) { pc.videoRotationAngle = capture }
        }
    }

    /// Save glint: a JPEG of what the camera sees now, written to `url`.
    func capture(to url: URL, _ done: @escaping (Bool) -> Void) {
        queue.async { [self] in
            guard session.isRunning, pending == nil else { DispatchQueue.main.async { done(false) }; return }
            pending = (url, done)
            let s = photo.availablePhotoCodecTypes.contains(.jpeg) ? AVCapturePhotoSettings(format: [AVVideoCodecKey: AVVideoCodecType.jpeg]) : AVCapturePhotoSettings()
            s.flashMode = .off                       // the torch is already on
            photo.capturePhoto(with: s, delegate: self)
        }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto p: AVCapturePhoto, error: Error?) {
        queue.async { [self] in
            guard let (url, done) = pending else { return }
            pending = nil
            var ok = false
            if error == nil, let d = p.fileDataRepresentation() { ok = (try? d.write(to: url, options: .atomic)) != nil }
            DispatchQueue.main.async { done(ok) }
        }
    }

    // Every video frame (on `queue`): the luma plane only.
    func captureOutput(_ output: AVCaptureOutput, didOutput sb: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let pb = CMSampleBufferGetImageBuffer(sb) else { return }
        CVPixelBufferLockBaseAddress(pb, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pb, .readOnly) }
        guard CVPixelBufferGetPlaneCount(pb) >= 1, let base = CVPixelBufferGetBaseAddressOfPlane(pb, 0) else { return }
        let w = CVPixelBufferGetWidthOfPlane(pb, 0), h = CVPixelBufferGetHeightOfPlane(pb, 0)
        let g = detector.process(base.assumingMemoryBound(to: UInt8.self), w: w, h: h,
                                 stride: CVPixelBufferGetBytesPerRowOfPlane(pb, 0), rotation: rotation)
        let a = rotation % 180 == 0 ? CGFloat(w) / CGFloat(h) : CGFloat(h) / CGFloat(w)
        let pts = g.map { CGPoint(x: CGFloat($0.0), y: CGFloat($0.1)) }
        DispatchQueue.main.async {
            if self.glints != pts { self.glints = pts }
            if self.aspect != a { self.aspect = a }
        }
    }
}

/// The live camera, filling its frame (aspect fill), for GlintScreen.
struct GlintPreview: UIViewRepresentable {
    let camera: GlintCamera

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var preview: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let v = PreviewView()
        v.preview.session = camera.session
        v.preview.videoGravity = .resizeAspectFill
        camera.previewLayer = v.preview
        return v
    }

    func updateUIView(_ v: PreviewView, context: Context) {}
}
