package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien streaming multi-mirror Hentai (WatchHentai, HentaiSea, Hentai.tv) dengan ekstraksi DooPlay/Base64/JWPlayer.
 */
object WatchHentaiClient {
    private val MIRRORS = listOf(
        "https://watchhentai.net" to "WatchHentai",
        "https://hentaisea.com" to "HentaiSea",
        "https://hentai.tv" to "Hentai.tv"
    )
    private val showUrlCache = ConcurrentHashMap<String, Pair<String, String>>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        if (!HttpClientProvider.isNetworkAvailable()) return null
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        showUrlCache[anime.slug]?.let { (mirrorLabel, cachedUrl) ->
            val base = HentaiMamaClient.extractOrigin(cachedUrl).ifBlank { MIRRORS.first().first }
            resolveFromMatchedUrl(client, base, mirrorLabel, cachedUrl, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for ((base, mirrorLabel) in MIRRORS) {
            val matchedUrl = findSeriesUrl(client, base, titles) ?: continue
            if (anime.slug.isNotBlank()) showUrlCache[anime.slug] = mirrorLabel to matchedUrl
            resolveFromMatchedUrl(client, base, mirrorLabel, matchedUrl, epNumber)?.let { return it }
        }
        return null
    }

    private fun findSeriesUrl(client: OkHttpClient, base: String, titles: List<String>): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(4)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val html = HentaiMamaClient.fetchHtml(client, "$base/?s=$encoded", "$base/") ?: continue
            matchSeriesUrlFromSearchHtml(html, base, titles)?.let { return it }
        }
        return null
    }

    fun matchSeriesUrlFromSearchHtml(html: String, base: String, titles: List<String>): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        val seen = HashSet<String>()

        doc.select(".result-item article, article.item, .listupd article, .bsx, .post-item, .film_list-wrap .flw-item, article")
            .forEach { card ->
                val anchor = card.selectFirst(".title a, h2 a, h3 a, .tt a, a[title], a[href]") ?: return@forEach
                val href = HentaiMamaClient.normalizeUrl(anchor.absUrl("href").ifBlank { anchor.attr("href") }, base)
                if (!href.startsWith("http") || !seen.add(href)) return@forEach

                val rawTitle = card.selectFirst(".title a, h2 a, h3 a, .tt")?.text()?.trim()
                    ?: anchor.attr("title").trim()
                    .ifBlank { card.selectFirst("img")?.attr("alt")?.trim().orEmpty() }
                    .ifBlank { anchor.text().trim() }
                val stripped = TitleMatcher.stripTrailingEpisodeSuffix(rawTitle)
                if (rawTitle.length >= 2) {
                    cands.add(
                        MatchCandidate(
                            primaryTitle = stripped.ifBlank { rawTitle },
                            alternateTitles = listOfNotNull(rawTitle.takeIf { it != stripped })
                        )
                    )
                    urls.add(href)
                }
            }

        val idx = TitleMatcher.findBestAnimeMatchIndex(
            TitleMatcher.buildCleanSearchQueries(titles),
            targetFormat = "",
            candidates = cands,
            minScore = 0.40
        )
        return if (idx >= 0) urls[idx] else null
    }

    private fun resolveFromMatchedUrl(
        client: OkHttpClient,
        base: String,
        mirrorLabel: String,
        matchedUrl: String,
        epNumber: Int
    ): StreamSource? {
        val isEpisodeLike = Regex("""(?i)(?:/episodes?/|-episode-\d+|-ep-\d+)""").containsMatchIn(matchedUrl)
        val epUrl = if (isEpisodeLike && epNumber == 1) {
            matchedUrl
        } else {
            val seriesHtml = HentaiMamaClient.fetchHtml(client, matchedUrl, "$base/") ?: return null
            findEpisodeUrlFromHtml(seriesHtml, matchedUrl, epNumber)
                ?: if (isEpisodeLike) matchedUrl else return null
        }

        val epHtml = HentaiMamaClient.fetchHtml(client, epUrl, matchedUrl) ?: return null
        val options = ArrayList<StreamServerOption>()
        val embedTargets = linkedSetOf<Pair<String, String>>()

        // 1) Langsung dari HTML halaman episode (<video>, jwplayer, iframe, Base64 mirror options)
        extractCandidatesFromEpisodeHtml(epHtml, epUrl, mirrorLabel, options, embedTargets)

        // 2) DooPlay AJAX player options
        val dooOptions = parseDooPlayPlayerOptions(epHtml)
        for ((label, post, nume, type) in dooOptions.take(4)) {
            val form = FormBody.Builder()
                .add("action", "doo_player_ajax")
                .add("post", post)
                .add("nume", nume)
                .add("type", type)
                .build()
            val req = Request.Builder()
                .url("$base/wp-admin/admin-ajax.php")
                .post(form)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", epUrl)
                .header("Origin", base)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            val rawResp = runCatching {
                client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull().orEmpty()
            if (rawResp.isBlank()) continue
            val embedUrl = runCatching { JSONObject(rawResp).optString("embed_url", "") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: Regex("""<iframe[^>]+src=['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
                    .find(rawResp)?.groupValues?.get(1).orEmpty()
            val normalized = HentaiMamaClient.normalizeUrl(embedUrl.replace("\\/", "/"), base)
            if (normalized.startsWith("http")) {
                embedTargets.add(label to normalized)
            }
        }

        // 3) Resolusi URL embed ke stream MP4/HLS
        for ((label, embedUrl) in embedTargets.take(5)) {
            if (embedUrl.contains(".m3u8", true) || embedUrl.contains(".mp4", true)) {
                options.add(
                    StreamServerOption(
                        name = "$mirrorLabel · $label",
                        url = embedUrl,
                        quality = HentaiMamaClient.inferQuality(embedUrl),
                        category = "sub",
                        headers = mapOf("Referer" to epUrl, "Origin" to base),
                        isHls = embedUrl.contains(".m3u8", true),
                        isWebEmbed = false
                    )
                )
                continue
            }
            val embedHtml = HentaiMamaClient.fetchHtml(client, embedUrl, epUrl) ?: continue
            val origin = HentaiMamaClient.extractOrigin(embedUrl).ifBlank { base }
            val hdrs = mapOf("Referer" to embedUrl, "Origin" to origin)
            HentaiMamaClient.extractPlayableUrlsFromEmbedHtml(embedHtml, origin).forEach { mediaUrl ->
                options.add(
                    StreamServerOption(
                        name = "$mirrorLabel · $label (${HentaiMamaClient.inferQuality(mediaUrl)})",
                        url = mediaUrl,
                        quality = HentaiMamaClient.inferQuality(mediaUrl),
                        category = "sub",
                        headers = hdrs,
                        isHls = mediaUrl.contains(".m3u8", true),
                        isWebEmbed = false
                    )
                )
            }
        }

        val sorted = options.distinctBy { it.url }.sortedByDescending {
            Regex("\\d+").find(it.quality)?.value?.toIntOrNull() ?: if (it.isHls) 720 else 480
        }
        val primary = sorted.firstOrNull() ?: return null
        return StreamSource(
            url = primary.url,
            isHls = primary.isHls,
            quality = primary.quality,
            serverName = primary.name,
            headers = primary.headers,
            alternateServers = sorted,
            tierLabel = primary.name,
            isWebEmbed = false
        )
    }

    fun findEpisodeUrlFromHtml(html: String, baseUrl: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html, baseUrl)
        val candidates = ArrayList<Pair<Int, String>>()
        val seen = HashSet<String>()
        doc.select(".episodios li a, .eplister li a, #episode_list a, .ep-list a, a[href*='episode'], a[href*='-ep-']")
            .forEach { a ->
                val href = HentaiMamaClient.normalizeUrl(a.absUrl("href").ifBlank { a.attr("href") }, baseUrl)
                if (!href.startsWith("http") || !seen.add(href)) return@forEach
                val text = a.text().trim()
                val num = Regex("""(?i)(?:episode|ep\.?)\s*0*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(?i)-(?:episode|ep)-0*(\d+)/?$""").find(href)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(?i)\b\d+x0*(\d+)\b""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                if (num == epNumber) return href
                candidates.add((num ?: (candidates.size + 1)) to href)
            }
        return candidates.sortedBy { it.first }.getOrNull(epNumber - 1)?.second
    }

    data class DooPlayOption(val label: String, val postId: String, val nume: String, val type: String)

    fun parseDooPlayPlayerOptions(html: String): List<DooPlayOption> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<DooPlayOption>()
        doc.select(".dooplay_player_option[data-post], li[data-post][data-nume]").forEachIndexed { idx, el ->
            val post = el.attr("data-post").trim()
            val nume = el.attr("data-nume").trim()
            val type = el.attr("data-type").trim().ifBlank { "tv" }
            val label = el.selectFirst(".title")?.text()?.trim()
                ?: el.text().trim().ifBlank { "Server ${idx + 1}" }
            if (post.isNotBlank() && nume.isNotBlank() && !nume.equals("trailer", true)) {
                out.add(DooPlayOption(label = label, postId = post, nume = nume, type = type))
            }
        }
        return out
    }

    fun extractCandidatesFromEpisodeHtml(
        epHtml: String,
        epUrl: String,
        mirrorLabel: String,
        options: MutableList<StreamServerOption>,
        embedTargets: MutableSet<Pair<String, String>>
    ) {
        val origin = HentaiMamaClient.extractOrigin(epUrl)
        HentaiMamaClient.extractPlayableUrlsFromEmbedHtml(epHtml, origin).forEach { mediaUrl ->
            options.add(
                StreamServerOption(
                    name = "$mirrorLabel · Direct (${HentaiMamaClient.inferQuality(mediaUrl)})",
                    url = mediaUrl,
                    quality = HentaiMamaClient.inferQuality(mediaUrl),
                    category = "sub",
                    headers = mapOf("Referer" to epUrl, "Origin" to origin),
                    isHls = mediaUrl.contains(".m3u8", true),
                    isWebEmbed = false
                )
            )
        }

        val doc = Jsoup.parse(epHtml, epUrl)
        doc.select("select.mirror option[value], .mirror a[data-em]").forEachIndexed { idx, el ->
            val rawB64 = el.attr("value").ifBlank { el.attr("data-em") }.trim()
            if (rawB64.length >= 8) {
                val decoded = runCatching {
                    String(Base64.decode(rawB64, Base64.DEFAULT), StandardCharsets.UTF_8)
                }.getOrDefault("")
                val src = Regex("""src=['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE).find(decoded)?.groupValues?.get(1)
                    ?: decoded.takeIf { it.startsWith("http") || it.startsWith("//") }.orEmpty()
                val full = HentaiMamaClient.normalizeUrl(src, epUrl)
                if (full.startsWith("http")) {
                    val label = el.text().trim().ifBlank { "Mirror ${idx + 1}" }
                    embedTargets.add(label to full)
                }
            }
        }

        doc.select("iframe[src], iframe[data-src]").forEachIndexed { idx, el ->
            val src = HentaiMamaClient.normalizeUrl(el.attr("src").ifBlank { el.attr("data-src") }, epUrl)
            if (src.startsWith("http")) {
                embedTargets.add("Player ${idx + 1}" to src)
            }
        }
    }
}
