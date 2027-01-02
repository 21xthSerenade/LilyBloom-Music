package com.lilybloom.music.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Text
import com.lilybloom.music.wear.R
import com.lilybloom.music.wear.data.PartyState
import com.lilybloom.music.wear.data.PhoneLink

/** The room on the wrist: code, members, vote skip, preset reactions, leave. */
@Composable
fun PartyScreen(party: PartyState?, colors: List<Color>, link: PhoneLink, onLeft: () -> Unit) {
    var confirmingLeave by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        MeshBackground(colors)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
        ) {
            if (party == null || !party.inParty) {
                Text(
                    stringResource(R.string.party_none),
                    style = WearType.subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
                return@Column
            }
            Text(party.code.orEmpty(), style = WearType.header, color = Color.White)
            val members = if (party.maxMembers > 0) {
                stringResource(R.string.party_members_of, party.members, party.maxMembers)
            } else {
                stringResource(R.string.party_members, party.members)
            }
            val role = when {
                party.isHost -> stringResource(R.string.party_host)
                party.isCoHost -> stringResource(R.string.party_cohost)
                party.hostOnly -> stringResource(R.string.party_host_only)
                else -> null
            }
            Text(
                listOfNotNull(members, role).joinToString(" · "),
                style = WearType.rowSub,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
            if (party.lyricLine.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    party.lyricLine,
                    style = WearType.row,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
                if (party.lyricNext.isNotBlank()) {
                    Text(
                        party.lyricNext,
                        style = WearType.rowSub,
                        color = Color.White.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 150.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("❤️", "🔥", "👏").forEach { emoji ->
                    GlassCircle(
                        text = emoji,
                        description = stringResource(R.string.party_react),
                        size = 40.dp,
                        onClick = { link.partyReact(emoji) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GlassPill(
                text = if (party.skipVotes > 0) {
                    stringResource(R.string.party_vote_skip_count, party.skipVotes)
                } else {
                    stringResource(R.string.party_vote_skip)
                },
                onClick = link::partyVoteSkip,
            )
            Spacer(Modifier.height(8.dp))
            GlassPill(
                text = stringResource(
                    if (confirmingLeave) R.string.party_leave_confirm else R.string.party_leave,
                ),
                tint = AccentRed,
                onClick = {
                    if (confirmingLeave) {
                        link.partyLeave()
                        onLeft()
                    } else {
                        confirmingLeave = true
                    }
                },
            )
        }
    }
}
