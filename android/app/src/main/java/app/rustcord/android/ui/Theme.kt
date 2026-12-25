package app.rustcord.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RustCordPalette(
    val railBg: Color,
    val sidebarBg: Color,
    val chatBg: Color,
    val inputBg: Color,
    val elevatedBg: Color,
    val divider: Color,
    val blurple: Color = Color(0xFF5865F2),
    val online: Color = Color(0xFF23A55A),
    val idle: Color = Color(0xFFF0B232),
    val dnd: Color = Color(0xFFF23F43),
    val offline: Color = Color(0xFF80848E),
    val textPrimary: Color = Color(0xFFF2F3F5),
    val textSecondary: Color = Color(0xFFB5BAC1),
    val textMuted: Color = Color(0xFF949BA4)
)

object RustCordColors {
    val AshPalette = RustCordPalette(
        railBg = Color(0xFF1E1F22),
        sidebarBg = Color(0xFF2B2D31),
        chatBg = Color(0xFF313338),
        inputBg = Color(0xFF383A40),
        elevatedBg = Color(0xFF232428),
        divider = Color(0xFF3F4147)
    )

    val AmoledPalette = RustCordPalette(
        railBg = Color(0xFF000000),
        sidebarBg = Color(0xFF0C0D0F),
        chatBg = Color(0xFF000000),
        inputBg = Color(0xFF16181C),
        elevatedBg = Color(0xFF111215),
        divider = Color(0xFF202227)
    )

    val BlurplePalette = RustCordPalette(
        railBg = Color(0xFF151828),
        sidebarBg = Color(0xFF1E2238),
        chatBg = Color(0xFF242942),
        inputBg = Color(0xFF2E3454),
        elevatedBg = Color(0xFF191D30),
        divider = Color(0xFF363D63)
    )

    val RailBg = AshPalette.railBg
    val SidebarBg = AshPalette.sidebarBg
    val ChatBg = AshPalette.chatBg
    val InputBg = AshPalette.inputBg
    val ElevatedBg = AshPalette.elevatedBg
    val Blurple = AshPalette.blurple
    val Online = AshPalette.online
    val Idle = AshPalette.idle
    val Dnd = AshPalette.dnd
    val Offline = AshPalette.offline
    val TextPrimary = AshPalette.textPrimary
    val TextSecondary = AshPalette.textSecondary
    val TextMuted = AshPalette.textMuted
    val Divider = AshPalette.divider
}

val LocalRustCordPalette = staticCompositionLocalOf { RustCordColors.AshPalette }

@Composable
fun RustCordTheme(
    themeMode: String = "dark",
    content: @Composable () -> Unit
) {
    val palette = when (themeMode) {
        "amoled" -> RustCordColors.AmoledPalette
        "blurple" -> RustCordColors.BlurplePalette
        else -> RustCordColors.AshPalette
    }

    val scheme = darkColorScheme(
        primary = palette.blurple,
        onPrimary = Color.White,
        background = palette.chatBg,
        onBackground = palette.textPrimary,
        surface = palette.sidebarBg,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.inputBg,
        onSurfaceVariant = palette.textSecondary,
        error = palette.dnd,
        onError = Color.White
    )

    CompositionLocalProvider(LocalRustCordPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
