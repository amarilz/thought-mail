import XCTest

final class CaptureTests: XCTestCase {
    let app = XCUIApplication()

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
        app.launch()
    }

    private func tap(_ title: String) {
        let button = app.buttons[title]
        XCTAssertTrue(button.waitForExistence(timeout: 10), app.debugDescription)
        button.tap()
    }

    private func discard() {
        tap("Discard")
        XCTAssertTrue(app.staticTexts["Discard this recording?"].waitForExistence(timeout: 5), app.debugDescription)
        // The review button may stay in the hierarchy behind the dialog; the dialog button comes last.
        let buttons = app.buttons.matching(identifier: "Discard")
        buttons.element(boundBy: buttons.count - 1).tap()
    }

    func testReviewDiscardAndConfirm() {
        tap("Record")
        XCTAssertTrue(app.buttons["Stop"].waitForExistence(timeout: 10))
        Thread.sleep(forTimeInterval: 2)
        tap("Stop")
        tap("Play")
        XCTAssertTrue(app.buttons["Pause"].exists)
        XCUIDevice.shared.press(.home)
        app.activate()
        XCTAssertTrue(app.buttons["Play"].waitForExistence(timeout: 5))
        discard()
        tap("Record")
        XCTAssertTrue(app.buttons["Stop"].waitForExistence(timeout: 10))
        Thread.sleep(forTimeInterval: 2)
        tap("Stop")
        tap("Confirm")
        XCTAssertTrue(app.buttons["Record"].waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        XCTAssertTrue(app.buttons["Set up email"].waitForExistence(timeout: 10))
        let delete = app.buttons["Delete"].firstMatch
        XCTAssertTrue(delete.waitForExistence(timeout: 5))
        delete.tap()
        tap("Cancel")
        XCTAssertTrue(app.buttons["Record"].exists)
    }

    private func checkReviewSeek() throws {
        let slider = app.descendants(matching: .any).matching(identifier: "Playback position").firstMatch
        XCTAssertTrue(slider.exists, app.debugDescription)
        // The elapsed label is to the left of the total duration.
        func elapsed() -> Int? {
            let times = app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "[0-9]+:[0-9]{2}"))
            guard let text = times.allElementsBoundByIndex.min(by: { $0.frame.midX < $1.frame.midX }) else { return nil }
            let parts = text.label.split(separator: ":").compactMap { Int($0) }
            return parts.count == 2 ? parts[0] * 60 + parts[1] : nil
        }
        func waitForTime(_ range: ClosedRange<Int>) {
            let predicate = NSPredicate { _, _ in elapsed().map(range.contains) ?? false }
            XCTAssertEqual(XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: predicate, object: nil)],
                                          timeout: 7), .completed, "Expected elapsed time in \(range)")
        }

        tap("Play")
        waitForTime(1...9)
        tap("Pause")
        slider.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        waitForTime(27...32)
        let selected = try XCTUnwrap(elapsed())
        Thread.sleep(forTimeInterval: 1.2)
        XCTAssertEqual(elapsed(), selected)
        tap("Play")
        waitForTime((selected + 1)...(selected + 7))
        tap("Pause")
    }

    func testRecordingStopsAtOneMinuteWhileBackgrounded() throws {
        tap("Record")
        XCTAssertTrue(app.buttons["Stop"].waitForExistence(timeout: 10))
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 62)
        app.activate()
        XCTAssertTrue(app.buttons["Confirm"].waitForExistence(timeout: 5), app.debugDescription)
        let duration = app.descendants(matching: .any).matching(NSPredicate(
            format: "label IN %@", ["0:59", "1:00"]
        )).firstMatch
        XCTAssertTrue(duration.exists, app.debugDescription)
        try checkReviewSeek()
        discard()
    }
}
