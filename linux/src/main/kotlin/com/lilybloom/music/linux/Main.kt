package com.lilybloom.music.linux

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

private val Bg = Color(0xFF0B0B0D)
private val Surface = Color(0xFF17171B)
private val Glass = Color(0x14FFFFFF)
private val Line = Color(0x22FFFFFF)
private val Ink = Color(0xFFF5F5F7)
private val Muted = Color(0xFF9A9AA3)
private val Accent = Color(0xFFE5484D)

private data class Track(val title: String, val artist: String, val colors: List<Color>, val seconds: Int) {
    val time: String get() = "%d:%02d".format(seconds / 60, seconds % 60)
}

private val tracks = listOf(
    Track("アイデンティティ - Identity", "Yoisaki Kanade, Hatsune Miku", listOf(Color(0xFFE5484D), Color(0xFF2B2D42)), 210),
    Track("ベノム - Venom", "Nightcord at 25:00", listOf(Color(0xFF8E9AAF), Color(0xFF1B263B)), 196),
    Track("サラマンダー - Salamander", "DECO*27, Hatsune Miku", listOf(Color(0xFFF4D35E), Color(0xFFEE964B)), 184),
    Track("少女レイ - Shoujo Rei", "MORE MORE JUMP!", listOf(Color(0xFF7BD88F), Color(0xFF2EC4B6)), 169),
    Track("ゴーストルール - Ghost Rule", "DECO*27", listOf(Color(0xFF6C757D), Color(0xFF212529)), 210),
    Track("劣等上等 - Rettou Joutou", "Giga", listOf(Color(0xFFB388FF), Color(0xFF5E35B1)), 222),
)

private data class LyricLine(val text: String, val roman: String, val translated: String, val start: Int)

private val lyricLines = listOf(
    LyricLine("それは希望のアイデンティティ", "Sore wa kibou no identity", "That is the identity of hope", 38),
    LyricLine("アイデンティティ", "Identity", "Identity", 46),
    LyricLine("唸れ君一人のせい", "Unare kimi hitori no sei", "Roar, it is all your fault alone", 50),
    LyricLine("まだ捨てないで待って", "Mada sutenaide matte", "Do not throw it away yet, wait", 54),
    LyricLine("それは一つ二つのデスティニー", "Sore wa hitotsu futatsu no destiny", "That is one or two destinies", 58),
    LyricLine("すぐさまハッピー落ちる", "Sugusama happy ochiru", "Happiness falls right away", 62),
    LyricLine("流れ星と歪なあの星", "Nagareboshi to ibitsu na ano hoshi", "A shooting star and that warped star", 66),
)

private enum class LyricMotion(val label: String) {
    KaraokeSweep("Karaoke sweep"), WordRise("Word rise"), Wave("Wave"),
    Typewriter("Typewriter"), Underline("Underline"),
}

fun main(args: Array<String>) {
    val shot = args.indexOf("--screenshot")
    if (shot >= 0) {
        val out = File(args.getOrNull(shot + 1) ?: "/tmp/lilybloom-linux.png")
        val scene = ImageComposeScene(1440, 900) { LilyLinuxApp() }
        val img = scene.render()
        val data = img.encodeToData(EncodedImageFormat.PNG)
        out.parentFile?.mkdirs()
        out.writeBytes(data!!.bytes)
        println("screenshot: ${out.absolutePath} ${out.length()} bytes")
        return
    }
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "LilyBloom Music",
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
        ) { LilyLinuxApp() }
    }
}

