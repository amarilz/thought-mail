import AVFoundation
import Shared
import UIKit

final class AppleCapture: NSObject, CaptureAudio, AVAudioRecorderDelegate, AVAudioPlayerDelegate {
    private let files = FileManager.default
    private static let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("VoiceNotes", isDirectory: true)
    private var drafts: URL { Self.root.appendingPathComponent("Drafts", isDirectory: true) }
    static var pendingDirectory: URL { root.appendingPathComponent("Pending", isDirectory: true) }
    private weak var events: AudioEvents?
    private var recorder: AVAudioRecorder?
    private var player: AVAudioPlayer?
    private var draft: URL?
    private var duration: Int64 = 0
    private let session = AVAudioSession.sharedInstance()

    override init() {
        super.init()
        try? files.removeItem(at: drafts)
        NotificationCenter.default.addObserver(self, selector: #selector(background),
            name: UIApplication.willResignActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(interruption(_:)),
            name: AVAudioSession.interruptionNotification, object: session)
    }

    func start(events: AudioEvents) {
        self.events = events
        AVAudioApplication.requestRecordPermission { [weak self] granted in
            DispatchQueue.main.async {
                guard let self else { return }
                if granted { self.begin() } else { self.events?.denied() }
            }
        }
    }

    private func begin() {
        do {
            try files.createDirectory(at: drafts, withIntermediateDirectories: true)
            var directory = Self.root
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try directory.setResourceValues(values)
            let milliseconds = Int64(Date().timeIntervalSince1970 * 1000)
            let url = drafts.appendingPathComponent("\(milliseconds)-\(UUID().uuidString).m4a")
            draft = url
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
            try session.setActive(true)
            let native = try AVAudioRecorder(url: url, settings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVNumberOfChannelsKey: 1,
                AVSampleRateKey: 44100, AVEncoderBitRateKey: 64000
            ])
            native.delegate = self
            recorder = native
            guard native.record(forDuration: 60) else { throw CocoaError(.fileWriteUnknown) }
            events?.started()
        } catch { fail() }
    }

    func stop() {
        guard let native = recorder else { return }
        native.stop()
        finish(native, success: true)
    }

    func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        finish(recorder, success: flag)
    }

    func audioRecorderEncodeErrorDidOccur(_ recorder: AVAudioRecorder, error: Error?) {
        if recorder === self.recorder { fail() }
    }

    private func finish(_ native: AVAudioRecorder, success: Bool) {
        guard native === recorder else { return }
        recorder = nil
        deactivate()
        do {
            guard success, let draft else { throw CocoaError(.fileReadCorruptFile) }
            let probe = try AVAudioPlayer(contentsOf: draft)
            duration = Int64(probe.duration * 1000)
            guard duration > 0 else { throw CocoaError(.fileReadCorruptFile) }
            events?.finished(durationMs: duration)
        } catch { fail() }
    }

    private func fail() {
        recorder?.delegate = nil
        recorder?.stop()
        recorder = nil
        discard()
        deactivate()
        events?.failed()
    }

    private func deactivate() { try? session.setActive(false, options: .notifyOthersOnDeactivation) }

    func playbackPositionMs() -> Int64 { Int64((player?.currentTime ?? 0) * 1000) }

    func seek(positionMs: Int64) { player?.currentTime = Double(positionMs) / 1000 }

    func play(fromMs: Int64) throws {
        guard let draft else { throw CocoaError(.fileNoSuchFile) }
        try session.setCategory(.playback)
        try session.setActive(true)
        do {
            if player == nil {
                player = try AVAudioPlayer(contentsOf: draft)
                player?.delegate = self
            }
            seek(positionMs: fromMs)
            guard player?.play() == true else { throw CocoaError(.fileReadUnknown) }
        } catch {
            deactivate()
            throw error
        }
    }

    func pause() {
        if player != nil { player?.pause(); deactivate() }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        guard self.player === player else { return }
        self.player = nil
        deactivate()
        if flag { events?.playbackFinished() } else { events?.playbackStopped() }
    }

    @objc private func background() {
        if player != nil { pause(); events?.playbackStopped() }
    }

    @objc private func interruption(_ notification: Notification) {
        guard notification.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue else { return }
        if recorder != nil { stop() } else { background() }
    }

    func confirm() throws {
        player = nil
        guard let draft else { throw CocoaError(.fileNoSuchFile) }
        try files.createDirectory(at: Self.pendingDirectory, withIntermediateDirectories: true)
        let name = draft.deletingPathExtension().lastPathComponent
        try files.moveItem(at: draft, to: Self.pendingDirectory.appendingPathComponent("\(name)-\(duration).m4a"))
        self.draft = nil
    }

    func discard() {
        player = nil
        if let draft { try? files.removeItem(at: draft) }
        draft = nil
    }

    func pendingCount() -> Int32 {
        let contents = try? files.contentsOfDirectory(at: Self.pendingDirectory, includingPropertiesForKeys: nil)
        return Int32(contents?.filter { $0.pathExtension == "m4a" }.count ?? 0)
    }
}
