package id.shisen.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import id.shisen.app.util.AppSettings

enum class AnidesuUiArchetype {
    MATTE_MINIMAL,    // Kurogane: matte obsidian + vermilion, architectural split hero & flush top-indicator dock
    EDITORIAL_INK,    // Sumi: charcoal ink + warm ivory, panoramic gallery hero & serif editorial bar
    SAGE_CALM,        // Matcha: deep forest night + celadon sage, inset framed hero & floating pill dock
    MIDNIGHT_VELVET   // Yozora: midnight indigo + champagne gold, full-bleed vignette hero & capsule dock
}

@Immutable
data class ShisenExtendedColors(
    val themeId: String = AppSettings.THEME_KUROGANE,
    val archetype: AnidesuUiArchetype = AnidesuUiArchetype.MATTE_MINIMAL,
    val isLight: Boolean = false,
    val cornerRadiusDp: Int = 10,
    val glowPrimary: Color = Color(0xFFE06D58),
    val glowSecondary: Color = Color(0xFF94A3B8),
    val glassSurface: Color = Color(0xFF14161B),
    val glassBorder: Color = Color(0x1FFFFFFF),
    val goldAccent: Color = Color(0xFFD6B572),
    val mintBadge: Color = Color(0xFF6BA892),
    val dangerBadge: Color = Color(0xFFE06D58)
) {
    val accentGold: Color get() = goldAccent
    val cardBorder: Color get() = glassBorder
    val badgeAiring: Color get() = mintBadge
    val badgeSuccess: Color get() = mintBadge
    val dockSurface: Color get() = glassSurface
}

val LocalShisenColors = staticCompositionLocalOf { ShisenExtendedColors() }

fun shisenColorSchemeFor(themeId: String): ColorScheme = when (themeId) {
    // 2. Sumi (墨) — Dark Charcoal Ink & Warm Ivory
    AppSettings.THEME_SUMI -> darkColorScheme(
        primary = Color(0xFFE4DDD1),          // Warm Ivory Ink
        onPrimary = Color(0xFF151311),
        primaryContainer = Color(0xFF282320),
        onPrimaryContainer = Color(0xFFF3EDE3),
        secondary = Color(0xFFC87D65),        // Muted Terracotta Rust
        onSecondary = Color(0xFF1E120D),
        secondaryContainer = Color(0xFF2B201B),
        onSecondaryContainer = Color(0xFFF3DDD5),
        tertiary = Color(0xFFBFA16A),
        background = Color(0xFF0E0D0C),       // Deep Sumi Charcoal
        onBackground = Color(0xFFF1ECE4),
        surface = Color(0xFF161413),
        onSurface = Color(0xFFF1ECE4),
        surfaceVariant = Color(0xFF211E1C),
        onSurfaceVariant = Color(0xFFA69E94),
        outline = Color(0x28E4DDD1),
        error = Color(0xFFD8746E)
    )

    // 3. Matcha (抹茶) — Deep Pine Night & Celadon Sage
    AppSettings.THEME_MATCHA -> darkColorScheme(
        primary = Color(0xFF84B894),          // Muted Celadon Sage
        onPrimary = Color(0xFF0A170F),
        primaryContainer = Color(0xFF1A2B21),
        onPrimaryContainer = Color(0xFFD3E9D9),
        secondary = Color(0xFFCBB47C),        // Soft Sand Gold
        onSecondary = Color(0xFF1E190C),
        secondaryContainer = Color(0xFF28251C),
        onSecondaryContainer = Color(0xFFECE2C8),
        tertiary = Color(0xFF7CA8A5),
        background = Color(0xFF090F0D),       // Quiet Pine Obsidian
        onBackground = Color(0xFFECF0EA),
        surface = Color(0xFF111A16),
        onSurface = Color(0xFFECF0EA),
        surfaceVariant = Color(0xFF192620),
        onSurfaceVariant = Color(0xFF93A39A),
        outline = Color(0x2684B894),
        error = Color(0xFFD47B72)
    )

    // 4. Yozora (夜空) — Midnight Indigo & Champagne Gold
    AppSettings.THEME_YOZORA -> darkColorScheme(
        primary = Color(0xFFD4B97E),          // Champagne Gold
        onPrimary = Color(0xFF1A1408),
        primaryContainer = Color(0xFF262118),
        onPrimaryContainer = Color(0xFFF5E9CE),
        secondary = Color(0xFF7AA3AC),        // Dusty Mist Teal
        onSecondary = Color(0xFF0B1C20),
        secondaryContainer = Color(0xFF16272E),
        onSecondaryContainer = Color(0xFFCDE2E6),
        tertiary = Color(0xFFC78A86),
        background = Color(0xFF080B14),       // Starless Midnight
        onBackground = Color(0xFFEDE9E0),
        surface = Color(0xFF101624),
        onSurface = Color(0xFFEDE9E0),
        surfaceVariant = Color(0xFF182136),
        onSurfaceVariant = Color(0xFF98A1B5),
        outline = Color(0x26D4B97E),
        error = Color(0xFFD47B72)
    )

    // 1. Kurogane (黒鉄) — Matte Obsidian & Vermilion (Default)
    else -> darkColorScheme(
        primary = Color(0xFFE06D58),          // Muted Coral-Vermilion
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF2D1E1B),
        onPrimaryContainer = Color(0xFFF9DDD7),
        secondary = Color(0xFF94A3B8),
        onSecondary = Color(0xFF111419),
        secondaryContainer = Color(0xFF20242C),
        onSecondaryContainer = Color(0xFFE2E6EC),
        tertiary = Color(0xFFD6B572),
        background = Color(0xFF0C0D10),       // Matte Obsidian Carbon
        onBackground = Color(0xFFEDEBE7),
        surface = Color(0xFF14161B),
        onSurface = Color(0xFFEDEBE7),
        surfaceVariant = Color(0xFF1E2128),
        onSurfaceVariant = Color(0xFF9499A4),
        outline = Color(0x22FFFFFF),
        error = Color(0xFFD96B6B)
    )
}

