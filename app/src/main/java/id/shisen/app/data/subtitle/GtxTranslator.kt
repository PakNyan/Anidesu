package id.shisen.app.data.subtitle

import android.content.Context
import android.text.Html
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

object GtxTranslator {
    interface TranslateCallback {
        fun onProgress(progress: Int, total: Int)
        fun onSuccess(translatedCues: List<SubtitleCue>)
        fun onError(error: String)
        fun onPartialSuccess(partialCues: List<SubtitleCue>) {}
    }

    interface TextTranslateCallback {
        fun onSuccess(translatedText: String)
        fun onError()
    }

    private const val FIRST_BATCH_SIZE = 10
    private const val BATCH_SIZE = 30
    private const val RETRY_CHUNK_SIZE = 5
    private const val MAX_WORKERS = 6
    private val TEXT_CACHE = ConcurrentHashMap<String, String>()
    private val P_TAG_RE = Pattern.compile("<p\\s+id=[\"']?\\s*(\\d+)\\s*[\"']?\\s*>(.*?)</p>", Pattern.DOTALL)

    @Volatile
    internal var baseEndpointsOverride: Array<String>? = null

    private val ENDPOINTS = arrayOf(
        "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=en&tl=id",
        "https://clients5.google.com/translate_a/t?client=tw-ob&sl=en&tl=id",
        "https://translate.google.com/translate_a/t?client=dict-chrome-ex&sl=en&tl=id",
        "https://translate.googleapis.com/translate_a/t?client=dict-chrome-ex&sl=en&tl=id",
        "https://translate.googleapis.com/translate_a/single?client=dict-chrome-ex&sl=en&tl=id&dt=t"
    )

    internal fun activeEndpoints(): Array<String> = baseEndpointsOverride ?: ENDPOINTS

    internal fun computeBatchRanges(totalCues: Int): List<IntRange> {
        if (totalCues <= 0) return emptyList()
        val ranges = ArrayList<IntRange>()
        val firstEnd = minOf(FIRST_BATCH_SIZE, totalCues)
        ranges.add(0 until firstEnd)
        var startIdx = firstEnd
        while (startIdx < totalCues) {
            val endIdx = minOf(startIdx + BATCH_SIZE, totalCues)
            ranges.add(startIdx until endIdx)
            startIdx = endIdx
        }
        return ranges
    }

