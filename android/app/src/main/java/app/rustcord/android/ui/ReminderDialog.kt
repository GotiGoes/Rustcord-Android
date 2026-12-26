package app.rustcord.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime

@Composable
fun ReminderDialog(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val palette = LocalRustCordPalette.current
    val options: List<Pair<String, () -> ZonedDateTime>> = listOf(
        "In 15 minutes" to { ZonedDateTime.now().plusMinutes(15) },
        "In 1 hour" to { ZonedDateTime.now().plusHours(1) },
        "In 3 hours" to { ZonedDateTime.now().plusHours(3) },
        "Tomorrow at 9:00" to {
            ZonedDateTime.now().plusDays(1).withHour(9).withMinute(0).withSecond(0).withNano(0)
        },
        "In 1 week" to { ZonedDateTime.now().plusWeeks(1) }
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg,
        title = { Text("Remind me", color = palette.textPrimary) },
        text = {
            Column {
                options.forEach { (label, time) ->
                    Text(
                        label,
                        color = palette.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(time().toInstant().toEpochMilli()) }
                            .padding(vertical = 12.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = palette.blurple) } }
    )
}
