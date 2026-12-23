<div align="center">
    <img src="./app/src/main/ic_launcher-playstore.png" width="128" height="128" style="display: block; margin: 0 auto"/>
    <h1>ViMusic</h1>
    <p>An Android application for streaming music from YouTube Music</p>
    <p>
        <a href="https://github.com/Pardeep-Shyoran/ViMusic/releases/latest">
            <img src="https://img.shields.io/github/v/release/Pardeep-Shyoran/ViMusic?label=Latest%20Release" alt="Latest Release" />
        </a>
        <a href="https://github.com/Pardeep-Shyoran/ViMusic/releases">
            <img src="https://img.shields.io/github/downloads/Pardeep-Shyoran/ViMusic/total?label=Total%20Downloads" alt="Total Downloads" />
        </a>
        <a href="https://github.com/Pardeep-Shyoran">
            <img src="https://img.shields.io/badge/Maintainer-%40Pardeep--Shyoran-blue" alt="Maintainer @Pardeep-Shyoran" />
        </a>
    </p>
    <p>
        Maintained fork by <a href="https://github.com/Pardeep-Shyoran">@Pardeep-Shyoran</a>
        &nbsp;•&nbsp;
        <a href="https://github.com/Pardeep-Shyoran/ViMusic/releases/latest">Download Latest APK</a>
    </p>
</div>

---

<p align="center">
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="30%" />

  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="30%" />
</p>

<p align="center">
  <sub><em>Note: Screenshots above reflect the classic UI prior to the Modern Player redesign.</em></sub>
</p>

## Features

### Modern Player UI & Gestures
- Selectable **Modern** and **Classic** player layouts (`Settings → Appearance`)
- Animated **Wavy** seekbar (with selectable quality) and **Static** seekbar styles, plus a tappable elapsed/remaining duration toggle
- Animated pill Play/Pause button, fading title/artist marquee, and optional like button alongside the seekbar
- Artwork gestures: swipe left/right to skip tracks, single-tap to toggle lyrics, double-tap to like with spring heart animation, and long-press for Stats for Nerds
- Expandable full-screen **LyricsDialog** with synchronized tap-to-seek, adjustable font size (`12sp–28sp`), copy/share, and in-app editing/refetching
- **Picture-in-Picture (PiP)** mini-player (`Android 8.0+`) with 1:1 artwork, progress bar, optional synced lyrics line, system media actions, and optional **Auto-PiP on leave**
- **Notification & Lockscreen Card**: Android 13+ animated squiggly seekbar sync, high-res artwork, Like/Loop custom actions, and a **Full-screen lockscreen player** enabled by default (`Settings → Appearance → Lockscreen`) featuring large artwork, 2-row Modern controls with ViMusic's animated wavy seekbar, a compact bottom bar (Queue, Like, Loop, Shuffle, Lyrics) with an in-place queue sheet, swipe-up system unlock (`Android 8.0+`), and swipe-down dismiss
- Android 12+ blur behind lyrics, error, and stats overlays
- Expandable mini-player with optional previous-track button and horizontal swipe-to-dismiss

### Playback, Queue & Discovery
- Stream music and videos from YouTube Music with `NewPipeExtractor` + PoToken, OkHttp+Brotli, and an optional **HTTP/3** (`http3`) transport flavor
- Quick Picks, **Trending Charts**, related songs/albums/artists, and paginated playlists/albums
- **Offline downloads** (with selectable audio quality and foreground sync service) alongside automatic audio chunk caching, background playback, skip silence, loudness normalization, sleep timer, and Android Auto support
- In-app **Equalizer** (`EqualizerDialog`) and **Speed (`0.25x–2.50x`), Pitch (`0.50x–2.00x`, optional link-to-speed), and Volume Boost (`0%–200%`)** dialog with persisted settings and quick status badge
- **Now Playing home screen widget** with playback controls and artwork sync
- Persistent, reorderable queue with **Radio suggestions**, **Auto-radio** toggle, optional horizontal swipe-to-remove, and one-tap **Add queue to playlist**

