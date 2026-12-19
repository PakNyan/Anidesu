package id.shisen.app.data.service

import android.net.Uri
import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Klien KickAssAnime (1080p HLS · Multi-Sub) dengan rotasi mirror dan dekripsi player.
 */
object KickAssAnimeClient {
    private val MIRRORS = listOf(
        "https://kickassanime.am",
        "https://kaa.mx",
        "https://kickassanime.mx",
        "https://kickass-anime.ru"
    )
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()
    private val showSlugCache = ConcurrentHashMap<String, Pair<String, String>>() // anime.slug -> (base, showSlug)

    private val SERVER_PRIORITY = listOf("vidstreaming", "birdstreaming", "duckstreaming", "catstreaming", "sapphire", "ruby")

    data class ParsedServer(
        val name: String,
        val shortName: String,
        val srcUrl: String
    )

    data class ExtractedMedia(
        val streamUrl: String,
        val isHls: Boolean,
        val quality: String,
        val subtitles: List<SubtitleTrack>,
        val headers: Map<String, String>
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()

        val cached = showSlugCache[anime.slug]
        if (cached != null) {
            resolveFromMirror(client, cached.first, cached.second, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val showSlug = findShowSlug(client, base, anime, titles) ?: continue
            if (anime.slug.isNotBlank()) showSlugCache[anime.slug] = base to showSlug
            resolveFromMirror(client, base, showSlug, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromMirror(
        client: OkHttpClient,
        base: String,
        showSlug: String,
        epNumber: Int
    ): StreamSource? {
        val epSlug = findEpisodeSlug(client, base, showSlug, epNumber) ?: return null
        val epDetailJson = getJsonString(client, "$base/api/show/$showSlug/episode/$epSlug", "$base/$showSlug/$epSlug")
            ?: return null

        val servers = parseEpisodeServers(epDetailJson, base)
        if (servers.isEmpty()) return null

        val sortedServers = servers.sortedBy { srv ->
            val low = "${srv.name} ${srv.shortName}".lowercase(Locale.US)
            val idx = SERVER_PRIORITY.indexOfFirst { low.contains(it) }
            if (idx >= 0) idx else 50
        }

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for (srv in sortedServers.take(4)) {
            val extracted = extractPlayableFromServer(client, srv.srcUrl, "$base/") ?: continue
            val displayName = "KickAssAnime · ${srv.name}"
            options.add(
                StreamServerOption(
                    name = displayName,
                    url = extracted.streamUrl,
                    quality = extracted.quality,
                    category = "sub",
                    headers = extracted.headers,
                    isHls = extracted.isHls,
                    isWebEmbed = false
                )
            )
            if (primary == null) {
                primary = StreamSource(
                    url = extracted.streamUrl,
                    isHls = extracted.isHls,
                    quality = extracted.quality,
                    serverName = displayName,
                    headers = extracted.headers,
                    subtitles = extracted.subtitles,
                    tierLabel = displayName,
                    isWebEmbed = false
                )
            } else if (primary.subtitles.isEmpty() && extracted.subtitles.isNotEmpty()) {
                primary = primary.copy(subtitles = extracted.subtitles)
            }
        }

        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findShowSlug(
        client: OkHttpClient,
        base: String,
        anime: Anime,
        titles: List<String>
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            // 1) POST /api/f/search
            val postBody = JSONObject().put("query", q).toString().toRequestBody(JSON_MT)
            val postReq = Request.Builder()
                .url("$base/api/f/search")
                .post(postBody)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "$base/")
                .header("Origin", base)
                .build()
            val rawPost = runCatching {
                client.newCall(postReq).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull()
            matchShowSlugFromSearchJson(rawPost, titles, anime.format)?.let { return it }

            // 2) Fallback GET /api/search?q=...
            val encoded = URLEncoder.encode(q, "UTF-8")
            val rawGet = getJsonString(client, "$base/api/search?q=$encoded", "$base/")
            matchShowSlugFromSearchJson(rawGet, titles, anime.format)?.let { return it }
        }
        return null
    }

    fun matchShowSlugFromSearchJson(rawJson: String?, titles: List<String>, targetFormat: String): String? {
        if (rawJson.isNullOrBlank()) return null
        val arr = runCatching {
            val trimmed = rawJson.trim()
            when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("result") ?: obj.optJSONArray("results") ?: obj.optJSONArray("data")
                }
                else -> null
            }
        }.getOrNull() ?: return null

        val cands = ArrayList<MatchCandidate>()
        val slugs = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val slug = item.optString("slug", "")
            val title = item.optString("title", "")
            val titleEn = item.optString("title_en", "")
            val titleOrig = item.optString("title_original", "")
            val fmt = item.optString("type", "")
            val primary = title.ifBlank { titleEn.ifBlank { titleOrig } }
            if (slug.isNotBlank() && primary.isNotBlank()) {
                cands.add(
                    MatchCandidate(
                        primaryTitle = primary,
                        alternateTitles = listOfNotNull(
                            titleEn.takeIf { it.isNotBlank() && it != primary },
                            titleOrig.takeIf { it.isNotBlank() && it != primary }
                        ),
                        format = fmt
                    )
                )
                slugs.add(slug)
            }
        }
        val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, targetFormat, cands, minScore = 0.54)
        return if (bestIdx >= 0) slugs[bestIdx] else null
    }

