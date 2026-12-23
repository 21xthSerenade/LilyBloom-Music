package com.lilybloom.music.windows

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Destination(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Search("Search", Icons.Filled.Search),
    Library("Library", Icons.Filled.LibraryMusic),
    Settings("Settings", Icons.Filled.Settings),
}

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "LilyBloom Music",
    ) {
        LilyBloomWindowsApp()
    }
}

@Composable
private fun LilyBloomWindowsApp() {
    val colors = darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        background = Color(0xFF090909),
        onBackground = Color.White,
        surface = Color(0xFF121212),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF1D1D1D),
        onSurfaceVariant = Color(0xFFB8B8B8),
        outline = Color(0xFF2A2A2A),
    )

    MaterialTheme(colorScheme = colors) {
        var destination by remember { mutableStateOf(Destination.Home) }
        var libraryRoot by remember { mutableStateOf<File?>(null) }
        var tracks by remember { mutableStateOf<List<LocalTrack>>(emptyList()) }
        var selectedTrack by remember { mutableStateOf<LocalTrack?>(null) }
        var playerState by remember { mutableStateOf(PlayerState()) }
        var volume by remember { mutableStateOf(0.85f) }
        var repeat by remember { mutableStateOf(false) }
        var shuffle by remember { mutableStateOf(false) }
        var isScanning by remember { mutableStateOf(false) }
        var youtubeSession by remember { mutableStateOf(YouTubeSessionStore.load()) }
        var loginStatus by remember {
            mutableStateOf(
                if (youtubeSession != null) "Signed in to YouTube Music"
                else "Not signed in",
            )
        }
        var isSigningIn by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun playTrack(track: LocalTrack) {
            selectedTrack = track
            scope.launch {
                val started = withContext(Dispatchers.IO) {
                    RustCore.setVolume(volume)
                    RustCore.play(track)
                }
                if (!started) loginStatus = "Could not play ${track.title}"
                playerState = RustCore.playerState()
            }
        }

        fun playRelative(offset: Int) {
            if (tracks.isEmpty()) return
            val currentIndex = tracks.indexOfFirst { it.path == selectedTrack?.path }
            val nextIndex = when {
                shuffle && tracks.size > 1 -> {
                    var candidate = tracks.indices.random()
                    while (candidate == currentIndex) candidate = tracks.indices.random()
                    candidate
                }
                currentIndex < 0 -> 0
                else -> (currentIndex + offset).mod(tracks.size)
            }
            playTrack(tracks[nextIndex])
        }

        LaunchedEffect(selectedTrack?.path, repeat, shuffle, tracks) {
            while (true) {
                delay(500)
                val state = withContext(Dispatchers.IO) { RustCore.playerState() }
                playerState = state
                val finished = state.durationMs > 0 &&
                    state.positionMs >= state.durationMs - 500 &&
                    !state.playing
                if (finished) {
                    if (repeat) selectedTrack?.let(::playTrack) else playRelative(1)
                }
            }
        }

        fun chooseLibrary() {
            val chooser = JFileChooser().apply {
                dialogTitle = "Choose your music folder"
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
            }
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return
            val root = chooser.selectedFile ?: return
            libraryRoot = root
            isScanning = true
            scope.launch {
                tracks = withContext(Dispatchers.IO) { RustCore.scanLibrary(root) }
                selectedTrack = tracks.firstOrNull()
                isScanning = false
                destination = Destination.Library
            }
        }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(modifier = Modifier.fillMaxSize()) {
                Sidebar(
                    destination = destination,
                    onDestination = { destination = it },
                )
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (destination) {
                            Destination.Home -> HomePage(
                                trackCount = tracks.size,
                                libraryRoot = libraryRoot,
                                isScanning = isScanning,
                                onChooseLibrary = ::chooseLibrary,
                            )
                            Destination.Search -> PlaceholderPage(
                                title = "Search",
                                body = "Search will use the same LilyBloom catalogue and lyrics sources as Android.",
                            )
                            Destination.Library -> LibraryPage(
                                tracks = tracks,
                                selectedTrack = selectedTrack,
                                isScanning = isScanning,
                                onChooseLibrary = ::chooseLibrary,
                                onTrack = ::playTrack,
                            )
                            Destination.Settings -> SettingsPage(
                                youtubeSession = youtubeSession,
                                loginStatus = loginStatus,
                                isSigningIn = isSigningIn,
                                onSignIn = {
                                    if (!isSigningIn) {
                                        isSigningIn = true
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    YouTubeBrowserLogin.signIn { status ->
                                                        loginStatus = status
                                                    }
                                                }
                                            }.onSuccess { session ->
                                                youtubeSession = session
                                                loginStatus = "Signed in to YouTube Music"
                                            }.onFailure { error ->
                                                loginStatus = error.message
                                                    ?: "YouTube Music sign-in failed"
                                            }
                                            isSigningIn = false
                                        }
                                    }
                                },
                                onSignOut = {
                                    YouTubeSessionStore.clear()
                                    youtubeSession = null
                                    loginStatus = "Not signed in"
                                },
                            )
                        }
                    }
                    PlayerBar(
                        track = selectedTrack,
                        state = playerState,
                        volume = volume,
                        repeat = repeat,
                        shuffle = shuffle,
                        onToggle = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    if (playerState.playing) {
                                        RustCore.pause()
                                    } else if (playerState.path.isNotBlank()) {
                                        RustCore.resume()
                                    } else {
                                        selectedTrack?.let { RustCore.play(it) }
                                    }
                                }
                                playerState = RustCore.playerState()
                            }
                        },
                        onPrevious = { playRelative(-1) },
                        onNext = { playRelative(1) },
                        onSeek = { position ->
                            scope.launch(Dispatchers.IO) { RustCore.seek(position) }
                        },
                        onVolume = {
                            volume = it
                            scope.launch(Dispatchers.IO) { RustCore.setVolume(it) }
                        },
                        onRepeat = { repeat = !repeat },
                        onShuffle = { shuffle = !shuffle },
                    )
                }
            }
        }
    }
}

