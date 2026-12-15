<div align="center">

<img src="Logo.png" alt="LilyTunes app icon" width="160" />

# LilyTunes

### Aesthetic YouTube Music client with an AI assistant built in

[![Latest release](https://img.shields.io/github/v/release/21xthSerenade/LilyTunes?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/releases)
[![License](https://img.shields.io/github/license/21xthSerenade/LilyTunes?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/blob/main/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/21xthSerenade/LilyTunes/total?style=for-the-badge&labelColor=0d1117)](https://github.com/21xthSerenade/LilyTunes/releases)

[**Download**](#download) · [**Features**](#features) · [**AI Assistant**](#ai-assistant) · [**Credits**](#credits) · [**Disclaimer**](#disclaimer)

</div>

> [!IMPORTANT]
> LilyTunes is not affiliated with, endorsed by, or connected to YouTube or Google in any way. Use it at your own discretion.

## Download

Get the latest release APK from [GitHub Releases](https://github.com/21xthSerenade/LilyTunes/releases).

## Features

- Full YouTube Music catalogue: Home, Explore, Radio, Library and Search
- Now Playing with synced lyrics, queue, AutoMix and artwork mesh backdrop
- Dynamic animated gradient background, teal `#39C5BB` to purple, in light and dark mode
- White selected accent across tabs, chips and controls
- 11 app icons to choose from in Settings, Miscellaneous, App icon
- Downloads, Listen Together, local music, Wear OS companion and more
- YouTube Music endpoints unchanged from upstream

## AI Assistant

LilyTunes carries an in-app AI assistant command endpoint so an assistant can play music in the background without throwing you into the app:

- Token-guarded local HTTP endpoint on port `8766`: `/ping`, `/play?url=`, `/search?q=`, `/pause`, `/resume`, `/next`, `/prev`, `/stop`
- Digital assistant role declared, so Muse or Gemini as the phone's default assistant can call LilyTunes to play a song
- Muse connects through MCP to the in-app endpoint; voice commands in chat play straight away

## Building

```bash
./gradlew :app:assembleProdRelease
```

Release builds are signed in CI. Without a keystore the build produces an unsigned APK instead of failing.

## Credits

LilyTunes is a fork of [BitChord](https://github.com/kushagrasinghx/BitChord) by kushagrasinghx, rebranded with LilyTunes icons, theme and AI assistant. See [NOTICE.md](NOTICE.md).

## License

GPL-3.0, see [LICENSE](LICENSE). Same license as upstream BitChord.

## Disclaimer

LilyTunes is an independent client. It is not affiliated with YouTube, YouTube Music or Google. All trademarks belong to their owners.
