import XCTest

/// Drives the App Review demo video: a real end-to-end session against live
/// hardware — discovery, connect, volume/mute, a Dirac-guarded input switch,
/// upmixer, Sound controls, and a Bass EQ apply + clear. Paced for watching,
/// not for speed; ends with the processor back in its starting state.
final class DemoFlowUITests: XCTestCase {

    override func setUp() {
        continueAfterFailure = false
    }

    func testDemoFlow() throws {
        let app = XCUIApplication()
        app.launch()

        // --- First run: search and connect -------------------------------
        let search = app.buttons["Search for my HTP-1"]
        if search.waitForExistence(timeout: 5) {
            pause(1.2)
            search.tap()
            let connect = app.buttons.matching(
                NSPredicate(format: "label BEGINSWITH 'Connect to'")
            ).firstMatch
            if !connect.waitForExistence(timeout: 15) {
                app.buttons["Scan again"].firstMatch.tap()
                _ = connect.waitForExistence(timeout: 15)
            }
            pause(2.0) // let the viewer see the found card
            // Connect via manual entry (also demonstrates the fallback path;
            // the card's synthesized-tap delivery is unreliable under
            // automation though fine for real touches).
            let field = app.textFields.firstMatch
            field.tap()
            field.typeText(ProcessInfo.processInfo.environment["HTP1_DEMO_HOST"] ?? "192.168.1.40")
            pause(0.8)
            app.buttons["Connect"].firstMatch.tap()
        }

        // --- Remote appears ----------------------------------------------
        let volumeUp = app.buttons["Volume up"]
        if !volumeUp.waitForExistence(timeout: 25) {
            print("HIERARCHY-DUMP-BEGIN")
            print(app.debugDescription)
            print("HIERARCHY-DUMP-END")
            XCTFail("remote UI")
        }
        pause(1.5)

        // Volume: three up, three down
        for _ in 0..<3 { volumeUp.tap(); pause(0.5) }
        pause(0.6)
        let volumeDown = app.buttons["Volume down"]
        for _ in 0..<3 { volumeDown.tap(); pause(0.5) }
        pause(0.8)

        // Mute, unmute
        app.buttons.matching(NSPredicate(format: "label CONTAINS 'tap to mute'"))
            .firstMatch.tap()
        pause(1.2)
        app.buttons.matching(NSPredicate(format: "label CONTAINS 'tap to unmute'"))
            .firstMatch.tap()
        pause(1.0)

        // --- Input switch (Dirac guard visible) --------------------------
        let theater = app.buttons["Theater input"]
        if theater.exists {
            theater.tap()
            pause(4.5) // switching transient + guard
            app.buttons["Apple TV input"].tap()
            pause(4.5)
        }

        // --- Upmixer ------------------------------------------------------
        let neuralX = app.buttons["DTS Neural:X upmixer"]
        if neuralX.exists {
            neuralX.tap()
            pause(1.6)
            app.buttons["Dolby Surround upmixer"].tap()
            pause(1.2)
        }

        // --- Sound tab ----------------------------------------------------
        app.buttons["Sound"].firstMatch.tap()
        pause(1.5)

        // Night mode: Auto, back to Off
        app.buttons["Auto"].firstMatch.tap()
        pause(1.0)
        app.buttons["Off"].firstMatch.tap()
        pause(1.0)

        // --- Bass EQ: search, apply, clear -------------------------------
        app.buttons["Choose a Bass EQ"].tap()
        let searchField = app.textFields["Search titles"]
        XCTAssertTrue(searchField.waitForExistence(timeout: 8), "picker search")
        pause(1.0)
        searchField.tap()
        searchField.typeText("cloverfield")
        pause(1.8)

        let row = app.staticTexts.matching(
            NSPredicate(format: "label CONTAINS[c] 'Cloverfield'")
        ).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 6), "search result")
        row.tap()
        pause(2.0)

        app.swipeUp()
        pause(0.8)
        let apply = app.buttons["Apply"]
        if apply.waitForExistence(timeout: 4) {
            apply.tap()
        }
        pause(2.5) // sheet closes, chip appears

        // Tap the active chip → detail → Clear
        let chip = app.buttons.matching(
            NSPredicate(format: "label CONTAINS[c] 'Cloverfield'")
        ).firstMatch
        if chip.waitForExistence(timeout: 5) {
            chip.tap()
            let clear = app.buttons["beq-detail-clear"]
            XCTAssertTrue(clear.waitForExistence(timeout: 8), "clear button")
            pause(1.5)
            app.swipeUp()
            pause(0.6)
            clear.tap()
            pause(2.0)
        }

        // --- Back to Remote, done ----------------------------------------
        app.buttons["Remote"].firstMatch.tap()
        pause(2.5)
    }

    private func pause(_ seconds: TimeInterval) {
        RunLoop.current.run(until: Date(timeIntervalSinceNow: seconds))
    }
}
