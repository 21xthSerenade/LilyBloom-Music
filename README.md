# LilyBloom Landing

Private staging repository for the LilyBloom Music landing page.

The page is a Vite vanilla static site using GSAP + ScrollTrigger for scroll storytelling, Motion for micro-interactions, and Lenis for desktop smooth scrolling. It supports system/manual light and dark themes plus automatic/manual Indonesian, English, and Japanese language selection.

## Develop

```bash
npm install
npm run dev
```

## Build

```bash
npm run build
npm run preview
```

## Vercel

- Framework preset: Vite
- Build command: `npm run build`
- Output directory: `dist`
- `vercel.json` is already configured.

## Ventora showcase asset replacement

Every relevant section has its own replaceable showcase slot. The current phone screens are polished CSS placeholders, not final screenshots. When the LilyBloom app is complete, export each final screen from Ventora with the same Android flagship frame, transparent background, crop, scale, and restrained shadow treatment. Save light/dark pairs at the exact paths below, then replace the matching `[data-showcase]` placeholder contents with the exported image. The machine-readable list is `public/showcase/manifest.json`.

| Section | Screen | Slot | Final file(s) |
| --- | --- | --- | --- |
| Hero | Player | `hero-player` | `public/showcase/hero-player-light.webp`<br>`public/showcase/hero-player-dark.webp` |
| Trust strip | Home | `trust-home` | `public/showcase/trust-home-light.webp`<br>`public/showcase/trust-home-dark.webp` |
| Features | Synced lyrics | `feature-lyrics` | `public/showcase/feature-lyrics-light.webp`<br>`public/showcase/feature-lyrics-dark.webp` |
| Features | Floating lyrics over another app | `feature-floating-lyrics` | `public/showcase/feature-floating-lyrics-light.webp`<br>`public/showcase/feature-floating-lyrics-dark.webp` |
| Features | Dynamic Island and ambient | `feature-dynamic-island-ambient` | `public/showcase/feature-dynamic-island-ambient-light.webp`<br>`public/showcase/feature-dynamic-island-ambient-dark.webp` |
| Features | Poster studio | `feature-poster-studio` | `public/showcase/feature-poster-studio-light.webp`<br>`public/showcase/feature-poster-studio-dark.webp` |
| Features | Library | `feature-library` | `public/showcase/feature-library-light.webp`<br>`public/showcase/feature-library-dark.webp` |
| Features | Equalizer and vinyl widget | `feature-equalizer-widget` | `public/showcase/feature-equalizer-widget-light.webp`<br>`public/showcase/feature-equalizer-widget-dark.webp` |
| Showcase scene 1 | Player and synced lyrics | `showcase-player-lyrics` | `public/showcase/showcase-player-lyrics-light.webp`<br>`public/showcase/showcase-player-lyrics-dark.webp` |
| Showcase scene 2 | Floating lyrics | `showcase-floating-lyrics` | `public/showcase/showcase-floating-lyrics-light.webp`<br>`public/showcase/showcase-floating-lyrics-dark.webp` |
| Showcase scene 3 | Dynamic Island and ambient | `showcase-dynamic-island-ambient` | `public/showcase/showcase-dynamic-island-ambient-light.webp`<br>`public/showcase/showcase-dynamic-island-ambient-dark.webp` |
| Showcase scene 4 | Poster and lyric-video studio | `showcase-poster-studio` | `public/showcase/showcase-poster-studio-light.webp`<br>`public/showcase/showcase-poster-studio-dark.webp` |
| Gallery | Song poster output | `gallery-song-poster` | `public/showcase/gallery-song-poster.webp` |
| Gallery | Motion photo output or poster frame | `gallery-motion-photo` | `public/showcase/gallery-motion-photo.webp` |
| Gallery | Lyric video frame | `gallery-lyric-video` | `public/showcase/gallery-lyric-video.webp` |
| Gallery | GIF poster frame | `gallery-gif` | `public/showcase/gallery-gif.webp` |
| Gallery | Photo poster output | `gallery-photo-poster` | `public/showcase/gallery-photo-poster.webp` |
| Open source | About or Settings | `open-source-about-settings` | `public/showcase/open-source-about-settings-light.webp`<br>`public/showcase/open-source-about-settings-dark.webp` |
| Download | Home, app icon, or install state | `download-home-install` | `public/showcase/download-home-install-light.webp`<br>`public/showcase/download-home-install-dark.webp` |
| Closing CTA | Home with mini player | `closing-home-player` | `public/showcase/closing-home-player-light.webp`<br>`public/showcase/closing-home-player-dark.webp` |

## Downloads

The page reads the latest public release from `21xthSerenade/LilyBloom-Music` through the GitHub API and maps APK assets to 64-bit, 32-bit, x86_64, and Universal. If the API or an asset is unavailable, download buttons fall back to the official latest-release page.

## Move to the main repository

When the landing page and final Ventora assets are approved, move this project into `landing/` in `21xthSerenade/LilyBloom-Music`, point Vercel at that folder, verify the production deploy, then archive this staging repository so there is only one source of truth.
