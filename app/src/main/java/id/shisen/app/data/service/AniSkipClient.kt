package id.shisen.app.data.service

import id.shisen.app.data.model.SkipResult
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkTwin
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AniSkipClient {
    private const val API_BASE = "https://api.aniskip.com/v2/skip-times"

    fun fetchSkipTimesAsync(malId: Int, episodeNumber: Int, callback: (SkipResult) -> Unit) {
        if (malId <= 0 || episodeNumber <= 0) {
            callback(SkipResult())
            return
        }
        Thread {
            callback(fetchSkipTimesSync(malId, episodeNumber))
        }.start()
    }

    fun fetchSkipTimesSync(malId: Int, episodeNumber: Int): SkipResult {
        if (malId <= 0 || episodeNumber <= 0) return SkipResult()
        val url = "$API_BASE/$malId/$episodeNumber?types[]=op&types[]=ed&episodeLength=0"
        return runCatching {
            val body = NetworkTwin.executeDedup("aniskip:$malId:$episodeNumber") {
                val client = HttpClientProvider.getClient().newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", HttpClientProvider.USER_AGENT)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            } ?: return SkipResult()

            val json = JSONObject(body)
            if (!json.optBoolean("found", false)) return SkipResult()
            val results = json.optJSONArray("results") ?: return SkipResult()
            var introStart = -1.0
            var introEnd = -1.0
            var outroStart = -1.0
            var outroEnd = -1.0
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val skipType = item.optString("skipType", "")
                val interval = item.optJSONObject("interval") ?: continue
                val startTime = interval.optDouble("startTime", -1.0)
                val endTime = interval.optDouble("endTime", -1.0)
                if (startTime >= 0.0 && endTime > startTime) {
                    if (skipType == "op" && introStart < 0.0) {
                        introStart = startTime
                        introEnd = endTime
                    } else if (skipType == "ed" && outroStart < 0.0) {
                        outroStart = startTime
                        outroEnd = endTime
                    }
                }
            }
            SkipResult(introStart, introEnd, outroStart, outroEnd)
        }.getOrElse { SkipResult() }
    }
}
