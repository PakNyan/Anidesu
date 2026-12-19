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

import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import java.util.Locale

object HianimesSeClient {
    private val STREAM_HOSTS = listOf(
        "https://vidtube.site/stream/mal/%d/%d/sub",
        "https://zokoanime.video/stream/mal/%d/%d/sub",
        "https://megaplay.buzz/stream/mal/%d/%d/sub?autostart=false&asi=0"
    )
    private val REST_MIRRORS = listOf("https://animehot.cc", "https://anitv.cfd")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val collected = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        if (anime.idMal > 0) {
            for (pattern in STREAM_HOSTS) {
                val url = String.format(Locale.US, pattern, anime.idMal, epNumber)
                if (url.contains("vidtube") || url.contains("zokoanime")) {
                    val label = if (url.contains("vidtube")) "VidPlay" else "Zoko"
                    ZokoAnimeParser.parseEmbedUrl(url, "https://hianimes.se/", label)?.let { src ->
                        val tagged = src.copy(tierLabel = "HiAnimes.se · $label (Direct MAL)")
                        if (primary == null) primary = tagged
                        collected.add(
                            StreamServerOption(
                                name = "HiAnimes.se · $label (Direct MAL)",
                                url = src.url,
                                quality = src.quality,
                                category = "sub",
                                headers = src.headers,
                                isHls = src.isHls
                            )
                        )
                    }
                } else if (primary == null) {
                    extractDataIdFromHtml(url)?.let { dataId ->
                        HiAnimeClient.extractMegaplaySource("https://megaplay.buzz/stream/s-2/$dataId/sub", url, "Megaplay")
                            ?.let { src ->
                                val tagged = src.copy(tierLabel = "HiAnimes.se (Megaplay)")
                                if (primary == null) primary = tagged
                                collected.add(
                                    StreamServerOption(
                                        name = "HiAnimes.se · Megaplay",
                                        url = src.url,
                                        quality = src.quality,
                                        category = "sub",
                                        headers = src.headers,
                                        isHls = src.isHls
                                    )
                                )
                            }
                    }
                }
            }
            primary?.let { return it.copy(alternateServers = collected.distinctBy { s -> s.url }) }
        }

        // REST API fallback (animehot.cc / anitv.cfd)
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val titles = anime.allSearchTitles()
        for (base in REST_MIRRORS) {
            for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
                runCatching {
                    val encoded = URLEncoder.encode(q, "UTF-8")
                    val req = Request.Builder()
                        .url("$base/api/search?keyword=$encoded")
                        .header("User-Agent", HttpClientProvider.USER_AGENT)
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful || resp.body == null) return@use
                        val arr = JSONArray(resp.body!!.string())
                        val cands = ArrayList<MatchCandidate>()
                        val candIds = ArrayList<String>()
                        for (j in 0 until arr.length()) {
                            val item = arr.optJSONObject(j) ?: continue
                            val itemId = item.optString("id", "")
                            val t = item.optString("title", "").ifBlank { item.optString("name", "") }
                            val eng = item.optString("english", "")
                            val romaji = item.optString("romaji", item.optString("jname", ""))
                            val fmt = item.optString("type", item.optString("format", ""))
                            val primary = t.ifBlank { eng.ifBlank { romaji } }
                            if (itemId.isNotBlank() && primary.isNotBlank()) {
                                cands.add(
                                    MatchCandidate(
                                        primaryTitle = primary,
                                        alternateTitles = listOfNotNull(eng.takeIf { it.isNotBlank() }, romaji.takeIf { it.isNotBlank() }),
                                        format = fmt
                                    )
                                )
                                candIds.add(itemId)
                            }
                        }
                        val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, cands, minScore = 0.55)
                        val matchedId = if (bestIdx >= 0) candIds[bestIdx] else ""
                        if (matchedId.isNotBlank()) {
                            val epReq = Request.Builder()
                                .url("$base/api/episodes/$matchedId")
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
                                            val restOpt = StreamServerOption(
                                                name = "REST Mirror ($base)",
                                                url = srcUrl,
                                                quality = "HD",
                                                category = "sub",
                                                headers = mapOf("Referer" to "$base/"),
                                                isHls = srcUrl.contains(".m3u8", true)
                                            )
                                            return StreamSource(
                                                url = srcUrl,
                                                isHls = srcUrl.contains(".m3u8", true),
                                                quality = "HD",
                                                serverName = "REST Mirror",
                                                headers = mapOf("Referer" to "$base/"),
                                                alternateServers = (listOf(restOpt) + collected).distinctBy { it.url },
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
