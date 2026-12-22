/** Discord drops a whole activity whose button label isn't 1 to 32 characters. */
export const DISCORD_BUTTON_LABEL_MAX = 32;

/** A button's label with {song_name}, {artist_name} and {album_name} filled in. */
export function discordButtonLabel(
  text: string,
  fallback: string,
  track: { title: string; artist: string; album?: string | null },
): string {
  const label = (text || fallback)
    .replaceAll('{song_name}', track.title)
    .replaceAll('{artist_name}', track.artist)
    .replaceAll('{album_name}', track.album ?? '')
    .trim();
  if (!label) return fallback;
  const chars = [...label];
  return chars.length <= DISCORD_BUTTON_LABEL_MAX ? label : `${chars.slice(0, DISCORD_BUTTON_LABEL_MAX - 1).join('').trimEnd()}…`;
}
