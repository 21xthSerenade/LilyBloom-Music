import type {
  SpotifyAuthState,
  SpotifyPage,
  SpotifyPlaylist,
  SpotifyTrack,
} from '@lilybloom/shared/bridge';
import { arr, num, obj, path, sized, str, type Json } from './spotify/parse';
import {
  PREFS_KEY,
  WEB_PLAYER,
  accessToken,
  clientToken,
  getProfileCache,
  invalidateSession,
  invalidateTokens,
  prefs,
  setProfileCache,
  webPlayer,
  type Operation,
} from './spotify/session';
export { parseCanvas, parseLikedPage, parsePlaylistPage, parseSearchTracks, parseTrackPage } from './spotify/parse';
export { SpotifyAuthError, invalidateSession, queryHashIn, secretsIn, totp, unescapeJs } from './spotify/session';

/** Spotify (prompt §7.1), with the user's own open.spotify.com session. */

const PATHFINDER = 'https:

/** Liked Songs has no playlist uri; SpotifyLibrary.LIKED_ID. */
export const LIKED_ID = 'liked';
const LIKED_COVER = 'https:

// ---- Pathfinder -----------------------------------------------------------------

async function gql(operation: Operation, variables: Json, retried = false): Promise<Json> {
  const bearer = await accessToken();
  const player = await webPlayer();
  const clientTok = await clientToken();
  const response = await fetch(PATHFINDER, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${bearer.token}`,
      Accept: 'application/json',
      'Content-Type': 'application/json;charset=UTF-8',
      'App-Platform': 'WebPlayer',
      ...(clientTok && { 'Client-Token': clientTok }),
    },
    body: JSON.stringify({
      variables,
      operationName: operation,
      extensions: { persistedQuery: { version: 1, sha256Hash: player.hashes[operation] } },
    }),
  });
  if (response.status === 401 && !retried) {
    invalidateTokens();
    return gql(operation, variables, true);
  }
  const body = (await response.json().catch(() => null)) as Json | null;
  const errors = (body?.errors as { message?: string }[] | undefined)?.map((e) => e.message ?? '') ?? [];
  // A rebuilt web player retires the old hash: look it up again once.
  if (errors.some((m) => /PersistedQueryNotFound/i.test(m)) && !retried) {
    await webPlayer(true);
    return gql(operation, variables, true);
  }
  if (!response.ok) throw new Error(`Spotify ${operation} failed (${response.status})`);
  if (!body) throw new Error(`Spotify ${operation} answered with something other than JSON`);
  if (errors.length && !body.data) throw new Error(errors.join('; '));
  return body;
}

// ---- Parsing (SpotifyLibrary.kt) -------------------------------------------------

export async function playlists(offset: number): Promise<SpotifyPage<SpotifyPlaylist>> {
  const page = parsePlaylistPage(
    await gql('libraryV3', {
      filters: ['Playlists'],
      order: null,
      textFilter: '',
      features: ['LIKED_SONGS', 'YOUR_EPISODES_V2', 'PRERELEASES', 'EVENTS'],
      limit: 50,
      offset,
      flatten: true,
      expandedFolders: [],
      folderUri: null,
      includeFoldersWhenFlattening: false,
    }),
  );
  // Liked Songs is not a playlist to the library query; it always comes first.
  if (offset === 0) page.items.unshift({ id: LIKED_ID, name: 'Liked Songs', owner: null, imageUrl: LIKED_COVER });
  return page;
}

export async function tracks(playlistId: string, offset: number): Promise<SpotifyPage<SpotifyTrack>> {
  if (playlistId === LIKED_ID) return parseLikedPage(await gql('fetchLibraryTracks', { offset, limit: 100 }));
  return parseTrackPage(
    await gql('fetchPlaylist', { uri: `spotify:playlist:${playlistId}`, offset, limit: 100, enableWatchFeedEntrypoint: false }),
  );
}

/** A playlist's name and cover at full size (the library list only carries a thumbnail). */
export async function playlistInfo(playlistId: string): Promise<{ name: string; owner: string | null; imageUrl: string | null; total: number }> {
  if (playlistId === LIKED_ID) {
    const page = parseLikedPage(await gql('fetchLibraryTracks', { offset: 0, limit: 1 }));
    return { name: 'Liked Songs', owner: null, imageUrl: LIKED_COVER, total: page.total };
  }
  const root = await gql('fetchPlaylist', { uri: `spotify:playlist:${playlistId}`, offset: 0, limit: 1, enableWatchFeedEntrypoint: false });
  const playlist = obj(path(root, 'data', 'playlistV2'));
  return {
    name: str(playlist?.name) ?? 'Playlist',
    owner: str(path(playlist, 'ownerV2', 'data', 'name')),
    imageUrl: largest(path(arr(path(playlist, 'images', 'items'))[0], 'sources')),
    total: num(path(playlist, 'content', 'totalCount')) ?? 0,
  };
}

export async function searchTracks(query: string): Promise<SpotifyTrack[]> {
  return parseSearchTracks(
    await gql('searchTracks', {
      searchTerm: query,
      offset: 0,
      limit: 10,
      numberOfTopResults: 5,
      includeAudiobooks: false,
      includePreReleases: false,
      includeAuthors: false,
    }),
  );
}

/** A track's canvas by Spotify id. Signed in only: anonymous tokens are shown none. */
export async function canvas(trackId: string): Promise<string | null> {
  return parseCanvas(await gql('canvas', { trackUri: `spotify:track:${trackId}` }));
}

// ---- Sign-in state ---------------------------------------------------------------

// ---- Sign-in state ---------------------------------------------------------------

export async function setConnected(connected: boolean): Promise<SpotifyAuthState> {
  await browser.storage.local.set({ [PREFS_KEY]: { connected } });
  invalidateSession();
  return authState();
}

/** `sp_dc` arriving or leaving is a Spotify sign-in or sign-out. */
export function isSessionCookie(cookie: Browser.cookies.Cookie): boolean {
  return cookie.name === 'sp_dc' && cookie.domain.endsWith('spotify.com');
}

export async function authState(): Promise<SpotifyAuthState> {
  const cookie = await browser.cookies.get({ url: `${WEB_PLAYER}/`, name: 'sp_dc' }).catch(() => null);
  const browserSignedIn = !!cookie?.value;
  const { connected } = await prefs();
  const base: SpotifyAuthState = { browserSignedIn, connected, signedIn: false, user: null, problem: null };
  if (!browserSignedIn || !connected) return base;
  try {
    let cachedProfile = getProfileCache();
    if (!cachedProfile) {
      const profile = obj(path(await gql('profileAttributes', {}), 'data', 'me', 'profile'));
      cachedProfile = {
        name: str(profile?.name) ?? str(profile?.username) ?? 'Spotify',
        avatarUrl: sized(path(profile, 'avatar', 'sources'), 64),
      };
      setProfileCache(cachedProfile);
    }
    return { ...base, signedIn: true, user: cachedProfile };
  } catch (error) {
    return { ...base, problem: error instanceof Error ? error.message : String(error) };
  }
}
