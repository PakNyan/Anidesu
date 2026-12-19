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
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien streaming HentaiMama (Uncensored / MP4 / HLS) beserta utilitas ekstraksi embed bersama.
 */
object HentaiMamaClient {
    private val MIRRORS = listOf("https://hentaimama.io", "https://hentaimama.com")
    private val seriesUrlCache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        if (!HttpClientProvider.isNetworkAvailable()) return null
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        val cachedSeries = seriesUrlCache[anime.slug]
        if (!cachedSeries.isNullOrBlank()) {
            val base = extractOrigin(cachedSeries).ifBlank { MIRRORS.first() }
            resolveFromMatchedUrl(client, base, cachedSeries, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val matchedUrl = findSeriesOrEpisodeUrl(client, base, titles) ?: continue
            if (anime.slug.isNotBlank()) seriesUrlCache[anime.slug] = matchedUrl
            resolveFromMatchedUrl(client, base, matchedUrl, epNumber)?.let { return it }
        }
        return null
    }

    private fun findSeriesOrEpisodeUrl(client: OkHttpClient, base: String, titles: List<String>): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(4)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val html = fetchHtml(client, "$base/?s=$encoded", "$base/") ?: continue
            matchSeriesUrlFromSearchHtml(html, base, titles)?.let { return it }
        }
        return null
    }

    fun matchSeriesUrlFromSearchHtml(html: String, base: String, titles: List<String>): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        val seen = HashSet<String>()

        doc.select(".result-item article, article.item, .search-page article, .items article, .movies-list .ml-item")
            .forEach { card ->
                val anchor = card.selectFirst(".title a, .data h3 a, h2 a, .thumbnail a, a[href]") ?: return@forEach
                val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }.trim()
                val fullHref = normalizeUrl(href, base)
                if (!fullHref.startsWith("http") || !seen.add(fullHref)) return@forEach

                val rawTitle = card.selectFirst(".title a, .data h3 a, h2 a")?.text()?.trim()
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
                    urls.add(fullHref)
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
        matchedUrl: String,
        epNumber: Int
    ): StreamSource? {
        val targetEpUrl = if (matchedUrl.contains("/episodes/", ignoreCase = true) && epNumber == 1) {
            matchedUrl
        } else {
            val seriesHtml = fetchHtml(client, matchedUrl, "$base/") ?: return null
            findEpisodeUrlFromHtml(seriesHtml, matchedUrl, epNumber)
                ?: if (matchedUrl.contains("/episodes/", ignoreCase = true)) matchedUrl else return null
        }

        val epHtml = fetchHtml(client, targetEpUrl, matchedUrl) ?: return null
        val options = ArrayList<StreamServerOption>()
        val embedTargets = linkedSetOf<Pair<String, String>>()

        // 1) AJAX get_player_content (umum di hentaimama.io)
        val ajaxTokens = parseAjaxPlayerTokens(epHtml)
        for ((idx, token) in ajaxTokens.take(4).withIndex()) {
            val body = FormBody.Builder()
                .add("action", "get_player_content")
                .add("a", token)
                .build()
            val req = Request.Builder()
                .url("$base/wp-admin/admin-ajax.php")
                .post(body)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", targetEpUrl)
                .header("Origin", base)
                .header("X-Requested-With", "XMLHttpRequest")
                .build()
            val ajaxResp = runCatching {
                client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull().orEmpty()
            if (ajaxResp.isNotBlank()) {
                extractDirectAndEmbedsFromSnippet(ajaxResp, base, "Mirror ${idx + 1}", options, embedTargets, targetEpUrl)
            }
        }

        // 2) Iframe / video langsung pada halaman episode
        extractDirectAndEmbedsFromSnippet(epHtml, base, "Main", options, embedTargets, targetEpUrl)

        // 3) Buka halaman embed (new2.php / player) untuk mengekstrak MP4/HLS langsung
        for ((label, embedUrl) in embedTargets.take(5)) {
            val embedHtml = fetchHtml(client, embedUrl, targetEpUrl) ?: continue
            val origin = extractOrigin(embedUrl).ifBlank { base }
            val hdrs = mapOf("Referer" to embedUrl, "Origin" to origin)
            extractPlayableUrlsFromEmbedHtml(embedHtml, origin).forEach { mediaUrl ->
                options.add(
                    StreamServerOption(
                        name = "HentaiMama · $label (${inferQuality(mediaUrl)})",
                        url = mediaUrl,
                        quality = inferQuality(mediaUrl),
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
        doc.select(".episodios li a, #seasons .episodios a, article.episodes a, .eplister a, a[href*='/episodes/']")
            .forEach { a ->
                val href = normalizeUrl(a.absUrl("href").ifBlank { a.attr("href") }, baseUrl)
                if (!href.startsWith("http") || !seen.add(href)) return@forEach
                val text = a.text().trim()
                val num = Regex("""(?i)(?:episode|ep\.?)\s*0*(\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(?i)-episode-0*(\d+)/?$""").find(href)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(?i)\b\d+x0*(\d+)\b""").find(text)?.groupValues?.get(1)?.toIntOrNull()
                if (num == epNumber) return href
                candidates.add((num ?: (candidates.size + 1)) to href)
            }
        return candidates.sortedBy { it.first }.getOrNull(epNumber - 1)?.second
    }

    fun parseAjaxPlayerTokens(html: String): List<String> {
        val tokens = linkedSetOf<String>()
        Regex("""action\s*[:=]\s*['"]get_player_content['"][^}]{0,180}?['"]?a['"]?\s*[:=]\s*['"]([A-Za-z0-9+/=_-]{6,})['"]""")
            .findAll(html)
            .forEach { tokens.add(it.groupValues[1]) }
        Regex("""data-(?:a|token|c|post)=['"]([A-Za-z0-9+/=_-]{6,})['"]""")
            .findAll(html)
            .forEach { tokens.add(it.groupValues[1]) }
        return tokens.toList()
    }

    private fun extractDirectAndEmbedsFromSnippet(
        htmlOrJson: String,
        base: String,
        labelPrefix: String,
        options: MutableList<StreamServerOption>,
        embedTargets: MutableSet<Pair<String, String>>,
        referer: String
    ) {
        val normalized = runCatching {
            val trimmed = htmlOrJson.trim()
            if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                obj.optString("embed_url", obj.optString("content", obj.optString("html", htmlOrJson)))
            } else htmlOrJson
        }.getOrDefault(htmlOrJson).replace("\\/", "/")

        extractPlayableUrlsFromEmbedHtml(normalized, base).forEach { mediaUrl ->
            options.add(
                StreamServerOption(
                    name = "HentaiMama · $labelPrefix (${inferQuality(mediaUrl)})",
                    url = mediaUrl,
                    quality = inferQuality(mediaUrl),
                    category = "sub",
                    headers = mapOf("Referer" to referer, "Origin" to extractOrigin(base).ifBlank { base }),
                    isHls = mediaUrl.contains(".m3u8", true),
                    isWebEmbed = false
                )
            )
        }

        val doc = Jsoup.parse(normalized, base)
        doc.select("iframe[src], iframe[data-src]").forEachIndexed { idx, el ->
            val src = normalizeUrl(el.attr("src").ifBlank { el.attr("data-src") }, base)
            if (src.startsWith("http") && !isAdOrTrackerUrl(src)) {
                embedTargets.add("$labelPrefix ${idx + 1}".trim() to src)
            }
        }
    }

    fun extractPlayableUrlsFromEmbedHtml(html: String, baseOrigin: String): List<String> {
        val sources = linkedSetOf<String>()
        val searchSpace = buildString {
            append(html)
            unpackPackerJs(html)?.let { append('\n').append(it) }
        }.replace("\\/", "/")

        val doc = Jsoup.parse(searchSpace, baseOrigin)
        doc.select("video source[src], video[src]").forEach { el ->
            val src = normalizeUrl(el.attr("src"), baseOrigin)
            if (src.startsWith("http") && (src.contains(".mp4", true) || src.contains(".m3u8", true))) {
                sources.add(src)
            }
        }

        Regex("""(?i)(?:file|src|url)\s*[:=]\s*['"]((?:https?:)?//[^'"\s<>]+?\.(?:m3u8|mp4)(?:\?[^'"\s<>]*)?)['"]""")
            .findAll(searchSpace)
            .forEach { m ->
                val full = normalizeUrl(m.groupValues[1], baseOrigin)
                if (full.startsWith("http")) sources.add(full)
            }

        Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")
            .findAll(searchSpace)
            .forEach { m ->
                val url = m.value
                if (!isAdOrTrackerUrl(url)) sources.add(url)
            }

        val filtered = sources.filterNot {
            val l = it.lowercase(Locale.US)
            l.contains("preview") || l.contains("thumb") || l.contains("trailer") || l.contains("/ads/")
        }
        return if (filtered.isNotEmpty()) filtered else sources.toList()
    }

    fun unpackPackerJs(html: String): String? {
        val m = Regex(
            """eval\(function\(p,a,c,k,e,[dr]\)\{.*?return\s+p\}\('(.*?)',\s*(\d+),\s*(\d+),\s*'(.*?)'\.split\('\|'\)""",
            RegexOption.DOT_MATCHES_ALL
        ).find(html) ?: return null
        val payload = m.groupValues[1].replace("\\'", "'")
        val radix = m.groupValues[2].toIntOrNull()?.coerceIn(2, 36) ?: return null
        val count = m.groupValues[3].toIntOrNull() ?: return null
        val symtab = m.groupValues[4].split('|')

        fun encodeBase(n: Int): String {
            return if (n < radix) {
                val rem = n % radix
                if (rem > 35) (rem + 29).toChar().toString() else rem.toString(36)
            } else {
                encodeBase(n / radix) + encodeBase(n % radix)
            }
        }

        val dict = HashMap<String, String>(count)
        for (i in 0 until minOf(count, symtab.size)) {
            val key = encodeBase(i)
            val word = symtab[i].ifEmpty { key }
            dict[key] = word
        }
        return Regex("""\b\w+\b""").replace(payload) { mr ->
            dict[mr.value] ?: mr.value
        }
    }

    internal fun fetchHtml(client: OkHttpClient, url: String, referer: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", referer)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    internal fun normalizeUrl(raw: String, base: String): String {
        val t = raw.trim()
        if (t.isBlank()) return ""
        val origin = extractOrigin(base)
        return when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> t
            t.startsWith("//") -> "https:$t"
            t.startsWith("/") && origin.isNotBlank() -> "$origin$t"
            else -> t
        }
    }

    internal fun extractOrigin(url: String): String =
        Regex("""^(https?://[^/]+)""").find(url.trim())?.groupValues?.get(1).orEmpty()

    internal fun inferQuality(url: String): String {
        val h = Regex("""(\d{3,4})p""").find(url)?.groupValues?.get(1)
        return when {
            !h.isNullOrBlank() -> "${h}p"
            url.contains(".m3u8", true) -> "HLS"
            else -> "HD"
        }
    }

    private fun isAdOrTrackerUrl(url: String): Boolean {
        val l = url.lowercase(Locale.US)
        return l.contains("doubleclick") || l.contains("googlesyndication") ||
            l.contains("popads") || l.contains("exoclick") || l.contains("juicyads") ||
            l.contains("trafficjunky") || l.contains("recaptcha")
    }
}
