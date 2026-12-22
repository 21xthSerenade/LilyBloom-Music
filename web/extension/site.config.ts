/** The web player's production origin. */
export const PRODUCTION_ORIGIN = 'https:

/** The same site at its Cloudflare Pages address (the production branch's deploy). */
const PAGES_ORIGIN = 'https:

/** The Vite dev server (web/app/vite.config.ts pins the port). */
const DEV_ORIGIN = 'http:

/** The web app origins this extension serves. */
export const SITE_ORIGINS: string[] = (
  process.env.LILYBLOOM_SITE_ORIGINS ??
  [PRODUCTION_ORIGIN, PAGES_ORIGIN, ...(process.env.LILYBLOOM_STORE_BUILD === '1' ? [] : [DEV_ORIGIN])].join(',')
)
  .split(',')
  .map((o) => o.trim().replace(/\/+$/, ''))
  .filter(Boolean);

/** Match patterns can't carry a port, so `http://localhost:5173` becomes. */
export function matchPatternsFor(origins: string[]): string[] {
  return [...new Set(origins.map((o) => {
    const url = new URL(o);
    return `${url.protocol}//${url.hostname}/*`;
  }))];
}