    fun translateAsync(
        context: Context?,
        sourceIdentifier: String,
        cues: List<SubtitleCue>?,
        protectedTerms: List<String>? = null,
        sourceLang: String = "en",
        forceRefresh: Boolean = false,
        callback: TranslateCallback?
    ) {
        if (cues.isNullOrEmpty()) {
            callback?.onError("Tidak ada cue subtitle untuk diterjemahkan")
            return
        }
        val resolvedSourceLang = sourceLang.trim().lowercase(Locale.US).ifEmpty { "en" }
        val isEnglishSource = resolvedSourceLang == "en"
        val canonicalLookup = HashMap<String, String>()
        val maskPattern = if (isEnglishSource) {
            SmartLexicon.compileSafeGtxMaskPattern(protectedTerms, canonicalLookup)
        } else null
        val glossarySignature = Integer.toHexString(canonicalLookup.keys.hashCode())

        Thread {
            try {
                var cacheFile: File? = null
                if (context != null) {
                    val suffix = if (isEnglishSource) "_gtx_id_v7" else "_gtx_id_${resolvedSourceLang}_v7"
                    val cacheKey = sha1("$sourceIdentifier|$glossarySignature$suffix")
                    val cacheDir = File(context.cacheDir, "sub_cache").apply { if (!exists()) mkdirs() }
                    cacheFile = File(cacheDir, "$cacheKey.json")
                }

                if (!forceRefresh && cacheFile != null && cacheFile.exists() && cacheFile.length() > 0) {
                    runCatching {
                        val cachedCues = deserializeCues(cacheFile.readText(StandardCharsets.UTF_8))
                        if (cachedCues.isNotEmpty() && !AiSubtitleService.containsDominantArabicScript(cachedCues)) {
                            val untranslated = countUntranslatedCues(cues, cachedCues, isEnglishSource)
                            val corrupt = untranslated * 100 / cues.size > 35
                            if (corrupt) {
                                cacheFile.delete()
                            } else {
                                callback?.onSuccess(cachedCues)
                                return@Thread
                            }
                        } else if (AiSubtitleService.containsDominantArabicScript(cachedCues)) {
                            cacheFile.delete()
                        }
                    }
                }

                if (!HttpClientProvider.isNetworkAvailable(context)) {
                    callback?.onError("Tidak ada koneksi internet")
                    return@Thread
                }

                val client = HttpClientProvider.getClient().newBuilder()
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .build()

                val totalCues = cues.size
                val ranges = computeBatchRanges(totalCues)
                val endpoints = activeEndpoints()
                val numBatches = ranges.size
                val batchResults = arrayOfNulls<List<SubtitleCue>>(numBatches)
                val completedCues = AtomicInteger(0)
                val translatedTotal = AtomicInteger(0)
                val lock = Any()
                val pool = Executors.newFixedThreadPool(minOf(MAX_WORKERS, maxOf(1, numBatches)))

                try {
                    val tasks = ranges.mapIndexed { bi, r ->
                        Callable {
                            val batch = cues.subList(r.first, r.last + 1)
                            val trTexts = translateBatch(
                                client, batch, maskPattern, canonicalLookup, resolvedSourceLang,
                                endpoints, startEpIdx = bi % maxOf(1, endpoints.size)
                            )
                            val outBatch = ArrayList<SubtitleCue>(batch.size)
                            var batchTranslated = 0
                            for (j in batch.indices) {
                                val orig = batch[j]
                                val trText = trTexts.getOrNull(j)?.takeIf { it.isNotEmpty() } ?: orig.text
                                if (!trText.equals(orig.text, ignoreCase = true)) {
                                    batchTranslated++
                                    translatedTotal.incrementAndGet()
                                }
                                outBatch.add(SubtitleCue(orig.startMs, orig.endMs, trText))
                            }
                            synchronized(lock) {
                                batchResults[bi] = outBatch
                                val doneNow = completedCues.addAndGet(batch.size)
                                callback?.onProgress(doneNow, totalCues)
                                if (batchTranslated > 0 && translatedTotal.get() * 100 / maxOf(1, doneNow) > 25) {
                                    val contiguous = ArrayList<SubtitleCue>()
                                    for (k in 0 until numBatches) {
                                        val b = batchResults[k] ?: break
                                        contiguous.addAll(b)
                                    }
                                    if (contiguous.isNotEmpty()) callback?.onPartialSuccess(contiguous)
                                }
                            }
                            null
                        }
                    }
                    pool.invokeAll(tasks).forEach { it.get() }
                } finally {
                    pool.shutdownNow()
                }

                val translated = ArrayList<SubtitleCue>(totalCues)
                batchResults.forEach { if (it != null) translated.addAll(it) }
                val sanitized = SmartLexicon.sanitizeCuesWithContext(translated, "gtx+", 3, 15.0)
                val untranslatedCount = countUntranslatedCues(cues, sanitized, isEnglishSource)
                val untranslatedPct = if (cues.isEmpty()) 0 else untranslatedCount * 100 / cues.size
                val success = cues.isEmpty() || untranslatedPct <= 80
                val cacheWorthy = cues.isEmpty() || untranslatedPct <= 35

                if (cacheFile != null && cacheWorthy && !AiSubtitleService.containsDominantArabicScript(sanitized)) {
                    runCatching { cacheFile.writeText(serializeCues(sanitized), StandardCharsets.UTF_8) }
                }

                if (success) {
                    callback?.onSuccess(sanitized)
                } else {
                    callback?.onError("Terjemahan GTX tidak berhasil")
                }
            } catch (e: Exception) {
                callback?.onError("Gagal menerjemahkan subtitle: ${e.message}")
            }
        }.start()
    }

