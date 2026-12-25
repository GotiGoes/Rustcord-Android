package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.BuildConfig
import app.rustcord.android.ConnectionStatus
import app.rustcord.android.RustCordUiState
import app.rustcord.android.RustCordViewModel
import coil.compose.AsyncImage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onBack: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current
    var customStatusInput by remember(state.customStatusText) { mutableStateOf(state.customStatusText) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var exportedJsonPreview by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = palette.chatBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.sidebarBg,
                    titleContentColor = palette.textPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                },
                title = {
                    Text("Settings", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            feedbackBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.blurple.copy(alpha = 0.22f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(msg, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { feedbackBanner = null }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = palette.textSecondary)
                        }
                    }
                }
            }

            // Profile Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.sidebarBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .background(palette.blurple)
                    )
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.blurple,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    val av = state.currentUser?.avatarUrl
                                    if (av != null) {
                                        AsyncImage(
                                            model = av,
                                            contentDescription = "Avatar",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                state.currentUser?.displayName?.firstOrNull()?.uppercase() ?: "?",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 22.sp
                                            )
                                        }
                                    }
                                }
                                val dotColor = when (state.presenceStatus) {
                                    "online" -> palette.online
                                    "idle" -> palette.idle
                                    "dnd" -> palette.dnd
                                    else -> palette.offline
                                }
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(Alignment.BottomEnd)
                                        .clip(CircleShape)
                                        .background(palette.sidebarBg)
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }

                            Spacer(Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.currentUser?.displayName ?: "User",
                                    color = palette.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "@${state.currentUser?.username ?: ""}",
                                    color = palette.textMuted,
                                    fontSize = 13.sp
                                )
                            }

                            IconButton(
                                onClick = {
                                    state.currentUser?.id?.let { uid ->
                                        clipboard.setText(AnnotatedString(uid))
                                        feedbackBanner = "Copied User ID: $uid"
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy User ID", tint = palette.textSecondary)
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        HorizontalDivider(color = palette.divider)
                        Spacer(Modifier.height(12.dp))

                        Text("STATUS", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    Triple("online", "Online", palette.online),
                                    Triple("idle", "Idle", palette.idle),
                                    Triple("dnd", "DND", palette.dnd),
                                    Triple("invisible", "Invisible", palette.offline)
                                )
                            ) { (key, label, dot) ->
                                FilterChip(
                                    selected = state.presenceStatus == key,
                                    onClick = { viewModel.setPresence(key, customStatusInput) },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(dot)
                                        )
                                    },
                                    label = { Text(label, fontSize = 12.sp) }
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = customStatusInput,
                                onValueChange = { customStatusInput = it },
                                placeholder = { Text("Set a custom status…", color = palette.textMuted) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    viewModel.setPresence(state.presenceStatus, customStatusInput)
                                    feedbackBanner = "Presence updated"
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }

            // Appearance Section
            SettingsSectionHeader("APPEARANCE & CUSTOMIZATION")
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Theme", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                "dark" to "Ash Dark",
                                "light" to "Light",
                                "amoled" to "Midnight AMOLED",
                                "blurple" to "Blurple",
                                "crimson" to "Crimson Dusk",
                                "forest" to "Emerald Pine"
                            )
                        ) { (key, label) ->
                            FilterChip(
                                selected = state.themeMode == key,
                                onClick = { viewModel.setThemeMode(key) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Accent Color", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(RustCordColors.AccentOptions) { (key, label, swatch) ->
                            val selected = state.accentColor == key
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clickable { viewModel.setAccentColor(key) }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (selected) Modifier.border(2.5.dp, Color.White, CircleShape)
                                            else Modifier
                                        )
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = label,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(label, color = if (selected) palette.textPrimary else palette.textMuted, fontSize = 10.5.sp)
                            }
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Avatar Shape", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("circle" to "Circle", "rounded" to "Squircle", "square" to "Square").forEach { (key, label) ->
                            FilterChip(
                                selected = state.avatarShape == key,
                                onClick = { viewModel.setAvatarShape(key) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Message Spacing", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("tight" to "Tight", "cozy" to "Cozy", "spacious" to "Spacious").forEach { (key, label) ->
                            FilterChip(
                                selected = state.messageDensity == key,
                                onClick = { viewModel.setMessageDensity(key) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.ViewAgenda,
                    title = "Compact Message Mode",
                    subtitle = "Hide avatars for denser chat history",
                    checked = state.compactMode,
                    onCheckedChange = { viewModel.setCompactMode(it) }
                )
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Chat Font Scaling", color = palette.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${(state.fontScale * 100).roundToInt()}%", color = palette.textMuted, fontSize = 13.sp)
                    }
                    Slider(
                        value = state.fontScale,
                        onValueChange = { viewModel.setFontScale(it) },
                        valueRange = 0.85f..1.25f,
                        steps = 7
                    )
                }
            }

            // Chat & Messages Section
            SettingsSectionHeader("CHAT & MESSAGES")
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.Schedule,
                    title = "24-Hour Timestamps",
                    subtitle = "Use 24-hour clock format (14:30 vs 2:30 PM)",
                    checked = state.use24HourTime,
                    onCheckedChange = { viewModel.setUse24HourTime(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.AlternateEmail,
                    title = "Highlight Mentions",
                    subtitle = "Highlight messages that ping you, @everyone, or @here",
                    checked = state.highlightMentions,
                    onCheckedChange = { viewModel.setHighlightMentions(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.Article,
                    title = "Show Link Embeds",
                    subtitle = "Display rich link preview cards in chat",
                    checked = state.showEmbeds,
                    onCheckedChange = { viewModel.setShowEmbeds(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.Keyboard,
                    title = "Show Typing Indicators",
                    subtitle = "Display when others are typing in the current channel",
                    checked = state.showTypingIndicators,
                    onCheckedChange = { viewModel.setShowTypingIndicators(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "Send Typing Indicator",
                    subtitle = "Let others see when you are typing a message",
                    checked = state.sendTypingIndicator,
                    onCheckedChange = { viewModel.setSendTypingIndicator(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Confirm Before Deleting",
                    subtitle = "Ask for confirmation before deleting your messages",
                    checked = state.confirmBeforeDelete,
                    onCheckedChange = { viewModel.setConfirmBeforeDelete(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.History,
                    title = "Remember Last Channel",
                    subtitle = "Reopen your last visited server & channel on launch",
                    checked = state.rememberLastChannel,
                    onCheckedChange = { viewModel.setRememberLastChannel(it) }
                )
            }

            // Voice, Video & Sounds Section
            SettingsSectionHeader("VOICE, VIDEO & SOUNDS")
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Message Notification Sounds",
                    subtitle = "Play chime on DMs and mentions (muted in DND)",
                    checked = state.soundEffectsEnabled,
                    onCheckedChange = { viewModel.setSoundEffectsEnabled(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.PlayCircle,
                    title = "Auto-Play Videos",
                    subtitle = "Start playback immediately when opening videos",
                    checked = state.autoPlayVideos,
                    onCheckedChange = { viewModel.setAutoPlayVideos(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.Image,
                    title = "Inline Media Previews",
                    subtitle = "Show images, videos, and audio players in chat",
                    checked = state.showMediaPreviews,
                    onCheckedChange = { viewModel.setShowMediaPreviews(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.MicOff,
                    title = "Auto-Mute on Voice Join",
                    subtitle = "Join voice channels muted by default",
                    checked = state.autoMuteOnVoiceJoin,
                    onCheckedChange = { viewModel.setAutoMuteOnVoiceJoin(it) }
                )
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Voice Opus Bitrate", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(32 to "32 kbps", 64 to "64 kbps", 96 to "96 kbps").forEach { (kbps, label) ->
                            FilterChip(
                                selected = state.voiceBitrateKbps == kbps,
                                onClick = { viewModel.setVoiceBitrateKbps(kbps) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.divider)
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Mic Voice Activity Threshold", color = palette.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("${state.voiceVadThreshold.roundToInt()} RMS", color = palette.textMuted, fontSize = 13.sp)
                    }
                    Text(
                        "Lower = more sensitive, higher = filters background noise",
                        color = palette.textMuted,
                        fontSize = 11.5.sp
                    )
                    Slider(
                        value = state.voiceVadThreshold,
                        onValueChange = { viewModel.setVoiceVadThreshold(it) },
                        valueRange = 80f..800f,
                        steps = 11
                    )
                }
            }

            // Diagnostics, Developer & Account Section
            SettingsSectionHeader("DEVELOPER, CONNECTION & ACCOUNT")
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.Code,
                    title = "Developer Mode",
                    subtitle = "Show Copy Message ID and Channel ID actions",
                    checked = state.developerMode,
                    onCheckedChange = { viewModel.setDeveloperMode(it) }
                )
                HorizontalDivider(color = palette.divider)
                val gwLabel = when (state.connectionStatus) {
                    ConnectionStatus.CONNECTED -> "Connected to Discord Gateway v9"
                    ConnectionStatus.CONNECTING -> "Connecting…"
                    ConnectionStatus.RECONNECTING -> "Reconnecting…"
                    ConnectionStatus.AUTH_FAILED -> "Authentication failed (4004)"
                    ConnectionStatus.DISCONNECTED -> "Disconnected"
                }
                SettingsActionRow(
                    icon = Icons.Rounded.Sync,
                    title = "Reconnect Gateway",
                    subtitle = gwLabel,
                    onClick = {
                        viewModel.reconnectGateway()
                        feedbackBanner = "Reconnecting to Gateway…"
                    }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Clear Message Cache",
                    subtitle = "Free cached channel history and reload fresh",
                    onClick = {
                        viewModel.clearCache()
                        feedbackBanner = "Message cache cleared"
                    }
                )
                HorizontalDivider(color = palette.divider)
                SettingsToggleRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "Streamer Mode",
                    subtitle = "Hide usernames/IDs in profiles & silence notification sounds",
                    checked = state.streamerMode,
                    onCheckedChange = { viewModel.setStreamerMode(it) }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.FileUpload,
                    title = "Export Settings (JSON)",
                    subtitle = "Copy theme, chat, voice & favorites backup (excludes tokens)",
                    onClick = {
                        val json = viewModel.exportSettingsJson()
                        clipboard.setText(AnnotatedString(json))
                        exportedJsonPreview = json
                        feedbackBanner = "Settings JSON copied to clipboard"
                    }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.FileDownload,
                    title = "Import Settings (JSON)",
                    subtitle = "Restore preferences from an exported RustCord JSON backup",
                    onClick = {
                        importJsonInput = ""
                        showImportDialog = true
                    }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.RestartAlt,
                    title = "Reset Settings to Defaults",
                    subtitle = "Restore theme, chat, and voice preferences",
                    onClick = { showResetConfirm = true }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.SwitchAccount,
                    title = "Switch or Add Account",
                    subtitle = "${state.savedAccounts.size.coerceAtLeast(1)} saved account(s) in encrypted storage",
                    onClick = {
                        viewModel.openAccountSwitcher()
                        onBack()
                    }
                )
                HorizontalDivider(color = palette.divider)
                SettingsActionRow(
                    icon = Icons.Rounded.Info,
                    title = "RustCord Android",
                    subtitle = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) • Rust JNI + DAVE E2EE",
                    onClick = {}
                )
            }

            Button(
                onClick = { showSignOutConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = palette.dnd),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.Logout, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out", color = Color.White, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    exportedJsonPreview?.let { jsonText ->
        AlertDialog(
            onDismissRequest = { exportedJsonPreview = null },
            containerColor = palette.sidebarBg,
            title = { Text("Exported Settings JSON", color = palette.textPrimary) },
            text = {
                Column {
                    Text(
                        "Copied to clipboard. Auth tokens and saved accounts are never included.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = {},
                        readOnly = true,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(jsonText))
                        exportedJsonPreview = null
                        feedbackBanner = "Copied settings JSON"
                    }
                ) {
                    Text("Copy Again", color = palette.blurple)
                }
            },
            dismissButton = {
                TextButton(onClick = { exportedJsonPreview = null }) { Text("Done") }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = palette.sidebarBg,
            title = { Text("Import Settings JSON", color = palette.textPrimary) },
            text = {
                Column {
                    Text(
                        "Paste an exported RustCord settings JSON below:",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importJsonInput,
                        onValueChange = { importJsonInput = it },
                        placeholder = { Text("{\"app\": \"RustCord-Android\", ...}", color = palette.textMuted) },
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            clipboard.getText()?.text?.let { importJsonInput = it }
                        }
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paste from Clipboard", color = palette.blurple)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.importSettingsJson(importJsonInput)
                            .onSuccess { count ->
                                showImportDialog = false
                                feedbackBanner = "Imported $count setting(s) successfully"
                            }
                            .onFailure { err ->
                                feedbackBanner = "Import failed: ${err.message ?: "Invalid JSON"}"
                            }
                    }
                ) {
                    Text("Import", color = palette.blurple)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.sidebarBg,
            title = { Text("Reset all settings?", color = palette.textPrimary) },
            text = { Text("Appearance, chat, and voice settings will return to defaults. You will stay signed in.", color = palette.textSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetSettingsToDefaults()
                        feedbackBanner = "Settings reset to defaults"
                    }
                ) {
                    Text("Reset", color = palette.blurple)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = palette.sidebarBg,
            title = { Text("Sign out of RustCord?", color = palette.textPrimary) },
            text = { Text("Your saved token will be cleared from this device.", color = palette.textSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        viewModel.logout()
                    }
                ) {
                    Text("Sign Out", color = palette.dnd)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    val palette = LocalRustCordPalette.current
    Text(
        text = title,
        color = palette.textMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalRustCordPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.sidebarBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalRustCordPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textMuted, fontSize = 12.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textMuted, fontSize = 12.sp)
        }
    }
}
