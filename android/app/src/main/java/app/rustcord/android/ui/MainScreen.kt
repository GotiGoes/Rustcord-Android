package app.rustcord.android.ui

import android.Manifest
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onOpenSettings: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val channelDrafts = remember { mutableStateMapOf<String, String>() }
    var composerText by remember { mutableStateOf("") }
    var showEmojiBar by remember { mutableStateOf(false) }
    var selectedMessageForMenu by remember { mutableStateOf<DiscordMessage?>(null) }
    var lightboxImageUrl by remember { mutableStateOf<String?>(null) }
    var activeVideo by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(state.selectedChannel?.id) {
        val cid = state.selectedChannel?.id
        composerText = if (cid != null) channelDrafts[cid].orEmpty() else ""
    }

    LaunchedEffect(state.editingMessage?.id) {
        val editing = state.editingMessage
        composerText = if (editing != null) {
            editing.content
        } else {
            val cid = state.selectedChannel?.id
            if (cid != null) channelDrafts[cid].orEmpty() else ""
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (state.editingMessage != null) {
            viewModel.reportError("Finish or cancel editing before attaching a file.")
            return@rememberLauncherForActivityResult
        }
        val captionToSend = composerText.trim()
        scope.launch {
            val maxBytes = 25L * 1024L * 1024L
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = context.contentResolver
                    val mime = cr.getType(uri) ?: "application/octet-stream"
                    var fileName = "attachment"
                    var reportedSize = -1L
                    cr.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (cursor.moveToFirst()) {
                            if (nameIdx >= 0) fileName = cursor.getString(nameIdx) ?: fileName
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                    if (reportedSize > maxBytes) {
                        error("File is too large (max 25 MB).")
                    }
                    val input = cr.openInputStream(uri) ?: error("Unable to open selected file.")
                    val bytes = input.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val n = stream.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxBytes) {
                                error("File is too large (max 25 MB).")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    if (bytes.isEmpty()) error("Selected file is empty.")
                    Triple(fileName, bytes, mime)
                }
            }
            loaded
                .onSuccess { (fileName, bytes, mime) ->
                    viewModel.sendAttachment(fileName, bytes, mime, captionToSend) { sentChannelId ->
                        channelDrafts.remove(sentChannelId)
                        if (state.selectedChannel?.id == sentChannelId) {
                            composerText = ""
                        }
                    }
                }
                .onFailure { err ->
                    viewModel.reportError(err.message ?: "Failed to read attachment.")
                }
        }
    }

    var pendingVoiceChannel by remember { mutableStateOf<DiscordChannel?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingVoiceChannel?.let { ch ->
            viewModel.joinVoiceChannel(ch)
            pendingVoiceChannel = null
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = LocalRustCordPalette.current.sidebarBg,
                modifier = Modifier.width(324.dp)
            ) {
                DiscordDrawerContent(
                    state = state,
                    onSelectDms = { viewModel.selectDirectMessages() },
                    onSelectGuild = { viewModel.selectGuild(it) },
                    onToggleCategory = { viewModel.toggleCategoryCollapse(it) },
                    onSelectChannel = { ch ->
                        if (ch.isVoice) {
                            pendingVoiceChannel = ch
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.selectChannel(ch)
                        }
                        scope.launch { drawerState.close() }
                    },
                    onOpenVoiceRoom = {
                        scope.launch { drawerState.close() }
                        viewModel.openVoiceSheet()
                    },
                    onToggleVoiceMute = { viewModel.toggleVoiceMute() },
                    onToggleVoiceDeaf = { viewModel.toggleVoiceDeaf() },
                    onLeaveVoice = { viewModel.leaveVoiceChannel() },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    }
                )
            }
        }
    ) {
        Scaffold(
            containerColor = LocalRustCordPalette.current.chatBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = LocalRustCordPalette.current.sidebarBg,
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
                            IconButton(onClick = { viewModel.openMembersSheet() }) {
                                Icon(Icons.Rounded.Group, contentDescription = "Members")
                            }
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

                AnimatedVisibility(visible = state.activeVoiceChannel != null) {
                    VoiceConnectedBanner(
                        state = state,
                        onOpenVoiceRoom = { viewModel.openVoiceSheet() },
                        onToggleMute = { viewModel.toggleVoiceMute() },
                        onToggleDeaf = { viewModel.toggleVoiceDeaf() },
                        onDisconnect = { viewModel.leaveVoiceChannel() }
                    )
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
                            val userLookup = remember(state.messages, state.dmChannels, state.currentUser) {
                                buildMap {
                                    state.currentUser?.let { put(it.id, it.displayName) }
                                    state.messages.forEach { put(it.author.id, it.author.displayName) }
                                    state.dmChannels.forEach { dm ->
                                        dm.recipients.forEach { put(it.id, it.displayName) }
                                    }
                                }
                            }
                            val channelLookup = remember(state.activeChannels) {
                                state.activeChannels.associate { it.id to it.displayName }
                            }
                            MessageFeed(
                                channel = state.selectedChannel,
                                messages = state.messages,
                                userLookup = userLookup,
                                channelLookup = channelLookup,
                                compactMode = state.compactMode,
                                fontScale = state.fontScale,
                                showMediaPreviews = state.showMediaPreviews,
                                isLoadingOlder = state.isLoadingOlder,
                                onLoadOlder = { viewModel.loadOlderMessages() },
                                onLongPressMessage = { selectedMessageForMenu = it },
                                onToggleReaction = { msg, reaction ->
                                    viewModel.toggleReaction(msg, reaction.apiKey, reaction.me)
                                },
                                onImageClick = { lightboxImageUrl = it },
                                onVideoClick = { url, name -> activeVideo = url to name },
                                onUserClick = { viewModel.inspectUser(it) }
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
                    Surface(color = LocalRustCordPalette.current.elevatedBg, modifier = Modifier.fillMaxWidth()) {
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
                        color = LocalRustCordPalette.current.elevatedBg,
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
                                    val wasEditing = state.editingMessage != null
                                    viewModel.cancelComposerMode()
                                    if (wasEditing) {
                                        val cid = state.selectedChannel?.id
                                        composerText = if (cid != null) channelDrafts[cid].orEmpty() else ""
                                    }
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
                            .background(LocalRustCordPalette.current.sidebarBg)
                            .navigationBarsPadding()
                            .padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        IconButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            enabled = state.editingMessage == null && !state.isSending
                        ) {
                            Icon(
                                Icons.Rounded.AttachFile,
                                contentDescription = "Attach file",
                                tint = if (state.editingMessage == null) RustCordColors.TextSecondary else RustCordColors.TextMuted.copy(alpha = 0.4f)
                            )
                        }

                        OutlinedTextField(
                            value = composerText,
                            onValueChange = {
                                composerText = it
                                if (state.editingMessage == null) {
                                    channelDrafts[state.selectedChannel.id] = it
                                }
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
                                focusedContainerColor = LocalRustCordPalette.current.inputBg,
                                unfocusedContainerColor = LocalRustCordPalette.current.inputBg,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(Modifier.width(6.dp))

                        FilledIconButton(
                            onClick = {
                                val toSend = composerText
                                val wasEditing = state.editingMessage != null
                                showEmojiBar = false
                                viewModel.sendMessage(toSend) { sentChannelId ->
                                    if (!wasEditing) {
                                        channelDrafts.remove(sentChannelId)
                                    }
                                    if (state.selectedChannel?.id == sentChannelId) {
                                        composerText = if (wasEditing) channelDrafts[sentChannelId].orEmpty() else ""
                                    }
                                }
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
            containerColor = LocalRustCordPalette.current.sidebarBg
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
                            color = LocalRustCordPalette.current.inputBg,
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
                HorizontalDivider(color = LocalRustCordPalette.current.divider, modifier = Modifier.padding(vertical = 8.dp))
                SheetActionRow(Icons.Rounded.Reply, "Reply") {
                    viewModel.startReply(msg)
                    selectedMessageForMenu = null
                }
                SheetActionRow(Icons.Rounded.ContentCopy, "Copy Text") {
                    clipboard.setText(AnnotatedString(msg.content))
                    selectedMessageForMenu = null
                }
                SheetActionRow(
                    Icons.Rounded.PushPin,
                    if (msg.pinned) "Unpin Message" else "Pin Message"
                ) {
                    viewModel.togglePinMessage(msg)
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
            containerColor = LocalRustCordPalette.current.sidebarBg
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
                                color = LocalRustCordPalette.current.chatBg,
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
            containerColor = LocalRustCordPalette.current.sidebarBg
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
                    !state.searchError.isNullOrBlank() -> {
                        Text(state.searchError, color = Color(0xFFF5D08A), fontSize = 13.sp)
                    }
                    state.searchResults.isEmpty() -> {
                        Text("Enter a keyword to search this server.", color = RustCordColors.TextMuted, fontSize = 13.sp)
                    }
                    else -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.searchResults, key = { it.id }) { hit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LocalRustCordPalette.current.chatBg,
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
                color = LocalRustCordPalette.current.railBg,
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

    if (state.showVoiceSheet && state.activeVoiceChannel != null) {
        VoiceRoomSheet(
            state = state,
            onDismiss = { viewModel.closeVoiceSheet() },
            onToggleMute = { viewModel.toggleVoiceMute() },
            onToggleDeaf = { viewModel.toggleVoiceDeaf() },
            onDisconnect = { viewModel.leaveVoiceChannel() }
        )
    }

    state.inspectedUser?.let { profileUser ->
        UserProfileSheet(
            user = profileUser,
            isSelf = profileUser.id == state.currentUser?.id,
            onDismiss = { viewModel.closeUserProfile() },
            onMessageUser = { viewModel.startDmWithUser(it) }
        )
    }

    if (state.showMembersSheet && state.selectedChannel != null) {
        val activeMembers = remember(state.messages, state.selectedChannel) {
            val map = LinkedHashMap<String, DiscordUser>()
            state.selectedChannel.recipients.forEach { map[it.id] = it }
            state.messages.forEach { map[it.author.id] = it.author }
            map.values.toList()
        }
        ChannelMembersSheet(
            channel = state.selectedChannel,
            members = activeMembers,
            onDismiss = { viewModel.closeMembersSheet() },
            onSelectUser = { u ->
                viewModel.closeMembersSheet()
                viewModel.inspectUser(u)
            }
        )
    }

    // Native ExoPlayer Video Dialog
    activeVideo?.let { (videoUrl, videoName) ->
        VideoPlayerDialog(
            url = videoUrl,
            filename = videoName,
            autoPlay = state.autoPlayVideos,
            onDismiss = { activeVideo = null }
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
    onOpenVoiceRoom: () -> Unit,
    onToggleVoiceMute: () -> Unit,
    onToggleVoiceDeaf: () -> Unit,
    onLeaveVoice: () -> Unit,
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
                    .background(LocalRustCordPalette.current.railBg)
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
                        color = LocalRustCordPalette.current.divider,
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
                    .background(LocalRustCordPalette.current.sidebarBg)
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
                HorizontalDivider(color = LocalRustCordPalette.current.divider)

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
                                        .background(if (selected) LocalRustCordPalette.current.inputBg else Color.Transparent)
                                        .clickable(enabled = ch.isTextLike || ch.isVoice) { onSelectChannel(ch) }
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
                                    val voiceCount = state.voiceParticipants[ch.id]?.size ?: 0
                                    if (ch.isVoice && voiceCount > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = LocalRustCordPalette.current.online.copy(alpha = 0.22f)
                                        ) {
                                            Text(
                                                text = "$voiceCount",
                                                color = LocalRustCordPalette.current.online,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    } else if (unread && !selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(Color.White)
                                        )
                                    }
                                }
                                // Show connected voice participants nested under voice channels
                                if (ch.isVoice) {
                                    state.voiceParticipants[ch.id].orEmpty().forEach { vp ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 32.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (vp.speaking) LocalRustCordPalette.current.online
                                                        else LocalRustCordPalette.current.textMuted
                                                    )
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = vp.displayName,
                                                color = LocalRustCordPalette.current.textSecondary,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (vp.selfMute) {
                                                Icon(Icons.Rounded.MicOff, contentDescription = null, tint = LocalRustCordPalette.current.dnd, modifier = Modifier.size(13.dp))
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

        if (state.activeVoiceChannel != null) {
            HorizontalDivider(color = LocalRustCordPalette.current.divider)
            VoiceConnectedBanner(
                state = state,
                onOpenVoiceRoom = onOpenVoiceRoom,
                onToggleMute = onToggleVoiceMute,
                onToggleDeaf = onToggleVoiceDeaf,
                onDisconnect = onLeaveVoice
            )
        }

        // Bottom User Bar
        Surface(color = LocalRustCordPalette.current.elevatedBg, modifier = Modifier.fillMaxWidth()) {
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
                            .background(LocalRustCordPalette.current.elevatedBg)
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
            color = if (selected) RustCordColors.Blurple else LocalRustCordPalette.current.chatBg,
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
    channel: DiscordChannel,
    messages: List<DiscordMessage>,
    userLookup: Map<String, String>,
    channelLookup: Map<String, String>,
    compactMode: Boolean,
    fontScale: Float,
    showMediaPreviews: Boolean,
    isLoadingOlder: Boolean,
    onLoadOlder: () -> Unit,
    onLongPressMessage: (DiscordMessage) -> Unit,
    onToggleReaction: (DiscordMessage, DiscordReaction) -> Unit,
    onImageClick: (String) -> Unit,
    onVideoClick: (String, String) -> Unit,
    onUserClick: (DiscordUser) -> Unit
) {
    val channelId = channel.id
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showJumpToBottom by remember(messages.size) {
        derivedStateOf {
            messages.size > 8 && listState.firstVisibleItemIndex < (messages.size - 8).coerceAtLeast(0)
        }
    }

    var prevSize by remember(channelId) { mutableIntStateOf(0) }
    var prevFirstId by remember(channelId) { mutableStateOf<String?>(null) }
    var prevLastId by remember(channelId) { mutableStateOf<String?>(null) }

    // Preserve scroll position when older messages are prepended, jump to bottom on initial load
    LaunchedEffect(channelId, messages.size, messages.firstOrNull()?.id, messages.lastOrNull()?.id) {
        val currFirst = messages.firstOrNull()?.id
        val currLast = messages.lastOrNull()?.id
        when {
            messages.isEmpty() -> {}
            prevSize == 0 -> {
                listState.scrollToItem(messages.size)
            }
            messages.size > prevSize && currFirst != prevFirstId && currLast == prevLastId -> {
                val prepended = messages.size - prevSize
                listState.scrollToItem(
                    index = listState.firstVisibleItemIndex + prepended,
                    scrollOffset = listState.firstVisibleItemScrollOffset
                )
            }
            currLast != prevLastId && listState.firstVisibleItemIndex >= (prevSize - 12).coerceAtLeast(0) -> {
                listState.animateScrollToItem(messages.size)
            }
        }
        prevSize = messages.size
        prevFirstId = currFirst
        prevLastId = currLast
    }

    Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "load_older") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (isLoadingOlder) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else if (messages.size >= 25) {
                    TextButton(onClick = onLoadOlder) {
                        Text("Load older messages", color = RustCordColors.TextSecondary, fontSize = 12.sp)
                    }
                } else {
                    Surface(
                        shape = CircleShape,
                        color = LocalRustCordPalette.current.inputBg,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (channel.type == 1 || channel.type == 3) Icons.Rounded.Person else Icons.Rounded.Tag,
                                contentDescription = null,
                                tint = LocalRustCordPalette.current.textPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Welcome to ${if (channel.type == 1 || channel.type == 3) channel.displayName else "#${channel.displayName}"}",
                        color = LocalRustCordPalette.current.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    channel.topic?.takeIf { it.isNotBlank() }?.let { t ->
                        Text(
                            text = t,
                            color = RustCordColors.TextMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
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
                userLookup = userLookup,
                channelLookup = channelLookup,
                compactMode = compactMode,
                fontScale = fontScale,
                showMediaPreviews = showMediaPreviews,
                onLongPress = { onLongPressMessage(msg) },
                onToggleReaction = { onToggleReaction(msg, it) },
                onImageClick = onImageClick,
                onVideoClick = onVideoClick,
                onUserClick = onUserClick
            )
        }
    }
        if (showJumpToBottom) {
            SmallFloatingActionButton(
                onClick = { scope.launch { listState.animateScrollToItem(messages.size) } },
                containerColor = LocalRustCordPalette.current.sidebarBg,
                contentColor = LocalRustCordPalette.current.textPrimary,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
            ) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Jump to latest")
            }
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
        HorizontalDivider(color = LocalRustCordPalette.current.divider, modifier = Modifier.weight(1f))
        Text(
            text = dateText,
            color = RustCordColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        HorizontalDivider(color = LocalRustCordPalette.current.divider, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    message: DiscordMessage,
    grouped: Boolean,
    userLookup: Map<String, String>,
    channelLookup: Map<String, String>,
    compactMode: Boolean,
    fontScale: Float,
    showMediaPreviews: Boolean,
    onLongPress: () -> Unit,
    onToggleReaction: (DiscordReaction) -> Unit,
    onImageClick: (String) -> Unit,
    onVideoClick: (String, String) -> Unit,
    onUserClick: (DiscordUser) -> Unit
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
                    Box(modifier = Modifier.clickable { onUserClick(message.author) }) { UserAvatar(message.author, size = 38) }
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
                            fontSize = 14.sp,
                            modifier = Modifier.clickable { onUserClick(message.author) }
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
                    val annotated = remember(message.content, message.editedTimestamp, userLookup, channelLookup) {
                        buildDiscordMarkdown(message.content, message.editedTimestamp != null, userLookup, channelLookup)
                    }
                    Text(
                        text = annotated,
                        color = LocalRustCordPalette.current.textPrimary,
                        fontSize = (14.5f * fontScale).sp,
                        lineHeight = (20f * fontScale).sp
                    )
                }

                message.attachments.forEach { att ->
                    Spacer(Modifier.height(6.dp))
                    when {
                        att.isImage && showMediaPreviews -> {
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
                        }
                        att.isVideo -> {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LocalRustCordPalette.current.sidebarBg,
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .clickable { onVideoClick(att.url, att.filename) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = LocalRustCordPalette.current.blurple,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play video", tint = Color.White)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.filename,
                                            color = LocalRustCordPalette.current.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Video • ${att.formattedSize} • Tap to play",
                                            color = LocalRustCordPalette.current.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                        att.isAudio && showMediaPreviews -> {
                            InlineAudioPlayer(
                                url = att.url,
                                filename = att.filename,
                                sizeLabel = att.formattedSize
                            )
                        }
                        else -> {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = LocalRustCordPalette.current.sidebarBg,
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .clickable {
                                        if (att.isImage) onImageClick(att.url)
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = LocalRustCordPalette.current.blurple)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.filename,
                                            color = LocalRustCordPalette.current.textPrimary,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = att.formattedSize,
                                            color = LocalRustCordPalette.current.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                message.embeds.forEach { emb ->
                    Spacer(Modifier.height(6.dp))
                    val accent = emb.color?.let { Color(0xFF000000.toInt() or it) } ?: RustCordColors.Blurple
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = LocalRustCordPalette.current.sidebarBg,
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
                                emb.fields.forEach { field ->
                                    Spacer(Modifier.height(6.dp))
                                    if (field.name.isNotBlank()) {
                                        Text(
                                            text = field.name,
                                            color = LocalRustCordPalette.current.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                    if (field.value.isNotBlank()) {
                                        Text(
                                            text = field.value,
                                            color = RustCordColors.TextSecondary,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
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
                                color = if (r.me) RustCordColors.Blurple.copy(alpha = 0.28f) else LocalRustCordPalette.current.sidebarBg,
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
