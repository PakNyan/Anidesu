package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Helper bersama untuk pencarian katalog, ekstraksi embed/HLS/Blogger, dan resolver mirror Zoro/WordPress.
 */
internal object StreamScraperHelper {
    private val M3U8_RE = Regex("""https?://[^\s"'<>\\]+?\.m3u8(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
    private val MP4_RE = Regex("""https?://[^\s"'<>\\]+?\.mp4(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
    private val VIDEO_CFG_RE = Regex("""VIDEO_CONFIG\s*=\s*(\{.*?\})\s*(?:;|</script>|\r?\n|$)""", RegexOption.DOT_MATCHES_ALL)
    private val BASE64_OPT_RE = Regex("""^[A-Za-z0-9+/=]{24,}$""")
    private val IFRAME_SRC_RE = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ORIGIN_RE = Regex("""^(https?://[^/]+)""")
    private val EP_NUM_RE = Regex("""(?i)(?:episode|eps|ep|#)\s*0*(\d+)""")
    private val SLUG_NUM_RE = Regex("""(?:episode|ep|-|/)0*(\d+)/?(?:\?.*)?$""", RegexOption.IGNORE_CASE)

    fun newClient(): OkHttpClient = HttpClientProvider.getClient().newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    fun originOf(url: String, fallback: String): String =
        ORIGIN_RE.find(url)?.groupValues?.get(1) ?: fallback.trimEnd('/')

    fun fetchText(
        client: OkHttpClient,
        url: String,
        referer: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .apply {
                    extraHeaders.forEach { (k, v) -> header(k, v) }
                }
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    fun resolveAnilistId(anime: Anime): Int {
        if (anime.anilistId > 0) return anime.anilistId
        if (anime.id > 0) return anime.id
        return anime.slug.substringAfterLast('-').toIntOrNull()?.takeIf { it > 0 } ?: 0
    }

    fun resolveMalId(anime: Anime): Int {
        if (anime.idMal > 0) return anime.idMal
        val aid = resolveAnilistId(anime)
        if (aid <= 0 && anime.displayTitle().isBlank()) return 0
        return runCatching {
            val (detailed, _) = AniListClient.fetchRelationsAndDetails(
                anilistId = aid,
                fallbackTitle = anime.displayTitle(),
                preferredFormat = anime.format.takeIf { aid <= 0 && it.isNotBlank() }
            )
            detailed?.idMal ?: 0
        }.getOrDefault(0)
    }

    fun normalizeUrl(raw: String, pageUrl: String): String {
        val t = raw.trim().replace("\\/", "/")
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.startsWith("//") -> "https:$t"
            t.startsWith("/") -> originOf(pageUrl, pageUrl) + t
            else -> t
        }
    }

    fun decodeBase64IframeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!BASE64_OPT_RE.matches(trimmed)) return null
        return runCatching {
            val decoded = String(Base64.decode(trimmed, Base64.DEFAULT), StandardCharsets.UTF_8)
            IFRAME_SRC_RE.find(decoded)?.groupValues?.get(1)?.trim()
                ?: M3U8_RE.find(decoded)?.value
                ?: MP4_RE.find(decoded)?.value
        }.getOrNull()
    }

    fun extractPlayableFromHtml(html: String): String? {
        val normalized = html.replace("\\/", "/")
        if (normalized.contains("VIDEO_CONFIG", true)) {
            VIDEO_CFG_RE.find(normalized)?.groupValues?.get(1)?.let { cfg ->
                runCatching {
                    val streams = JSONObject(cfg).optJSONArray("streams")
                    if (streams != null) {
                        var bestUrl = ""
                        var bestFmt = -1
                        for (i in 0 until streams.length()) {
                            val st = streams.optJSONObject(i) ?: continue
                            val playUrl = st.optString("play_url", "")
                            val fmt = st.optInt("format_id", 0)
                            if (playUrl.startsWith("http") && fmt >= bestFmt) {
                                bestFmt = fmt
                                bestUrl = playUrl
                            }
                        }
                        if (bestUrl.isNotBlank()) return bestUrl
                    }
                }
            }
        }
        M3U8_RE.find(normalized)?.value?.let { return it }
        MP4_RE.find(normalized)?.value?.takeIf { !it.contains("preview", true) && !it.contains("trailer", true) }?.let { return it }
        return null
    }

    fun extractDirectFromEmbed(client: OkHttpClient, urlOrEmbed: String, referer: String): String? {
        val clean = normalizeUrl(urlOrEmbed, referer)
        if (!clean.startsWith("http")) return null
        if (clean.contains(".m3u8", true) || clean.contains(".mp4", true)) return clean
        ZokoAnimeParser.parseEmbedUrl(clean, referer)?.let { if (it.url.startsWith("http")) return it.url }
        val html = fetchText(client, clean, referer) ?: return null
        return extractPlayableFromHtml(html)
    }

    fun inferQuality(label: String, url: String): String {
        val combined = "$label $url".lowercase(Locale.US)
        return when {
            combined.contains("1080") -> "1080p"
            combined.contains("720") -> "720p"
            combined.contains("480") -> "480p"
            combined.contains("360") -> "360p"
            combined.contains(".m3u8") -> "HD"
            else -> "720p"
        }
    }

    fun parseSubtitles(arr: JSONArray?): List<SubtitleTrack> {
        val subs = ArrayList<SubtitleTrack>()
        if (arr == null) return subs
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val url = s.optString("url", s.optString("file", s.optString("src", ""))).trim()
            val label = s.optString("label", s.optString("lang", "")).trim()
            if (url.startsWith("http")) {
                subs.add(
                    SubtitleTrack(
                        url = url,
                        lang = when {
                            label.contains("indones", true) || label.equals("id", true) -> "id"
                            label.contains("eng", true) || label.equals("en", true) -> "en"
                            else -> label
                        },
                        label = label,
                        isDefault = s.optBoolean("default", false)
                    )
                )
            }
        }
        return subs.distinctBy { it.url }
    }

    fun parseServerCandidates(epHtml: String, epUrl: String): List<Pair<String, String>> {
        val doc = Jsoup.parse(epHtml, epUrl)
        val out = ArrayList<Pair<String, String>>()
        val seen = HashSet<String>()

        fun addCandidate(label: String, raw: String) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return
            val decoded = decodeBase64IframeUrl(trimmed) ?: trimmed
            val full = normalizeUrl(decoded, epUrl)
            if (full.startsWith("http") && seen.add(full)) {
                out.add(label.ifBlank { "HLS Mirror" } to full)
            }
        }

        doc.select(
            "select.mirror option, select.servers option, .mirror option, .servers a[data-video], .servers a[data-src], " +
                ".server-item[data-video], .east_player_option[data-post], .b-link[data-video], " +
                ".player-list a[data-video], .player-list a[data-src], li[data-video], a[data-embed]"
        ).forEach { el ->
            val raw = el.attr("data-video")
                .ifBlank { el.attr("data-src") }
                .ifBlank { el.attr("data-embed") }
                .ifBlank { el.attr("value") }
            addCandidate(el.text().trim(), raw)
        }

        doc.select(".video-content iframe, .player-embed iframe, .player-area iframe, #pembed iframe, iframe[src]")
            .forEachIndexed { idx, el ->
                val src = el.attr("src").ifBlank { el.attr("data-src") }
                if (!src.contains("ads", true) && !src.contains("facebook", true)) {
                    addCandidate("Player ${idx + 1}", src)
                }
            }

        doc.select("video source[src]").forEachIndexed { idx, el ->
            addCandidate("Direct ${idx + 1}", el.attr("src"))
        }

        if (out.isEmpty()) {
            extractPlayableFromHtml(epHtml)?.let { addCandidate("HLS Direct", it) }
        }
        return out
    }

    fun findEpisodeUrlFromHtml(html: String, animeUrl: String, epNumber: Int, isMovie: Boolean): String? {
        val doc = Jsoup.parse(html, animeUrl)
        val links = doc.select(
            ".episodelist a, .eplister a, .ep a, #episode_related a, .epcheck a, .lstepsiode a, " +
                ".menu ul li a, ul.daftar li a, .episodes-list a, a[href*='episode']"
        )
        val fallback = ArrayList<Pair<Int, String>>()
        for (a in links) {
            val href = a.absUrl("href").trim()
            if (!href.startsWith("http") || href == animeUrl) continue
            val text = a.text().trim()
            val num = EP_NUM_RE.find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?: SLUG_NUM_RE.find(href)?.groupValues?.get(1)?.toIntOrNull()
            if (num == epNumber) return href
            if (num != null) fallback.add(num to href)
        }
        if (isMovie && epNumber == 1) {
            return fallback.minByOrNull { it.first }?.second ?: animeUrl
        }
        return fallback.sortedBy { it.first }.getOrNull(epNumber - 1)?.second
    }

    fun matchAnimeUrlFromSearchHtml(
        html: String,
        base: String,
        titles: List<String>,
        format: String = "",
        cardSelectors: String = ".bsx a[href], .listupd article a[href], .film_list-wrap .flw-item a.dynamic-name, .flw-item .film-name a, .animpost a[href], .anime-card a[href], .result li a[href], article a[href]"
    ): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        val seen = HashSet<String>()
        for (a in doc.select(cardSelectors)) {
            val href = a.absUrl("href").trim()
            if (!href.startsWith("http") || !seen.add(href)) continue
            if (href.contains("/episode-", true) && !href.contains("/watch/", true)) continue
            val title = a.attr("title").ifBlank { a.selectFirst(".tt, .title, h2, h3, .jname")?.text().orEmpty() }
                .ifBlank { a.text() }.trim()
            val jname = a.attr("data-jname").trim()
            if (title.length < 2) continue
            cands.add(MatchCandidate(title, listOfNotNull(jname.takeIf { it.isNotBlank() }), ""))
            urls.add(href)
        }
        val best = TitleMatcher.findBestAnimeMatchIndex(titles, format, cands, minScore = 0.50)
        return if (best >= 0) urls[best] else null
    }

    /**
     * Resolver standar untuk situs berstruktur katalog HTML (softsub maupun hardsub Sub Indo).
     */
    fun resolveHtmlCatalogSite(
        serverLabel: String,
        mirrors: List<String>,
        searchPathPattern: String,
        category: String,
        isHardsub: Boolean,
        slugCache: ConcurrentHashMap<String, String>,
        anime: Anime,
        epNumber: Int
    ): StreamSource? {
        val client = newClient()
        val titles = anime.allSearchTitles()
        val isMovie = anime.format.equals("MOVIE", true)

        fun resolveFromShowUrl(showUrl: String): StreamSource? {
            val origin = originOf(showUrl, mirrors.first())
            val showHtml = fetchText(client, showUrl, "$origin/") ?: return null
            val epUrl = findEpisodeUrlFromHtml(showHtml, showUrl, epNumber, isMovie) ?: return null
            val epHtml = if (epUrl == showUrl) showHtml else fetchText(client, epUrl, showUrl) ?: return null
            val candidates = parseServerCandidates(epHtml, epUrl)
            val options = ArrayList<StreamServerOption>()
            var primary: StreamSource? = null
            val suffix = if (isHardsub) " (Hardsub ID)" else ""
            for ((label, rawUrl) in candidates.take(4)) {
                val direct = extractDirectFromEmbed(client, rawUrl, epUrl) ?: continue
                val isHls = direct.contains(".m3u8", true)
                val quality = inferQuality(label, direct)
                val fullName = "$serverLabel · $label$suffix"
                val hdrs = mapOf("Referer" to epUrl, "Origin" to origin)
                options.add(
                    StreamServerOption(
                        name = fullName,
                        url = direct,
                        quality = quality,
                        category = category,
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
                        serverName = fullName,
                        headers = hdrs,
                        tierLabel = fullName,
                        isWebEmbed = false
                    )
                }
            }
            return primary?.copy(alternateServers = options.distinctBy { it.url })
        }

        slugCache[anime.slug]?.let { cached ->
            resolveFromShowUrl(cached)?.let { return it }
        }
        for (base in mirrors) {
            for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
                val enc = URLEncoder.encode(q, "UTF-8")
                val searchUrl = String.format(Locale.US, searchPathPattern, base.trimEnd('/'), enc)
                val html = fetchText(client, searchUrl, "$base/") ?: continue
                val matched = matchAnimeUrlFromSearchHtml(html, base, titles, anime.format) ?: continue
                if (anime.slug.isNotBlank()) slugCache[anime.slug] = matched
                resolveFromShowUrl(matched)?.let { return it }
            }
        }
        return null
    }

    /**
     * Resolver standar untuk situs berpola AJAX Zoro/AniWatch/AniSuge (search -> episode list -> servers -> sources).
     */
    fun resolveZoroAjaxSite(
        serverLabel: String,
        mirrors: List<String>,
        searchPaths: List<String>,
        slugCache: ConcurrentHashMap<String, Pair<String, String>>,
        anime: Anime,
        epNumber: Int
    ): StreamSource? {
        val client = newClient()
        val titles = anime.allSearchTitles()

        fun resolveFromSlug(base: String, slug: String): StreamSource? {
            val numericId = slug.substringAfterLast('-').takeIf { it.all(Char::isDigit) && it.isNotEmpty() } ?: return null
            val epListRaw = fetchText(client, "$base/ajax/episode/list/$numericId", "$base/")
                ?: fetchText(client, "$base/ajax/v2/episode/list/$numericId", "$base/")
                ?: return null
            val epHtml = unwrapAjaxHtml(epListRaw)
            val epId = parseZoroEpisodeId(epHtml, epNumber) ?: return null

            val srvRaw = fetchText(client, "$base/ajax/episode/servers?episodeId=$epId", "$base/")
                ?: fetchText(client, "$base/ajax/v2/episode/servers?episodeId=$epId", "$base/")
                ?: return null
            val servers = parseZoroServers(unwrapAjaxHtml(srvRaw)).sortedBy { (cat, name, _) ->
                val catScore = if (cat == "sub") 0 else 20
                val hostScore = when {
                    name.contains("vidstream", true) || name.contains("hd-1", true) -> 0
                    name.contains("vidcloud", true) || name.contains("hd-2", true) -> 1
                    name.contains("megacloud", true) -> 2
                    else -> 8
                }
                catScore + hostScore
            }.take(4)
            if (servers.isEmpty()) return null

            val pool = Executors.newFixedThreadPool(minOf(4, servers.size))
            return try {
                val ecs = ExecutorCompletionService<Pair<Triple<String, String, String>, StreamSource?>>(pool)
                servers.forEach { srv ->
                    ecs.submit(Callable {
                        val srcJson = fetchText(client, "$base/ajax/episode/sources?id=${srv.third}", "$base/")
                            ?: fetchText(client, "$base/ajax/v2/episode/sources?id=${srv.third}", "$base/")
                        val link = srcJson?.let { runCatching { JSONObject(it).optString("link", "") }.getOrDefault("") }.orEmpty()
                        val parsed = if (link.startsWith("http")) {
                            ZokoAnimeParser.parseEmbedUrl(link, "$base/", "$serverLabel · ${srv.second}")
                                ?: extractDirectFromEmbed(client, link, "$base/")?.let { direct ->
                                    StreamSource(
                                        url = direct,
                                        isHls = direct.contains(".m3u8", true),
                                        quality = inferQuality(srv.second, direct),
                                        serverName = "$serverLabel · ${srv.second}",
                                        headers = mapOf("Referer" to "$base/"),
                                        tierLabel = "$serverLabel · ${srv.second}"
                                    )
                                }
                        } else null
                        srv to parsed
                    })
                }
                val options = ArrayList<StreamServerOption>()
                var primary: StreamSource? = null
                val deadline = System.currentTimeMillis() + 3000L
                for (i in servers.indices) {
                    val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(80L)
                    val fut = ecs.poll(rem, TimeUnit.MILLISECONDS) ?: break
                    val (srv, res) = runCatching { fut.get() }.getOrNull() ?: continue
                    if (res == null || res.url.isBlank()) continue
                    val suffix = if (srv.first == "dub") " (Dub)" else ""
                    val label = "$serverLabel · ${srv.second}$suffix"
                    options.add(
                        StreamServerOption(
                            name = label,
                            url = res.url,
                            quality = res.quality,
                            category = srv.first,
                            headers = res.headers,
                            isHls = res.isHls,
                            isWebEmbed = false
                        )
                    )
                    if (primary == null && srv.first == "sub") {
                        primary = res.copy(serverName = label, tierLabel = label)
                    }
                }
                (primary ?: options.firstOrNull()?.let { opt ->
                    StreamSource(opt.url, opt.isHls, opt.quality, opt.name, opt.headers, tierLabel = opt.name)
                })?.copy(alternateServers = options.distinctBy { it.url })
            } finally {
                pool.shutdownNow()
            }
        }

        slugCache[anime.slug]?.let { (base, slug) ->
            resolveFromSlug(base, slug)?.let { return it }
        }
        for (base in mirrors) {
            for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
                val enc = URLEncoder.encode(q, "UTF-8")
                for (path in searchPaths) {
                    val html = fetchText(client, "$base$path$enc", "$base/") ?: continue
                    val slugUrl = matchAnimeUrlFromSearchHtml(html, base, titles, anime.format) ?: continue
                    val slug = slugUrl.substringAfterLast('/').substringBefore('?')
                    if (slug.isNotBlank()) {
                        if (anime.slug.isNotBlank()) slugCache[anime.slug] = base to slug
                        resolveFromSlug(base, slug)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    internal fun unwrapAjaxHtml(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{")) {
            runCatching { JSONObject(trimmed).optString("html", raw) }.getOrDefault(raw)
        } else raw
    }

    internal fun parseZoroEpisodeId(html: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html)
        val items = doc.select("a.ep-item, a[data-id]")
        var firstId: String? = null
        for (a in items) {
            val id = a.attr("data-id").trim()
            if (id.isEmpty()) continue
            if (firstId == null) firstId = id
            val num = a.attr("data-number").trim().toIntOrNull()
            if (num == epNumber) return id
        }
        return if (epNumber == 1 && items.size == 1) firstId else null
    }

    internal fun parseZoroServers(html: String): List<Triple<String, String, String>> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<Triple<String, String, String>>()
        for (el in doc.select(".server-item, [data-id][data-type]")) {
            val id = el.attr("data-id").trim()
            val cat = el.attr("data-type").trim().lowercase(Locale.US).ifBlank { "sub" }
            val name = el.text().trim().ifBlank { "HD" }
            if (id.isNotBlank() && (cat == "sub" || cat == "dub")) {
                out.add(Triple(cat, name, id))
            }
        }
        return out
    }
}
