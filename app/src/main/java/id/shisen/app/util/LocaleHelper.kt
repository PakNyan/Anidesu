package id.shisen.app.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

object LocaleHelper {
    private const val PREF_NAME = "menatap_prefs"
    private const val KEY_LANG = "app_language"

    fun onAttach(context: Context): Context {
        val lang = getLanguage(context)
        return setLocale(context, lang)
    }

    fun getLanguage(context: Context): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_LANG, "in") ?: "in"
        return when (stored.lowercase(Locale.US)) {
            "id", "in" -> "in"
            "en" -> "en"
            "ja" -> "ja"
            "es" -> "es"
            else -> "in"
        }
    }

    fun setLocale(context: Context, language: String): Context {
        val norm = normalizeCode(language)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, norm)
            .apply()

        val locale = if (norm == "in") Locale("in", "ID") else Locale(norm)
        Locale.setDefault(locale)

        val res = context.resources
        val config = Configuration(res.configuration)
        config.setLocale(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLayoutDirection(locale)
            return context.createConfigurationContext(config)
        }
        @Suppress("DEPRECATION")
        res.updateConfiguration(config, res.displayMetrics)
        return context
    }

    fun normalizeCode(code: String?): String {
        return when (code?.trim()?.lowercase(Locale.US)) {
            "id", "in" -> "in"
            "en" -> "en"
            "ja" -> "ja"
            "es" -> "es"
            else -> "in"
        }
    }

    fun getDisplayLabel(code: String): String {
        return when (normalizeCode(code)) {
            "in" -> "Bahasa Indonesia"
            "en" -> "English"
            "ja" -> "日本語"
            "es" -> "Español"
            else -> "Bahasa Indonesia"
        }
    }
}
