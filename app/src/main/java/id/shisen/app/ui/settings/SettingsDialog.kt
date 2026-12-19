package id.shisen.app.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.shisen.app.R
import id.shisen.app.data.db.FeedCache
import id.shisen.app.data.db.ShisenRepository
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.SubtitleManager
import id.shisen.app.util.AppSettings
import id.shisen.app.util.DeviceUtils
import id.shisen.app.util.DownloadStorageHelper
import id.shisen.app.util.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    onDismiss: () -> Unit,
    onOpenDownloads: () -> Unit,
    onCheckUpdate: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by AppSettings.state.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var byokKey by remember { mutableStateOf(AiSubtitleService.getKey(context)) }
    var byokBaseUrl by remember { mutableStateOf(AiSubtitleService.getCustomBaseUrl(context)) }
    var byokModel by remember { mutableStateOf(AiSubtitleService.getModel(context)) }
    var byokPrompt by remember { mutableStateOf(AiSubtitleService.getCustomPrompt(context)) }
    var cacheSizeText by remember {
        mutableStateOf(DownloadStorageHelper.formatBytes(HttpClientProvider.getDiskCacheSizeBytes()))
    }
    var subCacheSizeText by remember {
        mutableStateOf(DownloadStorageHelper.formatBytes(SubtitleManager.getSubtitleCacheSizeBytes(context)))
    }
    var isMigrating by remember { mutableStateOf(false) }
    var migrateCopied by remember { mutableLongStateOf(0L) }
    var migrateTotal by remember { mutableLongStateOf(0L) }
    val hasSd = remember { DownloadStorageHelper.hasAvailableSdCard(context) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.btn_close))
                }
            }

            // 1. Themes (4 Dark Minimalist UI/UX Styles)
            SectionHeader(stringResource(R.string.settings_section_theme))
            val themes = listOf(
                Triple(AppSettings.THEME_KUROGANE, "Kurogane · 黒鉄", "Obsidian matte & koral, split hero arsitektural") to listOf(Color(0xFF0C0D10), Color(0xFF14161B), Color(0xFFE06D58)),
                Triple(AppSettings.THEME_SUMI, "Sumi · 墨", "Tinta arang gelap & gading hangat, galeri serif editorial") to listOf(Color(0xFF0E0D0C), Color(0xFF161413), Color(0xFFE4DDD1)),
                Triple(AppSettings.THEME_MATCHA, "Matcha · 抹茶", "Malam pinus gelap & sage lembut, kartu inset tenang") to listOf(Color(0xFF090F0D), Color(0xFF111A16), Color(0xFF84B894)),
                Triple(AppSettings.THEME_YOZORA, "Yozora · 夜空", "Nila tengah malam & emas champagne, kapsul sinematik") to listOf(Color(0xFF080B14), Color(0xFF101624), Color(0xFFD4B97E))
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEach { (meta, swatches) ->
                    val (id, name, desc) = meta
                    val selected = settings.themeId == id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { AppSettings.setTheme(context, id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("settings_theme_$id"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            swatches.forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(swatch)
                                        .border(0.75.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }
            }

            // 2. Layouts
            SectionHeader(stringResource(R.string.settings_section_layout))
            val layouts = listOf(
                Triple("original", "Klasik 2 Kolom", "Spotlight hero atas, grid 2 kolom & dock navigasi bawah"),
                Triple("editorial", "Majalah Detail", "Kartu lebar berdetail sinopsis penuh, judul & gambar besar"),
                Triple("compact", "Galeri Padat 3 Kolom", "Grid poster rapat 3 kolom untuk ruang muat maksimal"),
                Triple("shelf", "Rak Streaming", "Rak horizontal OTT swimlane ala TV & platform video")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                layouts.forEach { (id, name, desc) ->
                    val selected = settings.layoutMode == id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { AppSettings.setLayoutMode(context, id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("settings_layout_$id"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. Language
            SectionHeader(stringResource(R.string.settings_section_language))
            val langs = listOf("in" to "Indonesia", "en" to "English", "ja" to "日本語", "es" to "Español")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                langs.forEach { (code, label) ->
                    FilterChip(
                        selected = settings.language == code,
                        onClick = {
                            if (settings.language != code) {
                                LocaleHelper.setLocale(context, code)
                                AppSettings.refresh(context)
                                (context as? Activity)?.recreate()
                            }
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("settings_lang_$code")
                    )
                }
            }

            // 4. Default Subtitle & Playback Behaviors
            SectionHeader(stringResource(R.string.settings_section_behavior))
            val subLangs = listOf("id" to "Indonesia (Smart)", "en" to "English", "ja" to "日本語", "off" to "Off")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                subLangs.forEach { (code, label) ->
                    FilterChip(
                        selected = settings.defaultSubLang == code,
                        onClick = { AppSettings.setDefaultSubLang(context, code) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("settings_sub_lang_$code")
                    )
                }
            }

            SettingSwitchRow(
                title = stringResource(R.string.settings_skip_intro_title),
                subtitle = stringResource(R.string.settings_skip_intro_desc),
                checked = settings.autoSkipIntro,
                tag = "settings_switch_auto_skip_intro",
                onCheckedChange = { AppSettings.setAutoSkipIntroEnabled(context, it) }
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_skip_outro_title),
                subtitle = stringResource(R.string.settings_skip_outro_desc),
                checked = settings.autoSkipOutro,
                tag = "settings_switch_auto_skip_outro",
                onCheckedChange = { AppSettings.setAutoSkipOutroEnabled(context, it) }
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_auto_next),
                checked = settings.autoNext,
                tag = "settings_switch_auto_next",
                onCheckedChange = { AppSettings.setAutoNextEnabled(context, it) }
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_safe_mode),
                checked = settings.safeMode,
                tag = "settings_switch_safe_mode",
                onCheckedChange = { AppSettings.setSafeModeEnabled(context, it) }
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_haptic_label),
                checked = settings.hapticEnabled,
                tag = "settings_switch_haptic",
                onCheckedChange = { AppSettings.setHapticEnabled(context, it) }
            )

            // 5. Subtitle Appearance Preview
            SectionHeader(stringResource(R.string.settings_section_sub_style))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0A0D18))
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Contoh Tampilan Subtitle Anidesu (アニです)",
                    color = Color(android.graphics.Color.parseColor(settings.subTextColorHex)),
                    fontSize = androidx.compose.ui.unit.TextUnit(settings.subTextSizeSp, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = if (settings.subBold) FontWeight.Bold else FontWeight.Medium,
                    style = TextStyle(
                        shadow = if (settings.subOutlineEnabled) {
                            Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 3f)
                        } else null
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = settings.subBgAlpha / 255f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text("Ukuran Teks: ${settings.subTextSizeSp.toInt()}sp", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.subTextSizeSp,
                onValueChange = { AppSettings.updateSubtitleStyle(context, sizeSp = it) },
                valueRange = 12f..32f,
                modifier = Modifier.testTag("settings_sub_size_slider")
            )
            Text("Opasitas Latar: ${(settings.subBgAlpha * 100 / 230)}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.subBgAlpha.toFloat(),
                onValueChange = { AppSettings.updateSubtitleStyle(context, bgAlpha = it.toInt()) },
                valueRange = 0f..230f,
                modifier = Modifier.testTag("settings_sub_bg_slider")
            )
            val subColors = listOf("#FFFFFF" to "Putih", "#FDE047" to "Kuning", "#38BDF8" to "Biru", "#34D399" to "Hijau")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                subColors.forEach { (hex, name) ->
                    FilterChip(
                        selected = settings.subTextColorHex.equals(hex, true),
                        onClick = { AppSettings.updateSubtitleStyle(context, colorHex = hex) },
                        label = { Text(text = name) },
                        modifier = Modifier.testTag("settings_sub_color_$name")
                    )
                }
            }
            SettingSwitchRow(
                title = "Garis Tepi Subtitle (Outline)",
                checked = settings.subOutlineEnabled,
                tag = "settings_sub_outline_switch",
                onCheckedChange = { AppSettings.updateSubtitleStyle(context, outline = it) }
            )

            // 6. BYOK AI Subtitle Translation (Gemini, Groq, Cerebras, NVIDIA NIM, OpenRouter, OpenAI, Custom)
            HorizontalDivider()
            SectionHeader("AI Fansub Subtitle (BYOK Opsional)")
            val detectedProvider = AiSubtitleService.Provider.detect(byokKey, byokBaseUrl)
            Text(
                text = "Provider aktif: ${detectedProvider.displayName} (Gemini · Groq · Cerebras · NVIDIA NIM · OpenRouter · OpenAI · Custom)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = byokKey,
                onValueChange = { byokKey = it },
                label = { Text("API Key (${detectedProvider.placeholder})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_key_input")
            )
            OutlinedTextField(
                value = byokBaseUrl,
                onValueChange = { byokBaseUrl = it },
                label = { Text("Custom Endpoint URL (Opsional · Ollama/OpenAI-Compatible)") },
                placeholder = { Text("https://api.example.com/v1") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_baseurl_input")
            )
            OutlinedTextField(
                value = byokModel,
                onValueChange = { byokModel = it },
                label = { Text("Model ID (Opsional, default: ${AiSubtitleService.getDefaultModel(detectedProvider)})") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_model_input")
            )
            val presets = AiSubtitleService.getAvailableModels(detectedProvider)
            if (presets.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = byokModel.equals(preset, true),
                            onClick = { byokModel = preset },
                            label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = byokPrompt,
                onValueChange = { byokPrompt = it },
                label = { Text("Custom Prompt Tambahan (Opsional)") },
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_prompt_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        AiSubtitleService.saveKey(context, byokKey)
                        AiSubtitleService.saveCustomBaseUrl(context, byokBaseUrl)
                        AiSubtitleService.saveModel(context, byokModel)
                        AiSubtitleService.saveCustomPrompt(context, byokPrompt)
                        onToast("Konfigurasi AI (${AiSubtitleService.getActiveProvider(context).displayName}) disimpan aman")
                    },
                    modifier = Modifier.testTag("settings_byok_save_button")
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simpan Kunci")
                }
                OutlinedButton(
                    onClick = {
                        byokKey = ""
                        byokBaseUrl = ""
                        byokModel = ""
                        byokPrompt = ""
                        AiSubtitleService.clearKey(context)
                        AiSubtitleService.saveCustomBaseUrl(context, "")
                        AiSubtitleService.saveModel(context, "")
                        AiSubtitleService.saveCustomPrompt(context, "")
                        onToast("Konfigurasi AI dihapus")
                    },
                    modifier = Modifier.testTag("settings_byok_clear_button")
                ) {
                    Text("Hapus")
                }
            }

            // 7. Downloads, Storage & Cache
            HorizontalDivider()
            SectionHeader(stringResource(R.string.downloads_title))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onDismiss()
                        onOpenDownloads()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_open_downloads_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.downloads_title))
                }
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            HttpClientProvider.clearDiskCache()
                            FeedCache.clearMemory()
                            ShisenRepository.getInstance(context).clearCacheTable()
                            val size = DownloadStorageHelper.formatBytes(HttpClientProvider.getDiskCacheSizeBytes())
                            withContext(Dispatchers.Main) {
                                cacheSizeText = size
                                onToast("Cache dibersihkan")
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_clear_cache_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cache ($cacheSizeText)")
                }
            }

            OutlinedButton(
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        val deleted = SubtitleManager.clearSubtitleCache(context)
                        val nextSize = DownloadStorageHelper.formatBytes(SubtitleManager.getSubtitleCacheSizeBytes(context))
                        withContext(Dispatchers.Main) {
                            subCacheSizeText = nextSize
                            onToast(context.getString(R.string.settings_sub_cache_cleared, deleted))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_clear_sub_cache_button")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.settings_clear_sub_cache_fmt, subCacheSizeText))
            }

            if (hasSd) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.SdStorage, contentDescription = null)
                    Text("Penyimpanan Unduhan:", style = MaterialTheme.typography.bodyMedium)
                    FilterChip(
                        selected = settings.storageType == "internal",
                        onClick = {
                            if (!isMigrating && settings.storageType != "internal") {
                                isMigrating = true
                                scope.launch(Dispatchers.IO) {
                                    val dm = EpisodeDownloadManager.getInstance(context)
                                    dm.releaseForMigration()
                                    val ok = DownloadStorageHelper.migrateStorage(context, "internal", object : DownloadStorageHelper.MigrationListener {
                                        override fun onProgress(copiedBytes: Long, totalBytes: Long) {
                                            migrateCopied = copiedBytes
                                            migrateTotal = totalBytes
                                        }
                                    })
                                    dm.reinitAfterMigration(if (ok) "internal" else settings.storageType)
                                    withContext(Dispatchers.Main) {
                                        isMigrating = false
                                        onToast(if (ok) "Dipindahkan ke Internal" else "Ruang internal tidak cukup")
                                    }
                                }
                            }
                        },
                        label = { Text("Internal") },
                        modifier = Modifier.testTag("settings_storage_internal")
                    )
                    FilterChip(
                        selected = settings.storageType == "sd",
                        onClick = {
                            if (!isMigrating && settings.storageType != "sd") {
                                isMigrating = true
                                scope.launch(Dispatchers.IO) {
                                    val dm = EpisodeDownloadManager.getInstance(context)
                                    dm.releaseForMigration()
                                    val ok = DownloadStorageHelper.migrateStorage(context, "sd", object : DownloadStorageHelper.MigrationListener {
                                        override fun onProgress(copiedBytes: Long, totalBytes: Long) {
                                            migrateCopied = copiedBytes
                                            migrateTotal = totalBytes
                                        }
                                    })
                                    dm.reinitAfterMigration(if (ok) "sd" else settings.storageType)
                                    withContext(Dispatchers.Main) {
                                        isMigrating = false
                                        onToast(if (ok) "Dipindahkan ke SD Card" else "Ruang SD Card tidak cukup")
                                    }
                                }
                            }
                        },
                        label = { Text("SD Card") },
                        modifier = Modifier.testTag("settings_storage_sd")
                    )
                }
                if (isMigrating && migrateTotal > 0L) {
                    LinearProgressIndicator(
                        progress = { (migrateCopied.toFloat() / migrateTotal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 8. Updates & Support
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onCheckUpdate()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_check_update_button")
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("v${DeviceUtils.getAppVersionName(context)}")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://trakteer.id/asfaraguest"))
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_trakteer_button")
                ) {
                    Icon(Icons.Filled.Coffee, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trakteer")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    tag: String,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
