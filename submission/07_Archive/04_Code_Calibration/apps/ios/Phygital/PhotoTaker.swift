import SwiftUI
import UIKit

// Take photo (Draft 3, 2026-12-01: the entry's + tile and camera button, "If you find something"):
// the system camera, and the JPEG comes back to Controller, which writes it to the log's photos/
// folder (never the photo library) and attaches it, as Android's takePhoto() does. iPhone only:
// the macOS render harness replaces this file with a stub, so its API is PhotoTaker(onDone:).
struct PhotoTaker: UIViewControllerRepresentable {
    let onDone: (Data?) -> Void                   // JPEG, or nil when cancelled

    func makeCoordinator() -> Coordinator { Coordinator(onDone) }

    func makeUIViewController(context: Context) -> UIImagePickerController {
        let p = UIImagePickerController()
        // the simulator has no camera: pick from its library there, so the flow can be tried
        p.sourceType = UIImagePickerController.isSourceTypeAvailable(.camera) ? .camera : .photoLibrary
        p.delegate = context.coordinator
        return p
    }

    func updateUIViewController(_ vc: UIImagePickerController, context: Context) {}

    final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let onDone: (Data?) -> Void
        init(_ onDone: @escaping (Data?) -> Void) { self.onDone = onDone }
        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            onDone((info[.originalImage] as? UIImage)?.jpegData(compressionQuality: 0.9))
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { onDone(nil) }
    }
}
