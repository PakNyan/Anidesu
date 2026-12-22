package id.shisen.app.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import id.shisen.app.R
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.util.SleepAndIdleManager
import id.shisen.app.util.SleepTimerMode
import id.shisen.app.util.SleepTimerState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    sleepState: SleepTimerState,
    onSetDurationMs: (Long) -> Unit,
    onSetEpisodeCount: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalAnidesuColors.current
    var customHours by remember { mutableStateOf("0") }
    var customMinutes by remember { mutableStateOf("25") }
    var customEpisodes by remember { mutableStateOf("2") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .testTag("sleep_timer_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = stringResource(R.string.player_sleep_timer),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.player_sleep_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (sleepState.isActive) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sleep_status_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusText = when (sleepState.mode) {
                            SleepTimerMode.DURATION -> stringResource(
                                R.string.player_sleep_active_time,
                                SleepTimerState.formatCountdown(sleepState.remainingDurationMs)
                            )
                            SleepTimerMode.EPISODES -> stringResource(
                                R.string.player_sleep_active_episodes,
                                sleepState.episodesRemaining
                            )
                            SleepTimerMode.OFF -> ""
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                SleepAndIdleManager.recordInteraction()
                                onCancelTimer()
                                onDismiss()
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sleep_cancel_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.player_sleep_cancel))
                        }
                    }
                }
            }

            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))

            // Section 1: Minutes / Hours
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.player_sleep_by_time),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            val timePresets = listOf(
                15 to "15 Menit",
                30 to "30 Menit",
                45 to "45 Menit",
                60 to "1 Jam",
                90 to "1,5 Jam",
                120 to "2 Jam"
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                timePresets.forEach { (minutes, label) ->
                    val approxSelected = sleepState.mode == SleepTimerMode.DURATION &&
                        kotlin.math.abs(sleepState.remainingDurationMs - minutes * 60_000L) <= 60_000L
                    FilterChip(
                        selected = approxSelected,
                        onClick = {
                            SleepAndIdleManager.recordInteraction()
                            onSetDurationMs(minutes * 60_000L)
                            onDismiss()
                        },
                        label = { Text(label) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_preset_min_$minutes")
                    )
                }
            }

            val parsedHours = customHours.toIntOrNull() ?: 0
            val parsedMinutes = customMinutes.toIntOrNull() ?: 0
            val customTotalMinutes = (parsedHours * 60) + parsedMinutes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customHours,
                    onValueChange = {
                        SleepAndIdleManager.recordInteraction()
                        customHours = it.filter(Char::isDigit).take(2)
                    },
                    label = { Text(stringResource(R.string.player_sleep_custom_hours)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sleep_custom_hours_input")
                )
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = {
                        SleepAndIdleManager.recordInteraction()
                        customMinutes = it.filter(Char::isDigit).take(3)
                    },
                    label = { Text(stringResource(R.string.player_sleep_custom_minutes)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sleep_custom_minutes_input")
                )
                Button(
                    onClick = {
                        SleepAndIdleManager.recordInteraction()
                        onSetDurationMs(customTotalMinutes.coerceAtLeast(1) * 60_000L)
                        onDismiss()
                    },
                    enabled = customTotalMinutes > 0,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("sleep_apply_time_button")
                ) {
                    Text(stringResource(R.string.player_sleep_apply))
                }
            }

            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))

            // Section 2: Episode count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.player_sleep_by_episodes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            val episodePresets = listOf(
                1 to "1 Episode",
                2 to "2 Episode",
                3 to "3 Episode",
                5 to "5 Episode"
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                episodePresets.forEach { (count, label) ->
                    FilterChip(
                        selected = sleepState.mode == SleepTimerMode.EPISODES && sleepState.episodesRemaining == count,
                        onClick = {
                            SleepAndIdleManager.recordInteraction()
                            onSetEpisodeCount(count)
                            onDismiss()
                        },
                        label = { Text(label) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sleep_preset_ep_$count")
                    )
                }
            }

            val parsedEpisodes = (customEpisodes.toIntOrNull() ?: 0).coerceIn(0, 99)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customEpisodes,
                    onValueChange = {
                        SleepAndIdleManager.recordInteraction()
                        customEpisodes = it.filter(Char::isDigit).take(2)
                    },
                    label = { Text(stringResource(R.string.player_sleep_custom_episodes)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sleep_custom_episodes_input")
                )
                Button(
                    onClick = {
                        SleepAndIdleManager.recordInteraction()
                        onSetEpisodeCount(parsedEpisodes.coerceAtLeast(1))
                        onDismiss()
                    },
                    enabled = parsedEpisodes > 0,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("sleep_apply_episodes_button")
                ) {
                    Text(stringResource(R.string.player_sleep_apply))
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(ext.cornerRadiusDp.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.player_sleep_inactivity_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