@Composable
private fun LilyLinuxApp() {
    var page by remember { mutableStateOf("Home") }
    var playing by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf(tracks[0]) }
    var position by remember { mutableFloatStateOf(46f) }
    var volume by remember { mutableFloatStateOf(0.7f) }
    LaunchedEffect(playing, current) {
        while (playing) {
            delay(200)
            position = (position + 0.2f).let { if (it >= current.seconds) 0f else it }
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Surface, onBackground = Ink, onSurface = Ink, primary = Ink)) {
        Box(Modifier.fillMaxSize().background(Bg)) {
            AuroraBackdrop(current)
            Row(Modifier.fillMaxSize()) {
                Sidebar(page) { page = it }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TopBar(page)
                    Row(Modifier.weight(1f)) {
                        HomeContent(Modifier.weight(1f), current) { current = it; position = 0f; playing = true }
                        LyricsPanel(current, position, playing)
                    }
                    PlayerBar(
                        track = current, playing = playing, position = position, volume = volume,
                        onToggle = { playing = !playing },
                        onSeek = { position = it * current.seconds },
                        onVolume = { volume = it },
                        onNext = { current = tracks[(tracks.indexOf(current) + 1) % tracks.size]; position = 0f },
                        onPrev = { current = tracks[(tracks.indexOf(current) - 1 + tracks.size) % tracks.size]; position = 0f },
                    )
                }
            }
        }
    }
}

/**
 * Android aurora, adapted: a full-bleed diagonal wash of the artwork colours
 * under a dark veil, drifting very slowly. No blobs, no cut-out shapes, the
 * colour only ever arrives as a soft gradient across the whole window.
 */
@Composable
private fun AuroraBackdrop(track: Track) {
    val drift by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Reverse),
        label = "auroraDrift",
    )
    val c0 = track.colors[0]
    val c1 = track.colors.getOrElse(1) { Color(0xFF2B2D42) }
    Canvas(Modifier.fillMaxSize()) {
        // Base wash: artwork red-black-blue-grey-beige, corner to corner.
        drawRect(
            Brush.linearGradient(
                colors = listOf(
                    c0.copy(alpha = 0.34f),
                    Color(0xFF141318),
                    c1.copy(alpha = 0.42f),
                    Color(0xFF0B0B0D),
                ),
                start = Offset(size.width * (0.15f * drift), 0f),
                end = Offset(size.width, size.height),
            ),
        )
        // Aurora band: one wide, feathered ribbon across the upper third.
        val band = Path().apply {
            moveTo(-size.width * 0.1f, size.height * (0.30f + 0.04f * drift))
            cubicTo(
                size.width * 0.3f, size.height * 0.02f,
                size.width * 0.65f, size.height * 0.52f,
                size.width * 1.1f, size.height * (0.16f + 0.05f * drift),
            )
            lineTo(size.width * 1.1f, -size.height * 0.2f)
            lineTo(-size.width * 0.1f, -size.height * 0.2f)
            close()
        }
        drawPath(
            band,
            Brush.verticalGradient(
                colors = listOf(c0.copy(alpha = 0.20f), Color.Transparent),
                startY = 0f, endY = size.height * 0.55f,
            ),
        )
        // Lower counter-wash so the player bar sits in colour, not flat black.
        drawRect(
            Brush.verticalGradient(
                colors = listOf(Color.Transparent, c1.copy(alpha = 0.26f), Color(0xFF0B0B0D).copy(alpha = 0.55f)),
                startY = size.height * 0.45f, endY = size.height,
            ),
        )
        // Dark veil keeps text readable, as on Android.
        drawRect(Color(0xFF0B0B0D).copy(alpha = 0.38f))
    }
}

@Composable
private fun LilyMark(size: Int = 34) {
    val bmp: ImageBitmap? = remember {
        runCatching {
            object {}.javaClass.getResourceAsStream("/ic_lily_white.png")?.use { loadImageBitmap(it) }
        }.getOrNull()
    }
    if (bmp != null) Image(bmp, "LilyBloom", Modifier.size(size.dp))
    else Icon(Icons.Default.MusicNote, null, tint = Ink, modifier = Modifier.size(size.dp))
}