fun shisenExtendedColorsFor(themeId: String): ShisenExtendedColors = when (themeId) {
    AppSettings.THEME_SUMI -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.EDITORIAL_INK,
        isLight = false,
        cornerRadiusDp = 6,
        glowPrimary = Color(0xFFE4DDD1),
        glowSecondary = Color(0xFFC87D65),
        glassSurface = Color(0xF5161413),
        glassBorder = Color(0x26E4DDD1),
        goldAccent = Color(0xFFBFA16A),
        mintBadge = Color(0xFF6B9E85),
        dangerBadge = Color(0xFFD8746E)
    )

    AppSettings.THEME_MATCHA -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.SAGE_CALM,
        isLight = false,
        cornerRadiusDp = 14,
        glowPrimary = Color(0xFF84B894),
        glowSecondary = Color(0xFFCBB47C),
        glassSurface = Color(0xF2111A16),
        glassBorder = Color(0x2284B894),
        goldAccent = Color(0xFFCBB47C),
        mintBadge = Color(0xFF84B894),
        dangerBadge = Color(0xFFD47B72)
    )

    AppSettings.THEME_YOZORA -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.MIDNIGHT_VELVET,
        isLight = false,
        cornerRadiusDp = 16,
        glowPrimary = Color(0xFFD4B97E),
        glowSecondary = Color(0xFF7AA3AC),
        glassSurface = Color(0xF2101624),
        glassBorder = Color(0x24D4B97E),
        goldAccent = Color(0xFFD4B97E),
        mintBadge = Color(0xFF6BA89B),
        dangerBadge = Color(0xFFD47B72)
    )

    else -> ShisenExtendedColors(
        themeId = AppSettings.THEME_KUROGANE,
        archetype = AnidesuUiArchetype.MATTE_MINIMAL,
        isLight = false,
        cornerRadiusDp = 8,
        glowPrimary = Color(0xFFE06D58),
        glowSecondary = Color(0xFF94A3B8),
        glassSurface = Color(0xF514161B),
        glassBorder = Color(0x1EFFFFFF),
        goldAccent = Color(0xFFD6B572),
        mintBadge = Color(0xFF689F86),
        dangerBadge = Color(0xFFD96B6B)
    )
}
