import SwiftUI
import StreamGoKit

/// A thin bar along the bottom of a picture: how far through a title is.
struct ProgressStrip: View {
    let value: Double
    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Rectangle().fill(Color.black.opacity(0.55))
                Rectangle().fill(Theme.accent).frame(width: geo.size.width * value)
            }
        }
        .frame(height: 4)
    }
}

/// A white tick on a dark circle: watched.
struct WatchedTick: View {
    var body: some View {
        Image(systemName: "checkmark")
            .font(.system(size: 11, weight: .bold))
            .foregroundStyle(.white)
            .frame(width: 22, height: 22)
            .background(Circle().fill(Color.black.opacity(0.65)))
            .accessibilityLabel("Watched")
    }
}

/// Unwatched episodes left in a show or season.
struct CountBadge: View {
    let count: Int
    var body: some View {
        Text("\(count)")
            .font(.caption2.weight(.bold))
            .padding(.horizontal, 7).padding(.vertical, 3)
            .background(Capsule().fill(Theme.accent2))
            .foregroundStyle(.white)
    }
}

/// A poster with its title underneath. [width] nil fills the grid column.
struct PosterCard: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    var width: CGFloat? = nil
    var showLibrary = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Color.clear
                .aspectRatio(2.0 / 3.0, contentMode: .fit)
                .overlay(RemoteImage(url: app.imageURL(item.posterPath, width: 300, height: 450)))
                .overlay(alignment: .bottom) { if let p = item.progress { ProgressStrip(value: p) } }
                .overlay(alignment: .topTrailing) {
                    Group {
                        if let left = item.unwatchedCount { CountBadge(count: left) }
                        else if item.isWatched { WatchedTick() }
                    }
                    .padding(6)
                }
                .overlay { if Theme.current.gloss > 0 { Theme.cardGloss.allowsHitTesting(false) } }
                .clipShape(RoundedRectangle(cornerRadius: Theme.cardRadius, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: Theme.cardRadius, style: .continuous).stroke(Theme.edge, lineWidth: 1))
            Text(item.displayTitle)
                .font(.footnote.weight(.semibold))
                .lineLimit(1)
            if let sub = item.subtitle {
                Text(sub).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            if showLibrary, let lib = item.librarySectionTitle {
                Text(lib).font(.caption2).foregroundStyle(.tertiary).lineLimit(1)
            }
        }
        .frame(width: width)
        .contentShape(Rectangle())
    }
}

/// A wide picture with the title under it: Continue Watching and episodes.
struct WideCard: View {
    @EnvironmentObject var app: AppModel
    let item: Metadata
    var width: CGFloat = 250

    var picture: String? {
        item.type == "episode" ? (item.thumb ?? item.art) : (item.art ?? item.thumb)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Color.clear
                .aspectRatio(16.0 / 9.0, contentMode: .fit)
                .overlay(RemoteImage(url: app.imageURL(picture, width: 500, height: 282)))
                .overlay(alignment: .bottom) { if let p = item.progress { ProgressStrip(value: p) } }
                .overlay(alignment: .topTrailing) { if item.isWatched { WatchedTick().padding(6) } }
                .clipShape(RoundedRectangle(cornerRadius: Theme.cardRadius, style: .continuous))
            Text(item.displayTitle).font(.footnote.weight(.semibold)).lineLimit(1)
            if let sub = item.subtitle { Text(sub).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
        }
        .frame(width: width)
        .contentShape(Rectangle())
    }
}

/// A titled row that scrolls sideways.
struct ShelfRow<Content: View>: View {
    let title: String
    let content: Content

    init(_ title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title).font(.title3.weight(.bold)).padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }
                    .padding(.horizontal)
            }
        }
    }
}
