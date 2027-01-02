<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/banner-dark.webp" />
  <source media="(prefers-color-scheme: light)" srcset="docs/banner-light.webp" />
  <img src="docs/banner-dark.webp" alt="LilyBloom Music, Your sound in bloom" width="100%" />
</picture>

# LilyBloom Music

**Your sound in bloom.**

An elegant, unofficial YouTube Music client for Android.

[![Latest release](https://img.shields.io/github/v/release/21xthSerenade/LilyBloom-Music?style=flat-square&label=latest%20release&labelColor=24292f&color=6e7781)](https://github.com/21xthSerenade/LilyBloom-Music/releases/latest)
[![Downloads total](https://img.shields.io/github/downloads/21xthSerenade/LilyBloom-Music/total?style=flat-square&label=downloads%20total&labelColor=24292f&color=6e7781)](https://github.com/21xthSerenade/LilyBloom-Music/releases)
[![License: GPL-3.0](https://img.shields.io/github/license/21xthSerenade/LilyBloom-Music?style=flat-square&label=license&labelColor=24292f&color=6e7781)](LICENSE)
[![Stars](https://img.shields.io/github/stars/21xthSerenade/LilyBloom-Music?style=flat-square&label=stars&labelColor=24292f&color=6e7781)](https://github.com/21xthSerenade/LilyBloom-Music/stargazers)
[![Last commit](https://img.shields.io/github/last-commit/21xthSerenade/LilyBloom-Music?style=flat-square&label=last%20commit&labelColor=24292f&color=6e7781)](https://github.com/21xthSerenade/LilyBloom-Music/commits/main)

[![Android](https://img.shields.io/badge/Android-8.0%2B-6e7781?style=flat-square&labelColor=24292f&logo=android&logoColor=white)](#install)
[![Kotlin](https://img.shields.io/badge/Kotlin-6e7781?style=flat-square&labelColor=24292f&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-6e7781?style=flat-square&labelColor=24292f&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Material You](https://img.shields.io/badge/Material%20You-6e7781?style=flat-square&labelColor=24292f&logo=materialdesign&logoColor=white)](https://m3.material.io)

[Website](https://lilybloom-music.vercel.app) · [Download the latest release](https://github.com/21xthSerenade/LilyBloom-Music/releases/latest) · [Documentation](https://github.com/21xthSerenade/LilyBloom-Music/wiki) · [Report an issue](https://github.com/21xthSerenade/LilyBloom-Music/issues)

</div>

> [!IMPORTANT]
> **Beta reinstall notice:** LilyBloom Music now uses a new package name. If you installed an earlier beta under the old package, please uninstall that old app first and then install the current release fresh. Local downloads and in-app settings from the old package may not carry over, so you may need to sign in and download your music again. Installing over the old beta will leave you with two separate apps.

## About

LilyBloom Music is a free and open-source Android client for YouTube Music, built with Kotlin and Jetpack Compose. It focuses on a calm, polished listening experience: a refined player, thoughtful typography, and personalization that lets the app feel like yours, without giving up the depth of the YouTube Music catalogue, your library, and your recommendations.

## Screenshots

### Dark

<p align="center">
  <img src="docs/screenshots/player.webp" alt="Player" width="24%" />
  <img src="docs/screenshots/floating-lyrics.webp" alt="Floating Lyrics" width="24%" />
  <img src="docs/screenshots/dynamic-island.webp" alt="Dynamic Island" width="24%" />
  <img src="docs/screenshots/poster-studio.webp" alt="Poster Studio" width="24%" />
</p>

<p align="center"><sub>Player · Floating Lyrics · Dynamic Island · Poster Studio</sub></p>

### Light

<p align="center">
  <img src="docs/screenshots/home-light.webp" alt="Home in light mode" width="24%" />
  <img src="docs/screenshots/library-light.webp" alt="Library in light mode" width="24%" />
  <img src="docs/screenshots/poster-studio-light.webp" alt="Poster Studio in light mode" width="24%" />
  <img src="docs/screenshots/listen-together-light.webp" alt="Listen Together in light mode" width="24%" />
</p>

<p align="center"><sub>Home · Library · Poster Studio · Listen Together</sub></p>

See more on the [website](https://lilybloom-music.vercel.app), and read the full guide in the [Wiki](https://lilybloom-music.vercel.app/wiki).

## Features

### Listen

- **Working video playback**, watch the video for a track, or switch back to audio-only playback whenever you prefer.
- **Complete languages**, the interface is 100% translated across 22 supported languages, so nothing falls back to half-translated screens.
- **Karaoke lyrics with a popup fallback**, sing along with karaoke-style synced lyrics; when karaoke timing is not available for a track, lyrics gracefully fall back to a popup view instead of disappearing.
- **Two-pill mini player**, a distinctive two-pill mini bar keeps playback controls within easy reach while you browse.
- **Aurora background**, a soft, living aurora backdrop that gives the player its signature glow.
- **20 app icons**, choose from twenty launcher icons to match your home screen.
- **Your library, everywhere**, sign in to sync your library, playlists, likes, and recommendations, or use the app as a guest.
- **Downloads and offline playback**, save songs, albums, and playlists for listening without a connection.
- **Background playback and picture-in-picture**, keep listening with the screen off or while using other apps.
- **Built-in updater**, the app checks for new releases and helps you update without hunting for downloads yourself.
- **Self-hosted models**, optional model-powered features can be pointed at a self-hosted model endpoint that you control.

### Together and play

- **Listen Together**, create a party, share its code, invite link, or QR code, and listen in sync with shared queue and chat. Rooms on the official LilyBloom server hold up to 30 members; a self-hosted party server has no per-room member limit unless its operator sets one.
- **Guess the Song**, Solo mode with 10 rounds and A to E choices, plus a Duel pool race where each player contributes 1 to 5 songs, with 5 hints per game.
- **Replay**, weekly to lifetime listening stats, top songs, listening patterns, streaks, and Replay Stories in Bloom Glass, Cover Story, and Editorial Mono styles.

### Look and feel

- **Liquid glass**, glass surfaces throughout the app, a glass lens selection pill on the bottom bar, Prismal glass sliders, and per-surface reduce-blur toggles for the bottom bar, dialogs, menus, top bar, popups, and aurora.
- **Glass Stage**, a landscape glass stage with clock, date, and battery overlay, floating transport, and a music video, Canvas, or custom photo background that shifts with gyro.

### Create

- **Poster Studio and lyric video**, posters with up to 5 cards, split-layer photo posters, motion photo and GIF export, and lyric videos in 18 styles including Code with real syntax in 30 programming languages, typed through intros and instrumental sections, with its own lyric offset from -5 to +5 seconds.
- **Mix between songs**, Sambung and Tumpuk transitions of 3, 5, 8, or 12 seconds, off by default.
- **More essentials**, Android Auto support, synced lyrics, SponsorBlock, Return YouTube Dislike, Last.fm scrobbling, sleep timer, audio normalization, playback speed and pitch control, and Material You theming.

## Platforms

LilyBloom Music is made for Android phones and tablets (Android 8.0 and above).

Android TV and Wear OS support exists in the codebase, but it is **untested** at this time. Please treat those form factors as experimental: things may be rough, and feedback from real devices is very welcome.

There is no iOS version. A desktop version for Linux, Windows, and macOS is in development on its own branch; it is not released yet and no date is promised.

## Install

1. Download the latest APK from the [Releases page](https://github.com/21xthSerenade/LilyBloom-Music/releases/latest), or from the [website](https://lilybloom-music.vercel.app).

   | Platform | Build | Who it is for |
   | --- | --- | --- |
   | Android 8.0+ (64-bit) | `arm64-v8a` APK | Most modern phones, recommended |
   | Android 8.0+ (32-bit) | `armeabi-v7a` APK | Older 32-bit phones |
   | Android 8.0+ (x86_64) | `x86_64` APK | Emulators and x86_64 devices |
   | Android 8.0+ (any) | `universal` APK | Any device, larger file size |
   | Android TV, Wear OS | In the codebase | Experimental and untested, see [Platforms](#platforms) |
   | Linux, Windows, macOS | In development | Not released yet, no download promised |
2. If Android asks, allow your browser or file manager to install unknown apps.
3. Open the downloaded APK and install it. If you are coming from an earlier beta, read the [beta reinstall notice](#lilybloom-music) above first.
4. Open LilyBloom Music, sign in with your Google account if you like, or continue as a guest.

**Requirements:** Android 8.0 (API 26) or above, and an internet connection for streaming.

### Updating

Use the built-in updater in the app, or download a newer APK from Releases and install it over your current version, as long as it uses the same package name, your data stays in place. The updater's release notes follow the app language, then the system language; maintainers attach them as described in [Localized updater release notes](docs/UPDATER_RELEASE_NOTES.md).

### Building from source

You will need JDK 17 and the Android SDK (API 36).

```bash
git clone https://github.com/21xthSerenade/LilyBloom-Music.git
cd LilyBloom-Music
./gradlew assembleGithubUniversalDebug
```

The APK will be generated in `app/build/outputs/apk/githubUniversal/debug/`.

## Documentation

Guides and answers live in the [Wiki](https://github.com/21xthSerenade/LilyBloom-Music/wiki):

- [Home](https://github.com/21xthSerenade/LilyBloom-Music/wiki)
- [Install](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Install)
- [Icons](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Icons)
- [Languages](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Languages)
- [Karaoke](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Karaoke)
- [Listen Together](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Listen-Together)
- [Guess the Song](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Guess-the-Song)
- [Glass Stage](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Glass-Stage)
- [Replay](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Replay)
- [FAQ](https://github.com/21xthSerenade/LilyBloom-Music/wiki/FAQ)
- [Troubleshooting](https://github.com/21xthSerenade/LilyBloom-Music/wiki/Troubleshooting)
- [Listen Together server](backend/README.md), official-server limits and self-hosting on Cloudflare Workers or a VPS.

## Built with

<p align="center">
  <a href="https://skillicons.dev"><img src="https://skillicons.dev/icons?i=kotlin,androidstudio,gradle,materialui,cloudflare,github&theme=dark" alt="Kotlin, Android Studio, Gradle, Material UI, Cloudflare, GitHub" /></a>
</p>

Kotlin and Jetpack Compose on Android, Material You theming, and Cloudflare Workers with Durable Objects behind Listen Together and Guess the Song.

## Stargazers

<p align="center">
  <a href="https://github.com/21xthSerenade/LilyBloom-Music/stargazers"><img src="https://api.star-history.com/svg?repos=21xthSerenade/LilyBloom-Music&type=Date" alt="Star history chart for LilyBloom Music" width="640" /></a>
</p>

## Support

LilyBloom Music is free and always will be. If it has earned a spot in your rotation, you can chip in here:

<p align="center">
  <a href="https://trakteer.id/21xthserenade"><img src="docs/support-trakteer.png" alt="Support me on Trakteer" width="300" /></a>
  <a href="https://github.com/sponsors/21xthSerenade"><img src="docs/support-github-sponsors.png" alt="Support me on GitHub Sponsors" width="300" /></a>
</p>

## Disclaimer

LilyBloom Music is an unofficial, community-made client. It is not affiliated with, endorsed by, or sponsored by Google or YouTube. YouTube and YouTube Music are trademarks of Google LLC. Please use the app in accordance with YouTube's Terms of Service.

## Credits and license

LilyBloom Music is forked from BitChord, itself a fork of Mornye.

This project is licensed under the [GNU General Public License v3.0](LICENSE). You are free to use, study, share, and modify it under the terms of that license.
