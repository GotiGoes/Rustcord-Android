package app.rustcord.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.ProfileActivity
import app.rustcord.android.ProfileWidget
import app.rustcord.android.RustCordBridge
import coil.compose.AsyncImage
import org.json.JSONObject

private data class BoardGame(val name: String, val cover: String?)

@Composable
private fun ProfileCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LocalRustCordPalette.current.chatBg,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
private fun Cover(url: String?, name: String, modifier: Modifier) {
    AsyncImage(
        model = url,
        contentDescription = name,
        contentScale = ContentScale.Crop,
        modifier = modifier.aspectRatio(0.75f).clip(RoundedCornerShape(8.dp))
    )
}

private fun parseGame(o: JSONObject): Pair<String, BoardGame> {
    val media = o.optJSONObject("media")
    val box = media?.optString("cover_url")?.takeIf { it.startsWith("https://") }
        ?: media?.optJSONObject("cover")?.takeIf { it.optString("type") == "url" }?.optString("value")
    val icon = media?.optJSONObject("icon")?.takeIf { it.optString("type") == "hash" }?.optString("value")
    val id = o.optString("id")
    val cover = box?.let { "$it?keep_aspect_ratio=true&format=webp" }
        ?: icon?.let { "https://cdn.discordapp.com/app-icons/$id/$it.png?size=256" }
    return id to BoardGame(o.optString("name"), cover)
}

@Composable
fun ProfileBoard(widgets: List<ProfileWidget>) {
    val palette = LocalRustCordPalette.current
    val ids = remember(widgets) { widgets.flatMap { w -> w.games.map { it.gameId } }.distinct() }
    val games by produceState<Map<String, BoardGame>?>(null, ids) {
        val found = mutableMapOf<String, BoardGame>()
        // Discord takes twenty IDs at a time.
        ids.chunked(20).forEach { chunk ->
            RustCordBridge.getGames(chunk.joinToString(",")).onSuccess { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { found += parseGame(it) }
            }
        }
        value = found
    }
    val loaded = games
    if (loaded == null) {
        CircularProgressIndicator(Modifier.padding(24.dp))
        return
    }
    if (loaded.isEmpty()) {
        Text("Couldn't load these games.", color = palette.textSecondary, modifier = Modifier.padding(vertical = 16.dp))
        return
    }
    widgets.forEach { widget ->
        val entries = widget.games.filter { it.gameId in loaded }
        if (entries.isEmpty()) return@forEach
        val favorite = widget.kind == "favorite_games"
        var showAll by remember(widget) { mutableStateOf(false) }
        ProfileCard {
            Text(
                when (widget.kind) {
                    "favorite_games" -> "Favorite Game"
                    "current_games" -> "Current Games"
                    "played_games" -> "Games I Like"
                    else -> "Games"
                },
                color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp
            )
            Spacer(Modifier.height(10.dp))
            if (favorite) {
                entries.forEach { entry ->
                    val game = loaded.getValue(entry.gameId)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        Cover(game.cover, game.name, Modifier.width(96.dp))
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(game.name, color = palette.textPrimary, fontSize = 16.sp)
                            entry.note.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = palette.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            } else {
                entries.take(if (showAll) entries.size else 6).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        row.forEach { entry ->
                            val game = loaded.getValue(entry.gameId)
                            Cover(game.cover, game.name, Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (!showAll && entries.size > 6) {
                    TextButton(onClick = { showAll = true }) { Text("View ${entries.size - 6} more") }
                }
            }
        }
    }
}

@Composable
fun ProfileActivityTab(activities: List<ProfileActivity>) {
    val palette = LocalRustCordPalette.current
    if (activities.isEmpty()) {
        Text("No current activity seen.", color = palette.textSecondary, modifier = Modifier.padding(vertical = 16.dp))
        return
    }
    activities.forEach { activity ->
        ProfileCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activity.image != null) {
                    AsyncImage(
                        model = activity.image,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 12.dp).size(64.dp).clip(RoundedCornerShape(8.dp))
                    )
                }
                Column {
                    Text(activity.title, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    activity.lines.forEach { Text(it, color = palette.textSecondary, fontSize = 13.sp) }
                }
            }
        }
    }
}
