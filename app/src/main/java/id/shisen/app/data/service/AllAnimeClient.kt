package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object AllAnimeClient {
    private const val API_URL = "https://api.allanime.day/api"
    private const val REFERER = "https://allmanga.to"
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()
    private val showIdCache = ConcurrentHashMap<String, String>()

    private const val SEARCH_GQL = """
        query (${"$"}search: SearchInput, ${"$"}limit: Int, ${"$"}page: Int, ${"$"}translationType: VaildTranslationTypeEnumType, ${"$"}countryOrigin: VaildCountryOriginEnumType) {
          shows(search: ${"$"}search, limit: ${"$"}limit, page: ${"$"}page, translationType: ${"$"}translationType, countryOrigin: ${"$"}countryOrigin) {
            edges {
              _id
              name
              englishName
              nativeName
            }
          }
        }
    """

    private const val EPISODE_GQL = """
        query (${"$"}showId: String!, ${"$"}translationType: VaildTranslationTypeEnumType!, ${"$"}episodeString: String!) {
          episode(showId: ${"$"}showId, translationType: ${"$"}translationType, episodeString: ${"$"}episodeString) {
            episodeString
            sourceUrls
          }
        }
    """

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        val showId = showIdCache[anime.slug] ?: searchShowId(client, anime) ?: return null
        if (anime.slug.isNotBlank()) showIdCache[anime.slug] = showId

        val subOptions = fetchEpisodeSources(client, showId, epNumber, "sub")
        val dubOptions = if (subOptions.isEmpty()) fetchEpisodeSources(client, showId, epNumber, "dub") else emptyList()
        val allOptions = (subOptions + dubOptions).distinctBy { it.url }
        if (allOptions.isEmpty()) return null

        val primary = allOptions.firstOrNull { !it.isWebEmbed } ?: allOptions.first()
        return StreamSource(
            url = primary.url,
            isHls = primary.isHls,
            quality = primary.quality,
            serverName = primary.name,
            headers = primary.headers,
            alternateServers = allOptions,
            tierLabel = "AllAnime (${primary.name})",
            isWebEmbed = primary.isWebEmbed
        )
    }

    private fun searchShowId(client: okhttp3.OkHttpClient, anime: Anime): String? {
        val isAdultOrEcchi = anime.isAdult || anime.genres.any {
            it.equals("Hentai", true) || it.equals("Ecchi", true) || it.equals("Erotica", true)
        }
        val isClassicOrMovie = (anime.seasonYear in 1950..2012) || anime.format.equals("MOVIE", true)
        val titles = anime.allSearchTitles()
        val queryLimit = when {
            isAdultOrEcchi -> 4
            isClassicOrMovie -> 3
            else -> 2
        }
        val minScore = when {
            isAdultOrEcchi -> 0.42
            isClassicOrMovie -> 0.48
            else -> 0.54
        }
        val matchFormat = if (isAdultOrEcchi && anime.format.uppercase(Locale.US) in setOf("OVA", "ONA", "SPECIAL")) "" else anime.format
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(queryLimit)) {
            val vars = JSONObject().apply {
                put("search", JSONObject().apply {
                    put("allowAdult", isAdultOrEcchi)
                    put("allowUnknown", isAdultOrEcchi)
                    put("query", q)
                })
                put("limit", 15)
                put("page", 1)
                put("translationType", "sub")
                put("countryOrigin", "ALL")
            }
            val res = postGql(client, SEARCH_GQL, vars) ?: continue
            val edges = res.optJSONObject("data")
                ?.optJSONObject("shows")
                ?.optJSONArray("edges") ?: continue
            val cands = ArrayList<MatchCandidate>()
            val candIds = ArrayList<String>()
            for (i in 0 until edges.length()) {
                val obj = edges.optJSONObject(i) ?: continue
                val id = obj.optString("_id", "")
                val eng = obj.optString("englishName", "").takeIf { it != "null" }.orEmpty()
                val romaji = obj.optString("name", "").takeIf { it != "null" }.orEmpty()
                val nativeName = obj.optString("nativeName", "").takeIf { it != "null" }.orEmpty()
                val primary = eng.ifBlank { romaji }
                if (id.isNotBlank() && primary.isNotBlank()) {
                    cands.add(
                        MatchCandidate(
                            primaryTitle = primary,
                            alternateTitles = listOfNotNull(
                                romaji.takeIf { it.isNotBlank() && it != primary },
                                nativeName.takeIf { it.isNotBlank() }
                            )
                        )
                    )
                    candIds.add(id)
                }
            }
            val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, matchFormat, cands, minScore = minScore)
            if (bestIdx >= 0) return candIds[bestIdx]
        }
        return null
    }

    private fun fetchEpisodeSources(
        client: okhttp3.OkHttpClient,
        showId: String,
        epNumber: Int,
        translationType: String
    ): List<StreamServerOption> {
        val vars = JSONObject().apply {
            put("showId", showId)
            put("translationType", translationType)
            put("episodeString", epNumber.toString())
        }
        val res = postGql(client, EPISODE_GQL, vars) ?: return emptyList()
        val sourceUrls = res.optJSONObject("data")
            ?.optJSONObject("episode")
            ?.optJSONArray("sourceUrls") ?: return emptyList()

        val options = ArrayList<StreamServerOption>()
        for (i in 0 until sourceUrls.length()) {
            val obj = sourceUrls.optJSONObject(i) ?: continue
            val sourceName = obj.optString("sourceName", "Server ${i + 1}")
            val rawUrl = obj.optString("sourceUrl", "")
            if (rawUrl.isBlank()) continue

            val decoded = decodeSourceUrl(rawUrl)
            if (decoded.startsWith("https://allanime.day/apivtwo/clock")) {
                extractClockLinks(client, decoded, sourceName, translationType, options)
            } else if (decoded.startsWith("http")) {
                val low = decoded.lowercase(Locale.US)
                if (low.contains(".mp4") || low.contains(".m3u8") ||
                    low.contains("wixmp") || low.contains("sharepoint") || low.contains("fast4speed")
                ) {
                    options.add(
                        StreamServerOption(
                            name = "AllAnime · $sourceName",
                            url = decoded,
                            quality = "HD",
                            category = translationType,
                            headers = mapOf("Referer" to "$REFERER/"),
                            isHls = low.contains(".m3u8"),
                            isWebEmbed = false
                        )
                    )
                }
            }
        }
        return options.sortedWith(
            compareByDescending<StreamServerOption> { it.quality.contains("1080") }
                .thenByDescending { it.quality.contains("720") }
        )
    }

    private fun extractClockLinks(
        client: okhttp3.OkHttpClient,
        clockUrl: String,
        sourceName: String,
        category: String,
        out: MutableList<StreamServerOption>
    ) {
        val jsonUrl = if (clockUrl.endsWith("/clock")) "$clockUrl.json" else clockUrl.replace("/clock?", "/clock.json?")
        val req = Request.Builder()
            .url(jsonUrl)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", "$REFERER/")
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return
                val links = JSONObject(resp.body!!.string()).optJSONArray("links") ?: JSONArray()
                for (i in 0 until links.length()) {
                    val item = links.optJSONObject(i) ?: continue
                    val link = item.optString("link", "").trim()
                    if (!link.startsWith("http")) continue
                    val resStr = item.optString("resolutionStr", "").ifBlank { if (item.optBoolean("hls", false)) "HLS" else "HD" }
                    val isHls = item.optBoolean("hls", false) || link.contains(".m3u8", true)
                    val hdrMap = HashMap<String, String>()
                    item.optJSONObject("headers")?.let { hObj ->
                        hObj.keys().forEach { k ->
                            val v = hObj.optString(k, "")
                            if (v.isNotBlank()) hdrMap[k] = v
                        }
                    }
                    out.add(
                        StreamServerOption(
                            name = "AllAnime · $sourceName",
                            url = link,
                            quality = resStr,
                            category = category,
                            headers = hdrMap,
                            isHls = isHls,
                            isWebEmbed = false
                        )
                    )
                }
            }
        }
    }

    private fun decodeSourceUrl(raw: String): String {
        if (!raw.startsWith("--")) return raw
        val hex = raw.removePrefix("--")
        val sb = StringBuilder(hex.length / 2)
        var i = 0
        while (i + 1 < hex.length) {
            val byteVal = hex.substring(i, i + 2).toIntOrNull(16)
            if (byteVal != null) {
                sb.append((byteVal xor 0x38).toChar())
            }
            i += 2
        }
        val path = sb.toString()
        return when {
            path.startsWith("http") -> path
            path.startsWith("/") -> "https://allanime.day$path"
            else -> "https://allanime.day/$path"
        }
    }



    private fun postGql(client: okhttp3.OkHttpClient, query: String, variables: JSONObject): JSONObject? {
        val body = JSONObject().apply {
            put("query", query)
            put("variables", variables)
        }.toString().toRequestBody(JSON_MT)

        val req = Request.Builder()
            .url(API_URL)
            .post(body)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", REFERER)
            .header("Content-Type", "application/json")
            .build()

        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                JSONObject(resp.body!!.string())
            }
        }.getOrNull()
    }
}
