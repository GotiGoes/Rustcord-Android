package app.rustcord.android.ui

import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*
import coil.compose.AsyncImage
import kotlin.math.roundToInt

private enum class SettingsPage(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val group: String,
    val keywords: String
) {
    ACCOUNT("My Account", "Profile, standing & saved accounts", Icons.Rounded.Person, "USER SETTINGS", "account sign out logout switch token"),
    PROFILES("Profiles & Status", "Presence, custom status & streamer mode", Icons.Rounded.Badge, "USER SETTINGS", "status online idle dnd invisible streamer"),
    PRIVACY("Data & Privacy", "ClearURLs, SilentTyping, anonymise & safety", Icons.Rounded.Security, "USER SETTINGS", "privacy clearurls tracking dnt silent typing"),
    MESSAGING("Messaging & Chat", "Density, embeds, replies, markdown & logger", Icons.Rounded.Forum, "USER SETTINGS", "chat compact embeds typing delete reply"),
    NOTIFICATIONS("Notifications", "Sounds, mention highlights & @silent", Icons.Rounded.Notifications, "USER SETTINGS", "sound alert ping mention"),

    APPEARANCE("Appearance", "Base themes, UI style, accent & chat preview", Icons.Rounded.Palette, "APP SETTINGS", "dark ash onyx light theme accent pill classic"),
    THEMES("Nitro Client Themes", "24 official Discord / RustCord gradient themes", Icons.Rounded.AutoAwesome, "RENCORD", "nitro gradient sunset aurora crimson blurple"),
    ACCESSIBILITY("Accessibility", "Text scale, saturation, contrast & role dots", Icons.Rounded.AccessibilityNew, "APP SETTINGS", "font size saturation contrast motion role dot"),
    VOICE_VIDEO("Voice & Video", "DAVE E2EE, VAD, bitrate, H.264 quality & call timer", Icons.Rounded.GraphicEq, "APP SETTINGS", "voice audio mic video camera screen share 720p 1080p"),
    LANGUAGE_TIME("Language & Time", "24-hour clock & timestamp formatting", Icons.Rounded.Schedule, "APP SETTINGS", "time 24h clock timestamp"),

    RENCORD_PLUGINS("Rencord Plugins", "Built-in mod system ported from desktop RustCord", Icons.Rounded.Extension, "RENCORD", "rencord vencord plugins mod clearurls messagelogger"),

    SYSTEM("System & Backup", "Diagnostics, cache, JSON export/import & reset", Icons.Rounded.Tune, "OTHER", "cache export import backup json reset reconnect"),
    DEVELOPER("Developer", "Developer Mode, Copy IDs & ViewRaw JSON", Icons.Rounded.Code, "OTHER", "developer id raw json bridge diagnostics"),
    ABOUT("About RustCord", "Version, Rust core, DAVE E2EE & credits", Icons.Rounded.Info, "OTHER", "about version credits rust")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onBack: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current

    var activePage by remember { mutableStateOf<SettingsPage?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var pluginSearchQuery by remember { mutableStateOf("") }
    var selectedPluginCategory by remember { mutableStateOf<RencordCategory?>(null) }

    var customStatusInput by remember(state.customStatusText) { mutableStateOf(state.customStatusText) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var exportedJsonPreview by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = activePage != null) {
        activePage = null
    }

    val backdropBrush = palette.backdropBrush()
    val rootBgModifier = if (backdropBrush != null) {
        Modifier.background(backdropBrush)
    } else {
        Modifier.background(palette.chatBg)
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.sidebarBg.copy(alpha = if (palette.hasGradient) 0.90f else 1f),
                    titleContentColor = palette.textPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = {
                        if (activePage != null) activePage = null else onBack()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.textPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            activePage?.title ?: "Settings",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activePage != null) {
                            Text(
                                activePage!!.group,
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp
                            )
                        }
                    }
                },
                actions = {
                    if (activePage == null) {
                        val activePlugins = state.enabledPlugins.size
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.blurple.copy(alpha = 0.22f),
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .clickable { activePage = SettingsPage.RENCORD_PLUGINS }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Extension,
                                    contentDescription = null,
                                    tint = palette.blurple,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "$activePlugins Rencord",
                                    color = palette.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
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
                .then(rootBgModifier)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            feedbackBanner?.let { msg ->
                val isError = msg.contains("failed", ignoreCase = true) ||
                    msg.contains("CAPTCHA", ignoreCase = true) ||
                    msg.contains("error", ignoreCase = true)
                val accent = if (isError) palette.dnd else palette.blurple
                Surface(
                    shape = RoundedCornerShape(palette.controlCornerDp.dp),
                    color = accent.copy(alpha = 0.22f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(palette.controlCornerDp.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (isError) palette.dnd else palette.online,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(msg, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { feedbackBanner = null }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            when (activePage) {
                null -> SettingsHomeHub(
                    state = state,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onOpenPage = { page -> activePage = page },
                    onOpenPluginSearch = { q ->
                        pluginSearchQuery = q
                        activePage = SettingsPage.RENCORD_PLUGINS
                    },
                    onQuickPresence = { status ->
                        viewModel.setPresence(status, state.customStatusText)
                        feedbackBanner = "Status updated to ${status.replaceFirstChar { it.uppercase() }}"
                    }
                )
                SettingsPage.ACCOUNT -> AccountSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    onFeedback = { feedbackBanner = it },
                    onSignOut = { showSignOutConfirm = true }
                )
                SettingsPage.PROFILES -> ProfilesSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    customStatusInput = customStatusInput,
                    onCustomStatusChange = { customStatusInput = it },
                    onFeedback = { feedbackBanner = it }
                )
                SettingsPage.PRIVACY -> PrivacySettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.MESSAGING -> MessagingSettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.NOTIFICATIONS -> NotificationsSettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.APPEARANCE -> AppearanceSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    onOpenNitroThemes = { activePage = SettingsPage.THEMES }
                )
                SettingsPage.THEMES -> NitroThemesSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    onFeedback = { feedbackBanner = it }
                )
                SettingsPage.ACCESSIBILITY -> AccessibilitySettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.VOICE_VIDEO -> VoiceVideoSettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.LANGUAGE_TIME -> LanguageTimeSettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.RENCORD_PLUGINS -> RencordPluginsSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    query = pluginSearchQuery,
                    onQueryChange = { pluginSearchQuery = it },
                    selectedCategory = selectedPluginCategory,
                    onCategoryChange = { selectedPluginCategory = it },
                    onFeedback = { feedbackBanner = it }
                )
                SettingsPage.SYSTEM -> SystemBackupSettingsPage(
                    state = state,
                    viewModel = viewModel,
                    onExport = {
                        val json = viewModel.exportSettingsJson()
                        clipboard.setText(AnnotatedString(json))
                        exportedJsonPreview = json
                        feedbackBanner = "Settings JSON copied to clipboard."
                    },
                    onImportClick = { showImportDialog = true },
                    onResetClick = { showResetConfirm = true },
                    onFeedback = { feedbackBanner = it }
                )
                SettingsPage.DEVELOPER -> DeveloperSettingsPage(
                    state = state,
                    viewModel = viewModel
                )
                SettingsPage.ABOUT -> AboutRustCordPage(state = state)
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = palette.sidebarBg,
            title = { Text("Sign Out?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Your encrypted session token will be cleared from this device. You can log back in anytime.",
                    color = palette.textSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        viewModel.logout()
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.dnd)
                ) { Text("Sign Out") }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.sidebarBg,
            title = { Text("Reset All Settings?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Resets theme, Nitro gradient, accessibility, voice tuning, and Rencord plugins to defaults. Bookmarks and saved accounts are preserved.",
                    color = palette.textSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetSettingsToDefaults()
                        feedbackBanner = "All settings restored to RustCord defaults."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.dnd)
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }

    exportedJsonPreview?.let { json ->
        AlertDialog(
            onDismissRequest = { exportedJsonPreview = null },
            containerColor = palette.sidebarBg,
            title = { Text("Exported Settings JSON", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        json,
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(json))
                        exportedJsonPreview = null
                        feedbackBanner = "Copied settings JSON to clipboard."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple)
                ) { Text("Copy Again") }
            },
            dismissButton = {
                TextButton(onClick = { exportedJsonPreview = null }) {
                    Text("Close", color = palette.textSecondary)
                }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = palette.sidebarBg,
            title = { Text("Import Settings JSON", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = importJsonInput,
                    onValueChange = { importJsonInput = it },
                    placeholder = { Text("Paste exported RustCord JSON...", color = palette.textMuted, fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 240.dp),
                    textStyle = LocalTextStyle.current.copy(color = palette.textPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val res = viewModel.importSettingsJson(importJsonInput)
                        showImportDialog = false
                        importJsonInput = ""
                        feedbackBanner = res.fold(
                            onSuccess = { count -> "Imported $count settings successfully." },
                            onFailure = { err -> "Import failed: ${err.message}" }
                        )
                    },
                    enabled = importJsonInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple)
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsHomeHub(
    state: RustCordUiState,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenPluginSearch: (String) -> Unit,
    onQuickPresence: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val q = searchQuery.trim().lowercase()

    // Search Bar (authentic Discord/RustCord Settings search)
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        singleLine = true,
        placeholder = { Text("Search settings & Rencord plugins...", color = palette.textMuted, fontSize = 14.sp) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
        trailingIcon = {
            if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = palette.textMuted)
                }
            }
        },
        shape = RoundedCornerShape(palette.controlCornerDp.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = palette.inputBg,
            unfocusedContainerColor = palette.inputBg,
            focusedBorderColor = palette.blurple,
            unfocusedBorderColor = palette.divider,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    )

    // Profile Banner Hero Card (when not filtering)
    if (q.isEmpty()) {
        val me = state.currentUser
        val statusColor = when (state.presenceStatus) {
            "online" -> palette.online
            "idle" -> palette.idle
            "dnd" -> palette.dnd
            else -> palette.offline
        }
        val activeGrad = RustCordColors.gradientById(state.gradientThemeId)

        Surface(
            shape = RoundedCornerShape(palette.cardCornerDp.dp),
            color = palette.sidebarBg,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.divider.copy(alpha = 0.7f), RoundedCornerShape(palette.cardCornerDp.dp))
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(
                            activeGrad?.swatchBrush() ?: Brush.horizontalGradient(
                                listOf(palette.blurple, palette.blurple.copy(alpha = 0.55f))
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (state.streamerMode) {
                            MiniBadge("STREAMER", Color(0xFF9146FF))
                        }
                        if (activeGrad != null) {
                            MiniBadge(activeGrad.name, Color.Black.copy(alpha = 0.45f))
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(modifier = Modifier.size(54.dp)) {
                        if (me?.avatarUrl != null && !state.streamerMode) {
                            AsyncImage(
                                model = me.avatarUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(CircleShape)
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize().clip(CircleShape).background(palette.blurple)
                            ) {
                                Text(
                                    (me?.displayName?.firstOrNull() ?: 'R').uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(palette.sidebarBg)
                                .padding(2.5.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (state.streamerMode) "Streamer Mode Active" else (me?.displayName ?: "RustCord User"),
                            color = palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (state.streamerMode) "@hidden" else "@${me?.username ?: "user"}",
                            color = palette.textMuted,
                            fontSize = 13.sp
                        )
                        if (state.customStatusText.isNotBlank() && !state.streamerMode) {
                            Text(
                                state.customStatusText,
                                color = palette.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { onOpenPage(SettingsPage.PROFILES) },
                        shape = RoundedCornerShape(palette.controlCornerDp.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                // Quick presence pill bar
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                ) {
                    listOf(
                        Triple("online", "Online", palette.online),
                        Triple("idle", "Idle", palette.idle),
                        Triple("dnd", "DND", palette.dnd),
                        Triple("invisible", "Invis", palette.offline)
                    ).forEach { (key, label, dot) ->
                        val selected = state.presenceStatus == key
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) dot.copy(alpha = 0.22f) else palette.elevatedBg,
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    1.dp,
                                    if (selected) dot else palette.divider.copy(alpha = 0.5f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { onQuickPresence(key) }
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    label,
                                    color = if (selected) palette.textPrimary else palette.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Filtered Pages grouped authentically like original RustCord
    val groups = listOf("USER SETTINGS", "APP SETTINGS", "RENCORD", "OTHER")
    val matchingPages = SettingsPage.entries.filter { p ->
        q.isEmpty() ||
            p.title.lowercase().contains(q) ||
            p.subtitle.lowercase().contains(q) ||
            p.keywords.lowercase().contains(q)
    }

    groups.forEach { groupName ->
        val pages = matchingPages.filter { it.group == groupName }
        if (pages.isNotEmpty()) {
            SettingsSectionHeader(groupName)
            SettingsCard {
                pages.forEachIndexed { idx, page ->
                    val trailingBadge = when (page) {
                        SettingsPage.RENCORD_PLUGINS -> "${state.enabledPlugins.size} ON"
                        SettingsPage.THEMES -> RustCordColors.gradientById(state.gradientThemeId)?.name ?: "24 presets"
                        SettingsPage.APPEARANCE -> state.themeMode.replaceFirstChar { it.uppercase() }
                        SettingsPage.VOICE_VIDEO -> state.voiceVideoQuality.label
                        else -> null
                    }
                    SettingsNavRow(
                        icon = page.icon,
                        title = page.title,
                        subtitle = page.subtitle,
                        badge = trailingBadge,
                        onClick = { onOpenPage(page) }
                    )
                    if (idx < pages.lastIndex) {
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.55f), thickness = 0.5.dp)
                    }
                }
            }
        }
    }

    // Direct Rencord plugin search matches when typing in home search bar
    if (q.isNotEmpty()) {
        val pluginMatches = RencordRegistry.ALL_PLUGINS.filter {
            it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
        }
        if (pluginMatches.isNotEmpty()) {
            SettingsSectionHeader("MATCHING RENCORD PLUGINS (${pluginMatches.size})")
            SettingsCard {
                pluginMatches.forEachIndexed { idx, plugin ->
                    val enabled = plugin.id in state.enabledPlugins
                    SettingsNavRow(
                        icon = Icons.Rounded.Extension,
                        title = plugin.name,
                        subtitle = plugin.description,
                        badge = if (enabled) "ON" else "OFF",
                        showSubtitle = true,
                        onClick = { onOpenPluginSearch(plugin.name) }
                    )
                    if (idx < pluginMatches.lastIndex) {
                        HorizontalDivider(color = palette.divider.copy(alpha = 0.55f), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onFeedback: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val me = state.currentUser

    SettingsSectionHeader("ACCOUNT INFORMATION")
    SettingsCard {
        SettingsInfoRow("Display Name", if (state.streamerMode) "Hidden (Streamer Mode)" else (me?.displayName ?: "—"))
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Username", if (state.streamerMode) "@hidden" else "@${me?.username ?: "—"}")
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("User ID", if (state.streamerMode) "••••••••••••••••••" else (me?.id ?: "—"))
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Account Standing", "All Good • Encrypted Local Token", valueColor = palette.online)
    }

    SettingsSectionHeader("SWITCH ACCOUNTS (${state.savedAccounts.size})")
    SettingsCard {
        if (state.savedAccounts.isEmpty()) {
            Text(
                "Current account is stored securely in Android Keystore.",
                color = palette.textMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(14.dp)
            )
        } else {
            state.savedAccounts.forEachIndexed { idx, acct ->
                val isCurrent = acct.userId == me?.id
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(acct.displayName, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("@${acct.username}", color = palette.textMuted, fontSize = 12.sp)
                    }
                    if (isCurrent) {
                        MiniBadge("ACTIVE", palette.online)
                    } else {
                        TextButton(onClick = {
                            viewModel.switchAccount(acct)
                            onFeedback("Switched to @${acct.username}")
                        }) {
                            Text("Switch", color = palette.blurple, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = { viewModel.removeSavedAccount(acct.userId) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = palette.dnd)
                        }
                    }
                }
                if (idx < state.savedAccounts.lastIndex) {
                    HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
                }
            }
        }
    }

    if (!state.streamerMode) {
        SettingsSectionHeader("DEVICES")
        SettingsCard { DevicesList(me?.id, state.use24HourTime) }
    }

    SettingsSectionHeader("SESSION")
    SettingsCard {
        SettingsActionRow(
            icon = Icons.AutoMirrored.Rounded.Logout,
            title = "Sign Out",
            subtitle = "Clear session token and return to login",
            tint = palette.dnd,
            onClick = onSignOut
        )
    }
}

@Composable
private fun ProfilesSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    customStatusInput: String,
    onCustomStatusChange: (String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var displayNameInput by remember(state.currentUser?.globalName) {
        mutableStateOf(state.currentUser?.globalName ?: state.currentUser?.displayName.orEmpty())
    }
    var pronounsInput by remember { mutableStateOf("") }
    var bioInput by remember { mutableStateOf("") }
    var savingProfile by remember { mutableStateOf(false) }
    var profileLoaded by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(state.currentUser?.id) {
        val id = state.currentUser?.id ?: return@LaunchedEffect
        app.rustcord.android.RustCordBridge.getUserProfile(id).onSuccess {
            bioInput = it.bio.orEmpty()
            pronounsInput = it.pronouns.orEmpty()
            profileLoaded = true
        }.onFailure { onFeedback("Couldn't load your profile: ${it.message}") }
    }
    androidx.compose.runtime.LaunchedEffect(state.customStatusText) {
        onCustomStatusChange(state.customStatusText)
    }

    SettingsSectionHeader("PROFILE EDITOR (DISCORD ACCOUNT)")
    ProfilePreviewAndTag(state, displayNameInput, onFeedback, viewModel::refreshOwnUser)
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = displayNameInput,
                onValueChange = { displayNameInput = it },
                singleLine = true,
                label = { Text("Display Name") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.controlCornerDp.dp)
            )
            OutlinedTextField(
                value = pronounsInput,
                onValueChange = { pronounsInput = it },
                singleLine = true,
                label = { Text("Pronouns") },
                placeholder = { Text("e.g. he/him, she/her, they/them", color = palette.textMuted) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.controlCornerDp.dp)
            )
            OutlinedTextField(
                value = bioInput,
                onValueChange = { bioInput = it.take(300) },
                label = { Text("About Me (${bioInput.length}/300)") },
                placeholder = { Text("Write a short bio…", color = palette.textMuted) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.controlCornerDp.dp)
            )
            Button(
                onClick = {
                    savingProfile = true
                    viewModel.updateMyProfile(displayNameInput, bioInput, pronounsInput) { res ->
                        savingProfile = false
                        onFeedback(res.fold({ "Discord profile updated!" }, { "Update failed: ${it.message}" }))
                    }
                },
                enabled = profileLoaded && !savingProfile,
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                shape = RoundedCornerShape(palette.controlCornerDp.dp)
            ) {
                Text(if (savingProfile) "Saving…" else "Save Profile Changes")
            }
        }
    }

    SettingsSectionHeader("CUSTOM STATUS")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = customStatusInput,
                onValueChange = onCustomStatusChange,
                singleLine = true,
                placeholder = { Text("What are you up to?", color = palette.textMuted) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.controlCornerDp.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.setPresence(state.presenceStatus, customStatusInput)
                        onFeedback("Custom status updated.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                    shape = RoundedCornerShape(palette.controlCornerDp.dp)
                ) {
                    Text("Save Status")
                }
                if (customStatusInput.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            onCustomStatusChange("")
                            viewModel.setPresence(state.presenceStatus, "")
                            onFeedback("Custom status cleared.")
                        },
                        shape = RoundedCornerShape(palette.controlCornerDp.dp)
                    ) {
                        Text("Clear", color = palette.textSecondary)
                    }
                }
            }
        }
    }

    SettingsSectionHeader("STREAMER MODE")
    SettingsCard {
        SettingsToggleRow(
            title = "Enable Streamer Mode",
            subtitle = "Hides personal info, tokens, and sensitive details on screen",
            checked = state.streamerMode,
            onCheckedChange = { viewModel.setStreamerMode(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Auto-Enable While Screen Sharing",
            subtitle = "Rencord: StreamerModeOnStream plugin",
            checked = RencordRegistry.STREAMER_MODE_ON_STREAM in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.STREAMER_MODE_ON_STREAM, it) }
        )
    }
}

@Composable
private fun PrivacySettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("PRIVACY & TRACKING PROTECTION")
    SettingsCard {
        SettingsToggleRow(
            title = "ClearURLs (Strip Link Trackers)",
            subtitle = "Removes utm_*, fbclid, si, gclid, igshid from links you send",
            checked = RencordRegistry.CLEAR_URLS in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.CLEAR_URLS, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "SilentTyping",
            subtitle = "Never send typing indicators when composing messages",
            checked = RencordRegistry.SILENT_TYPING in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.SILENT_TYPING, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Anonymise File Names",
            subtitle = "Randomizes uploaded file names before uploading to Discord",
            checked = RencordRegistry.ANONYMISE_FILE_NAMES in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.ANONYMISE_FILE_NAMES, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "DoNotTrack",
            subtitle = "RustCord core never transmits analytics or telemetry beacons",
            checked = RencordRegistry.DO_NOT_TRACK in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.DO_NOT_TRACK, it) }
        )
    }

    SettingsSectionHeader("SAFETY")
    SettingsCard {
        SettingsToggleRow(
            title = "Confirm Before Deleting Messages",
            subtitle = "Show a confirmation dialog before deleting your messages",
            checked = state.confirmBeforeDelete,
            onCheckedChange = { viewModel.setConfirmBeforeDelete(it) }
        )
    }
}

@Composable
private fun MessagingSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("CHAT BEHAVIOR")
    SettingsCard {
        SettingsToggleRow(
            title = "Compact Mode",
            subtitle = "Tighter vertical message spacing to fit more chat on screen",
            checked = state.compactMode,
            onCheckedChange = { viewModel.setCompactMode(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Show Rich Embeds",
            subtitle = "Render link cards, rich embeds, and inline videos",
            checked = state.showEmbeds,
            onCheckedChange = { viewModel.setShowEmbeds(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Show Media Previews",
            subtitle = "Display inline image & video attachment thumbnails",
            checked = state.showMediaPreviews,
            onCheckedChange = { viewModel.setShowMediaPreviews(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Auto-Play Videos",
            subtitle = "Automatically play video previews when tapped",
            checked = state.autoPlayVideos,
            onCheckedChange = { viewModel.setAutoPlayVideos(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Show Typing Indicators",
            subtitle = "Display when others are typing in the active channel",
            checked = state.showTypingIndicators,
            onCheckedChange = { viewModel.setShowTypingIndicators(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Remember Last Opened Channel",
            subtitle = "Reopen your last visited server & channel on app launch",
            checked = state.rememberLastChannel,
            onCheckedChange = { viewModel.setRememberLastChannel(it) }
        )
    }

    SettingsSectionHeader("RENCORD CHAT ENHANCEMENTS")
    SettingsCard {
        SettingsToggleRow(
            title = "CharacterCounter",
            subtitle = "Live character count (len / 2000) in the message composer",
            checked = RencordRegistry.CHARACTER_COUNTER in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.CHARACTER_COUNTER, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "NoReplyMention",
            subtitle = "Default reply ping to OFF when replying to messages",
            checked = RencordRegistry.NO_REPLY_MENTION in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.NO_REPLY_MENTION, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "MessageLogger",
            subtitle = "Keep deleted messages visible (red tint) and log original edits",
            checked = RencordRegistry.MESSAGE_LOGGER in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.MESSAGE_LOGGER, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "ShowMeYourName",
            subtitle = "Show @username next to server nicknames in chat",
            checked = RencordRegistry.SHOW_ME_YOUR_NAME in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.SHOW_ME_YOUR_NAME, it) }
        )
    }
}

@Composable
private fun NotificationsSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("ALERTS & MENTIONS")
    SettingsCard {
        SettingsToggleRow(
            title = "Android Push Notifications (Mentions & DMs)",
            subtitle = "Show system notifications when mentioned or messaged in other channels",
            checked = state.notificationsEnabled,
            onCheckedChange = { viewModel.setNotificationsEnabled(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "In-App Sound Effects",
            subtitle = "Play subtle chimes for mentions and voice events",
            checked = state.soundEffectsEnabled,
            onCheckedChange = { viewModel.setSoundEffectsEnabled(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Highlight Mentions",
            subtitle = "Tint messages that mention you or @everyone/@here",
            checked = state.highlightMentions,
            onCheckedChange = { viewModel.setHighlightMentions(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "SilentMessageToggle (@silent)",
            subtitle = "Show a bell-off button in the composer to send silent messages",
            checked = RencordRegistry.SILENT_MESSAGE_TOGGLE in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.SILENT_MESSAGE_TOGGLE, it) }
        )
    }
}

@Composable
private fun AppearanceSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onOpenNitroThemes: () -> Unit
) {
    val palette = LocalRustCordPalette.current

    // Live Chat Preview Card (authentic RustCord Appearance preview!)
    SettingsSectionHeader("LIVE PREVIEW")
    LiveChatPreviewCard(state = state)

    SettingsSectionHeader("BASE THEME (DISCORD REFRESH)")
    val baseThemes = listOf(
        Triple("dark", "Dark", RustCordColors.DarkPalette),
        Triple("ash", "Ash", RustCordColors.AshPalette),
        Triple("onyx", "Onyx", RustCordColors.OnyxPalette),
        Triple("light", "Light", RustCordColors.LightPalette)
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        baseThemes.forEach { (key, label, preview) ->
            val selected = state.gradientThemeId < 0 && (state.themeMode == key || (key == "onyx" && state.themeMode == "amoled"))
            Surface(
                shape = RoundedCornerShape(palette.cardCornerDp.dp),
                color = preview.sidebarBg,
                modifier = Modifier
                    .weight(1f)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) palette.blurple else palette.divider,
                        shape = RoundedCornerShape(palette.cardCornerDp.dp)
                    )
                    .clickable {
                        viewModel.setGradientThemeId(-1)
                        viewModel.setThemeMode(key)
                    }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(preview.railBg).border(0.5.dp, preview.divider, CircleShape))
                        Box(Modifier.size(12.dp).clip(CircleShape).background(preview.chatBg).border(0.5.dp, preview.divider, CircleShape))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        label,
                        color = preview.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }

    // Nitro Gradient Shortcut Card
    val activeGrad = RustCordColors.gradientById(state.gradientThemeId)
    SettingsCard {
        SettingsNavRow(
            icon = Icons.Rounded.AutoAwesome,
            title = "Nitro Client Themes (24 Gradients)",
            subtitle = activeGrad?.let { "Active: ${it.name}" } ?: "Sunset, Chroma Glow, Aurora, Crimson Moon, Hanami...",
            badge = activeGrad?.name ?: "Browse",
            onClick = onOpenNitroThemes
        )
    }

    SettingsSectionHeader("UI THEME STYLE (RUSTCORD)")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(
            Triple("classic", "Classic", "Discord's crisp corners and layout."),
            Triple("pill", "Pill / Rounded", "Softer macOS-inspired pill cards & buttons.")
        ).forEach { (key, title, desc) ->
            val selected = state.uiTheme == key
            Surface(
                shape = RoundedCornerShape(if (key == "pill") 20.dp else 10.dp),
                color = palette.sidebarBg,
                modifier = Modifier
                    .weight(1f)
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) palette.blurple else palette.divider,
                        RoundedCornerShape(if (key == "pill") 20.dp else 10.dp)
                    )
                    .clickable { viewModel.setUiTheme(key) }
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(desc, color = palette.textMuted, fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        }
    }

    SettingsSectionHeader("ACCENT COLOR")
    SettingsCard {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
        ) {
            items(RustCordColors.AccentOptions) { (key, label, color) ->
                val selected = state.accentColor == key
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { viewModel.setAccentColor(key) }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = if (selected) 2.5.dp else 0.dp,
                                color = if (selected) palette.textPrimary else Color.Transparent,
                                shape = CircleShape
                            )
                    ) {
                        if (selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(label, color = palette.textSecondary, fontSize = 11.sp)
                }
            }
        }
    }

    SettingsSectionHeader("MESSAGE DENSITY & AVATARS")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Message Spacing", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("compact" to "Compact", "cozy" to "Cozy", "spacious" to "Spacious").forEach { (key, label) ->
                    val sel = state.messageDensity == key
                    FilterChip(
                        selected = sel,
                        onClick = { viewModel.setMessageDensity(key) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Text("Avatar Shape", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("circle" to "Circle", "rounded" to "Rounded Square").forEach { (key, label) ->
                    val sel = state.avatarShape == key
                    FilterChip(
                        selected = sel,
                        onClick = { viewModel.setAvatarShape(key) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveChatPreviewCard(state: RustCordUiState) {
    val palette = LocalRustCordPalette.current
    val avatarShape = if (state.avatarShape == "rounded") RoundedCornerShape(10.dp) else CircleShape
    val showDot = state.roleColorMode == "dot" || state.roleColorMode == "both" ||
        RencordRegistry.BETTER_ROLE_DOT in state.enabledPlugins
    val colorName = state.roleColorMode != "dot"
    val showUsername = RencordRegistry.SHOW_ME_YOUR_NAME in state.enabledPlugins
    val fontSize = (14f * state.fontScale).sp
    val vertPad = when (state.messageDensity) {
        "compact" -> 6.dp
        "spacious" -> 14.dp
        else -> 10.dp
    }

    Surface(
        shape = RoundedCornerShape(palette.cardCornerDp.dp),
        color = palette.chatBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.divider, RoundedCornerShape(palette.cardCornerDp.dp))
    ) {
        Column(
            modifier = Modifier
                .let { m -> palette.backdropBrush()?.let { m.background(it) } ?: m }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(vertPad)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(34.dp).clip(avatarShape).background(Color(0xFFE65C39))
                ) {
                    Text("F", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            "Ferris",
                            color = if (colorName) Color(0xFFFF8C5A) else palette.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = fontSize
                        )
                        if (showDot) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF8C5A)))
                        }
                        if (showUsername) {
                            Text("@ferris_rs", color = palette.textMuted, fontSize = 11.sp)
                        }
                        MiniBadge("RUST", palette.elevatedBg)
                        Text(if (state.use24HourTime) "17:57" else "5:57 PM", color = palette.textMuted, fontSize = 11.sp)
                    }
                    Text(
                        "Welcome to RustCord — native Rust core, DAVE E2EE & Rencord plugins.",
                        color = palette.textPrimary,
                        fontSize = fontSize,
                        lineHeight = (19f * state.fontScale).sp
                    )
                }
            }
        }
    }
}

@Composable
private fun NitroThemesSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onFeedback: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current

    LiveChatPreviewCard(state = state)

    Surface(
        shape = RoundedCornerShape(palette.controlCornerDp.dp),
        color = if (state.gradientThemeId < 0) palette.blurple.copy(alpha = 0.22f) else palette.sidebarBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (state.gradientThemeId < 0) palette.blurple else palette.divider,
                RoundedCornerShape(palette.controlCornerDp.dp)
            )
            .clickable {
                viewModel.setGradientThemeId(-1)
                onFeedback("Reverted to base theme.")
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Icon(Icons.Rounded.FormatColorReset, contentDescription = null, tint = palette.textPrimary)
            Spacer(Modifier.width(10.dp))
            Text("None — Use Base Theme (${state.themeMode.replaceFirstChar { it.uppercase() }})", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (state.gradientThemeId < 0) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(18.dp))
            }
        }
    }

    val darkPresets = remember { RustCordColors.NitroGradients.filter { !it.isLight } }
    val lightPresets = remember { RustCordColors.NitroGradients.filter { it.isLight } }

    SettingsSectionHeader("DARK NITRO CLIENT THEMES (${darkPresets.size})")
    GradientPresetGrid(
        presets = darkPresets,
        activeId = state.gradientThemeId,
        onSelect = { preset ->
            viewModel.setGradientThemeId(preset.id)
            onFeedback("Applied ${preset.name} theme.")
        }
    )

    SettingsSectionHeader("LIGHT NITRO CLIENT THEMES (${lightPresets.size})")
    GradientPresetGrid(
        presets = lightPresets,
        activeId = state.gradientThemeId,
        onSelect = { preset ->
            viewModel.setGradientThemeId(preset.id)
            onFeedback("Applied ${preset.name} theme.")
        }
    )
}

@Composable
private fun GradientPresetGrid(
    presets: List<NitroGradientPreset>,
    activeId: Int,
    onSelect: (NitroGradientPreset) -> Unit
) {
    val palette = LocalRustCordPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.chunked(3).forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowItems.forEach { preset ->
                    val selected = preset.id == activeId
                    Surface(
                        shape = RoundedCornerShape(palette.cardCornerDp.dp),
                        color = palette.sidebarBg,
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) palette.blurple else palette.divider,
                                RoundedCornerShape(palette.cardCornerDp.dp)
                            )
                            .clickable { onSelect(preset) }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(preset.swatchBrush())
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                preset.name,
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AccessibilitySettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("TEXT READABILITY")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chat Font Scaling", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${(state.fontScale * 100).roundToInt()}%", color = palette.blurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Slider(
                value = state.fontScale,
                onValueChange = { viewModel.setFontScale(it) },
                valueRange = 0.85f..1.25f
            )
            Text(
                "Sample chat message at ${(state.fontScale * 100).roundToInt()}% scale.",
                color = palette.textSecondary,
                fontSize = (14f * state.fontScale).sp
            )
        }
    }

    SettingsSectionHeader("COLOR & CONTRAST")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Color Saturation", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${(state.saturation * 100).roundToInt()}%", color = palette.blurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Slider(
                value = state.saturation,
                onValueChange = { viewModel.setSaturation(it) },
                valueRange = 0.0f..1.0f
            )
        }
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "High Contrast Mode",
            subtitle = "Boosts text readability and surface border contrast",
            checked = state.highContrast,
            onCheckedChange = { viewModel.setHighContrast(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Reduced Motion",
            subtitle = "Minimizes animations across chat and drawers",
            checked = state.reducedMotion,
            onCheckedChange = { viewModel.setReducedMotion(it) }
        )
    }

    SettingsSectionHeader("ROLE COLORS")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("How role colors appear on usernames in chat", color = palette.textMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("name" to "In Name", "dot" to "Role Dot", "both" to "Both").forEach { (key, label) ->
                    FilterChip(
                        selected = state.roleColorMode == key,
                        onClick = { viewModel.setRoleColorMode(key) },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceVideoSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("ENCRYPTION & ENGINE")
    SettingsCard {
        SettingsInfoRow("Audio Transport", "AEAD XChaCha20-Poly1305 + Opus 48 kHz", valueColor = palette.online)
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("End-to-End Encryption", "DAVE MLS Protocol (Audio & H.264 Video)", valueColor = palette.online)
    }

    SettingsSectionHeader("VOICE INPUT & QUALITY")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Voice Activity Threshold (VAD)", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${state.voiceVadThreshold.roundToInt()}", color = palette.blurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Slider(
                value = state.voiceVadThreshold,
                onValueChange = { viewModel.setVoiceVadThreshold(it) },
                valueRange = 80f..800f
            )
            Spacer(Modifier.height(6.dp))
            Text("Opus Audio Bitrate", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(32, 48, 64, 96).forEach { kbps ->
                    FilterChip(
                        selected = state.voiceBitrateKbps == kbps,
                        onClick = { viewModel.setVoiceBitrateKbps(kbps) },
                        label = { Text("${kbps}k", fontSize = 12.sp) }
                    )
                }
            }
        }
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Auto-Mute on Voice Join",
            subtitle = "Start muted whenever you connect to a voice channel",
            checked = state.autoMuteOnVoiceJoin,
            onCheckedChange = { viewModel.setAutoMuteOnVoiceJoin(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Noise Suppression (NS)",
            subtitle = "Hardware background noise reduction on microphone input",
            checked = state.voiceNoiseSuppression,
            onCheckedChange = { viewModel.setVoiceNoiseSuppression(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Echo Cancellation (AEC)",
            subtitle = "Cancel speaker playback bleed during hands-free calls",
            checked = state.voiceEchoCancellation,
            onCheckedChange = { viewModel.setVoiceEchoCancellation(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "Automatic Gain Control (AGC)",
            subtitle = "Normalize microphone loudness automatically",
            checked = state.voiceAutoGainControl,
            onCheckedChange = { viewModel.setVoiceAutoGainControl(it) }
        )
    }

    SettingsSectionHeader("VIDEO STREAMING (H.264)")
    SettingsCard {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Default Camera & Screen Share Quality", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoQualityPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = state.voiceVideoQuality == preset,
                        onClick = { viewModel.setVoiceVideoQuality(preset) },
                        label = { Text("${preset.label} • ${preset.fps}fps", fontSize = 12.sp) }
                    )
                }
            }
        }
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "CallTimer (Rencord)",
            subtitle = "Show elapsed call duration in Voice Connected bar",
            checked = RencordRegistry.CALL_TIMER in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.CALL_TIMER, it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "VoiceChatDoubleClick (Rencord)",
            subtitle = "Require tapping a voice channel twice to join",
            checked = RencordRegistry.VOICE_CHAT_DOUBLE_CLICK in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.VOICE_CHAT_DOUBLE_CLICK, it) }
        )
    }
}

@Composable
private fun LanguageTimeSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("TIME FORMATTING")
    SettingsCard {
        SettingsToggleRow(
            title = "Use 24-Hour Clock",
            subtitle = "Display message timestamps as 17:45 instead of 5:45 PM",
            checked = state.use24HourTime,
            onCheckedChange = { viewModel.setUse24HourTime(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "CopyMessageTimestamp (Rencord)",
            subtitle = "Adds 'Copy Discord Timestamp (<t:...:F>)' to message menu",
            checked = RencordRegistry.COPY_MESSAGE_TIMESTAMP in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.COPY_MESSAGE_TIMESTAMP, it) }
        )
    }
}

@Composable
private fun RencordPluginsSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedCategory: RencordCategory?,
    onCategoryChange: (RencordCategory?) -> Unit,
    onFeedback: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current

    Surface(
        shape = RoundedCornerShape(palette.cardCornerDp.dp),
        color = palette.blurple.copy(alpha = 0.16f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.blurple.copy(alpha = 0.45f), RoundedCornerShape(palette.cardCornerDp.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Icon(Icons.Rounded.Extension, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Rencord Built-In Mod System", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "${state.enabledPlugins.size} of ${RencordRegistry.ALL_PLUGINS.size} plugins active • Native Kotlin/Rust",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            }
            TextButton(onClick = {
                RencordRegistry.ALL_PLUGINS.forEach { p ->
                    viewModel.toggleRencordPlugin(p.id, p.defaultEnabled)
                }
                onFeedback("Rencord plugins reset to defaults.")
            }) {
                Text("Defaults", color = palette.blurple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Filter Rencord plugins...", color = palette.textMuted, fontSize = 14.sp) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = palette.textMuted)
                }
            }
        },
        shape = RoundedCornerShape(palette.controlCornerDp.dp),
        modifier = Modifier.fillMaxWidth()
    )

    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { onCategoryChange(null) },
                label = { Text("All (${RencordRegistry.ALL_PLUGINS.size})", fontSize = 12.sp) }
            )
        }
        items(RencordCategory.entries) { cat ->
            FilterChip(
                selected = selectedCategory == cat,
                onClick = { onCategoryChange(if (selectedCategory == cat) null else cat) },
                label = { Text(cat.label, fontSize = 12.sp) }
            )
        }
    }

    val q = query.trim().lowercase()
    val filtered = RencordRegistry.ALL_PLUGINS.filter { p ->
        (selectedCategory == null || p.category == selectedCategory) &&
            (q.isEmpty() || p.name.lowercase().contains(q) || p.description.lowercase().contains(q))
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        filtered.forEach { plugin ->
            val enabled = plugin.id in state.enabledPlugins
            val badgeColor = when (plugin.category) {
                RencordCategory.PRIVACY -> Color(0xFF23A55A)
                RencordCategory.CHAT -> Color(0xFF5865F2)
                RencordCategory.UI -> Color(0xFFEB459E)
                RencordCategory.VOICE -> Color(0xFFF0B232)
                RencordCategory.DEVELOPER -> Color(0xFF00B0F4)
            }
            Surface(
                shape = RoundedCornerShape(palette.cardCornerDp.dp),
                color = palette.sidebarBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (enabled) palette.blurple.copy(alpha = 0.55f) else palette.divider.copy(alpha = 0.7f),
                        RoundedCornerShape(palette.cardCornerDp.dp)
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(plugin.name, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            MiniBadge(plugin.category.label.uppercase(), badgeColor.copy(alpha = 0.25f), badgeColor)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(plugin.description, color = palette.textMuted, fontSize = 12.sp, lineHeight = 16.sp)
                        if (plugin.id == RencordRegistry.TEXT_REPLACE && enabled) {
                            TextReplaceRulesEditor(state.textReplaceRules, viewModel::setTextReplaceRules)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { viewModel.toggleRencordPlugin(plugin.id, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TextReplaceRulesEditor(rules: String, onChange: (String) -> Unit) {
    var draft by remember { mutableStateOf(rules) }
    OutlinedTextField(
        value = draft,
        onValueChange = {
            draft = it
            onChange(it)
        },
        label = { Text("One rule per line: find => replace", fontSize = 11.sp) },
        minLines = 2,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    )
}

@Composable
private fun SystemBackupSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onExport: () -> Unit,
    onImportClick: () -> Unit,
    onResetClick: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("LIVE DIAGNOSTICS")
    SettingsCard {
        val gwLabel = when (state.connectionStatus) {
            ConnectionStatus.CONNECTED -> "Connected (Live Gateway)"
            ConnectionStatus.CONNECTING -> "Connecting..."
            ConnectionStatus.RECONNECTING -> "Reconnecting..."
            ConnectionStatus.DISCONNECTED -> "Disconnected"
            ConnectionStatus.AUTH_FAILED -> "Authentication Failed"
        }
        val gwColor = if (state.connectionStatus == ConnectionStatus.CONNECTED) palette.online else palette.idle
        SettingsInfoRow("Gateway Status", gwLabel, valueColor = gwColor)
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Servers / DMs Loaded", "${state.guilds.size} servers • ${state.dmChannels.size} DMs")
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Bookmarks / Favorites", "${state.bookmarkedMessages.size} bookmarks • ${state.favoriteChannels.size} favorites")
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Voice Engine", if (state.activeVoiceChannel != null) "Active (${state.voicePingMs} ms)" else "Standby")
    }

    SettingsSectionHeader("MAINTENANCE & BACKUP")
    SettingsCard {
        SettingsActionRow(
            icon = Icons.Rounded.Sync,
            title = "Reconnect Gateway",
            subtitle = "Restart the Rust WebSocket session",
            onClick = {
                viewModel.reconnectGateway()
                onFeedback("Reconnecting to Discord Gateway...")
            }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsActionRow(
            icon = Icons.Rounded.CleaningServices,
            title = "Clear Message Cache",
            subtitle = "Flush cached messages and refetch active channel",
            onClick = {
                viewModel.clearCache()
                onFeedback("Cache cleared.")
            }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsActionRow(
            icon = Icons.Rounded.Upload,
            title = "Export Settings JSON",
            subtitle = "Copy all preferences, theme & Rencord plugins as JSON",
            onClick = onExport
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsActionRow(
            icon = Icons.Rounded.Download,
            title = "Import Settings JSON",
            subtitle = "Restore settings from an exported JSON backup",
            onClick = onImportClick
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsActionRow(
            icon = Icons.Rounded.RestartAlt,
            title = "Reset Settings to Defaults",
            subtitle = "Restore default theme, voice, and Rencord settings",
            tint = palette.dnd,
            onClick = onResetClick
        )
    }
}

@Composable
private fun DeveloperSettingsPage(
    state: RustCordUiState,
    viewModel: RustCordViewModel
) {
    val palette = LocalRustCordPalette.current
    SettingsSectionHeader("DEVELOPER TOOLS")
    SettingsCard {
        SettingsToggleRow(
            title = "Developer Mode",
            subtitle = "Enables Copy ID actions on messages, channels, and users",
            checked = state.developerMode,
            onCheckedChange = { viewModel.setDeveloperMode(it) }
        )
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsToggleRow(
            title = "ViewRaw (Rencord)",
            subtitle = "Adds 'View Raw JSON' to message long-press actions",
            checked = RencordRegistry.VIEW_RAW in state.enabledPlugins,
            onCheckedChange = { viewModel.toggleRencordPlugin(RencordRegistry.VIEW_RAW, it) }
        )
    }

    SettingsSectionHeader("RUNTIME INFO")
    SettingsCard {
        SettingsInfoRow("App Version", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Native Rust Bridge", "40 JNI endpoints • arm64-v8a / armeabi-v7a")
        HorizontalDivider(color = palette.divider.copy(alpha = 0.5f), thickness = 0.5.dp)
        SettingsInfoRow("Active Rencord Plugins", "${state.enabledPlugins.size} enabled")
    }
}

@Composable
private fun AboutRustCordPage(state: RustCordUiState) {
    val palette = LocalRustCordPalette.current
    Surface(
        shape = RoundedCornerShape(palette.cardCornerDp.dp),
        color = palette.sidebarBg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.divider, RoundedCornerShape(palette.cardCornerDp.dp))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(palette.blurple, Color(0xFFE65C39))))
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text("RustCord Android", color = palette.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text("v${BuildConfig.VERSION_NAME} • Native Rust + Jetpack Compose", color = palette.textMuted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                "A fast, native Discord client powered by a Rust JNI core (Tokio, TLS fingerprinting, DAVE E2EE, RFC 6184 H.264 video) with Rencord built-in plugins and 24 official Nitro client themes.",
                color = palette.textSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniBadge("RUST CORE", Color(0xFFE65C39).copy(alpha = 0.25f), Color(0xFFFF8C5A))
                MiniBadge("DAVE E2EE", palette.online.copy(alpha = 0.22f), palette.online)
                MiniBadge("${state.enabledPlugins.size} RENCORD", palette.blurple.copy(alpha = 0.25f), palette.blurple)
            }
        }
    }
}

@Composable
private fun MiniBadge(
    text: String,
    bg: Color,
    fg: Color = Color.White
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalRustCordPalette.current
    Surface(
        shape = RoundedCornerShape(palette.cardCornerDp.dp),
        color = palette.sidebarBg.copy(alpha = if (palette.hasGradient) 0.88f else 1f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.divider.copy(alpha = 0.7f), RoundedCornerShape(palette.cardCornerDp.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String? = null,
    showSubtitle: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 17.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            if (showSubtitle) Text(subtitle, color = palette.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            MiniBadge(badge, palette.elevatedBg, palette.textSecondary)
        }
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SettingsInfoRow(
    label: String,
    value: String,
    valueColor: Color? = null
) {
    val palette = LocalRustCordPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, color = palette.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            value,
            color = valueColor ?: palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsToggleRow(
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
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val fg = tint ?: palette.textPrimary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = palette.textMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ProfilePreviewAndTag(state: RustCordUiState, name: String, onFeedback: (String) -> Unit, onTagChanged: () -> Unit) {
    val palette = LocalRustCordPalette.current
    val user = state.currentUser ?: return
    var picking by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            UserAvatar(user, size = 80)
            if (state.customStatusText.isNotBlank()) {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.elevatedBg,
                    modifier = Modifier.padding(start = 10.dp)
                ) { Text(state.customStatusText, color = palette.textPrimary, modifier = Modifier.padding(12.dp)) }
            }
        }
        Text(name, color = palette.textPrimary, fontSize = 24.sp)
        Text(listOfNotNull(user.username, user.serverTag).joinToString("   "), color = palette.textSecondary, fontSize = 13.sp)
        androidx.compose.material3.OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Server Tag: " + (chosen ?: user.serverTag ?: "None"))
        }
    }
    if (picking) {
        fun pick(guildId: String, label: String) {
            picking = false
            scope.launch {
                app.rustcord.android.RustCordBridge.setServerTag(guildId)
                    .onSuccess { chosen = label; onTagChanged(); onFeedback("Server tag updated.") }
                    .onFailure { onFeedback("Couldn't set that tag: ${it.message}") }
            }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Server Tag") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    item { androidx.compose.material3.TextButton(onClick = { pick("", "None") }) { Text("None") } }
                    items(state.guilds.size) { n ->
                        val guild = state.guilds[n]
                        androidx.compose.material3.TextButton(onClick = { pick(guild.id, guild.name) }) { Text(guild.name) }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { picking = false }) { Text("Cancel") } }
        )
    }
}
