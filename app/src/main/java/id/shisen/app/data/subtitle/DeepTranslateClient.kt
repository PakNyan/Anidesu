package id.shisen.app.data.subtitle

import android.content.Context
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

object DeepTranslateClient {
    private val DEEP_ENDPOINTS = listOf(
        "https://deeptranslate.ai/api/text-translator",
        "https://api.deeptranslate.ai/api/text-translator"
    )
    private val LINGVA_PROXIES = listOf(
        "https://lingva.ml/api/v1/en/id/",
        "https://lingva.lunar.icu/api/v1/en/id/",
        "https://translate.plausibility.cloud/api/v1/en/id/"
    )
    private val LIBRE_PROXIES = listOf(
        "https://translate.terraprint.co/translate"
    )
    private const val MODEL_ID = "ai:3"
    private const val FIRST_BATCH_SIZE = 10
    private const val BATCH_SIZE = 25
    private const val MIRROR_COOLDOWN_MS = 60_000L

    private const val PROMPT_PREFIX =
        "[Petunjuk: Terjemahkan dialog English anime berikut ke 100% bahasa Indonesia fansub santai dan luwes " +
            "(gunakan aku/kamu, gaya percakapan alami, DILARANG menyisipkan kata/klausa Inggris atau menyalin teks Inggris). " +
            "Pertahankan nomor urut dan format timestamp SRT persis seperti aslinya.]\n\n"

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val HTTP_CLIENT by lazy {
        HttpClientProvider.getClient().newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }
    private val EXECUTOR = Executors.newCachedThreadPool()
    private val MIRROR_COOLDOWN_UNTIL = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val SRT_BLOCK_PATTERN = Pattern.compile(
        "(\\d+)\\s*\\r?\\n(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})\\s*-->\\s*(\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})\\s*\\r?\\n([\\s\\S]*?)(?=(?:\\r?\\n\\s*\\d+\\s*\\r?\\n\\d{2}:\\d{2}:\\d{2}|$))",
        Pattern.MULTILINE
    )

    interface Callback {
        fun onProgress(progress: Int, total: Int)
        fun onPartialSuccess(partialCues: List<SubtitleCue>) {}
        fun onSuccess(translatedCues: List<SubtitleCue>)
        fun onError(error: String)
    }

    fun translateAsync(
        context: Context?,
        sourceUrl: String?,
        cues: List<SubtitleCue>?,
        forceRefresh: Boolean = false,
        isCancelled: (() -> Boolean)? = null,
        callback: Callback?
    ) {
        if (cues.isNullOrEmpty()) {
            callback?.onError("Daftar subtitle kosong")
            return
        }
        EXECUTOR.execute {
            if (isCancelled?.invoke() == true) return@execute
            val cacheFile = getCacheFile(context, generateCacheKey(sourceUrl, cues))
            if (!forceRefresh && cacheFile != null && cacheFile.exists() && cacheFile.length() > 0) {
                val cached = loadFromDiskCache(cacheFile)
                if (cached.isNotEmpty() &&
                    !AiSubtitleService.containsDominantArabicScript(cached) &&
                    !AiSubtitleService.hasExcessiveUntranslatedEnglish(cues, cached)
                ) {
                    callback?.onSuccess(finalizeCues(cached))
                    return@execute
                } else if (cached.isNotEmpty()) {
                    cacheFile.delete()
                }
            }
            var errMsg = "DeepTranslate gagal menerjemahkan subtitle"
            try {
                val translated = translateBatchesSync(cues, isCancelled, callback)
                if (isCancelled?.invoke() == true) return@execute
                if (!translated.isNullOrEmpty()) {
                    val finalized = finalizeCues(translated)
                    if (cacheFile != null &&
                        !AiSubtitleService.containsDominantArabicScript(finalized) &&
                        !AiSubtitleService.hasExcessiveUntranslatedEnglish(cues, finalized)
                    ) {
                        saveToDiskCache(cacheFile, finalized)
                    }
                    callback?.onSuccess(finalized)
                    return@execute
                }
            } catch (e: Exception) {
                if (!e.message.isNullOrEmpty()) errMsg = e.message!!
            }
            if (isCancelled?.invoke() != true) {
                callback?.onError(errMsg)
            }
        }
    }

