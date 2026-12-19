package id.shisen.app.data.service

import android.util.Base64
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets

object ZokoAnimeParser {
    private const val XOR_KEY = "otaku-embed-v1"
    private val WINDOW_P_RE = Regex("window\\.__P\\s*=\\s*['\"]([^'\"]+)['\"]")

    private val DIRECT_M3U8_RE = Regex("""["'](https?://[^"'\s]+\.m3u8[^"'\s]*)["']""", RegexOption.IGNORE_CASE)

    fun parseEmbedUrl(
        embedUrl: String,
        referer: String = "https://hianime.at/",
        serverLabelOverride: String? = null
    ): StreamSource? {
        return runCatching {
            val origin = Regex("^(https?://[^/]+)").find(embedUrl)?.groupValues?.get(1) ?: "https://zokoanime.video"
            val req = Request.Builder()
                .url(embedUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return null
                val html = resp.body!!.string()
                parseEmbedHtml(html, origin, serverLabelOverride)
            }
        }.getOrNull()
    }

    fun parseEmbedHtml(
        html: String,
        origin: String,
        serverLabelOverride: String? = null
    ): StreamSource? {
        if (html.contains("<title>Player</title>") && html.contains("Not found.")) return null
        val isVidPlayOrigin = origin.contains("vidtube", true) || origin.contains("vidplay", true)
        val serverLabel = serverLabelOverride?.takeIf { it.isNotBlank() }
            ?: if (isVidPlayOrigin) "VidPlay" else "ZokoAnime"

        val encoded = WINDOW_P_RE.find(html)?.groupValues?.get(1)
        if (encoded != null) {
            val decodedBytes = Base64.decode(encoded.trim(), Base64.DEFAULT)
            val keyBytes = XOR_KEY.toByteArray(StandardCharsets.UTF_8)
            val plainBytes = ByteArray(decodedBytes.size)
            for (i in decodedBytes.indices) {
                plainBytes[i] = (decodedBytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
            }
            val jsonStr = String(plainBytes, StandardCharsets.UTF_8)
            val obj = JSONObject(jsonStr)
            var m3u8Url = obj.optString("src", obj.optString("file", obj.optString("url", "")))
            if (m3u8Url.isBlank()) {
                val srcArr = obj.optJSONArray("sources")
                if (srcArr != null && srcArr.length() > 0) {
                    val first = srcArr.optJSONObject(0)
                    m3u8Url = first?.optString("src", first.optString("file", "")).orEmpty()
                }
            }
            if (m3u8Url.startsWith("/")) m3u8Url = origin + m3u8Url
            if (m3u8Url.isNotBlank()) {
                val subs = ArrayList<SubtitleTrack>()
                val tracks = obj.optJSONArray("subtitles") ?: obj.optJSONArray("tracks") ?: JSONArray()
                for (i in 0 until tracks.length()) {
                    val t = tracks.optJSONObject(i) ?: continue
                    val kind = t.optString("kind", "captions")
                    if (kind.equals("thumbnails", true)) continue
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
                                    else -> t.optString("lang", label)
                                },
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
                    serverName = serverLabel,
                    headers = mapOf("Referer" to "$origin/", "Origin" to origin),
                    subtitles = subs,
                    introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                    introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                    outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                    outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                    tierLabel = "$serverLabel · HLS"
                )
            }
        }

        val directM3u8 = DIRECT_M3U8_RE.find(html.replace("\\/", "/"))?.groupValues?.get(1)
            ?.takeIf { it.startsWith("http") } ?: return null
        return StreamSource(
            url = directM3u8,
            isHls = true,
            quality = "HD",
            serverName = serverLabel,
            headers = mapOf("Referer" to "$origin/", "Origin" to origin),
            tierLabel = "$serverLabel · HLS"
        )
    }
}
