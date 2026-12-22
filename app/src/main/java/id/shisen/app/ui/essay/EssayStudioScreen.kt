package id.shisen.app.ui.essay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.shisen.app.data.essay.EssayYouTubeFormat
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenTicketBadge

@Composable
fun EssayStudioScreen(
    viewModel: EssayStudioViewModel,
    onBack: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalAnidesuColors.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showPlainVo by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    val copyText: (String, String) -> Unit = { text, toast ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Anidesu Essay", text))
        onToast(toast)
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportJsonToUri(uri, onToast) }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) viewModel.exportScriptToUri(uri, onToast) }

    val saveThumbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri -> if (uri != null) viewModel.saveThumbnailPngToUri(uri, onToast) }

    val saveMp4Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri -> if (uri != null) viewModel.saveMp4ToUri(uri, onToast) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .fillMaxSize()
            .testTag("essay_studio_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("essay_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "新幹線 · ESSAY STUDIO (YOUTUBE)",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = uiState.title.ifBlank { "Produser Esai Cerita Anime" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ShinkansenTicketBadge(
                    text = if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) "9:16" else "16:9",
                    filled = true,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
            ShinkansenDashedHorizontalLine(color = ext.cardBorder)

            EssayTabStrip(
                activeTab = uiState.activeTab,
                hasResult = uiState.resultPackage != null,
                onSelectTab = viewModel::selectTab
            )

            if (uiState.isGenerating) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Menyusun paket esai AI (Tugas 1–6)... ${uiState.streamedChars} karakter",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            uiState.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = viewModel::dismissError,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("OK", fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                    }
                }
            }

            when (uiState.activeTab) {
                EssayStudioTab.INPUT -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            EssayAnimeAndEpisodeCard(
                                uiState = uiState,
                                onSelectAnime = viewModel::selectAnime,
                                onClearAnime = viewModel::clearSelectedAnime,
                                onTitleChange = viewModel::updateTitle,
                                onArcChange = viewModel::updateEpisodeOrArc,
                                onToggleEpisode = viewModel::toggleEpisode,
                                onSelectFirstSix = viewModel::selectFirstBatchEpisodes,
                                onSelectAll = viewModel::selectAllEpisodes
                            )
                        }
                        item {
                            EssayAutoHlsCard(
                                uiState = uiState,
                                onDetectNow = viewModel::detectHlsAndOpEd,
                                onCopyrightChange = viewModel::updateCopyrightAudioRanges,
                                onWatermarkRuleChange = viewModel::updateWatermarkCropRule
                            )
                        }
                        item {
                            EssaySectionCard(tagText = "FORMAT YOUTUBE, GAYA & DURASI") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    EssayYouTubeFormat.entries.forEach { fmt ->
                                        val selected = fmt == uiState.youtubeFormat
                                        Surface(
                                            onClick = { viewModel.updateFormat(fmt) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = fmt.label,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = "${uiState.youtubeFormat.resolutionSpec} · ${uiState.youtubeFormat.safeZoneNote}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val presets = if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) {
                                        listOf(45, 60, 90)
                                    } else {
                                        listOf(3600, 4500, 5400)
                                    }
                                    presets.forEach { sec ->
                                        val active = uiState.targetDurationSec == sec
                                        OutlinedButton(
                                            onClick = { viewModel.updateTargetDuration(sec) },
                                            shape = RoundedCornerShape(6.dp),
                                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else ext.cardBorder),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Text(
                                                text = if (sec >= 3600) "${sec / 60} MENIT" else "${sec}D",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = uiState.voiceProfile,
                                    onValueChange = viewModel::updateVoiceProfile,
                                    label = { Text("Profil Narator / TTS") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = uiState.thumbnailStyle,
                                    onValueChange = viewModel::updateThumbnailStyle,
                                    label = { Text("Gaya Thumbnail") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        item {
                            Button(
                                onClick = viewModel::generatePackage,
                                enabled = !uiState.isGenerating,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("essay_generate_button")
                            ) {
                                if (uiState.isGenerating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (uiState.isGenerating) "MENYUSUN PAKET AI..." else "SUSUN PAKET ESAI YOUTUBE (AI)",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                EssayStudioTab.SCRIPT -> {
                    val pkg = uiState.resultPackage
                    if (pkg == null) {
                        EssayEmptyState(onGoInput = { viewModel.selectTab(EssayStudioTab.INPUT) })
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                EssaySectionCard(
                                    tagText = "TUGAS 3 · NASKAH VOICEOVER (ENGLISH)",
                                    badgeText = if (showPlainVo) "TTS POLOS" else "PROSODI",
                                    onCopy = {
                                        copyText(
                                            if (showPlainVo) pkg.voiceoverPlain else pkg.voiceoverTagged,
                                            if (showPlainVo) "Trek TTS polos disalin" else "Naskah ber-tag prosodi disalin"
                                        )
                                    }
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { showPlainVo = false },
                                            border = BorderStroke(1.dp, if (!showPlainVo) MaterialTheme.colorScheme.primary else ext.cardBorder),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Text("TAG PROSODI", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { showPlainVo = true },
                                            border = BorderStroke(1.dp, if (showPlainVo) MaterialTheme.colorScheme.primary else ext.cardBorder),
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Text("TTS POLOS", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text(
                                        text = if (showPlainVo) pkg.voiceoverPlain else pkg.voiceoverTagged,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (pkg.pronunciationNotes.isNotBlank()) {
                                        Text(
                                            text = "Pelafalan: ${pkg.pronunciationNotes}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            item {
                                EssayVoiceoverProductionCard(
                                    uiState = uiState,
                                    onGenerateVo = { viewModel.generateVoiceover(onToast) }
                                )
                            }
                            item {
                                EssayMediaExtractionCard(
                                    uiState = uiState,
                                    onExtractMedia = { viewModel.extractAnimeMedia(onToast) }
                                )
                            }
                            item {
                                EssayThumbnailProductionCard(
                                    uiState = uiState,
                                    onGenerateThumbnail = { viewModel.generateAiThumbnail(onToast) },
                                    onSavePng = { saveThumbLauncher.launch("anidesu-essay-thumbnail.png") }
                                )
                            }
                            item {
                                EssayFinalRenderCard(
                                    uiState = uiState,
                                    onRenderVideo = { viewModel.renderFinalVideo(onToast) },
                                    onCancelRender = viewModel::cancelRender,
                                    onSaveMp4 = { saveMp4Launcher.launch("anidesu-essay-final.mp4") }
                                )
                            }
                            item {
                                Text(
                                    text = "TUGAS 1 · SEGMEN ANALITIS (${pkg.segments.size})",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(pkg.segments, key = { it.segmentId }) { seg ->
                                EssaySegmentCard(seg)
                            }
                        }
                    }
                }

                EssayStudioTab.TIMELINE -> {
                    val pkg = uiState.resultPackage
                    if (pkg == null) {
                        EssayEmptyState(onGoInput = { viewModel.selectTab(EssayStudioTab.INPUT) })
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                EssaySectionCard(
                                    tagText = "TUGAS 4 · MASTERING AUDIO (-14 LUFS)",
                                    badgeText = "DUCK -20dB",
                                    onCopy = { copyText(pkg.ffmpegMasterCmd, "Perintah mastering FFmpeg disalin") }
                                ) {
                                    Text(
                                        text = pkg.ffmpegMasterCmd,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            item {
                                Text(
                                    text = "TUGAS 2 · EKSTRAKSI HLS & KLIP (${pkg.extractionPlan.size})",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(pkg.extractionPlan, key = { "ext_${it.segmentId}" }) { item ->
                                EssayExtractionCard(item = item, onCopyCmd = copyText)
                            }
                            item {
                                Text(
                                    text = "TUGAS 4 · BLUEPRINT EDIT_EVENTS (${pkg.editEvents.size})",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(pkg.editEvents) { ev ->
                                EssayEditEventRow(ev)
                            }
                        }
                    }
                }

                EssayStudioTab.PACKAGING -> {
                    val pkg = uiState.resultPackage
                    if (pkg == null) {
                        EssayEmptyState(onGoInput = { viewModel.selectTab(EssayStudioTab.INPUT) })
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { exportJsonLauncher.launch("anidesu-essay-package.json") },
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("essay_export_json_button")
                                    ) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("EKSPOR JSON", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { exportTxtLauncher.launch("anidesu-essay-script.txt") },
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.weight(1f).height(48.dp).testTag("essay_export_txt_button")
                                    ) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("EKSPOR TXT", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            item {
                                EssaySectionCard(
                                    tagText = "TUGAS 5 · OPSI JUDUL SEO",
                                    onCopy = { copyText(pkg.seoTitles.joinToString("\n"), "Daftar judul SEO disalin") }
                                ) {
                                    pkg.seoTitles.forEachIndexed { idx, t ->
                                        Text(
                                            text = "${idx + 1}. $t",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            item {
                                EssaySectionCard(
                                    tagText = "TUGAS 5 · CHAPTER & DESKRIPSI",
                                    onCopy = { copyText("${pkg.chapters}\n\n${pkg.descriptionTemplate}", "Chapter & deskripsi disalin") }
                                ) {
                                    Text(
                                        text = pkg.chapters,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = pkg.descriptionTemplate,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (pkg.captionNotes.isNotBlank()) {
                                        Text(
                                            text = "SRT/VTT: ${pkg.captionNotes}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            item {
                                Text(
                                    text = "TUGAS 5 · KONSEP THUMBNAIL (${pkg.thumbnails.size})",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(pkg.thumbnails) { thumb ->
                                EssayThumbnailCard(thumb = thumb, onCopyPrompt = copyText)
                            }
                            item {
                                Text(
                                    text = "TUGAS 6 · QC MONETISASI & HAK CIPTA",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            items(pkg.qcChecklist) { qc ->
                                EssayQcRow(qc)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EssayEmptyState(onGoInput: () -> Unit) {
    val ext = LocalAnidesuColors.current
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, ext.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShinkansenTicketBadge(text = "BELUM ADA PAKET", filled = false)
                Text(
                    text = "Pilih anime dan episode di tab 01 INPUT lalu tekan Susun Paket Esai untuk menghasilkan naskah, voice over, gambar/klip HLS, thumbnail AI, dan video MP4.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onGoInput, modifier = Modifier.height(48.dp)) {
                    Text("BUKA 01 INPUT", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
