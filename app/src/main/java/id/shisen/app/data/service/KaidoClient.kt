package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Klien Kaido / AniWatchTV dengan arsip anime klasik & movie HLS Softsub Multi-Subtitle.
 */
object KaidoClient {
    private val MIRRORS = listOf("https://kaido.to", "https://aniwatchtv.to")
    private val slugCache = ConcurrentHashMap<String, Pair<String, String>>()

    internal data class ServerRef(
        val name: String,
        val id: String,
        val category: String
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        slugCache[anime.slug]?.let { (base, slug) ->
            resolveFromSlug(client, base, slug, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val slug = findAnimeSlug(client, base, anime, titles) ?: continue
            if (anime.slug.isNotBlank()) slugCache[anime.slug] = base to slug
            resolveFromSlug(client, base, slug, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromSlug(
        client: OkHttpClient,
        base: String,
        slug: String,
        epNumber: Int
    ): StreamSource? {
        val numericId = slug.substringAfterLast('-').takeIf { it.all(Char::isDigit) } ?: return null
        val epListHtml = fetchAjaxHtml(client, "$base/ajax/episode/list/$numericId", base)
            ?: fetchAjaxHtml(client, "$base/ajax/v2/episode/list/$numericId", base)
            ?: return null
        val epId = extractEpisodeId(epListHtml, epNumber) ?: return null

        val serversHtml = fetchAjaxHtml(client, "$base/ajax/episode/servers?episodeId=$epId", base)
            ?: fetchAjaxHtml(client, "$base/ajax/v2/episode/servers?episodeId=$epId", base)
            ?: return null

        val allServers = parseServers(serversHtml)
        if (allServers.isEmpty()) return null
        val prioritized = allServers.sortedBy { srv ->
            val catScore = if (srv.category == "sub") 0 else 20
            val hostScore = when {
                srv.name.contains("vidstream", true) -> 0
                srv.name.contains("vidcloud", true) -> 1
                srv.name.contains("megacloud", true) -> 2
                else -> 10
            }
            catScore + hostScore
        }.take(4)

        val pool = Executors.newFixedThreadPool(minOf(4, prioritized.size))
        return try {
            val ecs = ExecutorCompletionService<Pair<ServerRef, StreamSource?>>(pool)
            prioritized.forEach { srv ->
                ecs.submit(Callable {
                    val srcJson = fetchRaw(client, "$base/ajax/episode/sources?id=${srv.id}", base)
                        ?: fetchRaw(client, "$base/ajax/v2/episode/sources?id=${srv.id}", base)
                    val embedLink = srcJson?.let { runCatching { JSONObject(it).optString("link", "") }.getOrDefault("") }.orEmpty()
                    val resolved = if (embedLink.startsWith("http")) {
                        resolveEmbed(embedLink, "$base/", srv.name)
                    } else null
                    srv to resolved
                })
            }

            val options = ArrayList<StreamServerOption>()
            var primary: StreamSource? = null
            val deadline = System.currentTimeMillis() + 3500L
            for (i in prioritized.indices) {
                val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(80L)
                val fut = ecs.poll(rem, TimeUnit.MILLISECONDS) ?: break
                val (srv, res) = runCatching { fut.get() }.getOrNull() ?: continue
                if (res == null || res.url.isBlank()) continue
                val suffix = if (srv.category == "dub") " (Dub)" else ""
                val label = "Kaido · ${srv.name}$suffix"
                options.add(
                    StreamServerOption(
                        name = label,
                        url = res.url,
                        quality = res.quality,
                        category = srv.category,
                        headers = res.headers,
                        isHls = res.isHls,
                        isWebEmbed = false
                    )
                )
                if (primary == null && srv.category == "sub") {
                    primary = res.copy(serverName = label, tierLabel = label)
                }
            }
            if (primary == null && options.isNotEmpty()) {
                val first = options.first()
                primary = StreamSource(
                    url = first.url,
                    isHls = first.isHls,
                    quality = first.quality,
                    serverName = first.name,
                    headers = first.headers,
                    tierLabel = first.name
                )
            }
            primary?.copy(alternateServers = options.distinctBy { it.url })
        } finally {
            pool.shutdownNow()
        }
    }

    private fun resolveEmbed(embedLink: String, referer: String, serverName: String): StreamSource? {
        val low = embedLink.lowercase()
        return when {
            low.contains("zokoanime") || low.contains("vidtube") || low.contains("vidplay") ->
                ZokoAnimeParser.parseEmbedUrl(embedLink, referer, serverName)
            low.contains("megaplay") ->
                HiAnimeClient.extractMegaplaySource(embedLink, referer, serverName)
            else ->
                extractEmbedM3u8(embedLink, serverName)
        }
    }

    private fun extractEmbedM3u8(embedUrl: String, serverName: String): StreamSource? {
        val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1) ?: return null
        val dataId = embedUrl.substringAfterLast('/').substringBefore('?').takeIf { it.isNotBlank() } ?: return null
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        for (path in listOf("v2/e-1/getSources", "ajax/e-1/getSources")) {
            val req = Request.Builder()
                .url("$origin/embed-2/$path?id=$dataId")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", embedUrl)
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val obj = JSONObject(resp.body!!.string())
                    val srcAny = obj.opt("sources")
                    val m3u8 = when (srcAny) {
                        is org.json.JSONArray -> srcAny.optJSONObject(0)?.optString("file", "").orEmpty()
                        is JSONObject -> srcAny.optString("file", "")
                        else -> ""
                    }
                    if (m3u8.startsWith("http")) {
                        return StreamSource(
                            url = m3u8,
                            isHls = true,
                            quality = "HD",
                            serverName = serverName,
                            headers = mapOf("Referer" to "$origin/", "Origin" to origin)
                        )
                    }
                }
            }
        }
        return null
    }

    private fun findAnimeSlug(client: OkHttpClient, base: String, anime: Anime, titles: List<String>): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val html = fetchRaw(client, "$base/search?keyword=$encoded", "$base/") ?: continue
            val doc = Jsoup.parse(html, base)
            val cands = ArrayList<MatchCandidate>()
            val slugs = ArrayList<String>()
            for (c in doc.select(".film_list-wrap .flw-item, .flw-item")) {
                val a = c.selectFirst(".film-name a.dynamic-name, .film-name a") ?: continue
                val primary = a.attr("title").ifBlank { a.text() }.trim()
                val jname = a.attr("data-jname").trim()
                val fmt = c.selectFirst(".fd-infor .fdi-item")?.text().orEmpty().trim()
                var href = a.attr("href").trimStart('/').substringBefore('?')
                if (href.startsWith("http")) href = Regex("^https?://[^/]+/(.+)$").find(href)?.groupValues?.get(1).orEmpty()
                if (href.startsWith("watch/")) href = href.removePrefix("watch/")
                if (primary.isNotBlank() && href.isNotBlank()) {
                    cands.add(MatchCandidate(primary, listOfNotNull(jname.takeIf { it.isNotBlank() }), fmt))
                    slugs.add(href)
                }
            }
            val idx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, cands, minScore = 0.54)
            if (idx >= 0) return slugs[idx]
        }
        return null
    }

    internal fun extractEpisodeId(html: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html)
        val links = doc.select("a.ssl-item.ep-item, [data-number][data-id]")
        for (a in links) {
            if (a.attr("data-number").toIntOrNull() == epNumber) {
                return a.attr("data-id").takeIf { it.isNotBlank() }
            }
        }
        if (epNumber == 1 && links.size == 1) {
            return links[0].attr("data-id").takeIf { it.isNotBlank() }
        }
        return null
    }

    internal fun parseServers(html: String): List<ServerRef> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<ServerRef>()
        for (item in doc.select(".servers-sub .server-item")) {
            val id = item.attr("data-id").trim()
            val name = item.text().trim().ifBlank { "Vidstreaming" }
            if (id.isNotBlank()) out.add(ServerRef(name, id, "sub"))
        }
        for (item in doc.select(".servers-dub .server-item")) {
            val id = item.attr("data-id").trim()
            val name = item.text().trim().ifBlank { "Vidstreaming" }
            if (id.isNotBlank()) out.add(ServerRef(name, id, "dub"))
        }
        return out
    }

    private fun fetchAjaxHtml(client: OkHttpClient, url: String, referer: String): String? {
        val raw = fetchRaw(client, url, referer) ?: return null
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{")) {
            runCatching { JSONObject(trimmed).optString("html", raw) }.getOrDefault(raw)
        } else raw
    }

    private fun fetchRaw(client: OkHttpClient, url: String, referer: String): String? {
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
