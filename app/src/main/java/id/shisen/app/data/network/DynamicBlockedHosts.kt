package id.shisen.app.data.network

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object DynamicBlockedHosts {
    private val SEED_HOSTS = setOf(
        "otakudesu.best", "ww2.otakudesu.biz", "otakudesu.cloud", "otakudesu.cam",
        "hianime.to", "hianimez.to", "hianime.sx", "hianimes.se",
        "megacloud.blog", "megacloud.tv", "rapid-cloud.co",
        "anichan.moe", "kuramanime.tel", "samehadaku.care"
    )

    private val dynamicHosts = ConcurrentHashMap.newKeySet<String>()

    fun isBlocked(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val low = host.lowercase(Locale.US)
        if (low in dynamicHosts) return true
        return SEED_HOSTS.any { low == it || low.endsWith(".$it") }
    }

    fun markBlocked(host: String?) {
        if (!host.isNullOrBlank()) {
            dynamicHosts.add(host.lowercase(Locale.US))
        }
    }
}
