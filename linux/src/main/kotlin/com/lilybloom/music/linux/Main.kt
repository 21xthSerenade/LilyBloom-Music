package com.lilybloom.music.linux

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import java.io.File

private val Bg = Color(0xFF0B0B0D)
private val Surface = Color(0xFF17171B)
private val Glass = Color(0x14FFFFFF)
private val Line = Color(0x22FFFFFF)
private val Ink = Color(0xFFF5F5F7)
private val Muted = Color(0xFF9A9AA3)
private val Accent = Color(0xFFE5484D)

private data class Track(val title: String, val artist: String, val colors: List<Color>, val time: String)

private val tracks = listOf(
    Track("アイデンティティ - Identity", "Yoisaki Kanade, Hatsune Miku", listOf(Color(0xFFE5484D), Color(0xFF2B2D42)), "3:30"),
    Track("ベノム - Venom", "Nightcord at 25:00", listOf(Color(0xFF8E9AAF), Color(0xFF1B263B)), "3:16"),
    Track("サラマンダー - Salamander", "DECO*27, Hatsune Miku", listOf(Color(0xFFF4D35E), Color(0xFFEE964B)), "3:04"),
    Track("少女レイ - Shoujo Rei", "MORE MORE JUMP!", listOf(Color(0xFF7BD88F), Color(0xFF2EC4B6)), "2:49"),
    Track("ゴーストルール - Ghost Rule", "DECO*27", listOf(Color(0xFF6C757D), Color(0xFF212529)), "3:30"),
    Track("劣等上等 - Rettou Joutou", "Giga", listOf(Color(0xFFB388FF), Color(0xFF5E35B1)), "3:42"),
)

fun main(args: Array<String>) {
    val shot = args.indexOf("--screenshot")
    if (shot >= 0) {
        val out = File(args.getOrNull(shot + 1) ?: "/tmp/lilybloom-linux.png")
        val scene = ImageComposeScene(1440, 900) { LilyLinuxApp() }
        val img = scene.render()
        val data = SkiaImage.makeFromBitmap(img.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)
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
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Surface, onBackground = Ink, onSurface = Ink, primary = Ink)) {
        Box(Modifier.fillMaxSize().background(Bg)) {
            MeshBackdrop()
            Row(Modifier.fillMaxSize()) {
                Sidebar(page) { page = it }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    TopBar(page)
                    Row(Modifier.weight(1f)) {
                        HomeContent(Modifier.weight(1f)) { current = it; playing = true }
                        LyricsPanel(current)
                    }
                    PlayerBar(current, playing) { playing = !playing }
                }
            }
        }
    }
}

@Composable
private fun MeshBackdrop() {
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(Brush.radialGradient(listOf(Accent.copy(alpha = .28f), Color.Transparent)), radius = size.width * .55f, center = Offset(size.width * .85f, size.height * .1f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF3A506B).copy(alpha = .35f), Color.Transparent)), radius = size.width * .5f, center = Offset(size.width * .1f, size.height * .9f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFFD9C7B0).copy(alpha = .12f), Color.Transparent)), radius = size.width * .35f, center = Offset(size.width * .5f, size.height * .55f))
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
        "Replay" to Icons.Default.BarChart, "Settings" to Icons.Default.Settings,
    )
    Column(
        Modifier.width(232.dp).fillMaxHeight().background(Color(0x66000000)).border(1.dp, Line).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LilyMark()
            Spacer(Modifier.width(10.dp))
            Column {
                Text("LilyBloom", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text("Your sound in bloom", fontSize = 11.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(22.dp))
        items.forEach { (label, icon) ->
            val selected = page == label
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Glass else Color.Transparent)
                    .border(1.dp, if (selected) Line else Color.Transparent, RoundedCornerShape(14.dp))
                    .clickable { onPage(label) }.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (selected) Ink else Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(label, color = if (selected) Ink else Muted, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun HomeContent(modifier: Modifier, onPlay: (Track) -> Unit) {
    LazyColumn(modifier.padding(horizontal = 28.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        item {
            Text("Continue Listening", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(tracks) { track ->
                    Column(Modifier.width(168.dp).clickable { onPlay(track) }) {
                        Artwork(track, Modifier.size(168.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(track.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        item {
            Text("Top Picks for You", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            tracks.forEachIndexed { i, track ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPlay(track) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", color = Muted, modifier = Modifier.width(28.dp))
                    Artwork(track, Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, color = Ink, fontSize = 14.sp, maxLines = 1)
                        Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                    }
                    if (i == 0) Icon(Icons.Default.GraphicEq, null, tint = Accent, modifier = Modifier.size(18.dp))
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

@Composable
private fun LyricsPanel(track: Track) {
    val lines = listOf("それは希望のアイデンティティ", "アイデンティティ", "唸れ君一人のせい", "まだ捨てないで待って", "それは一つ二つのデスティニー", "すぐさまハッピー落ちる", "流れ星と歪なあの星")
    Column(
        Modifier.width(300.dp).fillMaxHeight().padding(end = 24.dp, bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp)).background(Glass).border(1.dp, Line, RoundedCornerShape(24.dp)).padding(22.dp),
    ) {
        Artwork(track, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(18.dp))
        Text(track.title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(track.artist, color = Muted, fontSize = 13.sp, maxLines = 1)
        Spacer(Modifier.height(20.dp))
        lines.forEachIndexed { i, line ->
            Text(
                line,
                color = if (i == 1) Ink else Muted.copy(alpha = .55f),
                fontSize = if (i == 1) 19.sp else 15.sp,
                fontWeight = if (i == 1) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(vertical = 5.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Romanization", "Translate").forEach {
                Box(Modifier.clip(RoundedCornerShape(50)).background(Glass).border(1.dp, Line, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Text(it, color = Ink, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun PlayerBar(track: Track, playing: Boolean, onToggle: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color(0xCC17171B)).border(1.dp, Line, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(track, Modifier.size(52.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.width(240.dp)) {
                Text(track.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(track.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.Shuffle, null, tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Default.SkipPrevious, null, tint = Ink, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Ink).clickable { onToggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Bg, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Icon(Icons.Default.SkipNext, null, tint = Ink, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(18.dp))
            Icon(Icons.Default.Repeat, null, tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.QueueMusic, null, tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            Icon(Icons.Default.VolumeUp, null, tint = Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.width(90.dp).height(4.dp).clip(RoundedCornerShape(50)).background(Line)) {
                Box(Modifier.fillMaxWidth(.7f).fillMaxHeight().background(Ink))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("0:46", color = Muted, fontSize = 11.sp)
            Spacer(Modifier.width(12.dp))
            Canvas(Modifier.weight(1f).height(14.dp)) {
                val mid = size.height / 2
                val path = androidx.compose.ui.graphics.Path()
                var x = 0f
                path.moveTo(0f, mid)
                while (x < size.width) {
                    path.quadraticTo(x + 8f, mid - 7f, x + 16f, mid)
                    path.quadraticTo(x + 24f, mid + 7f, x + 32f, mid)
                    x += 32f
                }
                drawPath(path, Line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
                drawCircle(Ink, radius = 5f, center = Offset(size.width * .22f, mid))
            }
            Spacer(Modifier.width(12.dp))
            Text(track.time, color = Muted, fontSize = 11.sp)
        }
    }
}
