package app.rustcord.android.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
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
    var adminGuildId by mutableStateOf<String?>(null)
}

private fun JSONArray?.items(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

@Composable
fun ServerFlowHost(onJoined: () -> Unit) {
    if (ServerFlows.discover) DiscoverDialog(onJoined)
    ServerFlows.setupGuildId?.let { id -> key(id) { SetupDialog(id) } }
    ServerFlows.adminGuildId?.let { id -> key(id) { AdminDialog(id) } }
}

@Composable
private fun DiscoverDialog(onJoined: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var guilds by remember { mutableStateOf(emptyList<JSONObject>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf(false) }
    var handOff by remember { mutableStateOf<String?>(null) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current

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

    fun join(g: JSONObject) {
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
                                .onFailure { err ->
                                    if (err.message?.contains("captcha_") == true) {
                                        val code = g.optString("vanity_url_code").takeIf { it.isNotBlank() && it != "null" }
                                        handOff = if (code != null) "https://discord.com/invite/$code"
                                        else "https://discord.com/guild-discovery"
                                        status = "Discord wants a verification check to join ${g.optString("name")}. Join in the official app or website with this account."
                                    } else {
                                        status = "Couldn't join: ${err.message}"
                                    }
                                }
                            joining = false
                        }
    }

    val palette = LocalRustCordPalette.current
    Dialog(
        onDismissRequest = { ServerFlows.discover = false },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = palette.chatBg) {
            Column(Modifier.systemBarsPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Servers", color = palette.textPrimary, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { ServerFlows.discover = false }) { Text("Close") }
                }
                OutlinedTextField(
                    query, { query = it }, singleLine = true,
                    placeholder = { Text("Search communities") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { handOff = null; search() }),
                    modifier = Modifier.fillMaxWidth()
                )
                status?.let { Text(it, color = palette.textSecondary, modifier = Modifier.padding(vertical = 6.dp)) }
                handOff?.let { url ->
                    TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Open Discord") }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    items(guilds) { g -> DiscoverCard(g, enabled = !joining) { join(g) } }
                }
            }
        }
    }
}

private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)

@Composable
private fun DiscoverCard(g: JSONObject, enabled: Boolean, onJoin: () -> Unit) {
    val palette = LocalRustCordPalette.current
    val id = g.text("id")
    val splash = g.text("discovery_splash")
    val banner = g.text("banner")
    val icon = g.text("icon")
    val art = when {
        splash.isNotBlank() -> "https://cdn.discordapp.com/discovery-splashes/$id/$splash.jpg?size=600"
        banner.isNotBlank() -> "https://cdn.discordapp.com/banners/$id/$banner.png?size=600"
        else -> null
    }
    Surface(shape = RoundedCornerShape(16.dp), color = palette.sidebarBg, modifier = Modifier.fillMaxWidth()) {
        Column {
            Box(Modifier.fillMaxWidth().height(110.dp).background(palette.elevatedBg)) {
                if (art != null) AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.padding(14.dp)) {
                if (icon.isNotBlank()) {
                    AsyncImage(
                        "https://cdn.discordapp.com/icons/$id/$icon.png?size=128", null,
                        Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val features = g.optJSONArray("features")?.toString().orEmpty()
                    if ("VERIFIED" in features || "PARTNERED" in features) {
                        Icon(Icons.Rounded.Verified, "Verified or partnered", tint = palette.online, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(g.text("name"), color = palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                }
                Text(g.text("description"), color = palette.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(
                    "● %,d Online   ● %,d Members".format(
                        g.optInt("approximate_presence_count"), g.optInt("approximate_member_count")
                    ),
                    color = palette.textMuted,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                Button(onClick = onJoin, enabled = enabled, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Join")
                }
            }
        }
    }
}

@Composable
private fun SetupDialog(guildId: String) {
    val scope = rememberCoroutineScope()
    var rules by remember { mutableStateOf<JSONObject?>(null) }
    var prompts by remember { mutableStateOf(emptyList<JSONObject>()) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var agreed by remember { mutableStateOf(false) }
    val answers = remember { mutableStateMapOf<Int, String>() }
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
    val written = setOf("TEXT_INPUT", "PARAGRAPH")
    val supportedForm = fields.all { it.optString("field_type") == "TERMS" || it.optString("field_type") in written }
    val filled = fields.indices.all {
        fields[it].optString("field_type") !in written || !fields[it].optBoolean("required") || !answers[it].isNullOrBlank()
    }
    val answered = prompts.all { p ->
        !p.optBoolean("required") || p.optJSONArray("options").items().any { it.optString("id") in picked }
    }

    fun submit() {
        error = null
        scope.launch {
            runCatching {
                val r = rules
                if (r != null && agreed) {
                    fields.forEachIndexed { i, field ->
                        if (field.optString("field_type") in written) field.put("response", answers[i].orEmpty())
                        else field.put("response", true)
                    }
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
                fields.forEachIndexed { i, f ->
                    Text(f.optString("label"), style = MaterialTheme.typography.titleSmall)
                    val values = f.optJSONArray("values")
                    if (values != null) (0 until values.length()).forEach { Text("${it + 1}. ${values.optString(it)}") }
                    if (f.optString("field_type") in written) {
                        OutlinedTextField(answers[i].orEmpty(), { answers[i] = it })
                    }
                }
                if (rules != null) {
                    if (supportedForm) Row(
                        Modifier.clickable { agreed = !agreed },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(agreed, { agreed = it })
                        Text("I agree to the rules")
                    } else Text("This form has a question type that isn't supported yet.")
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
            val ready = !loading && answered && (if (rules != null) agreed && filled else prompts.isNotEmpty())
            TextButton(enabled = ready, onClick = { submit() }) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = { ServerFlows.setupGuildId = null }) { Text("Close") } }
    )
}
