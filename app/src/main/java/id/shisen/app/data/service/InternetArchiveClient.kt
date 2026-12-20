package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

object InternetArchiveClient {
    private val CURATED_SLUGS = mapOf(
        "bakugan battle brawlers" to "bakugan-battle-brawlers-episode-list",
        "eyeshield 21" to "eyeshield-21-complete"
    )

    fun shouldPreferRawArchiveOverAggregator(anime: Anime): Boolean {
        val t = "${anime.title} ${anime.romajiTitle} ${anime.englishTitle}".lowercase(Locale.US)
        return t.contains("bakugan battle brawlers") || t.contains("dinosaur king")
    }

    fun isClassicOrMovieAnime(anime: Anime): Boolean =
        (anime.seasonYear in 1950..2010) || anime.format.equals("MOVIE", true)

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val titles = anime.allSearchTitles()
        val isMovie = anime.format.equals("MOVIE", true)
        val curatedId = titles.firstNotNullOfOrNull { t ->
            CURATED_SLUGS.entries.firstOrNull { t.lowercase(Locale.US).contains(it.key) }?.value
        }
        val identifiers = buildList {
            if (curatedId != null) add(curatedId)
            titles.firstOrNull()?.let { q ->
                val enc = URLEncoder.encode("title:(\"$q\") AND mediatype:(movies)", "UTF-8")
                val searchUrl = "https://archive.org/advancedsearch.php?q=$enc&fl[]=identifier&rows=3&output=json"
                runCatching {
                    client.newCall(Request.Builder().url(searchUrl).build()).execute().use { resp ->
                        if (resp.isSuccessful && resp.body != null) {
                            val docs = JSONObject(resp.body!!.string())
                                .optJSONObject("response")?.optJSONArray("docs")
                            if (docs != null) {
                                for (i in 0 until docs.length()) {
                                    docs.optJSONObject(i)?.optString("identifier", "")
                                        ?.takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                        }
                    }
                }
            }
        }.distinct()

        for (ident in identifiers) {
            runCatching {
                val metaUrl = "https://archive.org/metadata/$ident"
                client.newCall(Request.Builder().url(metaUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val options = parseArchiveMediaFiles(resp.body!!.string(), ident, epNumber, isMovie)
                    val primary = options.firstOrNull() ?: return@use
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
            }
        }
        return null
    }

    internal fun parseArchiveMediaFiles(
        metadataJson: String,
        identifier: String,
        epNumber: Int,
        isMovie: Boolean
    ): List<StreamServerOption> {
        val files = runCatching { JSONObject(metadataJson).optJSONArray("files") }.getOrNull()
            ?: return emptyList()
        val epPad = String.format(Locale.US, "%02d", epNumber)
        val allVideos = ArrayList<Pair<String, Boolean>>() // name to isHls

        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name", "").trim()
            if (name.isBlank()) continue
            val low = name.lowercase(Locale.US)
            val isHls = low.endsWith(".m3u8")
            val isDirect = low.endsWith(".mp4") || low.endsWith(".mkv")
            if (!isHls && !isDirect) continue
            allVideos.add(name to isHls)
        }
        if (allVideos.isEmpty()) return emptyList()

        val matched = allVideos.filter { (name, _) ->
            name.contains(epPad) ||
                name.contains(" $epNumber") ||
                name.contains("E$epNumber", ignoreCase = true) ||
                name.contains("ep$epNumber", ignoreCase = true)
        }.ifEmpty {
            if (isMovie && epNumber == 1) allVideos else emptyList()
        }

        return matched
            .sortedWith(compareByDescending<Pair<String, Boolean>> { it.second }.thenBy { it.first })
            .map { (name, isHls) ->
                val encName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                val label = if (isHls) "Archive.org · HLS" else "Archive.org · Direct"
                StreamServerOption(
                    name = label,
                    url = "https://archive.org/download/$identifier/$encName",
                    quality = if (isHls) "HLS" else "Archive",
                    category = "sub",
                    headers = mapOf("Referer" to "https://archive.org/"),
                    isHls = isHls,
                    isWebEmbed = false
                )
            }
            .distinctBy { it.url }
    }
}
