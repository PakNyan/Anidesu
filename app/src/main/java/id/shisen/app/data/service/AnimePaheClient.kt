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
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Klien AnimePahe (Kwik HLS Multi-Resolusi) dengan API JSON pencarian/rilis dan pembongkar JS Dean Edwards.
 */
object AnimePaheClient {
    private val MIRRORS = listOf("https://animepahe.ru", "https://animepahe.si", "https://animepahe.org")
    private val sessionCache = ConcurrentHashMap<String, Pair<String, String>>() // slug -> (base, session)

    private data class PahePlayServer(
        val embedUrl: String,
        val quality: String,
        val fansub: String,
        val audio: String
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        sessionCache[anime.slug]?.let { (cachedBase, cachedSession) ->
            resolveFromSession(client, cachedBase, cachedSession, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val showSession = findShowSession(client, base, titles, anime.format) ?: continue
            if (anime.slug.isNotBlank()) sessionCache[anime.slug] = base to showSession
            resolveFromSession(client, base, showSession, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromSession(
        client: OkHttpClient,
        base: String,
        showSession: String,
        epNumber: Int
    ): StreamSource? {
        val epSession = findEpisodeSession(client, base, showSession, epNumber) ?: return null
        val playUrl = "$base/play/$showSession/$epSession"
        val playHtml = fetchText(client, playUrl, "$base/") ?: return null
        val servers = parsePlayEmbedButtons(playHtml)
        if (servers.isEmpty()) return null

        val sortedServers = servers.sortedWith(
            compareBy<PahePlayServer> { if (it.audio.equals("eng", true)) 1 else 0 }
                .thenByDescending { it.quality.removeSuffix("p").toIntOrNull() ?: 0 }
        )

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for (srv in sortedServers.take(4)) {
            val kwikHtml = fetchText(client, srv.embedUrl, playUrl) ?: continue
            val m3u8Url = extractKwikHlsUrl(kwikHtml) ?: continue
            val kwikOrigin = Regex("^(https?://[^/]+)").find(srv.embedUrl)?.groupValues?.get(1) ?: "https://kwik.si"
            val hdrs = mapOf("Referer" to "$kwikOrigin/", "Origin" to kwikOrigin)
            val audioTag = if (srv.audio.equals("eng", true)) " (Dub)" else ""
            val name = buildString {
                append("AnimePahe · Kwik ").append(srv.quality)
                if (srv.fansub.isNotBlank()) append(" [").append(srv.fansub).append(']')
                append(audioTag)
            }
            val isHls = m3u8Url.contains(".m3u8", true)
            options.add(
                StreamServerOption(
                    name = name,
                    url = m3u8Url,
                    quality = srv.quality,
                    category = if (srv.audio.equals("eng", true)) "dub" else "sub",
                    headers = hdrs,
                    isHls = isHls,
                    isWebEmbed = false
                )
            )
            if (primary == null) {
                primary = StreamSource(
                    url = m3u8Url,
                    isHls = isHls,
                    quality = srv.quality,
                    serverName = name,
                    headers = hdrs,
                    tierLabel = name,
                    isWebEmbed = false
                )
            }
        }

        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findShowSession(
        client: OkHttpClient,
        base: String,
        titles: List<String>,
        format: String
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val body = fetchText(client, "$base/api?m=search&q=$encoded", "$base/") ?: continue
            matchShowSessionFromSearchJson(body, titles, format)?.let { return it }
        }
        return null
    }

    private fun findEpisodeSession(
        client: OkHttpClient,
        base: String,
        showSession: String,
        epNumber: Int
    ): String? {
        val page1Body = fetchText(
            client,
            "$base/api?m=release&id=$showSession&sort=episode_asc&page=1",
            "$base/anime/$showSession"
        ) ?: return null
        extractEpisodeSessionFromReleaseJson(page1Body, epNumber)?.let { return it }

        val perPage = runCatching { JSONObject(page1Body).optInt("per_page", 30) }.getOrDefault(30).coerceAtLeast(1)
        val lastPage = runCatching { JSONObject(page1Body).optInt("last_page", 1) }.getOrDefault(1).coerceAtLeast(1)
        val targetPage = ((epNumber - 1) / perPage) + 1
        if (targetPage in 2..lastPage) {
            val pageBody = fetchText(
                client,
                "$base/api?m=release&id=$showSession&sort=episode_asc&page=$targetPage",
                "$base/anime/$showSession"
            ) ?: return null
            extractEpisodeSessionFromReleaseJson(pageBody, epNumber)?.let { return it }
        }
        return null
    }

    private fun fetchText(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .header("Cookie", "__ddg1_=; __ddg2_=")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) null else resp.body!!.string()
            }
        }.getOrNull()
    }

    internal fun matchShowSessionFromSearchJson(
        searchJson: String,
        targetTitles: List<String>,
        targetFormat: String
    ): String? {
        return runCatching {
            val arr = JSONObject(searchJson).optJSONArray("data") ?: return null
            val cands = ArrayList<MatchCandidate>()
            val sessions = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val session = obj.optString("session", "").trim()
                val title = obj.optString("title", "").trim()
                val fmt = obj.optString("type", "").trim()
                if (session.isNotBlank() && title.isNotBlank()) {
                    cands.add(MatchCandidate(primaryTitle = title, format = fmt))
                    sessions.add(session)
                }
            }
            val bestIdx = TitleMatcher.findBestAnimeMatchIndex(targetTitles, targetFormat, cands, minScore = 0.55)
            if (bestIdx >= 0) sessions[bestIdx] else null
        }.getOrNull()
    }

