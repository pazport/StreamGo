import XCTest

/// Runs the app against the fake server (ios/TestServer/server.py on port 32400), the way a
/// person would: browsing, searching, playing. Screenshots are kept in the results, and the
/// smoothness tests measure how often scrolling misses a frame ("hitches").
final class StreamGoUITests: XCTestCase {
    var app: XCUIApplication!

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

    private func element(_ id: String) -> XCUIElement {
        app.descendants(matching: .any)[id].firstMatch
    }

    private func launchHome() {
        app.launch()
        XCTAssertTrue(app.staticTexts["Continue Watching"].waitForExistence(timeout: 75), "Home didn't load")
    }

    private func openMovies() {
        app.tabBars.buttons["Library"].tap()
        let movies = element("library-Movies")
        XCTAssertTrue(movies.waitForExistence(timeout: 15))
        movies.tap()
        XCTAssertTrue(element("item-1").waitForExistence(timeout: 15), "Movies didn't load")
    }

    /// Numbers from the playback info overlay: position (s), dropped frames, state.
    private func playback() -> (pos: Int, dropped: Int, state: String)? {
        let stats = element("playbackProbe")
        guard stats.exists else { return nil }
        let text = stats.label
        guard let line = text.split(separator: "\n").last(where: { $0.hasPrefix("pos=") }) else { return nil }
        var values: [String: String] = [:]
        for pair in line.split(separator: " ") {
            let kv = pair.split(separator: "=", maxSplits: 1)
            if kv.count == 2 { values[String(kv[0])] = String(kv[1]) }
        }
        return (Int(values["pos"] ?? "") ?? -1, Int(values["dropped"] ?? "") ?? -1, values["state"] ?? "")
    }

    private func waitForPlaying(timeout: TimeInterval) -> Bool {
        let end = Date().addingTimeInterval(timeout)
        while Date() < end {
            if let p = playback(), p.state == "playing", p.pos >= 0 { return true }
            Thread.sleep(forTimeInterval: 0.5)
        }
        return false
    }

    /// Plays for a while and checks the picture keeps moving without dropping frames.
    private func checkPlays(_ label: String) {
        XCTAssertTrue(waitForPlaying(timeout: 40), "\(label): playback didn't start. Overlay: \(element("playbackProbe").label)")
        guard let first = playback() else { return XCTFail("no playback info") }
        Thread.sleep(forTimeInterval: 8)
        guard let later = playback() else { return XCTFail("no playback info") }
        shot("\(label) – playing")
        note("\(label) playback", "position \(first.pos)s → \(later.pos)s in 8 s, dropped frames while watching \(later.dropped - first.dropped) (\(later.dropped) since it started), state \(later.state)\n\(element("playbackProbe").label)")
        XCTAssertGreaterThanOrEqual(later.pos - first.pos, 6, "\(label): the video isn't keeping up")
        // About 190 frames in 8 s at 24 fps: no more than 5% of them dropped.
        XCTAssertLessThanOrEqual(later.dropped - first.dropped, 10, "\(label): too many dropped frames while playing")
    }

    /// A tap in the middle of the screen: shows or hides the player's controls.
    private func tapMiddle() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    private func closePlayer() {
        let close = element("closePlayer")
        // The test videos are 75 s long: by now the player may have reached the end and
        // closed itself (back on the details page), as it should.
        if element("playButton").exists { return }
        if !close.exists { tapMiddle() }
        if element("playButton").exists { return }
        XCTAssertTrue(close.waitForExistence(timeout: 5), "the player's close button")
        close.tap()
    }

    // MARK: Screens

    func test1Home() {
        launchHome()
        Thread.sleep(forTimeInterval: 3)
        shot("Home")
        XCTAssertTrue(app.staticTexts["Recently Added Movies"].exists)
        XCTAssertTrue(app.staticTexts["Frankenstein"].exists)
    }

