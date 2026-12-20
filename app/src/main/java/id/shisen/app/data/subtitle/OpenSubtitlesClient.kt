package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream

object OpenSubtitlesClient {
    data class SubtitleSearchResult(
        val fileName: String,
        val releaseName: String = "",
        val language: String = "id",
        val format: String = "srt",
        val downloadUrl: String,
        val downloadsCount: Int = 0
    )

    interface SearchCallback {
        fun onSuccess(results: List<SubtitleSearchResult>)
        fun onError(error: String)
    }

    interface DownloadCallback {
        fun onSuccess(cues: List<SubtitleCue>)
        fun onError(error: String)
    }

    fun searchAsync(
        animeTitle: String,
        episode: Int,
        isMovie: Boolean = false,
        langMode: String = "id",
        callback: SearchCallback
    ) {
        Thread {
            try {
                callback.onSuccess(searchSync(animeTitle, episode, isMovie, langMode))
            } catch (e: Exception) {
                callback.onError(e.message ?: "OpenSubtitles error")
            }
        }.start()
    }

    fun searchSync(
        animeTitle: String,
        episode: Int,
        isMovie: Boolean = false,
        langMode: String = "id"
    ): List<SubtitleSearchResult> {
        val osLang = if (langMode == "en") "eng" else "ind"
        val encodedQuery = URLEncoder.encode(animeTitle.trim(), "UTF-8")
        val url = if (isMovie) {
            "https://rest.opensubtitles.org/search/query-$encodedQuery/sublanguageid-$osLang"
        } else {
            "https://rest.opensubtitles.org/search/episode-$episode/query-$encodedQuery/sublanguageid-$osLang"
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "TemporaryUserAgent")
            .header("Accept", "application/json")
            .build()

        val fastClient = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(7, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val out = ArrayList<SubtitleSearchResult>()
        fastClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return emptyList()
            val body = resp.body!!.string().trim()
            if (!body.startsWith("[")) return emptyList()
            val arr = JSONArray(body)
            for (i in 0 until minOf(arr.length(), 15)) {
                val obj = arr.optJSONObject(i) ?: continue
                val movieName = obj.optString("MovieName", "")
                if (TitleMatcher.similarityScore(animeTitle, movieName) < 0.35) continue
                val dlUrl = obj.optString("SubDownloadLink", "")
                if (dlUrl.isBlank()) continue
                out.add(
                    SubtitleSearchResult(
                        fileName = obj.optString("SubFileName", "sub.srt"),
                        releaseName = obj.optString("MovieReleaseName", ""),
                        language = if (osLang == "eng") "en" else "id",
                        format = obj.optString("SubFormat", "srt"),
                        downloadUrl = dlUrl,
                        downloadsCount = obj.optInt("SubDownloadsCnt", 0)
                    )
                )
            }
        }
        return out.sortedByDescending { it.downloadsCount }
    }

    fun downloadAndParseAsync(url: String, callback: DownloadCallback) {
        Thread {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TemporaryUserAgent")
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
                    val raw = resp.body!!.bytes()
                    val text = if (url.lowercase(Locale.US).endsWith(".gz") ||
                        (raw.size >= 2 && raw[0] == 0x1F.toByte() && raw[1] == 0x8B.toByte())
                    ) {
                        GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes().toString(StandardCharsets.UTF_8) }
                    } else {
                        String(raw, StandardCharsets.UTF_8)
                    }
                    val cues = SubtitleParser.parse(text)
                    if (cues.isEmpty()) callback.onError("Subtitle OpenSubtitles kosong")
                    else callback.onSuccess(cues)
                }
            } catch (e: Exception) {
                callback.onError(e.message ?: "Gagal mengunduh OpenSubtitles")
            }
        }.start()
    }
}
