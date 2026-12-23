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
        tap("Discard")
        tap("Record")
        XCTAssertTrue(app.buttons["Stop"].waitForExistence(timeout: 10))
        Thread.sleep(forTimeInterval: 2)
        tap("Stop")
        tap("Confirm")
        XCTAssertTrue(app.buttons["Record"].waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        XCTAssertTrue(app.buttons["Set up email"].waitForExistence(timeout: 10))
        let count = app.buttons.matching(NSPredicate(format: "label MATCHES %@", "[0-9]+ notes? waiting")).firstMatch
        count.tap()
        let delete = app.buttons["Delete"].firstMatch
        XCTAssertTrue(delete.waitForExistence(timeout: 5))
        delete.tap()
        tap("Cancel")
        tap("Back")
        XCTAssertTrue(app.buttons["Record"].exists)
    }

    func testRecordingStopsAtOneMinuteWhileBackgrounded() {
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
        tap("Discard")
    }
}
