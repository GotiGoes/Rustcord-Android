package app.rustcord.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

data class NitroGradientPreset(
    val id: Int,
    val name: String,
    val isLight: Boolean,
    val stops: List<Color>
) {
    fun swatchBrush(): Brush = Brush.linearGradient(colors = stops)
}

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
    val textPrimary: Color = Color(0xFFEFEFF1),
    val textSecondary: Color = Color(0xFFABACB2),
    val textMuted: Color = Color(0xFF96979E),
    val isLight: Boolean = false,
    val gradientColors: List<Color> = emptyList(),
    val uiTheme: String = "classic",
    val highContrast: Boolean = false
) {
    val hasGradient: Boolean get() = gradientColors.size >= 2
    val cardCornerDp: Int get() = if (uiTheme == "pill") 20 else 12
    val controlCornerDp: Int get() = if (uiTheme == "pill") 22 else 10

    fun backdropBrush(): Brush? =
        if (gradientColors.size >= 2) {
            Brush.verticalGradient(
                colors = gradientColors.map { c ->
                    lerp(chatBg, c, if (isLight) 0.24f else 0.30f)
                }
            )
        } else null
}

object RustCordColors {
    // Exact Discord / RustCord Refresh tokens from original apps/rustcord/src/style.rs
    val DarkPalette = RustCordPalette(
        railBg = Color(0xFF121214),
        sidebarBg = Color(0xFF1A1A1E),
        chatBg = Color(0xFF202024),
        inputBg = Color(0xFF222327),
        elevatedBg = Color(0xFF242429),
        divider = Color(0xFF2C2D32),
        textPrimary = Color(0xFFEFEFF1),
        textSecondary = Color(0xFFABACB2),
        textMuted = Color(0xFF81828A)
    )

    val AshPalette = RustCordPalette(
        railBg = Color(0xFF2C2D32),
        sidebarBg = Color(0xFF323339),
        chatBg = Color(0xFF36373E),
        inputBg = Color(0xFF393A41),
        elevatedBg = Color(0xFF3C3D45),
        divider = Color(0xFF45464F),
        textPrimary = Color(0xFFF3F3F4),
        textSecondary = Color(0xFFC5C6CA),
        textMuted = Color(0xFF999AA1)
    )

    val OnyxPalette = RustCordPalette(
        railBg = Color(0xFF000000),
        sidebarBg = Color(0xFF0A0A0C),
        chatBg = Color(0xFF000000),
        inputBg = Color(0xFF101013),
        elevatedBg = Color(0xFF121214),
        divider = Color(0xFF1F2024),
        textPrimary = Color(0xFFDCDCDF),
        textSecondary = Color(0xFFB5B6BC),
        textMuted = Color(0xFF81828A)
    )

    val LightPalette = RustCordPalette(
        railBg = Color(0xFFEAEBED),
        sidebarBg = Color(0xFFF3F3F4),
        chatBg = Color(0xFFFBFBFB),
        inputBg = Color(0xFFF0F1F3),
        elevatedBg = Color(0xFFFFFFFF),
        divider = Color(0xFFD9DBDF),
        textPrimary = Color(0xFF28282D),
        textSecondary = Color(0xFF4E5058),
        textMuted = Color(0xFF6D6F78),
        isLight = true
    )

    // Legacy named palettes kept for backwards compatibility
    val AmoledPalette = OnyxPalette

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

