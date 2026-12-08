package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object OtakudesuScraper {
    private val MIRRORS = listOf("https://ww2.otakudesu.biz", "https://otakudesu.cloud", "https://otakudesu.best")

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        for (base in MIRRORS) {
            try {
                val animeUrl = findAnimeUrl(client, base, anime.allSearchTitles()) ?: continue
                val epUrl = findEpisodeUrl(client, animeUrl, epNumber) ?: continue
                val epHtml = fetchHtml(client, epUrl) ?: continue
                val doc = Jsoup.parse(epHtml, base)

                // Check iframe directly first
                val iframeSrc = doc.selectFirst("#embed_holder iframe, .responsive-embed iframe")?.attr("src").orEmpty()
                if (iframeSrc.startsWith("http") && (iframeSrc.contains(".mp4", true) || iframeSrc.contains(".m3u8", true))) {
                    return StreamSource(
                        url = iframeSrc,
                        isHls = iframeSrc.contains(".m3u8", true),
                        quality = "480p",
                        serverName = "Otakudesu (Sub Indo)",
                        headers = mapOf("Referer" to "$base/"),
                        tierLabel = "Otakudesu (Tier 3)"
                    )
                }

                // Attempt window.__PX AES-GCM mirrorstream extraction
                val nonce = Regex("window\\.__PX\\s*=\\s*\\{[^}]*nonce\\s*:\\s*['\"]([^'\"]+)['\"]")
                    .find(epHtml)?.groupValues?.get(1)
                if (!nonce.isNullOrBlank()) {
                    val pkJson = fetchHtml(client, "$base/api/pk?n=${URLEncoder.encode(nonce, "UTF-8")}")
                    val hexKey = pkJson?.let { runCatching { JSONObject(it).optString("key", "") }.getOrNull() }
                    val mirrorB64 = doc.selectFirst(".mirrorstream a[data-content]")?.attr("data-content").orEmpty()
                    if (!hexKey.isNullOrBlank() && mirrorB64.isNotBlank()) {
                        val dec = decryptMirrorPayload(mirrorB64, hexKey)
                        val url = Regex("https?://[^\\s\"'<>]+\\.(?:m3u8|mp4)[^\\s\"'<>]*").find(dec ?: "")?.value
                        if (!url.isNullOrBlank()) {
                            return StreamSource(
                                url = url,
                                isHls = url.contains(".m3u8", true),
                                quality = "720p",
                                serverName = "Otakudesu Mirror",
                                headers = mapOf("Referer" to "$base/"),
                                tierLabel = "Otakudesu (Tier 3)"
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun findAnimeUrl(client: okhttp3.OkHttpClient, base: String, titles: List<String>): String? {
        for (q in titles.take(2)) {
            val url = "$base/?s=${URLEncoder.encode(q, "UTF-8")}&post_type=anime"
            val html = fetchHtml(client, url) ?: continue
            val doc = Jsoup.parse(html, base)
            val links = doc.select(".chivsrc li h2 a")
            val candTitles = links.map { it.text().trim() }
            val candUrls = links.map { it.absUrl("href") }
            val idx = TitleMatcher.findBestMatchIndex(titles, candTitles)
            if (idx >= 0) return candUrls[idx]
        }
        return null
    }

    private fun findEpisodeUrl(client: okhttp3.OkHttpClient, animeUrl: String, epNumber: Int): String? {
        val html = fetchHtml(client, animeUrl) ?: return null
        val doc = Jsoup.parse(html, animeUrl)
        val links = doc.select(".episodelist ul li span a")
        for (a in links) {
            val txt = a.text()
            val num = Regex("(?i)(?:episode|ep)\\s*0*(\\d+)").find(txt)?.groupValues?.get(1)?.toIntOrNull()
            if (num == epNumber) return a.absUrl("href")
        }
        return null
    }

    private fun fetchHtml(client: okhttp3.OkHttpClient, url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", HttpClientProvider.USER_AGENT).build()
        return client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    }

    private fun decryptMirrorPayload(b64: String, hexKey: String): String? {
        return runCatching {
            val raw = Base64.decode(b64, Base64.DEFAULT)
            if (raw.size <= 12) return null
            val iv = raw.copyOfRange(0, 12)
            val data = raw.copyOfRange(12, raw.size)
            val keyBytes = hexKey.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), StandardCharsets.UTF_8)
        }.getOrNull()
    }
}
