package id.shisen.app.util

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class SettingsSnapshot(
    val themeId: String = "shinkansen",
    val appearanceMode: String = "light",
    val layoutMode: String = "original",
    val language: String = "in",
    val defaultSubLang: String = "id",
    val safeMode: Boolean = false,
    val autoSkip: Boolean = true,
    val autoSkipIntro: Boolean = true,
    val autoSkipOutro: Boolean = true,
    val autoNext: Boolean = true,
    val hapticEnabled: Boolean = true,
    val subTextSizeSp: Float = 18f,
    val subBgAlpha: Int = 140,
    val subTextColorHex: String = "#FFFFFF",
    val subOutlineEnabled: Boolean = true,
    val subBottomPaddingDp: Int = 26,
    val subBold: Boolean = false,
    val downloadQuality: String = "auto",
    val storageType: String = "internal"
)

object AppSettings {
    private const val PREF_NAME = "anidesu_prefs"
    private const val KEY_THEME = "app_theme_v2"
    private const val KEY_APPEARANCE = "app_appearance_mode_v1"
    private const val KEY_LAYOUT = "ui_layout_mode"
    private const val KEY_DEFAULT_SUB = "default_subtitle_lang"
    private const val KEY_SAFE_MODE = "safe_mode_enabled"
    private const val KEY_AUTO_SKIP = "auto_skip_op_ed"
    private const val KEY_AUTO_SKIP_INTRO = "auto_skip_intro"
    private const val KEY_AUTO_SKIP_OUTRO = "auto_skip_outro"
    private const val KEY_AUTO_NEXT = "auto_next_episode"
    private const val KEY_HAPTIC = "haptic_feedback_enabled"
    private const val KEY_SUB_SIZE = "sub_text_size_sp"
    private const val KEY_SUB_BG_ALPHA = "sub_bg_alpha"
    private const val KEY_SUB_COLOR = "sub_text_color_hex"
    private const val KEY_SUB_OUTLINE = "sub_outline_enabled"
    private const val KEY_SUB_PADDING = "sub_bottom_padding_dp"
    private const val KEY_SUB_BOLD = "sub_bold_enabled"
    private const val KEY_DL_QUALITY = "preferred_download_quality"
    private const val KEY_STORAGE_TYPE = "download_storage_type"

    const val THEME_SHINKANSEN = "shinkansen"
    const val THEME_KUROGANE = "kurogane"
    const val THEME_SUMI = "sumi"
    const val THEME_WASHI = THEME_SUMI
    const val THEME_MATCHA = "matcha"
    const val THEME_YOZORA = "yozora"

    const val APPEARANCE_LIGHT = "light"
    const val APPEARANCE_DARK = "dark"
    const val APPEARANCE_SYSTEM = "system"

    private val _state = MutableStateFlow(SettingsSnapshot())
    val state: StateFlow<SettingsSnapshot> = _state.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun refresh(context: Context) {
        _state.value = readSnapshot(context)
    }

    fun readSnapshot(context: Context): SettingsSnapshot {
        val p = prefs(context)
        val legacyAutoSkip = p.getBoolean(KEY_AUTO_SKIP, true)
        val skipIntro = p.getBoolean(KEY_AUTO_SKIP_INTRO, legacyAutoSkip)
        val skipOutro = p.getBoolean(KEY_AUTO_SKIP_OUTRO, legacyAutoSkip)
        return SettingsSnapshot(
            themeId = normalizeTheme(p.getString(KEY_THEME, THEME_SHINKANSEN)),
            appearanceMode = normalizeAppearanceMode(p.getString(KEY_APPEARANCE, APPEARANCE_LIGHT)),
            layoutMode = normalizeLayout(p.getString(KEY_LAYOUT, "original")),
            language = LocaleHelper.getLanguage(context),
            defaultSubLang = p.getString(KEY_DEFAULT_SUB, "id") ?: "id",
            safeMode = p.getBoolean(KEY_SAFE_MODE, false),
            autoSkip = skipIntro || skipOutro,
            autoSkipIntro = skipIntro,
            autoSkipOutro = skipOutro,
            autoNext = p.getBoolean(KEY_AUTO_NEXT, true),
            hapticEnabled = p.getBoolean(KEY_HAPTIC, true),
            subTextSizeSp = p.getFloat(KEY_SUB_SIZE, 18f).coerceIn(12f, 32f),
            subBgAlpha = p.getInt(KEY_SUB_BG_ALPHA, 140).coerceIn(0, 230),
            subTextColorHex = p.getString(KEY_SUB_COLOR, "#FFFFFF") ?: "#FFFFFF",
            subOutlineEnabled = p.getBoolean(KEY_SUB_OUTLINE, true),
            subBottomPaddingDp = p.getInt(KEY_SUB_PADDING, 26).coerceIn(4, 120),
            subBold = p.getBoolean(KEY_SUB_BOLD, false),
            downloadQuality = normalizeDownloadQuality(p.getString(KEY_DL_QUALITY, "auto")),
            storageType = p.getString(KEY_STORAGE_TYPE, "internal") ?: "internal"
        )
    }

    fun getTheme(context: Context): String = normalizeTheme(prefs(context).getString(KEY_THEME, THEME_SHINKANSEN))

    fun setTheme(context: Context, themeId: String) {
        prefs(context).edit().putString(KEY_THEME, normalizeTheme(themeId)).apply()
        refresh(context)
    }

    fun normalizeTheme(raw: String?): String = when (raw?.lowercase(Locale.US)) {
        THEME_KUROGANE -> THEME_KUROGANE
        "sumi", "washi" -> THEME_SUMI
        THEME_MATCHA -> THEME_MATCHA
        THEME_YOZORA -> THEME_YOZORA
        else -> THEME_SHINKANSEN
    }

