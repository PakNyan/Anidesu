package id.shisen.app.data.network

import java.util.Locale

object NetworkConfig {
    private val MEGA_CDN_KEYWORDS = listOf(
        "megaplay", "megacloud", "rapid-cloud", "zokoanime",
        "dramahot", "drama1", "dotstream", "deaddrive", "bunny"
    )

    fun isMegaCdnHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val low = host.lowercase(Locale.US)
        return MEGA_CDN_KEYWORDS.any { low.contains(it) }
    }

    fun resolveAppropriateReferer(host: String?, currentReferer: String?, url: String?): String {
        if (!currentReferer.isNullOrBlank()) return currentReferer
        val low = (host ?: "").lowercase(Locale.US)
        val uLow = (url ?: "").lowercase(Locale.US)
        return when {
            low.contains("zokoanime") || uLow.contains("zokoanime") -> "https://zokoanime.video/"
            low.contains("megaplay") || uLow.contains("megaplay") -> "https://megaplay.buzz/"
            low.contains("dramahot") || low.contains("drama1") -> "https://megaplay.buzz/"
            low.contains("anichan") -> "https://anichan.moe/"
            low.contains("otakudesu") -> "https://ww2.otakudesu.biz/"
            else -> "https://megaplay.buzz/"
        }
    }
}
