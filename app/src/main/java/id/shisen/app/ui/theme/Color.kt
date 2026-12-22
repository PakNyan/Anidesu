package id.shisen.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import id.shisen.app.util.AppSettings

enum class AnidesuUiArchetype {
    SHINKANSEN_RAIL,  // Shinkansen Rail: washi/night express rail, rotated vertical spine, boarding-pass cards & departure timetable
    MATTE_MINIMAL,    // Kurogane: matte obsidian + vermilion, architectural split hero & flush top-indicator dock
    EDITORIAL_INK,    // Sumi: charcoal ink + warm ivory, panoramic gallery hero & serif editorial bar
    SAGE_CALM,        // Matcha: deep forest night + celadon sage, inset framed hero & floating pill dock
    MIDNIGHT_VELVET   // Yozora: midnight indigo + champagne gold, full-bleed vignette hero & capsule dock
}

@Immutable
data class AnidesuExtendedColors(
    val themeId: String = AppSettings.THEME_SHINKANSEN,
    val archetype: AnidesuUiArchetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
    val isLight: Boolean = true,
    val cornerRadiusDp: Int = 8,
    val glowPrimary: Color = Color(0xFF1D4ED8),
    val glowSecondary: Color = Color(0xFFB91C1C),
    val glassSurface: Color = Color(0xFFFFFFFF),
    val glassBorder: Color = Color(0xFFD6D1C7),
    val goldAccent: Color = Color(0xFFB45309),
    val mintBadge: Color = Color(0xFF047857),
    val dangerBadge: Color = Color(0xFFB91C1C)
) {
    val accentGold: Color get() = goldAccent
    val cardBorder: Color get() = glassBorder
    val badgeAiring: Color get() = mintBadge
    val badgeSuccess: Color get() = mintBadge
    val dockSurface: Color get() = glassSurface
}

val LocalAnidesuColors = staticCompositionLocalOf { AnidesuExtendedColors() }

