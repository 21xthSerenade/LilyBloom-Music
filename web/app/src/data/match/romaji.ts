const KANA_ROMAJI: Map<string, string> = (() => {
  const map = new Map<string, string>();
  const row = (consonant: string, kana: string, vowels = 'aiueo') =>
    [...kana].forEach((k, i) => map.set(k, consonant + vowels[i]));
  row('', 'あいうえお');
  row('k', 'かきくけこ');
  row('g', 'がぎぐげご');
  row('s', 'さしすせそ');
  map.set('し', 'shi');
  row('z', 'ざじずぜぞ');
  map.set('じ', 'ji');
  row('t', 'たちつてと');
  map.set('ち', 'chi');
  map.set('つ', 'tsu');
  row('d', 'だぢづでど');
  map.set('ぢ', 'ji');
  map.set('づ', 'zu');
  row('n', 'なにぬねの');
  row('h', 'はひふへほ');
  map.set('ふ', 'fu');
  row('b', 'ばびぶべぼ');
  row('p', 'ぱぴぷぺぽ');
  row('m', 'まみむめも');
  map.set('や', 'ya');
  map.set('ゆ', 'yu');
  map.set('よ', 'yo');
  row('r', 'らりるれろ');
  map.set('わ', 'wa');
  map.set('を', 'wo');
  map.set('ん', 'n');
  map.set('ゔ', 'vu');
  for (const [k, v] of Object.entries({ ぁ: 'a', ぃ: 'i', ぅ: 'u', ぇ: 'e', ぉ: 'o', ゃ: 'ya', ゅ: 'yu', ょ: 'yo', ゎ: 'wa', ゕ: 'ka', ゖ: 'ke' })) {
    map.set(k, v);
  }
  return map;
})();
const SMALL_Y: Record<string, string> = { ゃ: 'ya', ゅ: 'yu', ょ: 'yo' };
const SMALL_V: Record<string, string> = { ぁ: 'a', ぃ: 'i', ぅ: 'u', ぇ: 'e', ぉ: 'o' };
const CONS_OVERRIDES: [string, string][] = [
  ['shi', 'sh'], ['chi', 'ch'], ['tsu', 'ts'], ['fu', 'f'], ['ji', 'j'], ['zu', 'z'],
];

/** Katakana to hiragana, as the Kotlin `c.code - 0x60` over 'ァ'..'ヶ'. */
const toHiragana = (c: string | undefined): string | undefined => {
  if (c === undefined) return undefined;
  const code = c.charCodeAt(0);
  return code >= 0x30a1 && code <= 0x30f6 ? String.fromCharCode(code - 0x60) : c;
};

export function romajiOf(text: string): string {
  let out = '';
  let geminate = false;
  let lastVowel: string | null = null;
  const emit = (roma: string) => {
    let r = roma;
    if (geminate) {
      geminate = false;
      r = r.startsWith('ch') ? `t${r}` : r.startsWith('sh') ? `s${r}` : r.startsWith('ts') ? `t${r}` : `${r[0]}${r}`;
    }
    out += r;
    lastVowel = [...r].reverse().find((c) => 'aeiou'.includes(c)) ?? null;
  };
  let i = 0;
  while (i < text.length) {
    const c = toHiragana(text[i])!;
    if (c === 'っ') {
      geminate = true;
      i++;
    } else if (c === 'ー') {
      if (lastVowel) out += lastVowel;
      i++;
    } else if (c === 'ん') {
      const peek = KANA_ROMAJI.get(toHiragana(text[i + 1]) ?? '')?.[0];
      emit(peek === 'b' || peek === 'm' || peek === 'p' ? 'm' : 'n');
      i++;
    } else {
      const base = KANA_ROMAJI.get(c);
      if (base === undefined) {
        out += text[i];
        lastVowel = null;
        geminate = false;
        i++;
      } else {
        const next = toHiragana(text[i + 1]);
        const small = next !== undefined ? (SMALL_Y[next] ?? SMALL_V[next]) : undefined;
        if (small !== undefined) {
          const cons = CONS_OVERRIDES.find(([key]) => base.startsWith(key))?.[1] ?? base.slice(0, -1);
          const glide = cons === 'sh' || cons === 'ch' || cons === 'j' ? small.replace(/^y/, '') : small;
          emit(cons + glide);
          i += 2;
        } else {
          emit(base);
          i++;
        }
      }
    }
  }
  return out;
}

// ── Artist ─────────────────────────────────────────────────────────────────
