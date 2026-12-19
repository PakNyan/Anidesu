package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien Samehadaku (Sub Indo HLS/MP4) dengan pencarian mirror WordPress dan ekstraksi player_ajax.
 */
object SamehadakuClient {
    private val MIRRORS = listOf(
        "https://samehadaku.email",
        "https://samehadaku.now",
        "https://samehadaku.care",
        "https://samehadaku.mba"
    )
    private val showUrlCache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        showUrlCache[anime.slug]?.let { cachedUrl ->
            val base = Regex("^(https?://[^/]+)").find(cachedUrl)?.groupValues?.get(1) ?: MIRRORS.first()
            resolveFromAnimeUrl(client, base, cachedUrl, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val animeUrl = findAnimeUrl(client, base, titles, anime.format) ?: continue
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
        val epUrl = findEpisodeUrlFromHtml(animeHtml, base, epNumber) ?: return null
        val epHtml = fetchHtml(client, epUrl, animeUrl) ?: return null

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        val ajaxButtons = parsePlayerOptionButtons(epHtml)
        for ((label, postId, nume, type) in ajaxButtons.take(5)) {
            val embedOrMedia = fetchPlayerAjax(client, base, epUrl, postId, nume, type) ?: continue
            val direct = resolvePlayableFromIframeOrUrl(client, embedOrMedia, epUrl) ?: continue
            val quality = inferQuality(label, direct)
            val isHls = direct.contains(".m3u8", true)
            val displayName = "Samehadaku · $label"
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

        if (primary == null) {
            val doc = Jsoup.parse(epHtml, base)
            val iframeSrc = doc.selectFirst("#player_embed iframe, .player-embed iframe, iframe[src]")?.attr("src")?.trim().orEmpty()
            if (iframeSrc.startsWith("http")) {
                resolvePlayableFromIframeOrUrl(client, iframeSrc, epUrl)?.let { direct ->
                    val isHls = direct.contains(".m3u8", true)
                    val opt = StreamServerOption(
                        name = "Samehadaku · Direct",
                        url = direct,
                        quality = inferQuality("", direct),
                        category = "id",
                        headers = mapOf("Referer" to epUrl),
                        isHls = isHls,
                        isWebEmbed = false
                    )
                    options.add(opt)
                    primary = StreamSource(
                        url = direct,
                        isHls = isHls,
                        quality = opt.quality,
                        serverName = opt.name,
                        headers = opt.headers,
                        tierLabel = opt.name,
                        isWebEmbed = false
                    )
                }
            }
        }

        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findAnimeUrl(
        client: OkHttpClient,
        base: String,
        titles: List<String>,
        format: String
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val html = fetchHtml(client, "$base/?s=$encoded", base) ?: continue
            matchAnimeUrlFromSearchHtml(html, base, titles, format)?.let { return it }
        }
        return null
    }

    private fun fetchPlayerAjax(
        client: OkHttpClient,
        base: String,
        referer: String,
        postId: String,
        nume: String,
        type: String
    ): String? {
        return runCatching {
            val body = FormBody.Builder()
                .add("action", "player_ajax")
                .add("post", postId)
                .add("nume", nume)
                .add("type", type)
                .build()
            val req = Request.Builder()
                .url("$base/wp-admin/admin-ajax.php")
                .post(body)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                val raw = resp.body!!.string()
                val iframe = Jsoup.parse(raw, base).selectFirst("iframe[src]")?.attr("src")?.trim()
                if (!iframe.isNullOrBlank()) return@use iframe
                Regex("""https?://[^"'\s<>]+\.(?:m3u8|mp4)[^"'\s<>]*""", RegexOption.IGNORE_CASE)
                    .find(raw.replace("\\/", "/"))?.value
            }
        }.getOrNull()
    }

    private fun resolvePlayableFromIframeOrUrl(
        client: OkHttpClient,
        rawUrl: String,
        referer: String
    ): String? {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http")) return null
        if (clean.contains(".m3u8", true) || clean.contains(".mp4", true) || clean.contains("videoplayback", true)) {
            return clean
        }
        val html = fetchHtml(client, clean, referer) ?: return null
        val unescaped = html.replace("\\/", "/")
        Regex("""["'](https?://[^"'\s<>]+\.m3u8[^"'\s<>]*)["']""", RegexOption.IGNORE_CASE)
            .find(unescaped)?.groupValues?.get(1)?.let { return it }
        Regex("""["'](https?://[^"'\s<>]+\.mp4[^"'\s<>]*)["']""", RegexOption.IGNORE_CASE)
            .find(unescaped)?.groupValues?.get(1)?.let { return it }
        return Jsoup.parse(html, clean).selectFirst("video source[src], source[src]")
            ?.attr("abs:src")
            ?.takeIf { it.startsWith("http") }
    }

    private fun fetchHtml(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) null else resp.body!!.string()
            }
        }.getOrNull()
    }

    internal data class AjaxPlayerOption(
        val label: String,
        val postId: String,
        val nume: String,
        val type: String
    )

    internal fun matchAnimeUrlFromSearchHtml(
        html: String,
        base: String,
        titles: List<String>,
        format: String = ""
    ): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        for (a in doc.select(".animpost a[href*='/anime/'], article.animpost a[href], .relat a[href*='/anime/']")) {
            val href = a.attr("abs:href").trim()
            val title = a.attr("title").ifBlank { a.selectFirst(".title, h2, .entry-title")?.text().orEmpty() }.ifBlank { a.text() }.trim()
            if (href.startsWith("http") && title.isNotBlank() && href !in urls) {
                cands.add(MatchCandidate(primaryTitle = title))
                urls.add(href)
            }
        }
        if (cands.isEmpty()) return null
        val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, format, cands, minScore = 0.52)
        return if (bestIdx >= 0) urls[bestIdx] else null
    }

    internal fun findEpisodeUrlFromHtml(html: String, base: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html, base)
        val exactRe = Regex("""(?:episode[-_\s]*|ep[-_\s]*)$epNumber(?:$|[^0-9])""", RegexOption.IGNORE_CASE)
        for (a in doc.select(".lstepsiode a[href], .eps a[href], ul li a[href*='episode']")) {
            val href = a.attr("abs:href").trim()
            val txt = a.text().trim()
            if (href.startsWith("http") && (exactRe.containsMatchIn(href) || exactRe.containsMatchIn(txt))) {
                return href
            }
        }
        return null
    }

    internal fun parsePlayerOptionButtons(html: String): List<AjaxPlayerOption> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<AjaxPlayerOption>()
        for (el in doc.select(".east_player_option[data-post]")) {
            val post = el.attr("data-post").trim()
            val nume = el.attr("data-nume").trim()
            val type = el.attr("data-type").trim().ifBlank { "schtml" }
            val label = el.text().trim().ifBlank { "Mirror $nume" }
            if (post.isNotBlank() && nume.isNotBlank()) {
                out.add(AjaxPlayerOption(label, post, nume, type))
            }
        }
        return out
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
}