fun anidesuColorSchemeFor(themeId: String, isDark: Boolean = themeId != AppSettings.THEME_SHINKANSEN): ColorScheme = when (themeId) {
    // 0. Shinkansen Rail (新幹線) — Washi Paper Light & Night Express Dark
    AppSettings.THEME_SHINKANSEN -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFF3B82F6),          // Electric Shinkansen Cobalt
            onPrimary = Color(0xFF061530),
            primaryContainer = Color(0xFF172554),
            onPrimaryContainer = Color(0xFFDBEAFE),
            secondary = Color(0xFFEF4444),        // Hanko Crimson Signal
            onSecondary = Color(0xFF2B0707),
            secondaryContainer = Color(0xFF3A1318),
            onSecondaryContainer = Color(0xFFFEE2E2),
            tertiary = Color(0xFFF59E0B),
            background = Color(0xFF0B0F17),       // Midnight Shinkansen Cabin
            onBackground = Color(0xFFF1F5F9),
            surface = Color(0xFF121824),
            onSurface = Color(0xFFF1F5F9),
            surfaceContainerLow = Color(0xFF161E2E),
            surfaceVariant = Color(0xFF1B2436),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF283548),
            outlineVariant = Color(0xFF233044),
            error = Color(0xFFF87171)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF1D4ED8),          // Shinkansen Cobalt Blue
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDBEAFE),
            onPrimaryContainer = Color(0xFF1E3A8A),
            secondary = Color(0xFFB91C1C),        // Japanese Hanko Crimson
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFEE2E2),
            onSecondaryContainer = Color(0xFF7F1D1D),
            tertiary = Color(0xFFB45309),
            background = Color(0xFFFAF7F2),       // Warm Washi Paper
            onBackground = Color(0xFF111827),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF111827),
            surfaceContainerLow = Color(0xFFF3EFE6),
            surfaceVariant = Color(0xFFEDE7DC),
            onSurfaceVariant = Color(0xFF4B5563),
            outline = Color(0xFFD6D1C7),
            outlineVariant = Color(0xFFE5E0D6),
            error = Color(0xFFDC2626)
        )
    }

    // 2. Sumi (墨) — Ink & Warm Ivory (Light & Dark)
    AppSettings.THEME_SUMI -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFE4DDD1),
            onPrimary = Color(0xFF151311),
            primaryContainer = Color(0xFF282320),
            onPrimaryContainer = Color(0xFFF3EDE3),
            secondary = Color(0xFFC87D65),
            onSecondary = Color(0xFF1E120D),
            secondaryContainer = Color(0xFF2B201B),
            onSecondaryContainer = Color(0xFFF3DDD5),
            tertiary = Color(0xFFBFA16A),
            background = Color(0xFF0E0D0C),
            onBackground = Color(0xFFF1ECE4),
            surface = Color(0xFF161413),
            onSurface = Color(0xFFF1ECE4),
            surfaceVariant = Color(0xFF211E1C),
            onSurfaceVariant = Color(0xFFA69E94),
            outline = Color(0x28E4DDD1),
            error = Color(0xFFD8746E)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF292524),
            onPrimary = Color(0xFFFAF8F5),
            primaryContainer = Color(0xFFE7E2D8),
            onPrimaryContainer = Color(0xFF1C1917),
            secondary = Color(0xFFB4533C),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF6DFD8),
            onSecondaryContainer = Color(0xFF5D2114),
            tertiary = Color(0xFF9A7B42),
            background = Color(0xFFF8F5F0),
            onBackground = Color(0xFF1C1917),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF1C1917),
            surfaceVariant = Color(0xFFECE6DC),
            onSurfaceVariant = Color(0xFF57534E),
            outline = Color(0xFFD6CFC4),
            error = Color(0xFFDC2626)
        )
    }

    // 3. Matcha (抹茶) — Pine & Celadon Sage (Light & Dark)
    AppSettings.THEME_MATCHA -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFF84B894),
            onPrimary = Color(0xFF0A170F),
            primaryContainer = Color(0xFF1A2B21),
            onPrimaryContainer = Color(0xFFD3E9D9),
            secondary = Color(0xFFCBB47C),
            onSecondary = Color(0xFF1E190C),
            secondaryContainer = Color(0xFF28251C),
            onSecondaryContainer = Color(0xFFECE2C8),
            tertiary = Color(0xFF7CA8A5),
            background = Color(0xFF090F0D),
            onBackground = Color(0xFFECF0EA),
            surface = Color(0xFF111A16),
            onSurface = Color(0xFFECF0EA),
            surfaceVariant = Color(0xFF192620),
            onSurfaceVariant = Color(0xFF93A39A),
            outline = Color(0x2684B894),
            error = Color(0xFFD47B72)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF2F6844),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD5E9DA),
            onPrimaryContainer = Color(0xFF123720),
            secondary = Color(0xFF9E7B2F),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF3E8CC),
            onSecondaryContainer = Color(0xFF423008),
            tertiary = Color(0xFF3E6F6C),
            background = Color(0xFFF3F6F1),
            onBackground = Color(0xFF162019),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF162019),
            surfaceVariant = Color(0xFFE4EBE1),
            onSurfaceVariant = Color(0xFF495A4E),
            outline = Color(0xFFC8D3C4),
            error = Color(0xFFC62828)
        )
    }

    // 4. Yozora (夜空) — Indigo & Champagne (Light & Dark)
    AppSettings.THEME_YOZORA -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFD4B97E),
            onPrimary = Color(0xFF1A1408),
            primaryContainer = Color(0xFF262118),
            onPrimaryContainer = Color(0xFFF5E9CE),
            secondary = Color(0xFF7AA3AC),
            onSecondary = Color(0xFF0B1C20),
            secondaryContainer = Color(0xFF16272E),
            onSecondaryContainer = Color(0xFFCDE2E6),
            tertiary = Color(0xFFC78A86),
            background = Color(0xFF080B14),
            onBackground = Color(0xFFEDE9E0),
            surface = Color(0xFF101624),
            onSurface = Color(0xFFEDE9E0),
            surfaceVariant = Color(0xFF182136),
            onSurfaceVariant = Color(0xFF98A1B5),
            outline = Color(0x26D4B97E),
            error = Color(0xFFD47B72)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF31447C),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDBE2FA),
            onPrimaryContainer = Color(0xFF162248),
            secondary = Color(0xFF8C6D2E),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFF3E6C6),
            onSecondaryContainer = Color(0xFF3D2E0C),
            tertiary = Color(0xFF3E6F79),
            background = Color(0xFFF4F6FA),
            onBackground = Color(0xFF131826),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF131826),
            surfaceVariant = Color(0xFFE5EAF2),
            onSurfaceVariant = Color(0xFF4C556B),
            outline = Color(0xFFCBD2DF),
            error = Color(0xFFDC2626)
        )
    }

    // 1. Kurogane (黒鉄) — Matte Obsidian/Slate & Vermilion (Light & Dark)
    else -> if (isDark) {
        darkColorScheme(
            primary = Color(0xFFE06D58),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF2D1E1B),
            onPrimaryContainer = Color(0xFFF9DDD7),
            secondary = Color(0xFF94A3B8),
            onSecondary = Color(0xFF111419),
            secondaryContainer = Color(0xFF20242C),
            onSecondaryContainer = Color(0xFFE2E6EC),
            tertiary = Color(0xFFD6B572),
            background = Color(0xFF0C0D10),
            onBackground = Color(0xFFEDEBE7),
            surface = Color(0xFF14161B),
            onSurface = Color(0xFFEDEBE7),
            surfaceVariant = Color(0xFF1E2128),
            onSurfaceVariant = Color(0xFF9499A4),
            outline = Color(0x22FFFFFF),
            error = Color(0xFFD96B6B)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFC84B36),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFCE2DD),
            onPrimaryContainer = Color(0xFF5D190E),
            secondary = Color(0xFF475569),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE2E8F0),
            onSecondaryContainer = Color(0xFF1E293B),
            tertiary = Color(0xFFB4862C),
            background = Color(0xFFF7F7F8),
            onBackground = Color(0xFF14161A),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF14161A),
            surfaceVariant = Color(0xFFECEEF2),
            onSurfaceVariant = Color(0xFF525866),
            outline = Color(0xFFD4D7DD),
            error = Color(0xFFDC2626)
        )
    }
}

