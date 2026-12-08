package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

object InternetArchiveClient {
    private val CURATED_SLUGS = mapOf(
        "bakugan battle brawlers" to "bakugan-battle-brawlers-episode-list",
        "eyeshield 21" to "eyeshield-21-complete"
    )

    fun shouldPreferRawArchiveOverAggregator(anime: Anime): Boolean {
        val t = "${anime.title} ${anime.romajiTitle} ${anime.englishTitle}".lowercase(Locale.US)
        return t.contains("bakugan battle brawlers") || t.contains("dinosaur king")
    }

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient()
        val titles = anime.allSearchTitles()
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
        }

        val epPad = String.format(Locale.US, "%02d", epNumber)
        for (ident in identifiers) {
            runCatching {
                val metaUrl = "https://archive.org/metadata/$ident"
                client.newCall(Request.Builder().url(metaUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val files = JSONObject(resp.body!!.string()).optJSONArray("files") ?: return@use
                    for (i in 0 until files.length()) {
                        val f = files.optJSONObject(i) ?: continue
                        val name = f.optString("name", "")
                        val low = name.lowercase(Locale.US)
                        if (!(low.endsWith(".mp4") || low.endsWith(".mkv"))) continue
                        if (name.contains(epPad) || name.contains(" $epNumber") || name.contains("E$epNumber", true)) {
                            val encName = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                            return StreamSource(
                                url = "https://archive.org/download/$ident/$encName",
                                isHls = false,
                                quality = "Archive",
                                serverName = "Internet Archive",
                                tierLabel = "Archive.org (Tier 4)"
                            )
                        }
                    }
                }
            }
        }
        return null
    }
}
