import Foundation
import Shared

// Blocking streams belong to the SMTP worker, never the main queue.
final class AppleSmtpChannel: NSObject, SmtpChannel {
    private let input: InputStream
    private let output: OutputStream

    init(host: String, port: Int) throws {
        var reader: InputStream?
        var writer: OutputStream?
        Stream.getStreamsToHost(withName: host, port: port, inputStream: &reader, outputStream: &writer)
        guard let reader, let writer else { throw URLError(.cannotConnectToHost) }
        input = reader
        output = writer
        super.init()
        input.schedule(in: .current, forMode: .default)
        output.schedule(in: .current, forMode: .default)
        input.open()
        output.open()
    }

    func secure() throws {
        guard input.setProperty(StreamSocketSecurityLevel.negotiatedSSL.rawValue as NSString,
                                forKey: .socketSecurityLevelKey) else {
            throw URLError(.secureConnectionFailed)
        }
    }

    private func wait(for stream: Stream, until deadline: TimeInterval, ready: () -> Bool) throws {
        while !ready() {
            switch stream.streamStatus {
            case .closed, .atEnd, .error:
                throw stream.streamError ?? URLError(.networkConnectionLost)
            default:
                break
            }
            guard ProcessInfo.processInfo.systemUptime < deadline else { throw URLError(.timedOut) }
            _ = RunLoop.current.run(mode: .default, before: Date(timeIntervalSinceNow: 0.02))
        }
    }

    func line() throws -> String {
        let deadline = ProcessInfo.processInfo.systemUptime + 15
        var bytes = [UInt8]()
        var byte: UInt8 = 0
        while bytes.count < 2048 {
            try wait(for: input, until: deadline) { input.hasBytesAvailable }
            guard input.read(&byte, maxLength: 1) == 1 else {
                throw input.streamError ?? URLError(.networkConnectionLost)
            }
            if byte == 10 { return String(decoding: bytes, as: UTF8.self) }
            if byte != 13 { bytes.append(byte) }
        }
        throw URLError(.cannotParseResponse)
    }

    func write(text: String) throws {
        let deadline = ProcessInfo.processInfo.systemUptime + 15
        try Array(text.utf8).withUnsafeBufferPointer { bytes in
            var offset = 0
            while offset < bytes.count {
                try wait(for: output, until: deadline) { output.hasSpaceAvailable }
                let sent = output.write(bytes.baseAddress!.advanced(by: offset), maxLength: min(4096, bytes.count - offset))
                guard sent > 0 else { throw output.streamError ?? URLError(.networkConnectionLost) }
                offset += sent
            }
        }
    }

    func close() {
        input.remove(from: .current, forMode: .default)
        output.remove(from: .current, forMode: .default)
        input.close()
        output.close()
    }
}

final class AppleSmtpFactory: SmtpConnectionFactory {
    func connect(settings: MailSettings) throws -> SmtpChannel {
        try AppleSmtpChannel(host: settings.host, port: Int(settings.port))
    }
}
