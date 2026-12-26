package com.lilybloom.music.download

import android.content.Context
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.playback.AudioCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

internal suspend fun Downloads.transfer(context: Context, song: Song, plan: Downloads.Prepared) {
    val id = song.videoId
    val track = plan.track

    plan.alreadyAt?.let { uri ->
        remember(song, track, uri)
        DownloadSession.done(id)
        clear(id)
        return
    }
    val route = plan.route ?: error("Nothing to download")

    var pending: DownloadStore.Pending? = null
    var lyrics: Deferred<LyricsTag.Embeddable?>? = null
    var artwork: Deferred<MediaTagger.Artwork?>? = null
    try {
        coroutineScope {
            if (route.taggable && (route.offlineHls != null || MediaTagger.carriesTags(route.extension))) {
                lyrics = async { LyricsTag.forTrack(track) }
                artwork = async { MediaTagger.artworkFor(context, track) }
            }

            val name = DownloadStore.fileNameFor(track, route.extension)
            val alreadyThere = DownloadStore.existing(context, name)
            if (alreadyThere != null && isOwnedDownload(id, alreadyThere.toString(), _saved.value)) {
                Log.d(TAG, "$name is already in Music; adopting it")
                remember(song, track, alreadyThere)
                DownloadSession.done(id)
                clear(id)
                return@coroutineScope
            }

            val manifest = route.offlineHls
            if (manifest != null) {
                val onSegment: (Long, Long) -> Unit = { written, total ->
                    val fraction = written.toFloat() / total
                    _active.update { it + (id to DownloadState.Running(fraction)) }
                    DownloadSession.running(id, fraction)
                }
                val savedUri = if (manifest.dash) {
                    OfflineDash.save(
                        context = context,
                        id = id,
                        url = manifest.url,
                        headers = manifest.headers,
                        onProgress = onSegment,
                        lyrics = lyrics?.await(),
                        artwork = artwork?.await(),
                    )
                } else {
                    OfflineHls.save(
                        context = context,
                        id = id,
                        url = manifest.url,
                        headers = manifest.headers,
                        onProgress = onSegment,
                        lyrics = lyrics?.await(),
                        artwork = artwork?.await(),
                    )
                }
                remember(song, track, savedUri, route.downloadFormat)
                DownloadSession.done(id)
                clear(id)
                Log.d(TAG, "saved offline ${if (manifest.dash) "DASH" else "HLS"} package for $name")
                return@coroutineScope
            }

            val destination = DownloadStore.reserveAndBegin(context, name, route.mimeType)
            pending = destination
            destination.openStream().use { sink ->
                var checkedAt = 0L
                route.write(sink) { written, total ->
                    val fraction = written.toFloat() / total
                    _active.update { it + (id to DownloadState.Running(fraction)) }
                    DownloadSession.running(id, fraction)
                    if (written - checkedAt >= SPACE_RECHECK_BYTES) {
                        checkedAt = written
                        DownloadStore.requireTransferSpace(
                            context,
                            (total - written).takeIf { it > 0 },
                        )
                    }
                }
            }
            val words = lyrics?.await()
            val cover = artwork?.await()
            MediaTagger.embed(context, destination.tagUri, track, route.extension, words, cover)
            val artworkUri = MediaTagger.persistArtwork(context, track.thumbnailUrl, cover)
            val savedUri = destination.commit()
            pending = null
            remember(song, track, savedUri, route.downloadFormat, artworkUri)
            DownloadSession.done(id)
            clear(id)
            Log.d(TAG, "saved $name")
        }
    } catch (e: Throwable) {
        pending?.abort()
        throw e
    } finally {
        lyrics?.cancel()
        artwork?.cancel()
    }
}

/** Where this download's bytes are coming from. */
internal suspend fun Downloads.routeFor(context: Context, track: Song, quality: DownloadQuality): Downloads.Route {
    val row = SourceRegistry.parseTrackKey(track.videoId)
    row?.let { (configId, trackId) ->
        fromRow(track, configId, trackId, quality)?.let { kept ->
            sourceRoute(context, track, kept)?.let { return it }
        }
    }
    fromSources(track, quality)?.let { kept ->
        sourceRoute(context, track, kept)?.let { return it }
    }
    if (row != null) {
        val name = SourceRegistry.config(row.first)?.displayName ?: "its source"
        error("Couldn't download this song from $name — check that it's still connected")
    }
    val requireM4a = AppSettings.exportDownloads.value
    val stream = StreamResolver.resolveForDownload(track.videoId, quality.maxKbps, requireM4a)
    return Downloads.Route(
        extension = stream.downloadExtension,
        mimeType = stream.downloadMimeType,
        describe = "${stream.kbps}kbps ${stream.mimeType}",
        downloadFormat = youtubeDownloadBadge(stream.downloadExtension, stream.kbps),
        write = { sink, onProgress ->
            Downloader.fetch(track.videoId, stream, quality.maxKbps, requireM4a, sink, onProgress)
        },
    )
}

