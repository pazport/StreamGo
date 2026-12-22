// swift-tools-version:5.9
// StreamGo's Plex logic for iPhone and iPad: models, the Plex API and playback choices.
// Free of UIKit/SwiftUI, so its tests also run on Linux: swift test
import PackageDescription

let package = Package(
    name: "StreamGoKit",
    platforms: [.iOS(.v16), .macOS(.v13), .tvOS(.v16)],
    products: [.library(name: "StreamGoKit", targets: ["StreamGoKit"])],
    targets: [
        .target(name: "StreamGoKit"),
        .testTarget(name: "StreamGoKitTests", dependencies: ["StreamGoKit"]),
    ]
)
