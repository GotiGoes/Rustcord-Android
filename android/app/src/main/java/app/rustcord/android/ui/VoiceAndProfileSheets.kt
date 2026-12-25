package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*
import coil.compose.AsyncImage

@Composable
fun VoiceConnectedBanner(
    state: RustCordUiState,
    onOpenVoiceRoom: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeaf: () -> Unit,
    onDisconnect: () -> Unit
) {
    val ch = state.activeVoiceChannel ?: return
    val palette = LocalRustCordPalette.current
    val statusColor = when (state.voiceStatus) {
        VoiceStatus.CONNECTED -> palette.online
        VoiceStatus.SECURING -> palette.idle
        VoiceStatus.CONNECTING -> palette.idle
        VoiceStatus.ERROR -> palette.dnd
        VoiceStatus.DISCONNECTED -> palette.offline
    }
    val statusLabel = when (state.voiceStatus) {
        VoiceStatus.CONNECTED -> if (state.voiceDaveE2ee) "Voice Connected (DAVE E2EE)" else "Voice Connected"
        VoiceStatus.SECURING -> "Securing Voice (DAVE E2EE)…"
        VoiceStatus.CONNECTING -> "Connecting to Voice…"
        VoiceStatus.ERROR -> "Voice Error"
        VoiceStatus.DISCONNECTED -> "Voice Disconnected"
    }

    Surface(
        color = palette.elevatedBg,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenVoiceRoom)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = statusLabel,
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${ch.displayName}${state.activeVoiceGuildName?.let { " / $it" }.orEmpty()}",
                    color = palette.textSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleMute, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (state.voiceSelfMute) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = "Mute",
                    tint = if (state.voiceSelfMute) palette.dnd else palette.textPrimary
                )
            }
            IconButton(onClick = onToggleDeaf, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = if (state.voiceSelfDeaf) Icons.Rounded.HeadsetOff else Icons.Rounded.Headset,
                    contentDescription = "Deafen",
                    tint = if (state.voiceSelfDeaf) palette.dnd else palette.textPrimary
                )
            }
            IconButton(onClick = onDisconnect, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.CallEnd,
                    contentDescription = "Disconnect",
                    tint = palette.dnd
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeaf: () -> Unit,
    onDisconnect: () -> Unit
) {
    val ch = state.activeVoiceChannel ?: return
    val palette = LocalRustCordPalette.current
    val participants = state.voiceParticipants[ch.id].orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = palette.online)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ch.displayName,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (state.voiceStatus) {
                            VoiceStatus.CONNECTED -> {
                                val enc = if (state.voiceDaveE2ee) "DAVE E2EE + AEAD" else "AEAD Transport"
                                "$enc • ${participants.size.coerceAtLeast(1)} in room"
                            }
                            VoiceStatus.SECURING -> "Negotiating DAVE E2EE group keys…"
                            VoiceStatus.CONNECTING -> "Establishing Voice Gateway v8…"
                            VoiceStatus.ERROR -> "Voice connection failed"
                            VoiceStatus.DISCONNECTED -> "Disconnected"
                        },
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(12.dp))

            if (participants.isEmpty()) {
                Text(
                    "Connected to voice channel. Participants will appear here as voice states sync.",
                    color = palette.textMuted,
                    fontSize = 13.sp
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 280.dp)
                ) {
                    items(participants, key = { it.userId }) { p ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.chatBg)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (p.speaking) Modifier.border(2.dp, palette.online, CircleShape)
                                        else Modifier
                                    )
                                    .background(palette.blurple),
                                contentAlignment = Alignment.Center
                            ) {
                                if (p.avatarUrl != null) {
                                    AsyncImage(
                                        model = p.avatarUrl,
                                        contentDescription = p.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        p.displayName.firstOrNull()?.uppercase() ?: "?",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = p.displayName,
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (p.selfMute) {
                                Icon(Icons.Rounded.MicOff, contentDescription = "Muted", tint = palette.dnd, modifier = Modifier.size(18.dp))
                            }
                            if (p.selfDeaf) {
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Rounded.HeadsetOff, contentDescription = "Deafened", tint = palette.dnd, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Big circular Discord-style voice controls
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
            ) {
                FilledIconButton(
                    onClick = onToggleMute,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceSelfMute) Color.White else palette.inputBg,
                        contentColor = if (state.voiceSelfMute) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(if (state.voiceSelfMute) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = "Toggle mute")
                }

                FilledIconButton(
                    onClick = onToggleDeaf,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceSelfDeaf) Color.White else palette.inputBg,
                        contentColor = if (state.voiceSelfDeaf) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(if (state.voiceSelfDeaf) Icons.Rounded.HeadsetOff else Icons.Rounded.Headset, contentDescription = "Toggle deafen")
                }

                FilledIconButton(
                    onClick = onDisconnect,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = palette.dnd,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "Leave voice")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserProfileSheet(
    user: DiscordUser,
    isSelf: Boolean,
    onDismiss: () -> Unit,
    onMessageUser: (DiscordUser) -> Unit,
    onMentionUser: (DiscordUser) -> Unit = {}
) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(palette.blurple)
            )
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = palette.blurple,
                        modifier = Modifier.size(58.dp)
                    ) {
                        if (user.avatarUrl != null) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = user.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    user.displayName.firstOrNull()?.uppercase() ?: "?",
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = user.displayName,
                                color = palette.textPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (user.bot) {
                                Spacer(Modifier.width(6.dp))
                                Surface(shape = RoundedCornerShape(4.dp), color = palette.blurple) {
                                    Text("APP", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                }
                            }
                        }
                        Text(
                            text = "@${user.username}",
                            color = palette.textMuted,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!isSelf) {
                        Button(
                            onClick = { onMessageUser(user) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ChatBubble, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Message")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onMentionUser(user)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AlternateEmail, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Mention", color = palette.textPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(user.id))
                            onDismiss()
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ID", color = palette.textPrimary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelMembersSheet(
    channel: DiscordChannel,
    members: List<DiscordUser>,
    onDismiss: () -> Unit,
    onSelectUser: (DiscordUser) -> Unit,
    onMentionUser: (DiscordUser) -> Unit = {}
) {
    val palette = LocalRustCordPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 220.dp, max = 520.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = "# ${channel.displayName}",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            channel.topic?.takeIf { it.isNotBlank() }?.let { topic ->
                Text(
                    text = topic,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "ACTIVE MEMBERS (${members.size})",
                color = palette.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(members, key = { it.id }) { user ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectUser(user) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = palette.blurple,
                            modifier = Modifier.size(34.dp)
                        ) {
                            if (user.avatarUrl != null) {
                                AsyncImage(
                                    model = user.avatarUrl,
                                    contentDescription = user.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(user.displayName.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(user.displayName, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("@${user.username}", color = palette.textMuted, fontSize = 11.5.sp)
                        }
                        IconButton(
                            onClick = {
                                onMentionUser(user)
                                onDismiss()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AlternateEmail,
                                contentDescription = "Mention ${user.displayName}",
                                tint = palette.blurple,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
