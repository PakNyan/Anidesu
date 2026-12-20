package id.shisen.app.ui.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.R
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.subtitle.AudioAiSubMode
import id.shisen.app.data.subtitle.GeminiAudioSubtitleEngine
import id.shisen.app.util.AppSettings
import id.shisen.app.util.SettingsSnapshot
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitlePickerSheet(
    uiState: PlayerUiState,
    onSelectSmartMergeId: () -> Unit,
    onSelectDeepTranslate: () -> Unit,
    onSelectGeminiAudioMode: (AudioAiSubMode) -> Unit = {},
    onSaveGeminiKey: (String) -> Unit = {},
    onSelectTrack: (SubtitleTrack) -> Unit,
    onDisableSubtitles: () -> Unit,
    onClearSubtitleCache: () -> Unit = {},
    onOpenFansubSearch: () -> Unit,
    onOpenSyncDialog: () -> Unit,
    onOpenStyleDialog: () -> Unit,
    onLoadCustomUrl: (String) -> Unit,
    onLoadLocalUri: (android.net.Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var showCustomUrlDialog by remember { mutableStateOf(false) }
    var customUrl by remember { mutableStateOf("") }
    var pendingAudioMode by remember { mutableStateOf<AudioAiSubMode?>(null) }
    var geminiKeyInput by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onLoadLocalUri(uri)
            onDismiss()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.player_dialog_sub_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Aktif: ${uiState.subtitleModeLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            val isSmartActive = uiState.subtitleModeLabel.contains("Smart", ignoreCase = true) ||
                uiState.subtitleModeLabel.contains("Fansub", ignoreCase = true) ||
                uiState.subtitleModeLabel.contains("GTX+", ignoreCase = true) ||
                uiState.subtitleModeLabel.contains("Lexicon", ignoreCase = true)
            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_smart_id)) },
                supportingContent = { Text("Smart Merge Lexicon + GTX+ / AI TLC") },
                trailingContent = if (isSmartActive) {
                    { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                } else null,
                modifier = Modifier.clickable {
                    onSelectSmartMergeId()
                    onDismiss()
                }.testTag("sub_option_smart_id")
            )

            val isDeepActive = uiState.subtitleModeLabel.contains("DeepTranslate", ignoreCase = true) ||
                uiState.subtitleModeLabel.contains("AI Scene", ignoreCase = true)
            ListItem(
                headlineContent = { Text("DeepTranslate / AI Scene ID") },
                supportingContent = { Text("Terjemahan konteks AI LLM / DeepTranslate") },
                trailingContent = if (isDeepActive) {
                    { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                } else null,
                modifier = Modifier.clickable {
                    onSelectDeepTranslate()
                    onDismiss()
                }.testTag("sub_option_deep_translate")
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "Subtitle Langsung dari Audio (Google Gemini AI)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )

            val isRealtimeActive = uiState.activeAudioAiMode == AudioAiSubMode.REALTIME_CHUNK
            ListItem(
                headlineContent = { Text("Transkripsi & Terjemahan per Potongan Audio") },
                supportingContent = { Text("Real-time dari audio yang diputar (Gemini 16kHz WAV)") },
                trailingContent = if (isRealtimeActive) {
                    { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                } else null,
                modifier = Modifier.clickable {
                    if (GeminiAudioSubtitleEngine.hasGeminiKey(context)) {
                        onSelectGeminiAudioMode(AudioAiSubMode.REALTIME_CHUNK)
                        onDismiss()
                    } else {
                        pendingAudioMode = AudioAiSubMode.REALTIME_CHUNK
                    }
                }.testTag("sub_option_gemini_audio_realtime")
            )

            val isLookaheadActive = uiState.activeAudioAiMode == AudioAiSubMode.LOOKAHEAD_BUFFER
            ListItem(
                headlineContent = { Text("Buffer Segmen Audio ke Depan") },
                supportingContent = { Text("Praproses segmen HLS/audio di depan agar muncul tepat waktu") },
                trailingContent = if (isLookaheadActive) {
                    { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                } else null,
                modifier = Modifier.clickable {
                    if (GeminiAudioSubtitleEngine.hasGeminiKey(context)) {
                        onSelectGeminiAudioMode(AudioAiSubMode.LOOKAHEAD_BUFFER)
                        onDismiss()
                    } else {
                        pendingAudioMode = AudioAiSubMode.LOOKAHEAD_BUFFER
                    }
                }.testTag("sub_option_gemini_audio_lookahead")
            )

            pendingAudioMode?.let { mode ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "API Key Google Gemini Diperlukan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Masukkan API key Google Gemini (AIza... / AQ...) untuk menjalankan ${mode.label}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = { geminiKeyInput = it },
                        placeholder = { Text("AIzaSy... / AQ...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_audio_key_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { pendingAudioMode = null }) {
                            Text(stringResource(R.string.dialog_cancel))
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val trimmed = geminiKeyInput.trim()
                                if (trimmed.isNotEmpty()) {
                                    onSaveGeminiKey(trimmed)
                                    pendingAudioMode = null
                                    geminiKeyInput = ""
                                    onSelectGeminiAudioMode(mode)
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.testTag("gemini_audio_key_save_button")
                        ) { Text("Simpan & Mulai") }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            val tracks = uiState.streamSource?.subtitles.orEmpty()
            tracks.forEach { track ->
                val isTrackActive = !isSmartActive && !isDeepActive && !isRealtimeActive && !isLookaheadActive && (
                    uiState.subtitleModeLabel.equals(track.label, ignoreCase = true) ||
                    uiState.subtitleModeLabel.equals(track.lang, ignoreCase = true)
                )
                ListItem(
                    headlineContent = { Text(track.label.ifBlank { track.lang.uppercase(Locale.US) }) },
                    supportingContent = { Text("Track Asli (${track.lang})") },
                    trailingContent = if (isTrackActive) {
                        { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                    } else null,
                    modifier = Modifier.clickable {
                        onSelectTrack(track)
                        onDismiss()
                    }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_search_online)) },
                supportingContent = { Text("AnimeTosho · OpenSubtitles · Kitsunekko") },
                modifier = Modifier.clickable {
                    onDismiss()
                    onOpenFansubSearch()
                }.testTag("sub_option_fansub_search")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_pick_local)) },
                modifier = Modifier.clickable {
                    filePicker.launch(arrayOf("*/*"))
                }.testTag("sub_option_local_file")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_custom_url)) },
                modifier = Modifier.clickable {
                    showCustomUrlDialog = true
                }
            )

            ListItem(
                headlineContent = { Text("Sinkronisasi Waktu & Auto-Sync VAD (${uiState.subtitleOffsetMs}ms)") },
                modifier = Modifier.clickable {
                    onDismiss()
                    onOpenSyncDialog()
                }.testTag("sub_option_sync")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.player_dialog_sub_style_title)) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onOpenStyleDialog()
                }.testTag("sub_option_style")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_clear_cache)) },
                supportingContent = { Text(stringResource(R.string.player_sub_option_clear_cache_desc)) },
                modifier = Modifier.clickable {
                    onClearSubtitleCache()
                    onDismiss()
                }.testTag("sub_option_clear_cache")
            )

            val isOff = uiState.subtitleModeLabel.equals("Off", ignoreCase = true)
            ListItem(
                headlineContent = { Text(stringResource(R.string.player_sub_option_disable)) },
                trailingContent = if (isOff) {
                    { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                } else null,
                modifier = Modifier.clickable {
                    onDisableSubtitles()
                    onDismiss()
                }.testTag("sub_option_disable")
            )

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showCustomUrlDialog) {
        AlertDialog(
            onDismissRequest = { showCustomUrlDialog = false },
            title = { Text(stringResource(R.string.player_dialog_custom_sub_title)) },
            text = {
                OutlinedTextField(
                    value = customUrl,
                    onValueChange = { customUrl = it },
                    placeholder = { Text("https://.../subtitle.vtt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onLoadCustomUrl(customUrl)
                    showCustomUrlDialog = false
                    onDismiss()
                }) { Text(stringResource(R.string.dialog_load)) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomUrlDialog = false }) { Text(stringResource(R.string.dialog_cancel)) }
            }
        )
    }
}