    private fun findEpisodeSlug(
        client: OkHttpClient,
        base: String,
        showSlug: String,
        epNumber: Int
    ): String? {
        val langs = listOf("ja-JP", "en-US")
        for (lang in langs) {
            val direct = getJsonString(
                client,
                "$base/api/show/$showSlug/episodes?ep=$epNumber&lang=$lang",
                "$base/$showSlug"
            )
            extractEpisodeSlugFromJson(direct, epNumber)?.let { return it }

            val pageNum = ((epNumber - 1) / 30) + 1
            val paged = getJsonString(
                client,
                "$base/api/show/$showSlug/episodes?page=$pageNum&lang=$lang",
                "$base/$showSlug"
            )
            extractEpisodeSlugFromJson(paged, epNumber)?.let { return it }
        }
        return null
    }

    fun extractEpisodeSlugFromJson(rawJson: String?, epNumber: Int): String? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val arr = obj.optJSONArray("result") ?: obj.optJSONArray("episodes") ?: return null
            var fallback: String? = null
            for (i in 0 until arr.length()) {
                val ep = arr.optJSONObject(i) ?: continue
                val slug = ep.optString("slug", "")
                if (slug.isBlank()) continue
                val num = ep.optDouble("episode_number", -1.0)
                val epStr = ep.optString("episode_string", "")
                if (num.toInt() == epNumber || epStr == epNumber.toString()) {
                    return slug
                }
                if (fallback == null && Regex("ep-0*$epNumber(?:\\b|$)").containsMatchIn(slug)) {
                    fallback = slug
                }
            }
            fallback
        }.getOrNull()
    }

    fun parseEpisodeServers(rawJson: String?, base: String): List<ParsedServer> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val obj = JSONObject(rawJson)
            val arr = obj.optJSONArray("servers") ?: return emptyList()
            val out = ArrayList<ParsedServer>()
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val rawSrc = s.optString("src", s.optString("url", "")).trim()
                if (rawSrc.isBlank()) continue
                val fullSrc = when {
                    rawSrc.startsWith("//") -> "https:$rawSrc"
                    rawSrc.startsWith("/") -> "$base$rawSrc"
                    rawSrc.startsWith("http") -> rawSrc
                    else -> "$base/$rawSrc"
                }
                val rawName = s.optString("name", "").ifBlank { s.optString("shortName", "VidStreaming") }
                val shortName = s.optString("shortName", s.optString("short_name", rawName))
                out.add(ParsedServer(name = normalizeServerDisplayName(rawName, shortName), shortName = shortName, srcUrl = fullSrc))
            }
            out
        }.getOrElse { emptyList() }
    }

    private fun normalizeServerDisplayName(rawName: String, shortName: String): String {
        val low = "$rawName $shortName".lowercase(Locale.US)
        return when {
            low.contains("vidstream") || low.contains("vid") -> "VidStreaming"
            low.contains("bird") -> "BirdStreaming"
            low.contains("duck") -> "DuckStreaming"
            low.contains("cat") -> "CatStreaming"
            else -> rawName.replaceFirstChar { it.uppercase() }
        }
    }

    private fun extractPlayableFromServer(
        client: OkHttpClient,
        embedUrl: String,
        referer: String
    ): ExtractedMedia? {
        if (embedUrl.contains(".m3u8", true) || embedUrl.contains(".mp4", true)) {
            return ExtractedMedia(
                streamUrl = embedUrl,
                isHls = embedUrl.contains(".m3u8", true),
                quality = "1080p",
                subtitles = emptyList(),
                headers = mapOf("Referer" to referer)
            )
        }

        val uri = Uri.parse(embedUrl)
        val origin = "${uri.scheme ?: "https"}://${uri.host.orEmpty()}"
        val hdrs = mapOf("Referer" to "$origin/", "Origin" to origin)
        val html = getJsonString(client, embedUrl, referer) ?: return null

        // 1) Try JSON props embedded in HTML or source.php endpoint
        parseEmbeddedSourceJson(html, origin, hdrs)?.let { return it }

        // 2) Try AxPlayer / source.php query based on ?id= or conv parameter
        val idParam = uri.getQueryParameter("id") ?: uri.getQueryParameter("data")
        if (!idParam.isNullOrBlank()) {
            val pathPrefix = uri.path?.substringBeforeLast('/') ?: ""
            val sourceJsonUrl = "$origin$pathPrefix/source.php?id=${URLEncoder.encode(idParam, "UTF-8")}"
            getJsonString(client, sourceJsonUrl, embedUrl)?.let { srcRaw ->
                parseEmbeddedSourceJson(srcRaw, origin, hdrs)?.let { return it }
            }
        }

        // 3) Check CryptoJS encrypted payload (data + hex/passphrase)
        decryptCryptoJsDataBlock(html, origin, hdrs)?.let { return it }

        // 4) Direct regex / HTML5 source fallback
        val directUrl = Regex("""https?://[^\s"'<>]+?\.(?:m3u8|mp4)(?:\?[^\s"'<>]*)?""")
            .find(html)?.value
            ?: Jsoup.parse(html).selectFirst("video source, source[src]")?.attr("src")
                ?.takeIf { it.startsWith("http") }
            ?: return null

        val subs = parseSubtitlesFromHtmlOrJson(html, origin)
        return ExtractedMedia(
            streamUrl = directUrl,
            isHls = directUrl.contains(".m3u8", true),
            quality = detectQuality(directUrl),
            subtitles = subs,
            headers = hdrs
        )
    }

    private fun parseEmbeddedSourceJson(
        raw: String,
        origin: String,
        headers: Map<String, String>
    ): ExtractedMedia? {
        val subs = parseSubtitlesFromHtmlOrJson(raw, origin)
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null) {
                val hls = obj.optString("hls", "").ifBlank { obj.optString("file", "") }
                if (hls.startsWith("http") || hls.startsWith("/")) {
                    val full = if (hls.startsWith("/")) "$origin$hls" else hls
                    return ExtractedMedia(full, full.contains(".m3u8", true), "1080p", subs, headers)
                }
                val sources = obj.optJSONArray("sources")
                if (sources != null && sources.length() > 0) {
                    val best = sources.optJSONObject(0)?.optString("file", "")
                        ?.ifBlank { sources.optJSONObject(0)?.optString("src", "") }.orEmpty()
                    if (best.startsWith("http") || best.startsWith("/")) {
                        val full = if (best.startsWith("/")) "$origin$best" else best
                        return ExtractedMedia(full, full.contains(".m3u8", true), "1080p", subs, headers)
                    }
                }
            }
        }
        val hlsMatch = Regex("""["']hls["']\s*:\s*["'](https?:[^"']+|/[^"']+)["']""").find(raw)?.groupValues?.get(1)
        if (!hlsMatch.isNullOrBlank()) {
            val clean = hlsMatch.replace("\\/", "/")
            val full = if (clean.startsWith("/")) "$origin$clean" else clean
            return ExtractedMedia(full, true, "1080p", subs, headers)
        }
        return null
    }

    private fun decryptCryptoJsDataBlock(
        html: String,
        origin: String,
        headers: Map<String, String>
    ): ExtractedMedia? {
        val encrypted = Regex("""["']data["']\s*:\s*["']([A-Za-z0-9+/=]{32,})["']""").find(html)?.groupValues?.get(1)
            ?: return null
        val keyMatch = Regex("""(?:signature|secret|key)\s*[:=]\s*["']([^"']{8,64})["']""").find(html)?.groupValues?.get(1)
            ?: return null
        val decrypted = decryptOpenSslAes(encrypted, keyMatch) ?: return null
        return parseEmbeddedSourceJson(decrypted, origin, headers)
    }

    private fun decryptOpenSslAes(b64Cipher: String, passphrase: String): String? {
        return runCatching {
            val raw = Base64.decode(b64Cipher, Base64.DEFAULT)
            if (raw.size <= 16) return null
            val header = String(raw, 0, 8, StandardCharsets.US_ASCII)
            if (header == "Salted__") {
                val salt = raw.copyOfRange(8, 16)
                val cipherBytes = raw.copyOfRange(16, raw.size)
                val passBytes = passphrase.toByteArray(StandardCharsets.UTF_8)
                val keyAndIv = deriveKeyAndIvEvpBytesToKey(passBytes, salt)
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(keyAndIv.copyOfRange(0, 32), "AES"),
                    IvParameterSpec(keyAndIv.copyOfRange(32, 48))
                )
                String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
            } else null
        }.getOrNull()
    }

    private fun deriveKeyAndIvEvpBytesToKey(password: ByteArray, salt: ByteArray): ByteArray {
        val md5 = MessageDigest.getInstance("MD5")
        val out = ByteArray(48)
        var prev = ByteArray(0)
        var offset = 0
        while (offset < 48) {
            md5.reset()
            if (prev.isNotEmpty()) md5.update(prev)
            md5.update(password)
            md5.update(salt)
            prev = md5.digest()
            val copyLen = minOf(prev.size, 48 - offset)
            System.arraycopy(prev, 0, out, offset, copyLen)
            offset += copyLen
        }
        return out
    }

    private fun parseSubtitlesFromHtmlOrJson(raw: String, origin: String): List<SubtitleTrack> {
        val list = ArrayList<SubtitleTrack>()
        // JSON subtitles array
        Regex(""""(?:subtitles|tracks)"\s*:\s*(\[[^\]]+\])""").find(raw)?.let { m ->
            runCatching {
                val arr = JSONArray(m.groupValues[1])
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawUrl = o.optString("src", o.optString("file", o.optString("url", ""))).replace("\\/", "/")
                    if (rawUrl.isBlank()) continue
                    val full = when {
                        rawUrl.startsWith("//") -> "https:$rawUrl"
                        rawUrl.startsWith("/") -> "$origin$rawUrl"
                        else -> rawUrl
                    }
                    val lang = o.optString("language", o.optString("lang", ""))
                    val label = o.optString("name", o.optString("label", lang))
                    if (full.startsWith("http")) {
                        list.add(SubtitleTrack(url = full, lang = lang.ifBlank { label }, label = label.ifBlank { lang }))
                    }
                }
            }
        }
        // HTML <track> fallback
        Jsoup.parse(raw).select("track[src]").forEach { tr ->
            val src = tr.attr("src").trim()
            val full = if (src.startsWith("/")) "$origin$src" else src
            val lang = tr.attr("srclang").ifBlank { tr.attr("label") }
            val label = tr.attr("label").ifBlank { lang }
            if (full.startsWith("http")) {
                list.add(SubtitleTrack(url = full, lang = lang, label = label))
            }
        }
        return list.distinctBy { it.url }
    }

    private fun detectQuality(url: String): String {
        val low = url.lowercase(Locale.US)
        return when {
            low.contains("1080") -> "1080p"
            low.contains("720") -> "720p"
            low.contains("480") -> "480p"
            else -> "1080p"
        }
    }

    private fun getJsonString(client: OkHttpClient, url: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }
}
