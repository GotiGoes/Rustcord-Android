package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.BookmarkedMessage
import app.rustcord.android.DiscordChannel
import app.rustcord.android.DiscordCustomEmoji
import app.rustcord.android.RustCordUiState
import coil.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onRemoveMention: (String) -> Unit = {},
    onJumpToChannel: (String, String?) -> Unit,
    onMarkAllRead: () -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onRemoveReminder: (String) -> Unit,
    onJumpToMessage: (String, String?, String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val unreadChannels: List<DiscordChannel> = remember(state.unreadChannelIds, state.dmChannels, state.guildChannels) {
        state.unreadChannels
    }

    val tabs = listOf(
        "Mentions (${state.mentionsInbox.size})",
        "Unreads (${unreadChannels.size})",
        "Bookmarks (${state.bookmarkedMessages.size})",
        "Reminders (${state.reminders.size})"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Inbox, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Inbox",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (unreadChannels.isNotEmpty() || state.mentionsInbox.isNotEmpty()) {
                    TextButton(onClick = onMarkAllRead) {
                        Text("Mark All Read", color = palette.blurple, fontSize = 12.sp)
                    }
                }
            }

            ScrollableTabRow(
                edgePadding = 0.dp,
                selectedTabIndex = selectedTab,
                containerColor = palette.sidebarBg,
                contentColor = palette.blurple
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when (selectedTab) {
                0 -> {
                    if (state.mentionsInbox.isEmpty()) {
                        EmptyInboxPlaceholder("No recent mentions yet. Pings to you, @everyone, or @here appear here.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 20.dp)
                        ) {
                            items(state.mentionsInbox, key = { it.messageId }) { m ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.chatBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onJumpToMessage(m.channelId, m.guildId, m.messageId) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                m.authorName,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "#${m.channelName}",
                                                color = palette.blurple,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            m.content,
                                            color = palette.textSecondary,
                                            fontSize = 13.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            formatLocalTimestamp(m.timestamp, state.use24HourTime),
                                            color = palette.textMuted,
                                            fontSize = 11.sp
                                        )
                                        androidx.compose.material3.TextButton(onClick = { onRemoveMention(m.messageId) }) {
                                            Text("Remove", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (unreadChannels.isEmpty()) {
                        EmptyInboxPlaceholder("You're all caught up! No unread channels.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 20.dp)
                        ) {
                            items(unreadChannels, key = { it.id }) { ch ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.chatBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onJumpToChannel(ch.id, ch.guildId) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Icon(
                                            if (ch.type == 1 || ch.type == 3) Icons.Rounded.Person else Icons.Rounded.Tag,
                                            contentDescription = null,
                                            tint = palette.blurple,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            ch.displayName,
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = palette.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                3 -> {
                    if (state.reminders.isEmpty()) {
                        EmptyInboxPlaceholder("No reminders. Long-press any message and tap Remind Me.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 20.dp)
                        ) {
                            items(state.reminders, key = { it.messageId }) { r ->
                                val due = r.remindAtMs <= System.currentTimeMillis()
                                val time = formatLocalTimestamp(
                                    java.time.Instant.ofEpochMilli(r.remindAtMs)
                                        .atOffset(java.time.ZoneOffset.UTC).toString(),
                                    state.use24HourTime
                                )
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.chatBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onJumpToMessage(r.channelId, r.guildId, r.messageId) }
                                ) {
                                    Row(modifier = Modifier.padding(12.dp)) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${r.authorName} · #${r.channelName}",
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp
                                            )
                                            Text(
                                                r.content,
                                                color = palette.textSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                if (due) "Due · $time" else time,
                                                color = if (due) palette.dnd else palette.textMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                        IconButton(onClick = { onRemoveReminder(r.messageId) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove reminder", tint = palette.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (state.bookmarkedMessages.isEmpty()) {
                        EmptyInboxPlaceholder("No saved bookmarks yet. Long-press any message and tap Bookmark.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 20.dp)
                        ) {
                            items(state.bookmarkedMessages, key = { it.messageId }) { b: BookmarkedMessage ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.chatBg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onJumpToMessage(b.channelId, b.guildId, b.messageId) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                b.authorName,
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "#${b.channelName}",
                                                color = palette.textMuted,
                                                fontSize = 11.5.sp
                                            )
                                            IconButton(
                                                onClick = { clipboard.setText(AnnotatedString(b.content)) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = { onRemoveBookmark(b.messageId) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Rounded.BookmarkRemove, contentDescription = "Remove", tint = palette.dnd, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            b.content,
                                            color = palette.textSecondary,
                                            fontSize = 13.sp,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            formatLocalTimestamp(b.timestamp, state.use24HourTime),
                                            color = palette.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyInboxPlaceholder(text: String) {
    val palette = LocalRustCordPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 16.dp)
    ) {
        Text(text, color = palette.textMuted, fontSize = 13.sp)
    }
}

private val EMOJI_CATEGORIES: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "Smileys" to listOf(
        "😀" to "grin happy", "😂" to "joy laugh cry", "🤣" to "rofl laugh", "😊" to "blush smile",
        "😍" to "heart eyes love", "🥰" to "hearts love", "😎" to "cool shades", "🤔" to "think",
        "😮" to "wow surprised", "😢" to "sad cry", "😭" to "sob cry", "😡" to "angry mad",
        "🤯" to "mind blown", "🥳" to "party celebrate", "😴" to "sleep tired", "💀" to "skull dead",
        "🤡" to "clown", "👻" to "ghost", "😈" to "devil", "🥺" to "pleading", "😬" to "grimace",
        "🫠" to "melt", "🫡" to "salute", "🤓" to "nerd"
    ),
    "Gestures" to listOf(
        "👍" to "thumbs up yes", "👎" to "thumbs down no", "👏" to "clap", "🙌" to "hands celebrate",
        "🤝" to "handshake deal", "🙏" to "pray thanks", "💪" to "muscle strong", "✌️" to "peace",
        "🤞" to "fingers crossed", "👌" to "ok", "👋" to "wave hi hello", "🫶" to "heart hands",
        "👀" to "eyes look", "🧠" to "brain smart", "💯" to "100 perfect"
    ),
    "Hearts & Symbols" to listOf(
        "❤️" to "red heart love", "🧡" to "orange heart", "💛" to "yellow heart", "💚" to "green heart",
        "💙" to "blue heart", "💜" to "purple heart", "🖤" to "black heart", "💔" to "broken heart",
        "🔥" to "fire lit hot", "✨" to "sparkles magic", "⭐" to "star", "⚡" to "zap lightning",
        "💥" to "boom", "🎉" to "tada party", "🏆" to "trophy win", "🎯" to "target",
        "✅" to "check done", "❌" to "cross no", "⚠️" to "warning", "❓" to "question"
    ),
    "Objects & Tech" to listOf(
        "🎮" to "game controller", "🎧" to "headphones music", "🎙️" to "mic voice", "💻" to "laptop code",
        "📱" to "phone mobile", "🚀" to "rocket launch", "🎵" to "music note", "🎬" to "video movie",
        "📷" to "camera photo", "📌" to "pin", "🔒" to "lock secure", "🔑" to "key",
        "💡" to "idea bulb", "📦" to "package box", "🛠️" to "tools build", "🦀" to "crab rust"
    ),
    "Food & Nature" to listOf(
        "🍕" to "pizza", "🍔" to "burger", "🍟" to "fries", "🌮" to "taco",
        "🍜" to "ramen noodles", "🍣" to "sushi", "☕" to "coffee", "🧋" to "boba tea",
        "🎂" to "cake birthday", "🍩" to "donut", "🍿" to "popcorn", "🍓" to "strawberry",
        "🌙" to "moon night", "☀️" to "sun", "🌈" to "rainbow", "🌸" to "flower sakura"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmojiPickerSheet(
    title: String,
    recentEmojis: List<String>,
    customEmojis: List<DiscordCustomEmoji> = emptyList(),
    onSelectEmoji: (String) -> Unit,
    onDismiss: () -> Unit,
    otherServers: List<Pair<String, List<DiscordCustomEmoji>>> = emptyList(),
    othersLocked: Boolean = true
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(if (customEmojis.isNotEmpty()) "Server" else "Recent") }

    val categories = remember(customEmojis.size) {
        buildList {
            if (customEmojis.isNotEmpty()) add("Server")
            add("Recent")
            addAll(EMOJI_CATEGORIES.map { it.first })
        }
    }
    val filteredCustomEmojis = remember(query, customEmojis) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) customEmojis else customEmojis.filter { it.name.lowercase().contains(q) }
    }
    val displayedEmojis: List<String> = remember(query, selectedCategory, recentEmojis) {
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            EMOJI_CATEGORIES.flatMap { it.second }
                .filter { it.second.contains(q) || it.first == q }
                .map { it.first }
                .distinct()
        } else if (selectedCategory == "Recent") {
            recentEmojis.ifEmpty { listOf("😂", "🔥", "❤️", "👍", "😭", "💀", "✨", "🎉") }
        } else {
            EMOJI_CATEGORIES.firstOrNull { it.first == selectedCategory }?.second?.map { it.first }.orEmpty()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 300.dp, max = 480.dp)
                .padding(horizontal = 16.dp)
        ) {
            Text(title, color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search emojis", color = palette.textMuted, maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (query.isBlank()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 12.sp) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(7),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .padding(bottom = 16.dp)
            ) {
                if ((selectedCategory == "Server" || query.isNotBlank()) && filteredCustomEmojis.isNotEmpty()) {
                    items(filteredCustomEmojis, key = { "ce_${it.id}" }) { ce ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.chatBg)
                                .clickable {
                                    onSelectEmoji(ce.insertSyntax)
                                    onDismiss()
                                }
                        ) {
                            AsyncImage(
                                model = ce.cdnUrl,
                                contentDescription = ce.name,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
                if (selectedCategory == "Server" || query.isNotBlank()) {
                    otherServers.forEach { (server, all) ->
                        val shown = all.filter { it.name.contains(query.trim(), ignoreCase = true) }
                        if (shown.isEmpty()) return@forEach
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            Text(
                                if (othersLocked) "$server  🔒 Nitro" else server,
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        items(shown, key = { "oe_${it.id}" }) { ce ->
                            AsyncImage(
                                model = ce.cdnUrl,
                                contentDescription = ce.name,
                                alpha = if (othersLocked) 0.4f else 1f,
                                modifier = Modifier.size(38.dp).clickable(enabled = !othersLocked) {
                                    onSelectEmoji(ce.insertSyntax)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
                if (selectedCategory != "Server" || query.isNotBlank()) {
                    items(displayedEmojis) { em ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.chatBg)
                                .clickable {
                                    onSelectEmoji(em)
                                    onDismiss()
                                }
                        ) {
                            val custom = Regex("<(a?):\\w+:(\\d+)>").matchEntire(em)
                            if (custom != null) {
                                val ext = if (custom.groupValues[1] == "a") "gif" else "png"
                                AsyncImage(
                                    model = "https://cdn.discordapp.com/emojis/${custom.groupValues[2]}.$ext?size=64",
                                    contentDescription = em,
                                    modifier = Modifier.size(30.dp)
                                )
                            } else {
                                Text(em, fontSize = 24.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
