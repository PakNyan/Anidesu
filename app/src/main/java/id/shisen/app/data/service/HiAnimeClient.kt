package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.TitleMatcher
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object HiAnimeClient {
    private const val PRIMARY_HI_BASE = "https://hianime.at"
    private val LEGACY_MIRRORS = listOf("https://hianime.to", "https://hianimez.to", "https://hianime.sx")
    private val MEGAPLAY_ORIGINS = listOf("https://megaplay.buzz")

    // Megaplay AES-256-CBC: 32-byte key ("i?LMTAx0Q6,:}50U" + 16 zero bytes), 16-byte IV ("W0;27ToaUpl_P%'c")
    private val AES_KEY = ByteArray(32).apply {
        val prefix = "i?LMTAx0Q6,:}50U".toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(prefix, 0, this, 0, prefix.size)
    }
    private val AES_IV = "W0;27ToaUpl_P%'c".toByteArray(StandardCharsets.US_ASCII)

    fun resolveEpisode(
        anime: Anime,
        epNumber: Int,
        allowDubFallback: Boolean = false
    ): StreamSource? {
        val titles = anime.allSearchTitles()
        val cachedSlug = PlaybackDataHolder.getHiAnimeSlug(anime.slug)

        // 1) Primary: backend_reference/api/hianime.py (hianime.at /api/theme/episode/* + data-hash)
        resolveFromHiAt(anime, epNumber, titles, cachedSlug, allowDubFallback)?.let { return it }

        // 2) Secondary: Legacy HiAnime mirrors (/ajax/v2/episode/*)
        for (mirror in LEGACY_MIRRORS) {
            resolveFromLegacyMirror(mirror, anime, epNumber, titles, cachedSlug, allowDubFallback)?.let { return it }
        }
        return null
    }

    private fun resolveFromHiAt(
        anime: Anime,
        epNumber: Int,
        titles: List<String>,
        cachedSlug: String?,
        allowDubFallback: Boolean
    ): StreamSource? {
        return runCatching {
            val slug = cachedSlug ?: findAnimeSlug(PRIMARY_HI_BASE, anime, titles) ?: return null
            PlaybackDataHolder.putHiAnimeSlug(anime.slug, slug)
            val numericId = slug.substringAfterLast('-').takeIf { it.all(Char::isDigit) } ?: return null

            val episodesRaw = ajaxGet("$PRIMARY_HI_BASE/api/theme/episode/list/$numericId", "$PRIMARY_HI_BASE/")
                ?: return null
            val epId = extractEpisodeId(episodesRaw, epNumber) ?: return null

            val serversHtml = ajaxGet("$PRIMARY_HI_BASE/api/theme/episode/servers?episodeId=$epId", "$PRIMARY_HI_BASE/")
                ?: return null
            val parsedServers = parseThemeServers(serversHtml)
            if (parsedServers.isEmpty()) return null

            val ordered = parsedServers.sortedBy { s ->
                val e = s.embedUrl.lowercase()
                val n = s.name.lowercase()
                val catScore = if (s.category == "sub") 0 else 10
                val hostScore = when {
                    e.contains("megaplay") || n.contains("megaplay") -> 9999
                    e.contains("vidtube") || n.contains("vidplay") -> 0
                    e.contains("zokoanime") || n.contains("zoko") -> 2
                    else -> 10
                }
                catScore + hostScore
            }

            val targets = if (allowDubFallback) ordered else ordered.filter { it.category != "dub" }.ifEmpty { ordered }
            val pool = Executors.newFixedThreadPool(minOf(4, maxOf(1, targets.size)))
            try {
                val ecs = ExecutorCompletionService<Pair<ThemeServer, StreamSource?>?>(pool)
                targets.forEach { srv ->
                    ecs.submit(Callable {
                        val resolved = resolveEmbedUrl(srv.embedUrl, "$PRIMARY_HI_BASE/", srv.name)
                        srv to resolved
                    })
                }
                var primarySource: StreamSource? = null
                val collectedServers = ArrayList<StreamServerOption>()
                val deadline = System.currentTimeMillis() + 3200L
                for (i in targets.indices) {
                    val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(80L)
                    val fut = ecs.poll(rem, TimeUnit.MILLISECONDS) ?: break
                    val pair = runCatching { fut.get() }.getOrNull() ?: continue
                    val srv = pair.first
                    val resolved = pair.second ?: continue
                    val isDub = srv.category == "dub"
                    val labelSuffix = if (isDub) " (Dub)" else ""
                    val isMegaplay = srv.embedUrl.contains("megaplay", true) || srv.name.contains("megaplay", true)
                    val displayName = if (isMegaplay) "HiAnime · MegaPlay (Alternatif Terakhir)$labelSuffix"
                        else "HiAnime · ${srv.name}$labelSuffix"

                    collectedServers.add(
                        StreamServerOption(
                            name = displayName,
                            url = resolved.url,
                            quality = resolved.quality,
                            category = srv.category,
                            headers = resolved.headers,
                            isHls = resolved.isHls,
                            isWebEmbed = false
                        )
                    )
                    if (primarySource == null && !isMegaplay && (allowDubFallback || !isDub)) {
                        primarySource = resolved.copy(
                            serverName = displayName,
                            tierLabel = displayName
                        )
                        // Fast return once non-megaplay sub source succeeds
                        break
                    }
                }
                if (primarySource == null && collectedServers.isNotEmpty()) {
                    val first = collectedServers.first()
                    primarySource = StreamSource(
                        url = first.url,
                        quality = first.quality,
                        serverName = first.name,
                        headers = first.headers,
                        isHls = first.isHls,
                        tierLabel = first.name
                    )
                }

                primarySource?.copy(
                    alternateServers = collectedServers.distinctBy { it.url }
                )
            } finally {
                pool.shutdownNow()
            }
        }.getOrNull()
    }

    private fun resolveFromLegacyMirror(
        mirror: String,
        anime: Anime,
        epNumber: Int,
        titles: List<String>,
        cachedSlug: String?,
        allowDubFallback: Boolean
    ): StreamSource? {
        return runCatching {
            val slug = cachedSlug ?: findAnimeSlug(mirror, anime, titles) ?: return null
            PlaybackDataHolder.putHiAnimeSlug(anime.slug, slug)
            val numericId = slug.substringAfterLast('-').takeIf { it.all(Char::isDigit) } ?: return null

            val episodesHtml = ajaxGet("$mirror/ajax/v2/episode/list/$numericId", mirror) ?: return null
            val epId = extractEpisodeId(episodesHtml, epNumber) ?: return null

            val serversHtml = ajaxGet("$mirror/ajax/v2/episode/servers?episodeId=$epId", mirror) ?: return null
            val serverIds = extractLegacyServerIds(serversHtml)
            var primarySource: StreamSource? = null
            val collectedServers = ArrayList<StreamServerOption>()

            for ((serverName, sId) in serverIds) {
                val isDub = serverName.contains("(Dub)", true)
                val srcJson = ajaxGet("$mirror/ajax/v2/episode/sources?id=$sId", mirror) ?: continue
                val embedLink = runCatching { JSONObject(srcJson).optString("link", "") }.getOrDefault("")
                if (!embedLink.startsWith("http")) continue

                val cat = if (isDub) "dub" else "sub"
                val resolved = resolveEmbedUrl(embedLink, "$mirror/", serverName)
                if (resolved != null) {
                    collectedServers.add(
                        StreamServerOption(
                            name = "HiAnime · $serverName",
                            url = resolved.url,
                            quality = resolved.quality,
                            category = cat,
                            headers = resolved.headers,
                            isHls = resolved.isHls,
                            isWebEmbed = false
                        )
                    )
                    if (primarySource == null && (allowDubFallback || !isDub)) {
                        primarySource = resolved
                    }
                }
            }

            primarySource?.copy(
                alternateServers = collectedServers.distinctBy { it.url }
            )
        }.getOrNull()
    }

    private fun resolveEmbedUrl(embedLink: String, referer: String, serverName: String): StreamSource? {
        val low = embedLink.lowercase()
        return when {
            low.contains("zokoanime") || low.contains("vidtube") || serverName.contains("vidplay", true) ->
                ZokoAnimeParser.parseEmbedUrl(embedLink, referer)
            low.contains("megacloud") ->
                extractMegaCloudSource(embedLink, serverName)
            else ->
                extractMegaplaySource(embedLink, referer, serverName)
        }
    }

    private data class ThemeServer(val name: String, val category: String, val embedUrl: String)

    private fun parseThemeServers(rawHtml: String): List<ThemeServer> {
        val html = rawHtml.replace("\\\"", "\"")
        val doc = Jsoup.parse(html)
        val out = ArrayList<ThemeServer>()
        for (el in doc.select(".server-item")) {
            val type = el.attr("data-type").lowercase().ifBlank { "sub" }
            val hash = el.attr("data-hash").trim()
            val name = el.attr("data-server-name").ifBlank { el.text().trim() }.ifBlank { "Server" }
            if (hash.isBlank()) continue
            val decoded = runCatching {
                String(Base64.decode(hash, Base64.DEFAULT), StandardCharsets.UTF_8).trim()
            }.getOrNull().orEmpty()
            if (decoded.startsWith("http")) {
                out.add(ThemeServer(name = name, category = if (type == "dub") "dub" else "sub", embedUrl = decoded))
            }
        }
        return out
    }

    private fun extractMegaCloudSource(embedUrl: String, serverName: String): StreamSource? {
        val dataId = embedUrl.substringAfterLast('/').substringBefore('?').takeIf { it.isNotBlank() }
            ?: return null
        val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1) ?: return null
        val endpoints = listOf(
            "$origin/embed-2/v2/e-1/getSources?id=$dataId",
            "$origin/embed-2/ajax/e-1/getSources?id=$dataId"
        )
        for (apiUrl in endpoints) {
            val req = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", embedUrl)
                .build()
            runCatching {
                HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val obj = JSONObject(resp.body!!.string())
                    val sourcesAny = obj.opt("sources")
                    val m3u8Url = when (sourcesAny) {
                        is JSONArray -> sourcesAny.optJSONObject(0)?.optString("file", "").orEmpty()
                        is JSONObject -> sourcesAny.optString("file", "")
                        else -> ""
                    }
                    if (m3u8Url.isNotBlank()) {
                        val subs = parseTracksJson(obj.optJSONArray("tracks"), origin)
                        val intro = obj.optJSONObject("intro")
                        val outro = obj.optJSONObject("outro")
                        return StreamSource(
                            url = m3u8Url,
                            isHls = true,
                            quality = "HD",
                            serverName = serverName,
                            headers = mapOf("Referer" to "$origin/", "Origin" to origin),
                            subtitles = subs,
                            introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                            introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                            outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                            outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                            tierLabel = "HiAnime · $serverName"
                        )
                    }
                }
            }
        }
        return null
    }

    private fun findAnimeSlug(mirror: String, anime: Anime, titles: List<String>): String? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val searchQueries = TitleMatcher.buildCleanSearchQueries(titles).take(2)
        val poolCandidates = ArrayList<id.shisen.app.util.MatchCandidate>()
        val poolSlugs = ArrayList<String>()
        val seenSlugs = HashSet<String>()

        for (q in searchQueries) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url("$mirror/search?keyword=$encoded")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val doc = Jsoup.parse(resp.body!!.string(), mirror)
                    val cards = doc.select(".film_list-wrap .flw-item, .flw-item")
                    val candList = ArrayList<id.shisen.app.util.MatchCandidate>()
                    val candSlugs = ArrayList<String>()
                    for (c in cards) {
                        val a = c.selectFirst(".film-name a.dynamic-name, .film-name a") ?: continue
                        val primaryName = a.attr("title").ifBlank { a.text() }.trim()
                        val jname = a.attr("data-jname").trim()
                        val cardFormat = c.selectFirst(".fd-infor .fdi-item")?.text().orEmpty().trim()
                        var href = a.attr("href").trimStart('/').substringBefore('?')
                        if (href.startsWith("http")) {
                            href = Regex("^https?://[^/]+/(.+)$").find(href)?.groupValues?.get(1).orEmpty()
                        }
                        if (href.startsWith("watch/")) href = href.removePrefix("watch/")
                        val display = primaryName.ifBlank { jname }
                        if (display.isNotBlank() && href.isNotBlank() && !href.contains("hentai", true)) {
                            val cand = id.shisen.app.util.MatchCandidate(
                                primaryTitle = display,
                                alternateTitles = listOfNotNull(jname.takeIf { it.isNotBlank() && it != display }),
                                format = cardFormat
                            )
                            candList.add(cand)
                            candSlugs.add(href)
                            if (seenSlugs.add(href)) {
                                poolCandidates.add(cand)
                                poolSlugs.add(href)
                            }
                        }
                    }
                    // High-confidence early exit only on strong match
                    val exactIdx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, candList, minScore = 0.80)
                    if (exactIdx >= 0) return candSlugs[exactIdx]
                }
            }
        }
        val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, anime.format, poolCandidates, minScore = 0.70)
        return if (bestIdx >= 0) poolSlugs[bestIdx] else null
    }

    private fun ajaxGet(url: String, referer: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer)
            .build()
        return runCatching {
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                val raw = resp.body!!.string()
                val startObj = raw.indexOf('{')
                val trimmed = if (startObj >= 0 && raw.contains("\"html\"")) raw.substring(startObj) else raw.trim()
                if (trimmed.startsWith("{")) {
                    val obj = JSONObject(trimmed)
                    if (obj.has("html")) obj.optString("html", "") else raw
                } else raw
            }
        }.getOrNull()
    }

    private fun extractEpisodeId(html: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html)
        val links = doc.select("a.ssl-item.ep-item, [data-number][data-id]")
        for (a in links) {
            val num = a.attr("data-number").toIntOrNull()
            if (num == epNumber) return a.attr("data-id").takeIf { it.isNotBlank() }
        }
        if (epNumber == 1 && links.size == 1) {
            return links[0].attr("data-id").takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun extractLegacyServerIds(html: String): List<Pair<String, String>> {
        val doc = Jsoup.parse(html)
        val list = ArrayList<Pair<String, String>>()
        for (item in doc.select(".servers-sub .server-item")) {
            val id = item.attr("data-id")
            val name = item.text().trim().ifEmpty { "HD-1" }
            if (id.isNotBlank()) list.add(name to id)
        }
        for (item in doc.select(".servers-dub .server-item")) {
            val id = item.attr("data-id")
            val name = "${item.text().trim().ifEmpty { "HD-1" }} (Dub)"
            if (id.isNotBlank()) list.add(name to id)
        }
        return list
    }

    fun extractMegaplaySource(embedUrl: String, referer: String, serverName: String = "HD-1"): StreamSource? {
        val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1)
            ?: MEGAPLAY_ORIGINS.first()

        // Following hianime.py _try_megaplay: fetch embed page to extract data-id="(\d+)"
        val htmlDataId = runCatching {
            val pageReq = Request.Builder()
                .url(embedUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer.ifBlank { "$PRIMARY_HI_BASE/" })
                .build()
            HttpClientProvider.getClient().newCall(pageReq).execute().use { r ->
                if (!r.isSuccessful || r.body == null) null
                else Regex("""data-id="(\d+)"""").find(r.body!!.string())?.groupValues?.get(1)
            }
        }.getOrNull()

        val dataId = htmlDataId
            ?: embedUrl.substringAfterLast('/').substringBefore('?').takeIf { it.all(Char::isDigit) && it.isNotBlank() }
            ?: return null

        for (path in listOf("getSourcesNew", "getSources")) {
            val apiUrl = "$origin/stream/$path?id=$dataId"
            val req = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", embedUrl)
                .build()
            runCatching {
                HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val obj = JSONObject(resp.body!!.string())
                    var m3u8Url = ""
                    val sourcesAny = obj.opt("sources")
                    when (sourcesAny) {
                        is JSONObject -> m3u8Url = sourcesAny.optString("file", "")
                        is JSONArray -> m3u8Url = sourcesAny.optJSONObject(0)?.optString("file", "").orEmpty()
                        is String -> m3u8Url = parseDecryptedMaster(decryptMegaplayPayload(sourcesAny))
                    }
                    if (m3u8Url.isBlank()) {
                        val enc = obj.optString("enc", "")
                        if (enc.isNotBlank()) {
                            m3u8Url = parseDecryptedMaster(decryptMegaplayPayload(enc))
                        }
                    }
                    if (m3u8Url.startsWith("/")) m3u8Url = origin + m3u8Url

                    if (m3u8Url.isNotBlank()) {
                        val subs = parseTracksJson(obj.optJSONArray("tracks"), origin)
                        val intro = obj.optJSONObject("intro")
                        val outro = obj.optJSONObject("outro")
                        return StreamSource(
                            url = m3u8Url,
                            isHls = true,
                            quality = "HD",
                            serverName = serverName,
                            headers = mapOf("Referer" to "$origin/", "Origin" to origin),
                            subtitles = subs,
                            introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                            introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                            outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                            outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                            tierLabel = "HiAnime · $serverName"
                        )
                    }
                }
            }
        }
        return null
    }

    private fun parseDecryptedMaster(dec: String): String {
        val trimmed = dec.trim()
        return when {
            trimmed.startsWith("[") -> JSONArray(trimmed).optJSONObject(0)?.optString("file", "").orEmpty()
            trimmed.startsWith("{") -> JSONObject(trimmed).optString("file", "")
            else -> ""
        }
    }

    private fun parseTracksJson(tracks: JSONArray?, origin: String): List<SubtitleTrack> {
        val subs = ArrayList<SubtitleTrack>()
        if (tracks == null) return subs
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val kind = t.optString("kind", "")
            if (kind.equals("thumbnails", true) || kind.equals("video", true)) continue
            var file = t.optString("src", t.optString("file", t.optString("url", "")))
            if (file.startsWith("//")) file = "https:$file"
            else if (file.startsWith("/")) file = origin + file
            val label = t.optString("label", t.optString("lang", ""))
            if (file.startsWith("http")) {
                subs.add(
                    SubtitleTrack(
                        url = file,
                        lang = when {
                            label.contains("Indones", true) || t.optString("lang").equals("id", true) -> "id"
                            label.contains("Eng", true) || t.optString("lang").equals("en", true) -> "en"
                            else -> label
                        },
                        label = label,
                        isDefault = t.optBoolean("default", false)
                    )
                )
            }
        }
        return subs
    }

    private fun decryptMegaplayPayload(cipherB64: String): String {
        var norm = cipherB64.trim().replace('-', '+').replace('_', '/')
        val rem = norm.length % 4
        if (rem != 0) norm += "=".repeat(4 - rem)
        val encrypted = Base64.decode(norm, Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(AES_KEY, "AES"), IvParameterSpec(AES_IV))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }
}
