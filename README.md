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

<div align="center">

| Modern Player | &nbsp;&nbsp; | Quick Picks | &nbsp;&nbsp; | Search (Albums) |
|:---:|:---:|:---:|:---:|:---:|
| <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="220" alt="Modern Player" /><br /><br /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="220" alt="Quick Picks" /><br /><br /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="220" alt="Search Albums" /><br /><br /> |
| **Search (Songs)** | | **Artist** | | **Album** |
| <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="220" alt="Search Songs" /><br /><br /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="220" alt="Artist" /><br /><br /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="220" alt="Album" /><br /><br /> |
| **Listening Stats** | | **Trending Charts** | | **Downloads** |
| <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="220" alt="Listening Stats" /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="220" alt="Trending Charts" /> | | <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/9.png" width="220" alt="Downloads" /> |

</div>

<p align="center">
  <sub><em>Note: Screenshots above reflect the classic UI prior to the Modern Player redesign.</em></sub>
</p>

## Features

### Modern Player UI & Gestures
- Selectable **Modern** and **Classic** player layouts (`Settings → Appearance`)
- Animated **Wavy** seekbar (with selectable quality) and **Static** seekbar styles, plus a tappable elapsed/remaining duration toggle
- Animated pill Play/Pause button (with spring corner morph), fading title/artist marquee, and optional like button alongside the seekbar
- Continuous pill-to-sheet **mini-player and queue morph animations**, plus elastic sliding pill selectors on **Trending Charts** and **Listening Stats**
- **Pull-down-to-close** menus and player subpages (including **Song Info** and **Download**) with a pill drag handle, proportional scrim fade, and nested-scroll handoff
- Artwork gestures: swipe left/right to skip tracks, single-tap to toggle lyrics, double-tap to like with spring heart animation, and long-press for Stats for Nerds
- Expandable full-screen **LyricsDialog** with synchronized tap-to-seek, adjustable font size (`12sp–28sp`), copy/share, and in-app editing/refetching
- **Picture-in-Picture (PiP)** mini-player (`Android 8.0+`) with 1:1 artwork, progress bar, optional synced lyrics line, system media actions, and optional **Auto-PiP on leave**
- **Notification & Lockscreen Card**: Android 13+ animated squiggly seekbar sync, high-res artwork, Like/Loop custom actions, and a **Full-screen lockscreen player** enabled by default (`Settings → Appearance → Lockscreen`) with dual launch support (optional overlay permission + full-screen intent notification fallback, `ACTION_SCREEN_ON` retry), large artwork, 2-row Modern controls with ViMusic's animated wavy seekbar, a compact bottom bar (Queue, Like, Loop, Shuffle, Lyrics) with an in-place queue sheet, swipe-up system unlock (`Android 8.0+`), and swipe-down dismiss
- Android 12+ blur behind lyrics, error, and stats overlays
- Expandable mini-player with optional previous-track button and horizontal swipe-to-dismiss

### Playback, Queue & Discovery
- Stream music and videos from YouTube Music with `NewPipeExtractor` + PoToken, OkHttp+Brotli, and an optional **HTTP/3** (`http3`) transport flavor
- Quick Picks, **Trending Charts**, related songs/albums/artists, and paginated playlists/albums
- **Offline downloads** (with selectable audio quality and foreground sync service) alongside automatic audio chunk caching, background playback, skip silence, loudness normalization, sleep timer, and Android Auto support
- In-app **Equalizer** (`EqualizerDialog`) and **Speed (`0.25x–2.50x`), Pitch (`0.50x–2.00x`, optional link-to-speed), and Volume Boost (`0%–200%`)** dialog with persisted settings and quick status badge
- **Now Playing home screen widget** with playback controls and artwork sync
- **Persistent queue enabled by default** — retains your last-played song, queue order, and exact playback position (paused) across idle pauses, app kills, swipes, and reboots; reorderable with **Radio suggestions**, **Auto-radio** toggle, optional horizontal swipe-to-remove, and one-tap **Add queue to playlist**

### Customization & Library
- **Liquid Glass UI** with live **Android 12+ backdrop blur** on floating overlays (mini-player pill, Queue, menus, lyrics panels, lockscreen bar/sheet, and dialogs) plus high-opacity readable fallback on Android 7–11 and a **Solid** mode toggle
- **Fluid elastic pill side navigation rail** (in both Glass and Solid modes) with tap and vertical drag/scrub section switching
- Material Symbols Rounded icons, pull-to-refresh, and Dynamic (Monet/artwork), Light, Dark, and PureBlack (AMOLED) themes with configurable thumbnail roundness and system font support
- **Listening Stats** screen, local playlist management (with M3U export), bookmarked artists and albums, and playlist imports
- Open YouTube/YouTube Music links (`watch`, `playlist`, `channel`) directly in-app
- Synchronized (**LRCLIB** & KuGou) and fixed (YouTube Music) lyrics with in-app editing and per-track timing offset (`offsetMs`)
- SQLite database & **Preferences JSON** backup & restore
- In-app **Check for updates** in `Settings → About` (checks GitHub Releases for new versions, renders Markdown release notes, and links directly to the release/APK download)

### Build & Maintenance
- Built with Java 17, AGP `9.5.3`, Kotlin `2.5.0`, `compileSdk = 37.1`, `targetSdk = 36`, Jetpack Compose BOM `2026.12.00`, Media3 `1.11.1`, Room `2.8.5`, OkHttp `5.5.1`, and Coil `3.7.0`
- Automated debug/release APK builds and GitHub Releases on `v*` tags via GitHub Actions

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
