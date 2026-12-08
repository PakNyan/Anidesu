package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object HianimesSeClient {
    private val STREAM_HOSTS = listOf(
        "https://megaplay.buzz/stream/mal/%d/%d/sub?autostart=false&asi=0",
        "https://zokoanime.video/stream/mal/%d/%d/sub"
    )
    private val REST_MIRRORS = listOf("https://animehot.cc", "https://anitv.cfd")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        if (anime.idMal > 0) {
            for (pattern in STREAM_HOSTS) {
                val url = String.format(java.util.Locale.US, pattern, anime.idMal, epNumber)
                if (url.contains("zokoanime")) {
                    ZokoAnimeParser.parseEmbedUrl(url, "https://hianimes.se/")?.let {
                        return it.copy(tierLabel = "HiAnimes.se (Zoko)")
                    }
                } else {
                    extractDataIdFromHtml(url)?.let { dataId ->
                        HiAnimeClient.extractMegaplaySource("https://megaplay.buzz/stream/s-2/$dataId/sub", url, "Megaplay")
                            ?.let { return it.copy(tierLabel = "HiAnimes.se (Megaplay)") }
                    }
                }
            }
        }

        // REST API fallback (animehot.cc / anitv.cfd)
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        for (base in REST_MIRRORS) {
            for (q in anime.allSearchTitles().take(2)) {
                runCatching {
                    val encoded = URLEncoder.encode(q, "UTF-8")
                    val req = Request.Builder()
                        .url("$base/api/search?keyword=$encoded")
                        .header("User-Agent", HttpClientProvider.USER_AGENT)
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful || resp.body == null) return@use
                        val arr = JSONArray(resp.body!!.string())
                        val firstId = arr.optJSONObject(0)?.optString("id", "").orEmpty()
                        if (firstId.isNotBlank()) {
                            val epReq = Request.Builder()
                                .url("$base/api/episodes/$firstId")
                                .header("User-Agent", HttpClientProvider.USER_AGENT)
                                .build()
                            client.newCall(epReq).execute().use { epResp ->
                                if (!epResp.isSuccessful || epResp.body == null) return@use
                                val epArr = JSONArray(epResp.body!!.string())
                                for (i in 0 until epArr.length()) {
                                    val epObj = epArr.optJSONObject(i) ?: continue
                                    if (epObj.optInt("number", -1) == epNumber) {
                                        val srcUrl = epObj.optString("streamUrl", "")
                                        if (srcUrl.isNotBlank()) {
                                            return StreamSource(
                                                url = srcUrl,
                                                isHls = srcUrl.contains(".m3u8", true),
                                                quality = "HD",
                                                serverName = "REST Mirror",
                                                headers = mapOf("Referer" to "$base/"),
                                                tierLabel = "HiAnimes.se REST"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractDataIdFromHtml(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "https://hianimes.se/")
                .build()
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return null
                val html = resp.body!!.string()
                val doc = Jsoup.parse(html)
                doc.selectFirst("[data-id]")?.attr("data-id")?.takeIf { it.isNotBlank() }
                    ?: Regex("data-id=[\"']([^\"']+)[\"']").find(html)?.groupValues?.get(1)
            }
        }.getOrNull()
    }
}
