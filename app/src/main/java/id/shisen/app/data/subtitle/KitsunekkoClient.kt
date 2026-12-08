package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.TitleMatcher
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale

object KitsunekkoClient {
    data class JapaneseSubResult(
        val fileName: String,
        val downloadUrl: String
    )

    interface SearchCallback {
        fun onSuccess(results: List<JapaneseSubResult>)
        fun onError(error: String)
    }

    interface DownloadCallback {
        fun onSuccess(cues: List<SubtitleCue>)
        fun onError(error: String)
    }

    private const val BASE_URL = "https://kitsunekko.net"

    fun searchAsync(animeTitle: String, episode: Int, callback: SearchCallback) {
        Thread {
            try {
                val results = searchSync(animeTitle, episode)
                callback.onSuccess(results)
            } catch (e: Exception) {
                callback.onError(e.message ?: "Kitsunekko error")
            }
        }.start()
    }

    fun searchSync(animeTitle: String, episode: Int): List<JapaneseSubResult> {
        val dirReq = Request.Builder()
            .url("$BASE_URL/dirlist.php?dir=subtitles%2Fjapanese%2F")
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .build()

        var bestHref: String? = null
        HttpClientProvider.getClient().newCall(dirReq).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return emptyList()
            val doc = Jsoup.parse(resp.body!!.string(), BASE_URL)
            val links = doc.select("a[href*=dir=subtitles/japanese/], a[href*=dir=subtitles%2Fjapanese%2F]")
            var bestScore = 0.0
            for (a in links) {
                val name = a.text().trim()
                val sc = TitleMatcher.similarityScore(animeTitle, name)
                if (sc > bestScore) {
                    bestScore = sc
                    bestHref = a.absUrl("href")
                }
            }
            if (bestScore < 0.40) bestHref = null
        }

        val targetUrl = bestHref ?: return emptyList()
        val epReq = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .build()
        val out = ArrayList<JapaneseSubResult>()
        val epStr = String.format(Locale.US, "%02d", episode)
        HttpClientProvider.getClient().newCall(epReq).execute().use { resp ->
            if (!resp.isSuccessful || resp.body == null) return emptyList()
            val doc = Jsoup.parse(resp.body!!.string(), BASE_URL)
            for (a in doc.select("a[href]")) {
                val href = a.absUrl("href")
                val name = a.text().trim()
                val low = name.lowercase(Locale.US)
                if (!(low.endsWith(".srt") || low.endsWith(".ass") || low.endsWith(".vtt"))) continue
                if (episode <= 0 || name.contains(epStr) || name.contains(" $episode") || name.contains("E$episode")) {
                    out.add(JapaneseSubResult(fileName = name, downloadUrl = href))
                }
            }
        }
        return out
    }

    fun downloadAndParseAsync(url: String, callback: DownloadCallback) {
        Thread {
            try {
                val safeUrl = url.replace(" ", URLEncoder.encode(" ", "UTF-8").replace("+", "%20"))
                val req = Request.Builder().url(safeUrl).header("User-Agent", HttpClientProvider.USER_AGENT).build()
                HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) {
                        callback.onError("HTTP ${resp.code}")
                        return@Thread
                    }
                    val cues = SubtitleParser.parse(resp.body!!.string())
                    if (cues.isEmpty()) callback.onError("Subtitle Jepang kosong")
                    else callback.onSuccess(cues)
                }
            } catch (e: Exception) {
                callback.onError(e.message ?: "Gagal mengunduh Kitsunekko")
            }
        }.start()
    }
}