/** How to write [kept], or null when it can't be filed where downloads go. */
internal fun Downloads.sourceRoute(context: Context, track: Song, kept: Downloads.Kept): Downloads.Route? {
    val stream = kept.stream
    return when (val probe = kept.probe) {
        is Downloader.Probe.File -> Downloads.Route(
            extension = probe.container.extension,
            mimeType = probe.container.mimeType,
            describe = stream.format.summary,
            downloadFormat = stream.format.downloadBadge(),
            write = { sink, onProgress ->
                Downloader.fetchDirect(stream.url, stream.headers, sink, onProgress)
            },
        )
        is Downloader.Probe.Manifest -> {
            val dash = probe.dash
            val assembled = DownloadStore.storable(stream.format.codec)
                ?.takeIf { it.extension in ManifestFile.EXTENSIONS }
            when {
                assembled != null -> Downloads.Route(
                    extension = assembled.extension,
                    mimeType = assembled.mimeType,
                    describe = "${stream.format.summary} (assembled from ${if (dash) "DASH" else "HLS"})",
                    downloadFormat = stream.format.downloadBadge(),
                    write = { sink, onProgress ->
                        ManifestFile.write(
                            context.cacheDir, stream.url, stream.headers, dash,
                            assembled.extension, sink, onProgress,
                        )
                    },
                )
                AppSettings.exportDownloads.value -> {
                    Log.d(TAG, "can't export a ${stream.format.summary} manifest for ${track.videoId}")
                    null
                }
                else -> Downloads.Route(
                    extension = "m3u8",
                    mimeType = "application/vnd.apple.mpegurl",
                    describe = stream.format.summary,
                    downloadFormat = offlinePackageBadge(dash),
                    offlineHls = Downloads.Manifest(stream.url, stream.headers, dash = dash),
                    write = { sink, onProgress ->
                        Downloader.fetchDirect(stream.url, stream.headers, sink, onProgress)
                    },
                )
            }
        }
    }
}

/** A route that copies [copy] out of the song cache instead of fetching anything. */
internal fun Downloads.cachedRoute(copy: AudioCache.CompleteCopy): Downloads.Route? {
    if (copy.extension == "webm" && AppSettings.exportDownloads.value) return null
    return Downloads.Route(
        extension = copy.extension,
        mimeType = copy.mimeType,
        describe = "song cache, ${copy.length} bytes",
        downloadFormat = if (copy.extension == "flac") "FLAC" else null,
        write = { sink, onProgress -> AudioCache.copyOut(copy, sink, onProgress) },
    )
}

/** The stream to keep for [track] from a configured source, with how to file it. */
internal suspend fun Downloads.fromSources(track: Song, quality: DownloadQuality): Downloads.Kept? {
    val target = TrackMatcher.targetOf(track)
    val probes = java.util.concurrent.ConcurrentHashMap<String, Downloader.Probe>()
    var timedOut = true
    val stream = withTimeoutOrNull(SOURCE_LOOKUP_MS + LOOKUP_BACKSTOP_MS) {
        try {
            SourceResolver.forDownload(
                target,
                SourceResolver.requestForDownload(quality),
                keep = { candidate ->
                    keepable(candidate, target.durationSec)
                        ?.also { probes[it.stream.url] = it.probe }
                        ?.stream
                },
                budgetMs = SOURCE_LOOKUP_MS,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "source lookup failed for ${track.videoId}: ${e.message}")
            null
        }.also { timedOut = false }
    }
    if (timedOut) {
        Log.w(TAG, "source lookup for ${track.videoId} overran its own budget; downloading it from YouTube")
    }
    stream ?: return null
    return probes[stream.url]?.let { Downloads.Kept(stream, it) }
}

/** [track] from the source it is a row of, as itself. */
internal suspend fun Downloads.fromRow(track: Song, configId: String, trackId: String, quality: DownloadQuality): Downloads.Kept? {
    val stream = try {
        SourceResolver.forDownloadOfRow(
            configId,
            trackId,
            track.sourceQuality,
            SourceResolver.requestForDownload(quality),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "row lookup failed for ${track.videoId}: ${e.message}")
        null
    }
    if (stream == null) {
        Log.d(TAG, "${track.videoId}: its own source has nothing to download; matching it elsewhere")
        return null
    }
    return keepable(stream, TrackMatcher.targetOf(track).durationSec)
}

/** [stream] as something a download can keep, described by its bytes. */
internal suspend fun Downloads.keepable(stream: SourceStream, durationSec: Int?): Downloads.Kept? {
    val probe = Downloader.probe(stream.url, stream.headers, stream.format.codec)
    if (probe == null) {
        Log.d(TAG, "${stream.format.summary}: not a file a download can keep; passing")
        return null
    }
    val export = AppSettings.exportDownloads.value
    return when (probe) {
        is Downloader.Probe.Manifest -> {
            val assembles = DownloadStore.storable(stream.format.codec)?.extension in ManifestFile.EXTENSIONS
            if (export && !assembles) {
                Log.d(TAG, "${stream.format.summary}: a manifest an export can't file; passing")
                return null
            }
            Downloads.Kept(stream, probe)
        }
        is Downloader.Probe.File -> {
            val container = probe.container
            if (export && container == Downloader.Container.WEBM) {
                Log.d(TAG, "${stream.format.summary}: WebM can't be exported; passing")
                return null
            }
            val described = stream.format.copy(
                codec = container.codec ?: stream.format.codec ?: container.extension,
            )
            val measured = estimatedKbps(probe.totalBytes, stream.durationSec ?: durationSec)
                ?.takeIf { described.kbps == null && described.isLossless != true }
            val format = if (measured != null) {
                described.copy(kbps = measured, kbpsInferred = true)
            } else {
                described
            }
            Downloads.Kept(stream.copy(format = format), probe)
        }
    }
}
