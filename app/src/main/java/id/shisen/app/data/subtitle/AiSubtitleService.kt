package id.shisen.app.data.subtitle

import android.content.Context
import android.content.SharedPreferences
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.util.SecureStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern

class AiSubtitleService(
    client: OkHttpClient? = null
) {
    enum class Provider(val displayName: String, val placeholder: String) {
        GEMINI("Google Gemini", "AIzaSy... / AQ..."),
        GROQ("Groq Cloud", "gsk_..."),
        CEREBRAS("Cerebras (Fast)", "csk-..."),
        NVIDIA_NIM("NVIDIA NIM", "nvapi-..."),
        OPENROUTER("OpenRouter", "sk-or-..."),
        OPENAI("OpenAI", "sk-..."),
        CUSTOM("Custom Endpoint", "sk-... (opsional untuk Ollama)");

        companion object {
            fun detect(keyOrUrl: String?, customBaseUrl: String? = null): Provider {
                if (!customBaseUrl.isNullOrBlank()) return CUSTOM
                val trimmed = keyOrUrl?.trim() ?: return GEMINI
                return when {
                    trimmed.startsWith("gsk_") -> GROQ
                    trimmed.startsWith("csk-") -> CEREBRAS
                    trimmed.startsWith("AQ") || trimmed.startsWith("AIza") -> GEMINI
                    trimmed.startsWith("sk-or-") -> OPENROUTER
                    trimmed.startsWith("nvapi-") || trimmed.startsWith("nvapi_") -> NVIDIA_NIM
                    trimmed.startsWith("sk-") || trimmed.startsWith("sk_") -> OPENAI
                    trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("ollama") -> CUSTOM
                    else -> GEMINI
                }
            }
        }
    }

    interface TranslateCuesCallback {
        fun onProgress(progress: Int, total: Int)
        fun onSuccess(cues: List<SubtitleCue>)
        fun onError(error: String)
        fun onPartialSuccess(partialCues: List<SubtitleCue>, refinedCount: Int) {}
    }

    private val httpClient: OkHttpClient = client ?: HttpClientProvider.getClient().newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    var customBaseUrl: String? = null

    fun getEndpointUrl(provider: Provider, apiKey: String?): String {
        val rawCustom = customBaseUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: apiKey?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (rawCustom != null) {
            val base = rawCustom.trimEnd('/')
            return when {
                base.endsWith("/chat/completions") -> base
                base.endsWith("/v1") || base.endsWith("/openai") -> "$base/chat/completions"
                else -> "$base/v1/chat/completions"
            }
        }
        return when (provider) {
            Provider.GROQ -> "https://api.groq.com/openai/v1/chat/completions"
            Provider.CEREBRAS -> "https://api.cerebras.ai/v1/chat/completions"
            Provider.NVIDIA_NIM -> "https://integrate.api.nvidia.com/v1/chat/completions"
            Provider.OPENAI, Provider.CUSTOM -> "https://api.openai.com/v1/chat/completions"
            Provider.OPENROUTER -> "https://openrouter.ai/api/v1/chat/completions"
            Provider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
        }
    }

    fun extractProtectedGlossarySync(
        context: Context?,
        sourceIdentifier: String?,
        animeTitle: String?,
        enCues: List<SubtitleCue>?,
        model: String? = null,
        apiKey: String? = null,
        forceRefresh: Boolean = false,
        isCancelled: (() -> Boolean)? = null
    ): List<String> {
        val merged = LinkedHashSet<String>(SmartLexicon.CORE_PROTECTED_TERMS)
        if (enCues.isNullOrEmpty() || isCancelled?.invoke() == true) return merged.toList()

        var glossaryCache: File? = null
        if (context != null && !sourceIdentifier.isNullOrEmpty()) {
            val dir = File(context.cacheDir, "sub_cache").apply { if (!exists()) mkdirs() }
            glossaryCache = File(dir, "${sha1("${sourceIdentifier}_glossary_v1")}.json")
            if (!forceRefresh && glossaryCache.exists() && glossaryCache.length() > 0) {
                runCatching {
                    val arr = JSONArray(glossaryCache.readText(StandardCharsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        val term = arr.optString(i, "").trim()
                        if (term.length >= 2) merged.add(term)
                    }
                    return merged.toList()
                }
            }
        }

        val candidates = SmartLexicon.extractCandidateTerms(enCues, 80)
        val savedCustomUrl = context?.let { getCustomBaseUrl(it) }.orEmpty()
        if (customBaseUrl.isNullOrBlank() && savedCustomUrl.isNotEmpty()) customBaseUrl = savedCustomUrl
        val activeKey = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: (context?.let { getKey(it) } ?: "")
        if (candidates.isEmpty() || (activeKey.isEmpty() && customBaseUrl.isNullOrBlank())) return merged.toList()

        val provider = Provider.detect(activeKey, customBaseUrl)
        val effectiveModel = model?.trim()?.takeIf { it.isNotEmpty() }?.let { getEffectiveModel(provider, it) }
            ?: (context?.let { getEffectiveModel(it, provider) } ?: getDefaultModel(provider))
        val reasoning = isReasoningModel(effectiveModel)
        val disableThinking = provider == Provider.GEMINI && !reasoning && !isGemmaModel(effectiveModel)

        runCatching {
            val quickClient = httpClient.newBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val sysPrompt = "Kamu ekstraktor glosarium subtitle anime.\n" +
                "Pilih HANYA istilah yang TIDAK BOLEH diterjemahkan harfiah (nama skill/jurus, status game seperti Stun/Buff, class/job RPG, judul game, guild, karakter).\n" +
                "Output HANYA satu istilah per baris tanpa nomor atau penjelasan. Jika tidak ada, balas: NONE"
            val userBody = buildString {
                if (!animeTitle.isNullOrBlank()) append("Anime: ").append(animeTitle.trim()).append('\n')
                append("Kandidat istilah:\n")
                candidates.forEach { append("- ").append(it).append('\n') }
            }.trim()

            val resp = executeChatCompletion(
                quickClient, getEndpointUrl(provider, activeKey), provider, activeKey,
                effectiveModel, sysPrompt, userBody, 0.1, 512, reasoning, disableThinking
            )
            if (resp.isNotBlank() && !resp.trim().equals("NONE", true)) {
                var cleaned = THINK_TAG_PATTERN.matcher(resp).replaceAll("")
                cleaned = CODE_BLOCK_PATTERN.matcher(cleaned).replaceAll("")
                val extracted = ArrayList<String>()
                for (rawLine in cleaned.split("\n")) {
                    val line = rawLine.trim()
                        .replace(Regex("^[-*•\\d.)|\\s]+"), "")
                        .replace(Regex("^[`\"']+|[`\"']+$"), "")
                        .trim()
                    if (line.length !in 2..40) continue
                    val low = line.lowercase()
                    if (low == "none" || low == "ok" || low.contains(":")) continue
                    if (!line.any { it in 'A'..'Z' || it in 'a'..'z' }) continue
                    merged.add(line)
                    extracted.add(line)
                }
                if (glossaryCache != null && extracted.isNotEmpty()) {
                    runCatching { glossaryCache.writeText(JSONArray(extracted).toString(), StandardCharsets.UTF_8) }
                }
            }
        }
        return merged.toList()
    }

    fun refineWithTlcAsync(
        context: Context?,
        sourceIdentifier: String,
        enCues: List<SubtitleCue>?,
        draftCues: List<SubtitleCue>?,
        episodeGlossary: List<String>? = null,
        customPrompt: String? = null,
        model: String? = null,
        apiKey: String? = null,
        forceRefresh: Boolean = false,
        isCancelled: (() -> Boolean)? = null,
        callback: TranslateCuesCallback?
    ) {
        if (enCues.isNullOrEmpty()) {
            callback?.onError("Tidak ada cue subtitle untuk disempurnakan")
            return
        }
        if (draftCues == null || draftCues.size != enCues.size) {
            translateCuesAsync(context, sourceIdentifier, enCues, customPrompt, model, apiKey, forceRefresh, isCancelled, callback)
            return
        }

        val savedCustomUrl = context?.let { getCustomBaseUrl(it) }.orEmpty()
        if (customBaseUrl.isNullOrBlank() && savedCustomUrl.isNotEmpty()) customBaseUrl = savedCustomUrl
        val activeKey = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: (context?.let { getKey(it) } ?: "")
        if (activeKey.isEmpty() && customBaseUrl.isNullOrBlank()) {
            callback?.onError("Kunci API LLM atau Custom Base URL belum dikonfigurasi")
            return
        }

        val provider = Provider.detect(activeKey, customBaseUrl)
        val effectiveModel = model?.trim()?.takeIf { it.isNotEmpty() }?.let { getEffectiveModel(provider, it) }
            ?: (context?.let { getEffectiveModel(it, provider) } ?: getDefaultModel(provider))
        val rawCustom = customPrompt ?: (context?.let { getCustomPrompt(it) } ?: "")
        val tlcPrompt = buildTlcSystemPrompt(rawCustom, episodeGlossary)

        Thread {
            var pool: java.util.concurrent.ExecutorService? = null
            try {
                if (isCancelled?.invoke() == true) return@Thread
                val cacheFile = getInstantAiCacheFile(context, sourceIdentifier, effectiveModel, rawCustom)
                if (!forceRefresh && cacheFile != null && cacheFile.exists() && cacheFile.length() > 0) {
                    runCatching {
                        val cached = deserializeCues(cacheFile.readText(StandardCharsets.UTF_8))
                        if (cached.size == enCues.size &&
                            !containsDominantArabicScript(cached) &&
                            !hasExcessiveUntranslatedEnglish(enCues, cached)
                        ) {
                            if (isCancelled?.invoke() != true) callback?.onSuccess(cached)
                            return@Thread
                        } else if (cached.isNotEmpty()) {
                            cacheFile.delete()
                        }
                    }
                }

                val targetReasoning = isReasoningModel(effectiveModel)
                val tlcClient = httpClient.newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(if (targetReasoning) 60L else 16L, TimeUnit.SECONDS)
                    .build()
                val endpointUrl = getEndpointUrl(provider, activeKey)
                val modelChain = buildModelRotationChain(provider, effectiveModel).ifEmpty { listOf(effectiveModel) }
                val totalCues = enCues.size
                val workingCues = Collections.synchronizedList(
                    draftCues.map { SubtitleCue(it.startMs, it.endMs, it.text) }.toMutableList()
                )

                var batchSize = if (provider == Provider.OPENAI) 45 else 35
                if (targetReasoning && batchSize > 20) batchSize = 20
                val firstBatchSize = if (targetReasoning) 12 else 15
                val ranges = ArrayList<IntRange>()
                val firstHi = minOf(totalCues, firstBatchSize)
                if (totalCues > 0) ranges.add(0 until firstHi)
                var lo = firstHi
                while (lo < totalCues) {
                    val hi = minOf(totalCues, lo + batchSize)
                    ranges.add(lo until hi)
                    lo = hi
                }

                val baseConc = if (provider == Provider.GEMINI || provider == Provider.OPENAI || provider == Provider.CEREBRAS) 5 else 3
                val conc = if (targetReasoning) 1 else minOf(baseConc, maxOf(1, ranges.size))
                pool = Executors.newFixedThreadPool(conc)

                val completedCues = AtomicInteger(0)
                val refinedCount = AtomicInteger(0)
                val okOrNoopBatches = AtomicInteger(0)
                val skippedTotal = AtomicInteger(0)
                val activeModelIdx = AtomicInteger(0)
                var lastError = "Semua model AI gagal merespons"

                val tasks = ranges.map { range ->
                    Callable {
                        if (isCancelled?.invoke() == true) return@Callable null
                        val rLo = range.first
                        val rHi = range.last + 1
                        val pendingIds = ArrayList<Int>()
                        for (idx in rLo until rHi) {
                            val enTxt = prepLine(enCues[idx].text)
                            val draftTxt = prepLine(draftCues[idx].text)
                            if (draftTxt.isNotEmpty() && !ALPHABETIC_PATTERN.matcher(enTxt).find()) {
                                skippedTotal.incrementAndGet()
                            } else {
                                pendingIds.add((idx - rLo) + 1)
                            }
                        }

                        if (pendingIds.isEmpty()) {
                            okOrNoopBatches.incrementAndGet()
                        } else {
                            val ctxStart = maxOf(0, rLo - 4)
                            val ctxLines = (ctxStart until rLo).map {
                                "${prepEnLine(enCues[it].text)} -> ${prepLine(draftCues[it].text)}"
                            }
                            var remainingIds = pendingIds.toMutableList()
                            var acceptedAny = false
                            val maxAttempts = maxOf(2, modelChain.size)
                            for (attempt in 0 until maxAttempts) {
                                if (remainingIds.isEmpty() || isCancelled?.invoke() == true) break
                                val tryIdx = activeModelIdx.get() % modelChain.size
                                val tryModel = modelChain[tryIdx]
                                try {
                                    val respContent = callTlcCompletion(
                                        tlcClient, endpointUrl, provider, activeKey, tryModel,
                                        tlcPrompt, ctxLines, enCues, draftCues, rLo, remainingIds
                                    )
                                    val parsed = parseIdLines(respContent, rHi - rLo)
                                    if (parsed.isNotEmpty()) {
                                        val nextRemaining = ArrayList<Int>()
                                        for (id in remainingIds) {
                                            val globalIdx = rLo + id - 1
                                            val enTxt = enCues[globalIdx].text
                                            val rawVal = parsed[id]
                                            if (rawVal != null) {
                                                val cleanedVal = stripTrailingSourceEcho(rawVal, prepLine(enTxt))
                                                if (!SmartLexicon.isLikelyUntranslatedEnglish(enTxt, cleanedVal)) {
                                                    val orig = workingCues[globalIdx]
                                                    workingCues[globalIdx] = SubtitleCue(orig.startMs, orig.endMs, cleanedVal)
                                                    refinedCount.incrementAndGet()
                                                    acceptedAny = true
                                                } else if (SmartLexicon.isLikelyUntranslatedEnglish(enTxt, workingCues[globalIdx].text)) {
                                                    nextRemaining.add(id)
                                                }
                                            } else if (SmartLexicon.isLikelyUntranslatedEnglish(enTxt, workingCues[globalIdx].text)) {
                                                nextRemaining.add(id)
                                            }
                                        }
                                        remainingIds = nextRemaining
                                        if (remainingIds.isEmpty()) {
                                            okOrNoopBatches.incrementAndGet()
                                            break
                                        }
                                        lastError = "$tryModel: sebagian baris masih Inggris"
                                        activeModelIdx.compareAndSet(tryIdx, (tryIdx + 1) % modelChain.size)
                                    } else {
                                        lastError = "$tryModel: format respon tidak sesuai"
                                        activeModelIdx.compareAndSet(tryIdx, (tryIdx + 1) % modelChain.size)
                                    }
                                } catch (e: Exception) {
                                    val err = e.message ?: e::class.java.simpleName
                                    lastError = "$tryModel: $err"
                                    val cooldown = if (err.contains("HTTP 402") || err.contains("HTTP 404")) 1_800_000L else 180_000L
                                    if (e is SocketTimeoutException || err.contains("HTTP 429") ||
                                        err.contains("HTTP 50") || err.contains("HTTP 402") || err.contains("HTTP 404")
                                    ) {
                                        markModelCooldown(tryModel, cooldown)
                                    }
                                    activeModelIdx.compareAndSet(tryIdx, (tryIdx + 1) % modelChain.size)
                                }
                            }

                            if (remainingIds.isNotEmpty()) {
                                val stuckIndices = ArrayList<Int>()
                                val stuckCues = ArrayList<SubtitleCue>()
                                for (id in remainingIds) {
                                    val gIdx = rLo + id - 1
                                    if (SmartLexicon.isLikelyUntranslatedEnglish(enCues[gIdx].text, workingCues[gIdx].text)) {
                                        stuckIndices.add(gIdx)
                                        stuckCues.add(enCues[gIdx])
                                    }
                                }
                                if (stuckCues.isNotEmpty()) {
                                    runCatching {
                                        val gtxFixed = GtxTranslator.translateBatchSync(stuckCues)
                                        for (k in stuckIndices.indices) {
                                            val gIdx = stuckIndices[k]
                                            val fixed = gtxFixed.getOrNull(k)
                                            if (!fixed.isNullOrBlank() &&
                                                !SmartLexicon.isLikelyUntranslatedEnglish(enCues[gIdx].text, fixed)
                                            ) {
                                                val orig = workingCues[gIdx]
                                                workingCues[gIdx] = SubtitleCue(orig.startMs, orig.endMs, fixed)
                                                acceptedAny = true
                                            }
                                        }
                                    }
                                }
                                if (acceptedAny) okOrNoopBatches.incrementAndGet()
                            }
                        }

                        val done = minOf(totalCues, completedCues.addAndGet(rHi - rLo))
                        if (isCancelled?.invoke() != true) {
                            callback?.onProgress(done, totalCues)
                            if (okOrNoopBatches.get() > 0) {
                                synchronized(workingCues) {
                                    callback?.onPartialSuccess(ArrayList(workingCues), refinedCount.get())
                                }
                            }
                        }
                        null
                    }
                }

                pool.invokeAll(tasks).forEach { it.get() }
                if (isCancelled?.invoke() == true) return@Thread
                if (okOrNoopBatches.get() == 0 && skippedTotal.get() < totalCues) {
                    callback?.onError(lastError)
                    return@Thread
                }
                val snapshot = synchronized(workingCues) { ArrayList(workingCues) }
                val finalCues = SmartLexicon.sanitizeCuesWithContext(snapshot, "fansub", 3, 15.0)
                if (cacheFile != null && okOrNoopBatches.get() > 0 &&
                    !containsDominantArabicScript(finalCues) &&
                    !hasExcessiveUntranslatedEnglish(enCues, finalCues)
                ) {
                    runCatching { cacheFile.writeText(serializeCues(finalCues), StandardCharsets.UTF_8) }
                }
                callback?.onSuccess(finalCues)
            } catch (e: Exception) {
                callback?.onError(e.message ?: "Kesalahan AI TLC")
            } finally {
                pool?.shutdownNow()
            }
        }.start()
    }

    fun translateCuesAsync(
        context: Context?,
        sourceIdentifier: String,
        cues: List<SubtitleCue>?,
        customPrompt: String? = null,
        model: String? = null,
        apiKey: String? = null,
        forceRefresh: Boolean = false,
        isCancelled: (() -> Boolean)? = null,
        callback: TranslateCuesCallback?
    ) {
        if (cues.isNullOrEmpty()) {
            callback?.onError("Tidak ada cue subtitle untuk diterjemahkan")
            return
        }
        val savedCustomUrl = context?.let { getCustomBaseUrl(it) }.orEmpty()
        if (customBaseUrl.isNullOrBlank() && savedCustomUrl.isNotEmpty()) customBaseUrl = savedCustomUrl
        val activeKey = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: (context?.let { getKey(it) } ?: "")
        if (activeKey.isEmpty() && customBaseUrl.isNullOrBlank()) {
            callback?.onError("Kunci API LLM atau Custom Base URL belum dikonfigurasi")
            return
        }
        val provider = Provider.detect(activeKey, customBaseUrl)
        val effectiveModel = model?.trim()?.takeIf { it.isNotEmpty() }?.let { getEffectiveModel(provider, it) }
            ?: (context?.let { getEffectiveModel(it, provider) } ?: getDefaultModel(provider))
        val effectivePrompt = customPrompt?.trim()?.takeIf { it.isNotEmpty() }
            ?: (context?.let { getCustomPrompt(it).ifEmpty { AiSubtitlePrompts.DEFAULT_FANSUB_PROMPT_ID } }
                ?: AiSubtitlePrompts.DEFAULT_FANSUB_PROMPT_ID)

        Thread {
            var pool: java.util.concurrent.ExecutorService? = null
            try {
                if (isCancelled?.invoke() == true) return@Thread
                var cacheFile: File? = null
                if (context != null) {
                    val dir = File(context.cacheDir, "sub_cache").apply { if (!exists()) mkdirs() }
                    cacheFile = File(dir, "${sha1("${sourceIdentifier}_${effectiveModel}_ai_id_v4")}.json")
                }
                if (!forceRefresh && cacheFile != null && cacheFile.exists() && cacheFile.length() > 0) {
                    runCatching {
                        val cached = deserializeCues(cacheFile.readText(StandardCharsets.UTF_8))
                        if (cached.size == cues.size &&
                            !containsDominantArabicScript(cached) &&
                            !hasExcessiveUntranslatedEnglish(cues, cached)
                        ) {
                            if (isCancelled?.invoke() != true) callback?.onSuccess(cached)
                            return@Thread
                        } else if (cached.isNotEmpty()) {
                            cacheFile.delete()
                        }
                    }
                }

                val endpointUrl = getEndpointUrl(provider, activeKey)
                val modelChain = buildModelRotationChain(provider, effectiveModel).ifEmpty { listOf(effectiveModel) }
                val targetReasoning = isReasoningModel(effectiveModel)
                val aiClient = httpClient.newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(if (targetReasoning) 60L else 18L, TimeUnit.SECONDS)
                    .build()

                val totalCues = cues.size
                val batchSize = if (targetReasoning) 20 else 35
                val firstBatchSize = if (targetReasoning) 12 else 15
                val ranges = ArrayList<IntRange>()
                val firstHi = minOf(firstBatchSize, totalCues)
                if (totalCues > 0) ranges.add(0 until firstHi)
                var lo = firstHi
                while (lo < totalCues) {
                    val hi = minOf(lo + batchSize, totalCues)
                    ranges.add(lo until hi)
                    lo = hi
                }

                val numBatches = ranges.size
                val batchOutputs = arrayOfNulls<List<SubtitleCue>>(numBatches)
                val lock = Any()
                val completedCues = AtomicInteger(0)
                val aiBatchHits = AtomicInteger(0)
                val activeModelIdx = AtomicInteger(0)
                val lastError = AtomicReference("Model AI gagal merespons")

                val conc = if (targetReasoning) 1 else minOf(5, maxOf(1, numBatches))
                pool = Executors.newFixedThreadPool(conc)

                val tasks = ranges.mapIndexed { bi, range ->
                    Callable {
                        if (isCancelled?.invoke() == true) return@Callable null
                        val rLo = range.first
                        val rHi = range.last + 1
                        val batchCues = cues.subList(rLo, rHi)
                        val ctxLines = (maxOf(0, rLo - 4) until rLo).map { prepEnLine(cues[it].text) }
                        val ids = (1..batchCues.size).toList()

                        var parsed = HashMap<Int, String>()
                        val maxAttempts = maxOf(2, modelChain.size)
                        for (attempt in 0 until maxAttempts) {
                            if (isCancelled?.invoke() == true) break
                            val tryIdx = activeModelIdx.get() % modelChain.size
                            val tryModel = modelChain[tryIdx]
                            val reasoning = isReasoningModel(tryModel)
                            val disableThinking = provider == Provider.GEMINI && !reasoning && !isGemmaModel(tryModel)
                            try {
                                val body = buildString {
                                    if (ctxLines.isNotEmpty()) {
                                        append("Konteks (JANGAN diterjemahkan):\n")
                                        ctxLines.forEach { append("- ").append(it).append('\n') }
                                        append('\n')
                                    }
                                    append("Terjemahkan ${ids.size} baris berikut (keluarkan format N|terjemahan untuk semua baris):\n")
                                    for (id in ids) append(id).append('|').append(prepEnLine(batchCues[id - 1].text)).append('\n')
                                }.trim()
                                val resp = executeChatCompletion(
                                    aiClient, endpointUrl, provider, activeKey, tryModel,
                                    effectivePrompt, body, 0.3, minOf(8192, maxOf(1024, ids.size * 75 + 500)),
                                    reasoning, disableThinking
                                )
                                val p = parseIdLines(resp, batchCues.size)
                                if (p.isNotEmpty()) {
                                    parsed = HashMap(p)
                                    aiBatchHits.incrementAndGet()
                                    break
                                } else {
                                    lastError.set("$tryModel: format respon tidak sesuai")
                                    activeModelIdx.compareAndSet(tryIdx, (tryIdx + 1) % modelChain.size)
                                }
                            } catch (e: Exception) {
                                val err = e.message ?: e::class.java.simpleName
                                lastError.set("$tryModel: $err")
                                val cooldown = if (err.contains("HTTP 402") || err.contains("HTTP 404")) 1_800_000L else 180_000L
                                if (e is SocketTimeoutException || err.contains("HTTP 429") ||
                                    err.contains("HTTP 50") || err.contains("HTTP 402") || err.contains("HTTP 404")
                                ) {
                                    markModelCooldown(tryModel, cooldown)
                                }
                                activeModelIdx.compareAndSet(tryIdx, (tryIdx + 1) % modelChain.size)
                            }
                        }

                        val missingCues = ArrayList<SubtitleCue>()
                        val missingIds = ArrayList<Int>()
                        for (i in batchCues.indices) {
                            val id = i + 1
                            var cand = parsed[id]
                            if (cand != null) {
                                cand = stripTrailingSourceEcho(cand, prepLine(batchCues[i].text))
                                parsed[id] = cand
                            }
                            if (cand.isNullOrBlank() || SmartLexicon.isLikelyUntranslatedEnglish(batchCues[i].text, cand)) {
                                missingCues.add(batchCues[i])
                                missingIds.add(id)
                            }
                        }
                        if (missingCues.isNotEmpty() && aiBatchHits.get() > 0) {
                            runCatching {
                                val gtxTexts = GtxTranslator.translateBatchSync(missingCues)
                                for (m in missingIds.indices) {
                                    val id = missingIds[m]
                                    val gtxVal = gtxTexts.getOrNull(m) ?: ""
                                    if (gtxVal.isNotBlank() &&
                                        !SmartLexicon.isLikelyUntranslatedEnglish(missingCues[m].text, gtxVal)
                                    ) {
                                        parsed[id] = gtxVal
                                    }
                                }
                            }
                        }

                        val outBatch = ArrayList<SubtitleCue>(batchCues.size)
                        for (i in batchCues.indices) {
                            val orig = batchCues[i]
                            val tr = parsed[i + 1]?.takeIf { it.isNotBlank() }
                            val textOut = if (tr != null) SmartLexicon.sanitizeFansubId(tr, false) else orig.text
                            outBatch.add(SubtitleCue(orig.startMs, orig.endMs, textOut))
                        }

                        synchronized(lock) {
                            batchOutputs[bi] = outBatch
                            val done = minOf(totalCues, completedCues.addAndGet(batchCues.size))
                            if (isCancelled?.invoke() != true) {
                                callback?.onProgress(done, totalCues)
                                if (aiBatchHits.get() > 0) {
                                    val contiguous = ArrayList<SubtitleCue>()
                                    for (k in 0 until numBatches) {
                                        val b = batchOutputs[k] ?: break
                                        contiguous.addAll(b)
                                    }
                                    if (contiguous.isNotEmpty()) {
                                        callback?.onPartialSuccess(contiguous, aiBatchHits.get())
                                    }
                                }
                            }
                        }
                        null
                    }
                }

                pool.invokeAll(tasks).forEach { it.get() }
                if (isCancelled?.invoke() == true) return@Thread

                if (aiBatchHits.get() == 0) {
                    callback?.onError(lastError.get())
                    return@Thread
                }

                val translatedAll = ArrayList<SubtitleCue>(totalCues)
                batchOutputs.forEach { if (it != null) translatedAll.addAll(it) }
                if (cacheFile != null &&
                    translatedAll.size == totalCues &&
                    !containsDominantArabicScript(translatedAll) &&
                    !hasExcessiveUntranslatedEnglish(cues, translatedAll)
                ) {
                    runCatching { cacheFile.writeText(serializeCues(translatedAll), StandardCharsets.UTF_8) }
                }
                callback?.onSuccess(translatedAll)
            } catch (e: Exception) {
                callback?.onError(e.message ?: "Kesalahan tidak diketahui")
            } finally {
                pool?.shutdownNow()
            }
        }.start()
    }

    private fun callTlcCompletion(
        client: OkHttpClient,
        endpointUrl: String,
        provider: Provider,
        apiKey: String,
        model: String,
        systemPrompt: String,
        contextLines: List<String>,
        enCues: List<SubtitleCue>,
        draftCues: List<SubtitleCue>,
        lo: Int,
        pendingIds: List<Int>
    ): String {
        val sb = StringBuilder()
        if (contextLines.isNotEmpty()) {
            sb.append("Konteks (JANGAN diubah/dikeluarkan):\n")
            contextLines.forEach { sb.append("- ").append(it).append('\n') }
            sb.append('\n')
        }
        sb.append("Terjemahkan & haluskan ${pendingIds.size} baris berikut (N|sumber || draf_gtx):\n")
        for (id in pendingIds) {
            val gIdx = lo + id - 1
            val enLine = prepEnLine(enCues[gIdx].text)
            val draftLine = prepLine(draftCues[gIdx].text)
            val shownDraft = if (SmartLexicon.isLikelyUntranslatedEnglish(enCues[gIdx].text, draftCues[gIdx].text)) {
                "[BELUM DITERJEMAHKAN]"
            } else draftLine
            sb.append(id).append('|').append(enLine).append(" || ").append(shownDraft).append('\n')
        }
        val reasoning = isReasoningModel(model)
        val userPrompt = if (reasoning) {
            "JANGAN sertakan thinking panjang. Langsung keluarkan format N|terjemahan.\n\n" + sb.toString().trim()
        } else sb.toString().trim()
        val maxTokens = minOf(8192, maxOf(if (reasoning) 3072 else 1024, pendingIds.size * 75 + 500))
        val disableThinking = provider == Provider.GEMINI && !reasoning && !isGemmaModel(model)
        return executeChatCompletion(
            client, endpointUrl, provider, apiKey, model, systemPrompt, userPrompt, 0.25, maxTokens, reasoning, disableThinking
        )
    }

    private fun executeChatCompletion(
        client: OkHttpClient,
        endpointUrl: String,
        provider: Provider,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        isReasoning: Boolean,
        disableGeminiThinking: Boolean
    ): String {
        return try {
            executeChatCompletionOnce(
                client, endpointUrl, provider, apiKey, model, systemPrompt,
                userPrompt, temperature, maxTokens, isReasoning, disableGeminiThinking
            )
        } catch (e: IOException) {
            val msg = e.message ?: ""
            if ((isReasoning || disableGeminiThinking) && msg.contains("HTTP 400")) {
                executeChatCompletionOnce(
                    client, endpointUrl, provider, apiKey, model, systemPrompt,
                    userPrompt, temperature, maxTokens, false, false
                )
            } else throw e
        }
    }

    private fun executeChatCompletionOnce(
        client: OkHttpClient,
        endpointUrl: String,
        provider: Provider,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxTokens: Int,
        isReasoning: Boolean,
        disableGeminiThinking: Boolean
    ): String {
        val messages = JSONArray()
        val finalUserPrompt = if (isGemmaModel(model)) {
            "$systemPrompt\n\n$userPrompt"
        } else {
            messages.put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
            userPrompt
        }
        messages.put(JSONObject().apply {
            put("role", "user")
            put("content", finalUserPrompt)
        })

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", temperature)
            if (maxTokens > 0) put("max_tokens", maxTokens)
            if (isReasoning) {
                put("reasoning_effort", "low")
                if (provider == Provider.GROQ) put("reasoning_format", "hidden")
            } else if (disableGeminiThinking) {
                put("reasoning_effort", "none")
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpointUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
        if (apiKey.isNotEmpty() && !apiKey.startsWith("http://") && !apiKey.startsWith("https://")) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == Provider.GEMINI && apiKey.isNotEmpty()) reqBuilder.header("x-goog-api-key", apiKey)
        if (provider == Provider.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://anidesu.app")
            reqBuilder.header("X-Title", "Anidesu")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string() ?: ""
                throw IOException("HTTP ${resp.code}: $errBody")
            }
            val respBody = resp.body?.string() ?: ""
            val choices = JSONObject(respBody).optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                val msg = choices.getJSONObject(0).optJSONObject("message")
                if (msg != null) {
                    var content = msg.optString("content", "").trim()
                    if (content.isEmpty()) {
                        val r = msg.optString("reasoning", msg.optString("reasoning_content", "")).trim()
                        if (r.isNotEmpty() && REASONING_LINE_PATTERN.matcher(r).find()) content = r
                    }
                    return content
                }
            }
            return ""
        }
    }

    companion object {
        private const val KEY_PREF_LLM = "byok_llm_api_key"
        private const val KEY_PREF_CUSTOM_PROMPT = "byok_llm_custom_prompt"
        private const val KEY_PREF_MODEL = "byok_llm_custom_model"
        private const val KEY_PREF_CUSTOM_BASE_URL = "byok_llm_custom_base_url"
        private const val PREF_AI_NAME = "anidesu_ai_preferences"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val ID_LINE_PATTERN = Pattern.compile("^\\s*(?:\\[(\\d{1,4})]|\\*\\*(\\d{1,4})\\*\\*|(\\d{1,4})\\s*[|｜.):\\-])\\s*(?:[|｜.):\\-]\\s*)?(.*)$")
        private val THINK_TAG_PATTERN = Pattern.compile("<think>.*?</think>", Pattern.DOTALL or Pattern.CASE_INSENSITIVE)
        private val CODE_BLOCK_PATTERN = Pattern.compile("```[a-zA-Z]*")
        private val ALPHABETIC_PATTERN = Pattern.compile("[A-Za-z\\u00C0-\\u024F\\u3040-\\u30FF\\u4E00-\\u9FFF]")
        private val TLC_PREFIX_PATTERN = Pattern.compile("^(?:\\[(?:ID|DRAFT|FINAL)\\]|(?:ID|DRAFT|FINAL)\\s*:|->|=>)\\s*", Pattern.CASE_INSENSITIVE)
        private val REASONING_LINE_PATTERN = Pattern.compile("^\\d+[|｜.)]", Pattern.MULTILINE)
        private val MODEL_COOLDOWN = ConcurrentHashMap<String, Long>()

        private val LEGACY_MODEL_UPGRADE = mapOf(
            "gemini-1.5-flash" to "gemini-2.5-flash-lite",
            "gemini-1.5-pro" to "gemini-2.5-flash"
        )

        private fun aiPrefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(PREF_AI_NAME, Context.MODE_PRIVATE)

        fun saveKey(context: Context, key: String): Boolean =
            SecureStore.getInstance(context).putString(KEY_PREF_LLM, key.trim())

        fun getKey(context: Context): String =
            SecureStore.getInstance(context).getString(KEY_PREF_LLM, "")

        fun clearKey(context: Context): Boolean =
            SecureStore.getInstance(context).remove(KEY_PREF_LLM)

        fun saveCustomBaseUrl(context: Context, url: String?): Boolean {
            val sp = aiPrefs(context)
            return if (url.isNullOrBlank()) {
                sp.edit().remove(KEY_PREF_CUSTOM_BASE_URL).apply()
                SecureStore.getInstance(context).remove(KEY_PREF_CUSTOM_BASE_URL)
            } else {
                sp.edit().putString(KEY_PREF_CUSTOM_BASE_URL, url.trim()).apply()
                SecureStore.getInstance(context).putString(KEY_PREF_CUSTOM_BASE_URL, url.trim())
            }
        }

        fun getCustomBaseUrl(context: Context): String {
            val sp = aiPrefs(context)
            return if (sp.contains(KEY_PREF_CUSTOM_BASE_URL)) {
                (sp.getString(KEY_PREF_CUSTOM_BASE_URL, "") ?: "").trim()
            } else {
                SecureStore.getInstance(context).getString(KEY_PREF_CUSTOM_BASE_URL, "").trim()
            }
        }

        fun hasAiConfig(context: Context): Boolean =
            getKey(context).isNotBlank() || getCustomBaseUrl(context).isNotBlank()

        fun saveCustomPrompt(context: Context, prompt: String?): Boolean {
            val sp = aiPrefs(context)
            return if (prompt.isNullOrBlank()) {
                sp.edit().remove(KEY_PREF_CUSTOM_PROMPT).apply()
                SecureStore.getInstance(context).remove(KEY_PREF_CUSTOM_PROMPT)
            } else {
                sp.edit().putString(KEY_PREF_CUSTOM_PROMPT, prompt.trim()).apply()
                SecureStore.getInstance(context).putString(KEY_PREF_CUSTOM_PROMPT, prompt.trim())
            }
        }

        fun getCustomPrompt(context: Context): String {
            val sp = aiPrefs(context)
            val p = if (sp.contains(KEY_PREF_CUSTOM_PROMPT)) {
                sp.getString(KEY_PREF_CUSTOM_PROMPT, "") ?: ""
            } else {
                SecureStore.getInstance(context).getString(KEY_PREF_CUSTOM_PROMPT, "")
            }
            val t = p.trim()
            return if (t.isEmpty() || t == AiSubtitlePrompts.DEFAULT_FANSUB_PROMPT_ID.trim()) "" else t
        }

        fun saveModel(context: Context, model: String?): Boolean {
            val sp = aiPrefs(context)
            return if (model.isNullOrBlank()) {
                sp.edit().remove(KEY_PREF_MODEL).apply()
                SecureStore.getInstance(context).remove(KEY_PREF_MODEL)
            } else {
                sp.edit().putString(KEY_PREF_MODEL, model.trim()).apply()
                SecureStore.getInstance(context).putString(KEY_PREF_MODEL, model.trim())
            }
        }

        fun getModel(context: Context): String {
            val sp = aiPrefs(context)
            return if (sp.contains(KEY_PREF_MODEL)) {
                sp.getString(KEY_PREF_MODEL, "") ?: ""
            } else {
                SecureStore.getInstance(context).getString(KEY_PREF_MODEL, "")
            }
        }

        fun getActiveProvider(context: Context): Provider =
            Provider.detect(getKey(context), getCustomBaseUrl(context))

        fun getDefaultModel(provider: Provider): String = when (provider) {
            Provider.CEREBRAS -> "llama3.3-70b"
            Provider.GROQ -> "llama-3.3-70b-versatile"
            Provider.NVIDIA_NIM -> "meta/llama-3.3-70b-instruct"
            Provider.OPENAI -> "gpt-4o-mini"
            Provider.OPENROUTER -> "google/gemini-2.0-flash-exp:free"
            Provider.GEMINI -> "gemini-2.5-flash-lite"
            Provider.CUSTOM -> "gpt-4o-mini"
        }

        fun getAvailableModels(provider: Provider): List<String> = when (provider) {
            Provider.GEMINI -> listOf("gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash", "gemini-2.0-flash-lite")
            Provider.GROQ -> listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "gemma2-9b-it", "openai/gpt-oss-120b")
            Provider.CEREBRAS -> listOf("llama3.3-70b", "llama3.1-8b")
            Provider.NVIDIA_NIM -> listOf("meta/llama-3.3-70b-instruct", "nvidia/llama-3.1-nemotron-70b-instruct", "deepseek-ai/deepseek-r1")
            Provider.OPENROUTER -> listOf("google/gemini-2.0-flash-exp:free", "meta-llama/llama-3.3-70b-instruct:free", "deepseek/deepseek-r1:free")
            Provider.OPENAI -> listOf("gpt-4o-mini", "gpt-4o", "o3-mini")
            Provider.CUSTOM -> listOf("gpt-4o-mini", "llama3.3-70b", "qwen2.5:14b")
        }

        fun getEffectiveModel(provider: Provider, customModel: String?): String {
            val trimmed = customModel?.trim()?.takeIf { it.isNotEmpty() } ?: return getDefaultModel(provider)
            if (provider == Provider.GEMINI) {
                var clean = trimmed.removePrefix("models/").trim()
                if (clean.lowercase().contains("genma")) clean = clean.replace(Regex("(?i)genma"), "gemma")
                return LEGACY_MODEL_UPGRADE[clean] ?: trimmed
            }
            return trimmed
        }

        fun getEffectiveModel(context: Context, provider: Provider): String =
            getEffectiveModel(provider, getModel(context))

        fun isGemmaModel(model: String?): Boolean =
            model?.lowercase()?.let { it.contains("gemma") || it.contains("genma") } == true

        fun isReasoningModel(model: String?): Boolean {
            val m = model?.lowercase() ?: return false
            return m.contains("gpt-oss") || m.contains("nemotron") || m.contains("deepseek-r1") ||
                m.contains("qwq") || m.contains("o1-") || m.contains("o3-") || m.contains("reason") || m.contains("thinking")
        }

        fun buildTlcSystemPrompt(customPrompt: String?, episodeGlossary: List<String>?): String = buildString {
            append(AiSubtitlePrompts.EMBEDDED_INSTANT_AI_PROMPT_ID)
            if (!episodeGlossary.isNullOrEmpty()) {
                append("\n\n[EPISODE PROTECTED TERMS]:\n")
                append(episodeGlossary.take(60).joinToString(", "))
            }
            val cp = customPrompt?.trim().orEmpty()
            if (cp.isNotEmpty() && cp != AiSubtitlePrompts.DEFAULT_FANSUB_PROMPT_ID.trim()) {
                append("\n\n[USER CUSTOM INSTRUCTIONS]:\n").append(cp)
            }
        }

        fun parseIdLines(content: String?, maxId: Int): Map<Int, String> {
            val out = HashMap<Int, String>()
            if (content.isNullOrEmpty()) return out
            var text = THINK_TAG_PATTERN.matcher(content).replaceAll("")
            text = CODE_BLOCK_PATTERN.matcher(text).replaceAll("")
            for (line in text.split("\n")) {
                val m = ID_LINE_PATTERN.matcher(line)
                if (!m.matches()) continue
                val idStr = m.group(1) ?: m.group(2) ?: m.group(3) ?: continue
                val id = idStr.toIntOrNull() ?: continue
                var t = (m.group(4) ?: "").trim()
                if (t.contains("||")) {
                    t = t.substringAfterLast("||").trim()
                } else if (t.contains("|") || t.contains("｜")) {
                    val parts = t.split(Regex("[|｜]"))
                    if (parts.size == 2 && parts[0].trim().isNotEmpty() &&
                        SmartLexicon.isLikelyUntranslatedEnglish(parts[0].trim(), parts[0].trim())
                    ) {
                        t = parts[1].trim()
                    }
                }
                t = TLC_PREFIX_PATTERN.matcher(t).replaceFirst("").trim()
                t = t.replace(Regex("(?i)\\s*<br\\s*/?>\\s*"), "\n").trim()
                if (id in 1..maxId && id !in out && t.isNotEmpty()) out[id] = t
            }
            return out
        }

        fun containsDominantArabicScript(cues: List<SubtitleCue>?): Boolean {
            if (cues.isNullOrEmpty()) return false
            var arabic = 0
            var total = 0
            for (c in cues) {
                for (ch in c.text) {
                    if (ch.isWhitespace()) continue
                    total++
                    if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' ||
                        ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF'
                    ) {
                        arabic++
                    }
                }
            }
            return total > 0 && (arabic * 100 / total) >= 20
        }

        fun hasExcessiveUntranslatedEnglish(srcCues: List<SubtitleCue>?, outCues: List<SubtitleCue>?): Boolean {
            if (srcCues.isNullOrEmpty() || outCues.isNullOrEmpty()) return false
            val limit = minOf(srcCues.size, outCues.size)
            val untranslated = (0 until limit).count {
                SmartLexicon.isLikelyUntranslatedEnglish(srcCues[it].text, outCues[it].text)
            }
            return (untranslated * 100 / maxOf(1, limit)) > 25
        }

        fun hasInstantAiCache(context: Context?, sourceIdentifier: String?, model: String? = null): Boolean {
            if (context == null || sourceIdentifier == null) return false
            val provider = getActiveProvider(context)
            val effectiveModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: getEffectiveModel(context, provider)
            val f = getInstantAiCacheFile(context, sourceIdentifier, effectiveModel, getCustomPrompt(context))
            return f != null && f.exists() && f.length() > 0
        }

        private fun getInstantAiCacheFile(
            context: Context?,
            sourceIdentifier: String,
            effectiveModel: String,
            customPrompt: String
        ): File? {
            if (context == null) return null
            val dir = File(context.cacheDir, "sub_cache").apply { if (!exists()) mkdirs() }
            val promptHash = sha1(customPrompt.trim())
            val key = sha1("$sourceIdentifier|$effectiveModel|${promptHash}_instant_ai_id_v9")
            return File(dir, "$key.json")
        }

        fun clearCooldowns() {
            MODEL_COOLDOWN.clear()
        }

        private fun markModelCooldown(model: String, durationMs: Long) {
            MODEL_COOLDOWN[model.trim()] = System.currentTimeMillis() + maxOf(1000L, durationMs)
        }

        private fun isModelInCooldown(model: String): Boolean {
            val until = MODEL_COOLDOWN[model.trim()] ?: return false
            if (System.currentTimeMillis() >= until) {
                MODEL_COOLDOWN.remove(model.trim())
                return false
            }
            return true
        }

        private fun buildModelRotationChain(provider: Provider, primary: String): List<String> {
            val candidates = LinkedHashSet<String>().apply {
                if (primary.isNotBlank()) add(primary.trim())
                addAll(getAvailableModels(provider))
            }
            val healthy = candidates.filter { !isModelInCooldown(it) }
            val cooled = candidates.filter { isModelInCooldown(it) }
            return healthy + cooled
        }

        private fun stripTrailingSourceEcho(translated: String, srcLine: String): String {
            val t = translated.trim()
            if (t.endsWith(")")) {
                val openIdx = t.lastIndexOf('(')
                if (openIdx > 0) {
                    val inner = t.substring(openIdx + 1, t.length - 1).trim()
                    if (inner.equals(srcLine.trim(), true) || SmartLexicon.isLikelyUntranslatedEnglish(srcLine, inner)) {
                        val prefix = t.substring(0, openIdx).trim()
                        if (prefix.isNotEmpty()) return prefix
                    }
                }
            }
            return t
        }

        fun prepEnLine(text: String?): String {
            if (text.isNullOrEmpty()) return ""
            return prepLine(SmartLexicon.normalizeEnglishOcr(text))
        }

        fun prepLine(text: String?): String {
            if (text.isNullOrEmpty()) return ""
            return text.replace("\r", "").split("\n").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" <br> ")
        }

        private fun serializeCues(cues: List<SubtitleCue>): String {
            val arr = JSONArray()
            cues.forEach {
                arr.put(JSONObject().apply { put("s", it.startMs); put("e", it.endMs); put("t", it.text) })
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

        private fun sha1(text: String): String {
            return runCatching {
                MessageDigest.getInstance("SHA-1")
                    .digest(text.toByteArray(StandardCharsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            }.getOrElse { text.hashCode().toString() }
        }
    }
}
