# FlixGoPlxy

An Android client (phone and Android TV) for your own Plex Media Server, built with Kotlin,
Jetpack Compose and Media3 ExoPlayer.

## Features

- Sign in with your Plex account (plex.tv/link code or browser) and pick a server.
  The app tests every connection at once and uses the best one: local, then remote, then relay.
- Home (continue watching plus your server's hubs), Library (poster grid, sorting),
  Search, Details (seasons and episodes), resume position synced back to the server.
- **Buffer ahead:** keeps 120 s of video loaded ahead of the playhead by default
  (adjustable from 30 to 300 s in Settings). The player overlay shows the live "buffered ahead" figure.
- **Parallel connections:** streams and downloads use several HTTP range connections at
  once (4 by default, 1 to 16). See `player/ParallelHttpDataSource.kt` and
  `download/ParallelDownloader.kt`.
- Downloads for offline viewing, resumable after interruption.
- A 2 GB disk cache of streamed data, so seeking back doesn't re-download.
- Quality: Original (direct play) or a server transcode at 20/12/8/4/2 Mbps.

## How the two streaming features work

**Buffer ahead.** `PlaybackEngine.loadControl()` sets ExoPlayer's minimum buffer to the chosen
time (120 s) and the maximum to that plus 15 s. The buffer lives in RAM, so it is also capped by
"Buffer memory limit" (default 512 MB) and by 60% of the app's heap. For typical files
(1080p at about 10 Mbps, about 150 MB for 120 s) you get the full 120 s. For very high-bitrate files
(a 4K remux at 80 Mbps is about 1.2 GB for 120 s), the memory cap wins and the buffer is shorter.

**Parallel connections.** The file is cut into 2 MB chunks. N connections fetch chunks
at the same time, and a window of chunks is kept in flight ahead of the reader. The player still sees one
ordered stream. This speeds things up when a single connection can't fill your line: remote
access, high latency, relays or per-connection throttling. It cannot go faster than your server's
upload speed. If a server ignores range requests, the app falls back to one connection.
With transcoding, parallel fetching applies within each HLS segment.

## Build

Requirements: JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

## Releases

Every push to `main` runs the tests, builds the APK and publishes a new GitHub release with
the APK attached: v1.0.1, then v1.0.2, and so on. The workflow reads the latest release
tag and adds one. To jump to a new minor or major version, publish a release tagged for example
`v1.1.0` by hand; the next build continues from `v1.1.1`. Pull requests are built and tested
but not released.

## In-app updates

The installed app checks for a new version every 20 seconds while it's open, and when you tap
**Settings → Check for updates**. When it finds one, it downloads it, checks the SHA-256,
waits until nothing is playing, then installs it. You can turn this off in Settings.

- Android 12 and newer: the first in-app update asks you to confirm. Later updates install without a prompt.
- Android 11 and older: Android always asks you to confirm.
- The first time, Android asks you to let FlixGoPlxy "install unknown apps".

The app reads `version.json` from the latest release of the public repo
`pazport/flixgoplxy-releases`, which holds only APKs. This code repo stays private. One-time setup:

1. Create the public repo `pazport/flixgoplxy-releases` with a README, so it isn't empty.
2. Create a fine-grained personal access token: Repository access → only `flixgoplxy-releases`;
   Permissions → Contents: Read and write.
3. Add it to this repo as the Actions secret `RELEASES_TOKEN`.
4. Add the signing secrets (below). Updates are only published when the APK is signed with
   the real key, because Android rejects updates signed with a different key.

## Signing

Every release must be signed with the same key, so each new APK installs as an update over
the previous one. The key is never committed. The workflow reads it from GitHub secrets
(Settings, then Secrets and variables, then Actions):

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the keystore, base64-encoded (`base64 -w0 release.jks`) |
| `SIGNING_STORE_PASSWORD` | keystore password |
| `SIGNING_KEY_ALIAS` | `flixgoplxy` |
| `SIGNING_KEY_PASSWORD` | key password |

If the secrets are missing, the build falls back to a throwaway debug key, and Android won't install
that APK over one signed with the real key. Releases built that way are marked as such.

For local release builds, put the keystore and a `release.properties` file (`storeFile`,
`storePassword`, `keyAlias`, `keyPassword`) in `app/signing/`. That folder is git-ignored.
Keep a backup of the keystore: if you lose it, users have to uninstall the app to get updates.

## Not affiliated

FlixGoPlxy is an independent app. It is not made, endorsed or supported by Plex, Inc.
"Plex" is a trademark of Plex, Inc. and is used here only to describe compatibility.
