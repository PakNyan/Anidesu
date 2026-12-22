package id.shisen.app.ui.essay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.data.essay.EssayEditEvent
import id.shisen.app.data.essay.EssayExtractionItem
import id.shisen.app.data.essay.EssayQcItem
import id.shisen.app.data.essay.EssaySegment
import id.shisen.app.data.essay.EssayThumbnailConcept
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import java.util.Locale

@Composable
internal fun EssayTabStrip(
    activeTab: EssayStudioTab,
    hasResult: Boolean,
    onSelectTab: (EssayStudioTab) -> Unit
) {
    val ext = LocalAnidesuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        EssayStudioTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val label = if (tab == EssayStudioTab.SCRIPT && hasResult) "${tab.label} ●" else tab.label
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelectTab(tab) }
                    .testTag(tab.testTag)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                    Text(
                        text = label,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun EssaySectionCard(
    tagText: String,
    badgeText: String? = null,
    onCopy: (() -> Unit)? = null,
    copyLabel: String = "SALIN",
    content: @Composable () -> Unit
) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tagText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        ShinkansenTicketBadge(text = badgeText, filled = false, borderColor = ext.cardBorder)
                    }
                    if (onCopy != null) {
                        OutlinedButton(
                            onClick = onCopy,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, ext.cardBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = copyLabel, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = copyLabel,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            ShinkansenDashedHorizontalLine(
                color = ext.cardBorder.copy(alpha = 0.8f),
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun EssaySegmentCard(seg: EssaySegment) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShinkansenTicketBadge(text = seg.narrativeRole.uppercase(Locale.US), filled = true)
                Text(
                    text = "${seg.startTs} → ${seg.endTs}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = seg.keyEvents,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Takeaway: ${seg.analyticalTakeaway}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (seg.suggestedDataOverlay.isNotBlank()) {
                Text(
                    text = "Overlay: ${seg.suggestedDataOverlay}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun EssayExtractionCard(
    item: EssayExtractionItem,
    onCopyCmd: (String, String) -> Unit
) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.segmentId,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                ShinkansenTicketBadge(text = item.visualTreatment.uppercase(Locale.US), filled = false)
            }
            Text(
                text = "Stills: ${item.primaryStills.joinToString(", ").ifBlank { "-" }}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.optionalMicroClips.isNotEmpty()) {
                val clipsText = item.optionalMicroClips.joinToString(" | ") {
                    "${it.startTs} (${String.format(Locale.US, "%.1f", it.durationSec)}s, -an)"
                }
                Text(
                    text = "Micro-clip: $clipsText",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onCopyCmd(item.ffmpegStillCmd, "Perintah FFmpeg still disalin") },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("SALIN STILL CMD", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
                if (item.ffmpegClipCmd.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onCopyCmd(item.ffmpegClipCmd, "Perintah FFmpeg clip (-an) disalin") },
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("SALIN CLIP CMD", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun EssayEditEventRow(ev: EssayEditEvent) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShinkansenTicketBadge(text = ev.layerType.uppercase(Locale.US), filled = ev.layerType == "data_overlay")
                Text(
                    text = "${ev.timestampRange} · ${ev.audioDuckDb} dB",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = ev.assetRef,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Motion: ${ev.motionCurve} · In: ${ev.transitionIn} · ${ev.opacityOrFilter}",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun EssayThumbnailCard(
    thumb: EssayThumbnailConcept,
    onCopyPrompt: (String, String) -> Unit
) {
    val ext = LocalAnidesuColors.current
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thumb.conceptName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                ShinkansenTicketBadge(text = thumb.overlayText.uppercase(Locale.US), filled = true)
            }
            Text(
                text = thumb.framingAndLighting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Zona Aman: ${thumb.safeZoneNote}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        onCopyPrompt(
                            "PROMPT:\n${thumb.promptTextToImage}\n\nNEGATIVE:\n${thumb.negativePrompt}",
                            "Prompt Text-to-Image disalin"
                        )
                    },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("COPY T2I", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        onCopyPrompt(
                            "IMG2IMG:\n${thumb.promptImg2Img}\n\nNEGATIVE:\n${thumb.negativePrompt}",
                            "Prompt Img2Img disalin"
                        )
                    },
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("COPY IMG2IMG", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun EssayQcRow(qc: EssayQcItem) {
    val ext = LocalAnidesuColors.current
    val badgeColor = when (qc.status.uppercase(Locale.US)) {
        "PASS" -> ext.mintBadge
        "FAIL" -> MaterialTheme.colorScheme.error
        else -> ext.accentGold
    }
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, ext.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = qc.item,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                ShinkansenTicketBadge(
                    text = qc.status.uppercase(Locale.US),
                    filled = true,
                    accentColor = badgeColor,
                    onAccentColor = MaterialTheme.colorScheme.surface
                )
            }
            Text(
                text = qc.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (qc.remediation.isNotBlank() && !qc.status.equals("PASS", true)) {
                Text(
                    text = "Fix: ${qc.remediation}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