### Customization & Library
- **Liquid Glass UI** (with Solid fallback toggle), Material Symbols Rounded icons, pull-to-refresh, and Dynamic (Monet/artwork), Light, Dark, and PureBlack (AMOLED) themes with configurable thumbnail roundness and system font support
- **Listening Stats** screen, local playlist management (with M3U export), bookmarked artists and albums, and playlist imports
- Open YouTube/YouTube Music links (`watch`, `playlist`, `channel`) directly in-app
- Synchronized (**LRCLIB** & KuGou) and fixed (YouTube Music) lyrics with in-app editing and per-track timing offset (`offsetMs`)
- SQLite database & **Preferences JSON** backup & restore
- In-app **Check for updates** in `Settings → About` (checks GitHub Releases for new versions, renders Markdown release notes, and links directly to the release/APK download)

### Build & Maintenance
- Built with Java 17, AGP `9.5.3`, Kotlin `2.5.0`, `compileSdk = 37.1`, `targetSdk = 36`, Jetpack Compose BOM `2026.12.00`, Media3 `1.11.1`, Room `2.8.5`, OkHttp `5.5.1`, and Coil `3.7.0`
- Automated debug/release APK builds and GitHub Releases on `v*` tags via GitHub Actions

## What's New in Recent Updates

- **v0.6.0 Offline Downloads, Liquid Glass UI, Equalizer, Charts, Stats & LRCLIB**:
  - Redesigned the app with **Liquid Glass UI** (with Solid fallback toggle), **Material Symbols Rounded** icons, and pull-to-refresh across screens
  - Added **Offline Downloads** with selectable download quality, Media3 foreground sync (`OfflineDownloadService`), and Android Auto offline browsing
  - Added an in-app **Equalizer** dialog, redesigned **Sleep Timer** dialog, **Listening Stats** screen, **Trending Charts**, and a **Now Playing home screen widget**
  - Added **LRCLIB** synchronized lyrics provider with per-track lyrics timing offset (Room schema **v25**: `Lyrics.offsetMs`)
  - Added **Preferences backup & restore** with strict JSON type validation, **M3U playlist export**, and Markdown rendering for in-app release notes
  - Hardened release metadata/docs and bumped app version to `v0.6.0` (`versionCode = 24`, `applicationId = com.pardeepshyoran.vimusic`)
- **v0.5.9 Stack Upgrade, HTTP/3 Flavor, Security & Stability Hardening**:
  - Upgraded to AGP `9.5.3`, Kotlin `2.5.0`, `compileSdk = 37.1`, `targetSdk = 36`, Jetpack Compose BOM `2026.12.00`, Media3 `1.11.1`, Room `2.8.5`, OkHttp `5.5.1`, and Coil `3.7.0`
  - Migrated playback to `NewPipeExtractor` + PoToken, OkHttp+Brotli, and an optional **HTTP/3** (`http3`) build flavor alongside `standard`
  - Migrated Android Auto to Media3 and hardened WebView, backup, redirect validation, certificate filtering, and database restore safety
  - Fixed playback retries, BotGuard WebView races, HTTP/3 redirects/cancellation, Room v24 schema migration, and UI/navigation crashes across player, queue, search, lyrics, albums, artists, and playlists
  - Bumped app version to `v0.5.9` (`versionCode = 23`, `applicationId = com.pardeepshyoran.vimusic`)
- **v0.5.8 Lockscreen Player Redesign, Swipe-Up Unlock & In-App Update Checker**:
  - Enabled the **Full-screen lockscreen player** by default (`fullScreenLockscreenPlayerKey = true`)
  - Removed the `"NOW PLAYING"` header, close (`X`) button, and `"Swipe to dismiss"` footer for a cleaner edge-to-edge card, and enlarged the song artwork thumbnail
  - Switched lockscreen controls to the 2-row **Modern** layout (wide animated Play/Pause pill + Next on row 1; Previous + SeekBar on row 2 with timestamps shown while scrubbing)
  - Added a compact `16.dp` single-line bottom controls row (**Queue**, **Like**, **Loop**, **Shuffle**, **Lyrics**) and an in-place **Queue** overlay sheet (`LockscreenQueueOverlay`)
  - Added **swipe-up to unlock** (`KeyguardManager.requestDismissKeyguard` on Android 8.0+, opening the pattern/PIN/password screen and keeping the player open if cancelled) and **swipe-down to dismiss**
  - Added **Check for updates** in `Settings → About` querying GitHub Releases with release notes and direct APK/release download, and bumped app version to `v0.5.8` (`versionCode = 22`)
