# Putting StreamGo on the Amazon Appstore

Everything here is ready to paste or upload. The parts only you can do are marked **You**.

## What's prepared

| What | Where |
|---|---|
| The app to upload | `StreamGo-Amazon-Appstore-vX.Y.Z.apk` on each [release](https://github.com/pazport/StreamGo/releases/latest). It's the Amazon build: no self-updater, no installing other apps, no install permission (Appstore rules). Not for installing yourself. |
| Large icon (512×512) | `icon-512.png` in this folder |
| Small icon (114×114) | `icon-114.png` |
| Fire TV app icon (1280×720) | `firetv-icon-1280x720.png` |
| Fire TV background (1920×1080) | `firetv-background-1920x1080.png` |
| Privacy policy | https://pazport.github.io/StreamGo/privacy.html |
| Listing text | Below |

Remake the images with `python3 tools/make_store_images.py`.

## Steps

1. **You: create the account.** Go to developer.amazon.com, sign in with an Amazon account
   and register as a developer. It's free. Fill in the developer profile; if the app stays
   free you can skip the payment and tax sections.
2. **You: add the app.** Developer Console → **Apps & Services → My Apps → Add New App →
   Android**. App title: `StreamGo`. Category: **Video**, or **Movies & TV** if offered.
3. **Upload the APK.** On **App Files**, upload the latest `StreamGo-Amazon-Appstore-v….apk`.
   For **Device support**, keep the **Fire TV** devices and Fire tablets. If the console
   asks about Fire TV support, say yes: the app has a TV launcher entry and banner, and
   works with the remote.
4. **Target audience and content rating.** Not aimed at children. In the content rating
   questions, the app itself contains no violence, sexual content, gambling and so on. It
   plays the user's own videos from their own server, so if asked about user-supplied
   content, answer that the app shows media the user chooses from their own library. It has no
   advertising and doesn't collect personal data.
5. **Store listing.** Paste the text below and upload the images. Screenshots: **You** take
   3 to 10 on the Fire Stick at 1920×1080. Good choices are the home screen, a library,
   a details page, the player with its controls, and Settings. To take them, turn on
   **ADB debugging** in the Fire Stick's Developer Options, then from a computer on the same
   network run `adb connect <fire-stick-ip>` and `adb exec-out screencap -p > shot1.png`.
6. **Testing instructions (important).** Amazon's testers have to sign in to try the app.
   **You:** make a separate free Plex account, share a small library on your server with
   it (a few short videos is enough), and put its email and password in the **Testing
   instructions** field together with this text:
   > StreamGo plays videos from a Plex Media Server. Choose "Sign in", then enter the code
   > shown at plex.tv/link using the test account below. The test server and its library
   > appear automatically. Use the remote to browse and play.
7. **Pricing.** Free, in the countries you want.
8. **Submit.** Review usually takes a few days. If they ask for changes, send me the message.

## Listing text

**Title:** StreamGo

**Short description:**
> Watch the films and TV shows on your own Plex Media Server, with a fast, remote-friendly
> player built for Fire TV.

**Long description:**
> StreamGo is a player for your own media server. Sign in with your Plex account and your
> libraries appear: films, TV shows and collections, ready to browse with the Fire TV remote.
>
> • Continue watching, recently added and recommendations on the home screen
> • Every library, with sorting and filters, collections and categories
> • Search across all your servers at once, showing which library each title is in
> • Plays original files, including 4K, HDR and Dolby Vision where your device supports it
> • Automatically switches to a version your device can play when it can't play the original
> • Lowers the quality by itself if your connection can't keep up, instead of buffering
> • Dolby and DTS sound passed through to your soundbar or receiver
> • Subtitles, audio track and quality choices in the player
> • Matches your TV's refresh rate to the video for smooth motion
> • Watched status and resume points kept in step with your server
> • Several themes
>
> You need your own media server. StreamGo is an independent app: it is not made by,
> endorsed by or affiliated with Plex Inc. Plex is a trademark of Plex Inc.

**Keywords:** media server, home media, movies, tv shows, video player, 4k, hdr, streaming, library

**Privacy policy URL:** https://pazport.github.io/StreamGo/privacy.html

## Good to know

- **Name and logo:** the listing says StreamGo works with your own media server, never that
  it's a Plex app, and uses no Plex logos. That's on purpose: stores reject listings that look
  like another company's official app.
- **Updates:** the Appstore version doesn't update itself. For each new version, upload the
  new `StreamGo-Amazon-Appstore-v….apk` from the release under **App Files** and submit.
- **Two versions on one device don't mix.** Amazon signs Appstore apps with its own key, so
  someone who installed StreamGo from GitHub or the short link must uninstall it before
  installing from the Appstore, and the other way round. Their settings start fresh.
- **Roku** has its own store (the Roku Channel Store). That's a separate submission; ask if
  you want it.