    fun translateBatchSync(cues: List<SubtitleCue>): List<String> {
        if (cues.isEmpty()) return emptyList()
        if (baseEndpointsOverride == null && !HttpClientProvider.isNetworkAvailable()) return cues.map { it.text }
        val client = HttpClientProvider.getClient().newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        val canonicalLookup = HashMap<String, String>()
        val maskPattern = SmartLexicon.compileSafeGtxMaskPattern(null, canonicalLookup)
        val endpoints = activeEndpoints()
        val ranges = computeBatchRanges(cues.size)
        if (ranges.size <= 1) {
            return translateBatch(client, cues, maskPattern, canonicalLookup, "en", endpoints, 0)
        }
        val chunkOut = arrayOfNulls<List<String>>(ranges.size)
        val pool = Executors.newFixedThreadPool(minOf(4, ranges.size))
        try {
            val tasks = ranges.mapIndexed { idx, r ->
                Callable {
                    val sub = cues.subList(r.first, r.last + 1)
                    chunkOut[idx] = translateBatch(
                        client, sub, maskPattern, canonicalLookup, "en", endpoints, idx % maxOf(1, endpoints.size)
                    )
                    null
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
        val results = ArrayList<String>(cues.size)
        for (i in ranges.indices) {
            results.addAll(chunkOut[i] ?: cues.subList(ranges[i].first, ranges[i].last + 1).map { it.text })
        }
        return results
    }

    private fun countUntranslatedCues(
        srcCues: List<SubtitleCue>,
        dstCues: List<SubtitleCue>,
        isEnglishSource: Boolean
    ): Int {
        val limit = minOf(srcCues.size, dstCues.size)
        var count = 0
        for (i in 0 until limit) {
            val src = srcCues[i].text
            val dst = dstCues[i].text
            if (isEnglishSource) {
                if (SmartLexicon.isLikelyUntranslatedEnglish(src, dst)) count++
            } else if (src.any { it.isLetter() } && dst.trim().equals(src.trim(), ignoreCase = true)) {
                count++
            }
        }
        return count
    }

    private fun translateBatch(
        client: OkHttpClient,
        batch: List<SubtitleCue>,
        maskPattern: Pattern?,
        canonicalLookup: Map<String, String>,
        sourceLang: String,
        endpoints: Array<String> = activeEndpoints(),
        startEpIdx: Int = 0
    ): List<String> {
        val isEn = sourceLang.isEmpty() || sourceLang.equals("en", ignoreCase = true)
        val resolved = arrayOfNulls<String>(batch.size)
        val endpointUsed = translateSliceHtml(
            client, batch, null, maskPattern, canonicalLookup, sourceLang, isEn, endpoints, startEpIdx, resolved
        )
        val retryIndices = batch.indices.filter { needsRetry(batch[it].text, resolved[it], isEn) }
        if (retryIndices.isNotEmpty() && endpoints.isNotEmpty()) {
            val nextEp = (endpointUsed + 1) % endpoints.size
            var rStart = 0
            while (rStart < retryIndices.size) {
                val rEnd = minOf(rStart + RETRY_CHUNK_SIZE, retryIndices.size)
                val chunk = retryIndices.subList(rStart, rEnd)
                val chunkOut = arrayOfNulls<String>(chunk.size)
                translateSliceHtml(
                    client, batch, chunk, maskPattern, canonicalLookup, sourceLang, isEn, endpoints, nextEp, chunkOut
                )
                for (k in chunk.indices) {
                    val origIdx = chunk[k]
                    val cand = chunkOut[k]
                    if (!cand.isNullOrEmpty() && !needsRetry(batch[origIdx].text, cand, isEn)) {
                        resolved[origIdx] = cand
                    }
                }
                rStart = rEnd
            }
            val stillStuck = retryIndices.filter { needsRetry(batch[it].text, resolved[it], isEn) }
            if (stillStuck.isNotEmpty()) {
                val plainStartEp = (nextEp + 1) % endpoints.size
                for (origIdx in stillStuck.take(10)) {
                    val plain = translateSinglePlainFallback(
                        client, batch[origIdx].text, sourceLang, isEn, endpoints, plainStartEp
                    )
                    if (!plain.isNullOrEmpty() && !needsRetry(batch[origIdx].text, plain, isEn)) {
                        resolved[origIdx] = plain
                    }
                }
            }
        }
        return batch.indices.map { i -> resolved[i]?.takeIf { it.isNotEmpty() } ?: batch[i].text }
    }

    private fun translateSinglePlainFallback(
        client: OkHttpClient,
        rawText: String,
        sourceLang: String,
        isEn: Boolean,
        endpoints: Array<String>,
        startEpIdx: Int
    ): String? {
        val pre = if (isEn) SmartLexicon.preprocessEnglishForGtx(rawText).trim() else rawText.trim()
        if (pre.isEmpty()) return null
        val safeSl = sourceLang.trim().lowercase(Locale.US).ifEmpty { "en" }
        val maxEp = minOf(endpoints.size, 3)
        for (attempt in 0 until maxEp) {
            val epIdx = (startEpIdx + attempt) % endpoints.size
            val endpoint = if (safeSl == "en") endpoints[epIdx] else endpoints[epIdx].replace("sl=en", "sl=$safeSl")
            try {
                val formBody = FormBody.Builder().add("q", pre).build()
                val req = Request.Builder()
                    .url(endpoint)
                    .post(formBody)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0")
                    .header("Accept", "*/*")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val respBody = resp.body?.string()
                    if (resp.isSuccessful && !respBody.isNullOrBlank()) {
                        val candidate = decodeHtmlEntitiesFallback(extractJsonPayload(respBody)).trim()
                        if (candidate.isNotEmpty() && !candidate.contains("<p id=") && !needsRetry(rawText, candidate, isEn)) {
                            return candidate
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    private fun decodeHtmlEntitiesFallback(raw: String): String {
        return raw.replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&apos;", "'")
            .replace("&ldquo;", "\"")
            .replace("&rdquo;", "\"")
            .replace("&lsquo;", "'")
            .replace("&rsquo;", "'")
            .replace("&hellip;", "...")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private fun needsRetry(srcText: String, candidate: String?, isEn: Boolean): Boolean {
        if (candidate.isNullOrBlank()) return true
        if (isEn) return SmartLexicon.isLikelyUntranslatedEnglish(srcText, candidate)
        return srcText.any { it.isLetter() } && candidate.trim().equals(srcText.trim(), ignoreCase = true)
    }

    private fun translateSliceHtml(
        client: OkHttpClient,
        batch: List<SubtitleCue>,
        subsetIndices: List<Int>?,
        maskPattern: Pattern?,
        canonicalLookup: Map<String, String>,
        sourceLang: String,
        isEn: Boolean,
        endpoints: Array<String>,
        startEpIdx: Int,
        out: Array<String?>
    ): Int {
        val count = subsetIndices?.size ?: batch.size
        val termIndexMap = HashMap<String, Int>()
        val slotList = ArrayList<String>()
        val joined = StringBuilder()
        for (pos in 0 until count) {
            val batchIdx = subsetIndices?.get(pos) ?: pos
            val rawText = batch[batchIdx].text
            val pre = if (isEn) SmartLexicon.preprocessEnglishForGtx(rawText) else rawText
            val masked = if (maskPattern != null) {
                SmartLexicon.maskProtectedTerms(pre, maskPattern, canonicalLookup, termIndexMap, slotList)
            } else pre
            val escaped = masked.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>")
            joined.append("<p id=\"").append(pos).append("\">").append(escaped).append("</p>")
        }

        val safeSl = sourceLang.trim().lowercase(Locale.US).ifEmpty { "en" }
        for (attempt in endpoints.indices) {
            val epIdx = (startEpIdx + attempt) % endpoints.size
            val endpoint = if (safeSl == "en") endpoints[epIdx] else endpoints[epIdx].replace("sl=en", "sl=$safeSl")
            try {
                val formBody = FormBody.Builder().add("q", joined.toString()).build()
                val req = Request.Builder()
                    .url(endpoint)
                    .post(formBody)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0")
                    .header("Accept", "*/*")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val respBody = resp.body?.string()
                    if (resp.isSuccessful && respBody != null) {
                        val rawOut = extractJsonPayload(respBody)
                        val m = P_TAG_RE.matcher(rawOut)
                        val map = HashMap<Int, String>()
                        while (m.find()) {
                            val id = m.group(1)?.toIntOrNull() ?: continue
                            val rawVal = m.group(2) ?: ""
                            val valStr = runCatching {
                                Html.fromHtml(rawVal.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY).toString()
                            }.getOrElse {
                                decodeHtmlEntitiesFallback(rawVal)
                            }
                            map[id] = SmartLexicon.unmaskProtectedTerms(valStr.trim(), slotList)
                        }
                        if (map.isEmpty() && count <= RETRY_CHUNK_SIZE && rawOut.isNotBlank()) {
                            val plainLines = rawOut.trim().split(Regex("\\r?\\n"))
                            if (plainLines.size == count) {
                                for (pos in 0 until count) {
                                    val lv = SmartLexicon.unmaskProtectedTerms(plainLines[pos].trim(), slotList)
                                    if (lv.isNotEmpty()) map[pos] = lv
                                }
                            }
                        }
                        if (map.isNotEmpty()) {
                            var validHits = 0
                            for (pos in 0 until count) {
                                val text = map[pos]
                                if (!text.isNullOrEmpty()) {
                                    out[pos] = text
                                    val batchIdx = subsetIndices?.get(pos) ?: pos
                                    if (!needsRetry(batch[batchIdx].text, text, isEn)) validHits++
                                }
                            }
                            if (validHits > 0) return epIdx
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return startEpIdx
    }

    fun toGtxTargetLang(appLang: String?): String = when (appLang?.trim()?.lowercase(Locale.US)) {
        "en" -> "en"
        "ja" -> "ja"
        "es" -> "es"
        else -> "id"
    }

    fun getCachedText(context: Context?, sourceText: String?, targetLang: String?): String? {
        if (sourceText.isNullOrBlank()) return null
        val safeTarget = toGtxTargetLang(if (targetLang == "id") "in" else targetLang)
        val key = "$safeTarget|$sourceText"
        TEXT_CACHE[key]?.takeIf { it.isNotEmpty() }?.let { return it }
        if (context == null) return null
        return runCatching {
            val f = getTextCacheFile(context, key)
            if (f.exists() && f.length() in 1L..65535L) {
                val disk = f.readText(StandardCharsets.UTF_8).trim()
                if (disk.isNotEmpty()) {
                    TEXT_CACHE[key] = disk
                    return disk
                }
            }
            null
        }.getOrNull()
    }

    fun translateTextAsync(
        context: Context?,
        sourceText: String?,
        targetLang: String?,
        callback: TextTranslateCallback?
    ) {
        if (sourceText.isNullOrBlank()) {
            callback?.onError()
            return
        }
        val safeTarget = toGtxTargetLang(if (targetLang == "id") "in" else targetLang)
        if (safeTarget == "en") {
            callback?.onSuccess(sourceText)
            return
        }
        getCachedText(context, sourceText, safeTarget)?.let {
            callback?.onSuccess(it)
            return
        }
        val appCtx = context?.applicationContext
        if (!HttpClientProvider.isNetworkAvailable(appCtx)) {
            callback?.onError()
            return
        }
        val cacheKey = "$safeTarget|$sourceText"
        Thread {
            val client = HttpClientProvider.getClient().newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .build()
            for (baseEndpoint in ENDPOINTS) {
                val endpoint = baseEndpoint.replace("sl=en", "sl=auto").replace("tl=id", "tl=$safeTarget")
                try {
                    val req = Request.Builder()
                        .url(endpoint)
                        .post(FormBody.Builder().add("q", sourceText).build())
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val respBody = resp.body?.string()
                        if (resp.isSuccessful && respBody != null) {
                            if (respBody.trim().startsWith("[")) {
                                val tr = extractJsonPayload(respBody).trim()
                                if (tr.isNotEmpty() && !tr.startsWith("[")) {
                                    TEXT_CACHE[cacheKey] = tr
                                    if (appCtx != null) {
                                        runCatching {
                                            val f = getTextCacheFile(appCtx, cacheKey)
                                            f.parentFile?.let { if (!it.exists()) it.mkdirs() }
                                            f.writeText(tr, StandardCharsets.UTF_8)
                                        }
                                    }
                                    callback?.onSuccess(tr)
                                    return@Thread
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            callback?.onError()
        }.start()
    }

    private fun getTextCacheFile(context: Context, cacheKey: String): File {
        val dir = File(context.cacheDir, "sub_cache")
        return File(dir, "syn_${sha1(cacheKey)}.txt")
    }

    fun extractJsonPayload(jsonStr: String?): String {
        if (jsonStr.isNullOrBlank()) return ""
        val trimmed = jsonStr.trim()
        if (trimmed.startsWith("[")) {
            runCatching {
                val arr = JSONArray(trimmed)
                val sb = StringBuilder()
                if (arr.length() > 0 && arr.get(0) is JSONArray) {
                    val inner = arr.getJSONArray(0)
                    for (i in 0 until inner.length()) {
                        val obj = inner.get(i)
                        if (obj is JSONArray && obj.length() > 0) {
                            sb.append(obj.optString(0, ""))
                        } else if (obj is String && i == 0) {
                            sb.append(obj)
                        }
                    }
                } else {
                    for (i in 0 until arr.length()) sb.append(arr.optString(i, ""))
                }
                return sb.toString()
            }
        }
        return jsonStr
    }

    private fun serializeCues(cues: List<SubtitleCue>): String {
        val arr = JSONArray()
        for (c in cues) {
            arr.put(JSONObject().apply {
                put("s", c.startMs)
                put("e", c.endMs)
                put("t", c.text)
            })
        }
        return arr.toString()
    }

    private fun deserializeCues(json: String): List<SubtitleCue> {
        val list = ArrayList<SubtitleCue>()
        runCatching {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(SubtitleCue(obj.getLong("s"), obj.getLong("e"), obj.getString("t")))
            }
        }
        return list
    }

    fun clearMemoryCache() {
        TEXT_CACHE.clear()
    }

    private fun sha1(text: String): String {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-1")
            md.digest(text.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }.getOrElse { text.hashCode().toString() }
    }
}