@Composable
private fun Sidebar(
    destination: Destination,
    onDestination: (Destination) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(248.dp)
            .fillMaxHeight()
            .background(Color(0xFF0E0E0E))
            .padding(horizontal = 18.dp, vertical = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LilyMark()
            Spacer(Modifier.width(12.dp))
            Column {
                Text("LilyBloom", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Text("Music for Windows", color = Color(0xFF9A9A9A), fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(34.dp))

        Destination.entries.forEach { item ->
            val selected = item == destination
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onDestination(item) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (selected) Color.Black else Color(0xFFD6D6D6),
                    modifier = Modifier.size(21.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = item.label,
                    color = if (selected) Color.Black else Color.White,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.weight(1f))
        Text(
            text = "Your sound in bloom",
            color = Color(0xFF8E8E8E),
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Beta 0.1.0",
            color = Color(0xFF666666),
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun LilyMark() {
    val bitmap: ImageBitmap? = remember {
        runCatching {
            val stream = Thread.currentThread().contextClassLoader
                .getResourceAsStream("ic_lily_white.png")
            stream?.use(::loadImageBitmap)
        }.getOrNull()
    }

    Box(
        modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF1C1C1C)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "LilyBloom",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(28.dp),
            )
        } else {
            Icon(Icons.Filled.MusicNote, contentDescription = "LilyBloom")
        }
    }
}

@Composable
private fun HomePage(
    trackCount: Int,
    libraryRoot: File?,
    isScanning: Boolean,
    onChooseLibrary: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 38.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Text("Good evening", color = Color(0xFF9A9A9A), fontSize = 15.sp)
        Text(
            "Your music,\nwithout the browser.",
            fontFamily = FontFamily.Serif,
            fontSize = 52.sp,
            lineHeight = 56.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            "LilyBloom for Windows keeps the Android design language, " +
                "while the shared Rust core handles the library underneath.",
            color = Color(0xFFB8B8B8),
            fontSize = 16.sp,
            lineHeight = 24.sp,
            modifier = Modifier.width(620.dp),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            InfoCard(
                title = if (trackCount == 0) "No library yet" else "$trackCount tracks",
                body = libraryRoot?.absolutePath ?: "Choose a folder and Rust will scan it locally.",
                modifier = Modifier.weight(1f),
            )
            InfoCard(
                title = "Rust core ${RustCore.version()}",
                body = if (RustCore.isAvailable) {
                    "Native library loaded. No Electron, no embedded browser."
                } else {
                    "Native library not found in this development build."
                },
                modifier = Modifier.weight(1f),
            )
            MemoryCard(modifier = Modifier.weight(1f))
        }

        Button(
            onClick = onChooseLibrary,
            enabled = !isScanning,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color.Black,
            ),
            shape = RoundedCornerShape(999.dp),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Text(if (isScanning) "Scanning library..." else "Choose music folder")
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF151515))
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(body, color = Color(0xFFAAAAAA), lineHeight = 21.sp)
    }
}

@Composable
private fun MemoryCard(modifier: Modifier = Modifier) {
    var usedMegabytes by remember { mutableStateOf(usedMemoryMegabytes()) }

    LaunchedEffect(Unit) {
        while (true) {
            usedMegabytes = usedMemoryMegabytes()
            delay(2_000)
        }
    }

    InfoCard(
        title = "$usedMegabytes MB RAM",
        body = "Live JVM heap use. The beta budget is 400 MB for normal playback.",
        modifier = modifier,
    )
}

