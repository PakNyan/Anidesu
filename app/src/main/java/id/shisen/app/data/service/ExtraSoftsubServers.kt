package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 9 server stream Softsub / Multi-Sub / Direct HLS tambahan:
 * Anikoto, Animetsu, AniZone, ReAnime, AniCrush, AnimeSuge, 9AnimeTV, AnimeOwl, dan VidLink (Direct MAL).
 */
object AnikotoClient {
    private val MIRRORS = listOf("https://anikototv.to", "https://anikoto.to")
    private val cache = ConcurrentHashMap<String, Pair<String, String>>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveZoroAjaxSite(
            serverLabel = "Anikoto",
            mirrors = MIRRORS,
            searchPaths = listOf("/filter?keyword=", "/search?keyword="),
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object AnimetsuClient {
    private val MIRRORS = listOf("https://animetsu.cc", "https://animetsu.to")
    private val SERVERS = listOf("pahe", "zoro", "bato", "gogo")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val aid = StreamScraperHelper.resolveAnilistId(anime)
        if (aid <= 0) return null
        val client = StreamScraperHelper.newClient()
        for (base in MIRRORS) {
            for (srv in SERVERS) {
                val url = "$base/api/anime/tiddies?server=$srv&id=$aid&num=$epNumber&subType=sub"
                val raw = StreamScraperHelper.fetchText(client, url, "$base/") ?: continue
                parseSourcesJson(raw, base, srv)?.let { return it }
            }
        }
        return null
    }

    internal fun parseSourcesJson(rawJson: String, base: String, server: String): StreamSource? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val arr = obj.optJSONArray("sources") ?: obj.optJSONArray("streams") ?: return null
            val headers = mapOf("Referer" to "$base/", "Origin" to base)
            val options = ArrayList<StreamServerOption>()
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val streamUrl = s.optString("url", s.optString("file", "")).trim()
                if (!streamUrl.startsWith("http")) continue
                val isHls = streamUrl.contains(".m3u8", true) || s.optString("type", "").contains("hls", true)
                val q = s.optString("quality", "").ifBlank { if (isHls) "HD" else "720p" }
                val label = "Animetsu · ${server.replaceFirstChar { it.uppercase(Locale.US) }}" +
                    (if (i > 0) " #${i + 1}" else "")
                options.add(StreamServerOption(label, streamUrl, q, "sub", headers, isHls, false))
            }
            val first = options.sortedByDescending { it.isHls }.firstOrNull() ?: return null
            val subs = StreamScraperHelper.parseSubtitles(obj.optJSONArray("subtitles") ?: obj.optJSONArray("tracks"))
            val intro = obj.optJSONObject("intro")
            val outro = obj.optJSONObject("outro")
            StreamSource(
                url = first.url,
                isHls = first.isHls,
                quality = first.quality,
                serverName = first.name,
                headers = headers,
                subtitles = subs,
                introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                alternateServers = options.distinctBy { it.url },
                tierLabel = first.name,
                isWebEmbed = false
            )
        }.getOrNull()
    }
}

