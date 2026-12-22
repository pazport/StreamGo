import SwiftUI
import UIKit

/// Counts screen refreshes the app was too busy to draw in time ("late frames": the stutter
/// you see while scrolling). Only runs under the UI tests, which read it to judge smoothness.
final class FrameMonitor: ObservableObject {
    static let shared = FrameMonitor()

    @Published private(set) var summary = "frames=0 late=0 worst=0"
    private var link: CADisplayLink?
    private var timer: Timer?
    private var last: CFTimeInterval = 0
    private var frames = 0
    private var late = 0
    private var worstMs = 0.0

    func start() {
        guard link == nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(step(_:)))
        link.add(to: .main, forMode: .common)
        self.link = link
        let timer = Timer(timeInterval: 0.5, repeats: true) { [weak self] _ in self?.publish() }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    @objc private func step(_ link: CADisplayLink) {
        defer { last = link.timestamp }
        guard last > 0 else { return }
        let gap = link.timestamp - last
        let expected = link.duration > 0 ? link.duration : 1.0 / 60
        frames += 1
        if gap > expected * 1.5 {
            late += max(1, Int((gap / expected).rounded()) - 1)
            worstMs = max(worstMs, gap * 1000)
        }
    }

    private func publish() {
        summary = "frames=\(frames) late=\(late) worst=\(Int(worstMs))"
    }
}

/// An all-but-invisible label the UI tests read the frame counts from.
struct FrameStatsLabel: View {
    @ObservedObject var monitor = FrameMonitor.shared
    var body: some View {
        Text(monitor.summary)
            .font(.system(size: 4))
            .opacity(0.02)
            .allowsHitTesting(false)
            .accessibilityIdentifier("frameStats")
            .onAppear { monitor.start() }
    }
}

/// Turns the iPhone to landscape for video, and back afterwards. (iPads keep whatever way up
/// they're held.)
final class AppDelegate: NSObject, UIApplicationDelegate {
    static var orientations: UIInterfaceOrientationMask = .allButUpsideDown

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        Self.orientations
    }

    @MainActor static func lock(_ mask: UIInterfaceOrientationMask) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        orientations = mask
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
            scene.windows.first?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        }
    }
}
