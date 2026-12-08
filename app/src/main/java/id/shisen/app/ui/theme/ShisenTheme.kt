package id.shisen.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import id.shisen.app.util.AppSettings

fun shapesForTheme(themeId: String): Shapes = when (themeId) {
    AppSettings.THEME_WASHI -> Shapes(
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
        extraLarge = RoundedCornerShape(16.dp)
    )
    AppSettings.THEME_SHIBUYA99 -> Shapes(
        small = RoundedCornerShape(2.dp),
        medium = RoundedCornerShape(2.dp),
        large = RoundedCornerShape(4.dp),
        extraLarge = RoundedCornerShape(4.dp)
    )
    AppSettings.THEME_YOZORA -> Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp)
    )
    else -> Shapes( // KUROGANE
        small = RoundedCornerShape(2.dp),
        medium = RoundedCornerShape(4.dp),
        large = RoundedCornerShape(6.dp),
        extraLarge = RoundedCornerShape(8.dp)
    )
}

@Composable
fun ShisenTheme(
    themeId: String = AppSettings.THEME_KUROGANE,
    content: @Composable () -> Unit
) {
    val colorScheme = shisenColorSchemeFor(themeId)
    val extended = shisenExtendedColorsFor(themeId)
    val typography = anidesuTypographyFor(themeId)
    val shapes = shapesForTheme(themeId)

    CompositionLocalProvider(LocalShisenColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}

@Composable
fun ShisenAtmosphericBackdrop(
    themeId: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalShisenColors.current
    val bg = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            when (ext.archetype) {
                AnidesuUiArchetype.STUDIO_BRUTALISM -> {
                    // Subtle architectural drafting margin rules & corner ticks
                    val ruleColor = Color.White.copy(alpha = 0.045f)
                    val marginX = 16.dp.toPx()
                    drawLine(ruleColor, Offset(marginX, 0f), Offset(marginX, h), strokeWidth = 1f)
                    drawLine(ruleColor, Offset(w - marginX, 0f), Offset(w - marginX, h), strokeWidth = 1f)

                    val step = 120.dp.toPx()
                    var y = step
                    while (y < h) {
                        drawLine(
                            Color.White.copy(alpha = 0.05f),
                            Offset(marginX - 5.dp.toPx(), y),
                            Offset(marginX + 5.dp.toPx(), y),
                            strokeWidth = 1f
                        )
                        y += step
                    }
                    // Top subtle vermilion architectural hairline accent
                    drawLine(
                        ext.glowPrimary.copy(alpha = 0.18f),
                        Offset(0f, 1.dp.toPx()),
                        Offset(w * 0.42f, 1.dp.toPx()),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                AnidesuUiArchetype.EDITORIAL_PAPER -> {
                    // Warm Kyoto paper subtle edge shading & fine manuscript vertical rule
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFE7DEC9).copy(alpha = 0.45f),
                                Color.Transparent,
                                Color(0xFFE5DAC2).copy(alpha = 0.35f)
                            )
                        )
                    )
                    val ruleX = w - 24.dp.toPx()
                    drawLine(
                        color = Color(0xFFD64527).copy(alpha = 0.14f),
                        start = Offset(ruleX, 0f),
                        end = Offset(ruleX, h),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                AnidesuUiArchetype.CASSETTE_CRT -> {
                    // Subtle CRT horizontal scanlines + viewfinder crosshairs
                    val scanStep = 4.dp.toPx()
                    var y = 0f
                    val scanColor = Color(0xFFA3FF12).copy(alpha = 0.025f)
                    while (y < h) {
                        drawLine(scanColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                        y += scanStep
                    }
                    // Subtle phosphor amber top bloom
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(ext.glowPrimary.copy(alpha = 0.06f), Color.Transparent),
                            startY = 0f,
                            endY = h * 0.3f
                        )
                    )
                }

                AnidesuUiArchetype.UKIYOE_NOCTURNE -> {
                    // Delicate concentric temple-ripple / moon arcs in antique gold leaf
                    val arcColor = ext.glowPrimary.copy(alpha = 0.065f)
                    val center = Offset(w * 0.85f, h * 0.16f)
                    for (i in 1..4) {
                        drawCircle(
                            color = arcColor,
                            radius = (70 * i).dp.toPx(),
                            center = center,
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF142038).copy(alpha = 0.35f), Color.Transparent),
                            startY = 0f,
                            endY = h * 0.5f
                        )
                    )
                }
            }
        }
    }
}
