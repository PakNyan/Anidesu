package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien Anime-Indo (Sub Indo HLS) dengan penemuan mirror dan ekstraksi embed/Blogger/HLS.
 */
object AnimeIndoClient {
    private val MIRRORS = listOf(
        "https://anime-indo.lol",
        "https://anime-indo.cc",
        "https://anime-indo.bz",
        "https://anime-indo.to"
    )
    private val showUrlCache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        val cachedAnimeUrl = showUrlCache[anime.slug]
        if (!cachedAnimeUrl.isNullOrBlank()) {
            val base = Regex("^(https?://[^/]+)").find(cachedAnimeUrl)?.groupValues?.get(1) ?: MIRRORS.first()
            resolveFromAnimeUrl(client, base, cachedAnimeUrl, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val animeUrl = findAnimeUrl(client, base, titles) ?: continue
            if (anime.slug.isNotBlank()) showUrlCache[anime.slug] = animeUrl
            resolveFromAnimeUrl(client, base, animeUrl, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromAnimeUrl(
        client: OkHttpClient,
        base: String,
        animeUrl: String,
        epNumber: Int
    ): StreamSource? {
        val animeHtml = fetchHtml(client, animeUrl, base) ?: return null
        val epUrl = findEpisodeUrlFromHtml(animeHtml, animeUrl, epNumber) ?: return null
        val epHtml = fetchHtml(client, epUrl, animeUrl) ?: return null
        val candidates = parseEpisodeServerCandidates(epHtml, epUrl)
        if (candidates.isEmpty()) return null

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for ((label, rawUrl) in candidates.take(5)) {
            val direct = extractPlayableUrl(client, rawUrl, epUrl) ?: continue
            val quality = inferQuality(label, direct)
            val isHls = direct.contains(".m3u8", true)
            val displayName = "Anime-Indo · $label"
            val hdrs = mapOf("Referer" to epUrl)
            options.add(
                StreamServerOption(
                    name = displayName,
                    url = direct,
                    quality = quality,
                    category = "id",
                    headers = hdrs,
                    isHls = isHls,
                    isWebEmbed = false
                )
            )
            if (primary == null) {
                primary = StreamSource(
                    url = direct,
                    isHls = isHls,
                    quality = quality,
                    serverName = displayName,
                    headers = hdrs,
                    tierLabel = displayName,
                    isWebEmbed = false
                )
            }
        }

        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findAnimeUrl(
        client: OkHttpClient,
        base: String,
        titles: List<String>
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val pathUrl = "$base/search/${URLEncoder.encode(q, "UTF-8").replace("+", "%20")}/"
            fetchHtml(client, pathUrl, base)?.let { html ->
                matchAnimeUrlFromSearchHtml(html, base, titles)?.let { return it }
            }

            val queryUrl = "$base/?s=${URLEncoder.encode(q, "UTF-8")}"
            fetchHtml(client, queryUrl, base)?.let { html ->
                matchAnimeUrlFromSearchHtml(html, base, titles)?.let { return it }
            }
        }
        return null
    }

    fun matchAnimeUrlFromSearchHtml(
        html: String,
        base: String,
        titles: List<String>
    ): String? {
        val doc = Jsoup.parse(html, base)
        val candTitles = ArrayList<String>()
        val candUrls = ArrayList<String>()

        val selectors = listOf(
            "table.otable td a",
            ".list-anime a",
            ".menu a[href*='/anime/']",
            "article a[href]",
            ".search-results li a"
        )
        val seenUrls = HashSet<String>()
        for (sel in selectors) {
            doc.select(sel).forEach { el ->
                val href = el.absUrl("href").trim()
                val title = el.selectFirst("h2, .title, strong")?.text()?.trim()
                    ?: el.attr("title").trim().ifBlank { el.text().trim() }
                if (href.startsWith("http") && title.length >= 2 && seenUrls.add(href) &&
                    !href.contains("/episode-", true)
                ) {
                    candTitles.add(title)
                    candUrls.add(href)
                }
            }
        }

        val bestIdx = TitleMatcher.findBestMatchIndex(titles, candTitles, minScore = 0.54)
        return if (bestIdx >= 0) candUrls[bestIdx] else null
    }

    fun findEpisodeUrlFromHtml(html: String, animeUrl: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html, animeUrl)
        val epLinks = doc.select(".ep a, .episodelist a, #episode_related a, .menu ul li a, ul.daftar li a")
        val fallbackList = ArrayList<Pair<Int, String>>()

        for (a in epLinks) {
            val href = a.absUrl("href").trim()
            if (!href.startsWith("http")) continue
            val text = a.text().trim()
            val num = Regex("""(?i)(?:episode|eps|ep)?\s*#?\s*0*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""-0*(\d+)/?$""").find(href)?.groupValues?.get(1)?.toIntOrNull()
            if (num == epNumber) return href
            fallbackList.add((num ?: (fallbackList.size + 1)) to href)
        }
        return fallbackList.sortedBy { it.first }.getOrNull(epNumber - 1)?.second
    }

    fun parseEpisodeServerCandidates(epHtml: String, epUrl: String): List<Pair<String, String>> {
        val doc = Jsoup.parse(epHtml, epUrl)
        val out = ArrayList<Pair<String, String>>()
        val seenUrls = HashSet<String>()

        fun addIfValid(label: String, raw: String) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return
            val full = when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("/") -> {
                    val origin = Regex("^(https?://[^/]+)").find(epUrl)?.groupValues?.get(1).orEmpty()
                    "$origin$trimmed"
                }
                else -> trimmed
            }
            if (full.startsWith("http") && seenUrls.add(full)) {
                out.add((label.ifBlank { "HLS Server" }) to full)
            }
        }

        // 1) .servers / .server-item / .b-link links carrying data-video or data-src
        doc.select(".servers a[data-video], .servers a[data-src], .b-link[data-video], .server-item[data-video], select.servers option")
            .forEach { el ->
                val url = el.attr("data-video")
                    .ifBlank { el.attr("data-src") }
                    .ifBlank { el.attr("value") }
                val label = el.text().trim().ifBlank { "Mirror" }
                addIfValid(label, url)
            }

        // 2) Direct active iframe / video source
        doc.select("iframe#embed, iframe.player-embed, .video-content iframe, .player-area iframe, iframe[src]")
            .forEachIndexed { idx, el ->
                val src = el.attr("src").ifBlank { el.attr("data-src") }
                addIfValid("Player ${idx + 1}", src)
            }

        doc.select("video source[src]").forEachIndexed { idx, el ->
            addIfValid("Direct ${idx + 1}", el.attr("src"))
        }

        return out
    }

