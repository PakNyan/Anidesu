package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.FormBody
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
    private val MIRRORS = listOf("https://ww2.otakudesu.biz", "https://otakudesu.best", "https://otakudesu.cloud")
    private const val ACTION_NONCE = "aa1208d27f29ca340c92c66d1926f13f"
    private const val ACTION_MIRROR = "2a3505c93b0035d3f455df82bf976b84"

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()

        for (base in MIRRORS) {
            try {
                val animeUrl = findAnimeUrl(client, base, anime.allSearchTitles()) ?: continue
                val epUrl = findEpisodeUrl(client, animeUrl, epNumber) ?: continue
                val epHtml = fetchHtml(client, epUrl) ?: continue
                val doc = Jsoup.parse(epHtml, base)
                val collectedServers = ArrayList<StreamServerOption>()

                // 1) backend_reference/api/otakudesu.py: Putarin iframe / .ot-player / #embed_holder
                val iframeUrls = linkedSetOf<String>()
                doc.select(".ot-player iframe, #embed_holder iframe, .responsive-embed iframe, iframe[src*=putarin], iframe[src*=puterin]")
                    .forEach { el ->
                        val src = el.attr("src").trim()
                        if (src.startsWith("http")) iframeUrls.add(src)
                    }

                for (iframeSrc in iframeUrls) {
                    if (iframeSrc.contains(".mp4", true) || iframeSrc.contains(".m3u8", true)) {
                        collectedServers.add(
                            StreamServerOption(
                                name = "Otakudesu · Direct",
                                url = iframeSrc,
                                quality = "HD",
                                category = "id",
                                headers = mapOf("Referer" to "$base/"),
                                isHls = iframeSrc.contains(".m3u8", true)
                            )
                        )
                    } else {
                        // Putarin / Puterin window.__PX + /api/pk AES-256-GCM decryption
                        if (iframeSrc.contains("putarin", true) || iframeSrc.contains("puterin", true)) {
                            decryptPutarinEmbed(client, iframeSrc, epUrl)?.let { hlsUrl ->
                                val origin = Regex("^(https?://[^/]+)").find(iframeSrc)?.groupValues?.get(1) ?: base
                                collectedServers.add(
                                    StreamServerOption(
                                        name = "Otakudesu · Putarin (Sub Indo)",
                                        url = hlsUrl,
                                        quality = "720p",
                                        category = "id",
                                        headers = mapOf("Referer" to "$origin/", "Origin" to origin),
                                        isHls = hlsUrl.contains(".m3u8", true)
                                    )
                                )
                            }
                        } else {
                            extractDirectMediaFromEmbed(client, iframeSrc, epUrl)?.let { directUrl ->
                                collectedServers.add(
                                    StreamServerOption(
                                        name = "Otakudesu · Embed Direct",
                                        url = directUrl,
                                        quality = "480p",
                                        category = "id",
                                        headers = mapOf("Referer" to iframeSrc),
                                        isHls = directUrl.contains(".m3u8", true)
                                    )
                                )
                            }
                        }
                    }
                }

                // 2) WordPress mirrorstream buttons via admin-ajax.php (hanya jika embed utama kosong)
                val mirrorLinks = if (collectedServers.isEmpty()) doc.select(".mirrorstream ul li a[data-content]") else emptyList()
                if (mirrorLinks.isNotEmpty()) {
                    val wpNonce = fetchAdminAjaxNonce(client, base, epUrl)
                    for (a in mirrorLinks.take(3)) {
                        val label = a.text().trim().ifBlank { "Mirror" }
                        val qualityLabel = a.closest("ul")?.className()
                            ?.replace("m", "")?.uppercase()
                            ?.ifBlank { "HD" } ?: "HD"
                        val contentB64 = a.attr("data-content")
                        if (!wpNonce.isNullOrBlank() && contentB64.isNotBlank()) {
                            val iframeUrl = fetchMirrorIframe(client, base, epUrl, wpNonce, contentB64)
                            if (!iframeUrl.isNullOrBlank()) {
                                if (iframeUrl.contains("putarin", true) || iframeUrl.contains("puterin", true)) {
                                    decryptPutarinEmbed(client, iframeUrl, epUrl)?.let { hlsUrl ->
                                        val origin = Regex("^(https?://[^/]+)").find(iframeUrl)?.groupValues?.get(1) ?: base
                                        collectedServers.add(
                                            StreamServerOption(
                                                name = "Otakudesu · Putarin $label",
                                                url = hlsUrl,
                                                quality = qualityLabel,
                                                category = "id",
                                                headers = mapOf("Referer" to "$origin/", "Origin" to origin),
                                                isHls = hlsUrl.contains(".m3u8", true),
                                                isWebEmbed = false
                                            )
                                        )
                                    }
                                } else {
                                    extractDirectMediaFromEmbed(client, iframeUrl, epUrl)?.let { directUrl ->
                                        collectedServers.add(
                                            StreamServerOption(
                                                name = "Otakudesu · $label",
                                                url = directUrl,
                                                quality = qualityLabel,
                                                category = "id",
                                                headers = mapOf("Referer" to iframeUrl),
                                                isHls = directUrl.contains(".m3u8", true),
                                                isWebEmbed = false
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val unique = collectedServers.distinctBy { it.url }
                if (unique.isNotEmpty()) {
                    val first = unique.first()
                    return StreamSource(
                        url = first.url,
                        isHls = first.isHls,
                        quality = first.quality,
                        serverName = first.name,
                        headers = first.headers,
                        alternateServers = unique,
                        tierLabel = first.name,
                        isWebEmbed = false
                    )
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun decryptPutarinEmbed(client: okhttp3.OkHttpClient, embedUrl: String, referer: String): String? {
        return runCatching {
            val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1) ?: return null
            val embedReq = Request.Builder()
                .url(embedUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            val html = client.newCall(embedReq).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            } ?: return null

            val (nonce, encB64) = Regex("""window\.__PX\s*=\s*\{[^}]*["']?n["']?\s*:\s*["']([^"']+)["'][^}]*["']?d["']?\s*:\s*["']([^"']+)["']""").find(html)
                ?.let { it.groupValues[1] to it.groupValues[2] }
                ?: Regex("""window\.__PX\s*=\s*\{[^}]*["']?d["']?\s*:\s*["']([^"']+)["'][^}]*["']?n["']?\s*:\s*["']([^"']+)["']""").find(html)
                    ?.let { it.groupValues[2] to it.groupValues[1] }
                ?: return null

            val pkReq = Request.Builder()
                .url("$origin/api/pk?n=${URLEncoder.encode(nonce, "UTF-8")}")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", embedUrl)
                .build()
            val pkRaw = client.newCall(pkReq).execute().use { r ->
                if (r.isSuccessful) r.body?.string()?.trim() else null
            } ?: return null

            val hexKey = if (pkRaw.startsWith("{")) {
                JSONObject(pkRaw).optString("key", pkRaw)
            } else pkRaw.trim('"')
            if (hexKey.length < 32) return null

            val decrypted = decryptMirrorPayload(encB64, hexKey) ?: return null
            val cfg = JSONObject(decrypted)
            var m3u8 = cfg.optString("file", "")
            if (m3u8.isBlank()) {
                m3u8 = cfg.optJSONArray("sources")?.optJSONObject(0)?.optString("file", "").orEmpty()
            }
            if (m3u8.startsWith("/")) m3u8 = origin + m3u8
            m3u8.takeIf { it.startsWith("http") }
        }.getOrNull()
    }

    private fun fetchAdminAjaxNonce(client: okhttp3.OkHttpClient, base: String, referer: String): String? {
        return runCatching {
            val form = FormBody.Builder().add("action", ACTION_NONCE).build()
            val req = Request.Builder()
                .url("$base/wp-admin/admin-ajax.php")
                .post(form)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                JSONObject(resp.body!!.string()).optString("data", "").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun fetchMirrorIframe(
        client: okhttp3.OkHttpClient,
        base: String,
        referer: String,
        nonce: String,
        contentB64: String
    ): String? {
        return runCatching {
            val decoded = String(Base64.decode(contentB64, Base64.DEFAULT), StandardCharsets.UTF_8)
            val meta = JSONObject(decoded)
            val form = FormBody.Builder()
                .add("id", meta.optString("id"))
                .add("i", meta.optString("i"))
                .add("q", meta.optString("q"))
                .add("nonce", nonce)
                .add("action", ACTION_MIRROR)
                .build()
            val req = Request.Builder()
                .url("$base/wp-admin/admin-ajax.php")
                .post(form)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                val dataB64 = JSONObject(resp.body!!.string()).optString("data", "")
                if (dataB64.isBlank()) return@use null
                val iframeHtml = String(Base64.decode(dataB64, Base64.DEFAULT), StandardCharsets.UTF_8)
                Jsoup.parse(iframeHtml).selectFirst("iframe")?.attr("src")?.takeIf { it.startsWith("http") }
            }
        }.getOrNull()
    }

    private fun extractDirectMediaFromEmbed(client: okhttp3.OkHttpClient, embedUrl: String, referer: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(embedUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                val html = resp.body!!.string()
                val direct = Regex("""https?://[^\s"'<>]+?\.(?:mp4|m3u8)(?:\?[^\s"'<>]*)?""")
                    .find(html)?.value
                if (!direct.isNullOrBlank()) return@use direct
                val sourceAttr = Jsoup.parse(html).selectFirst("video source, source[src]")?.attr("src")
                if (!sourceAttr.isNullOrBlank() && sourceAttr.startsWith("http")) sourceAttr else null
            }
        }.getOrNull()
    }

    private fun findAnimeUrl(client: okhttp3.OkHttpClient, base: String, titles: List<String>): String? {
        val searchQueries = LinkedHashSet<String>()
        for (raw in titles.take(3)) {
            val cleaned = raw
                .replace(Regex("-[a-z0-9]{5,10}$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("-\\d+$"), "")
                .replace("-", " ")
                .trim()
            if (cleaned.isNotBlank()) searchQueries.add(cleaned)
            val noSeason = cleaned.replace(
                Regex("(?i)\\b(?:season\\s*\\d+|\\d+(?:nd|rd|th|st)\\s*season|part\\s*\\d+|s\\d+)\\b"),
                ""
            ).trim()
            if (noSeason.isNotBlank()) searchQueries.add(noSeason)
        }
        for (q in searchQueries.take(2)) {
            val url = "$base/?s=${URLEncoder.encode(q, "UTF-8")}&post_type=anime"
            val html = fetchHtml(client, url) ?: continue
            val doc = Jsoup.parse(html, base)
            val candTitles = ArrayList<String>()
            val candUrls = ArrayList<String>()

            // backend_reference/api/otakudesu.py theme selectors
            for (card in doc.select("a.ot-k")) {
                val t = card.selectFirst("h2.ot-k-j, h2, .ot-k-j")?.text()?.trim().orEmpty()
                val href = card.absUrl("href")
                if (t.isNotBlank() && href.startsWith("http")) {
                    candTitles.add(t)
                    candUrls.add(href)
                }
            }
            // Legacy WordPress selectors fallback
            for (a in doc.select(".chivsrc li h2 a")) {
                val t = a.text().trim()
                val href = a.absUrl("href")
                if (t.isNotBlank() && href.startsWith("http")) {
                    candTitles.add(t)
                    candUrls.add(href)
                }
            }

            val idx = TitleMatcher.findBestMatchIndex(titles, candTitles, minScore = 0.54)
            if (idx >= 0) return candUrls[idx]
        }
        return null
    }

    private fun findEpisodeUrl(client: okhttp3.OkHttpClient, animeUrl: String, epNumber: Int): String? {
        val html = fetchHtml(client, animeUrl) ?: return null
        val doc = Jsoup.parse(html, animeUrl)
        val links = doc.select("a.ot-ep, .episodelist ul li span a")
        val ordered = ArrayList<Pair<Int, String>>()
        for (a in links) {
            val txt = a.text()
            val href = a.absUrl("href")
            if (!href.startsWith("http")) continue
            val num = Regex("(?i)(?:episode|eps|ep)\\s*#?\\s*0*(\\d+)").find(txt)?.groupValues?.get(1)?.toIntOrNull()
            if (num == epNumber) return href
            ordered.add((num ?: (ordered.size + 1)) to href)
        }
        val sorted = ordered.sortedBy { it.first }
        return sorted.getOrNull(epNumber - 1)?.second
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