    private fun translateBatchesSync(
        cues: List<SubtitleCue>,
        isCancelled: (() -> Boolean)?,
        callback: Callback?
    ): List<SubtitleCue>? {
        val total = cues.size
        val ranges = ArrayList<IntRange>()
        val firstEnd = minOf(FIRST_BATCH_SIZE, total)
        ranges.add(0 until firstEnd)
        var i = firstEnd
        while (i < total) {
            val end = minOf(i + BATCH_SIZE, total)
            ranges.add(i until end)
            i = end
        }
        val numBatches = ranges.size
        val batchResults = arrayOfNulls<List<SubtitleCue>>(numBatches)
        val completed = java.util.concurrent.atomic.AtomicInteger(0)
        val lock = Any()
        val pool = Executors.newFixedThreadPool(minOf(5, maxOf(1, numBatches)))
        try {
            val tasks = ranges.mapIndexed { bi, r ->
                java.util.concurrent.Callable {
                    if (isCancelled?.invoke() == true) return@Callable null
                    val batch = cues.subList(r.first, r.last + 1)
                    val translatedBatch = translateSingleBatch(batch, r.first + 1, bi)
                        ?: throw IOException("Gagal menerjemahkan batch cue DeepTranslate")
                    synchronized(lock) {
                        batchResults[bi] = translatedBatch
                        val doneNow = minOf(total, completed.addAndGet(batch.size))
                        if (isCancelled?.invoke() != true) {
                            callback?.onProgress(doneNow, total)
                            val contiguous = ArrayList<SubtitleCue>()
                            for (k in 0 until numBatches) {
                                val b = batchResults[k] ?: break
                                contiguous.addAll(b)
                            }
                            if (contiguous.isNotEmpty()) {
                                callback?.onPartialSuccess(finalizeCues(contiguous))
                            }
                        }
                    }
                    null
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        if (isCancelled?.invoke() == true) return null
        val result = ArrayList<SubtitleCue>(total)
        for (b in batchResults) {
            if (b == null) return null
            result.addAll(b)
        }
        return result
    }

    private fun translateSingleBatch(
        batch: List<SubtitleCue>,
        startIndex: Int,
        batchIndex: Int
    ): List<SubtitleCue>? {
        // 1) Multi-endpoint DeepTranslate API mirrors
        val srtPayload = buildSrtString(batch, startIndex)
        val textPayload = PROMPT_PREFIX + srtPayload
        val bodyJson = JSONObject().apply {
            put("modelId", MODEL_ID)
            put("sourceLanguage", "en")
            put("targetLanguage", "id")
            put("text", textPayload)
        }.toString()

        val now = System.currentTimeMillis()
        for (i in DEEP_ENDPOINTS.indices) {
            val apiUrl = DEEP_ENDPOINTS[(batchIndex + i) % DEEP_ENDPOINTS.size]
            if ((MIRROR_COOLDOWN_UNTIL[apiUrl] ?: 0L) > now) continue
            val req = Request.Builder()
                .url(apiUrl)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Referer", "https://deeptranslate.ai/translate")
                .header("Origin", "https://deeptranslate.ai")
                .build()
            var succeeded = false
            runCatching {
                HTTP_CLIENT.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful && resp.body != null) {
                        val rawStr = resp.body!!.string()
                        val translationText = runCatching { JSONObject(rawStr).optString("translation", "") }.getOrDefault("")
                        if (translationText.isNotBlank()) {
                            val parsed = parseSrtTranslation(batch, translationText)
                            if (parsed != null && parsed.size == batch.size &&
                                !AiSubtitleService.hasExcessiveUntranslatedEnglish(batch, parsed)
                            ) {
                                succeeded = true
                                return parsed
                            }
                        }
                    }
                }
            }
            if (!succeeded) MIRROR_COOLDOWN_UNTIL[apiUrl] = System.currentTimeMillis() + MIRROR_COOLDOWN_MS
        }

        // 2) Multi-endpoint LibreTranslate & Lingva proxies (line-delimited batch)
        tryTranslateViaLibreProxies(batch, batchIndex)?.let { return it }
        tryTranslateViaLingvaProxies(batch, batchIndex)?.let { return it }

        // 3) Resilient fallback: Google GTX multi-endpoint + SmartLexicon fansub post-processing
        val gtxTexts = runCatching { GtxTranslator.translateBatchSync(batch) }.getOrNull()
        if (gtxTexts != null && gtxTexts.size == batch.size) {
            return batch.indices.map { i ->
                val tr = gtxTexts[i]
                val sanitized = SmartLexicon.sanitizeFansubId(tr.ifBlank { batch[i].text }, false)
                SubtitleCue(batch[i].startMs, batch[i].endMs, sanitized)
            }
        }
        return batch.map { SubtitleCue(it.startMs, it.endMs, SmartLexicon.applyUniversalLexicon(it.text)) }
    }

    private fun tryTranslateViaLibreProxies(batch: List<SubtitleCue>, batchIndex: Int): List<SubtitleCue>? {
        val joined = batch.joinToString("\n§§§\n") {
            SmartLexicon.normalizeEnglishOcr(it.text).replace("\n", " / ").trim()
        }
        val payload = JSONObject().apply {
            put("q", joined)
            put("source", "en")
            put("target", "id")
            put("format", "text")
        }.toString()

        val now = System.currentTimeMillis()
        for (i in LIBRE_PROXIES.indices) {
            val url = LIBRE_PROXIES[(batchIndex + i) % LIBRE_PROXIES.size]
            if ((MIRROR_COOLDOWN_UNTIL[url] ?: 0L) > now) continue
            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            var succeeded = false
            runCatching {
                HTTP_CLIENT.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val trText = JSONObject(resp.body!!.string()).optString("translatedText", "")
                    val lines = trText.split(Regex("\\s*§§§\\s*"))
                    if (lines.size == batch.size) {
                        val out = batch.indices.map { k ->
                            val clean = SmartLexicon.sanitizeFansubId(lines[k].replace(" / ", "\n").trim(), false)
                            SubtitleCue(batch[k].startMs, batch[k].endMs, clean.ifBlank { batch[k].text })
                        }
                        if (!AiSubtitleService.hasExcessiveUntranslatedEnglish(batch, out)) {
                            succeeded = true
                            return out
                        }
                    }
                }
            }
            if (!succeeded) MIRROR_COOLDOWN_UNTIL[url] = System.currentTimeMillis() + MIRROR_COOLDOWN_MS
        }
        return null
    }

