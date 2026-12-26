package app.rustcord.android.ui

import androidx.compose.ui.draw.paint
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import app.rustcord.android.MessageTransforms
import androidx.compose.material.icons.rounded.MusicNote

import androidx.compose.material.icons.rounded.Translate

import androidx.compose.material.icons.rounded.Bolt

import androidx.compose.foundation.text.appendInlineContent

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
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
    isInPipMode: Boolean = false,
    onOpenSettings: () -> Unit
) {
    if (isInPipMode && state.activeVoiceChannel != null) {
        PipCallOverlay(
            state = state,
            onAttachCameraPreview = { surface -> viewModel.attachCameraPreviewSurface(surface) }
        )
        return
    }
    state.voiceFullscreenTarget?.let { fsTarget ->
        FullscreenVideoViewer(
            targetKey = fsTarget,
            state = state,
            onAttachCameraPreview = { surface -> viewModel.attachCameraPreviewSurface(surface) },
            onToggleMute = { viewModel.toggleVoiceMute() },
            onFlipCamera = { viewModel.flipVoiceCamera() },
            onClose = { viewModel.openFullscreenVideo(null) }
        )
        return
    }
    val palette = LocalRustCordPalette.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val channelDrafts = viewModel.channelDrafts
    var composerText by remember { mutableStateOf("") }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showFormatBar by remember { mutableStateOf(false) }
    var showComposerEmojiPicker by remember { mutableStateOf(false) }
    var showComposerPlusMenu by remember { mutableStateOf(false) }
    var pendingAttachment by remember { mutableStateOf<PendingAttachmentDraft?>(null) }
    LaunchedEffect(state.pendingSharedPayload) {
        val shared = state.pendingSharedPayload ?: return@LaunchedEffect
        if (shared.bytes != null && shared.filename != null) {
            pendingAttachment = PendingAttachmentDraft(
                filename = shared.filename,
                bytes = shared.bytes,
                mimeType = shared.mimeType ?: "application/octet-stream"
            )
            if (!shared.text.isNullOrBlank()) composerText = shared.text
        } else if (!shared.text.isNullOrBlank()) {
            composerText = if (composerText.isBlank()) shared.text else "$composerText ${shared.text}"
            viewModel.showToast("Shared text ready to send")
        }
        viewModel.consumeSharedPayload()
    }
    var reactionEmojiPickerTarget by remember { mutableStateOf<DiscordMessage?>(null) }
    var threadTargetMessage by remember { mutableStateOf<DiscordMessage?>(null) }
    var reminderTarget by remember { mutableStateOf<DiscordMessage?>(null) }
    var selectedMessageForMenu by remember { mutableStateOf<DiscordMessage?>(null) }
    var rawJsonDialogMessage by remember { mutableStateOf<DiscordMessage?>(null) }
    var messagePendingDelete by remember { mutableStateOf<DiscordMessage?>(null) }
    var lightboxImageUrl by remember { mutableStateOf<String?>(null) }
    var activeVideo by remember { mutableStateOf<Pair<String, String>?>(null) }

    val appendToComposer: (String) -> Unit = { snippet ->
        val next = if (composerText.isEmpty() || composerText.endsWith(" ") || composerText.endsWith("\n")) {
            composerText + snippet
        } else {
            "$composerText $snippet"
        }
        composerText = next
        state.selectedChannel?.id?.let { cid ->
            if (state.editingMessage == null) channelDrafts[cid] = next
        }
    }

    LaunchedEffect(state.channelGuildId) {
        state.channelGuildId?.let { viewModel.loadGuildData(it) }
    }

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
                    pendingAttachment = PendingAttachmentDraft(
                        filename = fileName,
                        bytes = bytes,
                        mimeType = mime
                    )
                }
                .onFailure { err ->
                    viewModel.reportError(err.message ?: "Failed to read attachment.")
                }
        }
    }

    var pendingVoiceChannel by remember { mutableStateOf<DiscordChannel?>(null) }
    val voicePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        pendingVoiceChannel?.let { ch ->
            viewModel.joinVoiceChannel(ch)
            pendingVoiceChannel = null
        }
    }
    val requestVoicePermissionsAndJoin: (DiscordChannel) -> Unit = { ch ->
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) {
            viewModel.joinVoiceChannel(ch)
        } else {
            pendingVoiceChannel = ch
            voicePermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setVoiceOutputRoute(AudioOutputRoute.BLUETOOTH)
        } else {
            viewModel.reportError("Bluetooth permission is required to route voice to a Bluetooth headset.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleVoiceCamera()
        } else {
            viewModel.reportError("Camera permission is required to stream video.")
        }
    }

    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            viewModel.startScreenShare(result.resultCode, data)
        }
    }

    val voiceRecorder = remember(context) { OggOpusRecorder(context) }
    var isRecordingVoiceMsg by remember { mutableStateOf(false) }
    var voiceRecElapsedMs by remember { mutableLongStateOf(0L) }
    var voiceRecLevels by remember { mutableStateOf(List(12) { 0.15f }) }
    var showTopBarMenu by remember { mutableStateOf(false) }
    var showMediaGallery by remember { mutableStateOf(false) }

    DisposableEffect(voiceRecorder) {
        onDispose { voiceRecorder.cancel() }
    }

    LaunchedEffect(isRecordingVoiceMsg) {
        while (isRecordingVoiceMsg) {
            voiceRecElapsedMs = voiceRecorder.elapsedMs()
            val lvl = voiceRecorder.currentLevel.coerceIn(0.12f, 1.0f)
            voiceRecLevels = (voiceRecLevels.drop(1) + lvl)
            kotlinx.coroutines.delay(80L)
        }
    }

    val voiceMsgPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceRecorder.start()
                .onSuccess { isRecordingVoiceMsg = true }
                .onFailure { viewModel.reportError(it.message ?: "Could not start voice recording") }
        } else {
            viewModel.reportError("Microphone permission is required to record voice messages.")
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
                        when {
                            ch.isVoice -> {
                                requestVoicePermissionsAndJoin(ch)
                            }
                            ch.isForum -> {
                                viewModel.openThreadsSheet(ch)
                            }
                            else -> {
                                viewModel.selectChannel(ch)
                            }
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
                    onOpenQuickSwitcher = {
                        scope.launch { drawerState.close() }
                        viewModel.openQuickSwitcher()
                    },
                    onOpenFriends = {
                        scope.launch { drawerState.close() }
                        viewModel.openFriendsSheet()
                    },
                    onJumpFavorite = { fav ->
                        scope.launch { drawerState.close() }
                        when {
                            fav.isVoice -> {
                                val voiceCh = state.guildChannels[fav.guildId]
                                    ?.firstOrNull { it.id == fav.channelId }
                                    ?: DiscordChannel(
                                        id = fav.channelId,
                                        guildId = fav.guildId,
                                        name = fav.name,
                                        type = 2
                                    )
                                requestVoicePermissionsAndJoin(voiceCh)
                            }
                            fav.isForum -> {
                                val forumCh = state.guildChannels[fav.guildId]
                                    ?.firstOrNull { it.id == fav.channelId }
                                    ?: DiscordChannel(
                                        id = fav.channelId,
                                        guildId = fav.guildId,
                                        name = fav.name,
                                        type = 15
                                    )
                                viewModel.openThreadsSheet(forumCh)
                            }
                            else -> {
                                viewModel.jumpToChannelById(fav.channelId, fav.guildId)
                            }
                        }
                    },
                    onToggleFavorite = { ch -> viewModel.toggleFavoriteChannel(ch) },
                    onRemoveFavorite = { cid -> viewModel.removeFavoriteChannel(cid) },
                    onOpenAccountSwitcher = {
                        scope.launch { drawerState.close() }
                        viewModel.openAccountSwitcher()
                    },
                    onOpenProfile = { state.currentUser?.let { viewModel.inspectUser(it) } },
                    onOpenInbox = {
                        scope.launch { drawerState.close() }
                        viewModel.openInboxSheet()
                    },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    },
                    onOpenServerInfo = {
                        scope.launch { drawerState.close() }
                        viewModel.openServerInfoSheet()
                    },
                    onOpenJoinServer = {
                        scope.launch { drawerState.close() }
                        viewModel.openJoinServerDialog()
                    },
                    onToggleFolderExpanded = { viewModel.toggleFolderExpanded(it) },
                    onTogglePinDm = { viewModel.togglePinDm(it) },
                    onLeaveGroup = { id, silent -> viewModel.leaveGroup(id, silent) },
                    onOpenCreateGroupDm = {
                        scope.launch { drawerState.close() }
                        viewModel.openCreateGroupDmSheet()
                    }
                )
            }
        }
    ) {
        val activePalette = LocalRustCordPalette.current
        val chatBackdrop = activePalette.backdropBrush()
        Scaffold(
            containerColor = if (chatBackdrop != null) Color.Transparent else activePalette.chatBg,
            modifier = if (chatBackdrop != null) Modifier.background(chatBackdrop) else Modifier,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = LocalRustCordPalette.current.sidebarBg,
                        titleContentColor = LocalRustCordPalette.current.textPrimary
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Box {
                                Icon(Icons.Rounded.Menu, contentDescription = "Open channels")
                                val unreadMentions = state.mentionCounts.values.sum()
                                if (unreadMentions > 0) {
                                    Text(
                                        if (unreadMentions > 99) "99+" else "$unreadMentions",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 6.dp)
                                            .clip(CircleShape).background(LocalRustCordPalette.current.dnd).padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    },
                    title = {
                        val ch = state.selectedChannel
                        val isDm = ch != null && (ch.type == 1 || ch.type == 3)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = ch != null) { viewModel.openMembersSheet() }
                                .padding(vertical = 4.dp)
                        ) {
                            if (isDm) {
                                Box {
                                    UserAvatar(ch?.recipients?.firstOrNull(), size = 32)
                                    if (ch?.type == 1) {
                                        val dot = when (state.presenceStatuses[ch.recipients.firstOrNull()?.id]) {
                                            "online" -> LocalRustCordPalette.current.online
                                            "idle" -> Color(0xFFF0B232)
                                            "dnd" -> LocalRustCordPalette.current.dnd
                                            else -> LocalRustCordPalette.current.textMuted
                                        }
                                        Box(Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(dot))
                                    }
                                }
                                Spacer(Modifier.width(9.dp))
                            } else if (ch != null) {
                                Icon(
                                    if (ch.type == 5) Icons.Rounded.Campaign else Icons.Rounded.Tag,
                                    contentDescription = null,
                                    tint = LocalRustCordPalette.current.textMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Column(Modifier.weight(1f, fill = false)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = ch?.displayName ?: "RustCord",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (ch != null) {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = LocalRustCordPalette.current.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (state.connectionStatus != ConnectionStatus.CONNECTED) {
                                        Spacer(Modifier.width(4.dp))
                                        ConnectionDot(state.connectionStatus)
                                    }
                                }
                                ch?.topic?.takeIf { it.isNotBlank() }?.let { topic ->
                                    Text(
                                        text = topic,
                                        color = LocalRustCordPalette.current.textMuted,
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.channelGuildId != null) {
                            IconButton(onClick = { viewModel.openSearchSheet() }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search")
                            }
                        } else {
                            IconButton(onClick = { viewModel.openQuickSwitcher() }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Quick Switcher")
                            }
                        }
                        val activeCh = state.selectedChannel
                        if (activeCh != null && (activeCh.type == 1 || activeCh.type == 3)) {
                            IconButton(onClick = { viewModel.startDmCall(activeCh) }) {
                                Icon(Icons.Rounded.Call, contentDescription = "Start Voice Call")
                            }
                        }
                        if (activeCh != null) {
                            IconButton(onClick = { viewModel.openMembersSheet() }) {
                                Icon(Icons.Rounded.Group, contentDescription = "Members")
                            }
                        }
                        Box {
                            val unreadCount = state.unreadChannels.size
                            val hasUnread = state.mentionsInbox.isNotEmpty() || unreadCount > 0
                            IconButton(onClick = { showTopBarMenu = true }) {
                                Box {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                                    if (hasUnread) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .align(Alignment.TopEnd)
                                                .clip(CircleShape)
                                                .background(if (state.mentionsInbox.isNotEmpty()) RustCordColors.Dnd else LocalRustCordPalette.current.blurple)
                                        )
                                    }
                                }
                            }
                            DropdownMenu(
                                expanded = showTopBarMenu,
                                onDismissRequest = { showTopBarMenu = false },
                                modifier = Modifier.background(LocalRustCordPalette.current.sidebarBg)
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.ManageSearch, contentDescription = null) },
                                    text = { Text("Quick Switcher", color = LocalRustCordPalette.current.textPrimary) },
                                    onClick = {
                                        showTopBarMenu = false
                                        viewModel.openQuickSwitcher()
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Inbox, contentDescription = null) },
                                    text = {
                                        val count = state.mentionsInbox.size + unreadCount
                                        Text(
                                            if (count > 0) "Inbox ($count)" else "Inbox",
                                            color = LocalRustCordPalette.current.textPrimary
                                        )
                                    },
                                    onClick = {
                                        showTopBarMenu = false
                                        viewModel.openInboxSheet()
                                    }
                                )
                                if (state.channelGuildId != null) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Event, contentDescription = null) },
                                        text = { Text("Server Events", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showTopBarMenu = false
                                            viewModel.openServerEventsSheet()
                                        }
                                    )
                                    state.selectedChannel?.takeIf { !it.isThread }?.let { ch ->
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Rounded.DynamicFeed, contentDescription = null) },
                                            text = { Text("Threads", color = LocalRustCordPalette.current.textPrimary) },
                                            onClick = {
                                                showTopBarMenu = false
                                                viewModel.openThreadsSheet(ch)
                                            }
                                        )
                                    }
                                }
                                if (state.selectedChannel != null) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.PermMedia, contentDescription = null) },
                                        text = { Text("Media & Videos", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showTopBarMenu = false
                                            showMediaGallery = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                        text = { Text("Pinned Messages", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showTopBarMenu = false
                                            viewModel.openPinnedMessages()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                        text = { Text("Edit Channel", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showTopBarMenu = false
                                            viewModel.openEditChannelSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.ScheduleSend, contentDescription = null) },
                                        text = {
                                            val qCount = state.scheduledMessages.size
                                            Text(
                                                if (qCount > 0) "Scheduled Messages ($qCount)" else "Schedule Message",
                                                color = LocalRustCordPalette.current.textPrimary
                                            )
                                        },
                                        onClick = {
                                            showTopBarMenu = false
                                            viewModel.openScheduleMessageSheet()
                                        }
                                    )
                                    if (RencordRegistry.CHANNEL_EXPORTER in state.enabledPlugins) {
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                            text = { Text("Export Chat (.txt)", color = LocalRustCordPalette.current.textPrimary) },
                                            onClick = {
                                                showTopBarMenu = false
                                                val txt = viewModel.exportCurrentChannelTranscript()
                                                clipboard.setText(AnnotatedString(txt))
                                                viewModel.showToast("Chat transcript copied to clipboard")
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                        text = { Text("Refresh Channel", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showTopBarMenu = false
                                            viewModel.refreshChannel()
                                        }
                                    )
                                }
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
                HorizontalDivider(color = LocalRustCordPalette.current.divider.copy(alpha = 0.6f))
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

                AnimatedVisibility(visible = state.streamerMode) {
                    Surface(
                        color = Color(0xFF593695),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Streamer Mode Enabled • Sensitive info hidden",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { viewModel.setStreamerMode(false) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Text("Disable", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                LaunchedEffect(state.toastBanner) {
                    if (state.toastBanner != null) {
                        kotlinx.coroutines.delay(3500L)
                        viewModel.dismissToastBanner()
                    }
                }
                state.toastBanner?.let { toastMsg ->
                    Surface(
                        color = LocalRustCordPalette.current.blurple.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(toastMsg, color = LocalRustCordPalette.current.textPrimary, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.dismissToastBanner() }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = LocalRustCordPalette.current.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.queuedOutboxMessages.isNotEmpty()) {
                    Surface(
                        color = Color(0x33F0B232),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = Color(0xFFF0B232), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${state.queuedOutboxMessages.size} message(s) queued offline",
                                color = LocalRustCordPalette.current.textPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.retryOutboxMessages() }) {
                                Text("Retry", color = Color(0xFFF0B232), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { viewModel.clearOutboxMessages() }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = LocalRustCordPalette.current.textSecondary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = state.incomingCall != null) {
                    state.incomingCall?.let { call ->
                        IncomingCallBanner(
                            call = call,
                            onAccept = { viewModel.acceptIncomingCall() },
                            onDecline = { viewModel.declineIncomingCall() }
                        )
                    }
                }

                AnimatedVisibility(visible = state.activeVoiceChannel != null) {
                    VoiceConnectedBanner(
                        state = state,
                        onOpenVoiceRoom = { viewModel.openVoiceSheet() },
                        onToggleMute = { viewModel.toggleVoiceMute() },
                        onToggleDeaf = { viewModel.toggleVoiceDeaf() },
                        onDisconnect = { viewModel.leaveVoiceChannel() },
                        onPttPressedChange = { viewModel.setVoicePttPressed(it) }
                    )
                }

                // Message feed
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.selectedChannel == null -> {
                            EmptyChannelState(onOpenDrawer = { scope.launch { drawerState.open() } })
                        }
                        state.isLoadingMessages && state.messages.isEmpty() -> {
                            MessageSkeleton(Modifier.fillMaxSize())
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
                            val channelLookup = remember(state.channelGuildChannels) {
                                state.channelGuildChannels.associate { it.id to it.displayName }
                            }
                            val activeGuildRoles = state.channelGuildId?.let { state.guildRoles[it] }.orEmpty()
                            val activeMemberRoles = state.channelGuildId?.let { state.memberRoleIds[it] }.orEmpty()
                            MessageFeed(
                                channel = state.selectedChannel,
                                currentUserId = state.currentUser?.id,
                                messages = if (RencordRegistry.HIDE_BLOCKED_MESSAGES in state.enabledPlugins) {
                                    val blockedIds = state.relationships.filter { it.isBlocked }.map { it.user.id }.toSet()
                                    state.messages.filterNot { it.author.id in blockedIds }
                                } else state.messages,
                                userLookup = userLookup,
                                channelLookup = channelLookup,
                                guildRoles = activeGuildRoles,
                                staffBadge = { userId, roleIds ->
                                    val ownerId = state.channelGuildId?.let { state.guildDetails[it]?.ownerId }
                                    val perms = activeGuildRoles
                                        .filter { it.id in roleIds || it.id == state.channelGuildId }
                                        .fold(0L) { acc, r -> acc or r.permissions }
                                    val modBits = (1L shl 1) or (1L shl 2) or (1L shl 13) or (1L shl 40)
                                    val tag = when {
                                        userId == ownerId && RencordRegistry.OWNER_CROWN in state.enabledPlugins -> "👑"
                                        RencordRegistry.STAFF_TAG !in state.enabledPlugins -> null
                                        userId == ownerId -> "OWNER"
                                        perms and (1L shl 3) != 0L -> "ADMIN"
                                        perms and modBits != 0L -> "MOD"
                                        else -> null
                                    }
                                    val platforms = state.userPlatforms[userId].orEmpty()
                                        .takeIf { RencordRegistry.PLATFORM_INDICATORS in state.enabledPlugins }
                                        ?.split(",")
                                        ?.mapNotNull { mapOf("desktop" to "🖥", "mobile" to "📱", "web" to "🌐")[it] }
                                        ?.joinToString("")
                                    val left = (state.timeouts["${state.channelGuildId}:$userId"] ?: 0L) - System.currentTimeMillis()
                                    val timeout = if (left > 0 && RencordRegistry.TIMEOUT_DURATION in state.enabledPlugins) {
                                        val mins = (left + 59_999) / 60_000
                                        "⏳" + when {
                                            mins >= 1440 -> "${mins / 1440}d"
                                            mins >= 60 -> "${mins / 60}h"
                                            else -> "${mins}m"
                                        }
                                    } else null
                                    listOfNotNull(tag, platforms, timeout).filter { it.isNotEmpty() }
                                        .joinToString(" ").ifEmpty { null }
                                },
                                memberRoleIds = activeMemberRoles,
                                compactMode = state.compactMode,
                                fontScale = state.fontScale,
                                messageDensity = state.messageDensity,
                                avatarShape = state.avatarShape,
                                use24HourTime = state.use24HourTime,
                                highlightMentions = state.highlightMentions,
                                showEmbeds = state.showEmbeds,
                                showMediaPreviews = state.showMediaPreviews,
                                roleColorMode = state.roleColorMode,
                                enabledPlugins = state.enabledPlugins,
                                deletedMessageIds = state.deletedMessageIds,
                                editHistory = state.editHistory,
                                highlightMessageId = state.highlightMessageId,
                                viewingHistory = state.viewingHistory,
                                onJumpToPresent = { viewModel.refreshChannel() },
                                onJumpToMessage = { id ->
                                    state.selectedChannel?.let { viewModel.jumpToMessage(it.id, it.guildId, id) }
                                },
                                onLoadNewer = { viewModel.loadNewerMessages() },
                                friendNicknames = state.friendNicknames,
                                inviteCache = state.inviteCache,
                                joinedGuildIds = state.guilds.map { it.id }.toSet(),
                                onFetchInvite = { viewModel.fetchInvitePreview(it) },
                                onAcceptInvite = { viewModel.acceptInvite(it) },
                                isLoadingOlder = state.isLoadingOlder,
                                onLoadOlder = { viewModel.loadOlderMessages() },
                                onLongPressMessage = { selectedMessageForMenu = it },
                                onToggleReaction = { msg, reaction ->
                                    viewModel.toggleReaction(msg, reaction.apiKey, reaction.me)
                                },
                                onVotePoll = { msg, answerId, alreadyVoted ->
                                    viewModel.votePoll(msg, answerId, alreadyVoted)
                                },
                                onImageClick = { lightboxImageUrl = it },
                                onVideoClick = { url, name -> activeVideo = url to name },
                                onUserClick = { viewModel.inspectUser(it) },
                                onReplyMessage = { viewModel.startReply(it) },
                                onAddReactionTo = { reactionEmojiPickerTarget = it }
                            )
                        }
                    }
                }

                // Typing indicator
                if (state.showTypingIndicators && state.typingUsers.isNotEmpty()) {
                    val typingGuildRoles = state.channelGuildId?.let { state.guildRoles[it] }.orEmpty()
                    val typingColors = state.typingRoles.mapNotNull { (name, ids) ->
                        typingGuildRoles.firstOrNull { it.id in ids && it.color != 0 }
                            ?.let { name to Color(0xFF000000L or it.color.toLong()) }
                    }.toMap()
                    TypingRow(state.typingUsers.keys.toList(), state.typingAvatars, typingColors)
                }

                // Live @Member and #Channel Mention Autocomplete Tray
                if (state.selectedChannel != null) {
                    val activeToken = remember(composerText) {
                        val lastSpace = composerText.lastIndexOfAny(charArrayOf(' ', '\n'))
                        val word = composerText.substring(lastSpace + 1)
                        if (word.startsWith("@") || word.startsWith("#")) {
                            (lastSpace + 1) to word
                        } else null
                    }
                    if (activeToken != null) {
                        val (tokenStart, word) = activeToken
                        val prefix = word[0]
                        val query = word.substring(1).lowercase()

                        if (prefix == '@') {
                            val mentionUsers = remember(state.messages, state.dmChannels, state.selectedChannel, state.currentUser) {
                                val map = LinkedHashMap<String, DiscordUser>()
                                state.selectedChannel.recipients.forEach { map[it.id] = it }
                                state.messages.asReversed().forEach { map[it.author.id] = it.author }
                                state.dmChannels.forEach { dm -> dm.recipients.forEach { map[it.id] = it } }
                                state.currentUser?.let { map[it.id] = it }
                                map.values.toList()
                            }
                            val matchedUsers = remember(mentionUsers, query) {
                                mentionUsers.filter {
                                    query.isEmpty() ||
                                        it.displayName.lowercase().contains(query) ||
                                        it.username.lowercase().contains(query)
                                }.take(8)
                            }
                            val isServer = state.selectedChannel.guildId != null
                            val showEveryone = isServer && (query.isEmpty() || "everyone".startsWith(query))
                            val showHere = isServer && (query.isEmpty() || "here".startsWith(query))

                            if (matchedUsers.isNotEmpty() || showEveryone || showHere) {
                                Surface(
                                    color = LocalRustCordPalette.current.elevatedBg,
                                    tonalElevation = 4.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Text(
                                            text = "MENTION MEMBERS",
                                            color = LocalRustCordPalette.current.textMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                        )
                                        LazyColumn(modifier = Modifier.heightIn(max = 190.dp)) {
                                            items(matchedUsers, key = { it.id }) { u ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val replaced = composerText.substring(0, tokenStart) + "<@${u.id}> "
                                                            composerText = replaced
                                                            if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = replaced
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                                ) {
                                                    UserAvatar(u, size = 26, avatarShape = state.avatarShape)
                                                    Spacer(Modifier.width(10.dp))
                                                    Text(
                                                        text = u.displayName,
                                                        color = LocalRustCordPalette.current.textPrimary,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = "@${u.username}",
                                                        color = LocalRustCordPalette.current.textMuted,
                                                        fontSize = 11.5.sp
                                                    )
                                                }
                                            }
                                            if (showEveryone) {
                                                item(key = "mention_everyone") {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                val replaced = composerText.substring(0, tokenStart) + "@everyone "
                                                                composerText = replaced
                                                                if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = replaced
                                                            }
                                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Campaign, contentDescription = null, tint = RustCordColors.MentionBar, modifier = Modifier.size(22.dp))
                                                        Spacer(Modifier.width(10.dp))
                                                        Text("@everyone", color = LocalRustCordPalette.current.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                        Text("Notify all members", color = LocalRustCordPalette.current.textMuted, fontSize = 11.sp)
                                                    }
                                                }
                                            }
                                            if (showHere) {
                                                item(key = "mention_here") {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                val replaced = composerText.substring(0, tokenStart) + "@here "
                                                                composerText = replaced
                                                                if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = replaced
                                                            }
                                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = RustCordColors.MentionBar, modifier = Modifier.size(22.dp))
                                                        Spacer(Modifier.width(10.dp))
                                                        Text("@here", color = LocalRustCordPalette.current.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                        Text("Notify online members", color = LocalRustCordPalette.current.textMuted, fontSize = 11.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (prefix == '#' && state.selectedChannel.guildId != null) {
                            val matchedChannels = remember(state.channelGuildChannels, query) {
                                state.channelGuildChannels.filter {
                                    !it.isCategory && (query.isEmpty() || it.displayName.lowercase().contains(query))
                                }.take(8)
                            }
                            if (matchedChannels.isNotEmpty()) {
                                Surface(
                                    color = LocalRustCordPalette.current.elevatedBg,
                                    tonalElevation = 4.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                        Text(
                                            text = "CHANNELS",
                                            color = LocalRustCordPalette.current.textMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                        )
                                        LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                                            items(matchedChannels, key = { it.id }) { chItem ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val replaced = composerText.substring(0, tokenStart) + "<#${chItem.id}> "
                                                            composerText = replaced
                                                            if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = replaced
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                                ) {
                                                    Icon(
                                                        if (chItem.isVoice) Icons.Rounded.VolumeUp else Icons.Rounded.Tag,
                                                        contentDescription = null,
                                                        tint = LocalRustCordPalette.current.textMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(10.dp))
                                                    Text(chItem.displayName, color = LocalRustCordPalette.current.textPrimary, fontSize = 13.5.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Markdown Formatting Bar
                if (showFormatBar && state.selectedChannel != null) {
                    Surface(color = LocalRustCordPalette.current.elevatedBg, modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val formatSnippets = listOf(
                                "Bold" to "**text**",
                                "Italic" to "*text*",
                                "Strike" to "~~text~~",
                                "Code" to "`code`",
                                "Block" to "```\ncode\n```",
                                "Spoiler" to "||spoiler||",
                                "Quote" to "> "
                            )
                            items(formatSnippets) { (label, snippet) ->
                                AssistChip(
                                    onClick = { appendToComposer(snippet) },
                                    label = { Text(label, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }

                // Quick Emoji Bar (recent emojis + full categorized picker button)
                if (showEmojiBar && state.selectedChannel != null) {
                    Surface(color = LocalRustCordPalette.current.elevatedBg, modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item(key = "open_full_emoji_picker") {
                                AssistChip(
                                    onClick = {
                                        showEmojiBar = false
                                        showComposerEmojiPicker = true
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AddReaction, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("All", fontSize = 12.sp) }
                                )
                            }
                            items(state.recentEmojis.ifEmpty { listOf("😂", "🔥", "❤️", "👍", "😭", "💀", "✨", "🎉") }) { em ->
                                val custom = Regex("<(a?):\\w+:(\\d+)>").matchEntire(em)
                                Text(
                                    text = androidx.compose.ui.text.buildAnnotatedString {
                                        if (custom == null) append(em) else appendInlineContent("e", "emoji")
                                    },
                                    inlineContent = if (custom == null) emptyMap() else mapOf(
                                        "e" to androidx.compose.foundation.text.InlineTextContent(
                                            androidx.compose.ui.text.Placeholder(26.sp, 26.sp, androidx.compose.ui.text.PlaceholderVerticalAlign.Center)
                                        ) {
                                            val ext = if (custom.groupValues[1] == "a") "gif" else "png"
                                            AsyncImage(
                                                model = "https://cdn.discordapp.com/emojis/${custom.groupValues[2]}.$ext?size=64",
                                                contentDescription = "Custom emoji",
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    ),
                                    fontSize = 22.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            composerText += em
                                            if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = composerText
                                            viewModel.recordEmojiUsed(em)
                                        }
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
                                color = LocalRustCordPalette.current.textSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.replyingTo != null && state.editingMessage == null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (state.replyPing) LocalRustCordPalette.current.blurple.copy(alpha = 0.25f) else LocalRustCordPalette.current.inputBg,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.toggleReplyPing() }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.AlternateEmail,
                                            contentDescription = "Toggle reply ping",
                                            tint = if (state.replyPing) LocalRustCordPalette.current.blurple else LocalRustCordPalette.current.textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = if (state.replyPing) "ON" else "OFF",
                                            color = if (state.replyPing) LocalRustCordPalette.current.textPrimary else LocalRustCordPalette.current.textMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                            }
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
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = LocalRustCordPalette.current.textMuted)
                            }
                        }
                    }
                }

                if (state.selectedChannel != null && composerText.length >= 1500) {
                    val overLimit = composerText.length > 2000
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(LocalRustCordPalette.current.sidebarBg)
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${composerText.length} / 2000",
                            color = if (overLimit) LocalRustCordPalette.current.dnd else LocalRustCordPalette.current.textMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Phase 6: Slash Command Autocomplete Popup
                val builtInSlashCommands = remember {
                    listOf(
                        SlashCommandItem("builtin_shrug", "shrug", "Append ¯\\_(ツ)_/¯ to your message", "/shrug ", true),
                        SlashCommandItem("builtin_tableflip", "tableflip", "Append (╯°□°)╯︵ ┻━┻", "/tableflip ", true),
                        SlashCommandItem("builtin_unflip", "unflip", "Append ┬─┬ノ( º _ ºノ)", "/unflip ", true),
                        SlashCommandItem("builtin_me", "me", "Send an italicized action message", "/me ", true),
                        SlashCommandItem("builtin_spoiler", "spoiler", "Wrap your message in spoiler tags", "/spoiler ", true),
                        SlashCommandItem("builtin_status", "status", "Set presence (online|idle|dnd|invisible)", "/status online ", true),
                        SlashCommandItem("builtin_thread", "thread", "Create a new thread in this channel", "/thread ", true),
                        SlashCommandItem("builtin_search", "search", "Search messages in this server", "/search ", true),
                        SlashCommandItem("builtin_clear", "clear", "Clear cached messages and refresh", "/clear", true)
                    )
                }
                val slashQuery = if (composerText.startsWith("/") && state.editingMessage == null && !composerText.contains("\n")) {
                    composerText.removePrefix("/").substringBefore(" ").lowercase()
                } else {
                    null
                }
                val matchingSlashCommands = remember(slashQuery, state.channelGuildId, state.guildSlashCommands) {
                    if (slashQuery == null) {
                        emptyList()
                    } else {
                        val serverCmds = state.channelGuildId?.let { state.guildSlashCommands[it] }.orEmpty()
                        (builtInSlashCommands + serverCmds)
                            .filter { it.name.lowercase().startsWith(slashQuery) || it.description.lowercase().contains(slashQuery) }
                    }
                }

                if (matchingSlashCommands.isNotEmpty() && !isRecordingVoiceMsg) {
                    Surface(
                        color = LocalRustCordPalette.current.elevatedBg,
                        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "SLASH COMMANDS",
                                color = LocalRustCordPalette.current.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                            // Bots first, grouped by app; built-ins last.
                            val ordered = matchingSlashCommands.sortedBy { it.isBuiltIn }
                            ordered.forEachIndexed { index, cmd ->
                                if (index == 0 || ordered[index - 1].appName != cmd.appName) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        cmd.appIconUrl?.let {
                                            AsyncImage(model = it, contentDescription = null, modifier = Modifier.size(18.dp).clip(CircleShape))
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(
                                            cmd.appName.ifBlank { "Built-In" },
                                            color = LocalRustCordPalette.current.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            composerText = cmd.usage
                                            state.selectedChannel?.id?.let { cid -> channelDrafts[cid] = cmd.usage }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 7.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = LocalRustCordPalette.current.blurple.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = "/${cmd.name}",
                                            color = LocalRustCordPalette.current.blurple,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = cmd.description,
                                        color = LocalRustCordPalette.current.textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Composer bar / Phase 6 Voice Message Recorder
                if (state.selectedChannel != null) {
                    if (isRecordingVoiceMsg) {
                        val secs = (voiceRecElapsedMs / 1000L).toInt()
                        val timeLabel = String.format("%d:%02d", secs / 60, secs % 60)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalRustCordPalette.current.sidebarBg)
                                .navigationBarsPadding()
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    isRecordingVoiceMsg = false
                                    voiceRecorder.cancel()
                                }
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Cancel recording", tint = LocalRustCordPalette.current.dnd)
                            }
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = LocalRustCordPalette.current.inputBg,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(LocalRustCordPalette.current.dnd)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = timeLabel,
                                        color = LocalRustCordPalette.current.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        voiceRecLevels.forEach { lvl ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height((6 + (lvl * 18f).toInt()).dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(LocalRustCordPalette.current.blurple)
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledIconButton(
                                onClick = {
                                    isRecordingVoiceMsg = false
                                    voiceRecorder.stopAndFinalize()
                                        .onSuccess { rec ->
                                            viewModel.sendVoiceMessage(
                                                oggBytes = rec.oggBytes,
                                                durationSecs = rec.durationSecs,
                                                waveformBase64 = rec.waveformBase64
                                            )
                                        }
                                        .onFailure { err ->
                                            viewModel.reportError(err.message ?: "Voice recording failed")
                                        }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = LocalRustCordPalette.current.blurple,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = "Send voice message")
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalRustCordPalette.current.sidebarBg)
                                .navigationBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Box {
                                FilledIconButton(
                                    onClick = { showComposerPlusMenu = true },
                                    enabled = state.editingMessage == null && !state.isSending,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = LocalRustCordPalette.current.inputBg,
                                        contentColor = LocalRustCordPalette.current.textSecondary
                                    ),
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = "More actions",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showComposerPlusMenu,
                                    onDismissRequest = { showComposerPlusMenu = false },
                                    containerColor = LocalRustCordPalette.current.elevatedBg
                                ) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                                        text = { Text("Attach File / Media", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            filePicker.launch(arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Poll, contentDescription = null) },
                                        text = { Text("Create Poll", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openCreatePollSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                        text = { Text("Stickers", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openStickerPickerSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.ScheduleSend, contentDescription = null) },
                                        text = { Text("Schedule Message", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openScheduleMessageSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null) },
                                        text = { Text("Quick Snippets", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openQuickSnippetsSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null) },
                                        text = { Text("Slash Commands", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openSlashBuilderSheet()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Gif, contentDescription = null) },
                                        text = { Text("Send GIF", color = LocalRustCordPalette.current.textPrimary) },
                                        onClick = {
                                            showComposerPlusMenu = false
                                            viewModel.openGifPicker()
                                        }
                                    )
                                }
                            }

                            Spacer(Modifier.width(6.dp))

                            BasicTextField(
                                value = composerText,
                                onValueChange = {
                                    composerText = it
                                    if (state.editingMessage == null) {
                                        channelDrafts[state.selectedChannel.id] = it
                                    }
                                    viewModel.onComposerTextChanged(it)
                                },
                                textStyle = TextStyle(color = LocalRustCordPalette.current.textPrimary, fontSize = 15.5.sp),
                                cursorBrush = SolidColor(LocalRustCordPalette.current.blurple),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                maxLines = 5,
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerField ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(LocalRustCordPalette.current.inputBg)
                                            .heightIn(min = 42.dp)
                                            .padding(start = 14.dp, end = 4.dp)
                                    ) {
                                        Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                            if (composerText.isEmpty()) {
                                                val prefix = if (state.selectedChannel.type == 1 || state.selectedChannel.type == 3) "@" else "#"
                                                Text(
                                                    "Message $prefix${state.selectedChannel.displayName}",
                                                    color = LocalRustCordPalette.current.textMuted,
                                                    fontSize = 15.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            innerField()
                                        }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (RencordRegistry.CHARACTER_COUNTER in state.enabledPlugins && composerText.isNotEmpty()) {
                                            val len = composerText.length
                                            val counterColor = when {
                                                len >= 1900 -> LocalRustCordPalette.current.dnd
                                                len >= 1600 -> LocalRustCordPalette.current.idle
                                                else -> LocalRustCordPalette.current.textMuted
                                            }
                                            Text(
                                                text = "$len",
                                                color = counterColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(end = 4.dp)
                                            )
                                        }
                                        if (RencordRegistry.SILENT_MESSAGE_TOGGLE in state.enabledPlugins && composerText.isNotEmpty()) {
                                            IconButton(
                                                onClick = { viewModel.toggleSilentNextMessage() },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    if (state.silentNextMessage) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsNone,
                                                    contentDescription = "Silent message",
                                                    tint = if (state.silentNextMessage) LocalRustCordPalette.current.blurple else LocalRustCordPalette.current.textMuted,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        if (composerText.isNotEmpty() || showFormatBar) IconButton(
                                            onClick = {
                                                showFormatBar = !showFormatBar
                                                if (showFormatBar) showEmojiBar = false
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.TextFormat,
                                                contentDescription = "Formatting",
                                                tint = if (showFormatBar) LocalRustCordPalette.current.blurple else LocalRustCordPalette.current.textMuted,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        if (composerText.isEmpty()) IconButton(
                                            onClick = { viewModel.openGifPicker() },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.GifBox,
                                                contentDescription = "GIF Picker",
                                                tint = LocalRustCordPalette.current.textMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                showEmojiBar = !showEmojiBar
                                                if (showEmojiBar) showFormatBar = false
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Mood,
                                                contentDescription = "Quick emoji",
                                                tint = if (showEmojiBar) LocalRustCordPalette.current.blurple else LocalRustCordPalette.current.textMuted,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    }
                                }
                            )

                            Spacer(Modifier.width(6.dp))

                            if (composerText.isBlank() && state.editingMessage == null) {
                                FilledIconButton(
                                    onClick = {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            voiceRecorder.start()
                                                .onSuccess { isRecordingVoiceMsg = true }
                                                .onFailure { viewModel.reportError(it.message ?: "Could not start recording") }
                                        } else {
                                            voiceMsgPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    enabled = !state.isSending,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = LocalRustCordPalette.current.inputBg,
                                        contentColor = LocalRustCordPalette.current.textPrimary
                                    ),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = "Record voice message", modifier = Modifier.size(20.dp))
                                }
                            } else {
                                FilledIconButton(
                                    onClick = {
                                        val toSend = composerText
                                        val wasEditing = state.editingMessage != null
                                        showEmojiBar = false
                                        val onSent: (String) -> Unit = { sentChannelId ->
                                            if (!wasEditing) {
                                                channelDrafts.remove(sentChannelId)
                                            }
                                            if (state.selectedChannel?.id == sentChannelId) {
                                                composerText = if (wasEditing) channelDrafts[sentChannelId].orEmpty() else ""
                                            }
                                        }
                                        val handledSlash = !wasEditing && viewModel.executeSlashCommand(toSend, onSent)
                                        if (!handledSlash) {
                                            viewModel.sendMessage(toSend, onSent)
                                        }
                                    },
                                    enabled = composerText.isNotBlank() && composerText.length <= 2000 && !state.isSending,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = LocalRustCordPalette.current.blurple,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Rounded.Send, contentDescription = "Send", modifier = Modifier.size(20.dp))
                                }
                            }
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
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    listOf("👍", "❤️", "😂", "🔥", "😮").forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = LocalRustCordPalette.current.inputBg,
                            modifier = Modifier
                                .size(44.dp)
                                .clickable {
                                    viewModel.recordEmojiUsed(emoji)
                                    val alreadyMine = msg.reactions.any { it.emojiName == emoji && it.me }
                                    viewModel.toggleReaction(msg, emoji, alreadyMine)
                                    selectedMessageForMenu = null
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = LocalRustCordPalette.current.inputBg,
                        modifier = Modifier
                            .size(44.dp)
                            .clickable {
                                reactionEmojiPickerTarget = msg
                                selectedMessageForMenu = null
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.AddReaction, contentDescription = "More reactions", tint = LocalRustCordPalette.current.textPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                HorizontalDivider(color = LocalRustCordPalette.current.divider, modifier = Modifier.padding(vertical = 8.dp))
                SheetActionRow(Icons.Rounded.Bolt, "Super react") {
                    MessageExtras.superTarget = msg
                    selectedMessageForMenu = null
                }
                if (msg.content.isNotBlank()) {
                    SheetActionRow(Icons.Rounded.Translate, "Translate (sends text to Google)") {
                        MessageExtras.translateText = msg.content
                        selectedMessageForMenu = null
                    }
                }
                val spotify = Regex("https://open\\.spotify\\.com/[^\\s>)|]+").find(msg.content)?.value
                if (spotify != null) {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    SheetActionRow(Icons.Rounded.MusicNote, "Open in Spotify") {
                        runCatching { uriHandler.openUri(spotify) }
                        selectedMessageForMenu = null
                    }
                }
                SheetActionRow(Icons.Rounded.Reply, "Reply") {
                    viewModel.startReply(msg)
                    selectedMessageForMenu = null
                }
                SheetActionRow(Icons.Rounded.AlternateEmail, "Mention @${msg.author.displayName}") {
                    appendToComposer("<@${msg.author.id}> ")
                    selectedMessageForMenu = null
                }
                if (msg.content.isNotBlank()) {
                    SheetActionRow(Icons.Rounded.FormatQuote, "Quote Message") {
                        val quoted = msg.content.lines().take(3).joinToString("\n") { "> $it" } + "\n"
                        appendToComposer(quoted)
                        selectedMessageForMenu = null
                    }
                    SheetActionRow(Icons.Rounded.ContentCopy, "Copy Text") {
                        clipboard.setText(AnnotatedString(msg.content))
                        selectedMessageForMenu = null
                    }
                }
                if (RencordRegistry.COPY_ATTACHMENT_LINKS in state.enabledPlugins) {
                    val links = MessageTransforms.attachmentLinks(msg.attachments.map { it.filename to it.url })
                    if (links.isNotEmpty()) {
                        SheetActionRow(Icons.Rounded.Link, "Copy Attachment Links") {
                            clipboard.setText(AnnotatedString(links))
                            selectedMessageForMenu = null
                        }
                    }
                }
                SheetActionRow(Icons.Rounded.Link, "Copy Message Link") {
                    val guildSeg = state.selectedChannel?.guildId ?: "@me"
                    clipboard.setText(AnnotatedString("https://discord.com/channels/$guildSeg/${msg.channelId}/${msg.id}"))
                    selectedMessageForMenu = null
                }
                if (RencordRegistry.COPY_MESSAGE_QUOTE in state.enabledPlugins && msg.content.isNotBlank()) {
                    SheetActionRow(Icons.Rounded.FormatQuote, "Copy as Quote") {
                        clipboard.setText(AnnotatedString(RencordEngine.formatQuote(msg)))
                        selectedMessageForMenu = null
                    }
                }
                if (RencordRegistry.COPY_MESSAGE_TIMESTAMP in state.enabledPlugins) {
                    SheetActionRow(Icons.Rounded.Schedule, "Copy Discord Timestamp") {
                        clipboard.setText(AnnotatedString(RencordEngine.formatDiscordTimestamp(msg.id)))
                        selectedMessageForMenu = null
                    }
                }
                if (RencordRegistry.VIEW_RAW in state.enabledPlugins || state.developerMode) {
                    SheetActionRow(Icons.Rounded.Code, "View Raw JSON") {
                        rawJsonDialogMessage = msg
                        selectedMessageForMenu = null
                    }
                }
                if (state.developerMode) {
                    SheetActionRow(Icons.Rounded.Tag, "Copy Message ID") {
                        clipboard.setText(AnnotatedString(msg.id))
                        selectedMessageForMenu = null
                    }
                }
                val isBookmarked = state.bookmarkedMessages.any { it.messageId == msg.id }
                SheetActionRow(
                    Icons.Rounded.Shortcut,
                    "Forward Message"
                ) {
                    viewModel.openForwardSheet(msg)
                    selectedMessageForMenu = null
                }
                if (state.channelGuildId != null && state.selectedChannel?.isThread != true) {
                    SheetActionRow(
                        Icons.Rounded.DynamicFeed,
                        "Start Thread"
                    ) {
                        threadTargetMessage = msg
                        selectedMessageForMenu = null
                    }
                }
                SheetActionRow(
                    if (isBookmarked) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd,
                    if (isBookmarked) "Remove Bookmark" else "Bookmark Message"
                ) {
                    viewModel.toggleBookmark(msg)
                    selectedMessageForMenu = null
                }
                SheetActionRow(Icons.Rounded.MarkChatUnread, "Mark Unread") {
                    viewModel.markUnread(msg)
                    selectedMessageForMenu = null
                }
                SheetActionRow(Icons.Rounded.Alarm, "Remind Me") {
                    reminderTarget = msg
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
                        if (state.confirmBeforeDelete) {
                            messagePendingDelete = msg
                        } else {
                            viewModel.deleteMessage(msg)
                        }
                        selectedMessageForMenu = null
                    }
                }
            }
        }
    }

    reminderTarget?.let { target ->
        ReminderDialog(
            onDismiss = { reminderTarget = null },
            onPick = { atMs ->
                viewModel.setReminder(target, atMs)
                reminderTarget = null
            }
        )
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
                    color = LocalRustCordPalette.current.textPrimary
                )
                Spacer(Modifier.height(12.dp))
                if (state.pinnedMessages.isEmpty()) {
                    Text("No pinned messages in this channel.", color = LocalRustCordPalette.current.textMuted)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.pinnedMessages, key = { it.id }) { pin ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LocalRustCordPalette.current.chatBg,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    viewModel.closePinnedMessages()
                                    viewModel.jumpToMessage(pin.channelId, state.channelGuildId, pin.id)
                                }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        pin.author.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LocalRustCordPalette.current.textPrimary,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        pin.content.ifBlank { "[Attachment / Embed]" },
                                        color = LocalRustCordPalette.current.textSecondary,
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
        var searchFilters by remember(state.channelGuildId) { mutableStateOf(SearchFilterState()) }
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
                        onClick = { viewModel.searchMessages(searchFilters.toQuery(searchQuery)) },
                        enabled = searchFilters.toQuery(searchQuery).isNotBlank() && !state.isSearching,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = LocalRustCordPalette.current.blurple)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Run search", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(8.dp))
                SearchFilters(
                    state = state,
                    selected = searchFilters,
                    onChange = { searchFilters = it }
                )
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
                        Text("Enter a keyword to search this server.", color = LocalRustCordPalette.current.textMuted, fontSize = 13.sp)
                    }
                    else -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.searchResults, key = { it.id }) { hit ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LocalRustCordPalette.current.chatBg,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        viewModel.closeSearchSheet()
                                        viewModel.jumpToMessage(hit.channelId, state.channelGuildId, hit.id)
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                hit.author.displayName,
                                                fontWeight = FontWeight.SemiBold,
                                                color = LocalRustCordPalette.current.textPrimary,
                                                fontSize = 13.sp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                formatLocalTimestamp(hit.timestamp, use24Hour = state.use24HourTime),
                                                color = LocalRustCordPalette.current.textMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Text(
                                            hit.content.ifBlank { "[Attachment / Embed]" },
                                            color = LocalRustCordPalette.current.textSecondary,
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

    // Zoomable Image Lightbox with Save & Share
    lightboxImageUrl?.let { url ->
        ZoomableImageLightbox(
            url = url,
            onDismiss = { lightboxImageUrl = null },
            reverseSearch = RencordRegistry.REVERSE_IMAGE_SEARCH in state.enabledPlugins
        )
    }

    // Channel Media & Videos Gallery Sheet
    if (showMediaGallery && state.selectedChannel != null) {
        ChannelMediaGallerySheet(
            channelName = state.selectedChannel.displayName,
            messages = state.messages,
            onDismiss = { showMediaGallery = false },
            onOpenImage = { lightboxImageUrl = it },
            onOpenVideo = { url, name -> activeVideo = url to name }
        )
    }

    rawJsonDialogMessage?.let { rawMsg ->
        val rawJson = remember(rawMsg.id, rawMsg.content, rawMsg.editedTimestamp) {
            RencordEngine.formatRawJson(rawMsg)
        }
        AlertDialog(
            onDismissRequest = { rawJsonDialogMessage = null },
            containerColor = LocalRustCordPalette.current.sidebarBg,
            title = { Text("Raw Message JSON", color = LocalRustCordPalette.current.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        rawJson,
                        color = LocalRustCordPalette.current.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(rawJson))
                        rawJsonDialogMessage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LocalRustCordPalette.current.blurple)
                ) { Text("Copy JSON") }
            },
            dismissButton = {
                TextButton(onClick = { rawJsonDialogMessage = null }) {
                    Text("Close", color = LocalRustCordPalette.current.textSecondary)
                }
            }
        )
    }

    if (state.showVoiceSheet && state.activeVoiceChannel != null) {
        VoiceRoomSheet(
            state = state,
            onDismiss = { viewModel.closeVoiceSheet() },
            onToggleMute = { viewModel.toggleVoiceMute() },
            onToggleDeaf = { viewModel.toggleVoiceDeaf() },
            onDisconnect = { viewModel.leaveVoiceChannel() },
            onSelectOutputRoute = { route ->
                if (route == AudioOutputRoute.BLUETOOTH &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                ) {
                    btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    viewModel.setVoiceOutputRoute(route)
                }
            },
            onTogglePushToTalk = { viewModel.setVoicePushToTalk(it) },
            onPttPressedChange = { viewModel.setVoicePttPressed(it) },
            onSetUserVolume = { uid, gain -> viewModel.setVoiceUserVolume(uid, gain) },
            onToggleUserLocalMute = { uid -> viewModel.toggleVoiceUserLocalMute(uid) },
            onToggleCamera = {
                if (state.voiceCameraEnabled) {
                    viewModel.toggleVoiceCamera()
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    viewModel.toggleVoiceCamera()
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onFlipCamera = { viewModel.flipVoiceCamera() },
            onToggleScreenShare = {
                if (state.voiceScreenShareEnabled) {
                    viewModel.stopScreenShare()
                } else {
                    val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                    if (mpm != null) {
                        screenShareLauncher.launch(mpm.createScreenCaptureIntent())
                    } else {
                        viewModel.reportError("Screen sharing is unavailable on this device.")
                    }
                }
            },
            onSelectVideoQuality = { preset -> viewModel.setVoiceVideoQuality(preset) },
            onAttachCameraPreview = { surface -> viewModel.attachCameraPreviewSurface(surface) },
            onOpenSoundboard = { viewModel.openSoundboardSheet() },
            onEnterPip = {
                val act = context as? MainActivity
                if (act == null || !act.enterPipMode()) {
                    viewModel.showToast("Picture-in-Picture is not supported on this device.")
                }
            },
            onToggleNoiseSuppression = { viewModel.setVoiceNoiseSuppression(it) },
            onToggleEchoCancellation = { viewModel.setVoiceEchoCancellation(it) },
            onToggleAutoGain = { viewModel.setVoiceAutoGainControl(it) },
            onSelectSpotlight = { viewModel.setVoiceSpotlight(it) },
            onOpenFullscreen = {
                viewModel.closeVoiceSheet()
                viewModel.openFullscreenVideo(it)
            },
            onRaiseStageHand = { viewModel.raiseStageHand() },
            onLowerStageHand = { viewModel.lowerStageHand() },
            onMoveStageToAudience = { viewModel.moveStageToAudience() }
        )
    }

    messagePendingDelete?.let { delMsg ->
        AlertDialog(
            onDismissRequest = { messagePendingDelete = null },
            containerColor = LocalRustCordPalette.current.sidebarBg,
            title = { Text("Delete message?", color = LocalRustCordPalette.current.textPrimary) },
            text = {
                Text(
                    delMsg.content.take(120).ifBlank { "Are you sure you want to delete this message?" },
                    color = LocalRustCordPalette.current.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMessage(delMsg)
                        messagePendingDelete = null
                    }
                ) {
                    Text("Delete", color = LocalRustCordPalette.current.dnd)
                }
            },
            dismissButton = {
                TextButton(onClick = { messagePendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (state.showServerInfoSheet) {
        ServerInfoAndSettingsSheet(
            state = state,
            viewModel = viewModel,
            onDismiss = { viewModel.closeServerInfoSheet() }
        )
    }

    CaptchaDialog()

    if (state.showJoinServerDialog) {
        JoinServerAndFolderDialog(
            state = state,
            onDismiss = { viewModel.closeJoinServerDialog() },
            onPreviewInvite = { viewModel.fetchInvitePreview(it) },
            onAcceptInvite = { viewModel.acceptInvite(it) },
            onCreateFolder = { name, color, gids -> viewModel.createServerFolder(name, color, gids) },
            onDeleteFolder = { viewModel.deleteServerFolder(it) },
            onCreateServer = { viewModel.createServer(it) }
        )
    }

    if (state.showGifPickerSheet) {
        GifPickerSheet(
            state = state,
            onSearch = { viewModel.searchGifs(it) },
            onSelectGif = { gif ->
                viewModel.sendMessage(gif.url)
                viewModel.closeGifPicker()
            },
            onToggleFavorite = { viewModel.toggleFavoriteGif(it) },
            onDismiss = { viewModel.closeGifPicker() }
        )
    }

    state.inspectedUser?.let { profileUser ->
        UserProfileSheet(
            activities = state.userActivities[profileUser.id].orEmpty(),
            user = profileUser,
            isSelf = profileUser.id == state.currentUser?.id,
            onDismiss = { viewModel.closeUserProfile() },
            onMessageUser = { viewModel.startDmWithUser(it) },
            onMentionUser = { u -> appendToComposer("<@${u.id}> ") },
            profile = state.inspectedProfile,
            guildId = state.channelGuildId,
            mutualServerNames = state.inspectedProfile?.mutualGuildIds.orEmpty()
                .mapNotNull { id -> state.guilds.firstOrNull { it.id == id }?.name },
            onOpenUser = { viewModel.inspectUser(it) },
            currentUserId = state.currentUser?.id,
            customStatus = if (profileUser.id == state.currentUser?.id) state.customStatusText else "",
            onEditProfile = {
                viewModel.closeUserProfile()
                onOpenSettings()
            },
            localFriendNick = state.friendNicknames[profileUser.id].orEmpty(),
            onSaveFriendNick = { nick -> viewModel.setFriendNickname(profileUser.id, nick) },
            onSetServerNick = { gid, uid, nick -> viewModel.setMemberNickname(gid, uid, nick) },
            onTimeoutMember = { gid, uid, mins -> viewModel.timeoutMember(gid, uid, mins) },
            onKickMember = { gid, uid -> viewModel.kickMember(gid, uid) },
            onBanMember = { gid, uid -> viewModel.banMember(gid, uid) },
            isLoadingProfile = state.isLoadingProfile,
            guildRoles = state.channelGuildId?.let { state.guildRoles[it] }.orEmpty(),
            streamerMode = state.streamerMode,
            onToggleMemberRole = { gid, uid, rid, assigned -> viewModel.toggleMemberRole(gid, uid, rid, assigned) }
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
            },
            onMentionUser = { u -> appendToComposer("<@${u.id}> ") }
        )
    }

    if (state.showInboxSheet) {
        InboxSheet(
            state = state,
            onRemoveMention = { viewModel.removeMention(it) },
            onDismiss = { viewModel.closeInboxSheet() },
            onJumpToChannel = { cid, gid -> viewModel.jumpToChannelById(cid, gid) },
            onMarkAllRead = { viewModel.markAllChannelsRead() },
            onRemoveBookmark = { mid -> viewModel.removeBookmark(mid) },
            onRemoveReminder = { mid -> viewModel.removeReminder(mid) },
            onJumpToMessage = { cid, gid, mid ->
                viewModel.closeInboxSheet()
                viewModel.jumpToMessage(cid, gid, mid)
            }
        )
    }

    if (state.showQuickSwitcher) {
        QuickSwitcherSheet(
            state = state,
            onDismiss = { viewModel.closeQuickSwitcher() },
            onJumpToChannel = { cid, gid -> viewModel.jumpToChannelById(cid, gid) },
            onJoinVoiceChannel = { voiceCh ->
                requestVoicePermissionsAndJoin(voiceCh)
            },
            onOpenForumChannel = { forumCh -> viewModel.openThreadsSheet(forumCh) },
            onSelectGuild = { gid ->
                viewModel.selectGuild(gid)
                scope.launch { drawerState.open() }
            },
            onOpenDmWithUser = { user -> viewModel.startDmWithUser(user) }
        )
    }

    if (state.showFriendsSheet) {
        FriendsSheet(
            state = state,
            onDismiss = { viewModel.closeFriendsSheet() },
            onRefresh = { viewModel.refreshRelationships() },
            onSendFriendRequest = { uname -> viewModel.sendFriendRequest(uname) },
            onAcceptRequest = { uid -> viewModel.acceptFriendRequest(uid) },
            onRemoveRelationship = { uid -> viewModel.removeRelationship(uid) },
            onBlockUser = { uid -> viewModel.blockUser(uid) },
            onMessageUser = { user -> viewModel.startDmWithUser(user) }
        )
    }

    if (state.showAccountSwitcher) {
        AccountSwitcherSheet(
            state = state,
            onDismiss = { viewModel.closeAccountSwitcher() },
            onSwitchAccount = { acct -> viewModel.switchAccount(acct) },
            onRemoveAccount = { uid -> viewModel.removeSavedAccount(uid) },
            onAddAccountToken = { tok -> viewModel.login(tok) }
        )
    }

    if (state.showThreadsSheet && state.threadsParentChannel != null) {
        ThreadsAndForumSheet(
            state = state,
            onDismiss = { viewModel.closeThreadsSheet() },
            onOpenThread = { thread -> viewModel.selectChannel(thread) },
            onCreateThread = { parent, name, content ->
                viewModel.createThread(parent, name, initialContent = content)
            }
        )
    }

    if (state.forwardingMessage != null) {
        ForwardMessageSheet(
            state = state,
            onDismiss = { viewModel.closeForwardSheet() },
            onSelectTarget = { targetCid -> viewModel.forwardMessageTo(targetCid) }
        )
    }

    threadTargetMessage?.let { tMsg ->
        val parentCh = state.selectedChannel
        if (parentCh != null) {
            var threadName by remember(tMsg.id) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { threadTargetMessage = null },
                containerColor = LocalRustCordPalette.current.sidebarBg,
                title = { Text("Start Thread", color = LocalRustCordPalette.current.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = threadName,
                        onValueChange = { threadName = it },
                        placeholder = { Text("Thread name...", color = LocalRustCordPalette.current.textMuted) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (threadName.isNotBlank()) {
                                viewModel.createThread(parentCh, threadName, messageId = tMsg.id)
                                threadTargetMessage = null
                            }
                        },
                        enabled = threadName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalRustCordPalette.current.blurple)
                    ) { Text("Create") }
                },
                dismissButton = {
                    TextButton(onClick = { threadTargetMessage = null }) { Text("Cancel") }
                }
            )
        }
    }

    if (showComposerEmojiPicker && state.selectedChannel != null) {
        LaunchedEffect(state.channelGuildId) { state.channelGuildId?.let { viewModel.loadGuildEmojis(it) } }
        EmojiPickerSheet(
            title = "Insert Emoji",
            otherServers = state.guilds
                .filter { it.id != state.channelGuildId }
                .mapNotNull { g -> state.guildEmojis[g.id]?.takeIf { it.isNotEmpty() }?.let { g.name to it } },
            othersLocked = (state.currentUser?.premiumType ?: 0) == 0,
            recentEmojis = state.recentEmojis,
            customEmojis = state.channelGuildId?.let { state.guildEmojis[it] }.orEmpty(),
            onSelectEmoji = { em ->
                composerText += em
                if (state.editingMessage == null) channelDrafts[state.selectedChannel.id] = composerText
                viewModel.recordEmojiUsed(em)
            },
            onDismiss = { showComposerEmojiPicker = false }
        )
    }

    reactionEmojiPickerTarget?.let { targetMsg ->
        LaunchedEffect(state.channelGuildId) { state.channelGuildId?.let { viewModel.loadGuildEmojis(it) } }
        EmojiPickerSheet(
            title = "Add Reaction",
            recentEmojis = state.recentEmojis,
            customEmojis = state.channelGuildId?.let { state.guildEmojis[it] }.orEmpty(),
            onSelectEmoji = { em ->
                viewModel.recordEmojiUsed(em)
                val alreadyMine = targetMsg.reactions.any { it.emojiName == em && it.me }
                viewModel.toggleReaction(targetMsg, em, alreadyMine)
            },
            onDismiss = { reactionEmojiPickerTarget = null }
        )
    }

    // Phase 11 Sheets: Poll Creator, Group DM, Edit Channel, Stickers, Scheduler, Snippets
    if (state.showCreatePollSheet && state.selectedChannel != null) {
        CreatePollSheet(
            channelName = state.selectedChannel.displayName,
            onCreatePoll = { q, ans, hrs, multi -> viewModel.createPoll(q, ans, hrs, multi) },
            onDismiss = { viewModel.closeCreatePollSheet() }
        )
    }

    if (state.showCreateGroupDmSheet) {
        CreateGroupDmSheet(
            relationships = state.relationships,
            onCreateGroupDm = { ids, name -> viewModel.createGroupDm(ids, name) },
            onDismiss = { viewModel.closeCreateGroupDmSheet() }
        )
    }

    if (state.showEditChannelSheet && state.selectedChannel != null) {
        EditChannelSheet(
            channel = state.selectedChannel,
            onSave = { name, topic, slow -> viewModel.updateCurrentChannel(name, topic, slow) },
            onDelete = { viewModel.deleteCurrentChannel() },
            onUpdateThreadState = { archived, locked -> viewModel.updateThreadState(state.selectedChannel.id, archived, locked) },
            onDismiss = { viewModel.closeEditChannelSheet() }
        )
    }

    if (state.showStickerPickerSheet) {
        val currentStickers = state.channelGuildId?.let { state.guildStickers[it] }.orEmpty()
        // Without full Nitro, Discord rejects other servers' stickers (and all of them in DMs).
        val allStickers = if (state.currentUser?.premiumType == 2) {
            state.guildStickers.values.flatten().distinctBy { it.id }
        } else {
            currentStickers
        }
        StickerPickerSheet(
            currentGuildStickers = currentStickers,
            allGuildStickers = allStickers,
            onSelectSticker = { viewModel.sendSticker(it) },
            onDismiss = { viewModel.closeStickerPickerSheet() }
        )
    }

    if (state.showScheduleMessageSheet && state.selectedChannel != null) {
        ScheduleMessageSheet(
            channelName = state.selectedChannel.displayName,
            initialText = composerText,
            scheduledMessages = state.scheduledMessages,
            onSchedule = { txt, mins ->
                viewModel.scheduleMessage(txt, mins)
                if (txt.trim() == composerText.trim()) {
                    composerText = ""
                    channelDrafts.remove(state.selectedChannel.id)
                }
            },
            onSendNow = { viewModel.sendScheduledMessageNow(it) },
            onCancel = { viewModel.cancelScheduledMessage(it) },
            onDismiss = { viewModel.closeScheduleMessageSheet() }
        )
    }

    if (state.showQuickSnippetsSheet) {
        QuickSnippetsSheet(
            snippets = state.quickSnippets,
            onInsertSnippet = { text ->
                composerText = if (composerText.isBlank()) text else "$composerText $text"
                state.selectedChannel?.id?.let { channelDrafts[it] = composerText }
            },
            onAddSnippet = { trigger, text -> viewModel.addQuickSnippet(trigger, text) },
            onDeleteSnippet = { viewModel.deleteQuickSnippet(it) },
            onDismiss = { viewModel.closeQuickSnippetsSheet() }
        )
    }

    // Phase 12 Sheets: Soundboard & Pre-Upload Attachment Editor
    if (state.showSoundboardSheet) {
        val sbGid = state.activeVoiceChannel?.guildId ?: state.selectedGuildId
        val sounds = sbGid?.let { state.guildSoundboardSounds[it] }.orEmpty()
        SoundboardSheet(
            sounds = sounds,
            onPlaySound = { viewModel.playSoundboardSound(it) },
            onDismiss = { viewModel.closeSoundboardSheet() }
        )
    }

    pendingAttachment?.let { draft ->
        AttachmentPreviewSheet(
            draft = draft,
            initialCaption = composerText,
            onSend = { finalName, finalBytes, finalCaption ->
                pendingAttachment = null
                viewModel.sendAttachment(finalName, finalBytes, draft.mimeType, finalCaption) { sentChannelId ->
                    channelDrafts.remove(sentChannelId)
                    if (state.selectedChannel?.id == sentChannelId) {
                        composerText = ""
                    }
                }
            },
            onDismiss = { pendingAttachment = null }
        )
    }

    // Phase 13 Sheets: Server Scheduled Events & Slash Command Builder
    if (state.showServerEventsSheet && state.channelGuildId != null) {
        val gName = state.guilds.firstOrNull { it.id == state.channelGuildId }?.name ?: "Server"
        ServerEventsSheet(
            guildName = gName,
            events = state.guildScheduledEvents[state.channelGuildId].orEmpty(),
            isLoading = state.isLoadingEvents,
            onDismiss = { viewModel.closeServerEventsSheet() }
        )
    }

    if (state.showSlashBuilderSheet) {
        val cmds = state.channelGuildId?.let { state.guildSlashCommands[it] }.orEmpty()
        SlashCommandBuilderSheet(
            commands = cmds,
            onInsertCommand = { cmdText ->
                composerText = cmdText
                state.selectedChannel?.id?.let { channelDrafts[it] = cmdText }
            },
            onDismiss = { viewModel.closeSlashBuilderSheet() }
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

@OptIn(ExperimentalFoundationApi::class)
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
    onOpenQuickSwitcher: () -> Unit,
    onOpenFriends: () -> Unit,
    onJumpFavorite: (FavoriteChannel) -> Unit,
    onToggleFavorite: (DiscordChannel) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onOpenAccountSwitcher: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenInbox: () -> Unit = {},
    onOpenServerInfo: () -> Unit = {},
    onOpenJoinServer: () -> Unit = {},
    onToggleFolderExpanded: (String) -> Unit = {},
    onTogglePinDm: (String) -> Unit = {},
    onLeaveGroup: (String, Boolean) -> Unit = { _, _ -> },
    onOpenCreateGroupDm: () -> Unit = {}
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
                    RailIcon(
                        selected = selected,
                        onClick = onSelectDms,
                        unread = state.dmChannels.any { it.id in state.unreadChannelIds },
                        mentions = state.dmChannels.sumOf { state.mentionCounts[it.id] ?: 0 }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Forum, contentDescription = "Direct Messages", tint = if (selected) Color.White else LocalRustCordPalette.current.textPrimary)
                        }
                    }
                }
                item {
                    HorizontalDivider(
                        color = LocalRustCordPalette.current.divider,
                        modifier = Modifier.width(32.dp)
                    )
                }
                val folderedIds = state.serverFolders.flatMap { it.guildIds }.toSet()
                val order = state.guildOrder.withIndex().associate { it.value to it.index }
                val entries: List<Pair<Any, Int>> = (
                    state.serverFolders.filter { f -> state.guilds.any { it.id in f.guildIds } }.map { f -> (f as Any) to (f.guildIds.minOfOrNull { order[it] ?: -1 } ?: -1) } +
                        state.guilds.filterNot { it.id in folderedIds }.map { (it as Any) to (order[it.id] ?: -1) }
                    ).sortedBy { it.second }
                entries.forEach { (entry, _) ->
                    if (entry is app.rustcord.android.ServerFolder) {
                        val folder = entry
                    val expanded = folder.id in state.expandedFolderIds
                    item(key = "folder_${folder.id}") {
                        val members = state.guilds.filter { it.id in folder.guildIds }
                        val channels = members.flatMap { state.guildChannels[it.id].orEmpty() }
                        RailIcon(
                            selected = expanded,
                            onClick = { onToggleFolderExpanded(folder.id) },
                            unread = !expanded && channels.any { it.id in state.unreadChannelIds },
                            mentions = if (expanded) 0 else channels.sumOf { state.mentionCounts[it.id] ?: 0 }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(folder.colorHex).copy(alpha = 0.28f))
                            ) {
                                if (expanded || members.isEmpty()) {
                                    Icon(
                                        if (expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                        contentDescription = folder.name,
                                        tint = Color(folder.colorHex),
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        members.take(4).chunked(2).forEach { pair ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                pair.forEach { g ->
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier.size(18.dp).clip(CircleShape)
                                                            .background(LocalRustCordPalette.current.chatBg)
                                                    ) {
                                                        if (g.iconUrl != null) {
                                                            AsyncImage(model = g.iconUrl, contentDescription = g.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                        } else {
                                                            Text(g.initials.take(1), color = LocalRustCordPalette.current.textPrimary, fontSize = 9.sp)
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
                    if (expanded) {
                        val fGuilds = state.guilds.filter { it.id in folder.guildIds }.sortedBy { order[it.id] ?: -1 }
                        items(fGuilds, key = { "fg_${folder.id}_${it.id}" }) { guild ->
                            val selected = state.selectedGuildId == guild.id
                            val channels = state.guildChannels[guild.id].orEmpty()
                            RailIcon(
                                selected = selected,
                                onClick = { onSelectGuild(guild.id) },
                                unread = channels.any { it.id in state.unreadChannelIds },
                                mentions = channels.sumOf { state.mentionCounts[it.id] ?: 0 }
                            ) {
                                if (guild.iconUrl != null) {
                                    AsyncImage(
                                        model = guild.iconUrl,
                                        contentDescription = guild.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(guild.initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                } else if (entry is app.rustcord.android.DiscordGuild) {
val guild = entry
                item(key = guild.id) {
                    val selected = state.selectedGuildId == guild.id
                    val channels = state.guildChannels[guild.id].orEmpty()
                    RailIcon(
                        selected = selected,
                        onClick = { onSelectGuild(guild.id) },
                        unread = channels.any { it.id in state.unreadChannelIds },
                        mentions = channels.sumOf { state.mentionCounts[it.id] ?: 0 }
                    ) {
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
                                    color = LocalRustCordPalette.current.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
}
                }
                item(key = "join_server_btn") {
                    RailIcon(selected = false, onClick = onOpenJoinServer) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize().background(LocalRustCordPalette.current.online.copy(alpha = 0.22f))
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Join Server or Folders", tint = LocalRustCordPalette.current.online)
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
                } ?: "Messages"

                val isGuildSelected = state.selectedGuildId != null
                val isGuildMuted = state.selectedGuildId != null && state.selectedGuildId in state.mutedGuildIds
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isGuildSelected) Modifier.clickable(onClick = onOpenServerInfo) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = headerTitle,
                        color = LocalRustCordPalette.current.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isGuildMuted) {
                        Icon(
                            Icons.Rounded.NotificationsOff,
                            contentDescription = "Server Muted",
                            tint = LocalRustCordPalette.current.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    if (isGuildSelected) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Server Settings",
                            tint = LocalRustCordPalette.current.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (state.selectedGuildId != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = LocalRustCordPalette.current.inputBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clickable(onClick = onOpenQuickSwitcher)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = LocalRustCordPalette.current.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Quick Switcher...",
                            color = LocalRustCordPalette.current.textMuted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                }
                Spacer(Modifier.height(4.dp))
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
                    val visibleChannels = remember(state.activeChannels, state.collapsedCategoryIds, state.selectedChannel?.id, state.selectedGuildId, state.pinnedDmIds, state.dmChannels) {
                        val filtered = state.activeChannels.filter { ch ->
                            if (ch.isCategory) true
                            else if (ch.parentId == null) true
                            else ch.parentId !in state.collapsedCategoryIds || ch.id == state.selectedChannel?.id
                        }
                        if (state.selectedGuildId == null) {
                            val latest = state.dmChannels.associateBy { it.id }
                            filtered.map { latest[it.id] ?: it }.sortedWith(
                                compareByDescending<app.rustcord.android.DiscordChannel> { it.id in state.pinnedDmIds }
                                    .thenByDescending { (it.lastMessageId ?: it.id).toLongOrNull() ?: 0L }
                            )
                        } else {
                            filtered
                        }
                    }

                    val favIds = remember(state.favoriteChannels) { state.favoriteChannels.map { it.channelId }.toSet() }
                    val pendingFriendsCount = remember(state.relationships) { state.relationships.count { it.isIncoming } }

                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (state.selectedGuildId == null) {
                            item(key = "dm_actions") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                ) {
                                    FilledTonalIconButton(onClick = onOpenQuickSwitcher) {
                                        Icon(Icons.Rounded.Search, contentDescription = "Search")
                                    }
                                    Button(onClick = onOpenFriends, modifier = Modifier.weight(1f)) {
                                        Text(if (pendingFriendsCount > 0) "Add Friends ($pendingFriendsCount)" else "Add Friends")
                                    }
                                    Button(onClick = onOpenCreateGroupDm) { Text("+", fontSize = 20.sp) }
                                }
                            }
                            item(key = "active_now") {
                                val active = state.dmChannels.filter { it.type == 1 }
                                    .mapNotNull { it.recipients.firstOrNull()?.let { u -> Triple(it, u, state.presenceGames[u.id]) } }
                                    .filter { it.third != null && state.presenceStatuses[it.second.id] != "offline" }
                                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(active.size) { n ->
                                        val (dm, user, game) = active[n]
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = LocalRustCordPalette.current.elevatedBg,
                                            modifier = Modifier.width(170.dp).padding(bottom = 8.dp).clickable { onSelectChannel(dm) }
                                        ) {
                                            Column(Modifier.padding(10.dp)) {
                                                UserAvatar(user, size = 36)
                                                Text(user.displayName, color = LocalRustCordPalette.current.textPrimary, fontSize = 14.sp, maxLines = 1)
                                                Text(game.orEmpty(), color = LocalRustCordPalette.current.textMuted, fontSize = 12.sp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.favoriteChannels.isNotEmpty()) {
                            item(key = "favorites_header") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFF0B232),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "FAVORITES",
                                        color = LocalRustCordPalette.current.textMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            items(state.favoriteChannels, key = { "fav_${it.channelId}" }) { fav ->
                                val isSel = state.selectedChannel?.id == fav.channelId
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isSel) LocalRustCordPalette.current.inputBg else Color.Transparent)
                                        .combinedClickable(
                                            onClick = { onJumpFavorite(fav) },
                                            onLongClick = { onRemoveFavorite(fav.channelId) }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            fav.isDm -> Icons.Rounded.AlternateEmail
                                            fav.isVoice -> Icons.Rounded.VolumeUp
                                            fav.isForum -> Icons.Rounded.Forum
                                            else -> Icons.Rounded.Tag
                                        },
                                        contentDescription = null,
                                        tint = Color(0xFFF0B232),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = fav.name,
                                        color = if (isSel) LocalRustCordPalette.current.textPrimary else LocalRustCordPalette.current.textSecondary,
                                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            item(key = "favorites_divider") {
                                HorizontalDivider(
                                    color = LocalRustCordPalette.current.divider,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }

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
                                        tint = LocalRustCordPalette.current.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = ch.displayName.uppercase(),
                                        color = LocalRustCordPalette.current.textMuted,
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
                                val isPinnedDm = isDm && ch.id in state.pinnedDmIds
                                var groupMenu by remember(ch.id) { mutableStateOf(false) }
                                if (groupMenu) {
                                    AlertDialog(
                                        onDismissRequest = { groupMenu = false },
                                        title = { Text(ch.displayName) },
                                        text = {
                                            Column {
                                                TextButton(onClick = { groupMenu = false; onTogglePinDm(ch.id) }) { Text(if (isPinnedDm) "Unpin" else "Pin") }
                                                TextButton(onClick = { groupMenu = false; onLeaveGroup(ch.id, false) }) { Text("Leave group") }
                                                TextButton(onClick = { groupMenu = false; onLeaveGroup(ch.id, true) }) { Text("Leave without notifying others") }
                                            }
                                        },
                                        confirmButton = { TextButton(onClick = { groupMenu = false }) { Text("Cancel") } }
                                    )
                                }
                                val dmLabel = if (isDm && ch.recipients.size == 1) {
                                    state.friendNicknames[ch.recipients.first().id]?.takeIf { it.isNotBlank() } ?: ch.displayName
                                } else {
                                    ch.displayName
                                }
                                val pillColor = LocalRustCordPalette.current.textPrimary
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .drawBehind {
                                            if (unread && !selected) {
                                                drawRoundRect(
                                                    color = pillColor,
                                                    topLeft = androidx.compose.ui.geometry.Offset(-12.dp.toPx(), size.height / 2 - 4.dp.toPx()),
                                                    size = Size(8.dp.toPx(), 8.dp.toPx()),
                                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                                                )
                                            }
                                        }
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) LocalRustCordPalette.current.textMuted.copy(alpha = 0.22f) else Color.Transparent)
                                        .then(
                                            ch.recipients.singleOrNull()?.nameplateUrl?.takeIf { isDm }?.let {
                                                Modifier.paint(
                                                    coil.compose.rememberAsyncImagePainter(it),
                                                    sizeToIntrinsics = false,
                                                    alignment = Alignment.CenterEnd,
                                                    contentScale = ContentScale.Crop,
                                                    alpha = 0.45f
                                                )
                                            } ?: Modifier
                                        )
                                        .combinedClickable(
                                            enabled = ch.isTextLike || ch.isVoice || ch.isForum,
                                            onClick = { onSelectChannel(ch) },
                                            onLongClick = { if (ch.type == 3) groupMenu = true else if (isDm) onTogglePinDm(ch.id) else onToggleFavorite(ch) }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    if (isDm) {
                                        Box {
                                            UserAvatar(ch.recipients.firstOrNull(), size = 44)
                                            ch.recipients.singleOrNull()?.decorationUrl?.let {
                                                AsyncImage(model = it, contentDescription = null, modifier = Modifier.align(Alignment.Center).requiredSize(52.dp))
                                            }
                                            if (ch.type == 1) {
                                                val dot = when (state.presenceStatuses[ch.recipients.firstOrNull()?.id]) {
                                                    "online" -> LocalRustCordPalette.current.online
                                                    "idle" -> Color(0xFFF0B232)
                                                    "dnd" -> LocalRustCordPalette.current.dnd
                                                    else -> LocalRustCordPalette.current.textMuted
                                                }
                                                Box(Modifier.align(Alignment.BottomEnd).size(12.dp).clip(CircleShape).background(dot))
                                            }
                                        }
                                    } else {
                                        Icon(
                                            imageVector = when {
                                                ch.isVoice -> Icons.Rounded.VolumeUp
                                                ch.isForum -> Icons.Rounded.Forum
                                                ch.type == 5 -> Icons.Rounded.Campaign
                                                else -> Icons.Rounded.Tag
                                            },
                                            contentDescription = null,
                                            tint = if (selected || unread) LocalRustCordPalette.current.textPrimary else LocalRustCordPalette.current.textMuted,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dmLabel,
                                        color = when {
                                            selected || unread -> LocalRustCordPalette.current.textPrimary
                                            ch.isVoice -> LocalRustCordPalette.current.textMuted
                                            else -> LocalRustCordPalette.current.textSecondary
                                        },
                                        fontWeight = if (selected || unread) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 15.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                        ch.recipients.singleOrNull()?.serverTag?.takeIf { isDm }?.let { tag ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                ch.recipients.single().serverTagBadgeUrl?.let {
                                                    AsyncImage(model = it, contentDescription = null, modifier = Modifier.size(12.dp))
                                                }
                                                Text(" $tag", color = LocalRustCordPalette.current.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        (state.presenceGames[ch.recipients.singleOrNull()?.id]?.let { "Playing $it" } ?: ch.preview)?.takeIf { isDm }?.let {
                                            Text(it, color = LocalRustCordPalette.current.textMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (isDm) {
                                        ch.lastMessageId?.toLongOrNull()?.let {
                                            Text(shortAge(it), color = LocalRustCordPalette.current.textMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 6.dp))
                                        }
                                    }
                                    if (isPinnedDm) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = "Pinned DM",
                                            tint = LocalRustCordPalette.current.blurple,
                                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                                        )
                                    }
                                    if (ch.id in favIds) {
                                        Icon(
                                            Icons.Rounded.Star,
                                            contentDescription = "Favorite",
                                            tint = Color(0xFFF0B232),
                                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                                        )
                                    }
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
                                    } else if (!selected && (state.mentionCounts[ch.id] ?: 0) > 0) {
                                        MentionBadge(state.mentionCounts[ch.id] ?: 0)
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
        Surface(color = LocalRustCordPalette.current.elevatedBg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().padding(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Box {
                    UserAvatar(state.currentUser, size = 44)
                    StatusBadge(
                        status = state.presenceStatus,
                        ring = LocalRustCordPalette.current.elevatedBg,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f).clickable(onClick = onOpenProfile)) {
                    Text(
                        text = listOfNotNull(state.currentUser?.displayName ?: "User", state.currentUser?.serverTag).joinToString("  ·  "),
                        color = LocalRustCordPalette.current.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.customStatusText.ifBlank {
                            state.presenceStatus.replaceFirstChar { it.uppercase() }
                        },
                        color = LocalRustCordPalette.current.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onOpenInbox) {
                    Icon(Icons.Rounded.Notifications, contentDescription = "Notifications", tint = LocalRustCordPalette.current.textSecondary)
                }
                IconButton(onClick = onOpenAccountSwitcher) {
                    Icon(Icons.Rounded.SwitchAccount, contentDescription = "Switch Account", tint = LocalRustCordPalette.current.textSecondary)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = LocalRustCordPalette.current.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun MessageFeed(
    channel: DiscordChannel,
    currentUserId: String?,
    messages: List<DiscordMessage>,
    userLookup: Map<String, String>,
    channelLookup: Map<String, String>,
    guildRoles: List<DiscordRole> = emptyList(),
    memberRoleIds: Map<String, List<String>> = emptyMap(),
    compactMode: Boolean,
    fontScale: Float,
    messageDensity: String,
    avatarShape: String,
    use24HourTime: Boolean,
    highlightMentions: Boolean,
    showEmbeds: Boolean,
    showMediaPreviews: Boolean,
    roleColorMode: String = "name",
    enabledPlugins: Set<String> = emptySet(),
    deletedMessageIds: Set<String> = emptySet(),
    editHistory: Map<String, List<String>> = emptyMap(),
    highlightMessageId: String? = null,
    viewingHistory: Boolean = false,
    onJumpToPresent: () -> Unit = {},
    onJumpToMessage: (String) -> Unit = {},
    onLoadNewer: () -> Unit = {},
    friendNicknames: Map<String, String> = emptyMap(),
    inviteCache: Map<String, DiscordInviteInfo> = emptyMap(),
    joinedGuildIds: Set<String> = emptySet(),
    onFetchInvite: (String) -> Unit = {},
    onAcceptInvite: (String) -> Unit = {},
    isLoadingOlder: Boolean,
    onLoadOlder: () -> Unit,
    onLongPressMessage: (DiscordMessage) -> Unit,
    onToggleReaction: (DiscordMessage, DiscordReaction) -> Unit,
    onVotePoll: (DiscordMessage, Int, Boolean) -> Unit,
    onImageClick: (String) -> Unit,
    onVideoClick: (String, String) -> Unit,
    onUserClick: (DiscordUser) -> Unit,
    onReplyMessage: (DiscordMessage) -> Unit,
    onAddReactionTo: (DiscordMessage) -> Unit,
    staffBadge: (String, Set<String>) -> String? = { _, _ -> null }
) {
    val channelId = channel.id
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val roleLookup = remember(guildRoles) { guildRoles.associate { it.id to (it.name to it.color) } }
    val showJumpToBottom by remember(messages.size) {
        derivedStateOf {
            messages.size > 8 && listState.firstVisibleItemIndex < (messages.size - 8).coerceAtLeast(0)
        }
    }

    // A reply target that is already loaded is scrolled to without refetching.
    var tappedId by remember(channelId) { mutableStateOf<String?>(null) }
    var wasHistory by remember(channelId) { mutableStateOf(false) }

    var prevSize by remember(channelId, highlightMessageId) { mutableIntStateOf(0) }
    var prevFirstId by remember(channelId, highlightMessageId) { mutableStateOf<String?>(null) }
    var prevLastId by remember(channelId, highlightMessageId) { mutableStateOf<String?>(null) }

    // Preserve scroll position when older messages are prepended, jump to bottom on initial load
    LaunchedEffect(channelId, messages.size, messages.firstOrNull()?.id, messages.lastOrNull()?.id, viewingHistory) {
        val currFirst = messages.firstOrNull()?.id
        val currLast = messages.lastOrNull()?.id
        val leftHistory = wasHistory && !viewingHistory
        when {
            messages.isEmpty() -> {}
            // "Jump to present" swapped in a different window.
            leftHistory && messages.none { it.id == prevFirstId } -> listState.scrollToItem(messages.size)
            prevSize == 0 -> {
                val target = messages.indexOfFirst { it.id == highlightMessageId }
                // +1 skips the "load older" row.
                listState.scrollToItem(if (target >= 0) target + 1 else messages.size)
            }
            messages.size > prevSize && currFirst != prevFirstId && currLast == prevLastId -> {
                val prepended = messages.size - prevSize
                listState.scrollToItem(
                    index = listState.firstVisibleItemIndex + prepended,
                    scrollOffset = listState.firstVisibleItemScrollOffset
                )
            }
            !viewingHistory && !wasHistory && currLast != prevLastId &&
                listState.firstVisibleItemIndex >= (prevSize - 12).coerceAtLeast(0) -> {
                listState.animateScrollToItem(messages.size)
            }
        }
        prevSize = messages.size
        prevFirstId = currFirst
        prevLastId = currLast
        if (messages.isNotEmpty()) wasHistory = viewingHistory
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
                        Text("Load older messages", color = LocalRustCordPalette.current.textSecondary, fontSize = 12.sp)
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
                            color = LocalRustCordPalette.current.textMuted,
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
            val grouped = !showDateDivider && prev != null && prev.author.id == msg.author.id && msg.referencedMessage == null &&
                // As Discord does: a new header after a seven-minute gap.
                runCatching {
                    java.time.Duration.between(
                        java.time.OffsetDateTime.parse(prev.timestamp),
                        java.time.OffsetDateTime.parse(msg.timestamp)
                    ).toMinutes() < 7
                }.getOrDefault(true)

            if (showDateDivider) {
                DateDivider(currDate)
            }
            // Outside the row, so two ping highlights never touch.
            if (!grouped && !showDateDivider) Spacer(Modifier.height(8.dp))
            val roleIdsForAuthor = msg.memberRoleIds.ifEmpty { memberRoleIds[msg.author.id].orEmpty() }
            val authorRoleColor = if (roleIdsForAuthor.isNotEmpty() && guildRoles.isNotEmpty()) {
                val rset = roleIdsForAuthor.toSet()
                guildRoles.firstOrNull { it.id in rset && it.color != 0 }?.let { Color(0xFF000000L or it.color.toLong()) }
            } else {
                null
            }
            Box(
                modifier = if (msg.id == (tappedId ?: highlightMessageId)) {
                    Modifier.background(LocalRustCordPalette.current.blurple.copy(alpha = 0.16f))
                } else Modifier
            ) {
            MessageRow(
                badge = staffBadge(msg.author.id, roleIdsForAuthor.toSet()),
                message = msg,
                currentUserId = currentUserId,
                grouped = grouped,
                userLookup = userLookup,
                channelLookup = channelLookup,
                authorRoleColor = authorRoleColor,
                compactMode = compactMode,
                fontScale = fontScale,
                messageDensity = messageDensity,
                avatarShape = avatarShape,
                use24HourTime = use24HourTime,
                highlightMentions = highlightMentions,
                showEmbeds = showEmbeds,
                showMediaPreviews = showMediaPreviews,
                roleColorMode = roleColorMode,
                enabledPlugins = enabledPlugins,
                roleLookup = roleLookup,
                onReply = { onReplyMessage(msg) },
                onJumpToReply = { refId ->
                    val index = messages.indexOfFirst { it.id == refId }
                    if (index >= 0) {
                        tappedId = refId
                        scope.launch { listState.animateScrollToItem(index + 1) }
                    } else {
                        tappedId = null
                        onJumpToMessage(refId)
                    }
                },
                onAddReaction = { onAddReactionTo(msg) },
                isDeletedLogged = msg.id in deletedMessageIds,
                previousVersions = editHistory[msg.id].orEmpty(),
                friendNicknames = friendNicknames,
                inviteCache = inviteCache,
                joinedGuildIds = joinedGuildIds,
                onFetchInvite = onFetchInvite,
                onAcceptInvite = onAcceptInvite,
                onLongPress = { onLongPressMessage(msg) },
                onToggleReaction = { onToggleReaction(msg, it) },
                onVotePoll = { aid, voted -> onVotePoll(msg, aid, voted) },
                onImageClick = onImageClick,
                onVideoClick = onVideoClick,
                onUserClick = onUserClick
            )
            }
        }
        if (viewingHistory) {
            item(key = "load_newer") {
                Box(Modifier.fillMaxWidth().padding(bottom = 48.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onLoadNewer) { Text("Load newer messages", fontSize = 12.sp) }
                }
            }
        }
    }
        if (viewingHistory) {
            Button(
                onClick = onJumpToPresent,
                modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
            ) { Text("Viewing older messages · Jump to present", fontSize = 12.sp) }
        } else if (showJumpToBottom) {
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
            color = LocalRustCordPalette.current.textMuted,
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
    badge: String? = null,
    message: DiscordMessage,
    currentUserId: String?,
    grouped: Boolean,
    userLookup: Map<String, String>,
    channelLookup: Map<String, String>,
    authorRoleColor: Color? = null,
    compactMode: Boolean,
    fontScale: Float,
    messageDensity: String,
    avatarShape: String,
    use24HourTime: Boolean,
    highlightMentions: Boolean,
    showEmbeds: Boolean,
    showMediaPreviews: Boolean,
    roleColorMode: String = "name",
    enabledPlugins: Set<String> = emptySet(),
    isDeletedLogged: Boolean = false,
    previousVersions: List<String> = emptyList(),
    friendNicknames: Map<String, String> = emptyMap(),
    inviteCache: Map<String, DiscordInviteInfo> = emptyMap(),
    joinedGuildIds: Set<String> = emptySet(),
    onFetchInvite: (String) -> Unit = {},
    onAcceptInvite: (String) -> Unit = {},
    onLongPress: () -> Unit,
    onToggleReaction: (DiscordReaction) -> Unit,
    onVotePoll: (Int, Boolean) -> Unit,
    onImageClick: (String) -> Unit,
    onVideoClick: (String, String) -> Unit,
    onUserClick: (DiscordUser) -> Unit,
    roleLookup: RoleLookup = emptyMap(),
    onReply: () -> Unit = {},
    onJumpToReply: (String) -> Unit = {},
    onAddReaction: () -> Unit = {}
) {
    val haptics = LocalHapticFeedback.current
    val densityExtra = when (messageDensity) {
        "tight" -> (-3).dp
        "spacious" -> 5.dp
        else -> 0.dp
    }
    val baseTopPad = if (grouped) 2.dp else if (compactMode) 6.dp else 10.dp
    val topPad = (baseTopPad + densityExtra).coerceAtLeast(1.dp)
    val mentionsMe = highlightMentions && (
        (currentUserId != null && (message.content.contains("<@$currentUserId>") || message.content.contains("<@!$currentUserId>"))) ||
            message.content.contains("@everyone") ||
            message.content.contains("@here")
        )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    isDeletedLogged -> Modifier
                        .background(Color(0x22F23F43))
                        .drawBehind {
                            drawRect(
                                color = Color(0xFFF23F43),
                                size = Size(3.dp.toPx(), size.height)
                            )
                        }
                    mentionsMe -> Modifier
                        .background(RustCordColors.MentionBg)
                        .drawBehind {
                            drawRect(
                                color = RustCordColors.MentionBar,
                                size = Size(3.dp.toPx(), size.height)
                            )
                        }
                    else -> Modifier
                }
            )
            .swipeToReply(onReply)
            .combinedClickable(onClick = {}, onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPress()
            })
            .padding(start = 14.dp, end = 14.dp, top = topPad, bottom = 2.dp)
    ) {
        message.referencedMessage?.let { ref ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable { onJumpToReply(ref.id) }
                    .padding(start = if (compactMode) 0.dp else 16.dp, bottom = 2.dp)
            ) {
                ReplySpine()
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${ref.authorName}: ${ref.content.ifBlank { "[Attachment]" }}",
                    modifier = Modifier.weight(1f, fill = false),
                    color = LocalRustCordPalette.current.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (RencordRegistry.REPLY_TIMESTAMP in enabledPlugins) {
                    MessageTransforms.snowflakeMillis(ref.id)?.let { millis ->
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = formatLocalTimestamp(
                                java.time.Instant.ofEpochMilli(millis).atOffset(java.time.ZoneOffset.UTC).toString(),
                                use24Hour = use24HourTime
                            ),
                            color = LocalRustCordPalette.current.textMuted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.Top) {
            if (!compactMode) {
                if (!grouped) {
                    Box(modifier = Modifier.clickable { onUserClick(message.author) }) { UserAvatar(message.author, size = 40, avatarShape = avatarShape) }
                } else {
                    Spacer(Modifier.width(40.dp))
                }
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                if (!grouped) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val displayLabel = friendNicknames[message.author.id]?.takeIf { it.isNotBlank() } ?: message.memberNick?.takeIf { it.isNotBlank() } ?: message.author.displayName
                        val showRoleDot = authorRoleColor != null && (
                            roleColorMode == "dot" || roleColorMode == "both" || RencordRegistry.BETTER_ROLE_DOT in enabledPlugins
                        )
                        val nameColor = if (roleColorMode == "dot") {
                            LocalRustCordPalette.current.textPrimary
                        } else {
                            authorRoleColor ?: LocalRustCordPalette.current.textPrimary
                        }
                        Text(
                            text = displayLabel,
                            color = nameColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp,
                            modifier = Modifier.clickable { onUserClick(message.author) }
                        )
                        if (showRoleDot && authorRoleColor != null) {
                            Spacer(Modifier.width(5.dp))
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(authorRoleColor)
                            )
                        }
                        if (RencordRegistry.SHOW_ME_YOUR_NAME in enabledPlugins &&
                            !displayLabel.equals(message.author.username, ignoreCase = true)
                        ) {
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "@${message.author.username}",
                                color = LocalRustCordPalette.current.textMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isDeletedLogged) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0x33F23F43)
                            ) {
                                Text(
                                    "DELETED",
                                    color = Color(0xFFF23F43),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (badge != null) {
                            Spacer(Modifier.width(6.dp))
                            Text(badge, color = LocalRustCordPalette.current.idle, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        message.author.serverTag?.let { tag ->
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(4.dp), color = LocalRustCordPalette.current.elevatedBg) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                ) {
                                    message.author.serverTagBadgeUrl?.let {
                                        AsyncImage(model = it, contentDescription = null, modifier = Modifier.size(12.dp))
                                        Spacer(Modifier.width(3.dp))
                                    }
                                    Text(tag, color = LocalRustCordPalette.current.textPrimary, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (message.author.bot) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = RustCordColors.Blurple
                            ) {
                                Text(
                                    "APP",
                                    lineHeight = 12.sp,
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatLocalTimestamp(message.timestamp, use24Hour = use24HourTime),
                            color = LocalRustCordPalette.current.textMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                if (previousVersions.isNotEmpty()) {
                    var expanded by remember(message.id) { mutableStateOf(false) }
                    val count = previousVersions.size
                    Text(
                        text = if (expanded) {
                            previousVersions.joinToString("\n") { "• $it" }
                        } else if (count == 1) {
                            "Original: ${previousVersions.first()}"
                        } else {
                            "$count earlier versions · tap to show"
                        },
                        color = LocalRustCordPalette.current.textMuted,
                        fontSize = 11.sp,
                        fontStyle = FontStyle.Italic,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable { expanded = !expanded }
                            .padding(top = 1.dp, bottom = 2.dp)
                    )
                }

                if (message.content.isNotBlank()) {
                    val accentColor = LocalRustCordPalette.current.blurple
                    var revealedSpoilers by remember(message.id) { mutableStateOf(emptySet<Int>()) }
                    val annotated = remember(
                        message.content,
                        message.editedTimestamp,
                        userLookup,
                        channelLookup,
                        use24HourTime,
                        accentColor,
                        revealedSpoilers,
                        roleLookup
                    ) {
                        buildDiscordMarkdown(
                            raw = message.content,
                            edited = message.editedTimestamp != null,
                            userLookup = userLookup,
                            channelLookup = channelLookup,
                            use24Hour = use24HourTime,
                            accentColor = accentColor,
                            revealedSpoilers = revealedSpoilers,
                            roleLookup = roleLookup,
                            onToggleSpoiler = { idx ->
                                revealedSpoilers = if (idx in revealedSpoilers) revealedSpoilers - idx else revealedSpoilers + idx
                            }
                        )
                    }
                    Text(
                        text = annotated,
                        color = LocalRustCordPalette.current.textPrimary,
                        fontSize = (15.5f * fontScale).sp,
                        lineHeight = ((if (isEmojiOnly(message.content)) 52f else 21.5f) * fontScale).sp,
                        inlineContent = customEmojiInlineContent(message.content, fontScale)
                    )
                }

                message.forwardedSnapshot?.let { snap ->
                    ForwardedMessageCard(
                        snapshot = snap,
                        use24Hour = use24HourTime,
                        onImageClick = onImageClick
                    )
                }

                if (message.stickers.isNotEmpty()) {
                    StickerRow(message.stickers)
                }

                message.poll?.let { poll ->
                    PollCard(
                        poll = poll,
                        onVote = onVotePoll
                    )
                }

                val inviteCodes = remember(message.content) { extractInviteCodes(message.content) }
                inviteCodes.forEach { invCode ->
                    val invInfo = inviteCache[invCode]
                    InlineInviteCard(
                        code = invCode,
                        info = invInfo,
                        alreadyInGuild = invInfo?.guildId != null && invInfo.guildId in joinedGuildIds,
                        onRequestFetch = onFetchInvite,
                        onJoin = onAcceptInvite
                    )
                }

                val mosaic = remember(message.attachments, showMediaPreviews, enabledPlugins) {
                    message.attachments.filter { it.isImage }.takeIf {
                        it.size > 1 && showMediaPreviews && RencordRegistry.NO_MOSAIC !in enabledPlugins
                    }.orEmpty()
                }
                if (mosaic.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    ImageMosaic(mosaic, onImageClick)
                }
                message.attachments.filterNot { it in mosaic }.forEach { att ->
                    Spacer(Modifier.height(6.dp))
                    val textLanguage = MessageTransforms.textFileLanguage(att.filename)
                    SpoilerCover(att.id, MessageTransforms.isSpoilerFile(att.filename)) {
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
                            InlineVideoPreviewCard(
                                url = att.url,
                                filename = att.filename,
                                sizeLabel = att.formattedSize,
                                thumbnailUrl = att.proxyUrl,
                                width = att.width,
                                height = att.height,
                                onOpenFullscreen = { onVideoClick(att.url, att.filename) }
                            )
                        }
                        att.isAudio && showMediaPreviews -> {
                            InlineAudioPlayer(
                                url = att.url,
                                filename = att.filename,
                                sizeLabel = att.formattedSize,
                                waveformB64 = att.waveform,
                                durationSecsHint = att.durationSecs
                            )
                        }
                        textLanguage != null && showMediaPreviews -> Column {
                            val previewContext = androidx.compose.ui.platform.LocalContext.current
                            TextFilePreview(att, textLanguage)
                            TextButton(onClick = { enqueueMediaDownload(previewContext, att.url, att.filename) }) { Text("Download") }
                        }
                        else -> {
                            val downloadContext = androidx.compose.ui.platform.LocalContext.current
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = LocalRustCordPalette.current.sidebarBg,
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .clickable {
                                        if (att.isImage) onImageClick(att.url) else enqueueMediaDownload(downloadContext, att.url, att.filename)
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
                                            text = "${att.formattedSize} • Tap to download",
                                            color = LocalRustCordPalette.current.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                if (showMediaPreviews) {
                    val streamUrls = remember(message.id, message.content) { extractStreamUrls(message.content) }
                    streamUrls.forEach { streamUrl ->
                        Spacer(Modifier.height(6.dp))
                        val label = streamUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Video Stream" }
                        InlineVideoPreviewCard(
                            url = streamUrl,
                            filename = label,
                            sizeLabel = "Adaptive Stream",
                            onOpenFullscreen = { onVideoClick(streamUrl, label) }
                        )
                    }
                }

                if (showEmbeds) message.embeds.forEach { emb ->
                    val embedLinks = LocalUriHandler.current
                    Spacer(Modifier.height(6.dp))
                    val accent = emb.color?.let { Color(0xFF000000.toInt() or it) } ?: RustCordColors.Blurple
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LocalRustCordPalette.current.sidebarBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.drawBehind {
                                drawRect(color = accent, size = Size(4.dp.toPx(), size.height))
                            }
                        ) {
                            Spacer(Modifier.width(4.dp))
                            Column(modifier = Modifier.padding(10.dp)) {
                                val headerLine = listOfNotNull(emb.providerName, emb.authorName)
                                    .filter { it.isNotBlank() }
                                    .distinct()
                                    .joinToString(" • ")
                                if (headerLine.isNotBlank()) {
                                    Text(
                                        text = headerLine,
                                        color = LocalRustCordPalette.current.textMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Spacer(Modifier.height(2.dp))
                                }
                                emb.title?.let { titleText ->
                                    Text(
                                        text = titleText,
                                        color = if (!emb.url.isNullOrBlank()) Color(0xFF6EA8FE) else LocalRustCordPalette.current.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = if (!emb.url.isNullOrBlank()) {
                                            Modifier.clickable {
                                                runCatching { embedLinks.openUri(emb.url) }
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                }
                                emb.description?.let {
                                    Text(it, color = LocalRustCordPalette.current.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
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
                                            color = LocalRustCordPalette.current.textSecondary,
                                            fontSize = 12.5.sp,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                }
                                if (!emb.videoUrl.isNullOrBlank() && showMediaPreviews) {
                                    Spacer(Modifier.height(6.dp))
                                    InlineVideoPreviewCard(
                                        url = emb.videoUrl,
                                        filename = emb.title ?: emb.providerName ?: "Embedded Video",
                                        sizeLabel = emb.providerName ?: "Stream",
                                        thumbnailUrl = emb.imageUrl,
                                        onOpenFullscreen = {
                                            onVideoClick(emb.videoUrl, emb.title ?: "Embedded Video")
                                        }
                                    )
                                } else {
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
                                }
                                emb.footerText?.let {
                                    Text(it, color = LocalRustCordPalette.current.textMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                }

                MessageComponents(message)

                var reactorsOf by remember(message.id) { mutableStateOf<DiscordReaction?>(null) }
                reactorsOf?.let { r ->
                    var names by remember(r.apiKey) { mutableStateOf<Result<List<String>>?>(null) }
                    LaunchedEffect(r.apiKey, r.count) {
                        names = app.rustcord.android.RustCordBridge.getReactionUsers(message.channelId, message.id, r.apiKey)
                    }
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { reactorsOf = null },
                        title = { Text("Reacted with ${if (r.emojiId.isNullOrBlank()) r.emojiName else ":${r.emojiName}:"}") },
                        text = {
                            val result = names
                            when {
                                result == null -> Text("Loading…")
                                result.isFailure -> Text(result.exceptionOrNull()?.message ?: "Couldn't load reactions")
                                else -> LazyColumn { items(result.getOrThrow()) { Text(it, modifier = Modifier.padding(vertical = 4.dp)) } }
                            }
                        },
                        confirmButton = { androidx.compose.material3.TextButton(onClick = { reactorsOf = null }) { Text("Close") } }
                    )
                }

                if (message.reactions.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    ReactionBar(
                        reactions = message.reactions,
                        onToggle = onToggleReaction,
                        onShowUsers = { reactorsOf = it },
                        onAdd = onAddReaction
                    )
                }
            }
        }
    }
}

@Composable
internal fun UserAvatar(user: DiscordUser?, size: Int, avatarShape: String = "circle") {
    val shape = when (avatarShape) {
        "rounded" -> RoundedCornerShape(10.dp)
        "square" -> RoundedCornerShape(4.dp)
        else -> CircleShape
    }
    Surface(
        shape = shape,
        color = LocalRustCordPalette.current.blurple,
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
        Text("No channel selected", color = LocalRustCordPalette.current.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Open the drawer to pick a server or direct message.", color = LocalRustCordPalette.current.textMuted, fontSize = 13.sp)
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
    tint: Color = LocalRustCordPalette.current.textPrimary,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LocalRustCordPalette.current.elevatedBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
    }
}

private fun shortAge(snowflake: Long): String {
    val minutes = ((System.currentTimeMillis() - ((snowflake shr 22) + 1420070400000L)) / 60_000).coerceAtLeast(0)
    val days = minutes / 1440
    return when {
        minutes < 60 -> "${minutes}m"
        days < 1 -> "${minutes / 60}h"
        days < 30 -> "${days}d"
        days < 365 -> "${days / 30}mo"
        else -> "${days / 365}y"
    }
}
