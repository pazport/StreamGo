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

The release build is signed with the debug key so it installs straight away. Set up your own
signing key before you share it with anyone else.

GitHub Actions (`.github/workflows/build.yml`) runs the tests and uploads the APK as a build artifact on every push.

## Not affiliated

FlixGoPlxy is an independent app. It is not made, endorsed or supported by Plex, Inc.
"Plex" is a trademark of Plex, Inc. and is used here only to describe compatibility.
