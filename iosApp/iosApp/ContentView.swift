import UIKit
import SwiftUI
import Shared

struct ComposeView: UIViewControllerRepresentable {
    let capture: CaptureController

    func makeUIViewController(context: Self.Context) -> UIViewController {
        return MainViewControllerKt.MainViewController(vault: KeychainSettings(), controller: capture)
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Self.Context) {}
}

struct ContentView: View {
    let capture: CaptureController

    var body: some View {
        ComposeView(capture: capture)
            .ignoresSafeArea()
    }
}
