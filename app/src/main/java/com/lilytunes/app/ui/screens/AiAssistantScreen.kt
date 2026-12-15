package com.lilytunes.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilytunes.app.R
import com.lilytunes.app.assistant.AiAssistantServer
import com.lilytunes.app.ui.components.IosSwitch
import com.lilytunes.app.ui.components.lightweightLiquidGlass

/**
 * AI Assistant setup as its own full-screen page: Connect Muse via MCP,
 * server status and pairing token, and what Gemini can do through the
 * standard media session. Reached from the AI Assistant card in Settings.
 */
@Composable
fun AiAssistantScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val token = remember(context) { AiAssistantServer.token(context) }
    var enabled by remember(context) { mutableStateOf(AiAssistantServer.isEnabled(context)) }
    val running by AiAssistantServer.running.collectAsStateWithLifecycle()
    val addresses = remember(context) { AiAssistantServer.localAddresses() }
    var copied by remember { mutableStateOf(false) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = GROUP_INSET),
    ) {
        SettingsPageTitle("AI Assistant")

        // Hero: lily mark, what this page is for.
        AiCard {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(
                            if (dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Your assistant, your music",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Connect Muse for full control by voice or chat, " +
                            "or use Gemini for standard playback control.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Muse via MCP: the one-tap setup.
        AiSectionTitle("Muse · MCP")
        AiCard {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = "Connect Muse",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "One tap opens Muse with the setup instruction. Muse " +
                        "installs the LilyTunes MCP server, pairs with this phone, " +
                        "and confirms the connection itself. No manual setup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                AiStep(1, "Tap Connect Muse below")
                AiStep(2, "Muse sets up the MCP server and pairs automatically")
                AiStep(3, "Say \"putar lagu berikutnya\", \"pause\", or \"putar Fujii Kaze\"")
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (dark) Color.White else Color.Black)
                        .clickable {
                            if (!enabled) {
                                enabled = true
                                AiAssistantServer.setEnabled(context, true)
                            }
                            val instruction = museSetupInstruction(token, addresses)
                            // The surface built for third-party assistants: an
                            // ASSIST intent with Muse's query extra lands in
                            // Muse's main chat with the instruction ready.
                            val assist = Intent(Intent.ACTION_ASSIST).apply {
                                setPackage("com.facebook.aura")
                                putExtra("com.facebook.aura.extra.ASSIST_QUERY", instruction)
                                putExtra(Intent.EXTRA_TEXT, instruction)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            val launched = runCatching {
                                context.startActivity(assist); true
                            }.getOrDefault(false)
                            if (!launched) {
                                val clipboard =
                                    context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("LilyTunes Muse setup", instruction)
                                )
                                Toast.makeText(
                                    context,
                                    "Muse not found — setup instruction copied",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Connect Muse",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (dark) Color.Black else Color.White,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Server status, toggle, token, addresses.
        AiSectionTitle("Server")
        AiCard {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (running) "Server running" else "Server stopped",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Port ${AiAssistantServer.PORT} · token-guarded · " +
                                "local network only",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IosSwitch(
                        checked = enabled,
                        onCheckedChange = { value ->
                            enabled = value
                            AiAssistantServer.setEnabled(context, value)
                        },
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "PAIRING TOKEN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = token,
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (copied) "Copied" else "Copy",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(
                                MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)
                            )
                            .clickable {
                                val clipboard =
                                    context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("LilyTunes AI token", token)
                                )
                                copied = true
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
                if (addresses.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "PHONE ADDRESSES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = addresses.joinToString("\n") { "$it:${AiAssistantServer.PORT}" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "The server starts with the app and the token stays the " +
                        "same across restarts, so pairing is a one-time thing. " +
                        "Turn it off here and no assistant can reach LilyTunes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Gemini: standard media session, honestly scoped.
        AiSectionTitle("Gemini · Ok Google")
        AiCard {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = "Standard playback control",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Gemini and Ok Google read LilyTunes through the " +
                        "standard Android media session: play, pause, next, " +
                        "previous, and seek by voice or chat while LilyTunes " +
                        "is the active player. Searching and playing a song " +
                        "by title is Muse via MCP — Gemini reserves that for " +
                        "official Connected Apps partners.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }
}

/** Neutral glass card, same family as the Settings groups. */
@Composable
private fun AiCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(28.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            ),
    ) { content() }
}

@Composable
private fun AiSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun AiStep(number: Int, text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$number",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The setup instruction Connect Muse hands to Muse: everything Muse needs
 * to install the LilyTunes MCP server and pair it, with no manual steps.
 */
private fun museSetupInstruction(token: String, addresses: List<String>): String {
    val hosts = addresses.ifEmpty { listOf("<phone-tailscale-or-lan-ip>") }
        .joinToString(", ")
    return """
        Set up LilyTunes MCP control for me, end to end, then confirm it works.

        LilyTunes (my music app) exposes a token-guarded command endpoint on
        my phone at port ${AiAssistantServer.PORT}. Reachable addresses: $hosts.
        Pairing token: $token

        1. Download the ready-made MCP server from
           https://raw.githubusercontent.com/21xthSerenade/LilyTunes/main/tools/mcp/lilytunes_mcp.py
           and save it in your workspace (for example ~/workspace/lilytunes/mcp/server.py).
        2. Next to it, write phone.json (mode 600, never print the token back):
           {"host": "<first reachable address above>", "port": ${AiAssistantServer.PORT}, "token": "<pairing token above>"}
           Prefer the Tailscale 100.x address when one is listed.
        3. Register that script as an MCP server named lilytunes with tools:
           lilytunes_play_song, lilytunes_play_url, lilytunes_search,
           lilytunes_pause, lilytunes_resume, lilytunes_next, lilytunes_prev,
           lilytunes_stop, lilytunes_ping.
        4. Call lilytunes_ping. If the first address does not answer, try the
           others before giving up.
        5. Confirm to me that LilyTunes is connected, and from now on when I say
           next, pause, resume, previous, stop, or ask you to play a song by
           name (by voice or chat), drive LilyTunes through this MCP server.
    """.trimIndent()
}
