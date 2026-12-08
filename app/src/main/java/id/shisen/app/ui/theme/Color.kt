package id.shisen.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import id.shisen.app.util.AppSettings

enum class AnidesuUiArchetype {
    STUDIO_BRUTALISM, // Kurogane: crisp 4dp monoliths, vermilion accent, flush hairline bar
    EDITORIAL_PAPER,  // Washi: warm cream light paper, serif headlines, ink borders
    CASSETTE_CRT,     // Shibuya '99: CRT phosphor amber/lime, 2dp hardware bezel, scanlines
    UKIYOE_NOCTURNE   // Yozora: midnight indigo silk, antique gold leaf, 20dp organic curves
}

@Immutable
data class ShisenExtendedColors(
    val themeId: String = AppSettings.THEME_KUROGANE,
    val archetype: AnidesuUiArchetype = AnidesuUiArchetype.STUDIO_BRUTALISM,
    val isLight: Boolean = false,
    val cornerRadiusDp: Int = 4,
    val borderWidthDp: Float = 1f,
    val glowPrimary: Color = Color(0xFFFF462E),
    val glowSecondary: Color = Color(0xFFF2EFE9),
    val glassSurface: Color = Color(0xFF15181E),
    val glassBorder: Color = Color(0xFF2B303B),
    val goldAccent: Color = Color(0xFFF4B942),
    val mintBadge: Color = Color(0xFF34D399),
    val dangerBadge: Color = Color(0xFFFF462E)
) {
    val accentGold: Color get() = goldAccent
    val cardBorder: Color get() = glassBorder
    val badgeAiring: Color get() = mintBadge
    val badgeSuccess: Color get() = mintBadge
    val dockSurface: Color get() = glassSurface
}

val LocalShisenColors = staticCompositionLocalOf { ShisenExtendedColors() }

fun shisenColorSchemeFor(themeId: String): ColorScheme = when (themeId) {
    // 2. Washi (和紙) — Warm Kyoto Daylight Editorial Light Theme
    AppSettings.THEME_WASHI -> lightColorScheme(
        primary = Color(0xFFD64527),            // Persimmon Hanko Vermilion
        onPrimary = Color(0xFFFDFBF6),
        primaryContainer = Color(0xFFF6DDD5),
        onPrimaryContainer = Color(0xFF54160A),
        secondary = Color(0xFF264653),          // Aizome Botanical Indigo
        onSecondary = Color(0xFFFDFBF6),
        secondaryContainer = Color(0xFFDCE7EB),
        onSecondaryContainer = Color(0xFF10252E),
        tertiary = Color(0xFF9E7B2F),           // Antique Brass
        background = Color(0xFFF5F0E6),         // Warm Washi Paper
        onBackground = Color(0xFF191714),       // Sumi Ink
        surface = Color(0xFFFDFBF6),            // Cream Linen Card
        onSurface = Color(0xFF191714),
        surfaceVariant = Color(0xFFEBE3D5),
        onSurfaceVariant = Color(0xFF5D564C),
        outline = Color(0xFFD6CCBA),
        error = Color(0xFFB91C1C)
    )

    // 3. Shibuya '99 (渋谷99) — Y2K CRT Cassette Hardware Futurism
    AppSettings.THEME_SHIBUYA99 -> darkColorScheme(
        primary = Color(0xFFFFB000),            // CRT Phosphor Amber
        onPrimary = Color(0xFF1A1200),
        primaryContainer = Color(0xFF3A2900),
        onPrimaryContainer = Color(0xFFFFE08A),
        secondary = Color(0xFFA3FF12),          // Phosphor Lime LED
        onSecondary = Color(0xFF101C00),
        secondaryContainer = Color(0xFF253808),
        onSecondaryContainer = Color(0xFFD8FF94),
        tertiary = Color(0xFFE2DFD0),           // Tape Chrome Ivory
        background = Color(0xFF0B0D0A),         // Deep Phosphor Obsidian
        onBackground = Color(0xFFEFEAD8),
        surface = Color(0xFF141812),            // CRT Bezel Olive-Black
        onSurface = Color(0xFFEFEAD8),
        surfaceVariant = Color(0xFF1E241B),
        onSurfaceVariant = Color(0xFF9EA693),
        outline = Color(0xFF384231),
        error = Color(0xFFFF5252)
    )

    // 4. Yozora (夜空) — Midnight Ukiyo-e Indigo & Antique Gold Leaf
    AppSettings.THEME_YOZORA -> darkColorScheme(
        primary = Color(0xFFD9B15F),            // Kinpaku Gold Leaf
        onPrimary = Color(0xFF241A06),
        primaryContainer = Color(0xFF362A13),
        onPrimaryContainer = Color(0xFFF7E4B6),
        secondary = Color(0xFF6BA89B),          // Celadon Jade
        onSecondary = Color(0xFF0A241F),
        secondaryContainer = Color(0xFF173630),
        onSecondaryContainer = Color(0xFFC5ECE3),
        tertiary = Color(0xFFD47B72),           // Dried Camellia
        background = Color(0xFF0A0F1A),         // Midnight Sumi Indigo
        onBackground = Color(0xFFEDE8DC),       // Moonlit Ivory
        surface = Color(0xFF111827),            // Indigo Silk
        onSurface = Color(0xFFEDE8DC),
        surfaceVariant = Color(0xFF1A2438),
        onSurfaceVariant = Color(0xFFA2ABC0),
        outline = Color(0x47D9B15F),
        error = Color(0xFFE57373)
    )

    // 1. Kurogane (黒鉄) — Tactical Studio Brutalism (Default)
    else -> darkColorScheme(
        primary = Color(0xFFFF462E),            // Signal Studio Vermilion
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF42140E),
        onPrimaryContainer = Color(0xFFFFDAD4),
        secondary = Color(0xFF9CA3AF),          // Machined Steel
        onSecondary = Color(0xFF111317),
        secondaryContainer = Color(0xFF222731),
        onSecondaryContainer = Color(0xFFE5E7EB),
        tertiary = Color(0xFFF4B942),           // Drafting Amber
        background = Color(0xFF0E1014),         // Matte Carbon
        onBackground = Color(0xFFF2EFE9),       // Bone Drafting Paper
        surface = Color(0xFF15181F),            // Slate Panel
        onSurface = Color(0xFFF2EFE9),
        surfaceVariant = Color(0xFF1F242E),
        onSurfaceVariant = Color(0xFF949BA8),
        outline = Color(0xFF2D3340),
        error = Color(0xFFEF4444)
    )
}

