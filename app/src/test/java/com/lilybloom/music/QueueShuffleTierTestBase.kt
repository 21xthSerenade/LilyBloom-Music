package com.lilybloom.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import org.junit.Before

/** Shared mock-player fixture for the shuffle-tier tests split out of QueueShuffleTierTest. */
abstract class QueueShuffleTierTestBase {

    internal fun testSong(
        id: String,
        tier: QueueTier = QueueTier.CONTEXT,
        entryId: String = "entry-$id",
    ) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist $id",
        thumbnailUrl = null,
        queueTier = tier,
        queueEntryId = entryId,
    )

    internal class MockPlayerState(
        val items: MutableList<MediaItem>,
        var currentIndex: Int = 0,
        var isPlaying: Boolean = false,
        var playWhenReady: Boolean = false,
        var currentPosition: Long = 0L,
        var duration: Long = 180000L,
    ) {
        var setMediaItemsCalled: Boolean = false
        val replaceCalls = mutableListOf<Triple<Int, Int, List<MediaItem>>>()

        val player: Player = java.lang.reflect.Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItemIndex" -> currentIndex
                "getCurrentMediaItem" -> items.getOrNull(currentIndex)
                "getCurrentPosition" -> currentPosition
                "getDuration" -> duration
                "isPlaying" -> isPlaying
                "getPlayWhenReady" -> playWhenReady
                "getPlaybackState" -> Player.STATE_READY
                "replaceMediaItems" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    @Suppress("UNCHECKED_CAST")
                    val newItems = args[2] as List<MediaItem>
                    replaceCalls.add(Triple(from, to, newItems))
                    for (i in (to - 1) downTo from) {
                        items.removeAt(i)
                    }
                    items.addAll(from, newItems)
                    if (to <= currentIndex) {
                        currentIndex += newItems.size - (to - from)
                    }
                    null
                }
                "setMediaItems" -> {
                    setMediaItemsCalled = true
                    @Suppress("UNCHECKED_CAST")
                    val newItems = args[0] as List<MediaItem>
                    val startIndex = args[1] as Int
                    items.clear()
                    items.addAll(newItems)
                    currentIndex = startIndex
                    null
                }
                "seekToNextMediaItem" -> {
                    if (currentIndex < items.size - 1) currentIndex++
                    null
                }
                "seekToPreviousMediaItem" -> {
                    if (currentIndex > 0) currentIndex--
                    null
                }
                "prepare" -> null
                "play" -> {
                    isPlaying = true
                    playWhenReady = true
                    null
                }
                "pause" -> {
                    isPlaying = false
                    playWhenReady = false
                    null
                }
                else -> null
            }
        } as Player
    }

    @Before
    fun setUp() {
        val editor = java.lang.reflect.Proxy.newProxyInstance(
            android.content.SharedPreferences.Editor::class.java.classLoader,
            arrayOf(android.content.SharedPreferences.Editor::class.java),
        ) { proxy, method, _ ->
            if (method.returnType == android.content.SharedPreferences.Editor::class.java) proxy else null
        }
        val prefs = java.lang.reflect.Proxy.newProxyInstance(
            android.content.SharedPreferences::class.java.classLoader,
            arrayOf(android.content.SharedPreferences::class.java),
        ) { _, method, _ ->
            if (method.name == "edit") editor else null
        } as android.content.SharedPreferences
        val field = com.lilybloom.music.data.settings.AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(com.lilybloom.music.data.settings.AppSettings, prefs)

        QueueShuffle.setEnabled(false)
        QueueShuffle.clearCanonicalContext()
        QueueShuffle.isCrossfadeTransitioning = null
    }
}
