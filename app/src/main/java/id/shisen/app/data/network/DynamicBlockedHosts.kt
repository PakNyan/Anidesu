package id.shisen.app.data.network

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object DynamicBlockedHosts {
    private val SEED_HOSTS = setOf(
        "otakudesu.best", "ww2.otakudesu.biz", "otakudesu.cloud", "otakudesu.cam",
        "hianime.at", "hianime.to", "hianimez.to", "hianime.sx", "hianimes.se",
        "megacloud.blog", "megacloud.tv", "rapid-cloud.co", "megaplay.buzz",
        "anichan.to", "anichan.moe", "kuramanime.tel", "samehadaku.care",
        "hls.dramahot.top", "drama1.cfd", "hls1.drama1.cfd",
        "puterin.biz", "putarin.xyz", "putarin.biz", "stream121.space",
        "zokoanime.video", "vidtube.site"
    )

    private val DPI_KEYWORDS = listOf(
        "dramahot", "drama1", "zokoanime", "puterin", "putarin", "stream121"
    )

    private val dynamicHosts = ConcurrentHashMap.newKeySet<String>()

    fun isBlocked(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val low = host.lowercase(Locale.US)
        if (low in dynamicHosts) return true
        if (DPI_KEYWORDS.any { low.contains(it) }) return true
        return SEED_HOSTS.any { low == it || low.endsWith(".$it") }
    }

    fun markBlocked(host: String?) {
        if (!host.isNullOrBlank()) {
            dynamicHosts.add(host.lowercase(Locale.US))
        }
    }
}