private fun usedMemoryMegabytes(): Long {
    val runtime = Runtime.getRuntime()
    return (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
}

@Composable
private fun LibraryPage(
    tracks: List<LocalTrack>,
    selectedTrack: LocalTrack?,
    isScanning: Boolean,
    onChooseLibrary: () -> Unit,
    onTrack: (LocalTrack) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 38.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Library", fontFamily = FontFamily.Serif, fontSize = 42.sp)
                Text(
                    if (isScanning) "Scanning with the Rust core..." else "${tracks.size} local tracks",
                    color = Color(0xFF9A9A9A),
                )
            }
            Button(
                onClick = onChooseLibrary,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color.Black,
                ),
                shape = RoundedCornerShape(999.dp),
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Choose folder")
            }
        }

        Spacer(Modifier.height(24.dp))

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Choose a music folder to build your local library.",
                    color = Color(0xFF9A9A9A),
                    fontSize = 16.sp,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(tracks, key = { it.path }) { track ->
                    val selected = track.path == selectedTrack?.path
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) Color(0xFF242424) else Color.Transparent)
                            .clickable { onTrack(track) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF202020)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.MusicNote, contentDescription = null)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                track.title,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                listOfNotNull(
                                    track.artist.ifBlank { null },
                                    track.album.ifBlank { null },
                                    track.path,
                                ).joinToString(" · "),
                                color = Color(0xFF8E8E8E),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(track.extension.uppercase(), color = Color(0xFF9A9A9A), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceholderPage(title: String, body: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 38.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(title, fontFamily = FontFamily.Serif, fontSize = 42.sp)
        Text(body, color = Color(0xFFAAAAAA), fontSize = 16.sp, lineHeight = 24.sp)
    }
}

@Composable
private fun SettingsPage(
    youtubeSession: YouTubeSession?,
    loginStatus: String,
    isSigningIn: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 42.dp, vertical = 38.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Settings", fontFamily = FontFamily.Serif, fontSize = 42.sp)
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF151515)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("YouTube Music", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(loginStatus, color = Color(0xFFAAAAAA), lineHeight = 21.sp)
            Text(
                "Sign-in opens Edge, Chrome, or Brave in a dedicated LilyBloom profile. " +
                    "The session is encrypted with Windows DPAPI and never leaves this PC.",
                color = Color(0xFF8E8E8E),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onSignIn,
                    enabled = !isSigningIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        when {
                            isSigningIn -> "Waiting for sign-in..."
                            youtubeSession != null -> "Sign in again"
                            else -> "Sign in with browser"
                        },
                    )
                }
                if (youtubeSession != null) {
                    Button(
                        onClick = onSignOut,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2A2A2A),
                            contentColor = Color.White,
                        ),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("Sign out")
                    }
                }
            }
        }
        InfoCard(
            title = "Memory guard",
            body = "Cover art, library rows, and heavy pages stay bounded. " +
                "The player core keeps running without keeping the whole interface alive.",
            modifier = Modifier.fillMaxWidth(),
        )
        InfoCard(
            title = "Beta channel",
            body = "Windows builds stay in private beta until Arief approves a public release.",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PlayerBar(
    track: LocalTrack?,
    state: PlayerState,
    volume: Float,
    repeat: Boolean,
    shuffle: Boolean,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Float) -> Unit,
    onRepeat: () -> Unit,
    onShuffle: () -> Unit,
) {
    val duration = state.durationMs.coerceAtLeast(track?.durationMs ?: 0)
    Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF101010))) {
        HorizontalDivider(color = Color(0xFF262626))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(formatTime(state.positionMs), color = Color(0xFF9A9A9A), fontSize = 12.sp)
            Slider(
                value = if (duration > 0) {
                    (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onValueChange = { if (duration > 0) onSeek((it * duration).toLong()) },
                enabled = duration > 0,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color(0xFF333333),
                ),
            )
            Text(formatTime(duration), color = Color(0xFF9A9A9A), fontSize = 12.sp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF222222)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.MusicNote, contentDescription = null)
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track?.title ?: "Nothing playing",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        track?.artist?.ifBlank { null },
                        track?.album?.ifBlank { null },
                        track?.extension?.uppercase(),
                    ).joinToString(" · ").ifBlank { "Choose a track from your library" },
                    color = Color(0xFF9A9A9A),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onShuffle) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffle) Color.White else Color(0xFF777777),
                )
            }
            IconButton(onClick = onPrevious) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous")
            }
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White),
            ) {
                Icon(
                    imageVector = if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (state.playing) "Pause" else "Play",
                    tint = Color.Black,
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next")
            }
            IconButton(onClick = onRepeat) {
                Icon(
                    Icons.Filled.Repeat,
                    contentDescription = "Repeat",
                    tint = if (repeat) Color.White else Color(0xFF777777),
                )
            }
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.width(110.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color(0xFF333333),
                ),
            )
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
