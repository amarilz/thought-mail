import AVFoundation
import Shared

final class AppleTranscriber: Transcriber {
    private enum Failure: Error { case audio, recognition }

    func transcribe(path: String) throws -> String {
        let audio = try AVAudioFile(forReading: URL(fileURLWithPath: path))
        let input = audio.processingFormat
        guard audio.length > 0, audio.length <= Int64(input.sampleRate * 65),
              let format = AVAudioFormat(standardFormatWithSampleRate: 16000, channels: 1),
              let converter = AVAudioConverter(from: input, to: format),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 65 * 16000),
              let model = Bundle.main.path(forResource: "en-es-it-pt", ofType: "tzf"),
              let vad = Bundle.main.path(forResource: "silero_vad", ofType: "onnx"),
              let lid = Bundle.main.path(forResource: "tinylid", ofType: "bin") else { throw Failure.audio }
        guard let source = AVAudioPCMBuffer(pcmFormat: input, frameCapacity: AVAudioFrameCount(audio.length)) else {
            throw Failure.audio
        }
        try audio.read(into: source)
        var provided = false
        let status = converter.convert(to: buffer, error: nil) { _, state in
            if provided {
                state.pointee = .endOfStream
                return nil
            }
            provided = true
            state.pointee = .haveData
            return source
        }
        guard status != .error, let pcm = buffer.floatChannelData?[0] else { throw Failure.audio }
        guard let result = thought_recognize(model, vad, lid, pcm, Int(buffer.frameLength)) else { throw Failure.recognition }
        defer { free(result) }
        var words = ""
        for chunk in String(cString: result).split(separator: "\n") {
            for word in try JSONDecoder().decode([Word].self, from: Data(chunk.utf8)) {
                if !words.isEmpty && word.join != true { words += " " }
                words += word.text
            }
        }
        return words
    }

    private struct Word: Decodable {
        let text: String
        let join: Bool?
    }
}