    /**
     * Exact 24 Official Discord / RustCord Nitro Gradient Client Themes
     * ported verbatim from original RustCord's GRADIENT_PRESETS (apps/rustcord/src/style.rs).
     */
    val NitroGradients: List<NitroGradientPreset> = listOf(
        // Dark Nitro presets
        NitroGradientPreset(8, "Sunset", false, listOf(Color(0xFF48288C), Color(0xFFDB7F4B))),
        NitroGradientPreset(9, "Chroma Glow", false, listOf(Color(0xFF0EB5BF), Color(0xFF4C0CE0), Color(0xFFA308A7), Color(0xFF218BE0))),
        NitroGradientPreset(10, "Forest", false, listOf(Color(0xFF142215), Color(0xFF2D4D39), Color(0xFF5A7C58), Color(0xFFA98E4B))),
        NitroGradientPreset(11, "Crimson Moon", false, listOf(Color(0xFF950909), Color(0xFF000000))),
        NitroGradientPreset(12, "Midnight Blurple", false, listOf(Color(0xFF5348CA), Color(0xFF140730))),
        NitroGradientPreset(13, "Mars", false, listOf(Color(0xFF895240), Color(0xFF8F4343))),
        NitroGradientPreset(14, "Dusk", false, listOf(Color(0xFF665069), Color(0xFF91A3D1))),
        NitroGradientPreset(15, "Under the Sea", false, listOf(Color(0xFF647962), Color(0xFF588575), Color(0xFF6A8482))),
        NitroGradientPreset(17, "Retro Storm", false, listOf(Color(0xFF3A7CA1), Color(0xFF58579A), Color(0xFF3A7CA1))),
        NitroGradientPreset(18, "Neon Nights", false, listOf(Color(0xFF01A89E), Color(0xFF7D60BA), Color(0xFFB43898))),
        NitroGradientPreset(20, "Strawberry Lemonade", false, listOf(Color(0xFFAF1A6C), Color(0xFFC26B20), Color(0xFFE7A525))),
        NitroGradientPreset(21, "Aurora", false, listOf(Color(0xFF062053), Color(0xFF191FBB), Color(0xFF13929A), Color(0xFF218573))),
        NitroGradientPreset(19, "Sepia", false, listOf(Color(0xFF857664), Color(0xFF5B4421))),
        NitroGradientPreset(22, "Blurple Twilight", false, listOf(Color(0xFF2C3FE7), Color(0xFF261D83))),
        NitroGradientPreset(23, "Hexagon", false, listOf(Color(0xFF4645FF), Color(0xFFAF01F3), Color(0xFFFF6698), Color(0xFFF89A03))),
        // Light Nitro presets
        NitroGradientPreset(0, "Mint Apple", true, listOf(Color(0xFF56B69F), Color(0xFF63BC61), Color(0xFF9ECA67))),
        NitroGradientPreset(1, "Citrus Sherbert", true, listOf(Color(0xFFF3B336), Color(0xFFEE8558))),
        NitroGradientPreset(2, "Retro Raincloud", true, listOf(Color(0xFF3A7CA1), Color(0xFF7F7EB9), Color(0xFF3A7CA1))),
        NitroGradientPreset(3, "Hanami", true, listOf(Color(0xFFEFAAB3), Color(0xFFEFD696), Color(0xFFA6DAA2))),
        NitroGradientPreset(4, "Sunrise", true, listOf(Color(0xFF9F4175), Color(0xFFC49064), Color(0xFFA6953D))),
        NitroGradientPreset(5, "Cotton Candy", true, listOf(Color(0xFFF4ABB8), Color(0xFFB1C2FC))),
        NitroGradientPreset(6, "LoFi Vibes", true, listOf(Color(0xFFA4C0F7), Color(0xFFA9E4E8), Color(0xFFB0E2B8), Color(0xFFCFDFA2))),
        NitroGradientPreset(7, "Desert Khaki", true, listOf(Color(0xFFE7DBD0), Color(0xFFDFD0B2), Color(0xFFE0D6A3))),
        NitroGradientPreset(16, "Memory Lane", true, listOf(Color(0xFF7289DA), Color(0xFF4E5D94)))
    )

    fun gradientById(id: Int): NitroGradientPreset? = NitroGradients.firstOrNull { it.id == id }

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

    private fun desaturate(c: Color, amount: Float): Color {
        if (amount >= 0.99f) return c
        val lum = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
        val gray = Color(lum, lum, lum, c.alpha)
        return lerp(gray, c, amount.coerceIn(0f, 1f))
    }

