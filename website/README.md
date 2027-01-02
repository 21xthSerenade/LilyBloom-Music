# LilyBloom Website

Production website and illustrated Wiki for LilyBloom Music, live at [lilybloom-music.vercel.app](https://lilybloom-music.vercel.app) with the Wiki at [/wiki](https://lilybloom-music.vercel.app/wiki).

This folder is the source of truth. Vercel deploys production from the `main` branch with this folder as the root directory. The site is a Vite vanilla static site using GSAP and ScrollTrigger for scroll storytelling, Motion for micro-interactions, and Lenis for desktop smooth scrolling. It supports system and manual light and dark themes, plus automatic and manual language selection in the same 22 languages as the Android app (English, Arabic, German, Spanish, French, Hindi, Indonesian, Italian, Japanese, Korean, Dutch, Polish, Portuguese, Russian, Swedish, Thai, Turkish, Vietnamese, Simplified Chinese, Traditional Chinese, Hong Kong Traditional Chinese, and Taiwan Traditional Chinese). Copy is formal and polite in every language. English, Indonesian, and Japanese ship in the main bundles; the other 19 languages lazy load from `src/locales/` so visitors only download the language they read. Screenshots are real app captures and are shared across all website languages.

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
- Root directory: `website`
- Production branch: `main`
- Build command: `npm run build`
- Output directory: `dist`
- `vercel.json` is already configured.

## Showcase assets

Real screenshots and gallery outputs live in `public/showcase/`, with the machine-readable slot list in `public/showcase/manifest.json`. Light and dark pairs follow the naming pattern `<slot>-light.webp` and `<slot>-dark.webp`. Gallery outputs are the song poster, motion photo, lyric video, GIF, and photo poster.

## Downloads

The page reads the latest public release from `21xthSerenade/LilyBloom-Music` through the GitHub API and maps APK assets to 64-bit, 32-bit, x86_64, and Universal. If the API or an asset is unavailable, download buttons fall back to the official latest-release page.
