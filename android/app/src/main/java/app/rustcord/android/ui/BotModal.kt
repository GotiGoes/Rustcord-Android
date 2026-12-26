package app.rustcord.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import app.rustcord.android.RustCordBridge
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** The bot form waiting to be filled in. */
object BotModals {
    var pending by mutableStateOf<JSONObject?>(null)
}

@Composable
fun BotModalHost() {
    val modal = BotModals.pending ?: return
    val scope = rememberCoroutineScope()
    val rows = remember(modal) {
        val a = modal.optJSONArray("components") ?: JSONArray()
        (0 until a.length()).map { a.getJSONObject(it) }
    }
    // Text inputs sit in an action row (type 1) or a label (type 18).
    fun input(row: JSONObject): JSONObject? =
        (row.optJSONObject("component") ?: row.optJSONArray("components")?.optJSONObject(0))
            ?.takeIf { it.optInt("type") == 4 }
    val values = remember(modal) {
        mutableStateMapOf<String, String>().apply {
            rows.mapNotNull(::input).forEach { put(it.optString("custom_id"), it.optString("value")) }
        }
    }
    var error by remember(modal) { mutableStateOf<String?>(null) }
    val supported = rows.all { input(it) != null || it.optInt("type") == 10 }

    fun submit() {
        val answers = JSONArray()
        rows.forEach { row ->
            val c = input(row) ?: return@forEach
            val id = c.optString("custom_id")
            val answer = JSONObject().put("type", 4).put("custom_id", id).put("value", values[id].orEmpty())
            answers.put(
                if (row.optInt("type") == 18) JSONObject().put("type", 18).put("component", answer)
                else JSONObject().put("type", 1).put("components", JSONArray().put(answer))
            )
        }
        val body = JSONObject()
            .put("type", 5)
            .put("channel_id", modal.optString("channel_id"))
            .put("application_id", modal.optJSONObject("application")?.optString("id"))
            .put("data", JSONObject()
                .put("id", modal.optString("id"))
                .put("custom_id", modal.optString("custom_id"))
                .put("components", answers))
        scope.launch {
            RustCordBridge.componentInteraction(body.toString())
                .onSuccess { BotModals.pending = null }
                .onFailure { error = it.message }
        }
    }

    AlertDialog(
        onDismissRequest = { BotModals.pending = null },
        title = { Text(modal.optString("title")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { row ->
                    val c = input(row) ?: return@forEach
                    val id = c.optString("custom_id")
                    OutlinedTextField(
                        value = values[id].orEmpty(),
                        onValueChange = { values[id] = it.take(c.optInt("max_length", 4000)) },
                        label = { Text(c.optString("label").ifBlank { row.optString("label") }) },
                        minLines = if (c.optInt("style") == 2) 3 else 1
                    )
                }
                if (!supported) Text("This form has fields that aren't supported on Android yet.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val filled = rows.mapNotNull(::input).all {
                !it.optBoolean("required", true) || !values[it.optString("custom_id")].isNullOrBlank()
            }
            TextButton(enabled = supported && filled, onClick = { submit() }) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = { BotModals.pending = null }) { Text("Cancel") } }
    )
}
