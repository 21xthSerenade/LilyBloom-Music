/** Lyric providers the page can't reach itself (prompt §10.1). */
export const LYRIC_ORIGINS = [
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
  'https:
] as const;

export const patternOf = (origin: string) => `${origin}/*`;

