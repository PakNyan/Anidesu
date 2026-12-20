package id.shisen.app.data.service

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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien AnimeKai (arsip klasik 1980-an–sekarang & movie HLS) yang membedakan jalur Softsub dan Hardsub.
 */
object AnimeKaiClient {
    private val MIRRORS = listOf("https://animekai.to", "https://animekai.cc", "https://animekai.ac", "https://anikai.to")
    private val animeIdCache = ConcurrentHashMap<String, Pair<String, String>>()

    internal data class KaiServer(
        val name: String,
        val lid: String,
        val isHardsub: Boolean,
        val category: String
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        animeIdCache[anime.slug]?.let { (base, aniId) ->
            resolveFromAniId(client, base, aniId, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val pageUrl = findAnimePageUrl(client, base, anime, titles) ?: continue
            val html = fetchText(client, pageUrl, "$base/") ?: continue
            val aniId = extractAniId(html) ?: continue
            if (anime.slug.isNotBlank()) animeIdCache[anime.slug] = base to aniId
            resolveFromAniId(client, base, aniId, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromAniId(
        client: OkHttpClient,
        base: String,
        aniId: String,
        epNumber: Int
    ): StreamSource? {
        val epListHtml = fetchAjaxHtml(client, "$base/ajax/episodes/list?ani_id=$aniId", "$base/") ?: return null
        val epToken = extractEpisodeToken(epListHtml, epNumber) ?: return null
        val linksHtml = fetchAjaxHtml(client, "$base/ajax/links/list?token=${URLEncoder.encode(epToken, "UTF-8")}", "$base/")
            ?: return null

        // Prioritaskan softsub di atas, lalu dub, lalu hardsub di bagian akhir
        val servers = parseServerItems(linksHtml).sortedWith(
            compareBy<KaiServer> { if (it.isHardsub) 2 else if (it.category == "dub") 1 else 0 }
        )
        if (servers.isEmpty()) return null

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for (srv in servers.take(5)) {
            val viewRaw = fetchText(client, "$base/ajax/links/view?id=${URLEncoder.encode(srv.lid, "UTF-8")}", "$base/")
                ?: continue
            val embedUrl = extractEmbedUrlFromViewResponse(viewRaw) ?: continue
            val media = extractMediaFromEmbed(client, embedUrl, "$base/") ?: continue
            val suffix = when {
                srv.isHardsub -> " (Hardsub)"
                srv.category == "dub" -> " (Dub)"
                else -> " (Softsub)"
            }
            val displayName = "AnimeKai · ${srv.name}$suffix"
            options.add(
                StreamServerOption(
                    name = displayName,
                    url = media.url,
                    quality = media.quality,
                    category = srv.category,
                    headers = media.headers,
                    isHls = media.isHls,
                    isWebEmbed = false
                )
            )
            if (primary == null || (!srv.isHardsub && primary.serverName.contains("hardsub", true))) {
                primary = media.copy(serverName = displayName, tierLabel = displayName)
            }
        }
        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findAnimePageUrl(
        client: OkHttpClient,
        base: String,
        anime: Anime,
        titles: List<String>
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val enc = URLEncoder.encode(q, "UTF-8")
            val html = fetchText(client, "$base/browser?keyword=$enc", "$base/") ?: continue
            val doc = Jsoup.parse(html, base)
            val cands = ArrayList<MatchCandidate>()
            val urls = ArrayList<String>()
            for (el in doc.select(".aitem, .film-list .item")) {
                val a = el.selectFirst("a.title, a.poster, a[href*='/watch/']") ?: continue
                val title = a.attr("title").ifBlank { a.text() }.trim()
                val jname = a.attr("data-jp").trim()
                val fmt = el.selectFirst(".info .type, .type")?.text().orEmpty().trim()
                val href = a.absUrl("href").trim().ifBlank {
                    val raw = a.attr("href").trim()
                    if (raw.startsWith("/")) "$base$raw" else raw
                }
                if (title.isNotBlank() && href.startsWith("http")) {
                    cands.add(MatchCandidate(title, listOfNotNull(jname.takeIf { it.isNotBlank() }), fmt))
                    urls.add(href)
                }
            }
            val idx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, cands, minScore = 0.50)
            if (idx >= 0) return urls[idx]
        }
        return null
    }

    internal fun extractAniId(html: String): String? {
        val doc = Jsoup.parse(html)
        return doc.selectFirst("[data-ani-id]")?.attr("data-ani-id")?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst(".rate-box[data-id], [data-id]")?.attr("data-id")?.takeIf { it.isNotBlank() }
            ?: Regex("""data-ani-id=["']([^"']+)["']""").find(html)?.groupValues?.get(1)
    }

    internal fun extractEpisodeToken(html: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html)
        val links = doc.select("ul.range a[num], a[token], [data-token]")
        for (a in links) {
            val num = a.attr("num").toIntOrNull() ?: a.text().trim().toIntOrNull()
            val tok = a.attr("token").ifBlank { a.attr("data-token") }.trim()
            if (num == epNumber && tok.isNotBlank()) return tok
        }
        if (epNumber == 1 && links.size == 1) {
            return links[0].attr("token").ifBlank { links[0].attr("data-token") }.trim().takeIf { it.isNotBlank() }
        }
        return null
    }

    internal fun parseServerItems(html: String): List<KaiServer> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<KaiServer>()
        for (group in doc.select(".server-items")) {
            val dataId = group.attr("data-id").lowercase().ifBlank { "sub" }
            val isHardsub = dataId.contains("sub") && !dataId.contains("softsub")
            val category = if (dataId.contains("dub")) "dub" else "sub"
            for (btn in group.select(".server[data-lid], [data-lid]")) {
                val lid = btn.attr("data-lid").trim()
                val name = btn.text().trim().ifBlank { "MegaUp" }
                if (lid.isNotBlank()) {
                    val labelHard = isHardsub || name.contains("hardsub", true)
                    out.add(KaiServer(name = name, lid = lid, isHardsub = labelHard, category = category))
                }
            }
        }
        return out
    }

    internal fun extractEmbedUrlFromViewResponse(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
            val res = obj.opt("result")
            when (res) {
                is JSONObject -> res.optString("url", "").takeIf { it.startsWith("http") }?.let { return it }
                is String -> if (res.startsWith("http")) return res
            }
            obj.optString("url", "").takeIf { it.startsWith("http") }?.let { return it }
        }
        return Regex("""https?://[^\s"'<>]+""").find(raw.replace("\\/", "/"))?.value
    }

