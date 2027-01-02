package com.lilybloom.music.data.sources

/** Visual intros/outros can make the video substantially longer than its audio master. */
internal const val VIDEO_DURATION_LIMIT_SEC = 90

internal const val BRACKET_PASSES = 3
internal const val DASH_PASSES = 3

internal val CJK_BLOCKS = setOf(
    Character.UnicodeBlock.HIRAGANA,
    Character.UnicodeBlock.KATAKANA,
    Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
    Character.UnicodeBlock.HANGUL_SYLLABLES,
)

internal val BRACKETED = Regex("""[(\[]([^()\[\]]*)[)\]]""")
internal val DASH = Regex("""\s+[-–—|]+\s+""")
internal val FEATURING = Regex("""\b(feat|ft|featuring|with)\b.*""")
/** The Portuguese spelling of the same credit, see [parseTitle]. */
internal val PT_BR_FEATURING = Regex(
    """\bpart\.\s+(?!(?:\d|[ivx]+\b))[^)\]]*[)\]]?|\bpart\s+(?:esp\.?|especial)\b[^)\]]*[)\]]?""",
    RegexOption.IGNORE_CASE,
)
/** `~` and the wave dash `〜` join words in Japanese titles ("真夜中のドア〜stay"). */
internal val WORD_SPLIT = Regex("""[\s.·~〜]+""")
/** What survives into identity: any language's letters and digits. */
internal val NON_ALNUM = Regex("""[^\p{L}\p{N}]""")
internal val LATIN = Regex("[a-z0-9]")
internal const val LATIN_QUERY_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789 "
internal val KANA_ROMAJI: Map<Char, String> = run {
    fun row(consonant: String, kana: String, vowels: String = "aiueo"): Map<Char, String> =
        kana.toList().zip(vowels.toList()).associate { (k, v) -> k to "$consonant$v" }
    buildMap {
        putAll(row("", "あいうえお"))
        putAll(row("k", "かきくけこ")); putAll(row("g", "がぎぐげご"))
        putAll(row("s", "さしすせそ")); put('し', "shi")
        putAll(row("z", "ざじずぜぞ")); put('じ', "ji")
        putAll(row("t", "たちつてと")); put('ち', "chi"); put('つ', "tsu")
        putAll(row("d", "だぢづでど")); put('ぢ', "ji"); put('づ', "zu")
        putAll(row("n", "なにぬねの"))
        putAll(row("h", "はひふへほ")); put('ふ', "fu")
        putAll(row("b", "ばびぶべぼ")); putAll(row("p", "ぱぴぷぺぽ"))
        putAll(row("m", "まみむめも"))
        put('や', "ya"); put('ゆ', "yu"); put('よ', "yo")
        putAll(row("r", "らりるれろ"))
        put('わ', "wa"); put('を', "wo"); put('ん', "n")
        put('ゔ', "vu")
        put('ぁ', "a"); put('ぃ', "i"); put('ぅ', "u"); put('ぇ', "e"); put('ぉ', "o")
        put('ゃ', "ya"); put('ゅ', "yu"); put('ょ', "yo"); put('ゎ', "wa")
        put('ゕ', "ka"); put('ゖ', "ke")
    }
}
internal val SMALL_Y = mapOf('ゃ' to "ya", 'ゅ' to "yu", 'ょ' to "yo")
internal val SMALL_V = mapOf('ぁ' to "a", 'ぃ' to "i", 'ぅ' to "u", 'ぇ' to "e", 'ぉ' to "o")
internal val CONS_OVERRIDES = mapOf(
    "shi" to "sh", "chi" to "ch", "tsu" to "ts", "fu" to "f", "ji" to "j", "zu" to "z",
)
internal val CJK_OPEN = Regex("[「『【〈《〔［｛]")
internal val CJK_CLOSE = Regex("[」』】〉》〕］｝]")
internal val ARTIST_SEPARATORS =
    Regex("""\s*(?:[,&/;·|、，×]|\band\b|\bx\b|\bvs\.?\b|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)\s*""")

/** What makes a listing a different recording rather than a different listing of the same. */
internal val VERSION_WORDS = setOf(
    "remix", "remixes", "rmx", "refix", "flip", "bootleg", "mashup", "medley",
    "live", "concert", "unplugged", "acoustic", "instrumental", "karaoke",
    "vocals", "vocal", "acapella", "acappella", "backing", "stems", "stem",
    "cover", "demo", "reprise", "remake", "rework", "extended", "edit",
    "version", "mix", "dub", "vip", "session", "sessions",
    "sped", "slowed", "reverb", "nightcore", "lofi", "orchestral", "symphonic",
    "part", "pt", "chapter",
    "カバー", "カラオケ", "リミックス", "ライブ", "アコースティック",
    "インスト", "バージョン", "歌ってみた", "踊ってみた", "弾いてみた",
    "翻唱", "现场", "混音",
    "커버", "라이브", "리믹스",
)

/** The [VERSION_WORDS] that are a take even printed bare at the end of a title ("Kizuna No. */
internal val TRAILING_TAKES = setOf(
    "instrumental", "karaoke", "acapella", "acappella", "remix", "rmx", "nightcore",
)

/** Takes whose absence from the audio is the point. */
internal val NOVOCAL_TAKES = setOf(
    "instrumental", "karaoke", "acapella", "acappella", "backing", "stems", "stem",
)

/** Asides that read like a version and describe the ordinary release. */
internal val NEUTRAL_SEGMENTS = setOf(
    "albumversion", "originalversion", "originalmix", "singleversion",
    "radioversion", "radioedit", "stereoversion", "monoversion",
    "studioversion", "fullversion", "standardversion", "explicitversion",
    "deluxeversion", "originaltrack",
)

/** Where YouTube Music prints a type instead of an artist: "… — Música". */
internal val YOUTUBE_TYPE_LABELS = setOf(
    "música", "musica", "vídeo", "video", "song", "album", "álbum", "artista", "artist",
)

/** Packaging words, worth nothing as a tie-break because everything has them. */
internal val NOISE_WORDS = setOf(
    "official", "video", "audio", "lyrics", "lyric", "lyrical", "visualizer",
    "song", "songs", "full", "music", "the", "and", "from", "feat", "ft",
    "featuring", "with", "new", "latest", "free", "download", "remaster",
    "remastered", "explicit", "clean", "bonus", "track", "deluxe", "original",
    "album", "single", "hd", "hq", "4k", "mp3",
)

internal val ALBUM_NOISE_WORDS = setOf(
    "album", "deluxe", "edition", "expanded", "remaster", "remastered",
    "version", "explicit", "clean", "bonus", "anniversary",
)

/** Trailing labels an upload hangs on a title with no brackets to hold them. */
internal val TRAILING_NOISE = setOf(
    "song", "songs", "video", "audio", "lyrics", "lyric", "lyrical",
    "official", "full", "hd", "hq", "4k", "mp3", "ost", "soundtrack",
)

/** Dropped from the core so that "Jack and Jill" and "Jack & Jill" are one title. */
internal val JOINING_WORDS = setOf("and")
