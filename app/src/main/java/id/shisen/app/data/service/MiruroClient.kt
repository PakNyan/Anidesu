package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Klien Miruro Direct-AniList API yang akurat memetakan anime seri lawas & movie via AniList ID.
 */
object MiruroClient {
    private val MIRRORS = listOf("https://www.miruro.tv", "https://www.miruro.online", "https://www.miruro.to")
    private val SUB_PROVIDERS = listOf("zoro", "kiwi", "arc", "jet")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val aid = resolveAnilistId(anime)
        if (aid <= 0) return null

        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        for (base in MIRRORS) {
            val epsJson = fetchJson(client, "$base/api/episodes?anilistId=$aid", "$base/") ?: continue
            val epIds = extractEpisodeIdsByProvider(epsJson, epNumber)
            if (epIds.isEmpty()) continue

            val pool = Executors.newFixedThreadPool(minOf(4, epIds.size))
            try {
                val ecs = ExecutorCompletionService<StreamSource?>(pool)
                epIds.forEach { (prov, epId) ->
                    ecs.submit(Callable {
                        val srcUrl = "$base/api/sources?episodeId=${URLEncoder.encode(epId, "UTF-8")}&provider=${URLEncoder.encode(prov, "UTF-8")}&fetchType=m3u8"
                        val raw = fetchJson(client, srcUrl, "$base/") ?: return@Callable null
                        parseSourcesJson(raw, base, prov)
                    })
                }
                val collected = ArrayList<StreamServerOption>()
                var primary: StreamSource? = null
                val deadline = System.currentTimeMillis() + 3600L
                for (i in epIds.indices) {
                    val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(80L)
                    val fut = ecs.poll(rem, TimeUnit.MILLISECONDS) ?: break
                    val src = runCatching { fut.get() }.getOrNull() ?: continue
                    collected.addAll(src.alternateServers)
                    if (primary == null) primary = src
                    else if (primary.subtitles.isEmpty() && src.subtitles.isNotEmpty()) {
                        primary = primary.copy(subtitles = src.subtitles)
                    }
                }
                if (primary != null) {
                    return primary.copy(alternateServers = collected.distinctBy { it.url })
                }
            } finally {
                pool.shutdownNow()
            }
        }
        return null
    }

    internal fun extractEpisodeIdsByProvider(rawJson: String, epNumber: Int): List<Pair<String, String>> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(rawJson)
            val providersObj = root.optJSONObject("providers") ?: root
            val out = ArrayList<Pair<String, String>>()
            val keysToTry = SUB_PROVIDERS + providersObj.keys().asSequence().filter { it !in SUB_PROVIDERS }.toList()
            for (prov in keysToTry) {
                val provObj = providersObj.optJSONObject(prov) ?: continue
                val epsObj = provObj.optJSONObject("episodes")
                val arr = epsObj?.optJSONArray("sub") ?: provObj.optJSONArray("sub") ?: continue
                var chosenId = ""
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val num = item.optDouble("number", -1.0)
                    if (num.toInt() == epNumber && num - num.toInt() < 0.01) {
                        chosenId = item.optString("id", "").trim()
                        break
                    }
                }
                if (chosenId.isBlank() && epNumber == 1 && arr.length() == 1) {
                    chosenId = arr.optJSONObject(0)?.optString("id", "").orEmpty().trim()
                }
                if (chosenId.isNotBlank()) out.add(prov to chosenId)
            }
            out
        }.getOrElse { emptyList() }
    }

    internal fun parseSourcesJson(rawJson: String, base: String, provider: String): StreamSource? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val streams = obj.optJSONArray("streams") ?: obj.optJSONArray("sources") ?: return null
            val options = ArrayList<StreamServerOption>()
            val headers = mapOf("Referer" to "$base/", "Origin" to base)

            for (i in 0 until streams.length()) {
                val st = streams.optJSONObject(i) ?: continue
                val url = st.optString("url", st.optString("file", "")).trim()
                if (!url.startsWith("http")) continue
                val isHls = url.contains(".m3u8", true) || st.optString("type", "").contains("hls", true)
                val q = st.optString("quality", "").ifBlank { if (isHls) "HD" else "720p" }
                val label = "Miruro · ${provider.replaceFirstChar { it.uppercase(Locale.US) }}" +
                    (if (i > 0) " #${i + 1}" else "")
                options.add(
                    StreamServerOption(
                        name = label,
                        url = url,
                        quality = q,
                        category = "sub",
                        headers = headers,
                        isHls = isHls,
                        isWebEmbed = false
                    )
                )
            }
            val first = options.sortedByDescending { it.isHls }.firstOrNull() ?: return null
            val subs = parseSubtitles(obj.optJSONArray("subtitles") ?: obj.optJSONArray("tracks"))
            val intro = obj.optJSONObject("intro")
            val outro = obj.optJSONObject("outro")
            StreamSource(
                url = first.url,
                isHls = first.isHls,
                quality = first.quality,
                serverName = first.name,
                headers = headers,
                subtitles = subs,
                introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                alternateServers = options,
                tierLabel = first.name,
                isWebEmbed = false
            )
        }.getOrNull()
    }

    private fun parseSubtitles(arr: JSONArray?): List<SubtitleTrack> {
        val subs = ArrayList<SubtitleTrack>()
        if (arr == null) return subs
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val url = s.optString("url", s.optString("file", "")).trim()
            val label = s.optString("lang", s.optString("label", "")).trim()
            if (url.startsWith("http")) {
                subs.add(
                    SubtitleTrack(
                        url = url,
                        lang = when {
                            label.contains("indones", true) || label.equals("id", true) -> "id"
                            label.contains("eng", true) || label.equals("en", true) -> "en"
                            else -> label
                        },
                        label = label
                    )
                )
            }
        }
        return subs.distinctBy { it.url }
    }

    private fun resolveAnilistId(anime: Anime): Int {
        if (anime.anilistId > 0) return anime.anilistId
        if (anime.id > 0) return anime.id
        return anime.slug.substringAfterLast('-').toIntOrNull()?.takeIf { it > 0 } ?: 0
    }

    private fun fetchJson(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }
}
