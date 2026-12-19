package id.shisen.app.data.service

import id.shisen.app.data.model.SkipResult
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkTwin
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object AniSkipClient {
    private const val API_BASE = "https://api.aniskip.com/v2/skip-times"
    private const val MIN_SKIP_DURATION_SEC = 25.0
    private const val MAX_SKIP_DURATION_SEC = 150.0
    private const val IDEAL_OP_ED_DURATION_SEC = 89.0
    private const val MAX_INTRO_START_SEC = 420.0
    private const val MIN_OUTRO_START_SEC = 120.0

    fun fetchSkipTimesAsync(malId: Int, episodeNumber: Int, callback: (SkipResult) -> Unit) {
        if (malId <= 0 || episodeNumber <= 0) {
            callback(SkipResult())
            return
        }
        Thread {
            callback(fetchSkipTimesSync(malId, episodeNumber))
        }.start()
    }

    fun fetchSkipTimesSync(
        malId: Int,
        episodeNumber: Int,
        episodeDurationSec: Double = 0.0
    ): SkipResult {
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

            parseAniSkipResponse(body, episodeDurationSec)
        }.getOrElse { SkipResult() }
    }

    fun parseAniSkipResponse(body: String, episodeDurationSec: Double = 0.0): SkipResult {
        return runCatching {
            val json = JSONObject(body)
            if (!json.optBoolean("found", false)) return SkipResult()
            val results = json.optJSONArray("results") ?: return SkipResult()

            var bestIntro: Pair<Double, Double>? = null
            var bestIntroScore = Double.MAX_VALUE
            var bestOutro: Pair<Double, Double>? = null
            var bestOutroScore = Double.MAX_VALUE

            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val skipType = item.optString("skipType", "").lowercase()
                if (skipType != "op" && skipType != "ed") continue

                val itemEpLen = item.optDouble("episodeLength", 0.0)
                if (itemEpLen > 60.0 && episodeDurationSec > 60.0 && abs(itemEpLen - episodeDurationSec) > 120.0) {
                    continue
                }

                val interval = item.optJSONObject("interval") ?: continue
                val startTime = interval.optDouble("startTime", -1.0)
                val endTime = interval.optDouble("endTime", -1.0)
                val isOutro = skipType == "ed"
                if (!isValidInterval(startTime, endTime, isOutro, episodeDurationSec)) continue

                val lenScore = abs((endTime - startTime) - IDEAL_OP_ED_DURATION_SEC)
                if (!isOutro && lenScore < bestIntroScore) {
                    bestIntroScore = lenScore
                    bestIntro = startTime to endTime
                } else if (isOutro && lenScore < bestOutroScore) {
                    bestOutroScore = lenScore
                    bestOutro = startTime to endTime
                }
            }

            sanitizeSkipResult(
                SkipResult(
                    introStartSec = bestIntro?.first ?: -1.0,
                    introEndSec = bestIntro?.second ?: -1.0,
                    outroStartSec = bestOutro?.first ?: -1.0,
                    outroEndSec = bestOutro?.second ?: -1.0
                ),
                episodeDurationSec
            )
        }.getOrElse { SkipResult() }
    }

    fun isValidInterval(
        startSec: Double,
        endSec: Double,
        isOutro: Boolean,
        episodeDurationSec: Double = 0.0
    ): Boolean {
        if (!startSec.isFinite() || !endSec.isFinite()) return false
        if (startSec < 0.0 || endSec <= startSec) return false

        val len = endSec - startSec
        if (len < MIN_SKIP_DURATION_SEC || len > MAX_SKIP_DURATION_SEC) return false

        if (episodeDurationSec > 180.0) {
            if (len > episodeDurationSec * 0.40) return false
            if (endSec > episodeDurationSec + 3.0) return false
        }

        return if (!isOutro) {
            startSec <= MAX_INTRO_START_SEC &&
                (episodeDurationSec <= 180.0 || endSec <= episodeDurationSec * 0.55)
        } else {
            startSec >= MIN_OUTRO_START_SEC &&
                (episodeDurationSec <= 180.0 || startSec >= episodeDurationSec * 0.45)
        }
    }

    fun sanitizeSkipResult(raw: SkipResult, episodeDurationSec: Double = 0.0): SkipResult {
        val validIntro = isValidInterval(raw.introStartSec, raw.introEndSec, isOutro = false, episodeDurationSec)
        val introStart = if (validIntro) raw.introStartSec else -1.0
        val introEnd = if (validIntro) raw.introEndSec else -1.0

        val validOutro = isValidInterval(raw.outroStartSec, raw.outroEndSec, isOutro = true, episodeDurationSec) &&
            (!validIntro || raw.outroStartSec >= introEnd + 30.0)
        val outroStart = if (validOutro) raw.outroStartSec else -1.0
        val outroEnd = if (validOutro) raw.outroEndSec else -1.0

        return SkipResult(introStart, introEnd, outroStart, outroEnd)
    }

    fun mergeValidatedSkip(
        primary: SkipResult,
        fallback: SkipResult,
        episodeDurationSec: Double = 0.0
    ): SkipResult {
        val cleanPrimary = sanitizeSkipResult(primary, episodeDurationSec)
        val cleanFallback = sanitizeSkipResult(fallback, episodeDurationSec)

        val usePrimaryIntro = cleanPrimary.introStartSec >= 0.0 && cleanPrimary.introEndSec > cleanPrimary.introStartSec
        val introStart = if (usePrimaryIntro) cleanPrimary.introStartSec else cleanFallback.introStartSec
        val introEnd = if (usePrimaryIntro) cleanPrimary.introEndSec else cleanFallback.introEndSec

        val usePrimaryOutro = cleanPrimary.outroStartSec >= 0.0 && cleanPrimary.outroEndSec > cleanPrimary.outroStartSec
        val outroStart = if (usePrimaryOutro) cleanPrimary.outroStartSec else cleanFallback.outroStartSec
        val outroEnd = if (usePrimaryOutro) cleanPrimary.outroEndSec else cleanFallback.outroEndSec

        return sanitizeSkipResult(SkipResult(introStart, introEnd, outroStart, outroEnd), episodeDurationSec)
    }
}
