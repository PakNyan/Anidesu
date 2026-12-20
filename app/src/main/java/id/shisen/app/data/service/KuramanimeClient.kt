package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien Kuramanime (Sub Indo Hardsub HLS/MP4) dengan koleksi seri lawas, OVA, dan movie.
 */
object KuramanimeClient {
    private val MIRRORS = listOf(
        "https://kuramanime.tel",
        "https://kuramanime.ink",
        "https://kuramanime.vip",
        "https://v6.kuramanime.run"
    )
    private val showUrlCache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        showUrlCache[anime.slug]?.let { cached ->
            val base = Regex("^(https?://[^/]+)").find(cached)?.groupValues?.get(1) ?: MIRRORS.first()
            resolveFromAnimeUrl(client, base, cached, anime, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val animeUrl = findAnimeUrl(client, base, anime, titles) ?: continue
            if (anime.slug.isNotBlank()) showUrlCache[anime.slug] = animeUrl
            resolveFromAnimeUrl(client, base, animeUrl, anime, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromAnimeUrl(
        client: OkHttpClient,
        base: String,
        animeUrl: String,
        anime: Anime,
        epNumber: Int
    ): StreamSource? {
        val animeHtml = fetchHtml(client, animeUrl, base) ?: return null
        val epUrl = findEpisodeUrlFromHtml(animeHtml, animeUrl, epNumber, anime.format.equals("MOVIE", true))
            ?: "$animeUrl/episode/$epNumber"
        val epHtml = fetchHtml(client, epUrl, animeUrl) ?: return null

        val rawSources = parseVideoAndEmbedCandidates(epHtml, epUrl)
        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for ((label, mediaOrEmbed) in rawSources.take(5)) {
            val direct = if (mediaOrEmbed.contains(".m3u8", true) || mediaOrEmbed.contains(".mp4", true)) {
                mediaOrEmbed
            } else {
                extractDirectFromEmbed(client, mediaOrEmbed, epUrl)
            } ?: continue

            val isHls = direct.contains(".m3u8", true)
            val quality = inferQuality(label, direct)
            val name = "Kuramanime · $label (Hardsub ID)"
            val hdrs = mapOf("Referer" to epUrl)
            options.add(
                StreamServerOption(
                    name = name,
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
                    serverName = name,
                    headers = hdrs,
                    tierLabel = name,
                    isWebEmbed = false
                )
            }
        }
        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findAnimeUrl(client: OkHttpClient, base: String, anime: Anime, titles: List<String>): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val enc = URLEncoder.encode(q, "UTF-8")
            val html = fetchHtml(client, "$base/anime?search=$enc&order_by=oldest", "$base/") ?: continue
            matchAnimeUrlFromSearchHtml(html, base, titles, anime.format)?.let { return it }
        }
        return null
    }

    internal fun matchAnimeUrlFromSearchHtml(
        html: String,
        base: String,
        titles: List<String>,
        format: String = ""
    ): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        for (item in doc.select(".product__item, #animeList .col-lg-4")) {
            val a = item.selectFirst(".product__item__text h5 a, a[href*='/anime/']") ?: continue
            val title = a.attr("title").ifBlank { a.text() }.trim()
            val href = a.absUrl("href").trim().ifBlank {
                val raw = a.attr("href").trim()
                if (raw.startsWith("/")) "$base$raw" else raw
            }
            val fmt = item.selectFirst(".product__item__text ul li, .ep")?.text().orEmpty()
            if (title.isNotBlank() && href.startsWith("http")) {
                cands.add(MatchCandidate(primaryTitle = title, format = fmt))
                urls.add(href)
            }
        }
        val idx = TitleMatcher.findBestAnimeMatchIndex(titles, format, cands, minScore = 0.52)
        return if (idx >= 0) urls[idx] else null
    }

    internal fun findEpisodeUrlFromHtml(
        html: String,
        animeUrl: String,
        epNumber: Int,
        isMovie: Boolean = false
    ): String? {
        val doc = Jsoup.parse(html, animeUrl)
        val links = doc.select("a.btn-danger[href*='/episode/'], #episodeLists a[href*='/episode/'], a[href*='/episode/']")
        if (links.isEmpty()) return null
        val exactRe = Regex("""/episode/0*$epNumber(?:/|$|\?)""")
        for (a in links) {
            val href = a.absUrl("href").trim().ifBlank { a.attr("href").trim() }
            if (href.startsWith("http") && exactRe.containsMatchIn(href)) return href
        }
        if (isMovie && links.size == 1) {
            return links.first()?.absUrl("href")?.takeIf { it.startsWith("http") }
        }
        return null
    }

    internal fun parseVideoAndEmbedCandidates(epHtml: String, epUrl: String): List<Pair<String, String>> {
        val doc = Jsoup.parse(epHtml, epUrl)
        val out = ArrayList<Pair<String, String>>()
        val seen = HashSet<String>()
        doc.select("video#player source[src], video source[src]").forEach { el ->
            val src = el.absUrl("src").trim().ifBlank { el.attr("src").trim() }
            val q = el.attr("size").takeIf { it.isNotBlank() }?.let { "${it}p" } ?: "HD"
            if (src.startsWith("http") && seen.add(src)) out.add("KuroStream $q" to src)
        }
        doc.select("#animeVideo iframe[src], .video-content iframe[src], iframe[src]").forEachIndexed { idx, el ->
            val src = el.absUrl("src").trim().ifBlank { el.attr("src").trim() }
            if (src.startsWith("http") && seen.add(src)) out.add("Mirror ${idx + 1}" to src)
        }
        Regex("""https?://[^\s"'<>]+\.m3u8(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
            .findAll(epHtml.replace("\\/", "/"))
            .forEach { mr ->
                val url = mr.value
                if (seen.add(url)) out.add("HLS Direct" to url)
            }
        return out
    }

    private fun extractDirectFromEmbed(client: OkHttpClient, embedUrl: String, referer: String): String? {
        val html = fetchHtml(client, embedUrl, referer) ?: return null
        val unescaped = html.replace("\\/", "/")
        Regex("""https?://[^\s"'<>]+\.m3u8(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE).find(unescaped)?.value?.let { return it }
        Regex("""https?://[^\s"'<>]+\.mp4(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE).find(unescaped)?.value?.let { return it }
        return Jsoup.parse(html, embedUrl).selectFirst("video source[src], source[src]")
            ?.absUrl("src")?.takeIf { it.startsWith("http") }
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
            client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }
}
