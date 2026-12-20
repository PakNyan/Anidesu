package id.shisen.app.data.service

import android.net.Uri
import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.TitleMatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Klien Anitaku / Gogoanime dengan arsip luas seri klasik 1970-an–2010-an & movie HLS (.m3u8).
 */
object GogoAnitakuClient {
    private val MIRRORS = listOf(
        "https://anitaku.bz",
        "https://anitaku.pe",
        "https://gogoanime3.co",
        "https://gogoanime3.cc"
    )
    private const val AJAX_BASE = "https://ajax.gogocdn.net"

    // Kunci standar player GogoCDN / Vidstreaming saat atribut container/videocontent tidak ditemukan
    internal const val DEFAULT_KEY1 = "37911490979715163134003223491201"
    internal const val DEFAULT_KEY2 = "54674138327930866480207815084989"
    internal const val DEFAULT_IV = "3134003223491201"

    private val showUrlCache = ConcurrentHashMap<String, String>()

    internal data class GogoKeys(
        val key1: String = DEFAULT_KEY1,
        val key2: String = DEFAULT_KEY2,
        val iv: String = DEFAULT_IV,
        val dataValue: String = ""
    )

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        showUrlCache[anime.slug]?.let { cached ->
            val base = extractOrigin(cached) ?: MIRRORS.first()
            resolveFromAnimeUrl(client, base, cached, anime, epNumber)?.let { return it }
        }

