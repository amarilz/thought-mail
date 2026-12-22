import SwiftUI
import Shared

@main
struct iOSApp: App {
    private let capture = CaptureController(audio: AppleCapture())

    var body: some Scene {
        WindowGroup {
            ContentView(capture: capture)
        }
    }
}
