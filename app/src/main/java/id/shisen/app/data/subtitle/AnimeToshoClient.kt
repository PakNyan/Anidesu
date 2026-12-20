package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.Request
import org.json.JSONArray
import org.tukaani.xz.XZInputStream
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

object AnimeToshoClient {
    data class SubtitleSearchResult(
        val id: Long = 0L,
        val fileName: String,
        val releaseGroup: String = "",
        val language: String = "id",
        val format: String = "ass",
        val downloadUrl: String,
        val score: Double = 0.0
    )

    interface SearchCallback {
        fun onSuccess(results: List<SubtitleSearchResult>)
        fun onError(error: String)
    }

    interface DownloadCallback {
        fun onSuccess(cues: List<SubtitleCue>)
        fun onError(error: String)
    }

    private val EP_REGEX = Regex("(?i)(?:\\bE|EP|Episode|-)\\s*0*(\\d{1,4})(?:v\\d)?\\b")

    fun searchAsync(
        animeTitle: String,
        episode: Int,
        isMovie: Boolean = false,
        langMode: String = "id",
        callback: SearchCallback
    ) {
        Thread {
            try {
                val results = searchSync(animeTitle, episode, isMovie, langMode)
                callback.onSuccess(results)
            } catch (e: Exception) {
                callback.onError(e.message ?: "AnimeTosho search error")
            }
        }.start()
    }

    fun searchSync(
        animeTitle: String,
        episode: Int,
        isMovie: Boolean = false,
        langMode: String = "id"
    ): List<SubtitleSearchResult> {
        val cleanTitle = animeTitle.replace(Regex("[^a-zA-Z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        val query = if (isMovie) cleanTitle else "$cleanTitle ${String.format(Locale.US, "%02d", episode)}"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://feed.animetosho.org/json?q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .build()

        val fastClient = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(7, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val results = ArrayList<SubtitleSearchResult>()
        fastClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return emptyList()
            val arr = JSONArray(resp.body!!.string())
            for (i in 0 until minOf(arr.length(), 25)) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("title", "")
                val sim = TitleMatcher.similarityScore(animeTitle, title)
                if (sim < 0.35) continue
                if (!isMovie && episode > 0) {
                    val epNum = EP_REGEX.find(title)?.groupValues?.get(1)?.toIntOrNull()
                    if (epNum != null && epNum != episode) continue
                }
                val toshoId = item.optLong("id", 0L)
                val attachments = item.optJSONArray("attachments") ?: continue
                for (j in 0 until attachments.length()) {
                    val att = attachments.optJSONObject(j) ?: continue
                    val fn = att.optString("filename", "")
                    val attUrl = att.optString("url", "")
                    if (attUrl.isBlank()) continue
                    val fnLow = fn.lowercase(Locale.US)
                    val isSub = fnLow.contains(".ass") || fnLow.contains(".srt") || fnLow.contains(".vtt")
                    if (!isSub) continue
                    val isId = fnLow.contains(".id.") || fnLow.contains(".ind.") || fnLow.contains("indo")
                    val isEn = fnLow.contains(".en.") || fnLow.contains(".eng.") || !isId
                    if (langMode == "id" && !isId) continue
                    if (langMode == "en" && isId) continue
                    val lang = if (isId) "id" else if (isEn) "en" else "other"
                    val fmt = when {
                        fnLow.contains(".ass") -> "ass"
                        fnLow.contains(".vtt") -> "vtt"
                        else -> "srt"
                    }
                    results.add(
                        SubtitleSearchResult(
                            id = toshoId,
                            fileName = fn.ifEmpty { title },
                            releaseGroup = title.substringAfter('[', "").substringBefore(']', ""),
                            language = lang,
                            format = fmt,
                            downloadUrl = attUrl,
                            score = sim + (if (isId) 1.0 else 0.0)
                        )
                    )
                }
            }
        }
        return results.sortedByDescending { it.score }
    }

    fun downloadAndParseAsync(url: String, callback: DownloadCallback) {
        Thread {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", HttpClientProvider.USER_AGENT)
                    .build()
                val fastClient = HttpClientProvider.getClient().newBuilder()
                    .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(7, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                fastClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) {
                        callback.onError("HTTP ${resp.code}")
                        return@Thread
                    }
                    val bytes = resp.body!!.bytes()
                    val text = decompressBytes(url, bytes)
                    val cues = SubtitleParser.parse(text)
                    if (cues.isEmpty()) {
                        callback.onError("Subtitle kosong")
                    } else {
                        callback.onSuccess(cues)
                    }
                }
            } catch (e: Exception) {
                callback.onError(e.message ?: "Gagal unduh subtitle AnimeTosho")
            }
        }.start()
    }

    private fun decompressBytes(url: String, bytes: ByteArray): String {
        val low = url.lowercase(Locale.US)
        return when {
            low.endsWith(".xz") || (bytes.size >= 6 && bytes[0] == 0xFD.toByte() && bytes[1] == '7'.code.toByte()) -> {
                XZInputStream(ByteArrayInputStream(bytes)).use { it.readBytes().toString(StandardCharsets.UTF_8) }
            }
            low.endsWith(".gz") || (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) -> {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes().toString(StandardCharsets.UTF_8) }
            }
            low.endsWith(".zip") || (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) -> {
                ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val n = entry.name.lowercase(Locale.US)
                        if (!entry.isDirectory && (n.endsWith(".ass") || n.endsWith(".srt") || n.endsWith(".vtt"))) {
                            return zis.readBytes().toString(StandardCharsets.UTF_8)
                        }
                        entry = zis.nextEntry
                    }
                    ""
                }
            }
            else -> String(bytes, StandardCharsets.UTF_8)
        }
    }
}