    fun getAppearanceMode(context: Context): String =
        normalizeAppearanceMode(prefs(context).getString(KEY_APPEARANCE, APPEARANCE_LIGHT))

    fun setAppearanceMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_APPEARANCE, normalizeAppearanceMode(mode)).apply()
        refresh(context)
    }

    fun toggleLightDark(context: Context, currentlyDark: Boolean) {
        val next = if (currentlyDark) APPEARANCE_LIGHT else APPEARANCE_DARK
        setAppearanceMode(context, next)
    }

    fun normalizeAppearanceMode(raw: String?): String = when (raw?.lowercase(Locale.US)) {
        APPEARANCE_DARK -> APPEARANCE_DARK
        APPEARANCE_SYSTEM -> APPEARANCE_SYSTEM
        else -> APPEARANCE_LIGHT
    }

    fun resolveIsDark(appearanceMode: String, systemIsDark: Boolean): Boolean = when (normalizeAppearanceMode(appearanceMode)) {
        APPEARANCE_DARK -> true
        APPEARANCE_SYSTEM -> systemIsDark
        else -> false
    }

    fun getLayoutMode(context: Context): String = normalizeLayout(prefs(context).getString(KEY_LAYOUT, "original"))

    fun setLayoutMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_LAYOUT, normalizeLayout(mode)).apply()
        refresh(context)
    }

    fun normalizeLayout(@Suppress("UNUSED_PARAMETER") raw: String?): String = "original"

    fun getDefaultSubLang(context: Context): String = prefs(context).getString(KEY_DEFAULT_SUB, "id") ?: "id"

    fun setDefaultSubLang(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_DEFAULT_SUB, lang).apply()
        refresh(context)
    }

    fun isSafeModeEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SAFE_MODE, false)

    fun setSafeModeEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SAFE_MODE, enabled).apply()
        refresh(context)
    }

    fun isAutoSkipEnabled(context: Context): Boolean =
        isAutoSkipIntroEnabled(context) || isAutoSkipOutroEnabled(context)

    fun setAutoSkipEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_AUTO_SKIP, enabled)
            .putBoolean(KEY_AUTO_SKIP_INTRO, enabled)
            .putBoolean(KEY_AUTO_SKIP_OUTRO, enabled)
            .apply()
        refresh(context)
    }

    fun isAutoSkipIntroEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_AUTO_SKIP_INTRO, p.getBoolean(KEY_AUTO_SKIP, true))
    }

    fun setAutoSkipIntroEnabled(context: Context, enabled: Boolean) {
        val outro = isAutoSkipOutroEnabled(context)
        prefs(context).edit()
            .putBoolean(KEY_AUTO_SKIP_INTRO, enabled)
            .putBoolean(KEY_AUTO_SKIP, enabled || outro)
            .apply()
        refresh(context)
    }

    fun isAutoSkipOutroEnabled(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_AUTO_SKIP_OUTRO, p.getBoolean(KEY_AUTO_SKIP, true))
    }

    fun setAutoSkipOutroEnabled(context: Context, enabled: Boolean) {
        val intro = isAutoSkipIntroEnabled(context)
        prefs(context).edit()
            .putBoolean(KEY_AUTO_SKIP_OUTRO, enabled)
            .putBoolean(KEY_AUTO_SKIP, intro || enabled)
            .apply()
        refresh(context)
    }

    fun isAutoNextEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_NEXT, true)

    fun setAutoNextEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_NEXT, enabled).apply()
        refresh(context)
    }

    fun isHapticEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_HAPTIC, true)

    fun setHapticEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC, enabled).apply()
        refresh(context)
    }

    fun updateSubtitleStyle(
        context: Context,
        sizeSp: Float? = null,
        bgAlpha: Int? = null,
        colorHex: String? = null,
        outline: Boolean? = null,
        bottomPaddingDp: Int? = null,
        bold: Boolean? = null
    ) {
        val ed = prefs(context).edit()
        sizeSp?.let { ed.putFloat(KEY_SUB_SIZE, it.coerceIn(12f, 32f)) }
        bgAlpha?.let { ed.putInt(KEY_SUB_BG_ALPHA, it.coerceIn(0, 230)) }
        colorHex?.let { ed.putString(KEY_SUB_COLOR, it) }
        outline?.let { ed.putBoolean(KEY_SUB_OUTLINE, it) }
        bottomPaddingDp?.let { ed.putInt(KEY_SUB_PADDING, it.coerceIn(4, 120)) }
        bold?.let { ed.putBoolean(KEY_SUB_BOLD, it) }
        ed.apply()
        refresh(context)
    }

    fun getPreferredDownloadQuality(context: Context): String =
        normalizeDownloadQuality(prefs(context).getString(KEY_DL_QUALITY, "auto"))

    fun setPreferredDownloadQuality(context: Context, quality: String) {
        prefs(context).edit().putString(KEY_DL_QUALITY, normalizeDownloadQuality(quality)).apply()
        refresh(context)
    }

    fun normalizeDownloadQuality(raw: String?): String = when (raw?.lowercase(Locale.US)?.trim()) {
        "1080", "1080p" -> "1080"
        "720", "720p" -> "720"
        "480", "480p" -> "480"
        "360", "360p" -> "360"
        else -> "auto"
    }

    fun getDownloadStorageType(context: Context): String =
        prefs(context).getString(KEY_STORAGE_TYPE, "internal") ?: "internal"

    fun setDownloadStorageType(context: Context, type: String) {
        prefs(context).edit().putString(KEY_STORAGE_TYPE, if (type == "sd") "sd" else "internal").apply()
        refresh(context)
    }
}
