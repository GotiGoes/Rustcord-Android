package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerEventsSheet(
    guildName: String,
    events: List<DiscordScheduledEvent>,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Event, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Scheduled Events", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(guildName, color = palette.textMuted, fontSize = 12.sp)
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.blurple, strokeWidth = 2.dp)
                }
            } else if (events.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.elevatedBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Rounded.EventBusy, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No upcoming events scheduled.", color = palette.textMuted, fontSize = 13.5.sp)
                    }
                }
            } else {
                events.forEach { ev ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.elevatedBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ev.isLive) {
                                    Surface(shape = RoundedCornerShape(4.dp), color = palette.online) {
                                        Text(
                                            "LIVE",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    ev.startTime.take(16).replace("T", " "),
                                    color = palette.blurple,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Rounded.People, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("${ev.userCount}", color = palette.textMuted, fontSize = 12.sp)
                            }
                            Text(ev.name, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            ev.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                Text(desc, color = palette.textSecondary, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(ev.entityLabel, color = palette.textMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlashCommandBuilderSheet(
    commands: List<SlashCommandItem>,
    onInsertCommand: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    var selectedCmd by remember { mutableStateOf<SlashCommandItem?>(null) }
    var argsInput by remember { mutableStateOf("") }

    val builtIns = remember {
        listOf(
            SlashCommandItem("bi_shrug", "shrug", "Appends ¯\\_(ツ)_/¯ to your message", "/shrug [message]", true),
            SlashCommandItem("bi_tableflip", "tableflip", "Appends (╯°□°)╯︵ ┻━┻", "/tableflip [message]", true),
            SlashCommandItem("bi_unflip", "unflip", "Appends ┬─┬ノ( º _ ºノ)", "/unflip [message]", true),
            SlashCommandItem("bi_spoiler", "spoiler", "Marks your message as a spoiler", "/spoiler <message>", true),
            SlashCommandItem("bi_nick", "nick", "Change your nickname in this server", "/nick <new_nick>", true)
        )
    }

    val allCommands = remember(commands) { (builtIns + commands).distinctBy { it.name } }
    val filtered = remember(allCommands, query) {
        val q = query.trim().lowercase().removePrefix("/")
        if (q.isEmpty()) allCommands else allCommands.filter {
            it.name.lowercase().contains(q) || it.description.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 540.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Slash Command Builder", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }

            if (selectedCmd != null) {
                val cmd = selectedCmd!!
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.elevatedBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("/${cmd.name}", color = palette.blurple, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { selectedCmd = null; argsInput = "" }) { Text("Change") }
                        }
                        if (cmd.description.isNotBlank()) {
                            Text(cmd.description, color = palette.textSecondary, fontSize = 12.5.sp)
                        }
                        OutlinedTextField(
                            value = argsInput,
                            onValueChange = { argsInput = it },
                            label = { Text("Arguments (${cmd.usage})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val full = if (argsInput.isBlank()) "/${cmd.name}" else "/${cmd.name} ${argsInput.trim()}"
                                onInsertCommand(full)
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Insert Command", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    placeholder = { Text("Search slash commands...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filtered.take(40).forEach { cmd ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.elevatedBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedCmd = cmd }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("/${cmd.name}", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    if (cmd.isBuiltIn) {
                                        Text("BUILT-IN", color = palette.blurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (cmd.description.isNotBlank()) {
                                    Text(cmd.description, color = palette.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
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
fun MemberRoleAssignmentRow(
    guildRoles: List<DiscordRole>,
    assignedRoleIds: Set<String>,
    onToggleRole: (roleId: String, currentlyAssigned: Boolean) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val assignable = remember(guildRoles) { guildRoles.filter { it.name != "@everyone" }.take(20) }
    if (assignable.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ASSIGN / REMOVE ROLES", color = palette.textMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            assignable.forEach { role ->
                val active = role.id in assignedRoleIds
                val roleColor = if (role.color != 0) Color(0xFF000000L or role.color.toLong()) else palette.blurple
                FilterChip(
                    selected = active,
                    onClick = { onToggleRole(role.id, active) },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(roleColor)
                        )
                    },
                    label = { Text(role.name, fontSize = 11.5.sp) }
                )
            }
        }
    }
}