    private fun extractMediaFromEmbed(
        client: OkHttpClient,
        embedUrl: String,
        referer: String
    ): StreamSource? {
        val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1) ?: return null
        if (embedUrl.contains(".m3u8", true) || embedUrl.contains(".mp4", true)) {
            return StreamSource(url = embedUrl, isHls = embedUrl.contains(".m3u8", true), quality = "1080p", headers = mapOf("Referer" to referer))
        }
        ZokoAnimeParser.parseEmbedUrl(embedUrl, referer)?.let { return it }

        val html = fetchText(client, embedUrl, referer) ?: return null
        AnimePaheClient.extractKwikHlsUrl(html)?.let { m3u8 ->
            return StreamSource(url = m3u8, isHls = true, quality = "1080p", headers = mapOf("Referer" to "$origin/", "Origin" to origin))
        }
        val unescaped = html.replace("\\/", "/")
        val m3u8 = Regex("""https?://[^\s"'<>]+\.m3u8(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE).find(unescaped)?.value
            ?: return null
        val subs = ArrayList<SubtitleTrack>()
        Regex("""["'](https?://[^"'\s<>]+\.vtt(?:\?[^"'\s<>]*)?)["']""").findAll(unescaped).forEachIndexed { i, mr ->
            subs.add(SubtitleTrack(url = mr.groupValues[1], lang = if (i == 0) "en" else "other", label = "Subtitle ${i + 1}"))
        }
        return StreamSource(
            url = m3u8,
            isHls = true,
            quality = "1080p",
            headers = mapOf("Referer" to "$origin/", "Origin" to origin),
            subtitles = subs.distinctBy { it.url }
        )
    }

    private fun fetchAjaxHtml(client: OkHttpClient, url: String, referer: String): String? {
        val raw = fetchText(client, url, referer) ?: return null
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{")) {
            runCatching { JSONObject(trimmed).optString("result", raw) }.getOrDefault(raw)
        } else raw
    }

    private fun fetchText(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }
}
