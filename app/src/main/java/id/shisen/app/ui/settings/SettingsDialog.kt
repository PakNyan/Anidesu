package id.shisen.app.ui.settings

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.shisen.app.R
import id.shisen.app.data.db.FeedCache
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.SubtitleManager
import id.shisen.app.ui.home.ShinkansenRouteChip
import id.shisen.app.ui.theme.LocalAnidesuColors
import id.shisen.app.ui.theme.ShinkansenDashedHorizontalLine
import id.shisen.app.ui.theme.ShinkansenTicketBadge
import id.shisen.app.util.AppSettings
import id.shisen.app.util.DownloadStorageHelper
import id.shisen.app.util.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBottomSheet(
    onDismiss: () -> Unit,
    onOpenDownloads: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onCheckUpdate: () -> Unit = {},
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by AppSettings.state.collectAsState()
    val ext = LocalAnidesuColors.current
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
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(ext.cardBorder)
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header Stasiun Pengaturan Shinkansen
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "新幹線 · PUSAT KENDALI STASIUN",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 0.7.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(48.dp)
                            .testTag("settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.btn_close),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 0. Mode Tampilan (Terang / Gelap / Sistem)
            SectionHeader("MODE TAMPILAN", badgeText = if (ext.isLight) "TERANG" else "GELAP", cardBorder = ext.cardBorder)
            val appearanceModes = listOf(
                Triple(AppSettings.APPEARANCE_LIGHT, "TERANG", Icons.Rounded.LightMode),
                Triple(AppSettings.APPEARANCE_DARK, "GELAP", Icons.Rounded.DarkMode),
                Triple(AppSettings.APPEARANCE_SYSTEM, "SISTEM", Icons.Rounded.BrightnessAuto)
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    appearanceModes.forEach { (modeId, label, icon) ->
                        val selected = settings.appearanceMode == modeId
                        Surface(
                            onClick = { AppSettings.setAppearanceMode(context, modeId) },
                            shape = RoundedCornerShape(4.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_appearance_$modeId")
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // 1. Palet Shinkansen Rail (Semua menggunakan UI Shinkansen Rail Edition dengan palet warna unik)
            SectionHeader(stringResource(R.string.settings_section_theme), badgeText = "5 PALET", cardBorder = ext.cardBorder)
            val themes = listOf(
                Triple(AppSettings.THEME_SHINKANSEN, "Shinkansen · Kobalt", "Palet washi / malam ekspres & biru kobalt ikonik") to listOf(Color(0xFFFAF7F2), Color(0xFF0B0F17), Color(0xFF1D4ED8)),
                Triple(AppSettings.THEME_KUROGANE, "Shinkansen · Kurogane (黒鉄)", "Edisi Shinkansen Rail · palet obsidian / perak & koral") to listOf(Color(0xFF0C0D10), Color(0xFF14161B), Color(0xFFE06D58)),
                Triple(AppSettings.THEME_SUMI, "Shinkansen · Sumi (墨)", "Edisi Shinkansen Rail · palet tinta arang & gading") to listOf(Color(0xFF0E0D0C), Color(0xFF161413), Color(0xFFE4DDD1)),
                Triple(AppSettings.THEME_MATCHA, "Shinkansen · Matcha (抹茶)", "Edisi Shinkansen Rail · palet pinus & hijau sage") to listOf(Color(0xFF090F0D), Color(0xFF111A16), Color(0xFF84B894)),
                Triple(AppSettings.THEME_YOZORA, "Shinkansen · Yozora (夜空)", "Edisi Shinkansen Rail · palet nila malam & emas") to listOf(Color(0xFF080B14), Color(0xFF101624), Color(0xFFD4B97E))
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEach { (meta, swatches) ->
                    val (id, name, desc) = meta
                    val selected = settings.themeId == id
                    val liveryAccent = swatches.last()
                    Surface(
                        onClick = { AppSettings.setTheme(context, id) },
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_theme_$id")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(if (selected) MaterialTheme.colorScheme.primary else liveryAccent)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (selected) {
                                        ShinkansenTicketBadge(text = "AKTIF", filled = true)
                                    }
                                }
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 12.dp)
                            ) {
                                swatches.forEach { swatch ->
                                    Box(
                                        modifier = Modifier
                                            .width(8.dp)
                                            .height(22.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(swatch)
                                            .border(0.75.dp, ext.cardBorder, RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Bahasa Antarmuka
            SectionHeader(stringResource(R.string.settings_section_language), cardBorder = ext.cardBorder)
            val langs = listOf("in" to "Indonesia", "en" to "English", "ja" to "日本語", "es" to "Español")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                langs.forEach { (code, label) ->
                    ShinkansenRouteChip(
                        label = label,
                        selected = settings.language == code,
                        onClick = {
                            if (settings.language != code) {
                                LocaleHelper.setLocale(context, code)
                                AppSettings.refresh(context)
                                (context as? Activity)?.recreate()
                            }
                        },
                        modifier = Modifier.testTag("settings_lang_$code")
                    )
                }
            }

            // 3. Default Subtitle & Playback Behaviors
            SectionHeader(stringResource(R.string.settings_section_behavior), cardBorder = ext.cardBorder)
            val subLangs = listOf("id" to "Indonesia (Smart)", "en" to "English", "ja" to "日本語", "off" to "Off")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                subLangs.forEach { (code, label) ->
                    ShinkansenRouteChip(
                        label = label,
                        selected = settings.defaultSubLang == code,
                        onClick = { AppSettings.setDefaultSubLang(context, code) },
                        modifier = Modifier.testTag("settings_sub_lang_$code")
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingSwitchRow(
                    title = stringResource(R.string.settings_skip_intro_title),
                    subtitle = stringResource(R.string.settings_skip_intro_desc),
                    checked = settings.autoSkipIntro,
                    tag = "settings_switch_auto_skip_intro",
                    borderColor = ext.cardBorder,
                    onCheckedChange = { AppSettings.setAutoSkipIntroEnabled(context, it) }
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_skip_outro_title),
                    subtitle = stringResource(R.string.settings_skip_outro_desc),
                    checked = settings.autoSkipOutro,
                    tag = "settings_switch_auto_skip_outro",
                    borderColor = ext.cardBorder,
                    onCheckedChange = { AppSettings.setAutoSkipOutroEnabled(context, it) }
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_auto_next),
                    checked = settings.autoNext,
                    tag = "settings_switch_auto_next",
                    borderColor = ext.cardBorder,
                    onCheckedChange = { AppSettings.setAutoNextEnabled(context, it) }
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_safe_mode),
                    checked = settings.safeMode,
                    tag = "settings_switch_safe_mode",
                    borderColor = ext.cardBorder,
                    onCheckedChange = { AppSettings.setSafeModeEnabled(context, it) }
                )
                SettingSwitchRow(
                    title = stringResource(R.string.settings_haptic_label),
                    checked = settings.hapticEnabled,
                    tag = "settings_switch_haptic",
                    borderColor = ext.cardBorder,
                    onCheckedChange = { AppSettings.setHapticEnabled(context, it) }
                )
            }

            // 4. Subtitle Appearance Preview
            SectionHeader(stringResource(R.string.settings_section_sub_style), cardBorder = ext.cardBorder)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MONITOR KABIN · PRATINJAU",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ShinkansenTicketBadge(text = "${settings.subTextSizeSp.toInt()}SP", filled = false, borderColor = ext.cardBorder)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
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
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.Black.copy(alpha = settings.subBgAlpha / 255f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Text(
                text = "UKURAN TEKS · ${settings.subTextSizeSp.toInt()}SP",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = settings.subTextSizeSp,
                onValueChange = { AppSettings.updateSubtitleStyle(context, sizeSp = it) },
                valueRange = 12f..32f,
                modifier = Modifier.testTag("settings_sub_size_slider")
            )
            Text(
                text = "OPASITAS LATAR · ${(settings.subBgAlpha * 100 / 230)}%",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Slider(
                value = settings.subBgAlpha.toFloat(),
                onValueChange = { AppSettings.updateSubtitleStyle(context, bgAlpha = it.toInt()) },
                valueRange = 0f..230f,
                modifier = Modifier.testTag("settings_sub_bg_slider")
            )
            val subColors = listOf("#FFFFFF" to "Putih", "#FDE047" to "Kuning", "#38BDF8" to "Biru", "#34D399" to "Hijau")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                subColors.forEach { (hex, name) ->
                    ShinkansenRouteChip(
                        label = name,
                        selected = settings.subTextColorHex.equals(hex, true),
                        onClick = { AppSettings.updateSubtitleStyle(context, colorHex = hex) },
                        modifier = Modifier.testTag("settings_sub_color_$name")
                    )
                }
            }
            SettingSwitchRow(
                title = "Garis Tepi Subtitle (Outline)",
                checked = settings.subOutlineEnabled,
                tag = "settings_sub_outline_switch",
                borderColor = ext.cardBorder,
                onCheckedChange = { AppSettings.updateSubtitleStyle(context, outline = it) }
            )

            // 5. BYOK AI Subtitle Translation
            ShinkansenDashedHorizontalLine(color = ext.cardBorder.copy(alpha = 0.7f))
            SectionHeader("AI FANSUB SUBTITLE (BYOK OPSIONAL)", cardBorder = ext.cardBorder)
            val detectedProvider = AiSubtitleService.Provider.detect(byokKey, byokBaseUrl)
            Text(
                text = "PROVIDER AKTIF: ${detectedProvider.displayName.uppercase(Locale.US)} (GEMINI · GROQ · CEREBRAS · NVIDIA NIM · OPENROUTER · OPENAI · CUSTOM)",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedBorderColor = ext.cardBorder,
                focusedBorderColor = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = byokKey,
                onValueChange = { byokKey = it },
                label = { Text("API Key (${detectedProvider.placeholder})") },
                singleLine = true,
                shape = RoundedCornerShape(6.dp),
                colors = fieldColors,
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
                shape = RoundedCornerShape(6.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_baseurl_input")
            )
            OutlinedTextField(
                value = byokModel,
                onValueChange = { byokModel = it },
                label = { Text("Model ID (Opsional, default: ${AiSubtitleService.getDefaultModel(detectedProvider)})") },
                singleLine = true,
                shape = RoundedCornerShape(6.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_byok_model_input")
            )
            val presets = AiSubtitleService.getAvailableModels(detectedProvider)
            if (presets.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        ShinkansenRouteChip(
                            label = preset,
                            selected = byokModel.equals(preset, true),
                            onClick = { byokModel = preset }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = byokPrompt,
                onValueChange = { byokPrompt = it },
                label = { Text("Custom Prompt Tambahan (Opsional)") },
                maxLines = 3,
                shape = RoundedCornerShape(6.dp),
                colors = fieldColors,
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
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(48.dp).testTag("settings_byok_save_button")
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SIMPAN KUNCI",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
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
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.height(48.dp).testTag("settings_byok_clear_button")
                ) {
                    Text(
                        text = "HAPUS",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 6. Downloads, Storage & Cache
            ShinkansenDashedHorizontalLine(color = ext.cardBorder.copy(alpha = 0.7f))
            SectionHeader(stringResource(R.string.downloads_title), cardBorder = ext.cardBorder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onDismiss()
                        onOpenDownloads()
                    },
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_open_downloads_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.downloads_title).uppercase(Locale.US),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            HttpClientProvider.clearDiskCache()
                            FeedCache.clearMemory()
                            AnidesuRepository.getInstance(context).clearCacheTable()
                            val size = DownloadStorageHelper.formatBytes(HttpClientProvider.getDiskCacheSizeBytes())
                            withContext(Dispatchers.Main) {
                                cacheSizeText = size
                                onToast("Cache dibersihkan")
                            }
                        }
                    },
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, ext.cardBorder),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_clear_cache_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "CACHE ($cacheSizeText)".uppercase(Locale.US),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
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
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, ext.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_clear_sub_cache_button")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.settings_clear_sub_cache_fmt, subCacheSizeText).uppercase(Locale.US),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasSd) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.SdStorage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "PENYIMPANAN:",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    ShinkansenRouteChip(
                        label = "Internal",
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
                        modifier = Modifier.testTag("settings_storage_internal")
                    )
                    ShinkansenRouteChip(
                        label = "SD Card",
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

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    badgeText: String? = null,
    cardBorder: Color = LocalAnidesuColors.current.cardBorder
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(16.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Text(
                    text = title.uppercase(Locale.US),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    letterSpacing = 0.6.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!badgeText.isNullOrBlank()) {
                ShinkansenTicketBadge(text = badgeText, filled = false, borderColor = cardBorder)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = cardBorder.copy(alpha = 0.55f))
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    tag: String,
    borderColor: Color,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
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
}
