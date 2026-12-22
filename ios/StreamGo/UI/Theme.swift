import SwiftUI
import StreamGoKit

/// StreamGo's look: deep navy, cyan to violet accents (as on Android and Roku).
enum Theme {
    static let background = Color(red: 0.027, green: 0.043, blue: 0.094)
    static let surface = Color(red: 0.11, green: 0.14, blue: 0.22)
    static let accent = Color(red: 0.133, green: 0.827, blue: 0.933)
    static let accent2 = Color(red: 0.545, green: 0.361, blue: 0.965)
    static let gradient = LinearGradient(colors: [accent, accent2], startPoint: .leading, endPoint: .trailing)
}

/// The app's background: navy with soft blue and violet glows.
struct AppBackground: View {
    var body: some View {
        ZStack {
            Theme.background
            RadialGradient(colors: [Color.blue.opacity(0.28), .clear], center: .topLeading, startRadius: 0, endRadius: 520)
            RadialGradient(colors: [Theme.accent2.opacity(0.22), .clear], center: .bottomTrailing, startRadius: 0, endRadius: 560)
        }
        .ignoresSafeArea()
    }
}

struct Logo: View {
    var size: CGFloat = 34
    var body: some View {
        Text("StreamGo")
            .font(.system(size: size, weight: .heavy, design: .rounded))
            .foregroundStyle(Theme.gradient)
            .accessibilityLabel("StreamGo")
    }
}

/// A message with a retry button, for when something didn't load.
struct ErrorBox: View {
    let message: String
    let retry: () -> Void
    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "exclamationmark.triangle").font(.largeTitle).foregroundStyle(.secondary)
            Text(message).multilineTextAlignment(.center).foregroundStyle(.secondary)
            Button("Try again", action: retry).buttonStyle(.borderedProminent)
        }
        .frame(maxWidth: .infinity)
        .padding(32)
    }
}

extension View {
    /// The screens every tab can open: a title's page or a library.
    func withRoutes() -> some View {
        navigationDestination(for: Route.self) { route in
            switch route {
            case .item(let m): DetailsView(item: m)
            case .library(let d): LibraryGridView(section: d)
            }
        }
    }
}

enum Route: Hashable {
    case item(Metadata)
    case library(Directory)
}
