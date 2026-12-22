import SwiftUI
import UIKit

/// Counts screen refreshes the app was too busy to draw in time while scrolling ("late
/// frames": the stutter you see). Only runs when the smoothness tests start the app with
/// -StreamGoFrameMonitor; they read the counts through FrameProbe.
final class FrameMonitor: NSObject {
    static let shared = FrameMonitor()

    private var link: CADisplayLink?
    private var last: CFTimeInterval = 0
    private var frames = 0
    private var late = 0
    private var worstMs = 0.0

    var summary: String { "frames=\(frames) late=\(late) worst=\(Int(worstMs))" }

    func start() {
        guard link == nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(step(_:)))
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    @objc private func step(_ link: CADisplayLink) {
        // Only while something is scrolling (the main run loop is in its tracking mode then):
        // the pauses the test driver causes between gestures, while the app is idle, aren't
        // counted.
        let scrolling = RunLoop.current.currentMode == .tracking
        defer { last = scrolling ? link.timestamp : 0 }
        guard scrolling, last > 0 else { return }
        let gap = link.timestamp - last
        let expected = link.duration > 0 ? link.duration : 1.0 / 60
        frames += 1
        if gap > expected * 1.5 {
            late += max(1, Int((gap / expected).rounded()) - 1)
            worstMs = max(worstMs, gap * 1000)
        }
    }
}

/// A tiny invisible element whose label is the frame counts at the moment the tests read it
/// (nothing is redrawn, so it doesn't disturb what it measures).
struct FrameProbe: UIViewRepresentable {
    final class ProbeView: UIView {
        override var accessibilityLabel: String? {
            get { FrameMonitor.shared.summary }
            set {}
        }
    }

    func makeUIView(context: Context) -> ProbeView {
        let view = ProbeView()
        view.isAccessibilityElement = true
        view.accessibilityIdentifier = "frameStats"
        view.isUserInteractionEnabled = false
        view.alpha = 0.02
        view.backgroundColor = .black
        FrameMonitor.shared.start()
        return view
    }

    func updateUIView(_ view: ProbeView, context: Context) {}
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
