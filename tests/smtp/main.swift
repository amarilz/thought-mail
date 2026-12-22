import Foundation
import Shared

struct Fixture: Decodable {
    let implicit: Int
    let starttls: Int
    let token: String
    let audio: Data
}

let documents = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
let fixture = try JSONDecoder().decode(Fixture.self, from: Data(contentsOf: documents.appendingPathComponent("fixture.json")))
let vault = KeychainSettings()
if CommandLine.arguments.last == "save" {
    try vault.save(value: fixture.token)
    try Data().write(to: documents.appendingPathComponent("save"))
    exit(0)
}
let password = try vault.read()
guard password == fixture.token else { throw CocoaError(.fileReadCorruptFile) }
let audio = KotlinByteArray(size: Int32(fixture.audio.count))
for (index, byte) in fixture.audio.enumerated() {
    audio.set(index: Int32(index), value: Int8(bitPattern: byte))
}
for (mode, port) in [("implicit", fixture.implicit), ("starttls", fixture.starttls)] {
    let settings = MailSettings(gmail: false, address: "note@example.test", host: "localhost",
                                port: Int32(port), startTls: mode == "starttls",
                                username: "note@example.test", password: password)
    let channel = try AppleSmtpChannel(host: "localhost", port: port)
    try SmtpSender().send(channel: channel, settings: settings, audio: audio,
                          id: "ios-" + mode, timestamp: "2026-01-01 10:11:12")
}
try Data().write(to: documents.appendingPathComponent("send"))
