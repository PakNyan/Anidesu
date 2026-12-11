package id.shisen.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.shisen.app.R
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CatalogFilterBottomSheet(
    initialFormat: String,
    initialStatus: String,
    initialSeason: String,
    initialYear: Int,
    initialSort: String,
    onApply: (format: String, status: String, season: String, year: Int, sort: String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var format by remember { mutableStateOf(initialFormat) }
    var status by remember { mutableStateOf(initialStatus) }
    var season by remember { mutableStateOf(initialSeason) }
    var year by remember { mutableIntStateOf(initialYear) }
    var sort by remember { mutableStateOf(initialSort) }

    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val yearOptions = remember { listOf(0) + (currentYear + 1 downTo currentYear - 12).toList() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.filter_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = stringResource(R.string.filter_dialog_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(stringResource(R.string.filter_section_sort), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "POPULARITY_DESC" to stringResource(R.string.sort_popular),
                    "SCORE_DESC" to stringResource(R.string.sort_score),
                    "TRENDING_DESC" to stringResource(R.string.sort_trending),
                    "START_DATE_DESC" to stringResource(R.string.sort_recent),
                    "START_DATE" to stringResource(R.string.sort_oldest),
                    "FAVOURITES_DESC" to stringResource(R.string.sort_favorites),
                    "TITLE_ROMAJI" to stringResource(R.string.sort_alpha)
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = sort == key,
                        onClick = { sort = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("filter_sort_${key.lowercase()}")
                    )
                }
            }

            Text(stringResource(R.string.filter_section_type), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "ALL" to stringResource(R.string.filter_type_all),
                    "TV" to stringResource(R.string.filter_type_tv),
                    "MOVIE" to stringResource(R.string.filter_type_movie),
                    "OVA" to "OVA",
                    "ONA" to "ONA",
                    "SPECIAL" to stringResource(R.string.filter_type_special)
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = format == key,
                        onClick = { format = key },
                        label = { Text(label) }
                    )
                }
            }

            Text(stringResource(R.string.filter_section_status), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "ALL" to stringResource(R.string.filter_status_all),
                    "RELEASING" to stringResource(R.string.filter_status_airing),
                    "FINISHED" to stringResource(R.string.filter_status_completed),
                    "NOT_YET_RELEASED" to stringResource(R.string.badge_not_yet_aired)
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = status == key,
                        onClick = { status = key },
                        label = { Text(label) }
                    )
                }
            }

            Text(stringResource(R.string.filter_section_season), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "ALL" to stringResource(R.string.filter_season_all),
                    "WINTER" to stringResource(R.string.season_winter),
                    "SPRING" to stringResource(R.string.season_spring),
                    "SUMMER" to stringResource(R.string.season_summer),
                    "FALL" to stringResource(R.string.season_fall)
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = season == key,
                        onClick = { season = key },
                        label = { Text(label) }
                    )
                }
            }

            Text(stringResource(R.string.filter_section_year), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                yearOptions.forEach { y ->
                    FilterChip(
                        selected = year == y,
                        onClick = { year = y },
                        label = { Text(if (y == 0) stringResource(R.string.filter_year_all) else y.toString()) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("filter_reset_button")
                ) {
                    Text(stringResource(R.string.filter_reset))
                }
                Button(
                    onClick = {
                        onApply(format, status, season, year, sort)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("filter_apply_button")
                ) {
                    Text(stringResource(R.string.filter_apply))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
