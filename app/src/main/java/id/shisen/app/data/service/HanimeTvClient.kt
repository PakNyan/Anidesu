package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien streaming untuk anime Ecchi & Hentai melalui Hanime.tv.
 */
object HanimeTvClient {
    private const val SEARCH_API = "https://search.htv-services.com/"
    private const val VIDEO_API = "https://hanime.tv/api/v8/video?id="
    private const val VIDEO_PAGE = "https://hanime.tv/videos/hentai/"
    private const val REFERER = "https://hanime.tv/"
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()
    private val slugCache = ConcurrentHashMap<String, String>()

    fun isAdultOrEcchiAnime(anime: Anime): Boolean {
        if (anime.isAdult) return true
        return anime.genres.any {
            it.equals("Hentai", ignoreCase = true) ||
                it.equals("Ecchi", ignoreCase = true) ||
                it.equals("Erotica", ignoreCase = true)
        }
    }

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        if (!HttpClientProvider.isNetworkAvailable()) return null
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        val titles = anime.allSearchTitles()
        val initialSlug = slugCache[anime.slug] ?: searchBestSlug(client, anime, titles) ?: return null
        if (anime.slug.isNotBlank()) slugCache[anime.slug] = initialSlug

        val initialJson = fetchVideoDataJson(client, initialSlug) ?: return null
        val targetEpSlug = resolveEpisodeSlugFromManifestJson(initialJson, initialSlug, epNumber)

        val finalJson = if (targetEpSlug != initialSlug) {
            fetchVideoDataJson(client, targetEpSlug) ?: initialJson
        } else {
            initialJson
        }

        val options = parseVideoManifestStreams(finalJson)
        if (options.isEmpty()) return null

