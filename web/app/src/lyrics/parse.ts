import {
  line,
  lineAlignments,
  normalizedSyllables,
  withInstrumentalGaps,
  type LyricLine,
  type LyricSyllable,
  type LyricWord,
} from './model';
import { looksLikeKaraoke, parseEnhancedLrc, parseKaraoke, parseLrc } from './parseLrc';

export { decodeEntities, looksLikeKaraoke, parseEnhancedLrc, parseKaraoke, parseLrc } from './parseLrc';

/** Every wire format the providers use, read into the lyric model: ports of TtmlLyrics.kt. */

// ---- TTML (TtmlLyrics.kt) ---------------------------------------------------------------------

const SKIPPED_ROLES = new Set(['x-translation', 'x-roman']);
const BACKGROUND_ROLE = 'x-bg';

/** TTML clock values: 27.395, 1:05.20, 1:02:03.4, or a number with s/ms. */
export function ttmlTime(value: string | null | undefined): number | null {
  const raw = value?.trim();
  if (!raw) return null;
  if (raw.endsWith('ms')) {
    const ms = Number(raw.slice(0, -2));
    return Number.isFinite(ms) ? Math.trunc(ms) : null;
  }
  const parts = raw.replace(/s$/, '').split(':').map(Number);
  if (parts.some((p) => !Number.isFinite(p)) || parts.length > 3) return null;
  const seconds = parts.reduce((total, part) => total * 60 + part, 0);
  return Math.trunc(seconds * 1000);
}

/** An attribute named with a prefix, whichever way the DOM files it. */
function qualified(element: Element, name: string): string {
  const direct = element.getAttribute(name);
  if (direct) return direct;
  const local = name.split(':')[1] ?? name;
  for (const attribute of Array.from(element.attributes)) {
    if (attribute.name === name || attribute.name === local || attribute.localName === local) return attribute.value;
  }
  return '';
}

type Piece = { kind: 'text'; text: string } | { kind: 'timed'; text: string; start: number; end: number };

function hasTimedChild(element: Element): boolean {
  return Array.from(element.children).some((child) => child.getAttribute('begin') || hasTimedChild(child));
}

function collect(node: Node, out: Piece[], backing: Piece[]): void {
  for (const child of Array.from(node.childNodes)) {
    if (child.nodeType === 1) {
      const element = child as Element;
      const role = qualified(element, 'ttm:role');
      if (SKIPPED_ROLES.has(role)) continue;
      const sink = role === BACKGROUND_ROLE ? backing : out;
      const begin = ttmlTime(element.getAttribute('begin'));
      const end = ttmlTime(element.getAttribute('end'));
      if (begin !== null && end !== null && !hasTimedChild(element)) {
        sink.push({ kind: 'timed', text: element.textContent ?? '', start: begin, end });
      } else {
        collect(element, sink, backing);
      }
    } else if (child.nodeType === 3) {
      const text = child.textContent ?? '';
      if (text) out.push({ kind: 'text', text });
    }
  }
}

/** Glues syllables into words: whitespace, not the span boundary, ends a word. */
function mergeIntoWords(pieces: Piece[]): LyricWord[] {
  const words: LyricWord[] = [];
  let current = '';
  let syllables: LyricSyllable[] = [];
  let start = 0;
  let end = 0;
  let timed = false;
  const flush = () => {
    const text = current.trim();
    current = '';
    if (text && timed) words.push({ startMs: start, endMs: end, text, syllables: normalizedSyllables(syllables, text.length) });
    syllables = [];
    timed = false;
  };
  for (const piece of pieces) {
    if (piece.kind === 'text') {
      if (!piece.text.trim()) flush();
      else if (timed) current += piece.text;
      continue;
    }
    if (!piece.text.trim()) continue;
    if (/^\s/.test(piece.text)) flush();
    if (!current) start = piece.start;
    const from = current.length;
    current += piece.text.trim();
    syllables.push({ startMs: piece.start, endMs: piece.end, startChar: from, endChar: current.length });
    end = piece.end;
    timed = true;
    if (/\s$/.test(piece.text)) flush();
  }
  flush();
  return words;
}

function lineFrom(paragraph: Element): LyricLine | null {
  const pieces: Piece[] = [];
  const backingPieces: Piece[] = [];
  collect(paragraph, pieces, backingPieces);
  const words = mergeIntoWords(pieces);
  const backingWords = mergeIntoWords(backingPieces);
  const backing = backingWords.length
    ? line(backingWords[0]!.startMs, backingWords.map((w) => w.text).join(' '), { words: backingWords })
    : null;
  if (!words.length) {
    const text = paragraph.textContent?.trim() ?? '';
    const begin = ttmlTime(paragraph.getAttribute('begin'));
    if (begin === null || !text) return null;
    const end = ttmlTime(paragraph.getAttribute('end'));
    return line(begin, text, { sungUntilMs: end !== null && end > begin ? end : null });
  }
  const begin = ttmlTime(paragraph.getAttribute('begin')) ?? words[0]!.startMs;
  return line(Math.min(begin, words[0]!.startMs), words.map((w) => w.text).join(' '), { words, background: backing });
}

