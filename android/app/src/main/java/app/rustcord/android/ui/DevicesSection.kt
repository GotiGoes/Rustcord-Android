package app.rustcord.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.RustCordBridge
import org.json.JSONObject

/** Devices signed in to this account. Read only: signing one out needs your password. */
@Composable
fun DevicesList(userId: String?, use24Hour: Boolean) {
    val palette = LocalRustCordPalette.current
    var sessions by remember(userId) { mutableStateOf<List<JSONObject>?>(null) }
    var error by remember(userId) { mutableStateOf<String?>(null) }

    LaunchedEffect(userId) {
        RustCordBridge.joinApi("GET", "/auth/sessions")
            .onSuccess { res ->
                val arr = res.optJSONArray("user_sessions")
                sessions = if (arr == null) emptyList() else (0 until arr.length()).map { arr.getJSONObject(it) }
            }
            .onFailure { error = "Couldn't load devices: ${it.message}" }
    }

    Column(Modifier.fillMaxWidth().padding(14.dp)) {
        val list = sessions
        when {
            error != null -> Text(error.orEmpty(), color = palette.textMuted, fontSize = 13.sp)
            list == null -> Text("Loading…", color = palette.textMuted, fontSize = 13.sp)
            list.isEmpty() -> Text("No devices reported.", color = palette.textMuted, fontSize = 13.sp)
            else -> list.forEach { session ->
                val info = session.optJSONObject("client_info") ?: JSONObject()
                Text(
                    listOf(info.optString("os"), info.optString("platform")).filter { it.isNotBlank() }.joinToString(" · "),
                    color = palette.textPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
                val lastUsed = session.optString("approx_last_used_time")
                Text(
                    listOf(
                        info.optString("location"),
                        if (lastUsed.isBlank()) "" else formatLocalTimestamp(lastUsed, use24Hour)
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
    }
}
