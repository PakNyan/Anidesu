package id.shisen.app.data.network

import java.util.Locale

object NetworkConfig {
    private val MEGA_CDN_KEYWORDS = listOf(
        "megaplay", "megacloud", "rapid-cloud", "zokoanime", "vidtube",
        "dramahot", "drama1", "dotstream", "deaddrive", "bunny",
        "putarin", "puterin", "stream121", "anichan", "anikoto",
        "allanime", "fast4speed", "sharepoint", "repackager"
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
            low.contains("vidtube") || uLow.contains("vidtube") -> "https://vidtube.site/"
            low.contains("megaplay") || uLow.contains("megaplay") -> "https://megaplay.buzz/"
            low.contains("megacloud") || uLow.contains("megacloud") -> "https://megacloud.blog/"
            low.contains("dramahot") || low.contains("drama1") -> "https://zokoanime.video/"
            low.contains("putarin") || low.contains("puterin") -> "https://$low/"
            low.contains("allanime") || low.contains("allmanga") -> "https://allmanga.to/"
            low.contains("anichan") -> "https://anichan.to/"
            low.contains("hianime") -> "https://hianime.at/"
            low.contains("otakudesu") -> "https://ww2.otakudesu.biz/"
            else -> ""
        }
    }
}
