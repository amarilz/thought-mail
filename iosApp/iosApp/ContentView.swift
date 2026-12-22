import UIKit
import SwiftUI
import Shared

struct ComposeView: UIViewControllerRepresentable {
    let capture: CaptureController
    let queue: DeliveryQueue

    func makeUIViewController(context: Self.Context) -> UIViewController {
        return MainViewControllerKt.MainViewController(vault: KeychainSettings(), controller: capture, queue: queue)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Self.Context) {}
}

struct ContentView: View {
    let capture: CaptureController
    let queue: DeliveryQueue

    var body: some View {
        ComposeView(capture: capture, queue: queue)
            .ignoresSafeArea()
    }
}
