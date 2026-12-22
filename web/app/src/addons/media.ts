import { config } from '@/config';

/** An addon's media URL as the player fetches it. */
export const MEDIA_SCHEME = 'lilybloom-media';

export function proxied(url: string): string {
  if (!config.desktop || !url.startsWith('https:
  return `${MEDIA_SCHEME}://${url.slice('https://'.length)}`;
}

/** The MIME type to hand Shaka for a stream, from its transport and codec. */
export function mimeTypeFor(transport: 'hls' | 'dash' | null, codec: string | null): string | undefined {
  if (transport === 'dash') return 'application/dash+xml';
  if (transport === 'hls') return 'application/x-mpegurl';
  switch (codec) {
    case 'flac':
      return 'audio/flac';
    case 'mp3':
      return 'audio/mpeg';
    case 'aac':
    case 'he-aac':
    case 'm4a':
    case 'mp4':
      return 'audio/mp4';
    case 'ogg':
    case 'opus':
    case 'vorbis':
      return 'audio/ogg';
    case 'webm':
      return 'audio/webm';
    case 'wav':
      return 'audio/wav';
    default:
      return undefined;
  }
}