object AniZoneClient {
    private val MIRRORS = listOf("https://anizone.to")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "AniZone",
            mirrors = MIRRORS,
            searchPathPattern = "%s/anime?search=%s",
            category = "sub",
            isHardsub = false,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object ReAnimeClient {
    private val MIRRORS = listOf("https://reanime.to", "https://reanime.me")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "ReAnime",
            mirrors = MIRRORS,
            searchPathPattern = "%s/search?q=%s",
            category = "sub",
            isHardsub = false,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object AniCrushClient {
    private const val API_BASE = "https://api.anicrush.to"
    private const val SITE_BASE = "https://anicrush.to"
    private val API_HEADERS = mapOf(
        "x-site" to "anicrush",
        "Origin" to SITE_BASE
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = StreamScraperHelper.newClient()
        val titles = anime.allSearchTitles()
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val enc = URLEncoder.encode(q, "UTF-8")
            val searchJson = StreamScraperHelper.fetchText(
                client,
                "$API_BASE/shared/v2/movie/list?keyword=$enc&page=1&limit=10",
                "$SITE_BASE/",
                API_HEADERS
            ) ?: continue
            val movieId = extractMovieId(searchJson, titles, anime.format) ?: continue
            val epJson = StreamScraperHelper.fetchText(
                client,
                "$API_BASE/shared/v2/episode/list?_movieId=$movieId",
                "$SITE_BASE/",
                API_HEADERS
            ) ?: continue
            val epExists = extractEpisodeExists(epJson, epNumber)
            if (!epExists) continue
            for (sv in listOf(4, 1)) {
                val srcJson = StreamScraperHelper.fetchText(
                    client,
                    "$API_BASE/shared/v2/episode/sources?_movieId=$movieId&ep=$epNumber&sv=$sv&sc=sub",
                    "$SITE_BASE/",
                    API_HEADERS
                ) ?: continue
                val link = runCatching {
                    JSONObject(srcJson).optJSONObject("result")?.optString("link", "").orEmpty()
                }.getOrDefault("")
                if (link.startsWith("http")) {
                    ZokoAnimeParser.parseEmbedUrl(link, "$SITE_BASE/", "AniCrush · SV$sv")?.let { parsed ->
                        return parsed.copy(
                            serverName = "AniCrush · SV$sv",
                            tierLabel = "AniCrush · SV$sv",
                            alternateServers = listOf(
                                StreamServerOption(
                                    name = "AniCrush · SV$sv",
                                    url = parsed.url,
                                    quality = parsed.quality,
                                    category = "sub",
                                    headers = parsed.headers,
                                    isHls = parsed.isHls
                                )
                            )
                        )
                    }
                }
            }
        }
        return null
    }

    internal fun extractMovieId(rawJson: String, titles: List<String>, format: String): String? {
        return runCatching {
            val movies = JSONObject(rawJson).optJSONObject("result")?.optJSONArray("movies") ?: return null
            val cands = ArrayList<MatchCandidate>()
            val ids = ArrayList<String>()
            for (i in 0 until movies.length()) {
                val m = movies.optJSONObject(i) ?: continue
                val id = m.optString("id", "").trim()
                val name = m.optString("name_english", "").ifBlank { m.optString("name", "") }.trim()
                val alt = m.optString("name", "").trim()
                val fmt = m.optString("type", "")
                if (id.isNotBlank() && name.isNotBlank()) {
                    cands.add(MatchCandidate(name, listOfNotNull(alt.takeIf { it != name }), fmt))
                    ids.add(id)
                }
            }
            val best = TitleMatcher.findBestAnimeMatchIndex(titles, format, cands, minScore = 0.50)
            if (best >= 0) ids[best] else null
        }.getOrNull()
    }

    internal fun extractEpisodeExists(rawJson: String, epNumber: Int): Boolean {
        return runCatching {
            val result = JSONObject(rawJson).optJSONObject("result") ?: return false
            val keys = result.keys()
            while (keys.hasNext()) {
                val arr: JSONArray = result.optJSONArray(keys.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    if (item.optInt("number", -1) == epNumber) return true
                }
            }
            false
        }.getOrDefault(false)
    }
}

object AnimeSugeClient {
    private val MIRRORS = listOf("https://animesugetv.to", "https://animesugez.to")
    private val cache = ConcurrentHashMap<String, Pair<String, String>>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveZoroAjaxSite(
            serverLabel = "AnimeSuge",
            mirrors = MIRRORS,
            searchPaths = listOf("/filter?keyword=", "/search?keyword="),
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object NineAnimeTvClient {
    private val MIRRORS = listOf("https://9animetv.to")
    private val cache = ConcurrentHashMap<String, Pair<String, String>>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveZoroAjaxSite(
            serverLabel = "9AnimeTV",
            mirrors = MIRRORS,
            searchPaths = listOf("/search?keyword="),
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object AnimeOwlClient {
    private val MIRRORS = listOf("https://animeowl.me", "https://animeowl.live")
    private val cache = ConcurrentHashMap<String, String>()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? =
        StreamScraperHelper.resolveHtmlCatalogSite(
            serverLabel = "AnimeOwl",
            mirrors = MIRRORS,
            searchPathPattern = "%s/search?keyword=%s",
            category = "sub",
            isHardsub = false,
            slugCache = cache,
            anime = anime,
            epNumber = epNumber
        )
}

object VidLinkMalClient {
    private const val BASE = "https://vidlink.pro"

    fun buildDirectMalUrl(malId: Int, epNumber: Int, category: String = "sub"): String =
        "$BASE/anime/$malId/${epNumber.coerceAtLeast(1)}/$category"

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val malId = StreamScraperHelper.resolveMalId(anime)
        if (malId <= 0) return null
        val client = StreamScraperHelper.newClient()
        val url = buildDirectMalUrl(malId, epNumber, "sub")
        val parsed = ZokoAnimeParser.parseEmbedUrl(url, "$BASE/", "VidLink · Direct MAL")
            ?: StreamScraperHelper.fetchText(client, url, "$BASE/")?.let { html ->
                StreamScraperHelper.extractPlayableFromHtml(html)?.let { direct ->
                    StreamSource(
                        url = direct,
                        isHls = direct.contains(".m3u8", true),
                        quality = StreamScraperHelper.inferQuality("HD", direct),
                        serverName = "VidLink · Direct MAL",
                        headers = mapOf("Referer" to "$BASE/", "Origin" to BASE),
                        tierLabel = "VidLink · Direct MAL"
                    )
                }
            }
        return parsed?.copy(
            alternateServers = listOf(
                StreamServerOption(
                    name = "VidLink · Direct MAL",
                    url = parsed.url,
                    quality = parsed.quality,
                    category = "sub",
                    headers = parsed.headers,
                    isHls = parsed.isHls
                )
            )
        )
    }
}
