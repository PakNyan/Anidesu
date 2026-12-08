package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.TitleMatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object AniChanClient {
    private const val BASE_URL = "https://anichan.moe"
    private const val ACTIVE_O_B64 = "dkWA0qORFIXf7TVJbKyaUxMz3ge7v5Wgs180s/y7EqQ="
    private const val ACTIVE_B_B64 = "NpQaEnrwsH10xmWCRnJwicm1KZUXASk4vQMAjUpuWNY="
    private const val X_WK = "5939d4a9"
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()

    fun resolveEpisode(anime: Anime, epNumber: Int): StreamSource? {
        val titles = anime.allSearchTitles()
        val cachedId = PlaybackDataHolder.getAniChanId(anime.slug)

        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val aniChanAnimeId = cachedId ?: searchAnimeId(client, titles) ?: return null
        PlaybackDataHolder.putAniChanId(anime.slug, aniChanAnimeId)

        val episodeId = findEpisodeId(client, aniChanAnimeId, epNumber) ?: return null

        // Session handshake
        val sessReq = Request.Builder()
            .url("$BASE_URL/api/watch/session")
            .post("{\"token\":\"\"}".toRequestBody(JSON_MT))
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", "$BASE_URL/watch/$aniChanAnimeId")
            .header("X-Wk", X_WK)
            .build()

        var cookieHeader = ""
        var tokenN = ""
        client.newCall(sessReq).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return null
            val cookies = resp.headers("Set-Cookie")
            cookieHeader = cookies.joinToString("; ") { it.substringBefore(';') }
            val sJson = JSONObject(resp.body!!.string())
            tokenN = sJson.optString("n", sJson.optString("nonce", ""))
        }

        val srvReq = Request.Builder()
            .url("$BASE_URL/api/watch/servers?episodeId=$episodeId")
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Referer", "$BASE_URL/watch/$aniChanAnimeId")
            .header("X-Wk", X_WK)
            .apply { if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader) }
            .build()

        client.newCall(srvReq).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return null
            val raw = resp.body!!.string()
            val decodedJson = if (raw.trim().startsWith("{")) {
                val obj = JSONObject(raw)
                val enc = obj.optString("data", obj.optString("payload", ""))
                if (enc.isNotBlank() && tokenN.isNotBlank()) decryptPayload(enc, tokenN) ?: raw else raw
            } else raw

            val root = JSONObject(decodedJson)
            val streamUrl = root.optString("url", root.optString("streamUrl", ""))
                .ifBlank {
                    root.optJSONArray("sources")?.optJSONObject(0)?.optString("url", "").orEmpty()
                }
            if (streamUrl.isBlank()) return null

            val subs = ArrayList<SubtitleTrack>()
            val subArr = root.optJSONArray("subtitles") ?: root.optJSONArray("tracks") ?: JSONArray()
            for (i in 0 until subArr.length()) {
                val s = subArr.optJSONObject(i) ?: continue
                val url = s.optString("url", s.optString("file", ""))
                val label = s.optString("label", s.optString("lang", ""))
                if (url.isNotBlank()) {
                    subs.add(
                        SubtitleTrack(
                            url = url,
                            lang = if (label.contains("Indones", true) || label == "id") "id" else if (label.contains("Eng", true)) "en" else label,
                            label = label
                        )
                    )
                }
            }
            return StreamSource(
                url = streamUrl,
                isHls = streamUrl.contains(".m3u8", true),
                quality = "HD",
                serverName = "AniChan",
                headers = mapOf("Referer" to "$BASE_URL/", "Origin" to BASE_URL),
                subtitles = subs,
                tierLabel = "AniChan (Tier 2)"
            )
        }
    }

    private fun searchAnimeId(client: okhttp3.OkHttpClient, titles: List<String>): String? {
        for (q in titles.take(2)) {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val req = Request.Builder()
                .url("$BASE_URL/api/anime/search?q=$encoded")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val arr = JSONObject(resp.body!!.string()).optJSONArray("data")
                        ?: JSONArray(resp.body!!.string())
                    val candTitles = ArrayList<String>()
                    val candIds = ArrayList<String>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        candTitles.add(obj.optString("title", ""))
                        candIds.add(obj.optString("id", obj.optString("slug", "")))
                    }
                    val idx = TitleMatcher.findBestMatchIndex(titles, candTitles)
                    if (idx >= 0) return candIds[idx].takeIf { it.isNotBlank() }
                }
            }
        }
        return null
    }

    private fun findEpisodeId(client: okhttp3.OkHttpClient, animeId: String, epNumber: Int): String? {
        val req = Request.Builder()
            .url("$BASE_URL/api/anime/$animeId/episodes")
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return@use null
                val raw = resp.body!!.string().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data")
                    ?: return@use null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val num = obj.optInt("number", obj.optInt("ep", -1))
                    if (num == epNumber) return@use obj.optString("id", "").takeIf { it.isNotBlank() }
                }
                null
            }
        }.getOrNull()
    }

    private fun decryptPayload(encryptedB64: String, tokenN: String): String? {
        return runCatching {
            val oBytes = Base64.decode(ACTIVE_O_B64, Base64.DEFAULT)
            val bBytes = Base64.decode(ACTIVE_B_B64, Base64.DEFAULT)
            val master = ByteArray(oBytes.size) { i -> (oBytes[i].toInt() xor bBytes[i % bBytes.size].toInt()).toByte() }
            val mac = Mac.getInstance("HmacSHA256").apply {
                init(SecretKeySpec(master, "HmacSHA256"))
            }
            val aesKeyBytes = mac.doFinal(tokenN.toByteArray(StandardCharsets.UTF_8))
            val raw = Base64.decode(encryptedB64, Base64.DEFAULT)
            val iv = raw.copyOfRange(0, 12)
            val cipherBytes = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }
}
