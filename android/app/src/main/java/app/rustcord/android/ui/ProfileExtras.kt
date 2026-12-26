package app.rustcord.android.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.DiscordUser
import app.rustcord.android.RustCordBridge
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(14.dp))
    Text(text, color = LocalRustCordPalette.current.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
}

@Composable
fun MutualsSection(
    serverNames: List<String>,
    friends: List<DiscordUser>,
    onOpenUser: (DiscordUser) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var expanded by androidx.compose.runtime.remember(friends, serverNames) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val summary = listOfNotNull(
        friends.size.takeIf { it > 0 }?.let { "$it Mutual Friend" + if (it == 1) "" else "s" },
        serverNames.size.takeIf { it > 0 }?.let { "$it Mutual Server" + if (it == 1) "" else "s" }
    ).joinToString("  •  ")
    if (summary.isNotEmpty()) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 10.dp)
        ) {
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((-8).dp),
                modifier = Modifier.padding(end = 8.dp)
            ) {
                friends.take(3).forEach { UserAvatar(it, size = 22) }
            }
            Text(summary, color = palette.textPrimary, fontSize = 13.5.sp)
        }
    }
    if (!expanded) return
    if (friends.isNotEmpty()) {
        SectionTitle("Mutual Friends")
        friends.forEach { friend ->
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { onOpenUser(friend) }.padding(vertical = 6.dp)
            ) {
                UserAvatar(friend, size = 28)
                Text(friend.displayName, color = palette.textPrimary, fontSize = 13.5.sp, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
    if (serverNames.isNotEmpty()) {
        SectionTitle("Mutual Servers")
        serverNames.forEach {
            Text(it, color = palette.textPrimary, fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 3.dp))
        }
    }
}

/** Your private note on a user, stored by Discord and shared with your other devices. */
@Composable
fun UserNoteSection(userId: String) {
    val palette = LocalRustCordPalette.current
    val scope = rememberCoroutineScope()
    val path = "/users/@me/notes/$userId"
    var note by remember(userId) { mutableStateOf("") }
    var saved by remember(userId) { mutableStateOf("") }
    var loaded by remember(userId) { mutableStateOf(false) }
    var status by remember(userId) { mutableStateOf<String?>(null) }

    LaunchedEffect(userId) {
        RustCordBridge.joinApi("GET", path)
            .onSuccess {
                note = it.optString("note")
                saved = note
                loaded = true
            }
            .onFailure {
                // Discord answers 404 when there is no note yet. Any other failure keeps
                // the field locked, so saving can't overwrite a note we never saw.
                if (it.message?.startsWith("Discord API 404") == true) loaded = true
                else status = "Couldn't load your note."
            }
    }

    SectionTitle("NOTE (ONLY VISIBLE TO YOU)")
    OutlinedTextField(
        value = note,
        onValueChange = { if (it.length <= 256) { note = it; status = null } },
        enabled = loaded,
        placeholder = { Text("Add a note") },
        modifier = Modifier.fillMaxWidth()
    )
    status?.let { Text(it, color = palette.textMuted, fontSize = 11.sp) }
    if (loaded && note != saved) {
        TextButton(onClick = {
            val value = note
            scope.launch {
                RustCordBridge.joinApi("PUT", path, JSONObject().put("note", value))
                    .onSuccess { saved = value; status = "Saved" }
                    .onFailure { status = "Couldn't save your note." }
            }
        }) { Text("Save note", color = palette.blurple) }
    }
}