    private fun extractPlayableUrl(
        client: OkHttpClient,
        urlOrEmbed: String,
        referer: String
    ): String? {
        if (urlOrEmbed.contains(".m3u8", true) || urlOrEmbed.contains(".mp4", true)) {
            return urlOrEmbed
        }
        val html = fetchHtml(client, urlOrEmbed, referer) ?: return null

        // Blogger VIDEO_CONFIG {"streams":[{"play_url":"https://...googlevideo.com/..."}]}
        if (html.contains("VIDEO_CONFIG", true) || urlOrEmbed.contains("blogger.com", true)) {
            Regex("""VIDEO_CONFIG\s*=\s*(\{.*?\})\s*;?""", RegexOption.DOT_MATCHES_ALL)
                .find(html)?.groupValues?.get(1)?.let { cfg ->
                    runCatching {
                        val streams = JSONObject(cfg).optJSONArray("streams")
                        if (streams != null && streams.length() > 0) {
                            var bestUrl = ""
                            var bestFormat = -1
                            for (i in 0 until streams.length()) {
                                val st = streams.optJSONObject(i) ?: continue
                                val playUrl = st.optString("play_url", "")
                                val fmt = st.optInt("format_id", 0)
                                if (playUrl.startsWith("http") && fmt >= bestFormat) {
                                    bestFormat = fmt
                                    bestUrl = playUrl
                                }
                            }
                            if (bestUrl.isNotBlank()) return bestUrl
                        }
                    }
                }
        }

        // Direct HLS / MP4 match in embed scripts
        Regex("""https?://[^\s"'<>]+?\.m3u8(?:\?[^\s"'<>]*)?""").find(html)?.value?.let {
            return it.replace("\\/", "/")
        }
        Regex("""https?://[^\s"'<>]+?\.mp4(?:\?[^\s"'<>]*)?""").find(html)?.value?.let {
            return it.replace("\\/", "/")
        }

        // Nested <video><source>
        val sourceAttr = Jsoup.parse(html).selectFirst("video source, source[src]")?.attr("src")
        if (!sourceAttr.isNullOrBlank() && sourceAttr.startsWith("http")) return sourceAttr

        return null
    }

    private fun inferQuality(label: String, url: String): String {
        val combined = "$label $url".lowercase(Locale.US)
        return when {
            combined.contains("1080") -> "1080p"
            combined.contains("720") -> "720p"
            combined.contains("480") -> "480p"
            combined.contains("360") -> "360p"
            else -> "HD"
        }
    }

    private fun fetchHtml(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
