import { readFileSync } from 'node:fs';
import { defineConfig } from 'wxt';
import { LYRIC_ORIGINS, patternOf } from './lib/lyricHosts';
import { matchPatternsFor, SITE_ORIGINS } from './site.config';

/** LILYBLOOM_STORE_BUILD=1 for a Chrome Web Store upload. */
const STORE_BUILD = process.env.LILYBLOOM_STORE_BUILD === '1';

/** Discord presence is user-token automation (prompt §7.3). */
const DISCORD_PRESENCE = process.env.DISCORD_PRESENCE ? process.env.DISCORD_PRESENCE === '1' : !STORE_BUILD;
const DISCORD_ORIGINS = ['https:

const devPublicKey = readFileSync(new URL('./dev-key/public-key.txt', import.meta.url), 'utf8').trim();

export default defineConfig({
  manifestVersion: 3,
  vite: () => ({
    define: {
      __SITE_ORIGINS__: JSON.stringify(SITE_ORIGINS),
      __DISCORD_PRESENCE__: JSON.stringify(DISCORD_PRESENCE),
    },
  }),
  manifest: ({ browser }) => ({
    name: 'LilyBloom Music',
    description: 'Connects the LilyBloom Music web player to YouTube Music, Spotify and Discord.',
    homepage_url: SITE_ORIGINS[0],
    permissions: ['storage', 'declarativeNetRequest', 'cookies', ...(DISCORD_PRESENCE ? ['scripting'] : [])],
    host_permissions: [
      'https:
      'https:
      'https:
      'https:
      'https:
      'https:
      'https:
      'https:
      'https:
      ...matchPatternsFor(SITE_ORIGINS),
    ],
    optional_host_permissions: [...LYRIC_ORIGINS.map(patternOf), ...(DISCORD_PRESENCE ? DISCORD_ORIGINS : [])],
    ...(browser === 'firefox'
      ? {
          browser_specific_settings: {
            gecko: {
              id: 'extension@lilybloom.kushagrasingh.in',
              strict_min_version: '128.0',
              data_collection_permissions: { required: ['none'] },
            },
          },
        }
      : {
          externally_connectable: { matches: matchPatternsFor(SITE_ORIGINS) },
          ...(!STORE_BUILD && { key: devPublicKey }),
        }),
  }),
  filterEntrypoints: DISCORD_PRESENCE ? undefined : ['background', 'popup', 'grant', 'relay'],
  hooks: {
    'build:manifestGenerated': (wxt, manifest) => {
      for (const script of manifest.content_scripts ?? []) {
        if (script.js?.some((file) => file.includes('relay'))) {
          script.matches = matchPatternsFor(SITE_ORIGINS);
        }
      }
    },
  },
});
