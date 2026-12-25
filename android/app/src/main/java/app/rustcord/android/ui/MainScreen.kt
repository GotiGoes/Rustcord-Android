package app.rustcord.android.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.rustcord.android.*
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var composerText by remember { mutableStateOf("") }
    var showEmojiBar by remember { mutableStateOf(false) }
    var selectedMessageForMenu by remember { mutableStateOf<DiscordMessage?>(null) }
    var lightboxImageUrl by remember { mutableStateOf<String?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.editingMessage?.id) {
        state.editingMessage?.let { composerText = it.content }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val cr = context.contentResolver
            val mime = cr.getType(uri) ?: "application/octet-stream"
            var fileName = "attachment"
            cr.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx >= 0) {
                    fileName = cursor.getString(nameIdx) ?: fileName
                }
            }
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            if (bytes.isNotEmpty()) {
                viewModel.sendAttachment(fileName, bytes, mime, composerText.trim())
                composerText = ""
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = RustCordColors.SidebarBg,
                modifier = Modifier.width(324.dp)
            ) {
                DiscordDrawerContent(
                    state = state,
                    onSelectDms = { viewModel.selectDirectMessages() },
                    onSelectGuild = { viewModel.selectGuild(it) },
                    onToggleCategory = { viewModel.toggleCategoryCollapse(it) },
                    onSelectChannel = { ch ->
                        viewModel.selectChannel(ch)
                        scope.launch { drawerState.close() }
                    },
                    onOpenSettings = { showSettingsDialog = true }
                )
            }
        }
    ) {
        Scaffold(
            containerColor = RustCordColors.ChatBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = RustCordColors.SidebarBg,
                        titleContentColor = RustCordColors.TextPrimary
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Open channels")
                        }
                    },
                    title = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val ch = state.selectedChannel
                                Text(
                                    text = when {
                                        ch == null -> "RustCord"
                                        ch.type == 1 || ch.type == 3 -> "@ ${ch.displayName}"
                                        else -> "# ${ch.displayName}"
                                    },
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(8.dp))
                                ConnectionDot(state.connectionStatus)
                            }
                            state.selectedChannel?.topic?.takeIf { it.isNotBlank() }?.let { topic ->
                                Text(
                                    text = topic,
                                    color = RustCordColors.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.selectedGuildId != null) {
                            IconButton(onClick = { viewModel.openSearchSheet() }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search server")
                            }
                        }
                        if (state.selectedChannel != null) {
                            IconButton(onClick = { viewModel.openPinnedMessages() }) {
                                Icon(Icons.Rounded.PushPin, contentDescription = "Pinned messages")
                            }
                            IconButton(onClick = { viewModel.refreshChannel() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                if (!state.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = RustCordColors.Dnd.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = state.errorMessage,
                                color = Color(0xFFFFB4B4),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.clearError() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White)
                            }
                        }
                    }
                }

                // Message feed
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.selectedChannel == null -> {
                            EmptyChannelState(onOpenDrawer = { scope.launch { drawerState.open() } })
                        }
                        state.isLoadingMessages && state.messages.isEmpty() -> {
                            CircularProgressIndicator(
                                color = RustCordColors.Blurple,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        else -> {
                            MessageFeed(
                                channelId = state.selectedChannel.id,
                                messages = state.messages,
                                compactMode = state.compactMode,
                                isLoadingOlder = state.isLoadingOlder,
                                onLoadOlder = { viewModel.loadOlderMessages() },
                                onLongPressMessage = { selectedMessageForMenu = it },
                                onToggleReaction = { msg, reaction ->
                                    viewModel.toggleReaction(msg, reaction.apiKey, reaction.me)
                                },
                                onImageClick = { lightboxImageUrl = it }
                            )
                        }
                    }
                }

                // Typing indicator
                if (state.typingUsers.isNotEmpty()) {
                    val names = state.typingUsers.keys.take(3).joinToString(", ")
                    val suffix = if (state.typingUsers.size == 1) "is typing…" else "are typing…"
                    Text(
                        text = "$names $suffix",
                        color = RustCordColors.TextSecondary,
                        fontSize = 12.sp,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // Quick Emoji Bar
                if (showEmojiBar && state.selectedChannel != null) {
                    Surface(color = RustCordColors.ElevatedBg, modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(listOf("😂", "🔥", "❤️", "👍", "😭", "💀", "✨", "🎉", "👀", "🤝", "🙏", "😎", "🤔", "💯")) { em ->
                                Text(
                                    text = em,
                                    fontSize = 22.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { composerText += em }
                                        .padding(6.dp)
                                )
                            }
                        }
                    }
                }

                // Reply or Edit banner
                if (state.replyingTo != null || state.editingMessage != null) {
                    Surface(
                        color = RustCordColors.ElevatedBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            val label = if (state.editingMessage != null) {
                                "Editing message"
                            } else {
                                "Replying to ${state.replyingTo?.author?.displayName}"
                            }
                            Text(
                                text = label,
                                color = RustCordColors.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    viewModel.cancelComposerMode()
                                    if (state.editingMessage != null) composerText = ""
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = RustCordColors.TextMuted)
                            }
                        }
                    }
                }

                // Composer bar
                if (state.selectedChannel != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(RustCordColors.SidebarBg)
                            .navigationBarsPadding()
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }) {
                            Icon(
                                Icons.Rounded.AttachFile,
                                contentDescription = "Attach file",
                                tint = RustCordColors.TextSecondary
                            )
                        }

                        OutlinedTextField(
                            value = composerText,
                            onValueChange = {
                                composerText = it
                                viewModel.onComposerTextChanged(it)
                            },
                            placeholder = {
                                Text(
                                    "Message ${state.selectedChannel.displayName}",
                                    color = RustCordColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showEmojiBar = !showEmojiBar }) {
                                    Icon(
                                        Icons.Rounded.Mood,
                                        contentDescription = "Quick emoji",
                                        tint = if (showEmojiBar) RustCordColors.Blurple else RustCordColors.TextMuted
                                    )
                                }
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = RustCordColors.InputBg,
                                unfocusedContainerColor = RustCordColors.InputBg,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(Modifier.width(6.dp))

                        FilledIconButton(
                            onClick = {
                                val toSend = composerText
                                composerText = ""
                                showEmojiBar = false
                                viewModel.sendMessage(toSend)
                            },
                            enabled = composerText.isNotBlank() && !state.isSending,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = RustCordColors.Blurple,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = "Send")
                        }
                    }
                }
            }
        }
    }

    // Message Action Bottom Sheet
    selectedMessageForMenu?.let { msg ->
        val isMine = msg.author.id == state.currentUser?.id
        ModalBottomSheet(
            onDismissRequest = { selectedMessageForMenu = null },
            containerColor = RustCordColors.SidebarBg
        ) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    listOf("👍", "❤️", "😂", "🔥", "😮", "😢").forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = RustCordColors.InputBg,
                            modifier = Modifier
                                .size(44.dp)
                                .clickable {
                                    viewModel.toggleReaction(msg, emoji, false)
                                    selectedMessageForMenu = null
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
                HorizontalDivider(color = RustCordColors.Divider, modifier = Modifier.padding(vertical = 8.dp))
                SheetActionRow(Icons.Rounded.Reply, "Reply") {
                    viewModel.startReply(msg)
                    selectedMessageForMenu = null
                }
                SheetActionRow(Icons.Rounded.ContentCopy, "Copy Text") {
                    clipboard.setText(AnnotatedString(msg.content))
                    selectedMessageForMenu = null
                }
                if (isMine) {
                    SheetActionRow(Icons.Rounded.Edit, "Edit Message") {
                        viewModel.startEdit(msg)
                        selectedMessageForMenu = null
                    }
                    SheetActionRow(Icons.Rounded.Delete, "Delete Message", tint = RustCordColors.Dnd) {
                        viewModel.deleteMessage(msg)
                        selectedMessageForMenu = null
                    }
                }
            }
        }
    }

    // Pinned messages sheet
    if (state.showPinsSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.closePinnedMessages() },
            containerColor = RustCordColors.SidebarBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 520.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    "Pinned Messages",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = RustCordColors.TextPrimary
                )
                Spacer(Modifier.height(12.dp))
                if (state.pinnedMessages.isEmpty()) {
                    Text("No pinned messages in this channel.", color = RustCordColors.TextMuted)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.pinnedMessages, key = { it.id }) { pin ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = RustCordColors.ChatBg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        pin.author.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RustCordColors.TextPrimary,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        pin.content.ifBlank { "[Attachment / Embed]" },
                                        color = RustCordColors.TextSecondary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Server Search Sheet
    if (state.showSearchSheet) {
        var searchQuery by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { viewModel.closeSearchSheet() },
            containerColor = RustCordColors.SidebarBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 560.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search messages in server…") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = { viewModel.searchMessages(searchQuery) },
                        enabled = searchQuery.isNotBlank() && !state.isSearching,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = RustCordColors.Blurple)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Run search", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(12.dp))
                when {
                    state.isSearching -> {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = RustCordColors.Blurple)
                        }
                    }
                    state.searchResults.isEmpty() -> {
                        Text("Enter a keyword to search this server.", color = RustCordColors.TextMuted, fontSize = 13.sp)
                    }
                    else -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.searchResults, key = { it.id }) { hit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = RustCordColors.ChatBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                hit.author.displayName,
                                                fontWeight = FontWeight.SemiBold,
                                                color = RustCordColors.TextPrimary,
                                                fontSize = 13.sp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                formatLocalTimestamp(hit.timestamp),
                                                color = RustCordColors.TextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Text(
                                            hit.content.ifBlank { "[Attachment / Embed]" },
                                            color = RustCordColors.TextSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // Image Lightbox
    lightboxImageUrl?.let { url ->
        Dialog(onDismissRequest = { lightboxImageUrl = null }) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RustCordColors.RailBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "Full image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .clickable { lightboxImageUrl = null }
                )
            }
        }
    }

    // Settings Dialog
    if (showSettingsDialog) {
        var customStatusInput by remember { mutableStateOf(state.customStatusText) }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            containerColor = RustCordColors.SidebarBg,
            title = { Text("RustCord Settings", color = RustCordColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Status", color = RustCordColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("online" to "Online", "idle" to "Idle", "dnd" to "DND", "invisible" to "Invis").forEach { (key, label) ->
                            FilterChip(
                                selected = state.presenceStatus == key,
                                onClick = { viewModel.setPresence(key, customStatusInput) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customStatusInput,
                        onValueChange = { customStatusInput = it },
                        label = { Text("Custom Status") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Compact Message Mode", color = RustCordColors.TextPrimary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = state.compactMode,
                            onCheckedChange = { viewModel.setCompactMode(it) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setPresence(state.presenceStatus, customStatusInput)
                        showSettingsDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showSettingsDialog = false
                        viewModel.logout()
                    }
                ) {
                    Text("Sign Out", color = RustCordColors.Dnd)
                }
            }
        )
    }
}

@Composable
private fun DiscordDrawerContent(
    state: RustCordUiState,
    onSelectDms: () -> Unit,
    onSelectGuild: (String) -> Unit,
    onToggleCategory: (String) -> Unit,
    onSelectChannel: (DiscordChannel) -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        Row(modifier = Modifier.weight(1f)) {
            // Left Server Rail with active pill indicator
            LazyColumn(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                modifier = Modifier
                    .width(72.dp)
                    .fillMaxHeight()
                    .background(RustCordColors.RailBg)
            ) {
                item {
                    val selected = state.selectedGuildId == null
                    ServerRailItem(selected = selected, onClick = onSelectDms) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Forum, contentDescription = "Direct Messages", tint = Color.White)
                        }
                    }
                }
                item {
                    HorizontalDivider(
                        color = RustCordColors.Divider,
                        modifier = Modifier.width(32.dp)
                    )
                }
                items(state.guilds, key = { it.id }) { guild ->
                    val selected = state.selectedGuildId == guild.id
                    ServerRailItem(selected = selected, onClick = { onSelectGuild(guild.id) }) {
                        if (guild.iconUrl != null) {
                            AsyncImage(
                                model = guild.iconUrl,
                                contentDescription = guild.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = guild.initials,
                                    color = RustCordColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // Right Channel List
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(RustCordColors.SidebarBg)
            ) {
                val headerTitle = state.selectedGuildId?.let { gid ->
                    state.guilds.firstOrNull { it.id == gid }?.name
                } ?: "Direct Messages"

                Text(
                    text = headerTitle,
                    color = RustCordColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                )
                HorizontalDivider(color = RustCordColors.Divider)

                if (state.loadingGuildId != null && state.loadingGuildId == state.selectedGuildId) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = RustCordColors.Blurple,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                } else {
                    val visibleChannels = remember(state.activeChannels, state.collapsedCategoryIds, state.selectedChannel?.id) {
                        state.activeChannels.filter { ch ->
                            if (ch.isCategory) true
                            else if (ch.parentId == null) true
                            else ch.parentId !in state.collapsedCategoryIds || ch.id == state.selectedChannel?.id
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visibleChannels, key = { it.id }) { ch ->
                            if (ch.isCategory) {
                                val collapsed = ch.id in state.collapsedCategoryIds
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { onToggleCategory(ch.id) }
                                        .padding(start = 4.dp, top = 14.dp, bottom = 4.dp, end = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (collapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = RustCordColors.TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = ch.displayName.uppercase(),
                                        color = RustCordColors.TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                val selected = state.selectedChannel?.id == ch.id
                                val unread = ch.id in state.unreadChannelIds
                                val isDm = ch.type == 1 || ch.type == 3
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) RustCordColors.InputBg else Color.Transparent)
                                        .clickable(enabled = ch.isTextLike) { onSelectChannel(ch) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    if (isDm) {
                                        UserAvatar(ch.recipients.firstOrNull(), size = 28)
                                    } else {
                                        Icon(
                                            imageVector = when {
                                                ch.isVoice -> Icons.Rounded.VolumeUp
                                                ch.type == 5 -> Icons.Rounded.Campaign
                                                else -> Icons.Rounded.Tag
                                            },
                                            contentDescription = null,
                                            tint = if (selected || unread) RustCordColors.TextPrimary else RustCordColors.TextMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = ch.displayName,
                                        color = when {
                                            selected || unread -> RustCordColors.TextPrimary
                                            ch.isVoice -> RustCordColors.TextMuted
                                            else -> RustCordColors.TextSecondary
                                        },
                                        fontWeight = if (selected || unread) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (unread && !selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(Color.White)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom User Bar
        Surface(color = RustCordColors.ElevatedBg, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Box {
                    UserAvatar(state.currentUser, size = 36)
                    val dotColor = when (state.presenceStatus) {
                        "online" -> RustCordColors.Online
                        "idle" -> RustCordColors.Idle
                        "dnd" -> RustCordColors.Dnd
                        else -> RustCordColors.Offline
                    }
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .align(Alignment.BottomEnd)
                            .clip(CircleShape)
                            .background(RustCordColors.ElevatedBg)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentUser?.displayName ?: "User",
                        color = RustCordColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.customStatusText.ifBlank {
                            state.presenceStatus.replaceFirstChar { it.uppercase() }
                        },
                        color = RustCordColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = RustCordColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun ServerRailItem(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(if (selected) 36.dp else 0.dp)
                .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                .background(Color.White)
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(if (selected) 14.dp else 24.dp),
            color = if (selected) RustCordColors.Blurple else RustCordColors.ChatBg,
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onClick)
        ) {
            content()
        }
    }
}

@Composable
private fun MessageFeed(
    channelId: String,
    messages: List<DiscordMessage>,
    compactMode: Boolean,
    isLoadingOlder: Boolean,
    onLoadOlder: () -> Unit,
    onLongPressMessage: (DiscordMessage) -> Unit,
    onToggleReaction: (DiscordMessage, DiscordReaction) -> Unit,
    onImageClick: (String) -> Unit
) {
    val listState = rememberLazyListState()

    // Instant jump to bottom when switching channels
    LaunchedEffect(channelId, messages.isNotEmpty()) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.size)
        }
    }

    // Smooth scroll when a new message arrives at the end
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty() && listState.firstVisibleItemIndex >= (messages.size - 12).coerceAtLeast(0)) {
            listState.animateScrollToItem(messages.size)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "load_older") {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            ) {
                if (isLoadingOlder) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else if (messages.size >= 25) {
                    TextButton(onClick = onLoadOlder) {
                        Text("Load older messages", color = RustCordColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
            val prev = messages.getOrNull(index - 1)
            val prevDate = prev?.let { formatDateDivider(it.timestamp) }
            val currDate = formatDateDivider(msg.timestamp)
            val showDateDivider = currDate.isNotEmpty() && currDate != prevDate
            val grouped = !showDateDivider && prev != null && prev.author.id == msg.author.id && msg.referencedMessage == null

            if (showDateDivider) {
                DateDivider(currDate)
            }
            MessageRow(
                message = msg,
                grouped = grouped,
                compactMode = compactMode,
                onLongPress = { onLongPressMessage(msg) },
                onToggleReaction = { onToggleReaction(msg, it) },
                onImageClick = onImageClick
            )
        }
    }
}

@Composable
private fun DateDivider(dateText: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        HorizontalDivider(color = RustCordColors.Divider, modifier = Modifier.weight(1f))
        Text(
            text = dateText,
            color = RustCordColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        HorizontalDivider(color = RustCordColors.Divider, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: DiscordMessage,
    grouped: Boolean,
    compactMode: Boolean,
    onLongPress: () -> Unit,
    onToggleReaction: (DiscordReaction) -> Unit,
    onImageClick: (String) -> Unit
) {
    val topPad = if (grouped) 2.dp else if (compactMode) 6.dp else 10.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
            .padding(start = 14.dp, end = 14.dp, top = topPad, bottom = 2.dp)
    ) {
        message.referencedMessage?.let { ref ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 24.dp, bottom = 3.dp)
            ) {
                Icon(
                    Icons.Rounded.Reply,
                    contentDescription = null,
                    tint = RustCordColors.TextMuted,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${ref.authorName}: ${ref.content.ifBlank { "[Attachment]" }}",
                    color = RustCordColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(verticalAlignment = Alignment.Top) {
            if (!compactMode) {
                if (!grouped) {
                    UserAvatar(message.author, size = 38)
                } else {
                    Spacer(Modifier.width(38.dp))
                }
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                if (!grouped) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = message.author.displayName,
                            color = RustCordColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        if (message.author.bot) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = RustCordColors.Blurple
                            ) {
                                Text(
                                    "APP",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatLocalTimestamp(message.timestamp),
                            color = RustCordColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                if (message.content.isNotBlank()) {
                    val annotated = remember(message.content, message.editedTimestamp) {
                        buildDiscordMarkdown(message.content, message.editedTimestamp != null)
                    }
                    Text(
                        text = annotated,
                        color = RustCordColors.TextPrimary,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp
                    )
                }

                message.attachments.forEach { att ->
                    Spacer(Modifier.height(6.dp))
                    if (att.isImage) {
                        AsyncImage(
                            model = att.url,
                            contentDescription = att.filename,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth(0.84f)
                                .heightIn(min = 100.dp, max = 250.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onImageClick(att.url) }
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = RustCordColors.SidebarBg,
                            modifier = Modifier.fillMaxWidth(0.85f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = RustCordColors.Blurple)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = att.filename,
                                    color = RustCordColors.TextPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                message.embeds.forEach { emb ->
                    Spacer(Modifier.height(6.dp))
                    val accent = emb.color?.let { Color(0xFF000000.toInt() or it) } ?: RustCordColors.Blurple
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = RustCordColors.SidebarBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(accent)
                            )
                            Column(modifier = Modifier.padding(10.dp)) {
                                emb.title?.let {
                                    Text(it, color = RustCordColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                emb.description?.let {
                                    Text(it, color = RustCordColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                                emb.imageUrl?.let { imgUrl ->
                                    Spacer(Modifier.height(6.dp))
                                    AsyncImage(
                                        model = imgUrl,
                                        contentDescription = "Embed image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 180.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onImageClick(imgUrl) }
                                    )
                                }
                                emb.footerText?.let {
                                    Text(it, color = RustCordColors.TextMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                }

                if (message.reactions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(message.reactions) { r ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (r.me) RustCordColors.Blurple.copy(alpha = 0.28f) else RustCordColors.SidebarBg,
                                modifier = Modifier.clickable { onToggleReaction(r) }
                            ) {
                                Text(
                                    text = "${r.emojiName} ${r.count}",
                                    color = if (r.me) Color.White else RustCordColors.TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserAvatar(user: DiscordUser?, size: Int) {
    Surface(
        shape = CircleShape,
        color = RustCordColors.Blurple,
        modifier = Modifier.size(size.dp)
    ) {
        if (user?.avatarUrl != null) {
            AsyncImage(
                model = user.avatarUrl,
                contentDescription = user.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = user?.displayName?.firstOrNull()?.uppercase() ?: "?",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size / 2.4f).sp
                )
            }
        }
    }
}

@Composable
private fun ConnectionDot(status: ConnectionStatus) {
    val color = when (status) {
        ConnectionStatus.CONNECTED -> RustCordColors.Online
        ConnectionStatus.CONNECTING, ConnectionStatus.RECONNECTING -> RustCordColors.Idle
        ConnectionStatus.AUTH_FAILED -> RustCordColors.Dnd
        ConnectionStatus.DISCONNECTED -> RustCordColors.Offline
    }
    Box(
        modifier = Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun EmptyChannelState(onOpenDrawer: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(24.dp)
    ) {
        Text("No channel selected", color = RustCordColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Open the drawer to pick a server or direct message.", color = RustCordColors.TextMuted, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpenDrawer, colors = ButtonDefaults.buttonColors(containerColor = RustCordColors.Blurple)) {
            Text("Browse Channels")
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = RustCordColors.TextPrimary,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(14.dp))
        Text(label, color = tint, fontSize = 15.sp)
    }
}
