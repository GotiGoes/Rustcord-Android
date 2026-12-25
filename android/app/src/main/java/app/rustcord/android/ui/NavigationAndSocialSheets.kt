package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*
import coil.compose.AsyncImage

private sealed class SwitcherEntry(val key: String) {
    data class Fav(val fav: FavoriteChannel, val subtitle: String) : SwitcherEntry("fav:${fav.channelId}")
    data class Dm(val channel: DiscordChannel) : SwitcherEntry("dm:${channel.id}")
    data class GuildCh(val channel: DiscordChannel, val guildId: String, val guildName: String) :
        SwitcherEntry("ch:${channel.id}")
    data class Server(val guild: DiscordGuild) : SwitcherEntry("guild:${guild.id}")
    data class Friend(val rel: DiscordRelationship) : SwitcherEntry("friend:${rel.user.id}")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSwitcherSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onJumpToChannel: (String, String?) -> Unit,
    onJoinVoiceChannel: (DiscordChannel) -> Unit,
    onOpenForumChannel: (DiscordChannel) -> Unit,
    onSelectGuild: (String) -> Unit,
    onOpenDmWithUser: (DiscordUser) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()

    val guildNameMap = remember(state.guilds) {
        state.guilds.associate { it.id to it.name }
    }

    val entries = remember(
        q,
        state.favoriteChannels,
        state.dmChannels,
        state.guildChannels,
        state.guilds,
        state.relationships
    ) {
        val list = mutableListOf<SwitcherEntry>()
        val seenChannelIds = mutableSetOf<String>()

        state.favoriteChannels.forEach { fav ->
            val gName = fav.guildId?.let { guildNameMap[it] } ?: "Direct Message"
            if (q.isEmpty() || fav.name.lowercase().contains(q) || gName.lowercase().contains(q)) {
                list.add(SwitcherEntry.Fav(fav, if (fav.isDm) "Favorite DM" else "★ $gName"))
                seenChannelIds.add(fav.channelId)
            }
        }

        state.dmChannels.forEach { dm ->
            if (dm.id !in seenChannelIds && (q.isEmpty() || dm.displayName.lowercase().contains(q))) {
                list.add(SwitcherEntry.Dm(dm))
                seenChannelIds.add(dm.id)
            }
        }

        state.guildChannels.forEach { (gid, channels) ->
            val gName = guildNameMap[gid] ?: "Server"
            channels.forEach { ch ->
                if ((ch.isTextLike || ch.isVoice || ch.isForum) && ch.id !in seenChannelIds) {
                    if (q.isEmpty() || ch.displayName.lowercase().contains(q) || gName.lowercase().contains(q)) {
                        list.add(SwitcherEntry.GuildCh(ch, gid, gName))
                        seenChannelIds.add(ch.id)
                    }
                }
            }
        }

        state.guilds.forEach { g ->
            if (q.isEmpty() || g.name.lowercase().contains(q)) {
                list.add(SwitcherEntry.Server(g))
            }
        }

        state.relationships.filter { it.isFriend }.forEach { rel ->
            val u = rel.user
            if (q.isNotEmpty() && (u.displayName.lowercase().contains(q) || u.username.lowercase().contains(q))) {
                list.add(SwitcherEntry.Friend(rel))
            }
        }

        list.take(60)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ManageSearch, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Quick Switcher",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Jump to channel, DM, server, or friend...", color = palette.textMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = palette.textMuted)
                        }
                    }
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedContainerColor = palette.inputBg,
                    unfocusedContainerColor = palette.inputBg,
                    focusedBorderColor = palette.blurple,
                    unfocusedBorderColor = Color.Transparent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No matching channels, servers, or friends.", color = palette.textMuted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .padding(bottom = 16.dp)
                ) {
                    items(entries, key = { it.key }) { item ->
                        when (item) {
                            is SwitcherEntry.Fav -> SwitcherRow(
                                icon = if (item.fav.isVoice) Icons.Rounded.VolumeUp else Icons.Rounded.Star,
                                iconTint = Color(0xFFF0B232),
                                title = when {
                                    item.fav.isDm -> "@ ${item.fav.name}"
                                    item.fav.isVoice -> item.fav.name
                                    else -> "# ${item.fav.name}"
                                },
                                subtitle = item.subtitle,
                                badge = if (item.fav.isVoice) "VOICE" else "FAV",
                                onClick = {
                                    onDismiss()
                                    when {
                                        item.fav.isVoice -> {
                                            val voiceCh = state.guildChannels[item.fav.guildId]
                                                ?.firstOrNull { it.id == item.fav.channelId }
                                                ?: DiscordChannel(id = item.fav.channelId, guildId = item.fav.guildId, name = item.fav.name, type = 2)
                                            onJoinVoiceChannel(voiceCh)
                                        }
                                        item.fav.isForum -> {
                                            val forumCh = state.guildChannels[item.fav.guildId]
                                                ?.firstOrNull { it.id == item.fav.channelId }
                                                ?: DiscordChannel(id = item.fav.channelId, guildId = item.fav.guildId, name = item.fav.name, type = 15)
                                            onOpenForumChannel(forumCh)
                                        }
                                        else -> onJumpToChannel(item.fav.channelId, item.fav.guildId)
                                    }
                                }
                            )
                            is SwitcherEntry.Dm -> SwitcherRow(
                                icon = Icons.Rounded.AlternateEmail,
                                iconTint = palette.blurple,
                                title = item.channel.displayName,
                                subtitle = "Direct Message",
                                badge = if (item.channel.id in state.unreadChannelIds) "NEW" else null,
                                onClick = {
                                    onDismiss()
                                    onJumpToChannel(item.channel.id, null)
                                }
                            )
                            is SwitcherEntry.GuildCh -> SwitcherRow(
                                icon = when {
                                    item.channel.isVoice -> Icons.Rounded.VolumeUp
                                    item.channel.type == 5 -> Icons.Rounded.Campaign
                                    else -> Icons.Rounded.Tag
                                },
                                iconTint = if (item.channel.isVoice) palette.online else palette.textSecondary,
                                title = item.channel.displayName,
                                subtitle = item.guildName,
                                badge = when {
                                    item.channel.isVoice -> "VOICE"
                                    item.channel.id in state.unreadChannelIds -> "NEW"
                                    else -> null
                                },
                                onClick = {
                                    onDismiss()
                                    when {
                                        item.channel.isVoice -> onJoinVoiceChannel(item.channel)
                                        item.channel.isForum -> onOpenForumChannel(item.channel)
                                        else -> onJumpToChannel(item.channel.id, item.guildId)
                                    }
                                }
                            )
                            is SwitcherEntry.Server -> SwitcherRow(
                                icon = Icons.Rounded.Dns,
                                iconTint = palette.online,
                                title = item.guild.name,
                                subtitle = "Switch Server",
                                badge = null,
                                onClick = {
                                    onDismiss()
                                    onSelectGuild(item.guild.id)
                                }
                            )
                            is SwitcherEntry.Friend -> SwitcherRow(
                                icon = Icons.Rounded.Person,
                                iconTint = palette.online,
                                title = item.rel.user.displayName,
                                subtitle = "@${item.rel.user.username} • Open DM",
                                badge = "FRIEND",
                                onClick = {
                                    onDismiss()
                                    onOpenDmWithUser(item.rel.user)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitcherRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badge: String?,
    onClick: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.chatBg,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    color = palette.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (badge != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = palette.blurple.copy(alpha = 0.22f)
                ) {
                    Text(
                        badge,
                        color = palette.blurple,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSendFriendRequest: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onRemoveRelationship: (String) -> Unit,
    onBlockUser: (String) -> Unit,
    onMessageUser: (DiscordUser) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var addUsername by remember { mutableStateOf("") }

    val friends = remember(state.relationships) { state.relationships.filter { it.isFriend }.sortedBy { it.user.displayName.lowercase() } }
    val pending = remember(state.relationships) { state.relationships.filter { it.isIncoming || it.isOutgoing } }
    val blocked = remember(state.relationships) { state.relationships.filter { it.isBlocked } }

    val tabs = listOf(
        "Friends (${friends.size})",
        "Pending (${pending.size})",
        "Blocked (${blocked.size})"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.People, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Friends",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = palette.textSecondary)
                }
            }

            // Inline Add Friend bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = addUsername,
                    onValueChange = { addUsername = it },
                    placeholder = { Text("Add friend by username...", color = palette.textMuted, fontSize = 13.sp) },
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
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (addUsername.isNotBlank()) {
                            onSendFriendRequest(addUsername)
                            addUsername = ""
                        }
                    },
                    enabled = addUsername.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text("Add", fontWeight = FontWeight.SemiBold)
                }
            }

            state.friendStatusBanner?.let { banner ->
                Spacer(Modifier.height(6.dp))
                Text(banner, color = palette.online, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            Spacer(Modifier.height(8.dp))
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = palette.sidebarBg,
                contentColor = palette.blurple
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            val shown = when (selectedTab) {
                0 -> friends
                1 -> pending
                else -> blocked
            }

            if (state.isLoadingRelationships && shown.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = palette.blurple, strokeWidth = 2.dp)
                }
            } else if (shown.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val emptyMsg = when (selectedTab) {
                        0 -> "No friends loaded yet. Add someone by username above!"
                        1 -> "No pending friend requests."
                        else -> "No blocked users."
                    }
                    Text(emptyMsg, color = palette.textMuted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .padding(bottom = 16.dp)
                ) {
                    items(shown, key = { it.id }) { rel ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.chatBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                SmallAvatar(rel.user.avatarUrl, rel.user.displayName)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        rel.nickname ?: rel.user.displayName,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = when {
                                        rel.isIncoming -> "Incoming Friend Request • @${rel.user.username}"
                                        rel.isOutgoing -> "Outgoing Request • @${rel.user.username}"
                                        rel.isBlocked -> "Blocked • @${rel.user.username}"
                                        else -> "@${rel.user.username}"
                                    }
                                    Text(sub, color = palette.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                when {
                                    rel.isFriend -> {
                                        IconButton(onClick = {
                                            onDismiss()
                                            onMessageUser(rel.user)
                                        }) {
                                            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = "Message", tint = palette.blurple, modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = { onRemoveRelationship(rel.user.id) }) {
                                            Icon(Icons.Rounded.PersonRemove, contentDescription = "Remove Friend", tint = palette.textMuted, modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = { onBlockUser(rel.user.id) }) {
                                            Icon(Icons.Rounded.Block, contentDescription = "Block", tint = RustCordColors.Dnd, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    rel.isIncoming -> {
                                        IconButton(onClick = { onAcceptRequest(rel.user.id) }) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Accept", tint = palette.online, modifier = Modifier.size(22.dp))
                                        }
                                        IconButton(onClick = { onRemoveRelationship(rel.user.id) }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = "Decline", tint = RustCordColors.Dnd, modifier = Modifier.size(22.dp))
                                        }
                                    }
                                    rel.isOutgoing -> {
                                        IconButton(onClick = { onRemoveRelationship(rel.user.id) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Cancel Request", tint = RustCordColors.Dnd, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    rel.isBlocked -> {
                                        TextButton(onClick = { onRemoveRelationship(rel.user.id) }) {
                                            Text("Unblock", color = palette.blurple, fontSize = 12.sp)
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onSwitchAccount: (SavedAccount) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onAddAccountToken: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var showAddForm by remember { mutableStateOf(false) }
    var newToken by remember { mutableStateOf("") }
    var revealToken by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.SwitchAccount, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Accounts",
                    color = palette.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { showAddForm = !showAddForm }) {
                    Icon(
                        if (showAddForm) Icons.Rounded.Close else Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (showAddForm) "Cancel" else "Add Account", fontSize = 13.sp)
                }
            }

            if (showAddForm) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.chatBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "Sign in with another Discord token",
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = newToken,
                            onValueChange = { newToken = it },
                            placeholder = { Text("Paste Discord user token...", color = palette.textMuted, fontSize = 13.sp) },
                            visualTransformation = if (revealToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { revealToken = !revealToken }) {
                                    Icon(
                                        if (revealToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle visibility",
                                        tint = palette.textMuted
                                    )
                                }
                            },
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
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (newToken.isNotBlank()) {
                                    val tok = newToken.trim()
                                    newToken = ""
                                    showAddForm = false
                                    onAddAccountToken(tok)
                                }
                            },
                            enabled = newToken.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign In & Save Account", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(6.dp))
            if (state.savedAccounts.isEmpty()) {
                Text(
                    "No saved accounts yet. Accounts you sign into are saved automatically in encrypted storage.",
                    color = palette.textMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                ) {
                    items(state.savedAccounts, key = { it.userId }) { acct ->
                        val isCurrent = acct.userId == state.currentUser?.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) palette.blurple.copy(alpha = 0.16f) else palette.chatBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSwitchAccount(acct) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                SmallAvatar(acct.avatarUrl, acct.displayName)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        acct.displayName,
                                        color = palette.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "@${acct.username}",
                                        color = palette.textMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isCurrent) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = palette.online.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            "Active",
                                            color = palette.online,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                } else {
                                    IconButton(onClick = { onRemoveAccount(acct.userId) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remove saved account",
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(20.dp)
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
private fun SmallAvatar(url: String?, name: String) {
    val palette = LocalRustCordPalette.current
    if (!url.isNullOrBlank()) {
        AsyncImage(
            model = url,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.blurple)
        ) {
            Text(
                name.take(1).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
    }
}