@Composable
fun FansubSearchDialog(
    uiState: PlayerUiState,
    onSearch: (String, Int) -> Unit,
    onSelectItem: (FansubSearchItem) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember(uiState.anime.slug) { mutableStateOf(uiState.anime.displayTitle()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_dialog_fansub_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onSearch(query, uiState.episode.number) },
                        modifier = Modifier.height(48.dp)
                    ) { Text("Cari") }
                }

                if (uiState.isSearchingFansub) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(uiState.fansubResults) { item ->
                            ListItem(
                                headlineContent = { Text(item.fileName, maxLines = 2) },
                                supportingContent = { Text("${item.source} · ${item.detail}") },
                                modifier = Modifier.clickable {
                                    onSelectItem(item)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleSyncDialog(
    uiState: PlayerUiState,
    onAdjustOffset: (Long) -> Unit,
    onSetFpsRatio: (Double) -> Unit,
    onRunVadSync: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_dialog_sub_offset_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Offset saat ini: ${uiState.subtitleOffsetMs} ms · Tempo ${String.format(Locale.US, "%.3fx", uiState.subtitleSpeedRatio)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-1000L to "-1s", -500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s", 1000L to "+1s").forEach { (d, lbl) ->
                        OutlinedButton(onClick = { onAdjustOffset(d) }, modifier = Modifier.height(44.dp)) {
                            Text(lbl)
                        }
                    }
                }

                Text(stringResource(R.string.player_sync_fps_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        1.0 to stringResource(R.string.player_sync_fps_normal),
                        0.95904 to stringResource(R.string.player_sync_fps_25_to_23),
                        1.0427 to stringResource(R.string.player_sync_fps_23_to_25)
                    ).forEach { (ratio, lbl) ->
                        FilterChip(
                            selected = kotlin.math.abs(uiState.subtitleSpeedRatio - ratio) < 0.01,
                            onClick = { onSetFpsRatio(ratio) },
                            label = { Text(lbl) }
                        )
                    }
                }

                Button(
                    onClick = onRunVadSync,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sub_vad_auto_sync_button")
                ) {
                    Text(stringResource(R.string.player_sync_auto_title))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_done)) }
        },
        dismissButton = {
            TextButton(onClick = onReset) { Text(stringResource(R.string.player_sync_reset)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleStyleDialog(
    settings: SettingsSnapshot,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_dialog_sub_style_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ukuran Teks: ${settings.subTextSizeSp.toInt()}sp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = settings.subTextSizeSp,
                    onValueChange = { AppSettings.updateSubtitleStyle(context, sizeSp = it) },
                    valueRange = 12f..32f
                )

                Text("Opasitas Latar: ${(settings.subBgAlpha * 100 / 230)}%", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = settings.subBgAlpha.toFloat(),
                    onValueChange = { AppSettings.updateSubtitleStyle(context, bgAlpha = it.toInt()) },
                    valueRange = 0f..230f
                )

                Text("Jarak Bawah: ${settings.subBottomPaddingDp}dp", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = settings.subBottomPaddingDp.toFloat(),
                    onValueChange = { AppSettings.updateSubtitleStyle(context, bottomPaddingDp = it.toInt()) },
                    valueRange = 6f..110f
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Teks Tebal (Bold)")
                    Switch(
                        checked = settings.subBold,
                        onCheckedChange = { AppSettings.updateSubtitleStyle(context, bold = it) }
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Garis Tepi / Bayangan Teks (Outline)")
                    Switch(
                        checked = settings.subOutlineEnabled,
                        onCheckedChange = { AppSettings.updateSubtitleStyle(context, outline = it) },
                        modifier = Modifier.testTag("sub_style_outline_switch")
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "#FFFFFF" to "Putih",
                        "#FFE066" to "Kuning",
                        "#7CE8FF" to "Cyan",
                        "#A8FF9E" to "Hijau"
                    ).forEach { (hex, label) ->
                        FilterChip(
                            selected = settings.subTextColorHex.equals(hex, true),
                            onClick = { AppSettings.updateSubtitleStyle(context, colorHex = hex) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_done)) }
        },
        dismissButton = {
            TextButton(onClick = {
                AppSettings.updateSubtitleStyle(
                    context,
                    sizeSp = 18f,
                    bgAlpha = 140,
                    colorHex = "#FFFFFF",
                    outline = true,
                    bottomPaddingDp = 26,
                    bold = false
                )
            }) { Text(stringResource(R.string.player_sync_reset)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServerAndSpeedSheet(
    servers: List<StreamServerOption>,
    currentServerUrl: String?,
    selectedProvider: StreamProviderFilter = StreamProviderFilter.AUTO,
    isResolvingProvider: Boolean = false,
    currentSpeed: Float,
    aspectMode: Int,
    onSelectServer: (StreamServerOption) -> Unit,
    onSelectProvider: (StreamProviderFilter) -> Unit = {},
    onSelectSpeed: (Float) -> Unit,
    onToggleAspectMode: () -> Unit,
    onDismiss: () -> Unit
) {
    val nativeServers = remember(servers) {
        id.shisen.app.data.service.StreamResolver.sortServerOptions(servers)
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.player_streams_available_header),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (nativeServers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    nativeServers.forEach { srv ->
                        val selected = srv.url == currentServerUrl
                        val isHardsub = srv.isHardsubOption()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    onSelectServer(srv)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("server_option_native_${srv.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = srv.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 10.dp)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isHardsub) {
                                    Text(
                                        text = "Hardsub",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = srv.quality.ifBlank { "HD" },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.player_streams_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.player_resolve_provider_header),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StreamProviderFilter.entries.forEach { provider ->
                    val selected = provider == selectedProvider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = !isResolvingProvider) {
                                onSelectProvider(provider)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("provider_option_${provider.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = provider.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 10.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (provider.isHardsub) {
                                Text(
                                    text = "Hardsub",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (selected) {
                                if (isResolvingProvider) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Aktif",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = stringResource(R.string.player_dialog_speed_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                    FilterChip(
                        selected = currentSpeed == spd,
                        onClick = { onSelectSpeed(spd) },
                        label = { Text("${spd}x") }
                    )
                }
            }

            OutlinedButton(
                onClick = onToggleAspectMode,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                val lbl = when (aspectMode) {
                    1 -> stringResource(R.string.player_zoom)
                    2 -> stringResource(R.string.player_fill)
                    else -> stringResource(R.string.player_fit)
                }
                Text("Rasio Layar: $lbl")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QualityPickerSheet(
    uiState: PlayerUiState,
    onSelectQuality: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val qualities = remember(uiState.streamSource) {
        val set = LinkedHashSet<String>()
        set.add("Auto")
        set.add("1080p")
        set.add("720p")
        set.add("480p")
        set.add("360p")
        uiState.streamSource?.quality?.takeIf { it.isNotBlank() }?.let { set.add(it) }
        uiState.streamSource?.alternateServers.orEmpty().forEach { srv ->
            if (srv.quality.isNotBlank()) set.add(srv.quality)
        }
        set.toList()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Pilih Resolusi / Kualitas Stream",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            HorizontalDivider()
            qualities.forEach { q ->
                val selected = uiState.selectedQuality.equals(q, true)
                ListItem(
                    headlineContent = {
                        Text(
                            text = q,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    trailingContent = if (selected) {
                        { Text("Aktif", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                    } else null,
                    modifier = Modifier
                        .clickable {
                            onSelectQuality(q)
                            onDismiss()
                        }
                        .testTag("quality_option_$q")
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeDrawerSheet(
    episodes: List<Episode>,
    currentEpisodeNumber: Int,
    onSelectEpisode: (Episode) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                text = "${stringResource(R.string.player_episodes_title)} (${episodes.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(episodes, key = { "drawer_${it.number}" }) { ep ->
                    val current = ep.number == currentEpisodeNumber
                    ListItem(
                        headlineContent = {
                            Text(
                                text = "Episode ${ep.number}",
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        trailingContent = if (current) {
                            { Text(stringResource(R.string.episode_now_playing), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                        } else null,
                        modifier = Modifier.clickable {
                            onSelectEpisode(ep)
                            onDismiss()
                        }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
