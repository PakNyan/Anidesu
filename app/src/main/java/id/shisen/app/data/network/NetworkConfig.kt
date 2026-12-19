package id.shisen.app.data.network

import java.util.Locale

object NetworkConfig {
    private val MEGA_CDN_KEYWORDS = listOf(
        "megaplay", "megacloud", "rapid-cloud", "zokoanime", "vidtube", "vidplay",
        "dramahot", "drama1", "dotstream", "deaddrive", "bunny",
        "putarin", "puterin", "stream121", "anichan", "anikoto",
        "allanime", "fast4speed", "sharepoint", "repackager",
        "kickassanime", "kaa.mx", "vidstreaming", "birdstreaming",
        "duckstreaming", "catstreaming", "axplayer", "anime-indo",
        "animepahe", "kwik", "owocdn", "vault-", "samehadaku", "wibufile", "streamwish",
        "hanime", "highwinds", "hentaimama", "watchhentai", "hentaisea", "hentai.tv"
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
            low.contains("vidplay") || uLow.contains("vidplay") -> "https://vidplay.online/"
            low.contains("megaplay") || uLow.contains("megaplay") -> "https://megaplay.buzz/"
            low.contains("megacloud") || uLow.contains("megacloud") -> "https://megacloud.blog/"
            low.contains("dramahot") || low.contains("drama1") -> "https://zokoanime.video/"
            low.contains("putarin") || low.contains("puterin") -> "https://$low/"
            low.contains("allanime") || low.contains("allmanga") -> "https://allmanga.to/"
            low.contains("anichan") -> "https://anichan.to/"
            low.contains("hianime") -> "https://hianime.at/"
            low.contains("otakudesu") -> "https://ww2.otakudesu.biz/"
            low.contains("kickassanime") || low.contains("kaa.mx") ||
                low.contains("vidstreaming") || low.contains("birdstreaming") ||
                low.contains("duckstreaming") || low.contains("catstreaming") ||
                low.contains("axplayer") -> "https://kickassanime.am/"
            low.contains("anime-indo") -> "https://anime-indo.lol/"
            low.contains("kwik") || low.contains("owocdn") || low.contains("vault-") -> "https://kwik.si/"
            low.contains("animepahe") -> "https://animepahe.ru/"
            low.contains("samehadaku") || low.contains("wibufile") -> "https://samehadaku.email/"
            low.contains("hanime") || low.contains("highwinds") -> "https://hanime.tv/"
            low.contains("hentaimama") -> "https://hentaimama.io/"
            low.contains("watchhentai") -> "https://watchhentai.net/"
            low.contains("hentaisea") -> "https://hentaisea.com/"
            low.contains("hentai.tv") -> "https://hentai.tv/"
            low.contains("blogger") -> "https://www.blogger.com/"
            else -> ""
        }
    }
}
