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
        "anitaku", "gogoanime", "gogocdn", "embtaku", "s3taku", "playtaku",
        "kaido", "aniwatchtv", "animekai", "anikai", "megaup",
        "miruro", "kuramanime", "kurostream", "archive.org",
        "hanime", "highwinds", "hentaimama", "watchhentai", "hentaisea", "hentai.tv",
        "animetsu", "anizone", "reanime", "anicrush", "animesuge", "9animetv",
        "animeowl", "vidlink", "oploverz", "anoboy", "nontonanimeid", "animekompi", "winbu"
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
            low.contains("vidlink") || uLow.contains("vidlink") -> "https://vidlink.pro/"
            low.contains("megaplay") || uLow.contains("megaplay") -> "https://megaplay.buzz/"
            low.contains("megacloud") || uLow.contains("megacloud") -> "https://megacloud.blog/"
            low.contains("dramahot") || low.contains("drama1") -> "https://zokoanime.video/"
            low.contains("putarin") || low.contains("puterin") -> "https://$low/"
            low.contains("allanime") || low.contains("allmanga") -> "https://allmanga.to/"
            low.contains("anichan") -> "https://anichan.to/"
            low.contains("anikoto") -> "https://anikototv.to/"
            low.contains("animetsu") -> "https://animetsu.cc/"
            low.contains("anizone") -> "https://anizone.to/"
            low.contains("reanime") -> "https://reanime.to/"
            low.contains("anicrush") -> "https://anicrush.to/"
            low.contains("animesuge") -> "https://animesugetv.to/"
            low.contains("9animetv") -> "https://9animetv.to/"
            low.contains("animeowl") -> "https://animeowl.me/"
            low.contains("hianime") -> "https://hianime.at/"
            low.contains("otakudesu") -> "https://ww2.otakudesu.biz/"
            low.contains("oploverz") -> "https://oploverz.org/"
            low.contains("anoboy") -> "https://anoboy.be/"
            low.contains("nontonanimeid") -> "https://nontonanimeid.boats/"
            low.contains("animekompi") -> "https://animekompi.fun/"
            low.contains("winbu") -> "https://winbu.tv/"
            low.contains("anitaku") || low.contains("gogoanime") ||
                low.contains("gogocdn") || low.contains("embtaku") ||
                low.contains("s3taku") || low.contains("playtaku") -> "https://anitaku.bz/"
            low.contains("kaido") || low.contains("aniwatchtv") -> "https://kaido.to/"
            low.contains("animekai") || low.contains("anikai") || low.contains("megaup") -> "https://animekai.to/"
            low.contains("miruro") -> "https://www.miruro.tv/"
            low.contains("kuramanime") || low.contains("kurostream") -> "https://kuramanime.tel/"
            low.contains("archive.org") -> "https://archive.org/"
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
