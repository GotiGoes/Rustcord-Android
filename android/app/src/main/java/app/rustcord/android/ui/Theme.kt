package app.rustcord.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
    val textMuted: Color = Color(0xFF949BA4),
    val isLight: Boolean = false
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

    val CrimsonPalette = RustCordPalette(
        railBg = Color(0xFF1D1318),
        sidebarBg = Color(0xFF291A21),
        chatBg = Color(0xFF311F27),
        inputBg = Color(0xFF3D2731),
        elevatedBg = Color(0xFF22151B),
        divider = Color(0xFF4A303C)
    )

    val ForestPalette = RustCordPalette(
        railBg = Color(0xFF111B16),
        sidebarBg = Color(0xFF182620),
        chatBg = Color(0xFF1E2E27),
        inputBg = Color(0xFF263A31),
        elevatedBg = Color(0xFF14201A),
        divider = Color(0xFF31493E)
    )

    val LightPalette = RustCordPalette(
        railBg = Color(0xFFE3E5E8),
        sidebarBg = Color(0xFFF2F3F5),
        chatBg = Color(0xFFFFFFFF),
        inputBg = Color(0xFFEBEDEF),
        elevatedBg = Color(0xFFE9EBEE),
        divider = Color(0xFFD4D7DC),
        textPrimary = Color(0xFF060607),
        textSecondary = Color(0xFF313338),
        textMuted = Color(0xFF5C5E66),
        isLight = true
    )

    val AccentOptions: List<Triple<String, String, Color>> = listOf(
        Triple("blurple", "Blurple", Color(0xFF5865F2)),
        Triple("emerald", "Emerald", Color(0xFF23A55A)),
        Triple("rose", "Rose", Color(0xFFEB459E)),
        Triple("amber", "Amber", Color(0xFFF0B232)),
        Triple("cyan", "Cyan", Color(0xFF00B0F4)),
        Triple("crimson", "Crimson", Color(0xFFED4245)),
        Triple("violet", "Violet", Color(0xFF9B59B6))
    )

    fun accentColorFor(key: String): Color =
        AccentOptions.firstOrNull { it.first == key }?.third ?: Color(0xFF5865F2)

    val MentionBg = Color(0x26FAA61A)
    val MentionBar = Color(0xFFFAA61A)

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
    accentColor: String = "blurple",
    content: @Composable () -> Unit
) {
    val base = when (themeMode) {
        "light" -> RustCordColors.LightPalette
        "amoled" -> RustCordColors.AmoledPalette
        "blurple" -> RustCordColors.BlurplePalette
        "crimson" -> RustCordColors.CrimsonPalette
        "forest" -> RustCordColors.ForestPalette
        else -> RustCordColors.AshPalette
    }
    val palette = base.copy(blurple = RustCordColors.accentColorFor(accentColor))

    val scheme = if (palette.isLight) {
        lightColorScheme(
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
    } else {
        darkColorScheme(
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
    }

    CompositionLocalProvider(LocalRustCordPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
