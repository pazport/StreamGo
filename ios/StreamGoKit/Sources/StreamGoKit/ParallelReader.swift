import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Reads a file from the server over several connections at once: the file is cut into
/// chunks, up to `connections` of them download side by side, and they're handed on in order.
/// That's much quicker than one connection on links that hold each connection back (remote
/// streaming, busy Wi-Fi). Chunks are shared between reads and the last few kept, so the
/// player's overlapping and repeated requests don't download the same bytes twice.
public final class ParallelReader {
    public let url: URL
    public let connections: Int
    public let chunkSize: Int64
    let session: URLSession
    let headers: [String: String]
    let store: ChunkStore

    /// Requests open right now, and bytes downloaded so far (for Playback info).
    public var busyConnections: Int { counters.busy }
    public var bytesReceived: Int64 { counters.bytes }
    let counters = Counters()

    public init(url: URL, connections: Int, chunkSize: Int64 = 2 * 1024 * 1024, headers: [String: String] = [:], session: URLSession? = nil) {
        self.url = url
        self.connections = max(1, connections)
        self.chunkSize = max(16 * 1024, chunkSize)
        self.headers = headers
        if let session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.default
            config.httpMaximumConnectionsPerHost = max(4, connections + 2)
            config.timeoutIntervalForRequest = 30
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            config.urlCache = nil
            self.session = URLSession(configuration: config)
        }
        store = ChunkStore(keep: max(8, self.connections * 3))
    }

    /// The file's size and type, from a 1-byte request. Remembered after the first time.
    public func info() async throws -> (length: Int64, contentType: String?) {
        if let known = await store.info { return known }
        var request = URLRequest(url: url)
        headers.forEach { request.setValue($0.value, forHTTPHeaderField: $0.key) }
        request.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        let (_, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw PlexError.http((response as? HTTPURLResponse)?.statusCode ?? 0, url.path)
        }
        var length = http.expectedContentLength
        if let range = http.value(forHTTPHeaderField: "Content-Range"), let total = range.split(separator: "/").last.flatMap({ Int64($0) }) {
            length = total
        }
        let found = (length, http.value(forHTTPHeaderField: "Content-Type"))
        await store.setInfo(found)
        return found
    }

    /// Bytes [start, end) in order, as they arrive.
    public func read(from start: Int64, to end: Int64) -> AsyncThrowingStream<Data, Error> {
        AsyncThrowingStream { continuation in
            let task = Task {
                do {
                    guard end > start else { return continuation.finish() }
                    let first = start / chunkSize
                    let last = (end - 1) / chunkSize
                    var next = first
                    var window: [Int64: Task<Data, Error>] = [:]
                    for index in first...last {
                        // Keep up to `connections` chunks downloading ahead.
                        while next <= last && next < index + Int64(connections) {
                            let k = next
                            window[k] = Task { try await self.chunk(k) }
                            next += 1
                        }
                        let data = try await window.removeValue(forKey: index)!.value
                        try Task.checkCancellation()
                        let chunkStart = index * chunkSize
                        let from = Int(max(0, start - chunkStart))
                        let to = Int(min(Int64(data.count), end - chunkStart))
                        if to > from { continuation.yield(data.subdata(in: from..<to)) }
                        if Int64(data.count) < chunkSize { break } // the file ends here
                    }
                    window.values.forEach { $0.cancel() }
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    /// One chunk: from the store if it's there or on its way, else downloaded.
    func chunk(_ index: Int64) async throws -> Data {
        try await store.chunk(index) { [self] in try await download(index) }
    }

    private func download(_ index: Int64) async throws -> Data {
        let from = index * chunkSize
        var request = URLRequest(url: url)
        headers.forEach { request.setValue($0.value, forHTTPHeaderField: $0.key) }
        request.setValue("bytes=\(from)-\(from + chunkSize - 1)", forHTTPHeaderField: "Range")
        var attempt = 0
        while true {
            counters.add(busy: 1)
            do {
                let (data, response) = try await session.data(for: request)
                counters.add(busy: -1, bytes: Int64(data.count))
                let code = (response as? HTTPURLResponse)?.statusCode ?? 0
                if code == 206 { return data }
                // A server that ignores ranges sends the whole file: take this chunk's part.
                if code == 200 {
                    let lo = Int(min(from, Int64(data.count)))
                    let hi = Int(min(from + chunkSize, Int64(data.count)))
                    return data.subdata(in: lo..<hi)
                }
                if code == 416 { return Data() } // past the end
                throw PlexError.http(code, url.path)
            } catch {
                counters.add(busy: -1)
                attempt += 1
                if error is CancellationError || Task.isCancelled || attempt >= 3 { throw error }
                try await Task.sleep(nanoseconds: UInt64(attempt) * 400_000_000)
            }
        }
    }
}

/// Chunks downloaded or on their way, shared by every read of one file; the most recent kept.
actor ChunkStore {
    private var done: [Int64: Data] = [:]
    private var order: [Int64] = []
    private var pending: [Int64: Task<Data, Error>] = [:]
    private let keep: Int
    private(set) var info: (length: Int64, contentType: String?)?

    init(keep: Int) { self.keep = keep }

    func setInfo(_ value: (length: Int64, contentType: String?)) { info = value }

    func chunk(_ index: Int64, download: @escaping @Sendable () async throws -> Data) async throws -> Data {
        if let data = done[index] { return data }
        let task: Task<Data, Error>
        if let running = pending[index] {
            task = running
        } else {
            task = Task { try await download() }
            pending[index] = task
        }
        do {
            let data = try await task.value
            pending[index] = nil
            remember(index, data)
            return data
        } catch {
            pending[index] = nil
            throw error
        }
    }

    private func remember(_ index: Int64, _ data: Data) {
        if done[index] == nil { order.append(index) }
        done[index] = data
        while order.count > keep {
            done[order.removeFirst()] = nil
        }
    }
}

/// Counts shared between threads.
final class Counters {
    private let lock = NSLock()
    private var _busy = 0
    private var _bytes: Int64 = 0
    var busy: Int { lock.lock(); defer { lock.unlock() }; return _busy }
    var bytes: Int64 { lock.lock(); defer { lock.unlock() }; return _bytes }
    func add(busy: Int, bytes: Int64 = 0) {
        lock.lock(); _busy += busy; _bytes += bytes; lock.unlock()
    }
}
