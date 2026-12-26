package app.rustcord.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.rustcord.android.RustCordBridge
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

/** Server name, AutoMod rules and webhooks. Discord enforces the permissions. */
@Composable
fun AdminDialog(guildId: String) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var rules by remember { mutableStateOf(emptyList<JSONObject>()) }
    var hooks by remember { mutableStateOf(emptyList<JSONObject>()) }
    var serverName by remember { mutableStateOf("") }
    var word by remember { mutableStateOf("") }
    var hookName by remember { mutableStateOf("") }
    var boosts by remember { mutableStateOf("") }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    LaunchedEffect(guildId) {
        RustCordBridge.joinApi("GET", "/guilds/$guildId").onSuccess {
            boosts = "Level ${it.optInt("premium_tier")} · ${it.optInt("premium_subscription_count")} boosts"
        }
    }
    var channels by remember { mutableStateOf(emptyList<JSONObject>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }

    LaunchedEffect(version) {
        RustCordBridge.listApi("/guilds/$guildId/channels")
            .onSuccess { a -> channels = a.objects().filter { it.optInt("type") == 0 } }
        RustCordBridge.listApi("/guilds/$guildId/auto-moderation/rules")
            .onSuccess { rules = it.objects() }
            .onFailure { status = "AutoMod: ${it.message}" }
        RustCordBridge.listApi("/guilds/$guildId/webhooks")
            .onSuccess { hooks = it.objects() }
            .onFailure { status = "Webhooks: ${it.message}" }
    }

    fun change(method: String, path: String, body: JSONObject? = null) {
        status = null
        scope.launch {
            RustCordBridge.joinApi(method, path, body)
                .onSuccess { status = "Saved"; version++ }
                .onFailure { status = it.message }
        }
    }

    // Deleting takes a second tap.
    @Composable
    fun DeleteButton(path: String) {
        TextButton(onClick = {
            if (confirmDelete == path) change("DELETE", path) else confirmDelete = path
        }) { Text(if (confirmDelete == path) "Tap to confirm" else "Delete") }
    }

    AlertDialog(
        onDismissRequest = { ServerFlows.adminGuildId = null },
        title = { Text("Server tools") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                status?.let { Text(it) }
                if (boosts.isNotBlank()) Text("Server boosts: $boosts")
                TextButton(onClick = { runCatching { uri.openUri("https://discord.com/discovery/applications") } }) {
                    Text("Open App Directory")
                }
                Text("My notifications", style = MaterialTheme.typography.titleMedium)
                val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("notify", 0)
                fun setNotify(key: String, value: Any) {
                    scope.launch {
                        RustCordBridge.joinApi("PATCH", "/users/@me/guilds/$guildId/settings", JSONObject().put(key, value))
                            .onSuccess {
                                if (value is Int) prefs.edit().putInt("level_$guildId", value).apply()
                                else prefs.edit().putBoolean("suppress_$guildId", value as Boolean).apply()
                                status = "Saved"
                            }
                            .onFailure { status = it.message }
                    }
                }
                TextButton(onClick = { setNotify("message_notifications", 0) }) { Text("All messages") }
                TextButton(onClick = { setNotify("message_notifications", 1) }) { Text("Only @mentions") }
                TextButton(onClick = { setNotify("message_notifications", 2) }) { Text("Nothing") }
                TextButton(onClick = { setNotify("suppress_everyone", true) }) { Text("Suppress @everyone and @here") }
                TextButton(onClick = { setNotify("suppress_everyone", false) }) { Text("Allow @everyone and @here") }
                OutlinedTextField(serverName, { serverName = it }, singleLine = true, label = { Text("New server name") })
                TextButton(enabled = serverName.trim().length >= 2, onClick = {
                    change("PATCH", "/guilds/$guildId", JSONObject().put("name", serverName.trim()))
                }) { Text("Rename") }

                Text("AutoMod rules", style = MaterialTheme.typography.titleMedium)
                rules.forEach { r ->
                    val path = "/guilds/$guildId/auto-moderation/rules/${r.optString("id")}"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.optString("name"), Modifier.weight(1f))
                        Switch(r.optBoolean("enabled"), { change("PATCH", path, JSONObject().put("enabled", it)) })
                    }
                    if (r.optInt("trigger_type") == 1) {
                        TextButton(enabled = word.isNotBlank(), onClick = {
                            val meta = r.optJSONObject("trigger_metadata") ?: JSONObject()
                            val words = meta.optJSONArray("keyword_filter") ?: JSONArray()
                            change("PATCH", path, JSONObject().put("trigger_metadata", meta.put("keyword_filter", words.put(word.trim()))))
                        }) { Text("Add the word below to this rule") }
                    }
                    DeleteButton(path)
                }
                OutlinedTextField(word, { word = it }, singleLine = true, label = { Text("Word to block") })
                TextButton(enabled = word.isNotBlank(), onClick = {
                    change("POST", "/guilds/$guildId/auto-moderation/rules", JSONObject()
                        .put("name", "Block ${word.trim()}")
                        .put("event_type", 1)
                        .put("trigger_type", 1)
                        .put("trigger_metadata", JSONObject().put("keyword_filter", JSONArray().put(word.trim())))
                        .put("actions", JSONArray().put(JSONObject().put("type", 1)))
                        .put("enabled", true))
                }) { Text("Add block rule") }

                EmojiAdmin(guildId)

                Text("Webhooks", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(hookName, { hookName = it }, singleLine = true, label = { Text("New webhook name, then pick a channel") })
                if (hookName.isNotBlank()) channels.forEach { ch ->
                    TextButton(onClick = {
                        change("POST", "/channels/${ch.optString("id")}/webhooks", JSONObject().put("name", hookName.trim()))
                        hookName = ""
                    }) { Text("Create in #${ch.optString("name")}") }
                }
                if (hooks.isEmpty()) Text("None")
                hooks.forEach { h ->
                    Text(h.optString("name"))
                    Row {
                        val token = h.optString("token")
                        if (token.isNotBlank()) TextButton(onClick = {
                            clipboard.setText(AnnotatedString("https://discord.com/api/webhooks/${h.optString("id")}/$token"))
                            status = "Webhook URL copied. Keep it private."
                        }) { Text("Copy URL") }
                        DeleteButton("/webhooks/${h.optString("id")}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { ServerFlows.adminGuildId = null }) { Text("Close") } }
    )
}
