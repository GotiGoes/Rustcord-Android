package app.rustcord.android.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rustcord.android.DiscordMessage
import app.rustcord.android.RustCordBridge
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

object MessageExtras {
    var translateText by mutableStateOf<String?>(null)
    var superTarget by mutableStateOf<DiscordMessage?>(null)
}

/** Translates into the phone's language with the Google endpoint the PC app uses. */
private suspend fun translate(text: String): String = withContext(Dispatchers.IO) {
    val connection = URL("https://translate.googleapis.com/translate_a/single").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        val form = "client=gtx&sl=auto&dt=t&tl=${Locale.getDefault().language}&q=${URLEncoder.encode(text, "UTF-8")}"
        connection.outputStream.use { it.write(form.toByteArray()) }
        val parts = JSONArray(connection.inputStream.bufferedReader().readText()).getJSONArray(0)
        (0 until parts.length()).joinToString("") { parts.getJSONArray(it).getString(0) }
    } finally {
        connection.disconnect()
    }
}

@Composable
fun MessageExtrasHost() {
    MessageExtras.translateText?.let { text ->
        var result by remember(text) { mutableStateOf("Translating…") }
        LaunchedEffect(text) {
            result = runCatching { translate(text) }.getOrElse { "Couldn't translate: ${it.message}" }
        }
        AlertDialog(
            onDismissRequest = { MessageExtras.translateText = null },
            title = { Text("Translation") },
            text = { Text(result, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { MessageExtras.translateText = null }) { Text("Close") } }
        )
    }

    MessageExtras.superTarget?.let { message ->
        val scope = rememberCoroutineScope()
        var error by remember(message.id) { mutableStateOf<String?>(null) }
        val choices = (message.reactions.map { it.apiKey } + listOf("🔥", "❤️", "😂", "🎉")).distinct()
        AlertDialog(
            onDismissRequest = { MessageExtras.superTarget = null },
            title = { Text("Super react") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    Text("Needs Nitro.")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    choices.forEach { emoji ->
                        TextButton(onClick = {
                            scope.launch {
                                val path = "/channels/${message.channelId}/messages/${message.id}" +
                                    "/reactions/${Uri.encode(emoji)}/@me?location=Message&type=1"
                                RustCordBridge.joinApi("PUT", path)
                                    .onSuccess { MessageExtras.superTarget = null }
                                    .onFailure { error = it.message }
                            }
                        }) { Text(emoji.substringBefore(':')) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { MessageExtras.superTarget = null }) { Text("Close") } }
        )
    }
}
