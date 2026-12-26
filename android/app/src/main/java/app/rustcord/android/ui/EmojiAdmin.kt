package app.rustcord.android.ui

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.rustcord.android.RustCordBridge
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val MAX_EMOJI_BYTES = 256 * 1024

/** List, upload and delete a server's emoji. Discord enforces the permissions. */
@Composable
fun EmojiAdmin(guildId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var emojis by remember(guildId) { mutableStateOf(emptyList<JSONObject>()) }
    var name by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val validName = name.length in 2..32 && name.all { it.isLetterOrDigit() || it == '_' }

    LaunchedEffect(guildId, version) {
        RustCordBridge.listApi("/guilds/$guildId/emojis")
            .onSuccess { a -> emojis = (0 until a.length()).map { a.getJSONObject(it) } }
            .onFailure { status = it.message }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val emojiName = name
        busy = true
        status = "Uploading…"
        scope.launch {
            val image = withContext(Dispatchers.IO) {
                runCatching {
                    val type = context.contentResolver.getType(uri)
                    require(type in listOf("image/png", "image/jpeg", "image/gif")) { "Use a PNG, JPEG or GIF." }
                    val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
                        // Stop just past the limit instead of reading a huge file.
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8 * 1024)
                        while (out.size() <= MAX_EMOJI_BYTES) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    require(bytes.size <= MAX_EMOJI_BYTES) { "Emoji must be 256 KB or smaller." }
                    "data:$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                }
            }
            image
                .onSuccess { data ->
                    RustCordBridge.joinApi(
                        "POST", "/guilds/$guildId/emojis",
                        JSONObject().put("name", emojiName).put("image", data)
                    )
                        .onSuccess { status = "Uploaded :$emojiName:"; name = ""; version++ }
                        .onFailure { status = it.message }
                }
                .onFailure { status = it.message }
            busy = false
        }
    }

    Text("Emoji (${emojis.size})", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name (letters, numbers, _)") })
    TextButton(enabled = validName && !busy, onClick = { picker.launch("image/*") }) { Text("Choose image and upload") }
    status?.let { Text(it) }
    emojis.forEach { e ->
        val id = e.optString("id")
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = "https://cdn.discordapp.com/emojis/$id." + if (e.optBoolean("animated")) "gif" else "png",
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
            Text(" :${e.optString("name")}:", Modifier.weight(1f))
            TextButton(onClick = {
                if (confirmDelete != id) confirmDelete = id
                else scope.launch {
                    RustCordBridge.joinApi("DELETE", "/guilds/$guildId/emojis/$id")
                        .onSuccess { version++ }
                        .onFailure { status = it.message }
                }
            }) { Text(if (confirmDelete == id) "Tap to confirm" else "Delete") }
        }
    }
}