- **v0.5.7 Player Enhancements, PiP & Lockscreen Seekbar** (`e82f6b0`):
  - Added expandable full-screen **LyricsDialog** with synchronized tap-to-seek, font size controls, and copy/share/edit/refetch actions
  - Added persisted **Playback Speed, Pitch & Volume Boost** (`PlaybackSettingsDialog`) with quick player badge and `LoudnessEnhancer` integration
  - Added **Queue Radio Suggestions** and **Auto-radio** toggle in the queue sheet
  - Added **Picture-in-Picture (PiP)** mini-player with `RemoteAction` controls and optional auto-PiP on leave
  - Fixed Android 13+ **MediaSession** animated squiggly seekbar sync, upgraded artwork resolution, added Like/Loop custom actions, and introduced an opt-in **Full-screen lockscreen player** with animated wavy seekbar
- **Modern Player UI Redesign** (`b563bc9`..`9956186`):
  - Added selectable **Modern** and **Classic** player layouts, animated Play/Pause and transport controls, fading marquee text, and optional seekbar-row like button
  - Introduced **Wavy** & **Static** seekbar styles with configurable wave quality and elapsed/remaining time toggle
  - Added artwork swipe/tap/double-tap/long-press gestures, Android 12+ overlay blur, one-tap queue-to-playlist saving, and optional swipe-to-remove queue items
- **v0.5.5 Playback, Discovery & Stability** (`cf2c800`..`d4be929`):
  - Integrated `NewPipeExtractor` fallback stream resolution to fix 58–59s playback cutoffs
  - Fixed Quick Picks loading, related recommendations, and playlist/album continuation pagination
  - Improved thumbnail clarity across songs, videos, artists, and playlists
  - Automated GitHub Releases and debug/release APK builds in CI

## Installation

[<img src="https://github.com/machiav3lli/oandbackupx/blob/034b226cea5c1b30eb4f6a6f313e4dadcbb0ece4/badge_github.png"
    alt="Get it on GitHub"
    height="80">](https://github.com/Pardeep-Shyoran/ViMusic/releases/latest)

Signed universal release APKs for this fork are published under [GitHub Releases](https://github.com/Pardeep-Shyoran/ViMusic/releases/latest):
- **`app-standard-release.apk`** (~4.4 MB) — recommended default build using standard HTTP/1.1 & HTTP/2 via OkHttp+Brotli
- **`app-http3-release.apk`** (~18.2 MB) — optional build with experimental HTTP/3 (`kathttp3`) transport support

## Acknowledgments
- [**ViMusic (Upstream)**](https://github.com/vfsfitvnm/ViMusic): Original application and architecture created by `vfsfitvnm`.
- [**haturatu/ViMusic**](https://github.com/haturatu/ViMusic): Inspiration for the Modern Player UI and wavy seekbar design.
- [**NewPipeExtractor**](https://github.com/TeamNewPipe/NewPipeExtractor): Stream extraction and playback fallback resolution.
- **LRCLIB**: Open-source synchronized lyrics provider.
- **KuGou**: Synchronized lyrics provider.
- [**YouTube-Internal-Clients**](https://github.com/zerodytrash/YouTube-Internal-Clients): A python script that discovers hidden YouTube API clients. Just a research project.
- [**ionicons**](https://github.com/ionic-team/ionicons): Premium hand-crafted icons built by Ionic, for Ionic apps and web apps everywhere.

<a href="https://www.flaticon.com/authors/ilham-fitrotul-hayat" title="music icons">App icon based on icon created by Ilham Fitrotul Hayat - Flaticon</a>

## Disclaimer
This project and its contents are not affiliated with, funded, authorized, endorsed by, or in any way associated with YouTube, Google LLC or any of its affiliates and subsidiaries.

Any trademark, service mark, trade name, or other intellectual property rights used in this project are owned by the respective owners.
