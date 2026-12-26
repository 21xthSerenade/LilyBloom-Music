import {
  line,
  MIN_GAP_MS,
  withInstrumentalGaps,
  wordsFromRuns,
  type LyricLine,
  type LyricWord,
  type TimedRun,
} from './model';

/** SimpMusic and friends serve HTML-escaped text. */
/** fromCodePoint throws past U+10FFFF, which would take the whole lookup down. */
const codePoint = (entity: string, value: number) => (value <= 0x10ffff ? String.fromCodePoint(value) : entity);

export function decodeEntities(text: string): string {
  if (!text.includes('&')) return text;
  return text
    .replace(/&#x([0-9a-fA-F]+);/g, (entity, hex: string) => codePoint(entity, Number.parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (entity, dec: string) => codePoint(entity, Number(dec)))
    .replace(/&apos;/g, "'")
    .replace(/&quot;/g, '"')
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&');
}

// ---- Enhanced (A2) LRC (EnhancedLrc.kt) -----------------------------------------------------

const A2_LINE = /^\[(\d{1,3}):(\d{2})[.:](\d{2,3})\](.*)$/;
const A2_WORD = /<(\d{1,3}):(\d{2})[.:](\d{2,3})>([^<]*)/g;
const TAIL_MS = 800;

function stamp(minutes: string, seconds: string, fraction: string): number {
  const fractionMs = fraction.length === 3 ? Number(fraction) : Number(fraction) * 10;
  return Number(minutes) * 60_000 + Number(seconds) * 1000 + fractionMs;
}

/** Empty when the LRC carries no word stamps, so the caller can fall back to plain LRC. */
export function parseEnhancedLrc(lrc: string): LyricLine[] {
  const rows = lrc
    .split(/\r?\n/)
    .map((l) => A2_LINE.exec(l.trim()))
    .filter((m): m is RegExpExecArray => !!m)
    .map((m) => ({ timeMs: stamp(m[1]!, m[2]!, m[3]!), words: [...m[4]!.matchAll(A2_WORD)], plain: m[4]!.trim() }))
    .sort((a, b) => a.timeMs - b.timeMs);
  if (!rows.some((r) => r.words.length)) return [];
  const lines: LyricLine[] = [];
  rows.forEach((row, index) => {
    if (!row.words.length) {
      const text = decodeEntities(row.plain);
      if (text) lines.push(line(row.timeMs, text));
      return;
    }
    const last = row.words.at(-1)!;
    const lineEnd = rows[index + 1]?.timeMs ?? stamp(last[1]!, last[2]!, last[3]!) + TAIL_MS;
    const runs: TimedRun[] = row.words.map((m, i) => {
      const next = row.words[i + 1];
      return {
        startMs: stamp(m[1]!, m[2]!, m[3]!),
        endMs: next ? stamp(next[1]!, next[2]!, next[3]!) : lineEnd,
        raw: decodeEntities(m[4]!),
      };
    });
    const words = wordsFromRuns(runs);
    if (!words.length) return;
    lines.push(line(Math.min(row.timeMs, words[0]!.startMs), words.map((w) => w.text).join(' '), { words }));
  });
  return withInstrumentalGaps(lines);
}

// ---- Plain LRC (LrcLib.parseLrc) --------------------------------------------------------------

const LRC_STAMP = /\[(\d{1,2}):(\d{2})[.:](\d{2,3})\]/;
const WORD_STAMP = /<(\d{1,3}):(\d{2})[.:](\d{2,3})>/g;
const ALIGNMENT_MARKER = '<R>';

export function parseLrc(lrc: string): LyricLine[] {
  const all: LyricLine[] = [];
  for (const raw of lrc.split(/\r?\n/)) {
    const match = LRC_STAMP.exec(raw);
    if (!match) continue;
    // `[00:12.00][00:45.00]Chorus` is one line sung at each stamp: the compressed form for a repeat.
    const stamps = [match];
    let end = match.index + match[0].length;
    for (let next = LRC_STAMP.exec(raw.slice(end)); next?.index === 0; next = LRC_STAMP.exec(raw.slice(end))) {
      stamps.push(next);
      end += next[0].length;
    }
    let body = raw.slice(end);
    let alignment: LyricLine['alignment'] = 'start';
    if (body.startsWith(ALIGNMENT_MARKER)) {
      body = body.slice(ALIGNMENT_MARKER.length);
      alignment = 'end';
    }
    const marks = [...body.matchAll(WORD_STAMP)];
    const runs: TimedRun[] = marks.map((mark, i) => {
      const until = marks[i + 1]?.index ?? body.length;
      const startMs = stamp(mark[1]!, mark[2]!, mark[3]!);
      const next = marks[i + 1];
      return {
        startMs,
        endMs: next ? stamp(next[1]!, next[2]!, next[3]!) : startMs,
        raw: body.slice((mark.index ?? 0) + mark[0].length, until),
      };
    });
    for (const at of stamps) {
      all.push(
        line(stamp(at[1]!, at[2]!, at[3]!), body.replace(WORD_STAMP, '').trim(), {
          words: marks.length ? wordsFromRuns(runs) : [],
          alignment,
        }),
      );
    }
  }
  all.sort((a, b) => a.timeMs - b.timeMs);
  const kept = all.filter((l, index) => {
    if (l.text) return true;
    const next = all[index + 1];
    return !next || next.timeMs - l.timeMs >= MIN_GAP_MS;
  });
  const first = kept[0];
  return first && first.text && first.timeMs >= MIN_GAP_MS ? [line(0, ''), ...kept] : kept;
}

// ---- QQ/QRC and NetEase YRC (KaraokeLrc) ------------------------------------------------------

const KARAOKE_LINE = /^\[(\d{1,8}),(\d{1,8})\](.*)$/;
const PREFIX_WORD = /\((\d{1,8}),(\d{1,8})(?:,\d{1,8})?\)([^()]*)/g;
const SUFFIX_WORD = /([^()]*)\((\d{1,8}),(\d{1,8})(?:,\d{1,8})?\)/g;
const KARAOKE_TIME = /\(\d{1,8},\d{1,8}(?:,\d{1,8})?\)/g;
const LYRIC_CONTENT = /LyricContent\s*=\s*"([^"]*)"/i;

