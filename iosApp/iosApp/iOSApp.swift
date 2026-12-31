import SwiftUI
import Shared

@main
struct iOSApp: App {
    @Environment(\.scenePhase) private var phase
    private let queue = DeliveryQueue(directory: AppleCapture.pendingDirectory.path,
                                      vault: KeychainSettings(), factory: AppleSmtpFactory(), transcriber: AppleTranscriber())
    private let capture = CaptureController(audio: AppleCapture())

    var body: some Scene {
        WindowGroup {
            ContentView(capture: capture, queue: queue)
                .onChange(of: phase, initial: true) { _, value in queue.setForeground(value: value == .active) }
        }
    }
}
