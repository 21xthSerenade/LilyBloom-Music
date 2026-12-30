package com.lilybloom.music.data

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.InnertubeParser
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isOwnVideoItem
import com.lilybloom.music.data.model.ownAudioVersion
import com.lilybloom.music.data.model.ownVideoVersion
import com.lilybloom.music.data.sources.TrackMatcher
import kotlinx.coroutines.CancellationException

sealed interface VideoResolveResult {
    data class Found(val song: Song) : VideoResolveResult

    /** A usable candidate from an incomplete lookup; never cache it as final. */
    data class PartialFound(val song: Song, val miss: VersionLookupMiss) : VideoResolveResult

    data object NotFound : VideoResolveResult
    data class Failed(val miss: VersionLookupMiss) : VideoResolveResult

    val songOrNull: Song?
        get() = when (this) {
            is Found -> song
            is PartialFound -> song
            NotFound, is Failed -> null
        }
}

/** Only views-backed evidence may cache or persist a video pick. */
internal fun isCacheableVideoEvidence(evidence: String): Boolean =
    evidence.substringAfterLast(':') in setOf("dominance", "views")

internal fun YtMusicRepository.rememberPair(
    original: Song,
    counterpartId: String,
    recordOriginalRow: Boolean = true,
) {
    if (original.videoId == counterpartId) return
    val pair = original to counterpartId
    versionPairs.put(positiveVideoKey(original.videoId), pair, VERSION_CACHE_TTL_MS)
    versionPairs.put(positiveVideoKey(counterpartId), pair, VERSION_CACHE_TTL_MS)
    if (original.isVideo && recordOriginalRow) {
        originalVideoRows.put(positiveVideoKey(counterpartId), original, VERSION_CACHE_TTL_MS)
    }
}

internal suspend fun YtMusicRepository.resolveAudioUncached(song: Song): Song {
    if (song.isOwnVideoItem()) return song.ownAudioVersion()
    cachedAudioVersion(song.videoId)?.let { return it }
    var miss = VersionLookupMiss.NOT_FOUND
    when (val official = officialVersion(song, wantAudio = true)) {
        is OfficialVersion.Found -> {
            rememberAudioVersion(song.videoId, official.song)
            rememberPair(song, official.song.videoId, recordOriginalRow = false)
            return official.song
        }
        is OfficialVersion.Unavailable -> miss = official.miss
        OfficialVersion.NotPaired -> Unit
    }
    val target = TrackMatcher.targetOf(song)
    for (query in TrackMatcher.queries(target)) {
        val result = search(query, SearchFilter.SONGS)
        result.exceptionOrNull()?.let { failure ->
            if (failure is CancellationException) throw failure
            miss = versionLookupMissFor(failure)
        }
        val candidates = result.getOrNull()
            ?.filterIsInstance<SearchResult.Track>()
            ?.map { it.song }
            .orEmpty()
        val match = TrackMatcher.best(candidates, target)
            ?: TrackMatcher.bestOfficialAudioForVideo(candidates, target)
        if (match != null) {
            Log.d(TAG, "audio switch: '${song.title}' -> '${match.title}' ($query)")
            rememberAudioVersion(song.videoId, match)
            rememberPair(song, match.videoId, recordOriginalRow = false)
            return match
        }
    }
    Log.w(TAG, "audio switch: no official song match for '${song.title}' by '${song.artist}'")
    if (song.durationText != null && song.artist.isNotBlank()) {
        missingAudioVersions.put(missKey(song.videoId), miss, miss.ttlMs)
    }
    return song
}

internal suspend fun YtMusicRepository.resolveVideoUncached(song: Song): VideoResolveResult {
    if (song.isOwnVideoItem()) return VideoResolveResult.Found(song.ownVideoVersion())
    originalVideoRow(song.videoId)?.let { return VideoResolveResult.Found(it) }
    cachedVideoVersion(song.videoId)?.let { return VideoResolveResult.Found(it) }
    return resolveVideoLookup(
        song = song,
        officialLookup = { officialVersion(song, wantAudio = false) },
        searchVideos = { query ->
            search(query, SearchFilter.VIDEOS).map { rows ->
                rows.filterIsInstance<SearchResult.Track>().map { it.song }
            }
        },
        rememberSelection = { selection ->
            rememberResolvedVideoVersion(song.videoId, selection.song, selection.evidence)
        },
        rememberNotFound = { miss ->
            if (song.durationText != null && song.artist.isNotBlank()) {
                missingVideoVersions.put(videoMissKey(song.videoId), miss, miss.ttlMs)
            }
        },
    )
}

internal suspend fun resolveVideoLookup(
    song: Song,
    officialLookup: suspend () -> OfficialVersion,
    searchVideos: suspend (String) -> Result<List<Song>>,
    rememberSelection: (VideoSelection) -> Unit,
    rememberNotFound: (VersionLookupMiss) -> Unit,
): VideoResolveResult {
    val target = videoTargetOf(song)
    var miss = VersionLookupMiss.NOT_FOUND
    var pairCandidate: Song? = null
    when (val official = officialLookup()) {
        is OfficialVersion.Found -> pairCandidate = official.song
        is OfficialVersion.Unavailable -> miss = official.miss
        OfficialVersion.NotPaired -> Unit
    }
    val queries = videoVersionQueries(target)
    var searchFailed = false
    val candidateGroups = mutableListOf<List<Song>>()
    for (query in queries) {
        val result = searchVideos(query)
        result.exceptionOrNull()?.let { failure ->
            if (failure is CancellationException) throw failure
            searchFailed = true
            miss = versionLookupMissFor(failure)
        }
        candidateGroups += result.getOrNull().orEmpty()
    }
    val incomplete = searchFailed || miss != VersionLookupMiss.NOT_FOUND
    val selection = selectVideoVersion(pairCandidate, candidateGroups.flatten(), target)
        ?.let { if (incomplete) it.copy(cacheable = false) else it }
    if (selection != null) {
        Log.d(YtMusicRepository.TAG, selection.logLine(song.videoId, queries.size))
        if (selection.cacheable && !incomplete) rememberSelection(selection)
        return if (incomplete) {
            VideoResolveResult.PartialFound(selection.song, miss)
        } else {
            VideoResolveResult.Found(selection.song)
        }
    }
    Log.w(
        YtMusicRepository.TAG,
        "video selection v=$VIDEO_MATCHER_VERSION source=none reason=no-match " +
            "target=${song.videoId} pair=${pairCandidate?.videoId ?: "none"} " +
            "candidates=${candidateGroups.sumOf { it.size }} queries=${queries.size}",
    )
    if (incomplete) return VideoResolveResult.Failed(miss)
    rememberNotFound(miss)
    return VideoResolveResult.NotFound
}

