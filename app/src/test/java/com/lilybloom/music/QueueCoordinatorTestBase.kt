package com.lilybloom.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.QueueShuffle
import com.lilybloom.music.playback.queueEntryId
import com.lilybloom.music.playback.queueTier
import org.junit.Before
import java.lang.reflect.Proxy

/** Shared fake-player fixture for the queue-coordinator tests split out of QueueCoordinatorTest. */
abstract class QueueCoordinatorTestBase {

    internal fun testSong(
        id: String,
        tier: QueueTier = QueueTier.CONTEXT,
        entryId: String? = null,
        source: String? = null,
    ) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist $id",
        thumbnailUrl = null,
        queueTier = tier,
        queueEntryId = entryId,
        playbackSource = source,
    )

    internal fun createFakePlayer(
        items: MutableList<MediaItem>,
        currentIndex: () -> Int = { 0 },
        onRemoval: () -> Unit = {},
    ): Player {
        return Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItemIndex" -> currentIndex()
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItem" -> items.getOrNull(currentIndex())
                "removeMediaItem" -> {
                    onRemoval()
                    val index = args[0] as Int
                    items.removeAt(index)
                    null
                }
                "removeMediaItems" -> {
                    onRemoval()
                    val from = args[0] as Int
                    val to = args[1] as Int
                    for (i in (to - 1) downTo from) {
                        items.removeAt(i)
                    }
                    null
                }
                else -> null
            }
        } as Player
    }

    @Before
    fun setUp() {
        val editor = Proxy.newProxyInstance(
            android.content.SharedPreferences.Editor::class.java.classLoader,
            arrayOf(android.content.SharedPreferences.Editor::class.java),
        ) { proxy, method, _ ->
            if (method.returnType == android.content.SharedPreferences.Editor::class.java) proxy else null
        }
        val prefs = Proxy.newProxyInstance(
            android.content.SharedPreferences::class.java.classLoader,
            arrayOf(android.content.SharedPreferences::class.java),
        ) { _, method, _ ->
            if (method.name == "edit") editor else null
        } as android.content.SharedPreferences
        val field = com.lilybloom.music.data.settings.AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(com.lilybloom.music.data.settings.AppSettings, prefs)

        QueueShuffle.setEnabled(false)
        QueueShuffle.canonicalContext = emptyList()
    }

    internal class TestPlayer(
        val items: MutableList<MediaItem>,
        var activeIndex: Int = 0,
        var repeatMode: Int = Player.REPEAT_MODE_OFF,
    ) {
        var seekCallCount = 0
        /** setMediaItems or replaceMediaItems: any edit to the queue's contents. */
        var queueEditCallCount = 0

        val player: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getCurrentMediaItemIndex" -> activeIndex
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args[0] as Int]
                "getCurrentMediaItem" -> items.getOrNull(activeIndex)
                "getCurrentPosition" -> 0L
                "getDuration" -> 180000L
                "isPlaying" -> false
                "getPlaybackState" -> Player.STATE_READY
                "hasPreviousMediaItem" -> activeIndex > 0
                "hasNextMediaItem" -> activeIndex < items.size - 1 || repeatMode == Player.REPEAT_MODE_ALL
                "seekToPreviousMediaItem" -> {
                    if (activeIndex > 0) activeIndex--
                    null
                }
                "seekToNextMediaItem" -> {
                    if (activeIndex < items.size - 1) {
                        activeIndex++
                    } else if (repeatMode == Player.REPEAT_MODE_ALL && items.isNotEmpty()) {
                        activeIndex = 0
                    }
                    null
                }
                "getRepeatMode" -> repeatMode
                "setRepeatMode" -> {
                    repeatMode = args[0] as Int
                    null
                }
                "replaceMediaItems" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    @Suppress("UNCHECKED_CAST")
                    val newItems = args[2] as List<MediaItem>
                    queueEditCallCount++
                    for (i in (to - 1) downTo from) {
                        items.removeAt(i)
                    }
                    items.addAll(from, newItems)
                    if (to <= activeIndex) {
                        activeIndex += newItems.size - (to - from)
                    }
                    null
                }
                "setMediaItems" -> {
                    @Suppress("UNCHECKED_CAST")
                    val newItems = args[0] as List<MediaItem>
                    val startIndex = args[1] as Int
                    queueEditCallCount++
                    items.clear()
                    items.addAll(newItems)
                    activeIndex = startIndex
                    null
                }
                "seekTo" -> {
                    seekCallCount++
                    activeIndex = args[0] as Int
                    null
                }
                "removeMediaItem" -> {
                    val index = args[0] as Int
                    items.removeAt(index)
                    if (activeIndex > index) activeIndex--
                    null
                }
                "moveMediaItem" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    queueEditCallCount++
                    items.add(to, items.removeAt(from))
                    activeIndex = when {
                        activeIndex == from -> to
                        from < activeIndex && to >= activeIndex -> activeIndex - 1
                        from > activeIndex && to <= activeIndex -> activeIndex + 1
                        else -> activeIndex
                    }
                    null
                }
                "prepare" -> null
                "play" -> null
                else -> null
            }
        } as Player
    }

    /** Tiers looked up by song, since MediaItem metadata extras don't survive on the JVM. */
    internal fun tierAt(songs: List<Song>, items: List<MediaItem>): (Int) -> QueueTier {
        val byId = songs.associate { it.videoId to it.queueTier }
        return { index -> byId.getValue(items[index].mediaId) }
    }
}