    private fun tryTranslateViaLingvaProxies(batch: List<SubtitleCue>, batchIndex: Int): List<SubtitleCue>? {
        val joined = batch.joinToString("\n###\n") {
            SmartLexicon.normalizeEnglishOcr(it.text).replace("\n", " ").trim()
        }
        val encoded = URLEncoder.encode(joined, "UTF-8").replace("+", "%20")
        val now = System.currentTimeMillis()
        for (i in LINGVA_PROXIES.indices) {
            val base = LINGVA_PROXIES[(batchIndex + i) % LINGVA_PROXIES.size]
            if ((MIRROR_COOLDOWN_UNTIL[base] ?: 0L) > now) continue
            val url = base + encoded
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            var succeeded = false
            runCatching {
                HTTP_CLIENT.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) return@use
                    val trText = JSONObject(resp.body!!.string()).optString("translation", "")
                    val lines = trText.split(Regex("\\s*###\\s*"))
                    if (lines.size == batch.size) {
                        val out = batch.indices.map { k ->
                            val clean = SmartLexicon.sanitizeFansubId(lines[k].trim(), false)
                            SubtitleCue(batch[k].startMs, batch[k].endMs, clean.ifBlank { batch[k].text })
                        }
                        if (!AiSubtitleService.hasExcessiveUntranslatedEnglish(batch, out)) {
                            succeeded = true
                            return out
                        }
                    }
                }
            }
            if (!succeeded) MIRROR_COOLDOWN_UNTIL[base] = System.currentTimeMillis() + MIRROR_COOLDOWN_MS
        }
        return null
    }

    private fun buildSrtString(cues: List<SubtitleCue>, startIndex: Int): String {
        val sb = StringBuilder()
        var idx = startIndex
        for (c in cues) {
            sb.append(idx).append('\n')
            sb.append(formatSrtTime(c.startMs)).append(" --> ").append(formatSrtTime(c.endMs)).append('\n')
            sb.append(SmartLexicon.normalizeEnglishOcr(c.text).trim()).append("\n\n")
            idx++
        }
        return sb.toString()
    }

    private fun parseSrtTranslation(originalBatch: List<SubtitleCue>, srtOutput: String): List<SubtitleCue>? {
        if (srtOutput.isEmpty()) return null
        var cleanText = srtOutput
        val promptEnd = cleanText.indexOf("]\n")
        if (promptEnd != -1 && cleanText.startsWith("[")) {
            cleanText = cleanText.substring(promptEnd + 2).trim()
        }
        val m = SRT_BLOCK_PATTERN.matcher(cleanText)
        val translatedTexts = ArrayList<String>()
        while (m.find()) {
            m.group(4)?.let { translatedTexts.add(it.trim()) }
        }
        if (translatedTexts.size != originalBatch.size) return null
        return originalBatch.indices.map { i ->
            val orig = originalBatch[i]
            SubtitleCue(orig.startMs, orig.endMs, translatedTexts[i])
        }
    }

    private fun finalizeCues(cues: List<SubtitleCue>): List<SubtitleCue> {
        val sanitized = SmartLexicon.sanitizeAdsAndWatermarks(cues).ifEmpty { cues }
        return SmartLexicon.sanitizeCuesWithContext(sanitized, "fansub", 3, 15.0)
    }

    private fun formatSrtTime(ms: Long): String {
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        val s = (ms % 60_000) / 1000
        val msec = ms % 1000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, msec)
    }

    private fun generateCacheKey(sourceUrl: String?, cues: List<SubtitleCue>): String {
        return runCatching {
            val md = MessageDigest.getInstance("MD5")
            if (sourceUrl != null) md.update(sourceUrl.toByteArray(StandardCharsets.UTF_8))
            md.update(cues.size.toString().toByteArray(StandardCharsets.UTF_8))
            "deeptranslate_v4_" + md.digest().joinToString("") { "%02x".format(it) }
        }.getOrElse { "deeptranslate_v4_${sourceUrl?.hashCode() ?: cues.size}" }
    }

    private fun getCacheFile(context: Context?, key: String): File? {
        if (context == null) return null
        val dir = File(context.cacheDir, "sub_deeptranslate").apply { if (!exists()) mkdirs() }
        return File(dir, "$key.cache")
    }

    private fun saveToDiskCache(file: File, cues: List<SubtitleCue>) {
        runCatching {
            val body = cues.joinToString("\n") { "${it.startMs}|${it.endMs}|${it.text.replace("\n", "\\n")}" }
            file.writeText(body, StandardCharsets.UTF_8)
        }
    }

    private fun loadFromDiskCache(file: File): List<SubtitleCue> {
        return runCatching {
            file.readText(StandardCharsets.UTF_8).lines().mapNotNull { l ->
                if (l.isBlank()) null
                else {
                    val parts = l.split("|", limit = 3)
                    if (parts.size == 3) {
                        SubtitleCue(parts[0].toLong(), parts[1].toLong(), parts[2].replace("\\n", "\n"))
                    } else null
                }
            }
        }.getOrElse { emptyList() }
    }
}
