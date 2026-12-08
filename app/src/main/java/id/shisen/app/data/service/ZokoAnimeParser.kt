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

    fun parseEmbedUrl(embedUrl: String, referer: String = "https://zokoanime.video/"): StreamSource? {
        return runCatching {
            val req = Request.Builder()
                .url(embedUrl)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", referer)
                .build()
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return null
                val html = resp.body!!.string()
                val encoded = WINDOW_P_RE.find(html)?.groupValues?.get(1) ?: return null
                val decodedBytes = Base64.decode(encoded, Base64.DEFAULT)
                val keyBytes = XOR_KEY.toByteArray(StandardCharsets.UTF_8)
                val plainBytes = ByteArray(decodedBytes.size)
                for (i in decodedBytes.indices) {
                    plainBytes[i] = (decodedBytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
                }
                val jsonStr = String(plainBytes, StandardCharsets.UTF_8)
                val obj = JSONObject(jsonStr)
                val m3u8Url = obj.optString("file", obj.optString("url", ""))
                if (m3u8Url.isBlank()) return null

                val subs = ArrayList<SubtitleTrack>()
                val tracks = obj.optJSONArray("tracks") ?: JSONArray()
                for (i in 0 until tracks.length()) {
                    val t = tracks.optJSONObject(i) ?: continue
                    val kind = t.optString("kind", "captions")
                    if (kind.equals("thumbnails", true)) continue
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
                StreamSource(
                    url = m3u8Url,
                    isHls = true,
                    quality = "HD",
                    serverName = "ZokoAnime",
                    headers = mapOf("Referer" to "https://zokoanime.video/", "Origin" to "https://zokoanime.video"),
                    subtitles = subs,
                    introStartSec = intro?.optDouble("start", -1.0) ?: -1.0,
                    introEndSec = intro?.optDouble("end", -1.0) ?: -1.0,
                    outroStartSec = outro?.optDouble("start", -1.0) ?: -1.0,
                    outroEndSec = outro?.optDouble("end", -1.0) ?: -1.0,
                    tierLabel = "ZokoAnime"
                )
            }
        }.getOrNull()
    }
}
