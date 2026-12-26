package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.*
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePollSheet(
    channelName: String,
    onCreatePoll: (question: String, answers: List<Pair<String, String>>, durationHours: Int, allowMultiselect: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var question by remember { mutableStateOf("") }
    val answers = remember { mutableStateListOf(Pair("", ""), Pair("", "")) }
    var durationHours by remember { mutableStateOf(24) }
    var allowMultiselect by remember { mutableStateOf(false) }

    val durations = listOf(1 to "1h", 4 to "4h", 8 to "8h", 24 to "24h", 72 to "3d", 168 to "7d")
    val validCount = answers.count { it.first.isNotBlank() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Poll, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Create Poll", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("in #$channelName", color = palette.textMuted, fontSize = 12.sp)
                }
            }

            OutlinedTextField(
                value = question,
                onValueChange = { if (it.length <= 300) question = it },
                label = { Text("Question") },
                placeholder = { Text("Ask something...") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Text("ANSWERS (${answers.size}/10)", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)

            answers.forEachIndexed { idx, pair ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = pair.second,
                        onValueChange = { v -> if (v.length <= 4) answers[idx] = pair.copy(second = v) },
                        placeholder = { Text("😀") },
                        singleLine = true,
                        modifier = Modifier.width(64.dp)
                    )
                    OutlinedTextField(
                        value = pair.first,
                        onValueChange = { v -> if (v.length <= 55) answers[idx] = pair.copy(first = v) },
                        placeholder = { Text("Answer ${idx + 1}") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (answers.size > 2) {
                        IconButton(onClick = { answers.removeAt(idx) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (answers.size < 10) {
                TextButton(
                    onClick = { answers.add(Pair("", "")) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add another answer")
                }
            }

            Text("DURATION", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                durations.forEach { (hrs, label) ->
                    FilterChip(
                        selected = durationHours == hrs,
                        onClick = { durationHours = hrs },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Allow Multiple Answers", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Members can pick more than one option", color = palette.textMuted, fontSize = 11.5.sp)
                }
                Switch(checked = allowMultiselect, onCheckedChange = { allowMultiselect = it })
            }

            Button(
                onClick = { onCreatePoll(question, answers.toList(), durationHours, allowMultiselect) },
                enabled = question.isNotBlank() && validCount >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Post Poll", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupDmSheet(
    relationships: List<DiscordRelationship>,
    onCreateGroupDm: (recipientIds: List<String>, customName: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val friends = remember(relationships) { relationships.filter { it.isFriend } }
    val selectedIds = remember { mutableStateListOf<String>() }
    var groupName by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    val filtered = remember(friends, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) friends
        else friends.filter {
            it.user.displayName.lowercase().contains(q) || it.user.username.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GroupAdd, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("New Group DM", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Selected: ${selectedIds.size}/9 friends", color = palette.textMuted, fontSize = 12.sp)
                }
            }

            OutlinedTextField(
                value = groupName,
                onValueChange = { if (it.length <= 64) groupName = it },
                placeholder = { Text("Optional group name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                placeholder = { Text("Search friends...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (filtered.isEmpty()) {
                    Text(
                        "No friends found. Add friends first to create a Group DM.",
                        color = palette.textMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    filtered.forEach { rel ->
                        val isChecked = rel.user.id in selectedIds
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isChecked) palette.blurple.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    if (isChecked) selectedIds.remove(rel.user.id)
                                    else if (selectedIds.size < 9) selectedIds.add(rel.user.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            UserAvatar(rel.user, size = 32)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rel.user.displayName, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("@${rel.user.username}", color = palette.textMuted, fontSize = 11.5.sp)
                            }
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (checked && selectedIds.size < 9 && rel.user.id !in selectedIds) {
                                        selectedIds.add(rel.user.id)
                                    } else if (!checked) {
                                        selectedIds.remove(rel.user.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onCreateGroupDm(selectedIds.toList(), groupName) },
                enabled = selectedIds.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (selectedIds.size <= 1) "Open DM" else "Create Group DM (${selectedIds.size})",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditChannelSheet(
    channel: DiscordChannel,
    onSave: (name: String, topic: String, slowmodeSeconds: Int) -> Unit,
    onDelete: () -> Unit,
    onUpdateThreadState: (archived: Boolean, locked: Boolean) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val isDm = channel.type == 1 || channel.type == 3
    var name by remember(channel.id) { mutableStateOf(channel.name.orEmpty()) }
    var topic by remember(channel.id) { mutableStateOf(channel.topic.orEmpty()) }
    var slowmode by remember(channel.id) { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val slowmodePresets = listOf(0 to "Off", 5 to "5s", 10 to "10s", 30 to "30s", 60 to "1m", 300 to "5m", 900 to "15m", 3600 to "1h")

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = palette.elevatedBg,
            title = { Text("Delete #${channel.displayName}?", color = palette.textPrimary) },
            text = { Text("This permanently deletes the channel and cannot be undone.", color = palette.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text("Delete", color = palette.dnd, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isDm) "Edit Group DM" else "Edit Channel",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 100) name = it },
                label = { Text("Channel Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (!isDm) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { if (it.length <= 1024) topic = it },
                    label = { Text("Channel Topic") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("SLOWMODE COOLDOWN", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    slowmodePresets.forEach { (secs, label) ->
                        FilterChip(
                            selected = slowmode == secs,
                            onClick = { slowmode = secs },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            Button(
                onClick = {
                    onSave(
                        name,
                        if (isDm) "__KEEP__" else topic,
                        if (isDm) -1 else slowmode
                    )
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Changes", color = Color.White, fontWeight = FontWeight.SemiBold)
            }

            if (channel.isThread) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onUpdateThreadState(true, false) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Archive Thread", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = { onUpdateThreadState(true, true) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Lock & Archive", fontSize = 12.sp) }
                }
            }
            Text("Channel ID: ${channel.id} • Type ${channel.type}", color = palette.textMuted, fontSize = 11.sp)
            if (!isDm) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.dnd),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Channel")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerPickerSheet(
    currentGuildStickers: List<DiscordSticker>,
    allGuildStickers: List<DiscordSticker>,
    onSelectSticker: (DiscordSticker) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(currentGuildStickers.isEmpty()) }

    val source = if (showAll) allGuildStickers else currentGuildStickers
    val filtered = remember(source, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) source else source.filter { it.name.lowercase().contains(q) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Stickers", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (currentGuildStickers.isNotEmpty() && allGuildStickers.size > currentGuildStickers.size) {
                    FilterChip(
                        selected = !showAll,
                        onClick = { showAll = false },
                        label = { Text("Server", fontSize = 11.5.sp) }
                    )
                    Spacer(Modifier.width(6.dp))
                    FilterChip(
                        selected = showAll,
                        onClick = { showAll = true },
                        label = { Text("All", fontSize = 11.5.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                placeholder = { Text("Search stickers...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No custom stickers found in this server yet.",
                        color = palette.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.id }) { sticker ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.elevatedBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSticker(sticker) }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(8.dp)
                            ) {
                                AsyncImage(
                                    model = sticker.imageUrl,
                                    contentDescription = sticker.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(96.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    sticker.name,
                                    color = palette.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleMessageSheet(
    channelName: String,
    initialText: String,
    scheduledMessages: List<ScheduledMessage>,
    onSchedule: (content: String, delayMinutes: Int) -> Unit,
    onSendNow: (id: String) -> Unit,
    onCancel: (id: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var delayMins by remember { mutableStateOf(5) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(scheduledMessages.size) {
        while (scheduledMessages.isNotEmpty()) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val presets = listOf(1 to "1m", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ScheduleSend, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Schedule Message", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Sends automatically while RustCord is open", color = palette.textMuted, fontSize = 11.5.sp)
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Message for #$channelName") },
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                presets.forEach { (mins, label) ->
                    FilterChip(
                        selected = delayMins == mins,
                        onClick = { delayMins = mins },
                        label = { Text("In $label", fontSize = 12.sp) }
                    )
                }
            }

            Button(
                onClick = { onSchedule(text, delayMins) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Schedule Send", color = Color.White, fontWeight = FontWeight.SemiBold)
            }

            if (scheduledMessages.isNotEmpty()) {
                HorizontalDivider(color = palette.divider)
                Text("PENDING QUEUE (${scheduledMessages.size})", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                scheduledMessages.forEach { item ->
                    val remSec = ((item.sendAtEpochMs - nowMs) / 1000L).coerceAtLeast(0L)
                    val remLabel = if (remSec >= 60) "${remSec / 60}m ${remSec % 60}s" else "${remSec}s"
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.elevatedBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "#${item.channelName} • in $remLabel",
                                    color = palette.blurple,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    item.content,
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onSendNow(item.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send now", tint = palette.online, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onCancel(item.id) }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = palette.dnd, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSnippetsSheet(
    snippets: List<QuickSnippet>,
    onInsertSnippet: (String) -> Unit,
    onAddSnippet: (trigger: String, text: String) -> Unit,
    onDeleteSnippet: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var newTrigger by remember { mutableStateOf("") }
    var newText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Quick Snippets", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Tap a snippet to insert it into your message", color = palette.textMuted, fontSize = 12.sp)
                }
            }

            snippets.forEach { snip ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.elevatedBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onInsertSnippet(snip.text)
                            onDismiss()
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("/${snip.trigger}", color = palette.blurple, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                snip.text,
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onDeleteSnippet(snip.id) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider)
            Text("ADD NEW SNIPPET", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newTrigger,
                    onValueChange = { newTrigger = it },
                    placeholder = { Text("name") },
                    singleLine = true,
                    modifier = Modifier.width(110.dp)
                )
                OutlinedTextField(
                    value = newText,
                    onValueChange = { newText = it },
                    placeholder = { Text("Text to insert...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Button(
                onClick = {
                    onAddSnippet(newTrigger, newText)
                    newTrigger = ""
                    newText = ""
                },
                enabled = newTrigger.isNotBlank() && newText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Snippet", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