        val primary = options.first()
        return StreamSource(
            url = primary.url,
            isHls = primary.isHls,
            quality = primary.quality,
            serverName = primary.name,
            headers = primary.headers,
            alternateServers = options,
            tierLabel = primary.name,
            isWebEmbed = false
        )
    }

    private fun searchBestSlug(client: OkHttpClient, anime: Anime, titles: List<String>): String? {
        val queries = TitleMatcher.buildCleanSearchQueries(titles).take(5)
        for (q in queries) {
            val payload = JSONObject().apply {
                put("search_text", q)
                put("tags", JSONArray())
                put("tags_mode", "AND")
                put("brands", JSONArray())
                put("blacklist", JSONArray())
                put("order_by", "views")
                put("ordering", "desc")
                put("page", 0)
            }.toString().toRequestBody(JSON_MT)

            val req = Request.Builder()
                .url(SEARCH_API)
                .post(payload)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", REFERER)
                .header("Origin", "https://hanime.tv")
                .header("Accept", "application/json")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            val body = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull() ?: continue

            val matched = matchVideoSlugFromSearchJson(body, titles, anime.format)
            if (!matched.isNullOrBlank()) return matched
        }
        return null
    }

    private fun fetchVideoDataJson(client: OkHttpClient, slug: String): String? {
        val apiReq = Request.Builder()
            .url("$VIDEO_API$slug")
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", "$VIDEO_PAGE$slug")
            .header("Origin", "https://hanime.tv")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        val apiBody = runCatching {
            client.newCall(apiReq).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
        if (!apiBody.isNullOrBlank() && apiBody.contains("videos_manifest")) {
            return apiBody
        }

        val pageReq = Request.Builder()
            .url("$VIDEO_PAGE$slug")
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", REFERER)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        val html = runCatching {
            client.newCall(pageReq).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull() ?: return apiBody

        return extractNuxtJsonFromHtml(html) ?: extractFallbackManifestJsonFromHtml(html) ?: apiBody
    }

    fun matchVideoSlugFromSearchJson(
        searchJson: String,
        targetTitles: List<String>,
        targetFormat: String
    ): String? {
        val root = runCatching { JSONObject(searchJson) }.getOrNull() ?: return null
        val rawHits = root.opt("hits")
        val hitsArray = when (rawHits) {
            is JSONArray -> rawHits
            is String -> runCatching { JSONArray(rawHits) }.getOrNull()
            else -> null
        } ?: return null

        val expandedTargets = TitleMatcher.buildCleanSearchQueries(targetTitles)
        val candidates = ArrayList<MatchCandidate>()
        val slugs = ArrayList<String>()
        for (i in 0 until hitsArray.length()) {
            val hit = hitsArray.optJSONObject(i) ?: continue
            val slug = hit.optString("slug", "").trim()
            val name = hit.optString("name", "").trim()
            if (slug.isBlank() || name.isBlank()) continue

            val altTitles = ArrayList<String>()
            // Tambahkan varian nama tanpa angka episode di belakang ("Euphoria 2" -> "Euphoria")
            val strippedName = TitleMatcher.stripTrailingEpisodeSuffix(name)
            if (strippedName.isNotBlank() && !strippedName.equals(name, ignoreCase = true)) {
                altTitles.add(strippedName)
            }
            val titlesArr = hit.optJSONArray("titles")
            if (titlesArr != null) {
                for (j in 0 until titlesArr.length()) {
                    val t = titlesArr.optString(j, "").trim()
                    if (t.isNotBlank() && !t.equals(name, ignoreCase = true)) {
                        altTitles.add(t)
                        val st = TitleMatcher.stripTrailingEpisodeSuffix(t)
                        if (st.isNotBlank() && !st.equals(t, ignoreCase = true)) altTitles.add(st)
                    }
                }
            }
            val primaryForScore = strippedName.ifBlank { name }
            if (primaryForScore != name) altTitles.add(name)
            candidates.add(MatchCandidate(primaryTitle = primaryForScore, alternateTitles = altTitles))
            slugs.add(slug)
        }
        val idx = TitleMatcher.findBestAnimeMatchIndex(expandedTargets, targetFormat = "", candidates = candidates, minScore = 0.38)
        return if (idx >= 0) slugs[idx] else null
    }

    fun resolveEpisodeSlugFromManifestJson(
        videoJson: String,
        fallbackSlug: String,
        epNumber: Int
    ): String {
        val root = unwrapVideoStateObject(videoJson) ?: return fallbackSlug
        val franchiseArr = root.optJSONArray("hentai_franchise_hentai_videos") ?: return fallbackSlug
        if (franchiseArr.length() == 0) return fallbackSlug

        val suffixPattern = Regex("""-(\d+)$""")
        val orderedSlugs = ArrayList<String>()
        for (i in 0 until franchiseArr.length()) {
            val obj = franchiseArr.optJSONObject(i) ?: continue
            val epSlug = obj.optString("slug", "").trim()
            if (epSlug.isBlank()) continue
            orderedSlugs.add(epSlug)

            val parsedEp = suffixPattern.find(epSlug)?.groupValues?.get(1)?.toIntOrNull()
            if (parsedEp == epNumber) return epSlug

            val epName = obj.optString("name", "")
            val nameEp = Regex("""(?:ep(?:isode)?\s*|\s)(\d+)$""", RegexOption.IGNORE_CASE)
                .find(epName.trim())?.groupValues?.get(1)?.toIntOrNull()
            if (nameEp == epNumber) return epSlug
        }

        if (epNumber in 1..orderedSlugs.size) {
            return orderedSlugs[epNumber - 1]
        }
        return fallbackSlug
    }

    fun extractNuxtJsonFromHtml(html: String): String? {
        val marker = "window.__NUXT__="
        val start = html.indexOf(marker)
        if (start < 0) return null
        val jsonStart = html.indexOf('{', start + marker.length)
        if (jsonStart < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in jsonStart until html.length) {
            val ch = html[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return html.substring(jsonStart, i + 1)
                    }
                }
            }
        }
        return null
    }

    fun extractFallbackManifestJsonFromHtml(html: String): String? {
        // Fallback jika __NUXT__ berformat JS IIFE: ambil URL .m3u8/.mp4 langsung dari script halaman
        val unescaped = html.replace("\\/", "/")
        val urls = Regex("""https?://[^\s"'<>\\]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?""")
            .findAll(unescaped)
            .map { it.value }
            .filterNot { it.contains("thumb", true) || it.contains("poster", true) || it.contains("preview", true) }
            .distinct()
            .toList()
        if (urls.isEmpty()) return null
        val streams = JSONArray()
        for (u in urls) {
            val h = Regex("""(\d{3,4})p""").find(u)?.groupValues?.get(1) ?: ""
            streams.put(
                JSONObject().apply {
                    put("url", u)
                    put("height", h)
                    put("mime_type", if (u.contains(".m3u8", true)) "application/x-mpegURL" else "video/mp4")
                    put("is_guest_allowed", true)
                }
            )
        }
        return JSONObject().apply {
            put("videos_manifest", JSONObject().apply {
                put("servers", JSONArray().put(JSONObject().apply {
                    put("name", "Fallback")
                    put("streams", streams)
                }))
            })
        }.toString()
    }

    fun parseVideoManifestStreams(videoJson: String): List<StreamServerOption> {
        val root = unwrapVideoStateObject(videoJson) ?: return emptyList()
        val manifest = root.optJSONObject("videos_manifest") ?: return emptyList()
        val servers = manifest.optJSONArray("servers") ?: return emptyList()

        val out = ArrayList<StreamServerOption>()
        val headers = mapOf("Referer" to REFERER, "Origin" to "https://hanime.tv")

        for (i in 0 until servers.length()) {
            val srv = servers.optJSONObject(i) ?: continue
            val srvName = srv.optString("name", "Server ${i + 1}").trim().ifBlank { "Server ${i + 1}" }
            val streams = srv.optJSONArray("streams") ?: continue
            for (j in 0 until streams.length()) {
                val s = streams.optJSONObject(j) ?: continue
                val url = s.optString("url", "").trim()
                if (!url.startsWith("http")) continue
                if (s.has("is_guest_allowed") && !s.optBoolean("is_guest_allowed", true)) continue

                val height = s.optString("height", "").ifBlank { s.optInt("height", 0).takeIf { it > 0 }?.toString().orEmpty() }
                val mime = s.optString("mime_type", "")
                val isHls = mime.contains("mpegurl", ignoreCase = true) || url.contains(".m3u8", ignoreCase = true)
                val quality = when {
                    height.isNotBlank() && height != "0" -> "${height}p"
                    isHls -> "HLS"
                    else -> "HD"
                }

                out.add(
                    StreamServerOption(
                        name = "Hanime.tv · $srvName ($quality)",
                        url = url,
                        quality = quality,
                        category = "sub",
                        headers = headers,
                        isHls = isHls,
                        isWebEmbed = false
                    )
                )
            }
        }

        return out.distinctBy { it.url }.sortedWith(
            compareByDescending<StreamServerOption> {
                Regex("\\d+").find(it.quality)?.value?.toIntOrNull() ?: if (it.isHls) 720 else 480
            }.thenByDescending { it.isHls }
        )
    }

    private fun unwrapVideoStateObject(rawJson: String): JSONObject? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        if (root.has("videos_manifest") || root.has("hentai_franchise_hentai_videos")) return root
        val stateDataVideo = root.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("video")
        if (stateDataVideo != null) return stateDataVideo
        val dataVideo = root.optJSONObject("data")?.optJSONObject("video")
        if (dataVideo != null) return dataVideo
        return root
    }
}
