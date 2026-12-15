<div align="center">

<img src="banner.jpg" alt="LilyTunes" width="100%" />

# LilyTunes

**A beautiful, lightweight, and modern YouTube Music client for Android, with an AI assistant built in.**

[![Latest release](https://img.shields.io/github/v/release/21xthSerenade/LilyTunes?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/21xthSerenade/LilyTunes/total?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/releases)
[![License: GPL-3.0](https://img.shields.io/github/license/21xthSerenade/LilyTunes?style=for-the-badge&labelColor=0d1117)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B-39C5BB?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/releases/latest)

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android" />
  <img src="https://img.shields.io/badge/Material%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material 3" />
  <img src="https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white" alt="Gradle" />
  <img src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions" />
</p>

[**Download**](#download) · [**Features**](#features) · [**AI Assistant**](#ai-assistant) · [**Screenshots**](#screenshots) · [**Building**](#building-from-source) · [**Contributing**](#contributing)

</div>

> [!IMPORTANT]
> LilyTunes is an independent, open-source client. It is not affiliated with, endorsed by, or connected to YouTube, YouTube Music, or Google in any way. Use it at your own discretion.

## Table of Contents

- [About](#about)
- [Features](#features)
- [AI Assistant](#ai-assistant)
- [Architecture](#architecture)
- [Screenshots](#screenshots)
- [Download](#download)
- [Building from Source](#building-from-source)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [Contributing](#contributing)
- [Credits](#credits)
- [License](#license)
- [Disclaimer](#disclaimer)

## About

LilyTunes is a native Android client for YouTube Music, built for people who want the full catalogue without the clutter. It keeps everything that makes a music player feel alive: synced lyrics, a real queue, mixes and radio, downloads, and artwork-driven colour. On top of that, it adds something other clients do not have: a built-in AI assistant endpoint, so your assistant can play music for you in the background while you keep doing whatever you were doing.

LilyTunes is a fork of [BitChord](https://github.com/kushagrasinghx/BitChord), rebranded and extended with its own identity: a dynamic animated gradient theme in teal and purple, eleven interchangeable app icons, light and dark modes, and the AI assistant integration. The YouTube Music endpoints are unchanged from upstream.

## Features

### Music

- **Full YouTube Music catalogue**: Home, Explore, Radio, Library, and Search, with Speed Dial, Top Picks, mood and genre shelves, and station mixes
- **Now Playing**: large artwork, synced lyrics with translation, queue with swipe actions, shuffle, repeat, and AutoMix crossfades
- **Artwork mesh backdrop**: the player background is generated from the current artwork, so every song has its own atmosphere
- **Downloads and local music**: save songs for offline listening and play files already on your device
- **Listen Together**: shared listening sessions with friends
- **Wear OS and Android TV companions** included in the same codebase

### Design

- **Dynamic animated gradient** background, teal `#39C5BB` to purple, moving gently behind the interface
- **Light and dark mode**, with pastel gradients in light mode and deep gradients in dark mode
- **White selected accent** across tabs, chips, and controls, so the active state is always obvious
- **11 app icons** to choose from in Settings, Miscellaneous, App icon, including the signature white lily

### Platform

- Native Kotlin and Jetpack Compose, no WebView
- Background playback with media session, notification controls, and standard media keys
- Digital assistant role declared, so LilyTunes can answer play requests from the phone's default assistant
- 19 interface languages, including Indonesian

## AI Assistant

LilyTunes carries an in-app AI assistant command endpoint. An assistant can start, pause, and skip music in the background, without throwing you into the app and interrupting what you are doing.

- Token-guarded local HTTP endpoint on port `8766`
- Endpoints: `/ping`, `/play?url=`, `/search?q=`, `/pause`, `/resume`, `/next`, `/prev`, `/stop`
- **Connect Muse (MCP, full control):** open **Settings → AI Assistant → Connect Muse**. LilyTunes hands Muse a ready-made setup instruction with the pairing token and phone addresses, and Muse installs the bundled MCP server ([`tools/mcp/lilytunes_mcp.py`](tools/mcp/lilytunes_mcp.py)) and pairs itself — no manual setup. After that, say the song in chat, or by voice from the corner gesture, and it plays: play by name, search, pause, resume, next, previous, stop.
- **Gemini / Ok Google (media session, standard control):** Gemini cannot use MCP, and full search-and-play by title on the phone is locked to official Connected Apps partners. What works out of the box is the standard Android media session: play, pause, next, previous, and seek by voice or chat while LilyTunes is the active player.

The endpoint only listens on the local network and every request needs the token generated on first run, so random devices cannot control your music.


## Architecture

```mermaid
flowchart LR
    User["Listener"] --> UI["Compose UI<br/>sharedUi"]
    Assistant["AI assistant<br/>Muse / Gemini"] --> Endpoint["In-app endpoint<br/>port 8766"]
    Endpoint --> Player["Playback service<br/>Media3"]
    UI --> Player
    UI --> Catalogue["Catalogue layer<br/>shared"]
    Catalogue --> YTM["YouTube Music<br/>InnerTube"]
    Player --> YTM
```

The Compose interface in `sharedUi` drives the catalogue layer in `shared`, which talks to YouTube Music over the same InnerTube endpoints as upstream. Playback runs in a Media3 service, and the AI assistant endpoint controls that same service, which is why assistant playback works in the background without opening the interface.

## Screenshots

<div align="center">
<img src="Logo.png" alt="LilyTunes app icon" width="160" />
</div>

The interface follows the upstream layout: five tabs (Home, Explore, Radio, Library, Search) in a floating glass bottom bar, a mini player above it, and a full Now Playing screen with lyrics and queue. Screenshots from the current build are added with each public release.

## Download

Get the latest release APK from [GitHub Releases](https://github.com/21xthSerenade/LilyTunes/releases/latest).

1. Download the APK from the latest release.
2. Open the file on your Android phone and allow installation from your browser or file manager when asked.
3. Open LilyTunes, sign in with your YouTube Music account if you want your library, or just search and play.

**Requirements:** Android 8.0 (API 26) or newer.

## Building from Source

### Prerequisites

- JDK 17 or newer
- Android SDK with platform 37
- Git

### Build

```bash
git clone https://github.com/21xthSerenade/LilyTunes.git
cd LilyTunes
./gradlew :app:assembleProdRelease
```

The release APK is written to `app/build/outputs/apk/prod/release/`.

Release builds are signed in CI. To sign locally, copy `keystore.properties.example` to `keystore.properties` and fill in your keystore details. Without a keystore the build still completes and produces an unsigned APK instead of failing.

## Tech Stack

| Layer | Technology |
| --- | --- |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3 |
| Playback | Media3, media session |
| Catalogue | YouTube Music InnerTube endpoints, unchanged from upstream |
| Modules | `app`, `sharedUi`, `shared`, `tv`, `wearos`, `web` |
| Build | Gradle, GitHub Actions |
| License | GPL-3.0 |

## Project Structure

```text
LilyTunes/
├── app/          Android application: navigation, settings, playback
├── sharedUi/     Shared Compose UI: screens, player, lyrics, theme
├── shared/       Shared catalogue and data layer
├── tv/           Android TV companion
├── wearos/       Wear OS companion
├── web/          Web companion
├── docs/         Feature documentation
└── banner.jpg    Project banner
```

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

- Report bugs and request features through [GitHub Issues](https://github.com/21xthSerenade/LilyTunes/issues).
- Keep commits in conventional format: `feat:`, `fix:`, `docs:`, `ci:`, `refactor:`.
- Do not change YouTube Music endpoints without discussing it first; they are intentionally kept identical to upstream.

For security issues, see [SECURITY.md](SECURITY.md).

## Credits

LilyTunes is a fork of [BitChord](https://github.com/kushagrasinghx/BitChord) by [kushagrasinghx](https://github.com/kushagrasinghx). The catalogue integration, player, lyrics engine, and most of the interface originate there. LilyTunes adds its own branding, theme, icon set, and AI assistant integration. See [NOTICE.md](NOTICE.md) for full attribution.

## License

LilyTunes is licensed under the [GNU General Public License v3.0](LICENSE), the same license as upstream BitChord.

## Disclaimer

LilyTunes is an independent client and is not affiliated with YouTube, YouTube Music, or Google. All trademarks belong to their respective owners. Streaming availability depends on YouTube Music and your region.