/** One ranked video pick with the evidence that chose it. */
internal data class VideoSelection(
    val song: Song,
    /** pair or search: which pool the pick came from. */
    val source: String,
    /** dominance, strict, official-channel, fallback or pair-fallback. */
    val reason: String,
    val driftSec: Int?,
    val competitorMaxViewCount: Long?,
    val candidateCount: Int,
    val pairCandidateId: String?,
    /** False only for a pair fallback search could not rank. */
    val cacheable: Boolean = true,
) {
    val evidence: String get() = "$source:$reason"

    /** One structured line: every field a wrong pick needs to explain itself. */
    fun logLine(targetId: String, queryCount: Int): String =
        "video selection v=$VIDEO_MATCHER_VERSION source=$source reason=$reason " +
            "target=$targetId chosen=${song.videoId} views=${song.viewCount ?: "unknown"} " +
            "competitorMaxViews=${competitorMaxViewCount ?: "unknown"} " +
            "driftSec=${driftSec ?: "unknown"} pair=${pairCandidateId ?: "none"} " +
            "candidates=$candidateCount queries=$queryCount cacheable=$cacheable"
}

/**
 * The video counterpart, with [pairCandidate] holding priority over
 * the [searchCandidates]: YouTube's own pairing is the strongest
 * evidence available, and a search row only replaces it by
 * dominating it on views. A closer runtime never demotes the pair,
 * because a plain-titled concert or art row sits closer to the
 * audio than the music video with its visual intro. When search
 * ranks nothing, the pair stands alone as an uncached fallback if
 * it is not packaged as a live, fan, lyric or official-source row.
 */
internal fun selectVideoVersion(
    pairCandidate: Song?,
    searchCandidates: List<Song>,
    target: TrackMatcher.Target,
): VideoSelection? {
    val pool = listOfNotNull(pairCandidate) + searchCandidates
    val wantedTitle = unwrapQuotedTitle(target.title) ?: target.title
    val wanted = TrackMatcher.parseTitle(wantedTitle, target.artist)
    val merged = mergeVideoCandidates(pool)
    val pair = pairCandidate?.let { candidate ->
        merged.firstOrNull { it.videoId == candidate.videoId } ?: candidate
    }
    val pairEligible = pair != null && pair.isVideo && pair.isOfficialMusicVideo &&
        pairMatchesTarget(pair, target, wanted) &&
        !pair.isOfficialSource &&
        (!hasLivePerformancePackaging(pair, target) || isPairedLiveAsideOmv(pair, target, wanted)) &&
        !hasNonMvPackaging(pair, wanted) &&
        NON_MV_MARKERS.none { marker -> pair.title.contains(marker, ignoreCase = true) }
    bestOfficialVideoSelection(pool, target)?.let { selection ->
        if (pairEligible && selection.song.videoId != pair!!.videoId &&
            !dominatesPair(selection, pair)
        ) {
            return VideoSelection(
                song = pair,
                source = "pair",
                reason = "pair-priority",
                driftSec = driftSecOf(pair, target),
                competitorMaxViewCount = competitorMaxViewCount(merged, pair, target, wanted),
                candidateCount = pool.size,
                pairCandidateId = pair.videoId,
                cacheable = false,
            )
        }
        return selection.copy(
            source = if (selection.song.videoId == pairCandidate?.videoId) "pair" else "search",
            pairCandidateId = pairCandidate?.videoId,
            cacheable = selection.reason in setOf("dominance", "views"),
        )
    }
    val fallbackPair = pair ?: return null
    if (!fallbackPair.isVideo || !pair.isOfficialMusicVideo || pair.isOfficialSource ||
        !pairMatchesTarget(fallbackPair, target, wanted) ||
        (hasLivePerformancePackaging(fallbackPair, target) &&
            !isPairedLiveAsideOmv(fallbackPair, target, wanted)) ||
        hasNonMvPackaging(fallbackPair, wanted)
    ) {
        return null
    }
    return VideoSelection(
        song = fallbackPair,
        source = "pair",
        reason = "pair-fallback",
        driftSec = driftSecOf(fallbackPair, target),
        competitorMaxViewCount = competitorMaxViewCount(
            mergeVideoCandidates(pool), fallbackPair, target, wanted,
        ),
        candidateCount = pool.size,
        pairCandidateId = fallbackPair.videoId,
        cacheable = false,
    )
}

/**
 * Whether a search [selection] earns the pair's place: dominance
 * evidence with at least twice the pair's known views. Unknown
 * pair views cannot be dominated, and a strict pick chosen on
 * runtime alone never qualifies.
 */
private fun dominatesPair(selection: VideoSelection, pair: Song): Boolean {
    // Views evidence, not the stage name: a strict or views winner
    // with twice the pair's known tally earns the pair's place too.
    if (selection.reason !in setOf("dominance", "strict", "views")) return false
    val views = selection.song.viewCount ?: return false
    val pairViews = pair.viewCount
    if (pairViews != null) return views >= pairViews * 2
    // Pair tally unknown and the pair absent from search (else the
    // merge would have filled it): unknown is not unbeatable. The
    // selection must dominate every known exact rival, or be a
    // tight-drift strict pick with no known exact rival at all.
    val competitorMax = selection.competitorMaxViewCount
    return if (competitorMax != null) {
        views >= competitorMax * 2
    } else {
        (selection.reason in setOf("dominance", "views") && views >= 1_000_000L) ||
            (selection.reason == "strict" && (selection.driftSec ?: Int.MAX_VALUE) <= 3)
    }
}