fun shisenExtendedColorsFor(themeId: String): ShisenExtendedColors = when (themeId) {
    AppSettings.THEME_WASHI -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.EDITORIAL_PAPER,
        isLight = true,
        cornerRadiusDp = 8,
        borderWidthDp = 1f,
        glowPrimary = Color(0xFFD64527),
        glowSecondary = Color(0xFF264653),
        glassSurface = Color(0xFFFDFBF6),
        glassBorder = Color(0xFFD8CEBC),
        goldAccent = Color(0xFFC27D1A),
        mintBadge = Color(0xFF264653),
        dangerBadge = Color(0xFFB91C1C)
    )

    AppSettings.THEME_SHIBUYA99 -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.CASSETTE_CRT,
        isLight = false,
        cornerRadiusDp = 2,
        borderWidthDp = 1.5f,
        glowPrimary = Color(0xFFFFB000),
        glowSecondary = Color(0xFFA3FF12),
        glassSurface = Color(0xFF141812),
        glassBorder = Color(0xFF44523A),
        goldAccent = Color(0xFFFFB000),
        mintBadge = Color(0xFF3E6B10),
        dangerBadge = Color(0xFFFF5252)
    )

    AppSettings.THEME_YOZORA -> ShisenExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.UKIYOE_NOCTURNE,
        isLight = false,
        cornerRadiusDp = 20,
        borderWidthDp = 0.75f,
        glowPrimary = Color(0xFFD9B15F),
        glowSecondary = Color(0xFF6BA89B),
        glassSurface = Color(0xEB111827),
        glassBorder = Color(0x47D9B15F),
        goldAccent = Color(0xFFD9B15F),
        mintBadge = Color(0xFF2D6A5F),
        dangerBadge = Color(0xFFE57373)
    )

    else -> ShisenExtendedColors(
        themeId = AppSettings.THEME_KUROGANE,
        archetype = AnidesuUiArchetype.STUDIO_BRUTALISM,
        isLight = false,
        cornerRadiusDp = 4,
        borderWidthDp = 1f,
        glowPrimary = Color(0xFFFF462E),
        glowSecondary = Color(0xFFF4B942),
        glassSurface = Color(0xFF15181F),
        glassBorder = Color(0xFF2D3340),
        goldAccent = Color(0xFFF4B942),
        mintBadge = Color(0xFF1F6F58),
        dangerBadge = Color(0xFFFF462E)
    )
}