    internal fun extractEpisodeSessionFromReleaseJson(releaseJson: String, epNumber: Int): String? {
        return runCatching {
            val arr = JSONObject(releaseJson).optJSONArray("data") ?: return null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val ep = obj.optDouble("episode", -1.0)
                if (ep.toInt() == epNumber && ep - ep.toInt() < 0.01) {
                    val sess = obj.optString("session", "").trim()
                    if (sess.isNotBlank()) return sess
                }
            }
            null
        }.getOrNull()
    }

    private fun parsePlayEmbedButtons(html: String): List<PahePlayServer> {
        val doc = Jsoup.parse(html)
        val out = ArrayList<PahePlayServer>()
        for (btn in doc.select("#resolutionMenu button[data-src], button[data-src*=kwik]")) {
            val src = btn.attr("data-src").trim()
            if (!src.startsWith("http")) continue
            val resRaw = btn.attr("data-resolution").trim()
            val quality = when {
                resRaw.isNotBlank() && resRaw.all(Char::isDigit) -> "${resRaw}p"
                resRaw.isNotBlank() -> resRaw
                else -> "720p"
            }
            out.add(
                PahePlayServer(
                    embedUrl = src,
                    quality = quality,
                    fansub = btn.attr("data-fansub").trim(),
                    audio = btn.attr("data-audio").trim().lowercase(Locale.US).ifBlank { "jpn" }
                )
            )
        }
        return out
    }

    internal fun extractKwikHlsUrl(html: String): String? {
        val directRe = Regex("""https?://[^"'\s<>]+\.m3u8[^"'\s<>]*""", RegexOption.IGNORE_CASE)
        directRe.find(html.replace("\\/", "/"))?.value?.let { return it }

        val packedMatch = PACKED_JS_REGEX.find(html) ?: return null
        val payload = packedMatch.groupValues[1]
        val radix = packedMatch.groupValues[2].toIntOrNull()?.coerceIn(2, 62) ?: 36
        val count = packedMatch.groupValues[3].toIntOrNull()?.coerceAtLeast(0) ?: 0
        val dict = packedMatch.groupValues[4].split('|')
        val unpacked = unpackDeanEdwards(payload, radix, count, dict)
        return directRe.find(unpacked.replace("\\/", "/"))?.value
    }

    internal fun unpackDeanEdwards(
        payload: String,
        radix: Int,
        count: Int,
        dict: List<String>
    ): String {
        val lookup = HashMap<String, String>(count)
        for (c in (count - 1) downTo 0) {
            val token = encodeBase(c, radix)
            val word = dict.getOrNull(c)?.takeIf { it.isNotEmpty() } ?: token
            lookup[token] = word
        }
        return Regex("\\b\\w+\\b").replace(payload) { mr ->
            lookup[mr.value] ?: mr.value
        }
    }

    private fun encodeBase(value: Int, radix: Int): String {
        val prefix = if (value < radix) "" else encodeBase(value / radix, radix)
        val rem = value % radix
        val suffix = if (rem > 35) {
            (rem + 29).toChar().toString()
        } else {
            rem.toString(radix.coerceIn(2, 36))
        }
        return prefix + suffix
    }

    private val PACKED_JS_REGEX = Regex(
        """\}\s*\(\s*'((?:\\'|[^'])*)'\s*,\s*(\d+)\s*,\s*(\d+)\s*,\s*'((?:\\'|[^'])*)'\s*\.split\(\s*'\|'\s*\)""",
        RegexOption.DOT_MATCHES_ALL
    )
}
