package app.rustcord.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.rustcord.android.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONObject.label(): String {
    val emoji = optJSONObject("emoji")?.takeIf { it.isNull("id") }?.optString("name").orEmpty()
    return "$emoji ${optString("label")}".trim()
}

/** Bot buttons and string select menus. */
@Composable
fun MessageComponents(message: DiscordMessage) {
    val rows = remember(message.components) {
        runCatching { JSONArray(message.components).objects() }.getOrDefault(emptyList())
    }
    if (rows.isEmpty()) return
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var busy by remember(message.id) { mutableStateOf(false) }
    var error by remember(message.id) { mutableStateOf<String?>(null) }

    fun send(component: JSONObject, values: List<String>?) {
        val data = JSONObject()
            .put("component_type", component.optInt("type"))
            .put("custom_id", component.optString("custom_id"))
        if (values != null) data.put("values", JSONArray(values))
        val body = JSONObject()
            .put("channel_id", message.channelId)
            .put("message_id", message.id)
            .put("message_flags", message.flags)
            .put("application_id", message.applicationId.ifBlank { message.author.id })
            .put("data", data)
        busy = true
        error = null
        scope.launch {
            RustCordBridge.componentInteraction(body.toString()).onFailure { error = it.message }
            busy = false
        }
    }

    rows.filter { it.optInt("type") == 1 }.forEach { row ->
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            row.optJSONArray("components").objects().forEach { c ->
                val enabled = !busy && !c.optBoolean("disabled")
                when (c.optInt("type")) {
                    2 -> if (c.optInt("style") != 6) {
                        FilledTonalButton(
                            enabled = enabled,
                            onClick = {
                                if (c.optInt("style") == 5) runCatching { uri.openUri(c.optString("url")) }
                                else send(c, null)
                            }
                        ) { Text(c.label()) }
                    }
                    3 -> SelectMenu(c, enabled) { send(c, it) }
                    5, 6, 7, 8 -> EntityMenu(c, message.channelId, enabled) { send(c, it) }
                    else -> {}
                }
            }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun SelectMenu(c: JSONObject, enabled: Boolean, onSubmit: (List<String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    val min = c.optInt("min_values", 1)
    val max = c.optInt("max_values", 1)
    Box {
        OutlinedButton(enabled = enabled, onClick = { open = true }) {
            Text(c.optString("placeholder").ifBlank { "Make a selection" })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            c.optJSONArray("options").objects().forEach { o ->
                val value = o.optString("value")
                DropdownMenuItem(
                    text = { Text((if (value in picked) "✓ " else "") + o.label()) },
                    onClick = {
                        if (max == 1) {
                            open = false
                            onSubmit(listOf(value))
                        } else if (value in picked) {
                            picked = picked - value
                        } else if (picked.size < max) {
                            picked = picked + value
                        }
                    }
                )
            }
            if (max > 1) {
                DropdownMenuItem(
                    text = { Text("Submit") },
                    enabled = picked.size >= min,
                    onClick = { open = false; onSubmit(picked.toList()) }
                )
            }
        }
    }
}

/** User (5), role (6), mentionable (7) and channel (8) menus: fetch choices, then reuse SelectMenu. */
@Composable
private fun EntityMenu(c: JSONObject, channelId: String, enabled: Boolean, onSubmit: (List<String>) -> Unit) {
    var query by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val type = c.optInt("type")
    LaunchedEffect(query) {
        val guild = RustCordBridge.joinApi("GET", "/channels/$channelId").getOrNull()?.optString("guild_id")
            ?: return@LaunchedEffect
        val found = mutableListOf<Pair<String, String>>()
        if ((type == 5 || type == 7) && query.isNotBlank()) {
            RustCordBridge.listApi("/guilds/$guild/members/search?limit=20&query=${android.net.Uri.encode(query)}")
                .onSuccess { a ->
                    a.objects().mapNotNull { it.optJSONObject("user") }
                        .forEach { found.add(it.optString("id") to "@${it.optString("username")}") }
                }
        }
        if (type != 5) {
            RustCordBridge.listApi("/guilds/$guild/${if (type == 8) "channels" else "roles"}")
                .onSuccess { a ->
                    a.objects().filter { it.optString("name").contains(query, ignoreCase = true) }
                        .forEach { found.add(it.optString("id") to it.optString("name")) }
                }
        }
        options = found.take(25)
    }
    Column {
        if (type == 5 || type == 7 || options.size >= 25) {
            OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Search") })
        }
        val menu = JSONObject(c.toString()).put("options", JSONArray(options.map {
            JSONObject().put("value", it.first).put("label", it.second)
        }))
        SelectMenu(menu, enabled, onSubmit)
    }
}
