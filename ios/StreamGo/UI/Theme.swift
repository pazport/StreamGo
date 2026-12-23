import SwiftUI
import StreamGoKit

/// One of StreamGo's looks, the same five as on Android and Roku.
struct Palette: Identifiable, Equatable {
    let id: String
    let name: String
    let about: String
    let dark: Bool
    let background: Color
    /// Two soft glows behind the screens (top-left, bottom-right); clear for none.
    let glowA: Color
    let glowB: Color
    let surface: Color
    let edge: Color
    let primary: Color
    let secondary: Color
    let secondaryText: Color
    /// A shine across the top-left of posters, 0 for none.
    let gloss: Double
    let cardRadius: CGFloat
}

extension Color {
    /// 0xAARRGGBB, as on Android.
    init(argb: UInt32) {
        self.init(.sRGB,
                  red: Double((argb >> 16) & 0xFF) / 255, green: Double((argb >> 8) & 0xFF) / 255,
                  blue: Double(argb & 0xFF) / 255, opacity: Double((argb >> 24) & 0xFF) / 255)
    }
}

enum Themes {
    static let glass = Palette(id: "glass", name: "Midnight Glass", about: "Glossy frosted glass, cyan to violet", dark: true,
        background: Color(argb: 0xFF070B18), glowA: Color(argb: 0x551D4ED8), glowB: Color(argb: 0x557C3AED),
        surface: Color(argb: 0xFF1C2438), edge: Color(argb: 0x24FFFFFF),
        primary: Color(argb: 0xFF22D3EE), secondary: Color(argb: 0xFF8B5CF6), secondaryText: Color(argb: 0xFF94A3B8),
        gloss: 0.32, cardRadius: 12)
    static let aurora = Palette(id: "aurora", name: "Aurora Gloss", about: "Vivid teal and pink, extra shine", dark: true,
        background: Color(argb: 0xFF0A0618), glowA: Color(argb: 0x660F766E), glowB: Color(argb: 0x66BE185D),
        surface: Color(argb: 0xFF261B42), edge: Color(argb: 0x38FFFFFF),
        primary: Color(argb: 0xFF2DD4BF), secondary: Color(argb: 0xFFEC4899), secondaryText: Color(argb: 0xFFC4B5FD),
        gloss: 0.5, cardRadius: 16)
    static let oled = Palette(id: "oled", name: "OLED Minimal", about: "Pure black and flat, saves power on OLED", dark: true,
        background: .black, glowA: .clear, glowB: .clear,
        surface: Color(argb: 0xFF1F1F1F), edge: .clear,
        primary: Color(argb: 0xFF22D3EE), secondary: Color(argb: 0xFF22D3EE), secondaryText: Color(argb: 0xFF8A8A8A),
        gloss: 0, cardRadius: 8)
    static let slate = Palette(id: "slate", name: "Slate Soft", about: "Soft grey-blue with a violet accent", dark: true,
        background: Color(argb: 0xFF1B1F2A), glowA: .clear, glowB: .clear,
        surface: Color(argb: 0xFF2C3244), edge: Color(argb: 0xFF2C3244),
        primary: Color(argb: 0xFF818CF8), secondary: Color(argb: 0xFF6366F1), secondaryText: Color(argb: 0xFF8B93A7),
        gloss: 0, cardRadius: 14)
    static let frost = Palette(id: "frost", name: "Frost Light", about: "Bright, icy and glossy", dark: false,
        background: Color(argb: 0xFFE8EEFB), glowA: Color(argb: 0xFFC7D2FE), glowB: Color(argb: 0xFFBAE6FD),
        surface: Color(argb: 0xFFEEF2FF), edge: Color(argb: 0xE6FFFFFF),
        primary: Color(argb: 0xFF4F46E5), secondary: Color(argb: 0xFF0EA5E9), secondaryText: Color(argb: 0xFF475569),
        gloss: 0.45, cardRadius: 12)

    static let all = [glass, aurora, oled, slate, frost]
    static func byId(_ id: String?) -> Palette { all.first { $0.id == id } ?? glass }
}

/// The colours screens use, from the theme picked in Settings. Changing it redraws the app.
enum Theme {
    static var current = Themes.glass

    static var background: Color { current.background }
    static var surface: Color { current.surface }
    static var accent: Color { current.primary }
    static var accent2: Color { current.secondary }
    static var edge: Color { current.edge }
    static var cardRadius: CGFloat { current.cardRadius }
    static var gradient: LinearGradient { LinearGradient(colors: [accent, accent2], startPoint: .leading, endPoint: .trailing) }

    /// The diagonal shine across the top-left of posters (none on flat themes).
    static var cardGloss: LinearGradient {
        LinearGradient(stops: [.init(color: .white.opacity(current.gloss * 0.8), location: 0),
                               .init(color: .white.opacity(0), location: 0.35)],
                       startPoint: .topLeading, endPoint: .bottomTrailing)
    }
}

/// The screen background: the theme's colour and its two soft glows.
struct AppBackground: View {
    var body: some View {
        ZStack {
            Theme.background
            RadialGradient(colors: [Theme.current.glowA, .clear], center: UnitPoint(x: 0.12, y: 0.05), startRadius: 0, endRadius: 520)
            RadialGradient(colors: [Theme.current.glowB, .clear], center: UnitPoint(x: 0.9, y: 0.95), startRadius: 0, endRadius: 560)
        }
        .ignoresSafeArea()
    }
}

/// A theme to pick: its background, glows and accent, so you see it before choosing.
struct ThemeSwatch: View {
    let palette: Palette
    let selected: Bool

    var body: some View {
        VStack(spacing: 6) {
            ZStack(alignment: .bottomLeading) {
                palette.background
                RadialGradient(colors: [palette.glowA, .clear], center: .topLeading, startRadius: 0, endRadius: 90)
                RadialGradient(colors: [palette.glowB, .clear], center: .bottomTrailing, startRadius: 0, endRadius: 90)
                RoundedRectangle(cornerRadius: 4)
                    .fill(LinearGradient(colors: [palette.primary, palette.secondary], startPoint: .leading, endPoint: .trailing))
                    .frame(width: 46, height: 8)
                    .padding(10)
                if palette.gloss > 0 {
                    LinearGradient(stops: [.init(color: .white.opacity(palette.gloss * 0.6), location: 0), .init(color: .clear, location: 0.4)],
                                   startPoint: .topLeading, endPoint: .bottomTrailing)
                }
            }
            .frame(width: 96, height: 64)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                .stroke(selected ? palette.primary : Color.gray.opacity(0.35), lineWidth: selected ? 3 : 1))
            .overlay(alignment: .topTrailing) {
                if selected {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(.white, palette.primary).padding(4)
                }
            }
            Text(palette.name).font(.caption.weight(selected ? .bold : .regular)).lineLimit(1)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(palette.name): \(palette.about)")
        .accessibilityAddTraits(selected ? .isSelected : [])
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