private fun driftSecOf(candidate: Song, target: TrackMatcher.Target): Int? {
    val wantedSec = target.durationSec ?: return null
    val gotSec = TrackMatcher.secondsOf(candidate.durationText) ?: return null
    return kotlin.math.abs(wantedSec - gotSec)
}

/**
 * Search phrasings for the video counterpart, video intent first.
 *
 * Plain audio-style queries can bury the official music video under
 * uploads, official-source rows, or a retitled live performance that
 * still passes the matcher. Asking for the official music video first
 * puts the intended row at the top of the first Videos page; plain
 * phrasings remain as fallbacks for catalogues that do not answer the
 * video-intent wording.
 */
internal fun videoVersionQueries(target: TrackMatcher.Target): List<String> {
    val plain = TrackMatcher.queries(target.copy(artist = videoSearchArtist(target.artist)))
    val core = TrackMatcher.parseTitle(target.title, target.artist).core
    val artist = videoSearchArtist(target.artist)
    val mv = listOf(
        listOf(core, artist, "MV").filter { it.isNotBlank() }.joinToString(" "),
        listOf(core, artist, "公式", "MV").filter { it.isNotBlank() }.joinToString(" "),
    )
    val official = plain.map { "$it official music video" }
    // A label credit cannot be matched as the artist, but naming the
    // label still steers search to its roster's official channel.
    val byLabel = if (isGeneratedCredit(target.artist) && videoSearchArtist(target.artist).isEmpty()) {
        plain.map { "$it ${TrackMatcher.normalize(target.artist).trim()} official music video" }
    } else {
        emptyList()
    }
    return (mv + official + byLabel + plain).distinct()
}

/**
 * The recording to pair, with a credited artist preferred over a
 * generated Topic or label credit on the audio row. A quoted title
 * proper (the Japanese MV convention, YOASOBI「アイドル」) is unwrapped
 * so the title, not its packaging, is what gets searched and matched.
 */
internal fun videoTargetOf(song: Song): TrackMatcher.Target {
    val target = TrackMatcher.targetOf(song)
        .let { it.copy(title = unwrapQuotedTitle(it.title) ?: it.title) }
    if (!isGeneratedCredit(target.artist)) return target
    val credited = song.artists
        .map { videoSearchArtist(it.name) }
        .firstOrNull { it.isNotBlank() }
    return if (credited == null) target else target.copy(artist = credited)
}

/** Words that mark a credit as a label or distributor, not the artist. */
private val LABEL_WORDS = setOf(
    "entertainment", "records", "recordings", "labels", "label", "smtown", "smej",
)

/** Label names whose shape alone does not say so ("Pony Canyon"). */
private val LABEL_PHRASES = listOf(
    "pony canyon", "nippon columbia", "avex trax", "the orchard",
)

/** The same, in a Japanese company credit (ソニー・ミュージックレーベルズ). */
private val LABEL_MARKERS_JA = listOf(
    "レーベル", "エンタテインメント", "エンターテインメント", "レコード",
    "株式会社", "(株)", "有限会社",
)

/**
 * Whether [artist] is a YouTube-generated credit: an "Artist - Topic"
 * audio channel, or a label-wording channel. The music video then lives
 * on the official artist or label channel under a different credit, so
 * the credit cannot be searched or matched as the artist.
 */
internal fun isGeneratedCredit(artist: String): Boolean {
    val normalized = TrackMatcher.normalize(artist)
    if (LABEL_MARKERS_JA.any { it in normalized }) return true
    if (LABEL_PHRASES.any { it in normalized }) return true
    val words = normalized
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
    if (words.lastOrNull() == "topic") return true
    if (words.any { it in LABEL_WORDS }) return true
    // "Warner Music Korea", "Virgin Music", "Universal Music Group":
    // a company shape, where a leading "Music" would be a band name.
    return words.size >= 2 && words.drop(1).any { it == "music" }
}

/** The artist worth searching for: Topic suffix off, label credits dropped. */
internal fun videoSearchArtist(artist: String): String {
    val withoutTopic = artist.replace(Regex("""\s*[-–—]\s*Topic\s*$""", RegexOption.IGNORE_CASE), "")
    return if (isGeneratedCredit(withoutTopic)) "" else withoutTopic.trim()
}

/** Upload shapes that are official videos but not the music video itself. */
private val NON_MV_MARKERS = listOf(
    "choreography", "dance practice", "performance video", "teaser", "trailer",
    "ティーザー", "トレーラー", "ダンス練習", "練習動画",
)

/** A title proper quoted the Japanese way: YOASOBI「アイドル」Official Music Video. */
private val QUOTED_TITLE = Regex("""[「『]([^「」『』]+)[」』]""")

/** Packaging words around a quoted title that say nothing about the take. */
private val QUOTED_TITLE_PACKAGING = setOf(
    "official", "music", "video", "mv", "m", "v", "full", "hd", "hq", "4k",
)

/**
 * The title proper inside 「…」/『…』, or null when the title quotes
 * nothing. Japanese MV titles quote the song and hang the artist and
 * "Official Music Video" outside the brackets; read as ordinary
 * brackets, the song itself is discarded as an aside and every MV by
 * the artist collapses to the same packaging. Words outside the quote
 * that are not that packaging (a take marker, the artist on a label
 * channel) are kept as an aside, so versions still tell takes apart.
 */
internal fun unwrapQuotedTitle(title: String): String? {
    val match = QUOTED_TITLE.find(title) ?: return null
    val inner = match.groupValues[1].trim()
    if (inner.isEmpty()) return null
    val outside = title.removeRange(match.range)
    val aside = TrackMatcher.normalize(outside)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() && it !in QUOTED_TITLE_PACKAGING }
    return if (aside.isEmpty()) inner else "$inner (${aside.joinToString(" ")})"
}

/** [candidate] with its quoted title proper unwrapped, for matching only. */
private fun matchable(candidate: Song): Song =
    unwrapQuotedTitle(candidate.title)?.let { candidate.copy(title = it) } ?: candidate

