import XCTest

/// The Apple TV app against the fake server (ios/TestServer/server.py), driven with the Siri
/// Remote's arrows and Select, the way a person would.
final class StreamGoTVUITests: XCTestCase {
    var app: XCUIApplication!
    let remote = XCUIRemote.shared

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = ["-StreamGoTestServer", "http://127.0.0.1:32400"]
    }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: app.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    private func note(_ name: String, _ text: String) {
        let a = XCTAttachment(string: text)
        a.name = name
        a.lifetime = .keepAlways
        add(a)
        print("STREAMGO \(name): \(text)")
    }

    private func element(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }

    private func press(_ button: XCUIRemote.Button, _ times: Int = 1) {
        for _ in 0..<times { remote.press(button); Thread.sleep(forTimeInterval: 0.6) }
    }

    private func launchHome() {
        app.launch()
        XCTAssertTrue(app.staticTexts["Continue Watching"].waitForExistence(timeout: 75), "Home didn't load")
        Thread.sleep(forTimeInterval: 3)
    }

    /// Up to the tab bar, across to [tab], and back down into it.
    private func openTab(_ tab: String) {
        press(.up, 4)
        let button = app.tabBars.buttons[tab]
        XCTAssertTrue(button.waitForExistence(timeout: 10), "tab \(tab)")
        for _ in 0..<6 where !button.hasFocus {
            press(.right)
        }
        if !button.hasFocus { for _ in 0..<6 where !button.hasFocus { press(.left) } }
        XCTAssertTrue(button.hasFocus, "couldn't reach the \(tab) tab")
        press(.down)
        Thread.sleep(forTimeInterval: 2)
    }

    /// The element that has focus now.
    private func focused() -> XCUIElement? {
        let f = app.descendants(matching: .any).matching(NSPredicate(format: "hasFocus == true")).firstMatch
        return f.exists ? f : nil
    }

    /// Steers focus to [id] by where things are on screen: up, down, left or right, a press at
    /// a time, until the focused element is the target (or holds it).
    private func focus(_ id: String, tries: Int = 25) {
        let target = element(id)
        XCTAssertTrue(target.waitForExistence(timeout: 20), "\(id) isn't on screen")
        for _ in 0..<tries {
            guard target.exists else { break }
            if target.hasFocus { return }
            guard let f = focused() else { press(.down); continue }
            let t = target.frame, c = f.frame
            if c.contains(CGPoint(x: t.midX, y: t.midY)) { return }
            if t.midY > c.maxY { press(.down) }
            else if t.midY < c.minY { press(.up) }
            else if t.midX > c.midX { press(.right) }
            else { press(.left) }
        }
        let f = focused()
        XCTAssertTrue(target.exists && (target.hasFocus || (f?.frame.contains(CGPoint(x: target.frame.midX, y: target.frame.midY)) ?? false)),
                      "couldn't move to \(id)")
    }

    private func playback() -> (pos: Int, dropped: Int, state: String)? {
        let probe = element("playbackProbe")
        guard probe.exists else { return nil }
        guard let line = probe.label.split(separator: "\n").last(where: { $0.hasPrefix("pos=") }) else { return nil }
        var v: [String: String] = [:]
        for pair in line.split(separator: " ") {
            let kv = pair.split(separator: "=", maxSplits: 1)
            if kv.count == 2 { v[String(kv[0])] = String(kv[1]) }
        }
        return (Int(v["pos"] ?? "") ?? -1, Int(v["dropped"] ?? "") ?? -1, v["state"] ?? "")
    }

    // MARK: Tests

    func test1Home() {
        launchHome()
        shot("Home")
        XCTAssertTrue(app.staticTexts["Recently Added Movies"].exists)
    }

    /// Continue Watching → the movie's page → Resume: plays, and keeps playing smoothly.
    func test2PlayMovie() {
        launchHome()
        focus("item-1")
        press(.select)
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 20), "details didn't open")
        Thread.sleep(forTimeInterval: 2)
        shot("Movie details")
        focus("playButton")
        press(.select)
        let end = Date().addingTimeInterval(60)
        while Date() < end, playback()?.state != "playing" { Thread.sleep(forTimeInterval: 1) }
        guard let first = playback(), first.state == "playing" else { return XCTFail("didn't start playing: \(element("playbackProbe").label)") }
        Thread.sleep(forTimeInterval: 8)
        guard let later = playback() else { return XCTFail("no playback info") }
        shot("Playing")
        note("Apple TV playback", "position \(first.pos)s → \(later.pos)s in 8 s, dropped frames while watching \(later.dropped - first.dropped)\n\(element("playbackProbe").label)")
        XCTAssertGreaterThanOrEqual(later.pos - first.pos, 6, "the video isn't keeping up")
        XCTAssertLessThanOrEqual(later.dropped - first.dropped, 10, "too many dropped frames")
        XCTAssertTrue(element("playbackProbe").label.contains("Original file"))
        press(.menu)
        Thread.sleep(forTimeInterval: 1)
        if element("playbackProbe").exists { press(.menu) }
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15), "back on the details page")
    }

    /// The Movies library: a grid of 300, moved through with the remote.
    func test3Library() {
        launchHome()
        openTab("Library")
        focus("library-Movies")
        press(.select)
        XCTAssertTrue(element("item-1").waitForExistence(timeout: 20), "Movies didn't load")
        Thread.sleep(forTimeInterval: 2)
        shot("Movies")
        press(.down, 8)
        Thread.sleep(forTimeInterval: 2)
        shot("Movies, further down")
    }

    /// A show's seasons and a season's episodes.
    func test4Show() {
        launchHome()
        openTab("Library")
        focus("library-TV Shows")
        press(.select)
        focus("item-1000")
        press(.select)
        XCTAssertTrue(element("item-1001").waitForExistence(timeout: 20), "seasons didn't load")
        shot("Show")
        focus("item-1001")
        press(.select)
        XCTAssertTrue(element("episode-1111").waitForExistence(timeout: 20), "episodes didn't load")
        Thread.sleep(forTimeInterval: 2)
        shot("Season")
    }

    /// Settings, and the Frost Light theme picked with the remote.
    func test5Themes() {
        launchHome()
        openTab("Settings")
        Thread.sleep(forTimeInterval: 2)
        shot("Settings")
        focus("theme-frost")
        press(.select)
        Thread.sleep(forTimeInterval: 2)
        openTab("Home")
        XCTAssertTrue(app.staticTexts["Continue Watching"].waitForExistence(timeout: 30))
        Thread.sleep(forTimeInterval: 2)
        shot("Home in Frost Light")
        openTab("Settings")
        focus("theme-glass")
        press(.select)
    }
}
