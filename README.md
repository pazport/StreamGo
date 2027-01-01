# StreamGo

A player for your own Plex Media Server, for Android phones and tablets, Amazon Fire TV,
Android TV and Google TV, Roku, iPhone and iPad, and Apple TV.

## Installing

Pick your device for step-by-step instructions:

- [Android phones and tablets](#android-phones-and-tablets)
- [Amazon Fire TV](#amazon-fire-tv-fire-tv-stick-stick-4k--4k-max-fire-tv-cube-fire-tv-smart-tvs) (Fire TV Stick, Stick 4K / 4K Max, Cube, Fire TV smart TVs)
- [NVIDIA Shield and other Android TV boxes](#nvidia-shield--shield-pro-and-other-android-tv-boxes)
- [Google TV](#google-tv-chromecast-with-google-tv-google-tv-streamer-google-tv-smart-tvs) (Chromecast with Google TV, Google TV Streamer, Google TV smart TVs)
- [Roku](#roku-roku-players-roku-streaming-sticks-roku-tvs-from-tcl-hisense-and-others) (players, Streaming Sticks, Roku TVs)
- [iPhone and iPad](#iphone-and-ipad)
- [Apple TV](#apple-tv)

### Download links

Always the newest version. The short links are the easiest to type on a TV remote.

| | Android, Fire TV, Android TV, Google TV | Roku | iPhone and iPad |
|:-|:-:|:-:|:-:|
| **Short link** | **pazport.github.io/StreamGo/a.apk** | **pazport.github.io/StreamGo/r.zip** | — |
| **Full link** | [StreamGo.apk](https://github.com/pazport/StreamGo/releases/latest/download/StreamGo.apk) | [StreamGo-Roku.zip](https://github.com/pazport/StreamGo/releases/latest/download/StreamGo-Roku.zip) | [StreamGo-iOS.ipa](https://github.com/pazport/StreamGo/releases/latest/download/StreamGo-iOS.ipa) |
| **QR code** | <img src="docs/qr-android.png" alt="QR code: Android download" width="160"> | <img src="docs/qr-roku.png" alt="QR code: Roku download" width="160"> | <img src="docs/qr-ios.png" alt="QR code: iPhone and iPad instructions" width="160"> |
| **Scanning it** | downloads the app | downloads the Roku channel | opens the iPhone instructions below |

Using **Jellyfin** or **Emby**? The Android app and the Roku channel work with them too: see
[Jellyfin and Emby](#jellyfin-and-emby).

Scan a code with a phone camera. All releases, with version numbers and what changed:
https://github.com/pazport/StreamGo/releases

The Android app needs **Android 5.1 or newer** on an ARM device. That covers almost every
phone, tablet, Fire TV and Android TV box still in use. On Android 7 and earlier (including Fire
OS 5 and 6) everything works except the built-in mpv player, which needs Android 8; files only mpv
could play are converted by the server instead. After the first install
it updates itself (see [In-app updates](#in-app-updates)).

### Android phones and tablets

1. Scan the Android QR code above with the phone's camera, or open
   **pazport.github.io/StreamGo/a.apk** in Chrome (or any browser).
2. When the download finishes, tap **Open** (or open it from the notification or the Files app).
3. Android asks to allow installs from this source: tap **Settings**, turn on **Allow from this
   source**, then go back.
4. Tap **Install**, then **Open**.

If Chrome warns that the file might be harmful, tap **Download anyway**. Google Play Protect may
also ask to scan the app; either choice lets you install it.

### Amazon Fire TV (Fire TV Stick, Stick 4K / 4K Max, Fire TV Cube, Fire TV smart TVs)

Works on Fire OS 5, 6, 7 and 8 (Settings → My Fire TV → About shows the version). If installing
says **"There was a problem parsing the package"**, the download didn't finish or you have a
version from before 1.0.79, which needed Fire OS 7: download it again.

1. **Turn on developer options.** Settings → My Fire TV → **About**, then press the select
   button on the first item (your device's name) **7 times** until it says you're a developer.
   (Older Fire TVs already show Developer Options; skip this step.)
2. **Install Downloader.** On the Fire TV home screen, search for **Downloader** (the orange
   icon, by AFTVnews) and install it. It's free.
3. **Allow Downloader to install apps.** Settings → My Fire TV → **Developer Options** →
   **Install unknown apps** → turn **Downloader** on. (Some versions call this "Apps from Unknown
   Sources": turn it on.)
4. Open Downloader, select the address box on the Home tab, and type
   **pazport.github.io/StreamGo/a.apk** (Downloader adds the `https://`). Select **Go**.
5. When it finishes downloading, select **Install**, then **Open** (or **Done**: StreamGo is
   then under Apps on the home screen; you can move it to the front row).
6. Back in Downloader you can **Delete** the downloaded file to free up space.

### NVIDIA Shield / Shield Pro and other Android TV boxes

1. In the Google Play Store on the Shield, install **Downloader** (by AFTVnews).
2. Open Downloader, type **pazport.github.io/StreamGo/a.apk** in the address box, and select **Go**.
3. The first time, Android TV asks to allow installs from Downloader: open **Settings**, turn on
   **Downloader**, then go back.
   (Or set it beforehand: Settings → Device Preferences → Security & restrictions →
   **Unknown sources** → Downloader on.)
4. Select **Install**, then **Open**.

Instead of Downloader you can copy the APK to a USB stick and open it with a file manager on
the box (for example **File Commander** or **X-plore** from the Play Store), or use the
**Send files to TV** app from a phone.

### Google TV (Chromecast with Google TV, Google TV Streamer, Google TV smart TVs)

Google TV hides the setting until developer mode is on:

1. Settings → System → **About**, then select **Android TV OS build** **7 times** until it says
   you're a developer.
2. Install **Downloader** from the Play Store (search with your voice or the search bar).
3. Settings → Apps → **Security & restrictions** → **Unknown sources** → turn **Downloader** on.
4. Follow steps 2 and 4 of the Shield instructions above.

### Roku (Roku players, Roku Streaming Sticks, Roku TVs from TCL, Hisense and others)

Roku has no APKs; the Roku channel is installed as a developer channel from a computer, phone
or tablet on the same home network. You need two things first: the Roku's **IP address** and
**developer mode** turned on.

#### Find your Roku's IP address

On the Roku, go to **Settings → Network → About**. The **IP address** is listed there, for
example `192.168.1.50`. Write it down; you'll use it below.

The address can change when the Roku or your router restarts. To stop that, give the Roku a fixed
(reserved) address in your router's settings, usually under DHCP or LAN.

#### Turn on developer mode

1. On the Roku remote, press, in order:
   **Home** 3 times, **Up** 2 times, then **Right, Left, Right, Left, Right**.
   Press them steadily, not too fast. If nothing happens, press Home and try again.
2. The **Developer Settings** screen opens. It also shows the Roku's address (for example
   `http://192.168.1.50`).
3. Select **Enable installer and restart**.
4. Scroll through the developer agreement and select **I Agree**.
5. Choose a **developer password** and write it down. The user name is always **rokudev**.
6. The Roku restarts. Developer mode stays on after restarts; you only do this once.

Forgot the password? Do the button sequence again and choose **Change password**.

#### Install the channel from a browser

1. **Download the Roku zip** (don't unzip it): open **pazport.github.io/StreamGo/r.zip** on a
   computer, or scan the Roku QR code above with a phone.
2. **Open the Roku's installer:** on the same computer or phone, type the Roku's address in a
   browser, e.g. `http://192.168.1.50`. Sign in with user name **rokudev** and your developer
   password.
3. Select **Upload**, pick `StreamGo-Roku.zip` (on a phone it's in Downloads), then select
   **Install with zip**. The channel opens on the TV straight away and appears on the Roku home
   screen.

To update, download the newer zip and do steps 2–3 again (the button says **Replace with
zip**). A Roku keeps one developer channel at a time; it stays after restarts but is removed by
a factory reset.

#### Install or update from a Windows PC with one command

This downloads the newest Roku zip and installs it on the Roku in one go. Open **PowerShell**
(Start menu → type `powershell`), paste the line below, change `192.168.1.50` to your Roku's IP
address and `yourpassword` to your developer password, then press Enter:

```powershell
$ip = "192.168.1.50"; $pw = "yourpassword"; $zip = "$env:TEMP\StreamGo-Roku.zip"; curl.exe -fL -o $zip "https://github.com/pazport/StreamGo/releases/latest/download/StreamGo-Roku.zip"; curl.exe -sS --digest -u "rokudev:$pw" -F "mysubmit=Install" -F "archive=@$zip;type=application/zip" "http://$ip/plugin_install" | Select-String -Pattern "Install Success|Identical|Failure|Error"; Remove-Item $zip
```

What it prints:

- **Install Success**: installed; the channel opens on the TV.
- **Identical**: the Roku already has this version; nothing to do.
- **Failure** or **Error**: it didn't install; the line says why.
- Nothing at all: the install didn't happen. Check the IP address, the developer password, that
  the Roku is on with developer mode enabled, and that the PC is on the same network.

Run the same line again any time to update. To have it done automatically every night, use the
updater below.

#### Automatic Roku updates

A Roku can't update a developer channel by itself, but a computer on the same network can do
it for you overnight. The updater script asks the Roku which version it has, and if there's a
newer release on GitHub it installs it, exactly as you would in the browser. If the Roku or the
computer is off, it tries again next time.

**Windows:** download [`roku-update.ps1`](tools/roku-updater/roku-update.ps1) (on that page,
**Download raw file**) to a folder you'll keep, e.g. `Documents\StreamGo`. Open PowerShell in
that folder (in File Explorer: File → Open Windows PowerShell, or type `powershell` in the
address bar) and run, with your Roku's address and developer password:

```bash
powershell -ExecutionPolicy Bypass -File .\roku-update.ps1 -Roku 192.168.1.50 -Password yourpassword -Schedule
```

That checks straight away and then every night at 04:00 (add `-At "02:30"` for another time).
If the PC is off at that time, it checks when it's next on. What it did is written to
`roku-update.log` in the same folder. To stop it: Task Scheduler → **StreamGo Roku update** (called **FlixGoPlxy Roku update** if you set it up before the rename) →
Delete.

**Linux, macOS, Raspberry Pi or a NAS** (needs `curl` and `cron`): download the script and set
it up with your Roku's address and developer password:

```bash
curl -fsSLO https://raw.githubusercontent.com/pazport/StreamGo/main/tools/roku-updater/roku-update.sh
```

```bash
sh roku-update.sh --install 192.168.1.50 yourpassword
```

That checks straight away and adds a cron job for 04:00 every night (for another time, put
`ROKU_UPDATE_AT="30 2"`, minute then hour, in front of the command). The settings are kept in
`~/.config/streamgo/roku-update.env`, readable only by you, and each run is logged to
`~/.config/streamgo/roku-update.log`. To remove it: `sh ~/.config/streamgo/roku-update.sh --uninstall`.

Set up an updater before the app was renamed from FlixGoPlxy? It keeps working as it is. To move it to the new name, run the setup command above again with the new script: it replaces the old task or cron job.

On Windows the password is stored in the scheduled task; on Linux in the settings file. Giving the Roku a
fixed address in your router's settings stops the address changing after a restart.

### iPhone and iPad

For iPhone and iPad with **iOS 16 or newer**. Apple doesn't let apps be installed from a
download link outside the App Store, so the first install takes a **Windows PC or Mac** and a
cable, using the free **Sideloadly** and your own Apple ID.

**On the PC (once)**

1. Install **iTunes** and **iCloud** from Apple's website (on Windows, the versions from
   apple.com, not the Microsoft Store ones: Sideloadly needs Apple's own).
2. Install **Sideloadly** from [sideloadly.io](https://sideloadly.io).
3. Download **[StreamGo-iOS.ipa](https://github.com/pazport/StreamGo/releases/latest/download/StreamGo-iOS.ipa)**.

**Install StreamGo**

1. Connect the iPhone or iPad with a cable, unlock it, and tap **Trust** if it asks.
2. Open Sideloadly: the iPhone shows at the top. Type your Apple ID email in **Apple account**.
3. Drag **StreamGo-iOS.ipa** onto the IPA icon, then select **Start**. Enter your Apple ID
   password (and the 2-factor code if asked) and wait for **Done**.

**On the iPhone (first time only)**

1. **Developer Mode** (iOS 16 and newer): Settings → Privacy & Security → **Developer Mode** →
   on. The iPhone restarts; then tap **Turn On**.
2. **Trust your Apple ID:** Settings → General → **VPN & Device Management** → your Apple ID →
   **Trust**.
3. Open StreamGo and sign in (see [First start](#first-start-all-devices)). When it asks to
   find devices on your local network, tap **Allow**, so it can reach your server at home.

**Good to know**

- **Every 7 days:** with a free Apple ID the app stops opening after 7 days until it's
  installed again (your settings stay). Sideloadly can do that for you: turn on its automatic
  refresh over Wi-Fi and leave it running on the PC, on the same Wi-Fi as the iPhone. A free
  Apple ID can have up to 3 apps installed this way.
- **Updates:** StreamGo says on Home when a newer version is out (Settings → Updates says what
  changed). Download the new StreamGo-iOS.ipa and install it the same way; it goes over the old
  one and keeps your settings.
- **AltStore or SideStore instead of Sideloadly:** these can install updates by themselves. Install StreamGo
  through them, then in StreamGo go to Settings → Updates → **Update automatically with
  AltStore** (or SideStore).
- **If Sideloadly says the app ID isn't available:** open its **Advanced options**, tick the
  option to change the bundle ID, and try again.
- **For everyone without a cable** (TestFlight or the App Store) a paid Apple Developer account
  ($99 a year) is needed.

The iPhone app is tested automatically on every change in Apple's iPhone simulator, against a
test server: browsing, search, playing original files and server streams, and how smoothly the
lists scroll. It's newer than the Android and Roku apps.

### Apple TV

For Apple TV HD and Apple TV 4K with **tvOS 16 or newer**. It's made for the Siri Remote: rows
of posters that lift as you move, and Apple TV's own player (swipe and click to scrub, audio and
subtitles in its menus, a **Next episode** button). Sign in with the plex.tv/link code shown on
the TV, or scan the QR code next to it with your phone.

Apple doesn't let apps be installed on an Apple TV from a download or with Sideloadly, so
there are two ways:

- **With a Mac (free):** Xcode installs it with your own Apple ID.
  1. On the Mac, install **Xcode** from the App Store, and [Homebrew](https://brew.sh), then
     in Terminal: `brew install xcodegen`.
  2. Get the code and make the Xcode project:
     `git clone https://github.com/pazport/StreamGo.git`, then
     `cd StreamGo/ios && xcodegen generate && open StreamGo.xcodeproj`.
  3. In Xcode: Settings → Accounts → add your Apple ID. Select the **StreamGoTV** target →
     **Signing & Capabilities** → tick **Automatically manage signing** and pick your Apple ID as
     the Team (change the bundle identifier if Xcode says it's taken).
  4. On the Apple TV: Settings → Remotes and Devices → **Remote App and Devices**. In Xcode:
     Window → **Devices and Simulators**, pick the Apple TV and enter the code it shows.
  5. Choose the **StreamGoTV** scheme and your Apple TV at the top of Xcode, and press **Run**.
  With a free Apple ID it stops opening after 7 days; press Run again to renew it. For a newer
  version, `git pull` in the StreamGo folder, `xcodegen generate`, and Run.
- **TestFlight (no Mac each time):** needs a paid Apple Developer account ($99 a year); then
  everyone installs it from the TestFlight app on the Apple TV, and updates come by themselves.

Each release also has **StreamGo-AppleTV.ipa** (unsigned, for signing tools) and
**StreamGo-AppleTV-Simulator.zip** (for the Apple TV simulator). The Apple TV app is tested
automatically on every change in Apple's Apple TV simulator, driven with the remote: Home,
libraries, a show's seasons and episodes, playing a film, and themes. It hasn't been tried on
a real Apple TV yet.

### Jellyfin and Emby

StreamGo also works with **Jellyfin** and **Emby** servers, as well as Plex:

- **Android, Fire TV, Android TV and Google TV**: in the normal StreamGo app.
- **Roku**: in the normal StreamGo channel.
- **iPhone, iPad and Apple TV**: Plex only for now.

(**StreamGo Beta**, pazport.github.io/StreamGo/b.apk, is a test version of the Android app that
installs alongside it, for trying changes before they reach everyone.)

The first time StreamGo opens on Android or Roku, it asks which to open: **Emby**, **Plex** or
**Jellyfin**. After that it opens straight into the one you used last. Each one remembers its
own sign-in.

- **Plex**: sign in with a code at plex.tv/link, as usual.
- **Jellyfin** or **Emby**: type the server's address (for example `192.168.1.20`, or the web
  address you use in a browser), your user name and your password. Leave the port out and
  8096, the usual one, is used; on a Roku that saves finding the `:` on the keyboard.

To change: tap or select your account picture (top right of Home) > **Switch servers**, then
pick Plex, Emby or Jellyfin. Under each picture it says which server it's signed in to; those
open straight away, with no need to sign in again, and StreamGo opens there next time. (On Android it's also in **Settings**.)
Signing out of one leaves the others signed in.

With Jellyfin and Emby you get home rows (Continue Watching, Next Up, Recently Added), your
libraries with sorting and filters, collections, search, details, seasons and episodes,
playback (the original file, or converted by the server when needed), resume points and
watched marks. Not yet: browsing by actor, and searching several servers at once.

Both apps were tested against a real Jellyfin 12.4 server. On Android: signing in, home,
libraries, details, seasons and episodes, search, the file and the server's converted stream,
resume points and watched marks. On Roku, in the Roku emulator: signing in with the on-screen
keyboard, home, a library, details, a show's seasons, starting a film, and progress reports;
the addresses the Roku plays from were checked to stream from the server. Answers saved from
that server are checked on every change. Emby uses the same code but hasn't been tried against
a real Emby server yet, and neither app has played a Jellyfin video on a real TV yet.

### First start (all devices)

1. Open StreamGo and pick **Plex**. It shows a code.
2. On a phone or computer, go to **plex.tv/link**, sign in to Plex and enter the code.
3. Pick your server. On a TV, use the remote's arrows and select; Back goes back.

## Features

- Sign in with your Plex account (plex.tv/link code or browser) and pick a server.
  The app tests every connection at once and uses the best one: local, then remote, then relay.
- Home (continue watching plus your server's hubs), Library (poster grid, sorting),
  Search across all your servers (titles and collections), Details (seasons and episodes), resume position synced back to the server.
- **Search by voice** (Android): press the microphone next to the search box and say a title; it's typed in and searched straight away. Shown on devices that can turn speech into text (phones, Android TV and Google TV, and Fire TV models that offer it to apps). On a Roku, the remote's voice button types into the search keyboard.
- **Buffer ahead:** keeps 120 s of video loaded ahead of the playhead by default
  (adjustable from 30 to 300 s in Settings). The player overlay shows the live "buffered ahead" figure.
- **Parallel connections:** streams and downloads use several HTTP range connections at
  once (4 by default, 1 to 16). See `player/ParallelHttpDataSource.kt` and
  `download/ParallelDownloader.kt`.
- Downloads for offline viewing, resumable after interruption.
- A 2 GB disk cache of streamed data, so seeking back doesn't re-download.
- **Opens instantly:** Home, library lists and details pages show what they showed last time
  straight away, then update from the server. Saved lists are small (up to 20 MB, unused ones go
  after 30 days); posters are kept up to 256 MB. Both are cleared on sign-out and switching user.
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

After an update, a **What's new** popup lists the changes since the version you last had
(Settings → Updates → **What's new** shows it again). The notes come from the commit messages:
CI turns the commits since the previous release into notes (`tools/release_notes.py`), bundles
them in the APK and uses them for the GitHub release page. Commits that only touch docs, tooling
or CI aren't listed.

The app reads `version.json` from this repo's latest release. It contains the version number,
the APK link, the APK's SHA-256 and the signing-key fingerprint. Before installing, the app checks the
download against the SHA-256 and waits until nothing is playing.

- Android 12 and newer: the first in-app update asks you to confirm. Later updates install without a prompt.
- Android 11 and older: Android always asks you to confirm.
- The first time, Android asks you to let StreamGo "install unknown apps".

Android only installs an update signed with the same key as the installed app. If a release is
signed with a different key, the app
says so and links to the release page instead of trying to install it.

## Roku channel

Each release also has the Roku channel as a zip (`StreamGo-Roku.zip`, and the same file
with its version number). See [Installing → Roku](#roku-roku-players-roku-streaming-sticks-roku-tvs-from-tcl-hisense-and-others)
for how to put it on a Roku.

What it does: sign in with a code at plex.tv/link, pick a server, home rows and Continue
watching, libraries, search, show/season/episode pages, the Play button that resumes or goes to
the next episode, details pages with ratings, Cast & Crew (each person opens a page of their
titles), the collection, "More with" the lead actor, related titles and a Details panel, mark watched, playback with resume and progress reporting, switch user with
PIN, a quality setting and the same five themes. Like the Android app it shows Home, library
lists and details pages as they were last time while it updates them, and keeps posters it has
shown (up to 20 MB of posters and 5 MB of lists, in the Roku's cache storage, which the Roku may
clear when it needs room).

How it differs from the Android app:

- Roku decides buffering itself, so there's no buffer size or parallel-connection setting.
- Files the Roku can't play directly are converted by the server, stepping down from direct
  play to converting audio, then to converting everything if playback fails.
- No downloads, and a Roku can't install updates itself. The channel checks for a new release
  when it starts and tells you (with a QR code for the new zip); upload it the same way you
  installed it. After an update it shows what's new, like the Android app. Both are always
  released together at the same version number.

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

StreamGo (the Android app and the Roku channel) is licensed under the
[GNU General Public License v3.0](LICENSE). The APK includes GPL-3.0 libraries, so it is
distributed under the same license.

## Not affiliated

StreamGo is an independent app. It is not made, endorsed or supported by Plex, Inc.
Nor is it made, endorsed or supported by the Jellyfin project or by Emby LLC.
"Plex" is a trademark of Plex, Inc., "Emby" of Emby LLC, and "Jellyfin" belongs to the Jellyfin
project; the names are used here only to describe compatibility. The pictures on the first
screen are StreamGo's own, not these services' logos.