/**
 * The eligible video counterpart among search [candidates], or null.
 *
 * A verified official music video is the primary evidence. Sharing
 * the audio row's artist channel is not enough on its own: the same
 * channel also uploads live stages, teasers and official-source
 * rows. A non-OMV row only stands in when it is on that same channel
 * AND its title explicitly packages it as the music video, and it
 * still ranks below every verified plain OMV, and an official-source
 * row is ineligible outright. A dominant plain OMV (exact title and
 * artist, twice every known competitor's views) outranks a
 * closer-runtime plain row and may drift up to 180 seconds. Live, concert, tour,
 * festival and stage packaging is rejected outright, however
 * official the row claims to be, unless the audio target itself is
 * that live take. Choreography and similar official uploads rank
 * below the music video itself, and only stand in when no plain
 * music video matches. The row returned is the candidate as listed,
 * artwork and all; unwrapping a quoted title only steers the match.
 */
internal fun bestOfficialVideo(candidates: List<Song>, target: TrackMatcher.Target): Song? =
    bestOfficialVideoSelection(candidates, target)?.song

/** [bestOfficialVideo] with the evidence that chose it. */
internal fun bestOfficialVideoSelection(
    candidates: List<Song>,
    target: TrackMatcher.Target,
): VideoSelection? {
    val wantedTitle = unwrapQuotedTitle(target.title) ?: target.title
    val wanted = TrackMatcher.parseTitle(wantedTitle, target.artist)
    // One upload listed by several queries is one candidate: merge
    // its rows, and let a live listing taint the id so a duplicate
    // row that omits the live packaging cannot launder it back in.
    val merged = mergeVideoCandidates(candidates)
    val liveIds = candidates
        .filter { hasLivePerformancePackaging(it, target) }
        .filterNot { isDominantLivePackagedOmv(it, merged, target, wanted) }
        .mapTo(HashSet()) { it.videoId }
    val eligible = mergeVideoCandidates(candidates.filterNot { it.videoId in liveIds })
        .filter { candidate ->
            candidate.isVideo &&
                // Official-source rows are label audio with static
                // art: ineligible however plain or exact they read.
                !candidate.isOfficialSource &&
                !hasNonMvPackaging(candidate, wanted) &&
                (candidate.isOfficialMusicVideo ||
                    isSameChannelMusicVideo(candidate, target, wanted) ||
                    titleNamesArtist(candidate, target.artist))
        }
    val (verified, unverified) = eligible.partition { it.isOfficialMusicVideo }
    fun isPlain(candidate: Song): Boolean =
        NON_MV_MARKERS.none { marker -> candidate.title.contains(marker, ignoreCase = true) }
    val (verifiedPlain, verifiedMarked) = verified.partition(::isPlain)
    val unverifiedPlain = unverified.filter(::isPlain)
    fun selection(song: Song, reason: String, competitorMax: Long? = null) = VideoSelection(
        song = song,
        source = "search",
        reason = reason,
        driftSec = driftSecOf(song, target),
        competitorMaxViewCount = competitorMax
            ?: competitorMaxViewCount(merged, song, target, wanted),
        candidateCount = candidates.size,
        pairCandidateId = null,
    )
    // Dominance first: a plain verified OMV the whole catalogue
    // watches, exact in title and artist, is the music video even
    // when a plain-titled concert or art row sits closer to the
    // audio runtime, and even when its visual intro drifts far
    // past the usual window. Duration alone chooses wrong there.
    dominantOfficialVideo(verifiedPlain, merged, target, wanted)?.let { (song, competitorMax) ->
        return selection(song, "dominance", competitorMax)
    }
    // Plain OMV rows on one channel with one exact title differ
    // only in role, and runtime cannot tell the roles apart: the
    // concert or art row sits closer to the audio. Views decide
    // between them, never duration.
    plainSameChannelViewsWinner(verifiedPlain, target, wanted)?.let {
        return selection(it, "views")
    }
    fun strict(pool: List<Song>): Song? {
        // The unwrapped title first, the listed title as a fallback
        // for the rare quote that is not the song proper.
        val forms = pool.flatMap { listOf(matchable(it), it) }
        val match = TrackMatcher.best(forms, target.copy(title = wantedTitle))
            ?: return null
        return pool.firstOrNull { it.videoId == match.videoId }
    }
    strict(verifiedPlain)?.let { return selection(it, "strict") }
    officialChannelMatch(verifiedPlain, target, wanted)?.let {
        return selection(it, "official-channel")
    }
    strict(unverifiedPlain)?.let { return selection(it, "fallback") }
    officialChannelMatch(unverifiedPlain, target, wanted)?.let {
        return selection(it, "fallback")
    }
    franchiseVideoMatch(merged.filterNot { it.videoId in liveIds }, target, wanted)?.let {
        return selection(it, "franchise")
    }
    strict(verifiedMarked)?.let { return selection(it, "marked") }
    officialChannelMatch(verifiedMarked, target, wanted)?.let {
        return selection(it, "marked")
    }
    return null
}


/**
 * Franchise MVs live on the franchise channel, while the audio is
 * credited to its unit. The title carries both identities:
 * "アンチユー / MORE MORE JUMP！ × 巡音ルカ". Exact core before the
 * slash, the credited unit named in the title, and a close runtime
 * are enough; live, lyric, cover and teaser packaging stay out.
 */
