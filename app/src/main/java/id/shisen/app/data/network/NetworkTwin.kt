package id.shisen.app.data.network

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

object NetworkTwin {
    private val METADATA_HOSTS = setOf(
        "graphql.anilist.co",
        "api.aniskip.com",
        "feed.animetosho.org",
        "rest.opensubtitles.org"
    )

    private val inFlight = ConcurrentHashMap<String, CompletableFuture<String?>>()

    fun isDedupHost(host: String?): Boolean {
        val low = host?.lowercase() ?: return false
        return low in METADATA_HOSTS
    }

    fun executeDedup(key: String, loader: () -> String?): String? {
        val existing = inFlight[key]
        if (existing != null) {
            return runCatching { existing.get() }.getOrNull()
        }
        val created = CompletableFuture<String?>()
        val prev = inFlight.putIfAbsent(key, created)
        if (prev != null) {
            return runCatching { prev.get() }.getOrNull()
        }
        return try {
            val res = loader()
            created.complete(res)
            res
        } catch (t: Throwable) {
            created.completeExceptionally(t)
            throw t
        } finally {
            inFlight.remove(key, created)
        }
    }
}
