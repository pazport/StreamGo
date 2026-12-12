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
- **Details pages:** Cast & Crew with photos (tap a person to see everything they're in),
  the film's collection, "More with" the lead actor, related titles, ratings with their source,
  and a Details section (release date, studio, writers, video, audio, subtitles, file size).
- **Themes** (Settings → Appearance): Midnight Glass (glossy, default), Aurora Gloss (glossy),
  OLED Minimal, Slate Soft and Frost Light (glossy, light). The change applies at once.
- Quality: Original (direct play) or a server transcode at 20/12/8/4/2 Mbps.
- **4K playback:**
  - **Disk buffer:** the buffer-ahead target is also kept on storage, so 4K remuxes at 50–80 Mbps
    still get the full 120 s ahead, not just what fits in memory.
  - **Audio passthrough:** Dolby Digital, Dolby Digital+ (Atmos), TrueHD, DTS and DTS-HD are
    sent undecoded to a TV, soundbar or AV receiver that accepts them.
  - **Dolby Vision without a Dolby Vision decoder:** profiles 4, 7 and 8 (4K Blu-ray remuxes
    and most streaming rips) play their HDR10 picture directly in full 4K instead of being
    converted by the server. The stats overlay then shows "Dolby Vision 7, playing its HDR10
    layer". Profile 5 has no HDR10 picture inside, so on such devices it's still converted.
  - **FFmpeg audio decoders:** any audio the device can't decode or pass through itself
    (TrueHD, DTS, DTS-HD, E-AC3, Opus, FLAC and more) is decoded in the app, so the server never
    has to convert audio. The overlay shows "decoded (FFmpeg)" when this happens.
  - **mpv for difficult files** (Settings, on by default): when the main player
    can't decode a file's video (Dolby Vision profile 5, VC-1, MPEG-4 ASP/DivX, unusual codecs
    or containers), the file opens in the built-in mpv player at the same position. mpv shows
    Dolby Vision profile 5 in the correct colours (tone-mapped to SDR, decoded in software, so
    it can stutter on slower devices). If mpv can't play it either, the server converts it.
    mpv's controls: OK/Enter pauses, Left/Right seek 10 s back / 30 s forward, Up/Down show
    the controls.
  - **Hardware decoders first:** many TV boxes report their hardware video decoder as smaller
    than it is (say, 1080p), which would make Android pick its software decoder for 4K, and that
    can't keep up. The app always tries the hardware decoder first.
  - **Stall recovery:** if the player has plenty buffered but doesn't start, or the picture
    freezes, for 10 seconds, the file moves to mpv (or to server conversion) at the same point.
    mpv then has the hardware decoder draw straight to the screen (no subtitles in that mode).
    The stats overlay shows the player state, the video decoder (hardware or software) and
    frames shown/dropped.
  - **Automatic fallback:** if the device can't play a file, the server converts the audio only
    (the 4K/HDR video is kept as it is), or the video too if needed, and playback carries on
    from the same point.

## How the two streaming features work

**Buffer ahead.** `PlaybackEngine.loadControl()` sets ExoPlayer's minimum buffer to the chosen
time (120 s) and the maximum to that plus 15 s. The buffer lives in RAM, so it is also capped by
"Buffer memory limit" (default 512 MB) and by 60% of the app's heap. For typical files
(1080p at about 10 Mbps, about 150 MB for 120 s) you get the full 120 s. For very high-bitrate files
(a 4K remux at 80 Mbps is about 1.2 GB for 120 s), the memory cap wins, so with "Disk buffer
for 4K" on (the default), `player/DiskReadAhead.kt` downloads the rest of the 120 s into the disk
cache ahead of the playhead, over the same parallel connections. It holds at most 1.5 GB ahead
(or half the free storage, if less), and follows seeks. The overlay shows memory and disk
separately.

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

Settings → Updates:

- **Check for updates automatically:** on by default. Checks every 10 seconds while the app is
  open. You can set any interval in seconds, minutes, hours or days (minimum 10 seconds).
- **Install updates automatically:** on by default. When it's off, Home and Settings show an
  **Install update** button.
- **Check for updates now:** checks straight away.

The app reads `version.json` from this repo's latest release. It contains the version number,
the APK link, the APK's SHA-256 and the signing-key fingerprint. Before installing, the app checks the
download against the SHA-256 and waits until nothing is playing.

- Android 12 and newer: the first in-app update asks you to confirm. Later updates install without a prompt.
- Android 11 and older: Android always asks you to confirm.
- The first time, Android asks you to let FlixGoPlxy "install unknown apps".

Android only installs an update signed with the same key as the installed app. If a release is
signed with a different key, the app
says so and links to the release page instead of trying to install it.

## Roku channel

Each release also has a `FlixGoPlxy-Roku-vX.Y.Z.zip`. It's a sideloaded (developer) channel,
not one from the Roku Channel Store.

1. On the Roku remote press **Home ×3, Up ×2, Right, Left, Right, Left, Right**. Turn on
   developer mode, set a password and let the Roku restart. Note the IP address it shows.
2. On a computer on the same network, open `http://<roku-ip>` in a browser and sign in as
   `rokudev` with that password.
3. Upload the zip and press **Install**. The channel opens straight away and stays on the
   home screen.

To update, upload the newer zip the same way. A Roku holds one sideloaded channel at a time.

What it does: sign in with a code at plex.tv/link, pick a server, home rows and Continue
watching, libraries, search, show/season/episode pages, the Play button that resumes or goes to
the next episode, mark watched, playback with resume and progress reporting, switch user with
PIN, a quality setting and the same five themes.

How it differs from the Android app:

- Roku decides buffering itself, so there's no buffer size or parallel-connection setting.
- Files the Roku can't play directly are converted by the server, stepping down from direct
  play to converting audio, then to converting everything if playback fails.
- No downloads and no self-updating: install new versions from the release zip.

Source is in `roku/`. CI compile-checks it with BrighterScript, checks the component wiring
(`roku/tools/check_components.py`) and runs the logic tests in `roku/tests/`. The theme
images are made by `roku/tools/make_images.py`.

## Third-party software

The APK includes:

- [Media3 / ExoPlayer](https://github.com/androidx/media) (Apache 2.0).
- FFmpeg audio decoders: Jellyfin's build of the Media3 FFmpeg extension,
  [`org.jellyfin.media3:media3-ffmpeg-decoder`](https://github.com/jellyfin/jellyfin-androidx-media) (GPL-3.0).
- mpv: [`dev.jdtech.mpv:libmpv`](https://github.com/jarnedemeulemeester/libmpv-android) (GPL-3.0 or later),
  with FFmpeg and libplacebo.

The APK is ARM only (arm64-v8a and armeabi-v7a), which covers Android TVs, boxes and phones.

## License

FlixGoPlxy (the Android app and the Roku channel) is licensed under the
[GNU General Public License v3.0](LICENSE). The APK includes GPL-3.0 libraries, so it is
distributed under the same license.

## Not affiliated

FlixGoPlxy is an independent app. It is not made, endorsed or supported by Plex, Inc.
"Plex" is a trademark of Plex, Inc. and is used here only to describe compatibility.
