package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*
import coil.compose.AsyncImage

@Composable
fun StickerRow(stickers: List<DiscordSticker>) {
    val palette = LocalRustCordPalette.current
    if (stickers.isEmpty()) return
    Spacer(Modifier.height(6.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(stickers, key = { it.id }) { sticker ->
            val url = sticker.imageUrl
            if (url != null) {
                AsyncImage(
                    model = url,
                    contentDescription = sticker.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(200.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else if (sticker.formatType == 3) {
                val composition by com.airbnb.lottie.compose.rememberLottieComposition(
                    com.airbnb.lottie.compose.LottieCompositionSpec.Url("https://discord.com/stickers/${sticker.id}.json")
                )
                com.airbnb.lottie.compose.LottieAnimation(
                    composition = composition,
                    iterations = com.airbnb.lottie.compose.LottieConstants.IterateForever,
                    modifier = Modifier.size(160.dp)
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.elevatedBg
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sticker: ${sticker.name}", color = palette.textSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun PollCard(
    poll: DiscordPoll,
    onVote: (answerId: Int, currentlyVoted: Boolean) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val totalVotes = poll.totalVotes.coerceAtLeast(1)

    Spacer(Modifier.height(6.dp))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.elevatedBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Poll, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    poll.question,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            poll.answers.forEach { ans ->
                val fraction = if (poll.totalVotes > 0) (ans.count.toFloat() / totalVotes.toFloat()).coerceIn(0f, 1f) else 0f
                val pct = if (poll.totalVotes > 0) ((ans.count * 100) / totalVotes) else 0
                val borderCol = if (ans.meVoted) palette.blurple else palette.divider

                val barColor = if (ans.meVoted) palette.blurple.copy(alpha = 0.28f) else palette.textMuted.copy(alpha = 0.16f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.chatBg)
                        .drawBehind {
                            if (fraction > 0f) {
                                drawRect(
                                    color = barColor,
                                    size = Size(size.width * fraction, size.height)
                                )
                            }
                        }
                        .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                        .clickable(enabled = !poll.isFinalized) {
                            onVote(ans.id, ans.meVoted)
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        if (!ans.emoji.isNullOrBlank()) {
                            Text(ans.emoji, fontSize = 15.sp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            ans.text,
                            color = palette.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = if (ans.meVoted) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (ans.meVoted) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Voted",
                                tint = palette.blurple,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            "${ans.count} ($pct%)",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            val footer = buildString {
                append("${poll.totalVotes} vote")
                if (poll.totalVotes != 1) append("s")
                if (poll.isFinalized) append(" • Poll ended")
                else if (poll.allowMultiselect) append(" • Select multiple")
                else append(" • Tap an option to vote")
            }
            Text(footer, color = palette.textMuted, fontSize = 11.5.sp)
        }
    }
}

@Composable
fun ForwardedMessageCard(
    snapshot: ForwardedSnapshot,
    use24Hour: Boolean,
    onImageClick: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    Spacer(Modifier.height(6.dp))
    val stripeColor = palette.textMuted.copy(alpha = 0.65f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(palette.elevatedBg)
            .drawBehind {
                drawRect(
                    color = stripeColor,
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height)
                )
            }
            .padding(start = 13.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shortcut, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Forwarded", color = palette.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                if (snapshot.timestamp.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        formatLocalTimestamp(snapshot.timestamp, use24Hour = use24Hour),
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
            }
            if (snapshot.content.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    snapshot.content,
                    color = palette.textPrimary,
                    fontSize = 13.5.sp
                )
            }
            snapshot.attachments.forEach { att ->
                Spacer(Modifier.height(6.dp))
                if (att.isImage) {
                    AsyncImage(
                        model = att.url,
                        contentDescription = att.filename,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onImageClick(att.url) }
                    )
                } else {
                    Text("📎 ${att.filename}", color = palette.blurple, fontSize = 12.5.sp)
                }
            }
            if (snapshot.stickers.isNotEmpty()) {
                StickerRow(snapshot.stickers)
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadsAndForumSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onOpenThread: (DiscordChannel) -> Unit,
    onCreateThread: (DiscordChannel, String, String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val parent = state.threadsParentChannel ?: return
    val isForum = parent.isForum
    var showCreate by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (isForum) Icons.Rounded.Forum else Icons.Rounded.DynamicFeed,
                    contentDescription = null,
                    tint = palette.blurple
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isForum) parent.displayName else "Threads in #${parent.displayName}",
                        color = palette.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!parent.topic.isNullOrBlank()) {
                        Text(
                            parent.topic,
                            color = palette.textMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = { showCreate = !showCreate }) {
                    Icon(
                        if (showCreate) Icons.Rounded.Close else Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (showCreate) "Cancel" else if (isForum) "New Post" else "New Thread", fontSize = 12.5.sp)
                }
            }

            if (showCreate) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.chatBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = { Text(if (isForum) "Post title..." else "Thread name...", color = palette.textMuted, fontSize = 13.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                focusedContainerColor = palette.inputBg,
                                unfocusedContainerColor = palette.inputBg,
                                focusedBorderColor = palette.blurple,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isForum) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = body,
                                onValueChange = { body = it },
                                placeholder = { Text("Write the opening message...", color = palette.textMuted, fontSize = 13.sp) },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = palette.textPrimary,
                                    unfocusedTextColor = palette.textPrimary,
                                    focusedContainerColor = palette.inputBg,
                                    unfocusedContainerColor = palette.inputBg,
                                    focusedBorderColor = palette.blurple,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (title.isNotBlank() && (!isForum || body.isNotBlank())) {
                                    onCreateThread(parent, title, body)
                                    title = ""
                                    body = ""
                                    showCreate = false
                                }
                            },
                            enabled = title.isNotBlank() && (!isForum || body.isNotBlank()),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isForum) "Create Post" else "Create Thread", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            if (state.isLoadingThreads) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = palette.blurple, strokeWidth = 2.dp)
                }
            } else if (state.activeThreads.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isForum) "No posts found in this forum yet." else "No active or recent threads in this channel.",
                        color = palette.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().height(320.dp)
                ) {
                    items(state.activeThreads, key = { it.id }) { thread ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.chatBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onOpenThread(thread)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                            ) {
                                Icon(
                                    if (isForum) Icons.Rounded.Article else Icons.Rounded.SubdirectoryArrowRight,
                                    contentDescription = null,
                                    tint = palette.blurple,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        thread.displayName,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (thread.messageCount > 0) {
                                        Text(
                                            "${thread.messageCount} messages",
                                            color = palette.textMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForwardMessageSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onSelectTarget: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val msg = state.forwardingMessage ?: return
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val guildNames = remember(state.guilds) { state.guilds.associate { it.id to it.name } }

    val targets = remember(q, state.dmChannels, state.guildChannels, guildNames) {
        val list = mutableListOf<Triple<String, String, String>>() // id, title, subtitle
        state.dmChannels.forEach { dm ->
            if (q.isEmpty() || dm.displayName.lowercase().contains(q)) {
                list.add(Triple(dm.id, "@ ${dm.displayName}", "Direct Message"))
            }
        }
        state.guildChannels.forEach { (gid, chs) ->
            val gName = guildNames[gid] ?: "Server"
            chs.filter { it.isTextLike }.forEach { ch ->
                if (q.isEmpty() || ch.displayName.lowercase().contains(q) || gName.lowercase().contains(q)) {
                    list.add(Triple(ch.id, "# ${ch.displayName}", gName))
                }
            }
        }
        list.take(40)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Shortcut, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text("Forward Message", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.chatBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "${msg.author.displayName}: ${msg.content.ifBlank { "[Attachment / Embed]" }}",
                    color = palette.textSecondary,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search channel or DM...", color = palette.textMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedContainerColor = palette.inputBg,
                    unfocusedContainerColor = palette.inputBg,
                    focusedBorderColor = palette.blurple,
                    unfocusedBorderColor = Color.Transparent
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().height(280.dp)
            ) {
                items(targets, key = { it.first }) { (cid, title, sub) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.chatBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTarget(cid) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(sub, color = palette.textMuted, fontSize = 11.5.sp)
                            }
                            Icon(Icons.Rounded.Send, contentDescription = "Forward", tint = palette.blurple, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
