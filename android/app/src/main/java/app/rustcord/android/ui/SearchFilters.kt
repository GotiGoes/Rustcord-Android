package app.rustcord.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.RustCordUiState

data class SearchFilterState(
    val authorId: String? = null,
    val authorName: String = "",
    val channelId: String? = null,
    val channelName: String = "",
    val has: Set<String> = emptySet(),
    val pinned: Boolean = false,
    val pastDays: Int? = null,
    val oldestFirst: Boolean = false
) {
    /** The typed text plus the filter tokens the Rust core understands. */
    fun toQuery(text: String): String = buildList {
        if (text.isNotBlank()) add(text.trim())
        authorId?.let { add("from:$it") }
        channelId?.let { add("in:$it") }
        has.forEach { add("has:$it") }
        if (pinned) add("pinned:true")
        pastDays?.let {
            // A Discord ID starts with milliseconds since 2015-01-01.
            val since = System.currentTimeMillis() - it * 86_400_000L - 1_420_070_400_000L
            add("min_id:${since shl 22}")
        }
        if (oldestFirst) add("sort:oldest")
    }.joinToString(" ")
}

@Composable
private fun PickerChip(
    label: String,
    active: Boolean,
    choices: List<Pair<String, String>>,
    onPick: (Pair<String, String>?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = active, onClick = { open = true }, label = { Text(label, fontSize = 11.5.sp) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            DropdownMenuItem(text = { Text("Any") }, onClick = { open = false; onPick(null) })
            choices.forEach { choice ->
                DropdownMenuItem(text = { Text(choice.second) }, onClick = { open = false; onPick(choice) })
            }
        }
    }
}

@Composable
fun SearchFilters(state: RustCordUiState, selected: SearchFilterState, onChange: (SearchFilterState) -> Unit) {
    // People seen in the open chat, you, and your friends.
    val people = remember(state.messages, state.relationships, state.currentUser) {
        (listOfNotNull(state.currentUser) + state.messages.map { it.author } + state.relationships.map { it.user })
            .distinctBy { it.id }
            .map { it.id to it.displayName }
    }
    val channels = state.channelGuildId?.let { state.guildChannels[it] }.orEmpty()
        .filter { it.isTextLike }
        .map { it.id to it.displayName }

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PickerChip(
            if (selected.authorId == null) "From" else "From: ${selected.authorName}",
            selected.authorId != null, people
        ) { onChange(selected.copy(authorId = it?.first, authorName = it?.second.orEmpty())) }
        PickerChip(
            if (selected.channelId == null) "In" else "In: ${selected.channelName}",
            selected.channelId != null, channels
        ) { onChange(selected.copy(channelId = it?.first, channelName = it?.second.orEmpty())) }
        PickerChip(
            when (selected.pastDays) { 1 -> "Past day"; 7 -> "Past week"; 30 -> "Past month"; else -> "Date" },
            selected.pastDays != null,
            listOf("1" to "Past day", "7" to "Past week", "30" to "Past month")
        ) { onChange(selected.copy(pastDays = it?.first?.toInt())) }
        listOf("image", "file", "link", "video").forEach { kind ->
            FilterChip(
                selected = kind in selected.has,
                onClick = {
                    onChange(selected.copy(has = if (kind in selected.has) selected.has - kind else selected.has + kind))
                },
                label = { Text("Has $kind", fontSize = 11.5.sp) }
            )
        }
        FilterChip(
            selected = selected.pinned,
            onClick = { onChange(selected.copy(pinned = !selected.pinned)) },
            label = { Text("Pinned", fontSize = 11.5.sp) }
        )
        FilterChip(
            selected = selected.oldestFirst,
            onClick = { onChange(selected.copy(oldestFirst = !selected.oldestFirst)) },
            label = { Text("Oldest first", fontSize = 11.5.sp) }
        )
    }
}