export function parseTtml(ttml: string): LyricLine[] {
  try {
    const document = new DOMParser().parseFromString(ttml, 'text/xml');
    if (document.getElementsByTagName('parsererror').length) return [];
    const types: Record<string, string> = {};
    const agents = document.getElementsByTagName('ttm:agent').length
      ? document.getElementsByTagName('ttm:agent')
      : document.getElementsByTagName('agent');
    for (const agent of Array.from(agents)) {
      const id = qualified(agent, 'xml:id');
      const type = agent.getAttribute('type');
      if (id && type) types[id] = type;
    }
    const sung: { line: LyricLine; agent: string | null }[] = [];
    for (const paragraph of Array.from(document.getElementsByTagName('p'))) {
      const l = lineFrom(paragraph);
      if (l) sung.push({ line: l, agent: qualified(paragraph, 'ttm:agent') || null });
    }
    sung.sort((a, b) => a.line.timeMs - b.line.timeMs);
    const sides = lineAlignments(
      sung.map((s) => s.agent),
      types,
    );
    return withInstrumentalGaps(sung.map((s, i) => ({ ...s.line, alignment: sides[i]! })));
  } catch {
    return [];
  }
}

// ---- Whatever a provider sent (ProviderLyrics.kt) ------------------------------------------------

const CONTENT_KEYS = [
  'ttml', 'ttmlContent', 'lyrics', 'lrc', 'content', 'text', 'plainLyrics', 'syncedLyrics',
  'line', 'lines', 'lyric', 'data', 'result', 'response',
];

function extract(value: unknown): string | null {
  if (value === null || value === undefined) return null;
  if (typeof value === 'string') {
    const text = value.trim();
    try {
      const nested: unknown = JSON.parse(text);
      if (nested && typeof nested === 'object') return extract(nested);
    } catch {
      // Not JSON: the text itself.
    }
    return text;
  }
  if (Array.isArray(value)) return value.map(extract).filter(Boolean).join('\n') || null;
  if (typeof value === 'object') {
    const object = value as Record<string, unknown>;
    if (object.isError === true || object.ok === false || (object.error && object.error !== false && object.error !== '')) return null;
    for (const key of CONTENT_KEYS) {
      const found = key in object ? extract(object[key]) : null;
      if (found) return found;
    }
    return extract(object.metadata) ?? extract(object.words);
  }
  return null;
}

/** Providers sometimes wrap the lyric string in one or two JSON envelopes. */
export function unwrap(raw: string): string | null {
  let value = raw.replace(/﻿/g, '').trim();
  if (value.startsWith('```')) {
    const lines = value.split('\n').slice(1);
    if (lines.at(-1)?.trim() === '```') lines.pop();
    value = lines.join('\n').trim();
  }
  if (!value) return null;
  try {
    return extract(JSON.parse(value))?.trim() || null;
  } catch {
    return value;
  }
}

function unescapeTtml(value: string): string {
  return /&lt;tt/i.test(value)
    ? value.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#39;|&apos;/g, "'").replace(/&amp;/g, '&')
    : value;
}

function plain(content: string): LyricLine[] {
  if (/\b(?:lyrics? (?:not found|unavailable)|error)\b/i.test(content)) return [];
  return content
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l && !/^\[[A-Za-z]+:.*\]$/.test(l))
    .map((l) => line(0, l));
}

export interface Parsed {
  lines: LyricLine[];
  /** The original document, when it was TTML: am-lyrics renders it as is. */
  ttml: string | null;
}

/** Turns any provider's body into lines (and keeps a TTML original). */
export function parseProvider(raw: string): Parsed | null {
  const unwrapped = unwrap(raw);
  if (!unwrapped) return null;
  const content = unescapeTtml(unwrapped);
  let lines: LyricLine[];
  let ttml: string | null = null;
  if (/<tt(?:\s|>)/i.test(content) || /http:\/\/www\.w3\.org\/ns\/ttml/i.test(content)) {
    lines = parseTtml(content);
    ttml = content;
  } else if (looksLikeKaraoke(content)) lines = parseKaraoke(content);
  else if (content.trimStart().startsWith('<')) lines = [];
  else {
    lines = parseEnhancedLrc(content);
    if (!lines.length) lines = parseLrc(content);
    if (!lines.length) lines = plain(content);
  }
  return lines.some((l) => l.text.trim()) ? { lines, ttml } : null;
}

export { plain as plainLines };
