package app.rustcord.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

private val INVITE_CODE_REGEX = Regex(
    """(?:https?://)?(?:www\.)?(?:discord\.gg|discord\.com/invite|discordapp\.com/invite)/([A-Za-z0-9-]+)""",
    RegexOption.IGNORE_CASE
)

fun extractInviteCodes(content: String): List<String> {
    if (!content.contains("discord", ignoreCase = true)) return emptyList()
    return INVITE_CODE_REGEX.findAll(content).map { it.groupValues[1] }.distinct().take(2).toList()
}

@Composable
fun InlineInviteCard(
    code: String,
    info: DiscordInviteInfo?,
    alreadyInGuild: Boolean,
    onRequestFetch: (String) -> Unit,
    onJoin: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    LaunchedEffect(code) {
        if (info == null) onRequestFetch(code)
    }

    Surface(
        shape = RoundedCornerShape(palette.cardCornerDp.dp),
        color = palette.sidebarBg,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .border(1.dp, palette.divider, RoundedCornerShape(palette.cardCornerDp.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "YOU'VE BEEN INVITED TO JOIN A SERVER",
                color = palette.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (info?.guildIconUrl != null) {
                    AsyncImage(
                        model = info.guildIconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.blurple)
                    ) {
                        Text(
                            text = (info?.guildName?.firstOrNull() ?: 'D').uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = info?.guildName ?: "discord.gg/$code",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (info != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (info.approximatePresenceCount > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(palette.online))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${info.approximatePresenceCount} Online", color = palette.textMuted, fontSize = 11.sp)
                                }
                            }
                            if (info.approximateMemberCount > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(palette.offline))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${info.approximateMemberCount} Members", color = palette.textMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    } else {
                        Text("Loading invite preview…", color = palette.textMuted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onJoin(code) },
                    enabled = !alreadyInGuild,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (alreadyInGuild) palette.elevatedBg else palette.online,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(palette.controlCornerDp.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (alreadyInGuild) "Joined" else "Join",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun JoinServerAndFolderDialog(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onPreviewInvite: (String) -> Unit,
    onAcceptInvite: (String) -> Unit,
    onCreateFolder: (String, Long, List<String>) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onCreateServer: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var tab by remember { mutableStateOf(0) } // 0 = Join Server, 1 = Server Folders
    var inviteInput by remember { mutableStateOf("") }
    var serverName by remember { mutableStateOf("") }
    var folderName by remember { mutableStateOf("") }
    var selectedGuildIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedColor by remember { mutableStateOf(0xFF5865F2L) }

    val cleanCode = remember(inviteInput) {
        inviteInput.trim()
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("www.").removePrefix("discord.gg/")
            .removePrefix("discord.com/invite/")
            .substringBefore("?").substringBefore("/").trim()
    }
    val preview = state.inviteCache[cleanCode]

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (tab) { 0 -> "Join a Server"; 2 -> "Create a Server"; else -> "Server Folders" },
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("Create", fontSize = 12.sp) })
                    FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Join Invite", fontSize = 12.sp) })
                    FilterChip(selected = false, onClick = { onDismiss(); ServerFlows.discover = true }, label = { Text("Discover", fontSize = 12.sp) })
                    FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Folders (${state.serverFolders.size})", fontSize = 12.sp) })
                }
            }
        },
        text = {
            if (tab == 2) {
                OutlinedTextField(
                    value = serverName,
                    onValueChange = { serverName = it.take(100) },
                    singleLine = true,
                    label = { Text("Server Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (tab == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = inviteInput,
                        onValueChange = { inviteInput = it },
                        singleLine = true,
                        label = { Text("Invite Link or Code") },
                        placeholder = { Text("discord.gg/rust", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (cleanCode.length >= 2) {
                        OutlinedButton(
                            onClick = { onPreviewInvite(cleanCode) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Preview, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Preview Invite")
                        }
                    }
                    if (preview != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.elevatedBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(preview.guildName, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "${preview.approximatePresenceCount} online • ${preview.approximateMemberCount} members",
                                    color = palette.textMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.serverFolders.isNotEmpty()) {
                        state.serverFolders.forEach { folder ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.elevatedBg)
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(folder.colorHex), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folder.name, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${folder.guildIds.size} servers", color = palette.textMuted, fontSize = 11.sp)
                                }
                                IconButton(onClick = { onDeleteFolder(folder.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = palette.dnd, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = folderName,
                        onValueChange = { folderName = it },
                        singleLine = true,
                        label = { Text("New Folder Name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0xFF5865F2L, 0xFF23A55AL, 0xFFEB459EL, 0xFFF0B232L, 0xFFED4245L, 0xFF00B0F4L).forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(if (selectedColor == hex) 2.dp else 0.dp, palette.textPrimary, CircleShape)
                                    .clickable { selectedColor = hex }
                            )
                        }
                    }
                    Text("Select servers:", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    state.guilds.take(20).forEach { g ->
                        val picked = g.id in selectedGuildIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGuildIds = if (picked) selectedGuildIds - g.id else selectedGuildIds + g.id
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Checkbox(checked = picked, onCheckedChange = {
                                selectedGuildIds = if (picked) selectedGuildIds - g.id else selectedGuildIds + g.id
                            })
                            Text(g.name, color = palette.textPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (tab == 2) {
                Button(
                    onClick = { onCreateServer(serverName) },
                    enabled = serverName.trim().length >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple)
                ) { Text("Create Server") }
            } else if (tab == 0) {
                Button(
                    onClick = { onAcceptInvite(cleanCode) },
                    enabled = cleanCode.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.online)
                ) { Text("Join Server") }
            } else {
                Button(
                    onClick = {
                        onCreateFolder(folderName, selectedColor, selectedGuildIds.toList())
                        folderName = ""
                        selectedGuildIds = emptySet()
                    },
                    enabled = folderName.isNotBlank() && selectedGuildIds.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.blurple)
                ) { Text("Create Folder") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = palette.textSecondary) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerInfoAndSettingsSheet(
    state: RustCordUiState,
    viewModel: RustCordViewModel,
    onDismiss: () -> Unit
) {
    val guild = state.guilds.firstOrNull { it.id == state.selectedGuildId } ?: return
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current
    val channels = state.guildChannels[guild.id].orEmpty()
    val roles = state.guildRoles[guild.id].orEmpty()
    val isMuted = guild.id in state.mutedGuildIds

    var inviteMaxAge by remember { mutableStateOf(86400) }
    var newChannelName by remember { mutableStateOf("") }
    var newChannelType by remember { mutableStateOf(0) } // 0 = Text, 2 = Voice, 15 = Forum
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var showBansSection by remember { mutableStateOf(false) }
    var showAuditSection by remember { mutableStateOf(false) }
    var showRolesSection by remember { mutableStateOf(false) }
    var newRoleName by remember { mutableStateOf("") }
    var newRoleColor by remember { mutableStateOf(0x5865F2) }
    val bans = state.guildBans[guild.id].orEmpty()
    val auditEntries = state.guildAuditLogs[guild.id].orEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (guild.iconUrl != null) {
                    AsyncImage(
                        model = guild.iconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(palette.blurple)
                    ) {
                        Text(guild.initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(guild.name, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    val details = state.guildDetails[guild.id]
                    if (details != null && app.rustcord.android.RencordRegistry.SERVER_DETAILS in state.enabledPlugins) {
                        val created = guild.id.toLongOrNull()?.let {
                            java.text.DateFormat.getDateInstance().format(java.util.Date((it shr 22) + 1420070400000L))
                        }.orEmpty()
                        Text(
                            "${details.members} members · ${details.online} online\n" +
                                "Level ${details.boostTier} · ${details.boosts} boosts · Created $created" +
                                if (details.description.isBlank()) "" else "\n${details.description}",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        "${channels.size} channels • ${roles.size} roles",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = { clipboard.setText(AnnotatedString(guild.id)) }) {
                    Icon(Icons.Rounded.Tag, contentDescription = "Copy Server ID", tint = palette.textSecondary)
                }
            }

            // Mute Server Toggle
            Surface(
                shape = RoundedCornerShape(palette.cardCornerDp.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.toggleMuteGuild(guild.id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        if (isMuted) Icons.Rounded.NotificationsOff else Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (isMuted) palette.dnd else palette.textPrimary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mute Server", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(if (isMuted) "Notifications suppressed for this server" else "Receive normal notifications", color = palette.textMuted, fontSize = 12.sp)
                    }
                    Switch(checked = isMuted, onCheckedChange = { viewModel.toggleMuteGuild(guild.id) })
                }
            }

            // Create Invite Card
            Surface(
                shape = RoundedCornerShape(palette.cardCornerDp.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CREATE SERVER INVITE", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1800 to "30m", 3600 to "1h", 86400 to "24h", 604800 to "7d", 0 to "Never").forEach { (sec, label) ->
                            FilterChip(
                                selected = inviteMaxAge == sec,
                                onClick = { inviteMaxAge = sec },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                    val inviteTargetChannel = state.selectedChannel?.takeIf { it.guildId == guild.id }
                        ?: channels.firstOrNull { it.type == 0 || it.type == 5 }
                    Button(
                        onClick = {
                            inviteTargetChannel?.let { ch ->
                                viewModel.createChannelInvite(ch.id, maxAge = inviteMaxAge)
                            }
                        },
                        enabled = inviteTargetChannel != null,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate Invite Link")
                    }
                    state.lastCreatedInviteUrl?.let { url ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.inputBg)
                                .clickable { clipboard.setText(AnnotatedString(url)) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(url, color = palette.online, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Create Channel Card
            Surface(
                shape = RoundedCornerShape(palette.cardCornerDp.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CREATE CHANNEL", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = newChannelType == 0, onClick = { newChannelType = 0 }, label = { Text("Text", fontSize = 11.5.sp) })
                        FilterChip(selected = newChannelType == 2, onClick = { newChannelType = 2 }, label = { Text("Voice", fontSize = 11.5.sp) })
                        FilterChip(selected = newChannelType == 15, onClick = { newChannelType = 15 }, label = { Text("Forum", fontSize = 11.5.sp) })
                        FilterChip(selected = newChannelType == 4, onClick = { newChannelType = 4 }, label = { Text("Category", fontSize = 11.5.sp) })
                    }
                    OutlinedTextField(
                        value = newChannelName,
                        onValueChange = { newChannelName = it },
                        singleLine = true,
                        placeholder = { Text("new-channel-name", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.createGuildChannel(guild.id, newChannelName, newChannelType)
                            newChannelName = ""
                        },
                        enabled = newChannelName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Channel")
                    }
                }
            }

            // Discovery: Scheduled Server Events button
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.blurple.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        viewModel.openServerEventsSheet()
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.Event, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Scheduled Server Events", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("View upcoming voice, stage & external events", color = palette.textMuted, fontSize = 11.5.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.textSecondary)
                }
            }

            // Server Management: Role Manager (Create & Delete Roles)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRolesSection = !showRolesSection }
                    ) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Role Manager (${roles.size})", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Icon(
                            if (showRolesSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.textMuted
                        )
                    }
                    if (showRolesSection) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newRoleName,
                                onValueChange = { newRoleName = it },
                                placeholder = { Text("New role name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    viewModel.createGuildRole(guild.id, newRoleName, newRoleColor)
                                    newRoleName = ""
                                },
                                enabled = newRoleName.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple)
                            ) { Text("Add") }
                        }
                        val swatches = listOf(0x5865F2, 0x23A55A, 0xF0B232, 0xF23F43, 0xEB459E, 0x1ABC9C)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            swatches.forEach { hex ->
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF000000L or hex.toLong()))
                                        .border(
                                            if (newRoleColor == hex) 2.dp else 0.dp,
                                            Color.White,
                                            CircleShape
                                        )
                                        .clickable { newRoleColor = hex }
                                )
                            }
                        }
                        roles.filter { it.name != "@everyone" }.take(25).forEach { role ->
                            val rColor = if (role.color != 0) Color(0xFF000000L or role.color.toLong()) else palette.textMuted
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            ) {
                                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(rColor))
                                Spacer(Modifier.width(8.dp))
                                Text(role.name, color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = { viewModel.deleteGuildRole(guild.id, role.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete role", tint = palette.dnd, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Moderation: Bans List (with Unban)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showBansSection = !showBansSection
                                if (showBansSection && !state.guildBans.containsKey(guild.id)) {
                                    viewModel.loadGuildBans(guild.id)
                                }
                            }
                    ) {
                        Icon(Icons.Rounded.Gavel, contentDescription = null, tint = palette.dnd, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Bans List", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (state.guildBans.containsKey(guild.id)) {
                            Text("${bans.size}", color = palette.textMuted, fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                        }
                        Icon(
                            if (showBansSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.textMuted
                        )
                    }
                    if (showBansSection) {
                        if (state.isLoadingBans) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.blurple)
                        } else if (bans.isEmpty()) {
                            Text("No banned users (or missing Ban Members permission).", color = palette.textMuted, fontSize = 12.sp)
                        } else {
                            bans.take(25).forEach { ban ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                ) {
                                    UserAvatar(ban.user, size = 28)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ban.user.displayName, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        ban.reason?.takeIf { it.isNotBlank() }?.let { r ->
                                            Text(r, color = palette.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    TextButton(onClick = { viewModel.unbanMember(guild.id, ban.user.id) }) {
                                        Text("Unban", color = palette.online, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Moderation: Audit Log
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showAuditSection = !showAuditSection
                                if (showAuditSection && !state.guildAuditLogs.containsKey(guild.id)) {
                                    viewModel.loadGuildAuditLogs(guild.id)
                                }
                            }
                    ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Audit Log", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Icon(
                            if (showAuditSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.textMuted
                        )
                    }
                    if (showAuditSection) {
                        if (state.isLoadingAuditLogs) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.blurple)
                        } else if (auditEntries.isEmpty()) {
                            Text("No audit entries (or missing View Audit Log permission).", color = palette.textMuted, fontSize = 12.sp)
                        } else {
                            auditEntries.take(20).forEach { entry ->
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            entry.actionLabel,
                                            color = palette.blurple,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        entry.actorName?.let { actor ->
                                            Text(" • by $actor", color = palette.textSecondary, fontSize = 11.5.sp)
                                        }
                                    }
                                    entry.reason?.takeIf { it.isNotBlank() }?.let { r ->
                                        Text("Reason: $r", color = palette.textMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(onClick = { ServerFlows.setupGuildId = guild.id }, modifier = Modifier.fillMaxWidth()) {
                Text("Rules & server setup")
            }
            OutlinedButton(onClick = { ServerFlows.adminGuildId = guild.id }, modifier = Modifier.fillMaxWidth()) {
                Text("Notifications & server tools")
            }

            // Danger Zone: Leave Server
            OutlinedButton(
                onClick = { showLeaveConfirm = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dnd),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Leave ${guild.name}", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = palette.sidebarBg,
            title = { Text("Leave ${guild.name}?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("You won't be able to rejoin unless you receive a new invite.", color = palette.textSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirm = false
                        viewModel.leaveGuild(guild.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.dnd)
                ) { Text("Leave") }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text("Cancel", color = palette.textSecondary) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GifPickerSheet(
    state: RustCordUiState,
    onSearch: (String) -> Unit,
    onSelectGif: (GifSearchResult) -> Unit,
    onToggleFavorite: (GifSearchResult) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    var showFavs by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 560.dp)
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GIF Picker", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                FilterChip(selected = !showFavs, onClick = { showFavs = false }, label = { Text("Tenor", fontSize = 12.sp) })
                FilterChip(selected = showFavs, onClick = { showFavs = true }, label = { Text("Favorites (${state.favoriteGifs.size})", fontSize = 12.sp) })
            }

            if (!showFavs) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search Tenor GIFs…", color = palette.textMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted) },
                    trailingIcon = {
                        TextButton(onClick = { onSearch(query) }) {
                            Text("Go", color = palette.blurple, fontWeight = FontWeight.Bold)
                        }
                    },
                    shape = RoundedCornerShape(palette.controlCornerDp.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val itemsToShow = if (showFavs) state.favoriteGifs else state.gifSearchResults
            if (state.isSearchingGifs && !showFavs) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.blurple)
                }
            } else if (itemsToShow.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (showFavs) "Star any GIF to save it to Favorites." else "No GIFs found. Try searching above!",
                        color = palette.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(itemsToShow.distinctBy { it.url }, key = { it.url }) { gif ->
                        val isFav = state.favoriteGifs.any { it.url == gif.url }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(126.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.elevatedBg)
                                .clickable { onSelectGif(gif) }
                        ) {
                            AsyncImage(
                                model = gif.previewUrl,
                                contentDescription = gif.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            IconButton(
                                onClick = { onToggleFavorite(gif) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                            ) {
                                Icon(
                                    if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "Favorite GIF",
                                    tint = if (isFav) Color(0xFFF0B232) else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun MemberModerationSection(
    user: DiscordUser,
    guildId: String?,
    currentUserId: String?,
    localFriendNick: String,
    onSaveFriendNick: (String) -> Unit,
    onSetServerNick: (String, String, String) -> Unit,
    onTimeout: (String, String, Int?) -> Unit,
    onKick: (String, String) -> Unit,
    onBan: (String, String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var friendNickInput by remember(user.id, localFriendNick) { mutableStateOf(localFriendNick) }
    var serverNickInput by remember(user.id) { mutableStateOf("") }
    var confirmAction by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        // Local Friend Nickname (ported from desktop RustCord friend_nickname.rs)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.elevatedBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("LOCAL FRIEND NICKNAME", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = friendNickInput,
                        onValueChange = { friendNickInput = it },
                        singleLine = true,
                        placeholder = { Text("Custom local alias…", color = palette.textMuted, fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { onSaveFriendNick(friendNickInput) }) {
                        Text("Save", fontSize = 12.sp)
                    }
                }
            }
        }

        // Guild Moderation Controls (only for other users inside a guild)
        if (guildId != null && user.id != currentUserId) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.elevatedBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("MODERATION ACTIONS", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = serverNickInput,
                            onValueChange = { serverNickInput = it },
                            singleLine = true,
                            placeholder = { Text("New server nickname…", color = palette.textMuted, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = {
                            onSetServerNick(guildId, user.id, serverNickInput)
                            serverNickInput = ""
                        }) { Text("Set", fontSize = 12.sp) }
                    }
                    Text("Timeout Duration", color = palette.textMuted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "1m", 5 to "5m", 10 to "10m", 60 to "1h").forEach { (mins, label) ->
                            AssistChip(
                                onClick = { onTimeout(guildId, user.id, mins) },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                        AssistChip(
                            onClick = { onTimeout(guildId, user.id, null) },
                            label = { Text("Clear", fontSize = 11.sp) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { confirmAction = "kick" },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.idle),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PersonRemove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kick", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { confirmAction = "ban" },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.dnd),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Gavel, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ban", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    confirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            containerColor = palette.sidebarBg,
            title = { Text("${action.replaceFirstChar { it.uppercase() }} ${user.displayName}?", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (action == "ban") "This will permanently ban @${user.username} from the server."
                    else "This will kick @${user.username} from the server.",
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmAction = null
                        if (guildId != null) {
                            if (action == "ban") onBan(guildId, user.id) else onKick(guildId, user.id)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.dnd)
                ) { Text(action.replaceFirstChar { it.uppercase() }) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) { Text("Cancel", color = palette.textSecondary) }
            }
        )
    }
}