    fun buildPalette(
        themeMode: String,
        accentColor: String,
        gradientThemeId: Int = -1,
        uiTheme: String = "classic",
        saturation: Float = 1.0f,
        highContrast: Boolean = false
    ): RustCordPalette {
        val gradient = if (gradientThemeId >= 0) gradientById(gradientThemeId) else null
        var p = if (gradient != null) {
            val base = if (gradient.isLight) LightPalette else DarkPalette
            val lead = gradient.stops.first()
            val tail = gradient.stops.last()
            val mixAmt = if (gradient.isLight) 0.16f else 0.22f
            base.copy(
                railBg = lerp(base.railBg, tail, mixAmt * 1.15f),
                sidebarBg = lerp(base.sidebarBg, lead, mixAmt * 0.95f),
                chatBg = lerp(base.chatBg, lead, mixAmt * 0.72f),
                inputBg = lerp(base.inputBg, tail, mixAmt * 0.85f),
                elevatedBg = lerp(base.elevatedBg, lead, mixAmt * 0.90f),
                divider = lerp(base.divider, tail, mixAmt),
                gradientColors = gradient.stops
            )
        } else {
            when (themeMode) {
                "light" -> LightPalette
                "ash" -> AshPalette
                "onyx", "amoled" -> OnyxPalette
                "blurple" -> BlurplePalette
                "crimson" -> CrimsonPalette
                "forest" -> ForestPalette
                else -> DarkPalette
            }
        }

        p = p.copy(
            blurple = accentColorFor(accentColor),
            uiTheme = uiTheme,
            highContrast = highContrast
        )

        if (saturation < 0.99f) {
            p = p.copy(
                railBg = desaturate(p.railBg, saturation),
                sidebarBg = desaturate(p.sidebarBg, saturation),
                chatBg = desaturate(p.chatBg, saturation),
                inputBg = desaturate(p.inputBg, saturation),
                elevatedBg = desaturate(p.elevatedBg, saturation),
                blurple = desaturate(p.blurple, saturation),
                online = desaturate(p.online, saturation),
                idle = desaturate(p.idle, saturation),
                dnd = desaturate(p.dnd, saturation),
                gradientColors = p.gradientColors.map { desaturate(it, saturation) }
            )
        }

        if (highContrast) {
            p = if (p.isLight) {
                p.copy(
                    textPrimary = Color.Black,
                    textSecondary = Color(0xFF202226),
                    textMuted = Color(0xFF3E4148),
                    divider = Color(0xFF8C919B)
                )
            } else {
                p.copy(
                    textPrimary = Color.White,
                    textSecondary = Color(0xFFE4E6EB),
                    textMuted = Color(0xFFC2C6CE),
                    divider = Color(0xFF6B707B)
                )
            }
        }

        return p
    }

    val MentionBg = Color(0x26FAA61A)
    val MentionBar = Color(0xFFFAA61A)

    val RailBg = DarkPalette.railBg
    val SidebarBg = DarkPalette.sidebarBg
    val ChatBg = DarkPalette.chatBg
    val InputBg = DarkPalette.inputBg
    val ElevatedBg = DarkPalette.elevatedBg
    val Blurple = DarkPalette.blurple
    val Online = DarkPalette.online
    val Idle = DarkPalette.idle
    val Dnd = DarkPalette.dnd
    val Offline = DarkPalette.offline
    val TextPrimary = DarkPalette.textPrimary
    val TextSecondary = DarkPalette.textSecondary
    val TextMuted = DarkPalette.textMuted
    val Divider = DarkPalette.divider
}

val LocalRustCordPalette = staticCompositionLocalOf { RustCordColors.DarkPalette }

@Composable
fun RustCordTheme(
    themeMode: String = "dark",
    accentColor: String = "blurple",
    gradientThemeId: Int = -1,
    uiTheme: String = "classic",
    saturation: Float = 1.0f,
    highContrast: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = RustCordColors.buildPalette(
        themeMode = themeMode,
        accentColor = accentColor,
        gradientThemeId = gradientThemeId,
        uiTheme = uiTheme,
        saturation = saturation,
        highContrast = highContrast
    )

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
