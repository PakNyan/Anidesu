package id.shisen.app.data.db

import android.content.Context
import id.shisen.app.data.model.Anime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

object FeedCache {
    private val memCache = ConcurrentHashMap<String, CacheSlot>()
    private const val DEFAULT_TTL_MS = 10 * 60 * 1000L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private data class CacheSlot(val data: List<Anime>, val expiresAt: Long)

    suspend fun get(context: Context, key: String): List<Anime>? {
        val mem = memCache[key]
        if (mem != null && mem.expiresAt > System.currentTimeMillis()) {
            return mem.data
        }
        return withContext(Dispatchers.IO) {
            val raw = AnidesuRepository.getInstance(context).getCache("feed_$key")
                ?: return@withContext null
            try {
                val decoded = json.decodeFromString<List<Anime>>(raw)
                memCache[key] = CacheSlot(decoded, System.currentTimeMillis() + DEFAULT_TTL_MS)
                decoded
            } catch (_: Throwable) {
                null
            }
        }
    }

    suspend fun getStale(context: Context, key: String): List<Anime>? {
        memCache[key]?.data?.takeIf { it.isNotEmpty() }?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val raw = AnidesuRepository.getInstance(context).getCacheStale("feed_$key")
                    ?: return@withContext null
                json.decodeFromString<List<Anime>>(raw)
            }.getOrNull()
        }
    }

    suspend fun put(context: Context, key: String, items: List<Anime>, ttlMs: Long = DEFAULT_TTL_MS) {
        if (items.isEmpty()) return
        memCache[key] = CacheSlot(items, System.currentTimeMillis() + ttlMs)
        withContext(Dispatchers.IO) {
            try {
                val encoded = json.encodeToString(items)
                AnidesuRepository.getInstance(context).setCache("feed_$key", encoded, ttlMs)
            } catch (_: Throwable) {
            }
        }
    }

    fun clearMemory() {
        memCache.clear()
    }
}
