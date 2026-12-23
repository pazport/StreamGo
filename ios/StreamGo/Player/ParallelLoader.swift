import AVFoundation
import UniformTypeIdentifiers
import StreamGoKit

/// Feeds Apple's player an original file that StreamGo downloads itself, over several
/// connections at once (ParallelReader). The player is given the file's address with a
/// "streamgo-" scheme, which makes it ask this loader for the bytes instead of fetching them.
final class ParallelLoader: NSObject, AVAssetResourceLoaderDelegate {
    static let prefix = "streamgo-"

    let reader: ParallelReader
    let queue = DispatchQueue(label: "app.streamgo.loader")
    /// Most bytes handed over per request of the player's: it asks again for the rest when it
    /// wants more, so a long film isn't pulled into memory all at once.
    let perRequest: Int64
    private var tasks: [ObjectIdentifier: Task<Void, Never>] = [:]

    init(url: URL, connections: Int, chunkSize: Int64, perRequest: Int64) {
        reader = ParallelReader(url: url, connections: connections, chunkSize: chunkSize)
        self.perRequest = perRequest
    }

    /// The address to give the player.
    static func playerURL(for url: URL) -> URL? {
        guard var parts = URLComponents(url: url, resolvingAgainstBaseURL: false), let scheme = parts.scheme else { return nil }
        parts.scheme = prefix + scheme
        return parts.url
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader, shouldWaitForLoadingOfRequestedResource loadingRequest: AVAssetResourceLoadingRequest) -> Bool {
        let key = ObjectIdentifier(loadingRequest)
        let task = Task { [weak self] in
            await self?.serve(loadingRequest)
            self?.queue.async { self?.tasks[key] = nil }
        }
        tasks[key] = task
        return true
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader, didCancel loadingRequest: AVAssetResourceLoadingRequest) {
        tasks.removeValue(forKey: ObjectIdentifier(loadingRequest))?.cancel()
    }

    func cancelAll() {
        queue.async { [self] in
            tasks.values.forEach { $0.cancel() }
            tasks.removeAll()
        }
    }

    private func serve(_ request: AVAssetResourceLoadingRequest) async {
        do {
            let info = try await reader.info()
            if let content = request.contentInformationRequest {
                let type = info.contentType.flatMap { UTType(mimeType: $0)?.identifier } ?? UTType.mpeg4Movie.identifier
                queue.sync {
                    content.contentType = type
                    content.contentLength = info.length
                    content.isByteRangeAccessSupported = true
                }
            }
            if let data = request.dataRequest {
                let start = data.currentOffset > 0 ? data.currentOffset : data.requestedOffset
                let wanted = data.requestsAllDataToEndOfResource ? info.length : data.requestedOffset + Int64(data.requestedLength)
                let end = min(info.length, wanted, start + perRequest)
                for try await piece in reader.read(from: start, to: end) {
                    if Task.isCancelled { return }
                    queue.sync { data.respond(with: piece) }
                }
            }
            if Task.isCancelled { return }
            queue.sync { request.finishLoading() }
        } catch {
            if Task.isCancelled || error is CancellationError { return }
            queue.sync { request.finishLoading(with: error) }
        }
    }
}
