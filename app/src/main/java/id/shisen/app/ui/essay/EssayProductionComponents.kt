package id.shisen.app.ui.essay

import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import id.shisen.app.data.essay.EssayMediaPipeline
import id.shisen.app.data.essay.EssayYouTubeFormat
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EssayAnimeAndEpisodeCard(
    uiState: EssayStudioUiState,
    onSelectAnime: (Anime) -> Unit,
    onClearAnime: () -> Unit,
    onTitleChange: (String) -> Unit,
    onArcChange: (String) -> Unit,
    onToggleEpisode: (Int) -> Unit,
    onSelectFirstSix: () -> Unit,
    onSelectAll: () -> Unit
) {
    val ext = LocalAnidesuColors.current
    val selectedAnime = uiState.selectedAnime

    EssaySectionCard(
        tagText = "TARGET ANIME & PILIH EPISODE",
        badgeText = if (selectedAnime != null) "${uiState.selectedEpisodeNumbers.size} EP" else "PILIH ANIME"
    ) {
        if (selectedAnime != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = selectedAnime.poster,
                        contentDescription = selectedAnime.displayTitle(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 48.dp, height = 64.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedAnime.displayTitle(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.episodeOrArc} · ${uiState.availableEpisodes.size} episode tersedia",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onClearAnime,
                        modifier = Modifier.testTag("essay_clear_anime_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Ganti anime")
                    }
                }
            }

            if (uiState.availableEpisodes.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onSelectFirstSix,
                        shape = RoundedCornerShape(5.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("essay_ep_first6_button")
                    ) {
                        Text("PILIH 6 PERTAMA", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onSelectAll,
                        shape = RoundedCornerShape(5.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("essay_ep_all_button")
                    ) {
                        Text("SEMUA (${uiState.availableEpisodes.size})", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    uiState.availableEpisodes.forEach { ep: Episode ->
                        val isSelected = ep.number in uiState.selectedEpisodeNumbers
                        Surface(
                            onClick = { onToggleEpisode(ep.number) },
                            shape = RoundedCornerShape(5.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else ext.cardBorder
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("essay_ep_chip_${ep.number}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Text(
                                    text = "EP ${ep.number}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = if (uiState.libraryAnimes.isEmpty()) {
                    "Buka dari halaman Detail Anime untuk otomatis memuat episode, atau isi judul manual di bawah."
                } else {
                    "Pilih anime dari riwayat & favorit untuk mengaktifkan server HLS dan deteksi OP/ED otomatis:"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (uiState.libraryAnimes.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(uiState.libraryAnimes, key = { it.slug }) { anime ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier
                                .width(104.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSelectAnime(anime) }
                                .testTag("essay_pick_anime_${anime.slug}")
                        ) {
                            Column {
                                AsyncImage(
                                    model = anime.poster,
                                    contentDescription = anime.displayTitle(),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.72f)
                                )
                                Text(
                                    text = anime.displayTitle(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = uiState.title,
                onValueChange = onTitleChange,
                label = { Text("Judul Anime") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("essay_title_input")
            )
            OutlinedTextField(
                value = uiState.episodeOrArc,
                onValueChange = onArcChange,
                label = { Text("Episode / Rentang Arc") },
                placeholder = { Text("mis. Episode 1-6 atau Shibuya Incident") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("essay_arc_input")
            )
        }
    }
}

@Composable
internal fun EssayAutoHlsCard(
    uiState: EssayStudioUiState,
    onDetectNow: () -> Unit,
    onCopyrightChange: (String) -> Unit,
    onWatermarkRuleChange: (String) -> Unit
) {
    val ext = LocalAnidesuColors.current
    EssaySectionCard(
        tagText = "HLS & FILTER OP/ED OTOMATIS",
        badgeText = if (uiState.detectedServerSummary.isNotBlank()) "TERDETEKSI" else "AUTO"
    ) {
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
                        text = "SERVER HLS OTOMATIS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (uiState.isDetectingHls) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else if (uiState.detectedOpEdSummary.isNotBlank()) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Terdeteksi",
                            tint = ext.mintBadge,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = uiState.detectedServerSummary.ifBlank {
                        if (uiState.selectedAnime != null) {
                            "Tekan Deteksi Otomatis atau langsung Susun Paket Esai."
                        } else {
                            "Pilih anime terlebih dahulu untuk deteksi HLS otomatis."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (uiState.detectedOpEdSummary.isNotBlank()) {
                        "OP/ED dikecualikan otomatis: ${uiState.detectedOpEdSummary}"
                    } else {
                        "Rentang Opening & Ending dideteksi dan dilewati otomatis via AniSkip (bukan input manual)."
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedButton(
            onClick = onDetectNow,
            enabled = uiState.selectedAnime != null && !uiState.isDetectingHls,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("essay_detect_hls_button")
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (uiState.isDetectingHls) "MENDETEKSI SERVER & OP/ED..." else "DETEKSI HLS & OP/ED OTOMATIS",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        OutlinedTextField(
            value = uiState.copyrightAudioRanges,
            onValueChange = onCopyrightChange,
            label = { Text("Catatan Lagu Sisipan / OST (opsional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = uiState.watermarkCropRule,
            onValueChange = onWatermarkRuleChange,
            label = { Text("Aturan Crop Watermark") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun EssayVoiceoverProductionCard(
    uiState: EssayStudioUiState,
    onGenerateVo: () -> Unit
) {
    val ext = LocalAnidesuColors.current
    val voFile = uiState.voWavFile
    var isPlaying by remember(voFile) { mutableStateOf(false) }
    var mediaPlayer by remember(voFile) { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(voFile) {
        onDispose {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
            mediaPlayer = null
            isPlaying = false
        }
    }

    EssaySectionCard(
        tagText = "LANGKAH 1 · VOICE OVER OTOMATIS (EN)",
        badgeText = if (voFile != null) EssayMediaPipeline.formatMmSs(uiState.voDurationMs / 1000.0) else "TTS"
    ) {
        if (uiState.isGeneratingVo) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (uiState.voStatusText.isNotBlank()) {
            Text(
                text = uiState.voStatusText,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = if (voFile != null) ext.mintBadge else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onGenerateVo,
                enabled = !uiState.isGeneratingVo,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("essay_generate_vo_button")
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (voFile != null) "ULANGI VOICE OVER" else "BUAT VOICE OVER",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (voFile != null && voFile.exists()) {
                OutlinedButton(
                    onClick = {
                        if (isPlaying) {
                            runCatching { mediaPlayer?.pause() }
                            isPlaying = false
                        } else {
                            val mp = mediaPlayer ?: MediaPlayer().apply {
                                setDataSource(voFile.absolutePath)
                                setOnCompletionListener { isPlaying = false }
                                prepare()
                            }.also { mediaPlayer = it }
                            mp.start()
                            isPlaying = true
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("essay_play_vo_button")
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Jeda voice over" else "Putar voice over",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isPlaying) "JEDA" else "PUTAR",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
internal fun EssayMediaExtractionCard(
    uiState: EssayStudioUiState,
    onExtractMedia: () -> Unit
) {
    val ext = LocalAnidesuColors.current
    val readyCount = uiState.extractedStills.size
    EssaySectionCard(
        tagText = "LANGKAH 2 · GAMBAR & KLIP ANIME (HLS)",
        badgeText = if (readyCount > 0) "$readyCount IMG / ${uiState.extractedClips.size} KLIP" else "AUTO"
    ) {
        Text(
            text = "Mengambil frame bersih & micro-clip bisu (-an) dari episode terpilih di luar rentang OP/ED.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (uiState.isExtractingMedia) {
            LinearProgressIndicator(
                progress = { uiState.mediaProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (uiState.mediaStatusText.isNotBlank()) {
            Text(
                text = uiState.mediaStatusText,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = if (readyCount > 0 && !uiState.isExtractingMedia) ext.mintBadge else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (uiState.extractedStills.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(uiState.extractedStills.take(12), key = { it.absolutePath }) { file: File ->
                    AsyncImage(
                        model = file,
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 88.dp, height = 52.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
        Button(
            onClick = onExtractMedia,
            enabled = !uiState.isExtractingMedia && uiState.selectedAnime != null,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("essay_extract_media_button")
        ) {
            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (uiState.isExtractingMedia) "MENGAMBIL MEDIA HLS..." else "AMBIL GAMBAR & KLIP ANIME",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun EssayThumbnailProductionCard(
    uiState: EssayStudioUiState,
    onGenerateThumbnail: () -> Unit,
    onSavePng: () -> Unit
) {
    val bmp: Bitmap? = uiState.generatedThumbnail
    val aspectRatio = if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) 9f / 16f else 16f / 9f
    EssaySectionCard(
        tagText = "LANGKAH 3 · THUMBNAIL AI",
        badgeText = if (bmp != null) "SIAP PNG" else "AI"
    ) {
        if (uiState.isGeneratingThumbnail) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = "Membuat thumbnail AI (${if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) "9:16" else "16:9"})...",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
        uiState.thumbnailError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (bmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Preview Thumbnail AI YouTube",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) 0.55f else 1f)
                        .aspectRatio(aspectRatio)
                        .clip(RoundedCornerShape(6.dp))
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onGenerateThumbnail,
                enabled = !uiState.isGeneratingThumbnail,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("essay_generate_thumb_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (bmp != null) "BUAT ULANG AI" else "BUAT THUMBNAIL AI",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (bmp != null) {
                OutlinedButton(
                    onClick = onSavePng,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("essay_save_thumb_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = "Simpan thumbnail PNG", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SIMPAN", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun EssayFinalRenderCard(
    uiState: EssayStudioUiState,
    onRenderVideo: () -> Unit,
    onCancelRender: () -> Unit,
    onSaveMp4: () -> Unit
) {
    val ext = LocalAnidesuColors.current
    val readyToMerge = uiState.voWavFile != null && (uiState.extractedStills.isNotEmpty() || uiState.extractedClips.isNotEmpty())
    val mp4Ready = uiState.finalMp4File != null && uiState.finalMp4File.exists()

    EssaySectionCard(
        tagText = "LANGKAH 4 · EDIT & GABUNGKAN VIDEO MP4",
        badgeText = if (mp4Ready) "SIAP UPLOAD" else "MP4"
    ) {
        Text(
            text = "Menggabungkan Voice Over + gambar still & micro-clip bisu (-an) menjadi 1 file MP4 (${if (uiState.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) "9:16" else "16:9"}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!readyToMerge && !mp4Ready) {
            ShinkansenTicketBadge(
                text = "LENGKAPI LANGKAH 1 & 2 DAHULU",
                filled = false,
                borderColor = ext.accentGold
            )
        }
        if (uiState.isRenderingVideo) {
            LinearProgressIndicator(
                progress = { uiState.renderProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (uiState.renderStatusText.isNotBlank()) {
            Text(
                text = uiState.renderStatusText,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = if (mp4Ready) ext.mintBadge else MaterialTheme.colorScheme.primary
            )
        }
        if (uiState.isRenderingVideo) {
            OutlinedButton(
                onClick = onCancelRender,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("essay_cancel_render_button")
            ) {
                Text("BATALKAN PROSES EDITING", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRenderVideo,
                    enabled = readyToMerge,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("essay_render_mp4_button")
                ) {
                    Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (mp4Ready) "RENDER ULANG MP4" else "EDIT & GABUNG MP4",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (mp4Ready) {
                    OutlinedButton(
                        onClick = onSaveMp4,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("essay_save_mp4_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = "Simpan video MP4", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("SIMPAN MP4", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
