import SwiftUI
import StreamGoKit

/// Sign in with a code entered at plex.tv/link, or on this device in the browser.
struct SignInView: View {
    @EnvironmentObject var app: AppModel
    @Environment(\.openURL) private var openURL
    @State private var pin: Pin?
    @State private var error: String?
    @State private var attempt = 0

    var body: some View {
        ZStack {
            AppBackground()
            VStack(spacing: 22) {
                Logo(size: 44)
                Text("Sign in with your Plex account").font(.title2.weight(.bold)).multilineTextAlignment(.center)
                if let pin {
                    VStack(spacing: 8) {
                        Text("On another device, go to").foregroundStyle(.secondary)
                        Text("plex.tv/link").font(.title3.weight(.bold)).foregroundStyle(Theme.accent)
                        Text("and enter this code:").foregroundStyle(.secondary)
                        Text(pin.code)
                            .font(.system(size: 52, weight: .heavy, design: .rounded))
                            .kerning(6)
                            .accessibilityIdentifier("pinCode")
                    }
                    Button {
                        openURL(app.client.authURL(pin))
                    } label: {
                        Label("Sign in on this device", systemImage: "safari").frame(maxWidth: 320)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                    ProgressView("Waiting for you to sign in…").foregroundStyle(.secondary)
                } else if let error {
                    ErrorBox(message: error) { attempt += 1 }
                } else {
                    ProgressView()
                }
            }
            .padding(28)
        }
        .task(id: attempt) { await signIn() }
    }

    private func signIn() async {
        error = nil
        pin = nil
        do {
            let created = try await app.client.createPin()
            pin = created
            // Codes last about 15 minutes.
            for _ in 0..<450 {
                try await Task.sleep(nanoseconds: 2_000_000_000)
                let checked = try await app.client.checkPin(created.id)
                if let token = checked.authToken {
                    app.signedIn(token: token)
                    return
                }
            }
            pin = nil
            error = "The code has expired."
        } catch is CancellationError {
        } catch {
            pin = nil
            self.error = "Couldn't reach plex.tv: \(error.localizedDescription)"
        }
    }
}

/// The servers on the account; picking one finds the best address that answers.
struct ServerPickerView: View {
    @EnvironmentObject var app: AppModel
    @State private var servers: [PlexResource] = []
    @State private var loading = true
    @State private var connecting: String?
    @State private var error: String?

    var body: some View {
        NavigationStack {
            List {
                if loading { HStack { Spacer(); ProgressView(); Spacer() } }
                ForEach(servers) { s in
                    Button {
                        Task { await connect(s) }
                    } label: {
                        HStack(spacing: 14) {
                            Image(systemName: "server.rack").font(.title2).foregroundStyle(Theme.accent)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.name).font(.headline).foregroundStyle(.primary)
                                Text(s.owned ? "Your server" : "Shared with you").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if connecting == s.id { ProgressView() }
                        }
                        .padding(.vertical, 6)
                    }
                    .disabled(connecting != nil)
                }
                if !loading && servers.isEmpty && error == nil {
                    Text("No servers on this account yet.").foregroundStyle(.secondary)
                }
                if let error { Text(error).foregroundStyle(.red) }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .navigationTitle("Choose a server")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) { Button("Sign out") { app.signOut() } }
            }
            .refreshable { await load() }
            .task { await load() }
        }
    }

    private func load() async {
        guard let token = app.userToken else { return }
        loading = true
        error = nil
        defer { loading = false }
        do {
            servers = try await app.client.servers(userToken: token)
            if servers.count == 1 { await connect(servers[0]) }
        } catch {
            self.error = "Couldn't load your servers: \(error.localizedDescription)"
        }
    }

    private func connect(_ s: PlexResource) async {
        guard let userToken = app.userToken else { return }
        connecting = s.id
        error = nil
        defer { connecting = nil }
        if let uri = await app.client.pickConnection(s) {
            app.choose(PlexServer(uri: uri, token: s.accessToken ?? userToken, clientId: app.client.clientId, name: s.name, id: s.clientIdentifier))
        } else {
            error = "\(s.name) didn't answer on any of its addresses. Is it running?"
        }
    }
}