fun anidesuExtendedColorsFor(themeId: String, isDark: Boolean = themeId != AppSettings.THEME_SHINKANSEN): AnidesuExtendedColors = when (themeId) {
    AppSettings.THEME_SHINKANSEN -> if (isDark) {
        AnidesuExtendedColors(
            themeId = themeId,
            archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
            isLight = false,
            cornerRadiusDp = 8,
            glowPrimary = Color(0xFF3B82F6),
            glowSecondary = Color(0xFFEF4444),
            glassSurface = Color(0xFF121824),
            glassBorder = Color(0xFF283548),
            goldAccent = Color(0xFFF59E0B),
            mintBadge = Color(0xFF10B981),
            dangerBadge = Color(0xFFEF4444)
        )
    } else {
        AnidesuExtendedColors(
            themeId = themeId,
            archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
            isLight = true,
            cornerRadiusDp = 8,
            glowPrimary = Color(0xFF1D4ED8),
            glowSecondary = Color(0xFFB91C1C),
            glassSurface = Color(0xFFFFFFFF),
            glassBorder = Color(0xFFD6D1C7),
            goldAccent = Color(0xFFB45309),
            mintBadge = Color(0xFF047857),
            dangerBadge = Color(0xFFB91C1C)
        )
    }

    AppSettings.THEME_SUMI -> AnidesuExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
        isLight = !isDark,
        cornerRadiusDp = 8,
        glowPrimary = if (isDark) Color(0xFFE4DDD1) else Color(0xFF292524),
        glowSecondary = if (isDark) Color(0xFFC87D65) else Color(0xFFB4533C),
        glassSurface = if (isDark) Color(0xFF161413) else Color(0xFFFFFFFF),
        glassBorder = if (isDark) Color(0x2EE4DDD1) else Color(0xFFD6CFC4),
        goldAccent = Color(0xFFBFA16A),
        mintBadge = Color(0xFF6B9E85),
        dangerBadge = Color(0xFFD8746E)
    )

    AppSettings.THEME_MATCHA -> AnidesuExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
        isLight = !isDark,
        cornerRadiusDp = 8,
        glowPrimary = if (isDark) Color(0xFF84B894) else Color(0xFF2F6844),
        glowSecondary = if (isDark) Color(0xFFCBB47C) else Color(0xFF9E7B2F),
        glassSurface = if (isDark) Color(0xFF111A16) else Color(0xFFFFFFFF),
        glassBorder = if (isDark) Color(0x2A84B894) else Color(0xFFC8D3C4),
        goldAccent = Color(0xFFCBB47C),
        mintBadge = Color(0xFF84B894),
        dangerBadge = Color(0xFFD47B72)
    )

    AppSettings.THEME_YOZORA -> AnidesuExtendedColors(
        themeId = themeId,
        archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
        isLight = !isDark,
        cornerRadiusDp = 8,
        glowPrimary = if (isDark) Color(0xFFD4B97E) else Color(0xFF31447C),
        glowSecondary = Color(0xFF7AA3AC),
        glassSurface = if (isDark) Color(0xFF101624) else Color(0xFFFFFFFF),
        glassBorder = if (isDark) Color(0x2CD4B97E) else Color(0xFFCBD2DF),
        goldAccent = Color(0xFFD4B97E),
        mintBadge = Color(0xFF6BA89B),
        dangerBadge = Color(0xFFD47B72)
    )

    else -> AnidesuExtendedColors(
        themeId = AppSettings.THEME_KUROGANE,
        archetype = AnidesuUiArchetype.SHINKANSEN_RAIL,
        isLight = !isDark,
        cornerRadiusDp = 8,
        glowPrimary = if (isDark) Color(0xFFE06D58) else Color(0xFFC84B36),
        glowSecondary = Color(0xFF94A3B8),
        glassSurface = if (isDark) Color(0xFF14161B) else Color(0xFFFFFFFF),
        glassBorder = if (isDark) Color(0x28FFFFFF) else Color(0xFFD4D7DD),
        goldAccent = Color(0xFFD6B572),
        mintBadge = Color(0xFF689F86),
        dangerBadge = Color(0xFFD96B6B)
    )
}