        val titles = anime.allSearchTitles()
        for (base in MIRRORS) {
            val categoryUrl = findAnimeUrl(client, base, anime, titles) ?: continue
            if (anime.slug.isNotBlank()) showUrlCache[anime.slug] = categoryUrl
            resolveFromAnimeUrl(client, base, categoryUrl, anime, epNumber)?.let { return it }
        }
        return null
    }

    private fun resolveFromAnimeUrl(
        client: OkHttpClient,
        base: String,
        categoryUrl: String,
        anime: Anime,
        epNumber: Int
    ): StreamSource? {
        val epUrl = findEpisodeWatchUrl(client, base, categoryUrl, epNumber, anime.format.equals("MOVIE", true))
            ?: return null
        val epHtml = fetchText(client, epUrl, categoryUrl) ?: return null
        val embedUrls = parseEpisodeEmbedUrls(epHtml, epUrl)
        if (embedUrls.isEmpty()) return null

        val options = ArrayList<StreamServerOption>()
        var primary: StreamSource? = null

        for ((serverLabel, embedUrl) in embedUrls.take(5)) {
            val streams = extractHlsStreamsFromEmbed(client, embedUrl, epUrl)
            for (st in streams) {
                val displayName = "Gogoanime · $serverLabel"
                options.add(
                    StreamServerOption(
                        name = displayName,
                        url = st.url,
                        quality = st.quality,
                        category = "sub",
                        headers = st.headers,
                        isHls = st.isHls,
                        isWebEmbed = false
                    )
                )
                if (primary == null) {
                    primary = st.copy(serverName = displayName, tierLabel = displayName)
                }
            }
        }
        return primary?.copy(alternateServers = options.distinctBy { it.url })
    }

    private fun findAnimeUrl(
        client: OkHttpClient,
        base: String,
        anime: Anime,
        titles: List<String>
    ): String? {
        for (q in TitleMatcher.buildCleanSearchQueries(titles).take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val html = fetchText(client, "$base/search.html?keyword=$encoded", "$base/") ?: continue
            matchAnimeUrlFromSearchHtml(html, base, titles, anime.format)?.let { return it }
        }
        return null
    }

    internal fun matchAnimeUrlFromSearchHtml(
        html: String,
        base: String,
        titles: List<String>,
        targetFormat: String = ""
    ): String? {
        val doc = Jsoup.parse(html, base)
        val cands = ArrayList<MatchCandidate>()
        val urls = ArrayList<String>()
        for (li in doc.select("ul.items li, .last_episodes ul.items li")) {
            val a = li.selectFirst("p.name a, a[href*='/category/']") ?: continue
            val title = a.attr("title").ifBlank { a.text() }.trim()
            val href = a.absUrl("href").trim().ifBlank {
                val raw = a.attr("href").trim()
                if (raw.startsWith("/")) "$base$raw" else raw
            }
            val released = li.selectFirst("p.released")?.text().orEmpty()
            val fmtHint = if (title.contains("Movie", true) || released.contains("Movie", true)) "MOVIE" else ""
            if (title.isNotBlank() && href.startsWith("http")) {
                cands.add(MatchCandidate(primaryTitle = title, format = fmtHint))
                urls.add(href)
            }
        }
        val bestIdx = TitleMatcher.findBestAnimeMatchIndex(titles, targetFormat, cands, minScore = 0.48)
        return if (bestIdx >= 0) urls[bestIdx] else null
    }

    private fun findEpisodeWatchUrl(
        client: OkHttpClient,
        base: String,
        categoryUrl: String,
        epNumber: Int,
        isMovie: Boolean
    ): String? {
        val catHtml = fetchText(client, categoryUrl, "$base/") ?: return null
        val doc = Jsoup.parse(catHtml, base)
        val movieId = doc.selectFirst("input#movie_id")?.attr("value")?.trim().orEmpty()
        if (movieId.isNotBlank()) {
            val epEnd = maxOf(epNumber + 50, 2000)
            val ajaxHtml = fetchText(
                client,
                "$AJAX_BASE/ajax/load-list-episode?ep_start=0&ep_end=$epEnd&id=$movieId",
                categoryUrl
            )
            if (!ajaxHtml.isNullOrBlank()) {
                parseEpisodeUrlFromAjaxList(ajaxHtml, base, epNumber, isMovie)?.let { return it }
            }
        }
        val slug = categoryUrl.trimEnd('/').substringAfterLast('/')
        return if (isMovie) "$base/$slug-episode-1" else "$base/$slug-episode-$epNumber"
    }

    internal fun parseEpisodeUrlFromAjaxList(
        html: String,
        base: String,
        epNumber: Int,
        isMovie: Boolean = false
    ): String? {
        val doc = Jsoup.parse(html, base)
        val anchors = doc.select("ul#episode_related li a, li a[href]")
        if (anchors.isEmpty()) return null
        val ordered = ArrayList<Pair<Int, String>>()
        for (a in anchors) {
            val href = a.absUrl("href").trim().ifBlank {
                val raw = a.attr("href").trim()
                if (raw.startsWith("/")) "$base$raw" else raw
            }
            if (!href.startsWith("http")) continue
            val nameTxt = a.selectFirst(".name")?.text() ?: a.text()
            val parsedNum = Regex("""(?i)(?:EP|Episode)?\s*0*(\d+)""").find(nameTxt)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""-episode-0*(\d+)""").find(href)?.groupValues?.get(1)?.toIntOrNull()
            if (parsedNum == epNumber) return href
            ordered.add((parsedNum ?: (ordered.size + 1)) to href)
        }
        if (isMovie && anchors.size == 1) {
            val onlyHref = anchors.first()!!.let { a ->
                a.absUrl("href").trim().ifBlank {
                    val raw = a.attr("href").trim()
                    if (raw.startsWith("/")) "$base$raw" else raw
                }
            }
            if (onlyHref.startsWith("http")) return onlyHref
        }
        return ordered.sortedBy { it.first }.getOrNull(epNumber - 1)?.second
    }

    internal fun parseEpisodeEmbedUrls(epHtml: String, epUrl: String): List<Pair<String, String>> {
        val doc = Jsoup.parse(epHtml, epUrl)
        val origin = extractOrigin(epUrl) ?: "https://anitaku.bz"
        val out = ArrayList<Pair<String, String>>()
        val seen = HashSet<String>()
        for (a in doc.select(".anime_muti_link ul li a[data-video], [data-video]")) {
            var raw = a.attr("data-video").trim()
            if (raw.startsWith("//")) raw = "https:$raw"
            else if (raw.startsWith("/")) raw = "$origin$raw"
            val label = a.text().replace("Choose this server", "", true).trim().ifBlank { "GogoCDN" }
            if (raw.startsWith("http") && seen.add(raw)) {
                out.add(label to raw)
            }
        }
        doc.select(".play-video iframe[src], iframe[src]").forEachIndexed { idx, el ->
            var src = el.attr("src").trim()
            if (src.startsWith("//")) src = "https:$src"
            else if (src.startsWith("/")) src = "$origin$src"
            if (src.startsWith("http") && seen.add(src)) {
                out.add("Mirror ${idx + 1}" to src)
            }
        }
        return out
    }

    private fun extractHlsStreamsFromEmbed(
        client: OkHttpClient,
        embedUrl: String,
        referer: String
    ): List<StreamSource> {
        val origin = extractOrigin(embedUrl) ?: return emptyList()
        if (embedUrl.contains(".m3u8", true) || embedUrl.contains(".mp4", true)) {
            return listOf(
                StreamSource(
                    url = embedUrl,
                    isHls = embedUrl.contains(".m3u8", true),
                    quality = "HD",
                    headers = mapOf("Referer" to referer)
                )
            )
        }

        val html = fetchText(client, embedUrl, referer) ?: return emptyList()

        // 1) Coba GogoCDN / Vidstreaming encrypt-ajax.php AES-256-CBC
        val uri = Uri.parse(embedUrl)
        val videoId = uri.getQueryParameter("id")
        if (!videoId.isNullOrBlank()) {
            val keys = extractKeysFromEmbedHtml(html)
            val decryptedDataVal = if (keys.dataValue.isNotBlank()) {
                decryptAesCbc(keys.dataValue, keys.key1, keys.iv)
            } else null
            val tokenSuffix = decryptedDataVal?.substringAfter("&", "")?.takeIf { it.isNotBlank() }?.let { "&$it" } ?: ""
            val encryptedId = encryptAesCbc(videoId, keys.key1, keys.iv)
            if (!encryptedId.isNullOrBlank()) {
                val ajaxUrl = "$origin/encrypt-ajax.php?id=${URLEncoder.encode(encryptedId, "UTF-8")}$tokenSuffix&alias=${URLEncoder.encode(videoId, "UTF-8")}"
                val ajaxReq = Request.Builder()
                    .url(ajaxUrl)
                    .header("User-Agent", HttpClientProvider.USER_AGENT)
                    .header("Referer", embedUrl)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .build()
                val jsonRaw = runCatching {
                    client.newCall(ajaxReq).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
                }.getOrNull()
                if (!jsonRaw.isNullOrBlank()) {
                    val encPayload = runCatching { JSONObject(jsonRaw).optString("data", "") }.getOrDefault("")
                    val plainJson = if (encPayload.isNotBlank()) decryptAesCbc(encPayload, keys.key2, keys.iv) else jsonRaw
                    val parsedList = parseEncryptAjaxJson(plainJson.orEmpty(), origin)
                    if (parsedList.isNotEmpty()) return parsedList
                }
            }
        }

        // 2) Fallback ke Zoko/VidPlay atau URL .m3u8 langsung di halaman embed
        ZokoAnimeParser.parseEmbedHtml(html, origin)?.let { return listOf(it) }
        val unescaped = html.replace("\\/", "/")
        val directM3u8 = Regex("""https?://[^\s"'<>]+\.m3u8(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)
            .find(unescaped)?.value
        if (!directM3u8.isNullOrBlank()) {
            return listOf(
                StreamSource(
                    url = directM3u8,
                    isHls = true,
                    quality = "HD",
                    headers = mapOf("Referer" to "$origin/", "Origin" to origin)
                )
            )
        }
        return emptyList()
    }

    internal fun extractKeysFromEmbedHtml(html: String): GogoKeys {
        val dataVal = Regex("""data-name=["']episode["'][^>]*data-value=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
            ?: Regex("""data-value=["']([^"']+)["'][^>]*data-name=["']episode["']""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)
            ?: ""
        val key1 = Regex("""container-(\d{16,32})""").find(html)?.groupValues?.get(1) ?: DEFAULT_KEY1
        val iv = Regex("""wrapper-(\d{16})""").find(html)?.groupValues?.get(1) ?: DEFAULT_IV
        val key2 = Regex("""videocontent-(\d{16,32})""").find(html)?.groupValues?.get(1) ?: DEFAULT_KEY2
        return GogoKeys(key1 = key1, key2 = key2, iv = iv, dataValue = dataVal)
    }

    internal fun parseEncryptAjaxJson(jsonStr: String, origin: String): List<StreamSource> {
        if (jsonStr.isBlank()) return emptyList()
        return runCatching {
            val obj = JSONObject(jsonStr)
            val list = ArrayList<StreamSource>()
            val headers = mapOf("Referer" to "$origin/", "Origin" to origin)
            for (arrKey in listOf("source", "source_bk")) {
                val arr = obj.optJSONArray(arrKey) ?: continue
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val fileUrl = item.optString("file", "").trim().replace("\\/", "/")
                    if (!fileUrl.startsWith("http")) continue
                    val label = item.optString("label", "").ifBlank { "HLS" }
                    val isHls = fileUrl.contains(".m3u8", true) || item.optString("type", "").contains("hls", true)
                    list.add(
                        StreamSource(
                            url = fileUrl,
                            isHls = isHls,
                            quality = label,
                            headers = headers
                        )
                    )
                }
            }
            list.sortedByDescending { it.isHls }
        }.getOrElse { emptyList() }
    }

    internal fun encryptAesCbc(plain: String, key: String, iv: String): String? {
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
                IvParameterSpec(iv.toByteArray(StandardCharsets.UTF_8))
            )
            Base64.encodeToString(cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8)), Base64.NO_WRAP)
        }.getOrNull()
    }

    internal fun decryptAesCbc(b64Cipher: String, key: String, iv: String): String? {
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
                IvParameterSpec(iv.toByteArray(StandardCharsets.UTF_8))
            )
            val bytes = Base64.decode(b64Cipher.trim(), Base64.DEFAULT)
            String(cipher.doFinal(bytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun fetchText(client: OkHttpClient, url: String, referer: String): String? {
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

    private fun extractOrigin(url: String): String? =
        Regex("^(https?://[^/]+)").find(url)?.groupValues?.get(1)
}
