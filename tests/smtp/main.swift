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
func waitFor(_ predicate: () -> Bool) throws {
    let deadline = Date(timeIntervalSinceNow: 45)
    while !predicate() {
        guard Date() < deadline else { throw URLError(.timedOut) }
        RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.02))
    }
}
for (mode, port) in [("implicit", fixture.implicit), ("starttls", fixture.starttls)] {
    let settings = MailSettings(gmail: false, address: "note@example.test", host: "localhost",
                                port: Int32(port), startTls: mode == "starttls",
                                username: "note@example.test", password: password)
    let directory = documents.appendingPathComponent(mode)
    try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    try fixture.audio.write(to: directory.appendingPathComponent("1767262273000-ios-\(mode)-next-1000.m4a"))
    try fixture.audio.write(to: directory.appendingPathComponent("1767262272000-ios-\(mode)-1000.m4a"))
    try vault.save(value: settings.pack())
    final class Fixture: Transcriber {
        func transcribe(path: String) throws -> String { "Città" }
    }
    let queue = DeliveryQueue(directory: directory.path, vault: vault, factory: AppleSmtpFactory(), transcriber: Fixture())
    func state() -> QueueState { queue.state.value as! QueueState }
    queue.setForeground(value: true)
    try waitFor { !state().problem.isEmpty }
    guard state().notes.count == 2, state().problem == (mode == "implicit" ? "Server confirmation missing" : "Message rejected by server")
    else { throw CocoaError(.fileReadCorruptFile) }
    queue.retry()
    try waitFor { state().sent && state().notes.isEmpty }
    guard try FileManager.default.contentsOfDirectory(atPath: directory.path).isEmpty
    else { throw CocoaError(.fileWriteUnknown) }
}
try Data().write(to: documents.appendingPathComponent("send"))