private fun franchiseVideoMatch(
    candidates: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Song? {
    fun compact(text: String): String =
        TrackMatcher.normalize(text).filter { it.isLetterOrDigit() }
    val wantedCore = compact(wanted.core)
    val wantedArtist = compact(target.artist)
    if (wantedCore.isBlank() || wantedArtist.length < 3) return null
    return candidates
        .filter { candidate ->
            val title = TrackMatcher.normalize(candidate.title)
            val head = compact(candidate.title.substringBefore('/').substringBefore('／'))
            head == wantedCore &&
                wantedArtist in compact(candidate.title) &&
                !hasNonMvPackaging(candidate, wanted) &&
                NON_MV_MARKERS.none { marker -> title.contains(marker) } &&
                (driftSecOf(candidate, target) ?: Int.MAX_VALUE) <= VIDEO_DRIFT_LIMIT_SEC
        }
        .minWithOrNull(
            compareBy<Song> { driftSecOf(it, target) ?: Int.MAX_VALUE }
                .thenByDescending { it.viewCount ?: 0L },
        )
}

/**
 * Whether YouTube's paired row actually names this recording. Pair
 * priority is evidence, not a bypass: a cover or guitar showcase
 * paired by mistake must not outrank the official MV, so title
 * identity (spaces and punctuation ignored) and artist agreement
 * are both required. A generated credit or the title naming the
 * artist explains a channel disagreement, as in [officialChannelMatch].
 */
private fun pairMatchesTarget(
    candidate: Song,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Boolean {
    val artistAgrees = TrackMatcher.sharesArtist(target.artist, candidate.artist) ||
        titleNamesArtist(candidate, target.artist) ||
        isGeneratedCredit(target.artist) ||
        isGeneratedCredit(candidate.artist)
    if (!artistAgrees) return false
    return listOf(matchable(candidate).title, candidate.title).any { title ->
        val got = TrackMatcher.parseTitle(title, candidate.artist)
        val versionsMatch = wanted.versions.all { it in got.versions } &&
            (got.versions - wanted.versions).all { it == "live" }
        versionsMatch && titleIdentityMatches(wanted, got)
    }
}

/**
 * YouTube's own pair can carry a live-event album aside in its
 * localized title. The pairing itself is the evidence; search rows
 * still need the dominant-views rescue above.
 */
private fun isPairedLiveAsideOmv(
    candidate: Song,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Boolean {
    if (!candidate.isOfficialMusicVideo || candidate.isOfficialSource) return false
    if (!TrackMatcher.sharesArtist(target.artist, candidate.artist)) return false
    val drift = driftSecOf(candidate, target) ?: return false
    if (drift > DOMINANT_VIDEO_DRIFT_LIMIT_SEC) return false
    return listOf(matchable(candidate).title, candidate.title).any { title ->
        val got = TrackMatcher.parseTitle(title, candidate.artist)
        val versionsMatch = wanted.versions.all { it in got.versions } &&
            (got.versions - wanted.versions).all { it == "live" }
        versionsMatch && titleIdentityMatches(wanted, got)
    }
}

/**
 * Exact title identity, including a localized long title whose
 * original title was filed as context beside a translated suffix.
 * Context only counts as the whole wanted core, never a substring.
 */
private fun titleIdentityMatches(
    wanted: TrackMatcher.TitleParts,
    got: TrackMatcher.TitleParts,
): Boolean {
    fun compact(text: String): String =
        TrackMatcher.normalize(text).filter { it.isLetterOrDigit() }
    if (compact(got.core) == compact(wanted.core) ||
        TrackMatcher.romajiOf(got.core) == TrackMatcher.romajiOf(wanted.core) ||
        TrackMatcher.isTranslationMatch(wanted, got)
    ) return true
    fun contextMatches(core: String, context: Set<String>): Boolean {
        if (core.isBlank() || context.isEmpty()) return false
        val forms = context + context.joinToString("")
        return forms.any { form ->
            compact(form) == compact(core) ||
                TrackMatcher.romajiOf(form) == TrackMatcher.romajiOf(core)
        }
    }
    return contextMatches(wanted.core, got.context) ||
        contextMatches(got.core, wanted.context)
}

/** Drift a dominant MV may carry: visual intros and credits, video only. */
private const val DOMINANT_VIDEO_DRIFT_LIMIT_SEC = 180

/** Views multiple that makes one exact OMV the catalogue's music video. */
private const val DOMINANCE_VIEW_MULTIPLE = 2L

/**
 * The dominant plain verified OMV among [verifiedPlain], with the
 * largest known competitor tally it dominates, or null.
 *
 * Exact title core and take markers, a shared artist credit, a
 * known tally at least twice every known competitor's, and a
 * runtime within [DOMINANT_VIDEO_DRIFT_LIMIT_SEC] of the audio.
 * Competitors are every other merged row exact in title and artist
 * with a known tally, eligible or not: a live official-source or
 * concert row is exactly what the tally must beat. No known
 * competitor, no dominance: an unopposed row earns no drift.
 * This widening is video-only; audio matching keeps its limits.
 */
private fun dominantOfficialVideo(
    verifiedPlain: List<Song>,
    merged: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Pair<Song, Long>? {
    if (wanted.core.isBlank()) return null
    return verifiedPlain
        .mapNotNull { candidate ->
            val views = candidate.viewCount ?: return@mapNotNull null
            if (!exactTitleAndArtist(candidate, target, wanted)) return@mapNotNull null
            val drift = driftSecOf(candidate, target) ?: return@mapNotNull null
            if (drift > DOMINANT_VIDEO_DRIFT_LIMIT_SEC) return@mapNotNull null
            val competitorMax = competitorMaxViewCount(merged, candidate, target, wanted)
                ?: return@mapNotNull null
            if (views / DOMINANCE_VIEW_MULTIPLE < competitorMax) return@mapNotNull null
            candidate to competitorMax
        }
        .maxByOrNull { it.first.viewCount ?: 0L }
}

/**
 * The most-watched exact plain OMV when every exact rival sits on
 * the same channel with a known tally, or null when views cannot
 * separate them and runtime ranking may proceed.
 */
private fun plainSameChannelViewsWinner(
    verifiedPlain: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Song? {
    val exact = verifiedPlain.filter { exactTitleAndArtist(it, target, wanted) }
        .filter { (driftSecOf(it, target) ?: Int.MAX_VALUE) <= DOMINANT_VIDEO_DRIFT_LIMIT_SEC }
    if (exact.size < 2) return null
    val channel = exact.first().artistId ?: return null
    if (exact.any { it.artistId != channel }) return null
    val winner = exact.maxByOrNull { it.viewCount ?: 0L } ?: return null
    val winnerViews = winner.viewCount ?: return null
    // Every stated rival tally must be at most half the winner's.
    // An unstated rival does not veto: unknown is not unbeatable.
    val rivals = exact.filter { it.videoId != winner.videoId }
    val knownRivals = rivals.mapNotNull { it.viewCount }
    if (knownRivals.any { winnerViews < it * 2 }) return null
    return winner
}

/**
 * A dominant OMV whose localized title carries a live-event album
 * aside is still the studio MV, not a concert upload. Views and an
 * exact core separate it from a genuine live row.
 */
private fun isDominantLivePackagedOmv(
    candidate: Song,
    merged: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Boolean {
    if (!candidate.isOfficialMusicVideo || candidate.isOfficialSource) return false
    val views = candidate.viewCount ?: return false
    if (views < 1_000_000L) return false
    if (!TrackMatcher.sharesArtist(target.artist, candidate.artist)) return false
    val coreMatches = listOf(matchable(candidate).title, candidate.title).any { title ->
        titleIdentityMatches(wanted, TrackMatcher.parseTitle(title, candidate.artist))
    }
    if (!coreMatches) return false
    val drift = driftSecOf(candidate, target) ?: return false
    if (drift > DOMINANT_VIDEO_DRIFT_LIMIT_SEC) return false
    val competitorMax = competitorMaxViewCount(merged, candidate, target, wanted)
    return competitorMax == null || views >= competitorMax * DOMINANCE_VIEW_MULTIPLE
}

/**
 * Exact title core and take markers, and a shared artist credit.
 * A romanised suffix after the title proper ("フィナーレ。 -
 * Finale.") files the candidate under the suffix and keeps the
 * title proper as context; that translation shape is the same
 * title, so the MV stays eligible beside an exact-titled session
 * row. Eligibility is all it earns: live and cover packaging is
 * still rejected, and views still separate plain rivals.
 */
private fun exactTitleAndArtist(
    candidate: Song,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Boolean {
    if (!TrackMatcher.sharesArtist(target.artist, candidate.artist)) return false
    return listOf(matchable(candidate).title, candidate.title).any { title ->
        val got = TrackMatcher.parseTitle(title, candidate.artist)
        val versionsMatch = got.versions == wanted.versions ||
            (candidate.isOfficialMusicVideo &&
                (candidate.viewCount ?: 0L) >= 1_000_000L &&
                wanted.versions.all { it in got.versions } &&
                (got.versions - wanted.versions).all { it == "live" })
        versionsMatch && titleIdentityMatches(wanted, got)
    }
}

/** Largest known tally among exact-title, shared-artist rows other than [song]. */
internal fun competitorMaxViewCount(
    merged: List<Song>,
    song: Song,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Long? = merged
    .filter { it.videoId != song.videoId && it.viewCount != null }
    .filter { exactTitleAndArtist(it, target, wanted) }
    .mapNotNull { it.viewCount }
    .maxOrNull()

/**
 * The best counterpart across every query's candidates, ranked
 * globally: a weaker eligible row from an early query never beats
 * the studio music video a later query surfaces.
 */
internal fun bestOfficialVideoAcrossQueries(
    candidateGroups: List<List<Song>>,
    target: TrackMatcher.Target,
): Song? = bestOfficialVideo(candidateGroups.flatten(), target)

/**
 * One row per video id across queries. The same upload can be listed
 * with thinner metadata by one phrasing than another, so the row
 * carrying the strongest evidence wins and missing fields are filled
 * from its duplicates.
 */
internal fun mergeVideoCandidates(candidates: List<Song>): List<Song> {
    val byId = LinkedHashMap<String, Song>()
    for (candidate in candidates) {
        val existing = byId[candidate.videoId]
        byId[candidate.videoId] =
            if (existing == null) candidate else mergeVideoCandidate(existing, candidate)
    }
    return byId.values.toList()
}

private fun mergeVideoCandidate(first: Song, second: Song): Song {
    val preferred =
        if (videoCandidateEvidence(second) > videoCandidateEvidence(first)) second else first
    val other = if (preferred === first) second else first
    return preferred.copy(
        artistId = preferred.artistId ?: other.artistId,
        artists = preferred.artists.ifEmpty { other.artists },
        albumId = preferred.albumId ?: other.albumId,
        albumName = preferred.albumName ?: other.albumName,
        durationText = preferred.durationText ?: other.durationText,
        thumbnailUrl = preferred.thumbnailUrl ?: other.thumbnailUrl,
        isVideo = first.isVideo || second.isVideo,
        isOfficialMusicVideo = first.isOfficialMusicVideo || second.isOfficialMusicVideo,
        // Tallies only grow; the largest stated count is the
        // freshest evidence, and an official-source listing taints
        // the id like a live listing does.
        viewCount = listOfNotNull(first.viewCount, second.viewCount).maxOrNull(),
        isOfficialSource = first.isOfficialSource || second.isOfficialSource,
    )
}

private fun videoCandidateEvidence(candidate: Song): Int =
    (if (candidate.isOfficialMusicVideo) 4 else 0) +
        (if (candidate.artistId != null) 2 else 0) +
        (if (candidate.durationText != null) 1 else 0) +
        (if (candidate.albumName != null) 1 else 0) +
        (if (candidate.viewCount != null) 1 else 0)

/**
 * The non-OMV fallback: same artist channel as the audio row, plus a
 * title that explicitly calls itself the music video. Channel
 * equality alone never qualifies a row.
 */
private fun isSameChannelMusicVideo(
    candidate: Song,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Boolean =
    target.artistId != null &&
        candidate.artistId == target.artistId &&
        hasExplicitMusicVideoPackaging(candidate, wanted)

/** Title packaging that explicitly claims the music video itself. */
private val EXPLICIT_MV_SEQUENCES = listOf(
    listOf("official", "music", "video"),
    listOf("music", "video"),
    listOf("official", "video"),
    listOf("official", "mv"),
    listOf("mv"),
    listOf("m", "v"),
)

/** The same claim in Japanese, Korean and Chinese packaging. */
private val EXPLICIT_MV_SUBSTRINGS = listOf(
    "ミュージックビデオ", "公式mv", "뮤직비디오", "音乐视频", "官方mv",
)

private fun hasExplicitMusicVideoPackaging(
    candidate: Song,
    wanted: TrackMatcher.TitleParts,
): Boolean {
    val packaging = packagingWords(candidate, wanted)
    if (EXPLICIT_MV_SEQUENCES.any { countOccurrences(packaging, it) > 0 }) return true
    val title = TrackMatcher.normalize(candidate.title)
    return EXPLICIT_MV_SUBSTRINGS.any { marker ->
        marker in title && marker !in wanted.core
    }
}

/** Words that package an upload as a live performance, not the studio MV. */
private val LIVE_PERFORMANCE_TOKENS = setOf(
    "live", "livestream", "concert", "concerts", "tour", "touring",
    "festival", "festivals", "stage", "stages", "showcase", "showcases",
    "fancam", "fancams", "rehearsal", "rehearsals", "soundcheck",
    "backstage", "encore", "unplugged",
    "fanmeeting", "fanmeet", "roadshow", "gig", "gigs",
    "arena", "stadium", "dome", "inkigayo",
    // The same packaging in the catalogue's other common languages.
    "konser", "concierto", "conciertos", "concerto", "concerti",
    "konzert", "konzerte", "tournee", "tournée", "gira", "vivo",
    "palco", "escenario", "scène", "bühne",
    "라이브", "콘서트", "공연", "무대", "투어", "페스티벌", "쇼케이스",
    "팬미팅", "직캠", "리허설", "사운드체크", "앙코르", "스테이지",
)

/** Live-performance and broadcast-stage phrases, as token runs. */
private val LIVE_PERFORMANCE_PHRASES = listOf(
    // "session" alone is a song title as often as packaging; only
    // performance-shaped session phrases count.
    listOf("live", "session"),
    listOf("live", "sessions"),
    listOf("session", "live"),
    listOf("acoustic", "session"),
    listOf("acoustic", "sessions"),
    listOf("fan", "meeting"),
    listOf("fan", "cam"),
    listOf("music", "bank"),
    listOf("m", "countdown"),
    listOf("music", "core"),
    listOf("show", "champion"),
    listOf("simply", "k", "pop"),
    listOf("en", "vivo"),
    listOf("ao", "vivo"),
    listOf("en", "directo"),
    listOf("em", "direto"),
)

/** The same packaging where it runs into the title with no spaces. */
private val LIVE_PERFORMANCE_SUBSTRINGS = listOf(
    "ライブ", "コンサート", "公演", "ステージ", "ツアー",
    "フェスティバル", "フェス", "ショーケース", "ファンミーティング",
    "ファンミ", "リハーサル", "サウンドチェック", "アンコール",
    "라이브", "콘서트", "공연", "무대", "투어", "페스티벌", "쇼케이스",
    "팬미팅", "직캠", "리허설", "사운드체크", "앙코르", "스테이지",
    "现场", "演唱会", "音乐会", "音乐节", "舞台", "巡演", "巡回",
    "粉丝见面会", "直拍", "彩排", "安可", "演出",
)

private fun titleTokens(text: String): List<String> =
    TrackMatcher.normalize(text)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }

/** How many times [phrase] occurs in [tokens] as a run of whole words. */
private fun countOccurrences(tokens: List<String>, phrase: List<String>): Int {
    if (phrase.isEmpty() || phrase.size > tokens.size) return 0
    return (0..tokens.size - phrase.size).count { at ->
        tokens.subList(at, at + phrase.size) == phrase
    }
}

private fun countSubstringOccurrences(text: String, marker: String): Int {
    var count = 0
    var from = 0
    while (true) {
        val at = text.indexOf(marker, from)
        if (at < 0) return count
        count++
        from = at + marker.length
    }
}

/**
 * Whether [candidate]'s title packages it as a live performance the
 * audio [target] is not. Markers that are part of the song's own
 * title ("Live Forever") or of the credited artist's name printed in
 * the title are accounted for first; any marker beyond those is
 * packaging. A live audio target therefore still pairs with its live
 * video, while a studio target never pairs with a concert upload.
 */
internal fun hasLivePerformancePackaging(
    candidate: Song,
    target: TrackMatcher.Target,
): Boolean {
    val wantedTitle = unwrapQuotedTitle(target.title) ?: target.title
    val candidateTokens = titleTokens(candidate.title)
    val wantedTokens = titleTokens(wantedTitle)
    val artistTokens = titleTokens(candidate.artist)
    val artistInTitle = artistTokens.isNotEmpty() &&
        countOccurrences(candidateTokens, artistTokens) > 0
    val accountedTokens =
        if (artistInTitle) wantedTokens + artistTokens else wantedTokens

    val candidateMarkers = candidateTokens.count { it in LIVE_PERFORMANCE_TOKENS }
    val accountedMarkers = accountedTokens.count { it in LIVE_PERFORMANCE_TOKENS }
    if (candidateMarkers > accountedMarkers) return true

    for (phrase in LIVE_PERFORMANCE_PHRASES) {
        val accounted = countOccurrences(wantedTokens, phrase) +
            if (artistInTitle) countOccurrences(artistTokens, phrase) else 0
        if (countOccurrences(candidateTokens, phrase) > accounted) return true
    }

    val candidateTitle = TrackMatcher.normalize(candidate.title)
    val wantedNormalized = TrackMatcher.normalize(wantedTitle)
    val artistNormalized = TrackMatcher.normalize(candidate.artist)
    val artistInTitleText = artistNormalized.isNotBlank() && artistNormalized in candidateTitle
    return LIVE_PERFORMANCE_SUBSTRINGS.any { marker ->
        val accounted = countSubstringOccurrences(wantedNormalized, marker) +
            if (artistInTitleText) countSubstringOccurrences(artistNormalized, marker) else 0
        countSubstringOccurrences(candidateTitle, marker) > accounted
    }
}

/** Packaging that makes an upload a fan, lyric or cover video, not the MV. */
private val NON_MV_PACKAGING = setOf(
    "lyric", "lyrics", "cover", "karaoke", "fanmade", "fan", "color", "coded",
    "unofficial", "tribute", "parody", "guitar", "instrumental", "showcase",
)

/** The same packaging in Japanese, where it runs into the title with no spaces. */
private val NON_MV_PACKAGING_JA = listOf(
    "歌詞", "歌ってみた", "カバー", "カラオケ", "踊ってみた", "弾いてみた",
    "ファンメイド", "非公式",
)

/** Whether [candidate]'s title packaging marks it fan, lyric or cover. */
private fun hasNonMvPackaging(candidate: Song, wanted: TrackMatcher.TitleParts): Boolean {
    if (packagingWords(candidate, wanted).any { it in NON_MV_PACKAGING }) return true
    val title = TrackMatcher.normalize(candidate.title)
    return NON_MV_PACKAGING_JA.any { marker ->
        marker in title && marker !in wanted.core
    }
}

/** Title words beyond the song's own and the channel's: the packaging. */
private fun packagingWords(candidate: Song, wanted: TrackMatcher.TitleParts): List<String> {
    val own = wanted.words.toSet() + TrackMatcher.normalize(candidate.artist)
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
    return TrackMatcher.normalize(candidate.title)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() && it !in own }
}

/** Whether the MV title itself names the credited artist (YOASOBI「…」). */
private fun titleNamesArtist(candidate: Song, artist: String): Boolean {
    if (artist.isBlank() || isGeneratedCredit(artist)) return false
    val wanted = TrackMatcher.normalize(artist)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }
    if (wanted.isEmpty() || wanted.joinToString("").length < 3) return false
    val words = TrackMatcher.normalize(candidate.title)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }
    return (0..words.size - wanted.size).any { at ->
        words.subList(at, at + wanted.size) == wanted
    }
}

/** A release name with its edition packaging off, for agreement only. */
private fun releaseKey(album: String?): String? {
    val words = TrackMatcher.normalize(album.orEmpty())
        .replace(Regex("""[(\[].*?[)\]]"""), " ")
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter {
            it.isNotEmpty() && it !in setOf(
                "album", "single", "deluxe", "edition", "version", "explicit", "clean",
            )
        }
    return words.joinToString("").takeIf { it.isNotEmpty() }
}

/** Visual intros/outros can make the MV far longer than its audio master. */
private const val VIDEO_DRIFT_LIMIT_SEC = 90

/**
 * The official artist/label MV when the two rows share no channel.
 *
 * Catalogue audio is credited to a generated Topic or label channel,
 * while the MV lives on the official artist channel, or the other way
 * round; neither side's credit can be required to name the other.
 * Artist agreement is therefore waived only where a generated credit
 * or the MV title naming the artist explains the disagreement, and
 * only for a candidate already proven an official music video, or a
 * same-channel row explicitly packaged as one, whose title, take
 * markers and runtime line up. A title naming the artist is
 * agreement enough to allow visual-intro drift; without it the
 * runtime must stay tight, so another artist's same-titled MV is
 * not substituted. Fan, lyric
 * and cover packaging stays out however official the row claims to be.
 * Among eligible rows, one naming the artist wins, then an exact
 * title, then a matching release, then the closest runtime.
 */
private fun officialChannelMatch(
    candidates: List<Song>,
    target: TrackMatcher.Target,
    wanted: TrackMatcher.TitleParts,
): Song? {
    val wantedSec = target.durationSec ?: return null
    if (wanted.core.isBlank()) return null
    val wantedRelease = releaseKey(target.album)
    data class Ranked(
        val song: Song,
        val namesArtist: Boolean,
        val exactTitle: Boolean,
        val sameRelease: Boolean,
        val drift: Int,
    )
    return candidates
        .mapNotNull { candidate ->
            val namesArtist = titleNamesArtist(candidate, target.artist) ||
                TrackMatcher.sharesArtist(target.artist, candidate.artist)
            val generatedSide = isGeneratedCredit(target.artist) ||
                isGeneratedCredit(candidate.artist)
            if (!namesArtist && !generatedSide) return@mapNotNull null
            val got = listOf(matchable(candidate).title, candidate.title)
                .map { TrackMatcher.parseTitle(it, candidate.artist) }
                .firstOrNull {
                    (it.core.contains(wanted.core) ||
                        titleIdentityMatches(wanted, it)) &&
                        (it.versions == wanted.versions ||
                            (candidate.isOfficialMusicVideo &&
                                (candidate.viewCount ?: 0L) >= 1_000_000L &&
                                wanted.versions.all { version -> version in it.versions } &&
                                (it.versions - wanted.versions).all { version -> version == "live" }))
                } ?: return@mapNotNull null
            if (hasNonMvPackaging(candidate, wanted)) return@mapNotNull null
            val gotSec = TrackMatcher.secondsOf(candidate.durationText)
                ?: return@mapNotNull null
            val drift = kotlin.math.abs(wantedSec - gotSec)
            val limit = if (namesArtist) VIDEO_DRIFT_LIMIT_SEC else TrackMatcher.DURATION_LIMIT_SEC
            if (drift > limit) return@mapNotNull null
            Ranked(
                song = candidate,
                namesArtist = namesArtist,
                exactTitle = got.core == wanted.core,
                sameRelease = wantedRelease != null &&
                    wantedRelease == releaseKey(candidate.albumName),
                drift = drift,
            )
        }
        .minWithOrNull(
            compareBy<Ranked> { !it.namesArtist }
                .thenBy { !it.exactTitle }
                .thenBy { !it.sameRelease }
                .thenBy { it.drift },
        )
        ?.song
}

/** The other version of [song] as YouTube Music pairs it. */
internal suspend fun YtMusicRepository.officialVersion(song: Song, wantAudio: Boolean): OfficialVersion {
    val pair = try {
        InnertubeParser.parseVersionPair(Innertube.next(song.videoId), song.videoId, wantAudio)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "version pair lookup failed for '${song.title}': ${e.message}")
        return OfficialVersion.Unavailable(versionLookupMissFor(e))
    } ?: run {
        Log.d(TAG, "version pair: YouTube pairs nothing with '${song.title}'")
        return OfficialVersion.NotPaired
    }
    pair.timeMap?.let { map ->
        versionTimeMaps.put(song.videoId to pair.song.videoId, map, VERSION_CACHE_TTL_MS)
        versionTimeMaps.put(
            pair.song.videoId to song.videoId, map.inverted(), VERSION_CACHE_TTL_MS,
        )
    }
    Log.d(
        TAG,
        "version pair: '${song.title}' -> '${pair.song.title}' (${pair.song.videoId}), " +
            "segments=${pair.timeMap?.segments?.size ?: 0}",
    )
    return OfficialVersion.Found(pair.song)
}
