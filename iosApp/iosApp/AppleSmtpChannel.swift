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
        input.open()
        output.open()
    }

    func secure() throws {
        guard input.setProperty(StreamSocketSecurityLevel.negotiatedSSL.rawValue as NSString,
                                forKey: .socketSecurityLevelKey) else {
            throw URLError(.secureConnectionFailed)
        }
    }

    func line() throws -> String {
        var bytes = [UInt8]()
        var byte: UInt8 = 0
        while bytes.count < 2048 {
            guard input.read(&byte, maxLength: 1) == 1 else {
                throw input.streamError ?? URLError(.networkConnectionLost)
            }
            if byte == 10 { return String(decoding: bytes, as: UTF8.self) }
            if byte != 13 { bytes.append(byte) }
        }
        throw URLError(.cannotParseResponse)
    }

    func write(text: String) throws {
        try Array(text.utf8).withUnsafeBufferPointer { bytes in
            var offset = 0
            while offset < bytes.count {
                let sent = output.write(bytes.baseAddress!.advanced(by: offset), maxLength: bytes.count - offset)
                guard sent > 0 else { throw output.streamError ?? URLError(.networkConnectionLost) }
                offset += sent
            }
        }
    }

    func close() {
        input.close()
        output.close()
    }
}
