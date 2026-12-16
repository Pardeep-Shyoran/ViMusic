<div align="center">
    <img src="./app/src/main/ic_launcher-playstore.png" width="128" height="128" style="display: block; margin: 0 auto"/>
    <h1>ViMusic</h1>
    <p>An Android application for streaming music from YouTube Music</p>
    <p>
        <a href="https://github.com/Pardeep-Shyoran/ViMusic/releases/latest">
            <img src="https://img.shields.io/github/v/release/Pardeep-Shyoran/ViMusic?label=Latest%20Release" alt="Latest Release" />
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
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="30%" />

  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="30%" />
  <img src="./fastlane/metadata/android/en-US/images/phoneScreenshots/6.jpg" width="30%" />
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
- Android 12+ blur behind lyrics, error, and stats overlays
- Expandable mini-player with optional previous-track button and horizontal swipe-to-dismiss

### Playback, Queue & Discovery
- Stream music and videos from YouTube Music with `NewPipeExtractor` fallback resolution
- Quick Picks, related songs/albums/artists, and paginated playlists/albums
- Offline audio chunk caching, background playback, skip silence, loudness normalization, sleep timer, and Android Auto support
- Persistent, reorderable queue with optional horizontal swipe-to-remove and one-tap **Add queue to playlist**

### Customization & Library
- Dynamic (Monet/artwork), Light, Dark, and PureBlack (AMOLED) themes with configurable thumbnail roundness and system font support
- Local playlist management, bookmarked artists and albums, and playlist imports
- Open YouTube/YouTube Music links (`watch`, `playlist`, `channel`) directly in-app
- Synchronized (KuGou) and fixed (YouTube Music) lyrics with in-app editing
- SQLite database backup & restore

### Build & Maintenance
- Built with Java 17, Android 14 (`compileSdk = 34`, `targetSdk = 34`), Jetpack Compose `1.5.4`, and Media3 `1.4.1`
- Automated debug/release APK builds and GitHub Releases on `v*` tags via GitHub Actions

## What's New in Recent Updates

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

Universal release APKs for this fork are published under [GitHub Releases](https://github.com/Pardeep-Shyoran/ViMusic/releases/latest).

## Acknowledgments
- [**ViMusic (Upstream)**](https://github.com/vfsfitvnm/ViMusic): Original application and architecture created by `vfsfitvnm`.
- [**haturatu/ViMusic**](https://github.com/haturatu/ViMusic): Inspiration for the Modern Player UI and wavy seekbar design.
- [**NewPipeExtractor**](https://github.com/TeamNewPipe/NewPipeExtractor): Stream extraction and playback fallback resolution.
- **KuGou**: Synchronized lyrics provider.
- [**YouTube-Internal-Clients**](https://github.com/zerodytrash/YouTube-Internal-Clients): A python script that discovers hidden YouTube API clients. Just a research project.
- [**ionicons**](https://github.com/ionic-team/ionicons): Premium hand-crafted icons built by Ionic, for Ionic apps and web apps everywhere.

<a href="https://www.flaticon.com/authors/ilham-fitrotul-hayat" title="music icons">App icon based on icon created by Ilham Fitrotul Hayat - Flaticon</a>

## Disclaimer
This project and its contents are not affiliated with, funded, authorized, endorsed by, or in any way associated with YouTube, Google LLC or any of its affiliates and subsidiaries.

Any trademark, service mark, trade name, or other intellectual property rights used in this project are owned by the respective owners.