    func test2LibraryAndDetails() {
        launchHome()
        openMovies()
        Thread.sleep(forTimeInterval: 2)
        shot("Movies library")
        element("item-1").tap()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15))
        Thread.sleep(forTimeInterval: 1.5)
        shot("Movie details")
        XCTAssertTrue(element("playButton").label.contains("Resume"), "a part-watched movie offers Resume")
    }

    func test3ShowSeasonEpisodes() {
        launchHome()
        app.tabBars.buttons["Library"].tap()
        element("library-TV Shows").tap()
        XCTAssertTrue(element("item-1000").waitForExistence(timeout: 15))
        element("item-1000").tap()
        XCTAssertTrue(element("item-1001").waitForExistence(timeout: 15), "seasons didn't load")
        shot("Show")
        element("item-1001").tap()
        XCTAssertTrue(element("episode-1113").waitForExistence(timeout: 15), "episodes didn't load")
        Thread.sleep(forTimeInterval: 1.5)
        shot("Season episodes")
    }

    func test4Search() {
        launchHome()
        app.tabBars.buttons["Search"].tap()
        let field = app.searchFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        // The keyboard takes a moment to come up on a slow machine.
        _ = app.keyboards.firstMatch.waitForExistence(timeout: 5)
        Thread.sleep(forTimeInterval: 1)
        field.typeText("santa")
        // A slow simulator can drop keystrokes: check what got typed, and type it again if not.
        if !((field.value as? String) ?? "").contains("santa") {
            let clear = field.buttons["Clear text"].firstMatch
            if clear.exists { clear.tap() }
            field.tap()
            field.typeText("santa")
        }
        XCTAssertTrue(element("item-2").waitForExistence(timeout: 20), "search found nothing (typed: \(field.value ?? ""))")
        Thread.sleep(forTimeInterval: 1.5)
        shot("Search")
        XCTAssertTrue(app.staticTexts["Movies"].exists, "results show their library")
    }

    // MARK: Playback

    /// An MP4 the device plays itself, resuming part-way.
    func test5PlayOriginalFile() {
        launchHome()
        openMovies()
        element("item-1").tap()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15))
        element("playButton").tap()
        checkPlays("Original file")
        XCTAssertTrue(element("playbackProbe").label.contains("Original file"))
        XCTAssertTrue(element("playbackProbe").label.contains("parallel"), "original files download over several connections")
        closePlayer()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 10), "back on the details page")
    }

    /// An MKV: the server repackages it as HLS.
    func test6PlayRepackaged() {
        launchHome()
        openMovies()
        element("item-2").tap()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15))
        element("playButton").tap()
        checkPlays("Repackaged stream")
        XCTAssertTrue(element("playbackProbe").label.contains("repackaged"))
        closePlayer()
    }

    /// An episode from its season, with the controls and the next-episode button.
    func test7PlayEpisode() {
        launchHome()
        app.tabBars.buttons["Library"].tap()
        element("library-TV Shows").tap()
        element("item-1000").tap()
        XCTAssertTrue(element("item-1001").waitForExistence(timeout: 15))
        element("item-1001").tap()
        XCTAssertTrue(element("episode-1114").waitForExistence(timeout: 15))
        element("episode-1114").tap()
        checkPlays("Episode")
        if !element("nextEpisode").exists { tapMiddle() }
        XCTAssertTrue(element("nextEpisode").waitForExistence(timeout: 5), "next episode button")
        shot("Player controls")
        closePlayer()
    }

    // MARK: Smoothness

    /// The app's frame counter (see FrameMonitor): refreshes drawn, and refreshes missed.
    private func frames() -> (drawn: Int, late: Int, worstMs: Int) {
        let label = element("frameStats").label
        var v: [String: Int] = [:]
        for pair in label.split(separator: " ") {
            let kv = pair.split(separator: "=")
            if kv.count == 2 { v[String(kv[0])] = Int(kv[1]) }
        }
        return (v["frames"] ?? 0, v["late"] ?? 0, v["worst"] ?? 0)
    }

    /// Runs [gesture] 5 times and reports how many screen refreshes were missed meanwhile.
    private func smoothness(_ name: String, reference: Bool = false, _ gesture: () -> Void) {
        XCTAssertTrue(element("frameStats").waitForExistence(timeout: 5))
        Thread.sleep(forTimeInterval: 1)
        let before = frames()
        for _ in 0..<5 { gesture() }
        Thread.sleep(forTimeInterval: 1)
        let after = frames()
        let drawn = after.drawn - before.drawn
        let late = after.late - before.late
        let share = drawn + late > 0 ? Double(late) * 100 / Double(drawn + late) : 0
        note("\(name) smoothness", String(format: "%d frames drawn, %d late (%.1f%%), worst gap %d ms", drawn, late, share, after.worstMs))
        XCTAssertGreaterThan(drawn, 0, "the frame counter isn't running")
        // Simulators on build machines draw far slower than an iPhone: on an Intel build Mac
        // even the plain Settings list (test12, measured the same way) misses about half its
        // frames. Compare with that; this limit only catches a screen that's badly broken.
        if !reference { XCTAssertLessThan(share, 70, "\(name): scrolling stutters") }
    }

    /// Scrolling the home screen up and down.
    func test8HomeScrollSmoothness() {
        app.launchArguments.append("-StreamGoFrameMonitor")
        launchHome()
        Thread.sleep(forTimeInterval: 3)
        let scroll = element("homeScroll")
        smoothness("Home") {
            scroll.swipeUp(velocity: .fast)
            scroll.swipeDown(velocity: .fast)
        }
    }

    /// Flicking through 300 movies, loading pages and posters as it goes.
    func test9LibraryScrollSmoothness() {
        app.launchArguments.append("-StreamGoFrameMonitor")
        launchHome()
        openMovies()
        Thread.sleep(forTimeInterval: 2)
        let grid = element("libraryGrid")
        smoothness("Movies library") {
            grid.swipeUp(velocity: .fast)
            grid.swipeUp(velocity: .fast)
        }
        shot("Movies after scrolling")
    }

    /// A row of posters, sideways.
    func test10RowScrollSmoothness() {
        app.launchArguments.append("-StreamGoFrameMonitor")
        launchHome()
        Thread.sleep(forTimeInterval: 3)
        let row = app.scrollViews.element(boundBy: 1)
        smoothness("Poster row") {
            row.swipeLeft(velocity: .fast)
            row.swipeRight(velocity: .fast)
        }
    }

    /// For comparison: the Settings screen, a plain list with no pictures. Whatever stutter
    /// this shows comes from the machine the tests run on, not from StreamGo's screens.
    func test12ReferenceListSmoothness() {
        app.launchArguments.append("-StreamGoFrameMonitor")
        launchHome()
        app.tabBars.buttons["Settings"].tap()
        Thread.sleep(forTimeInterval: 2)
        let list = app.collectionViews.firstMatch.exists ? app.collectionViews.firstMatch : app.tables.firstMatch
        smoothness("Reference (Settings list)", reference: true) {
            list.swipeUp(velocity: .fast)
            list.swipeDown(velocity: .fast)
        }
    }

    /// Several connections with small pieces (128 KB) and small hand-overs to the player, so a
    /// short video means many pieces and many requests, plus jumps back and forth.
    func test13ParallelDownloadManyPieces() {
        app.launchArguments += ["-StreamGoChunkSize", "131072", "-StreamGoLoaderCap", "300000", "-StreamGoConnections", "4"]
        launchHome()
        openMovies()
        element("item-4").tap()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15))
        element("playButton").tap()
        checkPlays("Parallel download, small pieces")
        let stats = element("playbackProbe").label
        XCTAssertTrue(stats.contains("Connections: 4 parallel"), stats)
        // Back 10 s and on again: the player asks for other parts of the file.
        if !element("closePlayer").exists { tapMiddle() }
        app.buttons["Back 10 seconds"].firstMatch.tap()
        Thread.sleep(forTimeInterval: 3)
        guard let after = playback() else { return XCTFail("no playback info") }
        note("Parallel download after jumping back", "position \(after.pos)s, state \(after.state)")
        XCTAssertEqual(after.state, "playing", "playing again after jumping back")
        closePlayer()
    }

    /// One connection: the player fetches the file itself, as before.
    func test14SingleConnection() {
        app.launchArguments += ["-StreamGoConnections", "1"]
        launchHome()
        openMovies()
        element("item-5").tap()
        XCTAssertTrue(element("playButton").waitForExistence(timeout: 15))
        element("playButton").tap()
        checkPlays("One connection")
        XCTAssertTrue(element("playbackProbe").label.contains("player's own"))
        closePlayer()
    }

    /// Every theme, picked in Settings: Home is shown in each, and the choice is kept.
    func test15Themes() {
        launchHome()
        for id in ["aurora", "oled", "slate", "glass", "frost"] {
            app.tabBars.buttons["Settings"].tap()
            let swatch = element("theme-\(id)")
            if !swatch.waitForExistence(timeout: 5) { app.swipeUp() }
            XCTAssertTrue(swatch.waitForExistence(timeout: 10), "theme \(id) in Settings")
            if id == "aurora" { shot("Settings") }
            swatch.tap()
            app.tabBars.buttons["Home"].tap()
            XCTAssertTrue(app.staticTexts["Continue Watching"].waitForExistence(timeout: 20))
            Thread.sleep(forTimeInterval: 2)
            shot("Theme \(id)")
        }
        // Kept after the app is started again; then back to the usual theme for the other tests.
        app.terminate()
        launchHome()
        app.tabBars.buttons["Settings"].tap()
        XCTAssertTrue(element("theme-frost").waitForExistence(timeout: 10))
        XCTAssertTrue(element("theme-frost").isSelected, "the last theme picked is kept")
        element("theme-glass").tap()
    }

    /// From launch to a usable home screen. (On a build machine's simulator this is far
    /// slower than on an iPhone; it only catches a start-up that hangs.)
    func test11LaunchTime() {
        let started = Date()
        launchHome()
        let seconds = Date().timeIntervalSince(started)
        note("Launch", String(format: "home screen ready %.1f s after launch", seconds))
        XCTAssertLessThan(seconds, 75)
    }
}
