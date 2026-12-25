package app.rustcord.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object RustCordColors {
    val RailBg = Color(0xFF1E1F22)
    val SidebarBg = Color(0xFF2B2D31)
    val ChatBg = Color(0xFF313338)
    val InputBg = Color(0xFF383A40)
    val ElevatedBg = Color(0xFF232428)
    val Blurple = Color(0xFF5865F2)
    val Online = Color(0xFF23A55A)
    val Idle = Color(0xFFF0B232)
    val Dnd = Color(0xFFF23F43)
    val Offline = Color(0xFF80848E)
    val TextPrimary = Color(0xFFF2F3F5)
    val TextSecondary = Color(0xFFB5BAC1)
    val TextMuted = Color(0xFF949BA4)
    val Divider = Color(0xFF3F4147)
}

private val RustCordDarkScheme = darkColorScheme(
    primary = RustCordColors.Blurple,
    onPrimary = Color.White,
    background = RustCordColors.ChatBg,
    onBackground = RustCordColors.TextPrimary,
    surface = RustCordColors.SidebarBg,
    onSurface = RustCordColors.TextPrimary,
    surfaceVariant = RustCordColors.InputBg,
    onSurfaceVariant = RustCordColors.TextSecondary,
    error = RustCordColors.Dnd,
    onError = Color.White
)

@Composable
fun RustCordTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RustCordDarkScheme,
        content = content
    )
}
