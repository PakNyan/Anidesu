package id.shisen.app.ui.amv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.data.amv.AmvAudioBeatInfo
import id.shisen.app.data.amv.AmvCut
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenPerforatedVerticalTear
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import java.util.Locale

@Composable
internal fun ShinkansenTicketCard(
    headerTitle: String,
    badgeText: String? = null,
    badgeFilled: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = headerTitle,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    ShinkansenTicketBadge(
                        text = badgeText,
                        filled = badgeFilled,
                        borderColor = ext.cardBorder
                    )
                }
            }
            ShinkansenDashedHorizontalLine(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                content()
            }
        }
    }
}

@Composable
internal fun AmvStudioTabStrip(
    activeTab: AmvStudioTab,
    hasResult: Boolean,
    onSelectTab: (AmvStudioTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val items = listOf(
        Triple(AmvStudioTab.SOURCE, "01 SUMBER", "amv_tab_source"),
        Triple(AmvStudioTab.DIRECTION, "02 ARAHAN", "amv_tab_direction"),
        Triple(AmvStudioTab.RESULT, if (hasResult) "03 EDL ●" else "03 EDL", "amv_tab_result")
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (tab, label, tag) ->
            val selected = tab == activeTab
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelectTab(tab) }
                    .testTag(tag)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = label,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun BeatEnergyWaveform(
    beatInfo: AmvAudioBeatInfo,
    trimStartSec: Double = 0.0,
    trimEndSec: Double = beatInfo.durationSec,
    playheadSec: Double? = null,
    modifier: Modifier = Modifier
) {
    val barColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val outsideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    val windowTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val dropColor = MaterialTheme.colorScheme.tertiary
    val markerColor = MaterialTheme.colorScheme.primary
    val playheadColor = MaterialTheme.colorScheme.onSurface

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        val env = beatInfo.energyEnvelope
        if (env.isEmpty()) return@Canvas
        val duration = beatInfo.durationSec.coerceAtLeast(1.0)
        val startFrac = (trimStartSec / duration).toFloat().coerceIn(0f, 1f)
        val endFrac = (trimEndSec / duration).toFloat().coerceIn(startFrac, 1f)
        val startX = startFrac * size.width
        val endX = endFrac * size.width

        // Latar penanda jendela MP3 aktif
        drawRect(
            color = windowTint,
            topLeft = Offset(startX, 0f),
            size = Size((endX - startX).coerceAtLeast(2f), size.height)
        )

        val barWidth = (size.width / env.size.toFloat()) * 0.65f
        val step = size.width / env.size.toFloat()
        env.forEachIndexed { idx, amp ->
            val clamped = amp.toFloat().coerceIn(0.08f, 1f)
            val barHeight = size.height * clamped
            val x = idx * step + (step - barWidth) / 2f
            val y = (size.height - barHeight) / 2f
            val centerFrac = (x + barWidth / 2f) / size.width
            val inRange = centerFrac in startFrac..endFrac
            val color = when {
                !inRange -> outsideColor
                clamped >= 0.62f -> barColor
                else -> mutedColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth.coerceAtLeast(2f), barHeight),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }
        beatInfo.dropTimestampsSec.forEach { dropSec ->
            val frac = (dropSec / duration).toFloat().coerceIn(0f, 1f)
            val dx = frac * size.width
            drawLine(
                color = if (frac in startFrac..endFrac) dropColor else dropColor.copy(alpha = 0.28f),
                start = Offset(dx, 0f),
                end = Offset(dx, size.height),
                strokeWidth = 2.dp.toPx()
            )
        }
        // Garis batas awal & akhir pilihan musik
        drawLine(
            color = markerColor,
            start = Offset(startX, 0f),
            end = Offset(startX, size.height),
            strokeWidth = 2.5.dp.toPx()
        )
        drawLine(
            color = markerColor,
            start = Offset(endX, 0f),
            end = Offset(endX, size.height),
            strokeWidth = 2.5.dp.toPx()
        )
        if (playheadSec != null) {
            val phX = (playheadSec / duration).toFloat().coerceIn(0f, 1f) * size.width
            drawLine(
                color = playheadColor,
                start = Offset(phX, 0f),
                end = Offset(phX, size.height),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

@Composable
internal fun NarrativeArcTimeline(
    cuts: List<AmvCut>,
    modifier: Modifier = Modifier
) {
    val hookColor = MaterialTheme.colorScheme.secondary
    val buildupColor = MaterialTheme.colorScheme.primaryContainer
    val dropColor = MaterialTheme.colorScheme.primary
    val climaxColor = MaterialTheme.colorScheme.tertiary
    val outroColor = MaterialTheme.colorScheme.outline

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            val total = cuts.sumOf { it.durationSec.coerceAtLeast(0.15) }.coerceAtLeast(0.15)
            var cursorX = 0f
            val gap = 1.5.dp.toPx()
            cuts.forEach { cut ->
                val width = ((cut.durationSec.coerceAtLeast(0.15) / total) * size.width).toFloat()
                val color = when (cut.section) {
                    "hook" -> hookColor
                    "buildup" -> buildupColor
                    "drop" -> dropColor
                    "climax" -> climaxColor
                    else -> outroColor
                }
                drawRect(
                    color = color,
                    topLeft = Offset(cursorX, 0f),
                    size = Size((width - gap).coerceAtLeast(2f), size.height)
                )
                cursorX += width
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ArcLegendDot("HOOK", hookColor)
            ArcLegendDot("BUILD", buildupColor)
            ArcLegendDot("DROP", dropColor)
            ArcLegendDot("CLIMAX", climaxColor)
            ArcLegendDot("OUTRO", outroColor)
        }
    }
}

@Composable
private fun ArcLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun AmvCutTicketCard(
    cut: AmvCut,
    modifier: Modifier = Modifier
) {
    val ext = LocalAnidesuColors.current
    val isHighEnergy = cut.section == "drop" || cut.section == "climax" || cut.motionIntensity >= 8
    val stubColor = when {
        isHighEnergy -> MaterialTheme.colorScheme.primary
        cut.section == "hook" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val onStubColor = when {
        isHighEnergy -> MaterialTheme.colorScheme.onPrimary
        cut.section == "hook" -> MaterialTheme.colorScheme.onSecondary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isHighEnergy) 1.2.dp else 1.dp,
            color = if (isHighEnergy) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else ext.cardBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("amv_cut_card_${cut.index}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .background(stubColor)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CUT",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = onStubColor.copy(alpha = 0.8f)
                    )
                    Text(
                        text = String.format(Locale.US, "%02d", cut.index),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = onStubColor
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${String.format(Locale.US, "%.1f", cut.durationSec)}s",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = onStubColor.copy(alpha = 0.9f)
                    )
                }
            }
            ShinkansenPerforatedVerticalTear(
                lineColor = ext.cardBorder,
                cutoutBackground = MaterialTheme.colorScheme.background
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatTimestamp(cut.startSec)} → ${formatTimestamp(cut.endSec)}",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ShinkansenTicketBadge(
                        text = cut.section.uppercase(Locale.US),
                        filled = isHighEnergy
                    )
                }
                Text(
                    text = cut.visualAction.ifBlank { "Potongan visual sinkron beat" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EP ${cut.episodeNumber} · ${cut.beatSyncType.uppercase(Locale.US)} · ${cut.cropFocus.uppercase(Locale.US)}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (cut.isRapidFlashCut) {
                        ShinkansenTicketBadge(text = "FLASH", filled = true, accentColor = MaterialTheme.colorScheme.tertiary, onAccentColor = MaterialTheme.colorScheme.onTertiary)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${cut.transition.uppercase(Locale.US)} · ${String.format(Locale.US, "%.2f", cut.speedFactor)}x · GERAK ${cut.motionIntensity}/10",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(seconds: Double): String {
    val totalSec = seconds.coerceAtLeast(0.0)
    val mins = (totalSec / 60.0).toInt()
    val rem = totalSec - (mins * 60)
    return String.format(Locale.US, "%02d:%04.1f", mins, rem)
}