@Composable
private fun Sidebar(page: String, onPage: (String) -> Unit) {
    val items = listOf(
        "Home" to Icons.Default.Home, "Explore" to Icons.Default.Explore,
        "Search" to Icons.Default.Search, "Library" to Icons.Default.LibraryMusic,
        "Listen Together" to Icons.Default.Groups, "Guess the Song" to Icons.Default.Quiz,
        "Poster Studio" to Icons.Default.Image, "Lyric Video" to Icons.Default.Movie,
        "Replay" to Icons.Default.BarChart, "Equalizer" to Icons.Default.GraphicEq,
        "Settings" to Icons.Default.Settings,
    )
    Column(
        Modifier.width(232.dp).fillMaxHeight().background(Color(0x4D000000)).border(1.dp, Line).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LilyMark()
            Spacer(Modifier.width(10.dp))
            Column {
                Text("LilyBloom", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text("Your sound in bloom", fontSize = 11.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(18.dp))
        items.forEach { (label, icon) ->
            val selected = page == label
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(
                        if (selected) Brush.horizontalGradient(listOf(Color(0x2EFFFFFF), Color(0x14FFFFFF)))
                        else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)),
                    )
                    .border(1.dp, if (selected) Color(0x33FFFFFF) else Color.Transparent, RoundedCornerShape(50))
                    .clickable { onPage(label) }.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (selected) Ink else Muted, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(12.dp))
                Text(label, color = if (selected) Ink else Muted, fontSize = 13.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Glass).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.LocalFireDepartment, null, tint = Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("5 days in a row", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("Listening streak", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun TopBar(page: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(page, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Good evening, Takayuki", color = Muted, fontSize = 13.sp)
        }
        Row(
            Modifier.width(320.dp).clip(RoundedCornerShape(50)).background(Glass).border(1.dp, Line, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, tint = Muted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text("Search songs, artists, albums", color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Accent, Color(0xFF3A506B)))), contentAlignment = Alignment.Center) {
            Text("T", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Artwork(track: Track, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(track.colors)), contentAlignment = Alignment.Center) {
        LilyMark(44)
    }
}

@Composable
private fun HomeContent(modifier: Modifier, current: Track, onPlay: (Track) -> Unit) {
    LazyColumn(modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        item {
            // Android Home mood chips.
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("Relax", "Commute", "Sad", "Energize", "Feel good")) { mood ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(Glass)
                            .border(1.dp, Line, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
                    ) { Text(mood, color = Ink, fontSize = 12.sp) }
                }
            }
        }
        item {
            Text("Continue Listening", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(tracks) { track ->
                    Column(Modifier.width(168.dp).clickable { onPlay(track) }) {
                        Artwork(track, Modifier.size(168.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(track.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Text("Top Picks for You", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            tracks.forEachIndexed { i, track ->
                val active = track == current
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (active) Glass else Color.Transparent)
                        .clickable { onPlay(track) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", color = Muted, modifier = Modifier.width(28.dp))
                    Artwork(track, Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, color = Ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (active) Icon(Icons.Default.GraphicEq, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(track.time, color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.MoreVert, null, tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
    }
}

/** Android lyric disc: 34dp glass circle, lit 0.34 when active, 0.18 idle. */
@Composable
private fun LyricDisc(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val discAlpha by animateFloatAsState(if (active) 0.34f else 0.18f, label = "lyricDisc")
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = discAlpha))
            .border(1.dp, Color(0x26FFFFFF), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Color.White.copy(alpha = if (active) 1f else 0.78f), modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun LyricsPanel(track: Track, position: Float, playing: Boolean) {
    var romanized by remember { mutableStateOf(false) }
    var translated by remember { mutableStateOf(false) }
    var motion by remember { mutableStateOf(LyricMotion.KaraokeSweep) }
    val activeIndex = lyricLines.indexOfLast { position >= it.start }.coerceAtLeast(0)
    val activeLine = lyricLines[activeIndex]
    val nextStart = lyricLines.getOrNull(activeIndex + 1)?.start ?: (activeLine.start + 6)
    val lineProgress = ((position - activeLine.start) / (nextStart - activeLine.start).coerceAtLeast(1))
        .coerceIn(0f, 1f)
    Column(
        Modifier.width(308.dp).fillMaxHeight().padding(end = 24.dp, bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0x1AFFFFFF))
            .border(1.dp, Line, RoundedCornerShape(24.dp)).padding(22.dp),
    ) {
        Artwork(track, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.Star, null, tint = Ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Default.MoreVert, null, tint = Muted, modifier = Modifier.size(18.dp))
        }
        Text("Playing from Continue Listening", color = Muted.copy(alpha = 0.8f), fontSize = 10.5.sp)
        Spacer(Modifier.height(16.dp))
        lyricLines.forEachIndexed { i, line ->
            val shown = when {
                translated -> line.translated
                romanized -> line.roman
                else -> line.text
            }
            if (i == activeIndex) {
                ActiveLyricLine(shown, lineProgress, motion, playing)
            } else {
                Text(
                    shown,
                    color = Muted.copy(alpha = if (i < activeIndex) 0.38f else 0.55f),
                    fontSize = 14.5.sp,
                    modifier = Modifier.padding(vertical = 5.dp),
                )
            }
            // Romanization/translation stay glued to the original line, as on Android.
            if ((romanized || translated) && i == activeIndex) {
                Text(line.text, color = Muted.copy(alpha = 0.6f), fontSize = 11.5.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Android order: Romanization (Language) left, Translate right, motion disc beside.
            LyricDisc(Icons.Rounded.Language, "Romanize lyrics", romanized) {
                romanized = !romanized; if (romanized) translated = false
            }
            LyricDisc(Icons.Rounded.Translate, "Translate lyrics", translated) {
                translated = !translated; if (translated) romanized = false
            }
            LyricDisc(Icons.Rounded.Animation, "Lyric motion style", motion != LyricMotion.KaraokeSweep) {
                motion = LyricMotion.entries[(motion.ordinal + 1) % LyricMotion.entries.size]
            }
            Text(motion.label, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ActiveLyricLine(text: String, progress: Float, motion: LyricMotion, playing: Boolean) {
    when (motion) {
        LyricMotion.KaraokeSweep -> {
            // Word-by-word sweep, no lead: sung words full white, the rest dim,
            // the boundary word carries the gradient.
            val words = text.split(" ")
            Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                words.forEachIndexed { wi, word ->
                    val wordStart = wi.toFloat() / words.size
                    val wordEnd = (wi + 1).toFloat() / words.size
                    val local = ((progress - wordStart) / (wordEnd - wordStart)).coerceIn(0f, 1f)
                    Text(
                        word,
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                0f to Ink,
                                local.coerceIn(0.001f, 0.999f) to Ink,
                                local.coerceIn(0.001f, 0.999f) to Muted.copy(alpha = 0.45f),
                                1f to Muted.copy(alpha = 0.45f),
                            ),
                            fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
        }
        LyricMotion.WordRise, LyricMotion.Wave -> {
            val words = text.split(" ")
            Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                words.forEachIndexed { wi, word ->
                    val local = (progress * words.size - wi).coerceIn(0f, 1f)
                    val lift = if (motion == LyricMotion.Wave) {
                        sin((progress * 2f * PI.toFloat()) + wi * 0.7f) * 3f
                    } else -6f * local
                    Text(
                        word, color = Ink.copy(alpha = 0.45f + 0.55f * local),
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.graphicsLayer { translationY = lift },
                    )
                }
            }
        }
        LyricMotion.Typewriter -> {
            val shown = text.take((text.length * progress).toInt().coerceAtLeast(1))
            Text(shown, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 5.dp))
        }
        LyricMotion.Underline -> {
            Column(Modifier.padding(vertical = 5.dp)) {
                Text(text, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                Canvas(Modifier.fillMaxWidth().height(2.5.dp)) {
                    drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = size.height, cap = StrokeCap.Round)
                    drawLine(Ink, Offset(0f, 0f), Offset(size.width * progress, 0f), strokeWidth = size.height, cap = StrokeCap.Round)
                }
            }
        }
    }
}

/**
 * Android player seek (ThinSlider wavy): only the played stretch is a travelling
 * sine wave, the remainder is a straight line, there is no thumb at all, and a
 * 3.5dp divider pill separates wave from flat track. Click or drag to seek.
 */
@Composable
private fun WavySeek(fraction: Float, playing: Boolean, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var dragging by remember { mutableStateOf(false) }
    val phase by if (playing && !dragging) {
        rememberInfiniteTransition(label = "seekWave").animateFloat(
            initialValue = 0f, targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
            label = "seekWavePhase",
        )
    } else remember { mutableFloatStateOf(0f) }
    val amplitude by animateFloatAsState(if (playing && !dragging) 1f else 0.45f, tween(300), label = "seekWaveAmplitude")
    Canvas(
        modifier.height(20.dp).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                    dragging = true
                    onSeek((down.position.x / size.width).coerceIn(0f, 1f))
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change == null || !change.pressed) pressed = false
                        else onSeek((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                    dragging = false
                }
            }
        },
    ) {
        val track = 3.2.dp.toPx()
        val centreY = size.height / 2f
        val fillEnd = (size.width * fraction.coerceIn(0f, 1f))
            .coerceIn(track / 2f, (size.width - track / 2f).coerceAtLeast(track / 2f))
        // Flat remainder.
        if (fillEnd < size.width - track / 2f) {
            drawLine(
                Color.White.copy(alpha = 0.26f),
                Offset(fillEnd, centreY), Offset(size.width - track / 2f, centreY),
                strokeWidth = track, cap = StrokeCap.Round,
            )
        }
        // Played stretch as travelling sine, wavelength 34dp, amplitude 2.4dp.
        if (fraction > 0f) {
            val wavelength = 34.dp.toPx()
            val amp = 2.4.dp.toPx() * amplitude
            val path = Path()
            var x = track / 2f
            path.moveTo(x, centreY + amp * sin((x / wavelength) * 2f * PI.toFloat() - phase))
            while (x < fillEnd) {
                x = (x + 6f).coerceAtMost(fillEnd)
                path.lineTo(x, centreY + amp * sin((x / wavelength) * 2f * PI.toFloat() - phase))
            }
            drawPath(path, Color.White.copy(alpha = 0.92f), style = Stroke(width = track, cap = StrokeCap.Round))
        }
        // Divider pill, 3.5dp wide, up to 16dp tall. Not a round thumb.
        val dividerWidth = 3.5.dp.toPx()
        val dividerHeight = minOf(size.height, 16.dp.toPx())
        val centreX = fillEnd.coerceIn(dividerWidth / 2f, (size.width - dividerWidth / 2f).coerceAtLeast(dividerWidth / 2f))
        drawRoundRect(
            Color.White.copy(alpha = 0.92f),
            topLeft = Offset(centreX - dividerWidth / 2f, (size.height - dividerHeight) / 2f),
            size = Size(dividerWidth, dividerHeight),
            cornerRadius = CornerRadius(dividerWidth / 2f),
        )
    }
}

/**
 * Android volume: Prismal glass capsule thumb. Idle it rests as a plain bar
 * tinted by the artwork; on hover or drag the glass capsule appears.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun VolumeGlass(fraction: Float, tint: Color, onVolume: (Float) -> Unit) {
    var hovering by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    Canvas(
        Modifier.width(96.dp).height(20.dp)
            .onPointerEvent(PointerEventType.Enter) { hovering = true }
            .onPointerEvent(PointerEventType.Exit) { hovering = false }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                        dragging = true
                        onVolume((down.position.x / size.width).coerceIn(0f, 1f))
                        var pressed = true
                        while (pressed) {
                            val change = awaitPointerEvent().changes.firstOrNull()
                            if (change == null || !change.pressed) pressed = false
                            else onVolume((change.position.x / size.width).coerceIn(0f, 1f))
                        }
                        dragging = false
                    }
                }
            },
    ) {
        val centreY = size.height / 2f
        val trackH = 4.dp.toPx()
        drawRoundRect(
            tint.copy(alpha = 0.30f),
            topLeft = Offset(0f, centreY - trackH / 2f),
            size = Size(size.width, trackH),
            cornerRadius = CornerRadius(trackH / 2f),
        )
        drawRoundRect(
            Color.White.copy(alpha = 0.92f),
            topLeft = Offset(0f, centreY - trackH / 2f),
            size = Size(size.width * fraction.coerceIn(0f, 1f), trackH),
            cornerRadius = CornerRadius(trackH / 2f),
        )
        if (hovering || dragging) {
            // Glass capsule thumb: translucent body, bright rim, top highlight.
            val capW = 26.dp.toPx()
            val capH = 15.dp.toPx()
            val cx = (size.width * fraction.coerceIn(0f, 1f)).coerceIn(capW / 2f, size.width - capW / 2f)
            val topLeft = Offset(cx - capW / 2f, centreY - capH / 2f)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.14f))),
                topLeft = topLeft, size = Size(capW, capH), cornerRadius = CornerRadius(capH / 2f),
            )
            drawRoundRect(
                Color.White.copy(alpha = 0.65f),
                topLeft = topLeft, size = Size(capW, capH), cornerRadius = CornerRadius(capH / 2f),
                style = Stroke(width = 1.dp.toPx()),
            )
            drawLine(
                Color.White.copy(alpha = 0.85f),
                Offset(cx - capW * 0.28f, centreY - capH * 0.28f),
                Offset(cx + capW * 0.28f, centreY - capH * 0.28f),
                strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun PlayerBar(
    track: Track, playing: Boolean, position: Float, volume: Float,
    onToggle: () -> Unit, onSeek: (Float) -> Unit, onVolume: (Float) -> Unit,
    onNext: () -> Unit, onPrev: () -> Unit,
) {
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(false) }
    var liked by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xB317171B))
            .border(1.dp, Line, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(track, Modifier.size(52.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.width(230.dp)) {
                Text(track.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Opus 48.0 kHz 136 kbps Stereo", color = Muted.copy(alpha = 0.75f), fontSize = 10.sp, maxLines = 1)
            }
            Icon(
                if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Like",
                tint = if (liked) Accent else Muted,
                modifier = Modifier.size(20.dp).clickable { liked = !liked },
            )
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.Shuffle, "Shuffle", tint = if (shuffle) Ink else Muted,
                modifier = Modifier.size(20.dp).clickable { shuffle = !shuffle })
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Default.SkipPrevious, "Previous", tint = Ink,
                modifier = Modifier.size(28.dp).clickable { onPrev() })
            Spacer(Modifier.width(14.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Ink).clickable { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Bg, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Icon(Icons.Default.SkipNext, "Next", tint = Ink,
                modifier = Modifier.size(28.dp).clickable { onNext() })
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Default.Repeat, "Repeat", tint = if (repeat) Ink else Muted,
                modifier = Modifier.size(20.dp).clickable { repeat = !repeat })
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.Mic, "Karaoke", tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            Icon(Icons.Default.QueueMusic, "Queue", tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            Icon(Icons.Default.Speaker, "Audio output", tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            Icon(Icons.Default.VolumeUp, "Volume", tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            VolumeGlass(volume, track.colors[0], onVolume)
            Spacer(Modifier.width(14.dp))
            Icon(Icons.Default.MoreVert, "More", tint = Muted, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("%d:%02d".format(position.toInt() / 60, position.toInt() % 60), color = Muted, fontSize = 11.sp)
            Spacer(Modifier.width(12.dp))
            WavySeek(
                fraction = if (track.seconds > 0) position / track.seconds else 0f,
                playing = playing, onSeek = onSeek, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(track.time, color = Muted, fontSize = 11.sp)
        }
    }
}
