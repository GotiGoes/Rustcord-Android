package app.rustcord.android.ui

import androidx.compose.foundation.background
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
                    // Banner header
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
            SettingsSectionHeader("APPEARANCE")
            SettingsCard {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Theme", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("dark" to "Ash Dark", "amoled" to "Midnight AMOLED", "blurple" to "Blurple")) { (key, label) ->
                            FilterChip(
                                selected = state.themeMode == key,
                                onClick = { viewModel.setThemeMode(key) },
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

            // Voice, Video & Sounds Section
            SettingsSectionHeader("VOICE, VIDEO & SOUNDS")
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Message Notification Sounds",
                    subtitle = "Play chime on incoming messages (muted in DND)",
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
            }

            // Diagnostics & Account Section
            SettingsSectionHeader("CONNECTION & ACCOUNT")
            SettingsCard {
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
                SettingsActionRow(
                    icon = Icons.Rounded.Info,
                    title = "RustCord Android",
                    subtitle = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) • Rust JNI + Compose",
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
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textMuted, fontSize = 12.sp)
        }
    }
}
