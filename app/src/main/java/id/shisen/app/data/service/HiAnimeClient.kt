package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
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
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object HiAnimeClient {
    private val MIRRORS = listOf("https://hianime.to", "https://hianimez.to", "https://hianime.sx")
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

        for (mirror in MIRRORS) {
            try {
                val slug = cachedSlug ?: findAnimeSlug(mirror, titles) ?: continue
                PlaybackDataHolder.putHiAnimeSlug(anime.slug, slug)
                val animeNumericId = slug.substringAfterLast('-').takeIf { it.all(Char::isDigit) }
                    ?: continue

                val episodesHtml = ajaxGet("$mirror/ajax/v2/episode/list/$animeNumericId", mirror) ?: continue
                val epId = extractEpisodeId(episodesHtml, epNumber) ?: continue

                val serversHtml = ajaxGet("$mirror/ajax/v2/episode/servers?episodeId=$epId", mirror) ?: continue
                val serverIds = extractServerIds(serversHtml, allowDubFallback)

                for ((serverName, sId) in serverIds) {
                    val srcJson = ajaxGet("$mirror/ajax/v2/episode/sources?id=$sId", mirror) ?: continue
                    val embedLink = runCatching { JSONObject(srcJson).optString("link", "") }.getOrDefault("")
                    if (embedLink.isBlank()) continue

                    if (embedLink.contains("zokoanime", true)) {
                        ZokoAnimeParser.parseEmbedUrl(embedLink, mirror)?.let { return it }
                    }
                    extractMegaplaySource(embedLink, mirror, serverName)?.let { return it }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun findAnimeSlug(mirror: String, titles: List<String>): String? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        for (q in titles.take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url("$mirror/search?keyword=$encoded")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val doc = Jsoup.parse(resp.body!!.string(), mirror)
                    val cards = doc.select(".film_list-wrap .flw-item")
                    val candidateTitles = ArrayList<String>()
                    val candidateSlugs = ArrayList<String>()
                    for (c in cards) {
                        val a = c.selectFirst(".film-name a.dynamic-name") ?: continue
                        val name = a.attr("data-jname").ifBlank { a.text() }
                        val href = a.attr("href").trimStart('/').substringBefore('?')
                        if (name.isNotBlank() && href.isNotBlank()) {
                            candidateTitles.add(name)
                            candidateSlugs.add(href)
                        }
                    }
                    val idx = TitleMatcher.findBestMatchIndex(titles, candidateTitles)
                    if (idx >= 0) return candidateSlugs[idx]
                }
            }
        }
        return null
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
                if (raw.trim().startsWith("{")) {
                    val obj = JSONObject(raw)
                    if (obj.has("html")) obj.optString("html", "") else raw
                } else raw
            }
        }.getOrNull()
    }

    private fun extractEpisodeId(html: String, epNumber: Int): String? {
        val doc = Jsoup.parse(html)
        val links = doc.select("a.ssl-item.ep-item")
        for (a in links) {
            val num = a.attr("data-number").toIntOrNull()
            if (num == epNumber) return a.attr("data-id").takeIf { it.isNotBlank() }
        }
        if (epNumber == 1 && links.size == 1) {
            return links[0].attr("data-id").takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun extractServerIds(html: String, allowDubFallback: Boolean): List<Pair<String, String>> {
        val doc = Jsoup.parse(html)
        val list = ArrayList<Pair<String, String>>()
        val subItems = doc.select(".servers-sub .server-item")
        for (item in subItems) {
            val id = item.attr("data-id")
            val name = item.text().trim().ifEmpty { "HD-1" }
            if (id.isNotBlank()) list.add(name to id)
        }
        if (allowDubFallback) {
            val dubItems = doc.select(".servers-dub .server-item")
            for (item in dubItems) {
                val id = item.attr("data-id")
                val name = "${item.text().trim()} (Dub)"
                if (id.isNotBlank()) list.add(name to id)
            }
        }
        return list
    }

    fun extractMegaplaySource(embedUrl: String, referer: String, serverName: String = "HD-1"): StreamSource? {
        val dataId = embedUrl.substringAfterLast('/').substringBefore('?').takeIf { it.isNotBlank() }
            ?: return null
        val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1)
            ?: MEGAPLAY_ORIGINS.first()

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
                    val sourcesAny = obj.opt("sources")
                    val m3u8Url = when (sourcesAny) {
                        is JSONObject -> sourcesAny.optString("file", "")
                        is String -> {
                            val dec = decryptMegaplayPayload(sourcesAny)
                            if (dec.trim().startsWith("[")) {
                                JSONArray(dec).optJSONObject(0)?.optString("file", "").orEmpty()
                            } else if (dec.trim().startsWith("{")) {
                                JSONObject(dec).optString("file", "")
                            } else ""
                        }
                        is JSONArray -> sourcesAny.optJSONObject(0)?.optString("file", "").orEmpty()
                        else -> ""
                    }
                    if (m3u8Url.isNotBlank()) {
                        val subs = ArrayList<SubtitleTrack>()
                        val tracks = obj.optJSONArray("tracks") ?: JSONArray()
                        for (i in 0 until tracks.length()) {
                            val t = tracks.optJSONObject(i) ?: continue
                            if (t.optString("kind").equals("thumbnails", true)) continue
                            val file = t.optString("file", "")
                            val label = t.optString("label", "")
                            if (file.isNotBlank()) {
                                subs.add(
                                    SubtitleTrack(
                                        url = file,
                                        lang = if (label.contains("Indones", true)) "id" else if (label.contains("Eng", true)) "en" else label,
                                        label = label,
                                        isDefault = t.optBoolean("default", false)
                                    )
                                )
                            }
                        }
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
                            tierLabel = "HiAnime ($serverName)"
                        )
                    }
                }
            }
        }
        return null
    }

    private fun decryptMegaplayPayload(cipherB64: String): String {
        val encrypted = Base64.decode(cipherB64.trim(), Base64.DEFAULT)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(AES_KEY, "AES"), IvParameterSpec(AES_IV))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
    }
}
