package id.shisen.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Memutar elemen 90 derajat berlawanan jarum jam agar teks vertikal menempel rapi pada rel kiri Shinkansen.
 */
fun Modifier.verticalSpineText(): Modifier = this
    .layout { measurable, constraints ->
        val swapped = constraints.copy(
            minWidth = constraints.minHeight,
            maxWidth = constraints.maxHeight,
            minHeight = constraints.minWidth,
            maxHeight = constraints.maxWidth
        )
        val placeable = measurable.measure(swapped)
        layout(placeable.height, placeable.width) {
            placeable.place(
                x = -(placeable.width - placeable.height) / 2,
                y = (placeable.width - placeable.height) / 2
            )
        }
    }
    .rotate(-90f)

/**
 * Garis perforasi putus-putus horizontal bergaya sobekan karcis Shinkansen.
 */
@Composable
fun ShinkansenDashedHorizontalLine(
    color: Color,
    modifier: Modifier = Modifier,
    dashPx: Float = 8f,
    gapPx: Float = 6f
) {
    Canvas(modifier = modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx), 0f)
        )
    }
}

/**
 * Garis perforasi putus-putus vertikal dengan takik setengah lingkaran di tepi atas & bawah (gaya potongan karcis/boarding pass).
 */
@Composable
fun ShinkansenPerforatedVerticalTear(
    lineColor: Color,
    cutoutBackground: Color,
    modifier: Modifier = Modifier,
    notchRadius: Dp = 5.dp,
    showNotches: Boolean = true
) {
    Box(modifier = modifier.width(notchRadius * 2).fillMaxHeight()) {
        Canvas(modifier = Modifier.width(notchRadius * 2).fillMaxHeight()) {
            val centerX = size.width / 2f
            val rPx = notchRadius.toPx()
            val strokePx = 1.dp.toPx()

            val startY = if (showNotches) rPx + 2.dp.toPx() else 0f
            val endY = if (showNotches) size.height - rPx - 2.dp.toPx() else size.height
            if (endY > startY) {
                drawLine(
                    color = lineColor,
                    start = Offset(centerX, startY),
                    end = Offset(centerX, endY),
                    strokeWidth = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                )
            }
            if (showNotches) {
                // Takik sobekan di sisi atas & bawah
                drawCircle(
                    color = cutoutBackground,
                    radius = rPx,
                    center = Offset(centerX, 0f)
                )
                drawCircle(
                    color = lineColor,
                    radius = rPx,
                    center = Offset(centerX, 0f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
                )
                drawCircle(
                    color = cutoutBackground,
                    radius = rPx,
                    center = Offset(centerX, size.height)
                )
                drawCircle(
                    color = lineColor,
                    radius = rPx,
                    center = Offset(centerX, size.height),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
                )
            }
        }
    }
}

/**
 * Garis perforasi putus-putus horizontal dengan takik setengah lingkaran di sisi kiri & kanan (gaya sobekan karcis vertikal).
 */
@Composable
fun ShinkansenPerforatedHorizontalTear(
    lineColor: Color,
    cutoutBackground: Color,
    modifier: Modifier = Modifier,
    notchRadius: Dp = 4.dp
) {
    Box(modifier = modifier.fillMaxWidth().height(notchRadius * 2)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(notchRadius * 2)) {
            val centerY = size.height / 2f
            val rPx = notchRadius.toPx()
            val strokePx = 1.dp.toPx()

            val startX = rPx + 2.dp.toPx()
            val endX = size.width - rPx - 2.dp.toPx()
            if (endX > startX) {
                drawLine(
                    color = lineColor,
                    start = Offset(startX, centerY),
                    end = Offset(endX, centerY),
                    strokeWidth = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                )
            }
            drawCircle(
                color = cutoutBackground,
                radius = rPx,
                center = Offset(0f, centerY)
            )
            drawCircle(
                color = lineColor,
                radius = rPx,
                center = Offset(0f, centerY),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
            )
            drawCircle(
                color = cutoutBackground,
                radius = rPx,
                center = Offset(size.width, centerY)
            )
            drawCircle(
                color = lineColor,
                radius = rPx,
                center = Offset(size.width, centerY),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
            )
        }
    }
}

/**
 * Lencana stempel karcis Shinkansen (seperti SUB ID, DUB ID, EP 01, ONGOING).
 */
@Composable
fun ShinkansenTicketBadge(
    text: String,
    filled: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
    borderColor: Color = LocalAnidesuColors.current.cardBorder,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (filled) accentColor else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (filled) null else BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (filled) onAccentColor else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/**
 * Pemisah vertikal bergaya rel Shinkansen: garis livery biru cobalt, rel paralel, dan bantalan rel periodik.
 */
@Composable
fun ShinkansenVerticalTrackDivider(
    railColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(8.dp)
            .fillMaxHeight()
    ) {
        val outerRailX = size.width - 1.2.dp.toPx()
        val innerRailX = 1.5.dp.toPx()
        val railStroke = 1.6.dp.toPx()
        val sleeperStroke = 1.dp.toPx()
        val tieStepPx = 14.dp.toPx()

        // Bantalan rel horizontal sepanjang trek
        var y = 6.dp.toPx()
        while (y < size.height) {
            drawLine(
                color = trackColor.copy(alpha = 0.85f),
                start = Offset(innerRailX, y),
                end = Offset(outerRailX, y),
                strokeWidth = sleeperStroke
            )
            y += tieStepPx
        }

        // Rel dalam (garis tipis kontras)
        drawLine(
            color = trackColor,
            start = Offset(innerRailX, 0f),
            end = Offset(innerRailX, size.height),
            strokeWidth = sleeperStroke
        )

        // Rel utama / livery Shinkansen biru cobalt
        drawLine(
            color = railColor.copy(alpha = 0.9f),
            start = Offset(outerRailX, 0f),
            end = Offset(outerRailX, size.height),
            strokeWidth = railStroke
        )
    }
}
