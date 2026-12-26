package app.rustcord.android.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rustcord.android.RustCordBridge
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Which server-joining screen is open. */
object ServerFlows {
    var discover by mutableStateOf(false)
    var setupGuildId by mutableStateOf<String?>(null)
}

private fun JSONArray?.items(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

@Composable
fun ServerFlowHost(onJoined: () -> Unit) {
    if (ServerFlows.discover) DiscoverDialog(onJoined)
    ServerFlows.setupGuildId?.let { id -> key(id) { SetupDialog(id) } }
}

@Composable
private fun DiscoverDialog(onJoined: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var guilds by remember { mutableStateOf(emptyList<JSONObject>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf(false) }

    fun search() {
        status = "Loading…"
        val path = if (query.isBlank()) "/discoverable-guilds?offset=0&limit=30"
        else "/discoverable-guilds/search?query=${Uri.encode(query.trim())}&offset=0&limit=30"
        scope.launch {
            RustCordBridge.joinApi("GET", path)
                .onSuccess {
                    guilds = (it.optJSONArray("guilds") ?: it.optJSONArray("hits")).items()
                    status = if (guilds.isEmpty()) "No servers found" else null
                }
                .onFailure { status = it.message }
        }
    }
    LaunchedEffect(Unit) { search() }

    AlertDialog(
        onDismissRequest = { ServerFlows.discover = false },
        title = { Text("Discover servers") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Search") })
                TextButton(onClick = { search() }) { Text("Search") }
                status?.let { Text(it) }
                guilds.forEach { g ->
                    Text(g.optString("name"), style = MaterialTheme.typography.titleSmall)
                    Text(g.optString("description").takeIf { it != "null" }.orEmpty(), maxLines = 2)
                    TextButton(enabled = !joining, onClick = {
                        joining = true
                        status = "Joining ${g.optString("name")}…"
                        scope.launch {
                            val id = g.optString("id")
                            RustCordBridge.joinApi("PUT", "/guilds/$id/members/@me?lurker=false")
                                .onSuccess {
                                    onJoined()
                                    ServerFlows.discover = false
                                    ServerFlows.setupGuildId = id
                                }
                                .onFailure { status = "Couldn't join: ${it.message}" }
                            joining = false
                        }
                    }) { Text("Join") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { ServerFlows.discover = false }) { Text("Close") } }
    )
}

@Composable
private fun SetupDialog(guildId: String) {
    val scope = rememberCoroutineScope()
    var rules by remember { mutableStateOf<JSONObject?>(null) }
    var prompts by remember { mutableStateOf(emptyList<JSONObject>()) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var agreed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(guildId) {
        rules = RustCordBridge.joinApi("GET", "/guilds/$guildId/member-verification?with_guild=false")
            .getOrNull()?.takeIf { (it.optJSONArray("form_fields")?.length() ?: 0) > 0 }
        RustCordBridge.joinApi("GET", "/guilds/$guildId/onboarding").getOrNull()?.let { o ->
            if (o.optBoolean("enabled")) {
                prompts = o.optJSONArray("prompts").items()
                val mine = o.optJSONArray("responses")
                if (mine != null) picked = (0 until mine.length()).map { mine.optString(it) }.toSet()
            }
        }
        loading = false
    }

    val fields = rules?.optJSONArray("form_fields").items()
    // Only the accept-the-rules field can be answered here; written questions can't yet.
    val termsOnly = fields.all { it.optString("field_type") == "TERMS" }
    val answered = prompts.all { p ->
        !p.optBoolean("required") || p.optJSONArray("options").items().any { it.optString("id") in picked }
    }

    fun submit() {
        error = null
        scope.launch {
            runCatching {
                val r = rules
                if (r != null && agreed) {
                    fields.forEach { it.put("response", true) }
                    RustCordBridge.joinApi("PUT", "/guilds/$guildId/requests/@me", JSONObject()
                        .put("version", r.optString("version"))
                        .put("form_fields", JSONArray(fields))).getOrThrow()
                }
                if (prompts.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val seenPrompts = JSONObject()
                    val seenOptions = JSONObject()
                    prompts.forEach { p ->
                        seenPrompts.put(p.optString("id"), now)
                        p.optJSONArray("options").items().forEach { seenOptions.put(it.optString("id"), now) }
                    }
                    RustCordBridge.joinApi("PUT", "/guilds/$guildId/onboarding-responses", JSONObject()
                        .put("onboarding_responses", JSONArray(picked.toList()))
                        .put("onboarding_prompts_seen", seenPrompts)
                        .put("onboarding_responses_seen", seenOptions)).getOrThrow()
                }
            }
                .onSuccess { ServerFlows.setupGuildId = null }
                .onFailure { error = it.message }
        }
    }

    AlertDialog(
        onDismissRequest = { ServerFlows.setupGuildId = null },
        title = { Text("Rules & server setup") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (loading) Text("Loading…")
                else if (rules == null && prompts.isEmpty()) Text("Nothing to set up for this server.")
                fields.forEach { f ->
                    Text(f.optString("label"), style = MaterialTheme.typography.titleSmall)
                    val values = f.optJSONArray("values")
                    if (values != null) (0 until values.length()).forEach { Text("${it + 1}. ${values.optString(it)}") }
                }
                if (rules != null) {
                    if (termsOnly) Row(
                        Modifier.clickable { agreed = !agreed },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(agreed, { agreed = it })
                        Text("I agree to the rules")
                    } else Text("This server asks written questions, which aren't supported yet.")
                }
                prompts.forEach { p ->
                    Text(p.optString("title"), style = MaterialTheme.typography.titleSmall)
                    val ids = p.optJSONArray("options").items().map { it.optString("id") }
                    p.optJSONArray("options").items().forEach { o ->
                        val id = o.optString("id")
                        fun toggle() {
                            picked = when {
                                id in picked -> picked - id
                                p.optBoolean("single_select") -> picked - ids.toSet() + id
                                else -> picked + id
                            }
                        }
                        Row(Modifier.clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in picked, { toggle() })
                            Text(o.optString("title"))
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val ready = !loading && answered && (agreed || prompts.isNotEmpty())
            TextButton(enabled = ready, onClick = { submit() }) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = { ServerFlows.setupGuildId = null }) { Text("Close") } }
    )
}
