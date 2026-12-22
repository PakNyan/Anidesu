package id.shisen.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.shisen.app.util.AppSettings

fun shapesForTheme(themeId: String): Shapes = when (themeId) {
    AppSettings.THEME_SHINKANSEN -> Shapes(
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(14.dp)
    )
    AppSettings.THEME_SUMI -> Shapes(
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(14.dp)
    )
    AppSettings.THEME_MATCHA -> Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(18.dp),
        extraLarge = RoundedCornerShape(24.dp)
    )
    AppSettings.THEME_YOZORA -> Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(26.dp)
    )
    else -> Shapes( // KUROGANE
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
        extraLarge = RoundedCornerShape(18.dp)
    )
}

@Composable
fun AnidesuTheme(
    themeId: String = AppSettings.THEME_SHINKANSEN,
    isDark: Boolean? = null,
    content: @Composable () -> Unit
) {
    val resolvedDark = isDark ?: (themeId != AppSettings.THEME_SHINKANSEN)
    val colorScheme = anidesuColorSchemeFor(themeId, resolvedDark)
    val extended = anidesuExtendedColorsFor(themeId, resolvedDark)
    val typography = anidesuTypographyFor(themeId)
    val shapes = shapesForTheme(themeId)

    CompositionLocalProvider(LocalAnidesuColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}

@Composable
fun AnidesuAtmosphericBackdrop(
    themeId: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    )
}
