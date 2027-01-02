import type { BridgeEvent } from '@lilybloom/shared/bridge';
import * as spotify from './spotify';
import { authState, invalidateAccounts, isSessionCookie } from './ytAuth';

/** A sign-in or sign-out elsewhere in the browser. */
export function createCookieWatcher(broadcast: (event: BridgeEvent) => void): (cookie: Browser.cookies.Cookie) => void {
  let cookieTimer: ReturnType<typeof setTimeout> | undefined;
  let spotifyCookieTimer: ReturnType<typeof setTimeout> | undefined;
  return (cookie) => {
    if (spotify.isSessionCookie(cookie)) {
      spotify.invalidateSession();
      clearTimeout(spotifyCookieTimer);
      spotifyCookieTimer = setTimeout(() => {
        spotify
          .authState()
          .then((data) => broadcast({ event: 'spotify.authState', data }))
          .catch((error: unknown) => console.warn('LilyBloom Music: reading the Spotify session failed', error));
      }, 1000);
      return;
    }
    if (!isSessionCookie(cookie)) return;
    invalidateAccounts();
    clearTimeout(cookieTimer);
    cookieTimer = setTimeout(() => {
      authState(true)
        .then((data) => broadcast({ event: 'yt.authState', data }))
        .catch((error: unknown) => console.warn('LilyBloom Music: reading the YouTube session failed', error));
    }, 1000);
  };
}