function karaokeContent(raw: string): string {
  const inner = LYRIC_CONTENT.exec(raw)?.[1];
  return inner
    ? inner.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&')
    : raw;
}

export function looksLikeKaraoke(raw: string): boolean {
  return karaokeContent(raw)
    .split(/\r?\n/)
    .some((l) => {
      const body = KARAOKE_LINE.exec(l.trim())?.[3];
      return !!body && (new RegExp(PREFIX_WORD.source).test(body) || new RegExp(SUFFIX_WORD.source).test(body));
    });
}

export function parseKaraoke(raw: string): LyricLine[] {
  const rows: LyricLine[] = [];
  for (const source of karaokeContent(raw).split(/\r?\n/)) {
    const match = KARAOKE_LINE.exec(source.trim());
    if (!match) continue;
    const lineStart = Number(match[1]);
    const lineDuration = Number(match[2]);
    const body = match[3]!;
    const run = (text: string, start: string, duration: string): TimedRun => ({
      startMs: Number(start),
      endMs: Number(start) + Number(duration),
      raw: decodeEntities(text),
    });
    const prefixed = wordsFromRuns([...body.matchAll(PREFIX_WORD)].map((m) => run(m[3]!, m[1]!, m[2]!)));
    const suffixed = wordsFromRuns([...body.matchAll(SUFFIX_WORD)].map((m) => run(m[1]!, m[2]!, m[3]!)));
    const length = (words: LyricWord[]) => words.reduce((n, w) => n + w.text.length, 0);
    const words = length(prefixed) >= length(suffixed) ? prefixed : suffixed;
    if (!words.length) continue;
    const text = decodeEntities(body.replace(KARAOKE_TIME, '')).trim();
    if (!text) continue;
    rows.push(
      line(Math.min(lineStart, words[0]!.startMs), text, {
        words,
        sungUntilMs: lineDuration > 0 ? lineStart + lineDuration : null,
      }),
    );
  }
  return withInstrumentalGaps(rows.sort((a, b) => a.timeMs - b.timeMs));
}
