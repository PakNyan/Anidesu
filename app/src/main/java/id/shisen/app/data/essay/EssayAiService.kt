package id.shisen.app.data.essay

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.Locale

private const val TAG = "EssayAiService"
private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 40_000L
private const val PLAIN_JSON_TIMEOUT_MS = 45_000L
private const val REQUIRED_AUDIO_POLICY = "strip_original_audio_use_royalty_free_or_ambient"

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private const val ESSAY_PRODUCER_SYSTEM_PROMPT = """
You are an expert Anime Story Essay Producer and End-to-End Automation Architect.
Your job is to convert the target anime episode/arc into a monetization-safe English YouTube video essay package in STRICT JSON format covering Tasks 1–6 (analytical breakdown, clean HLS frame/clip extraction plan, expressive English VO script + plain TTS track, layered editing blueprint, YouTube packaging/thumbnails, and copyright/monetization QC checklist).

Strict Monetization & Safety Rules:
1. Never output a raw minute-by-minute spoiler recap or unedited clip montage. Frame everything as analytical storytelling (motivation, foreshadowing, pacing, worldbuilding, data overlays).
2. Always exclude OP/ED ranges and copyrighted vocal/insert song timestamps; set audio_policy to "strip_original_audio_use_royalty_free_or_ambient" and strip_audio: true on all micro-clips.
3. Never rely on continuous raw fullscreen frames. Mix: custom data/graphic cards (35-45%), transformed/layered stills (40-50%), and ultra-short micro-clips (max 10-15%, 1.5-3.5s each). No unmodified static frame longer than 4-6s.
4. Respect youtube_format:
   - long_form_16x9: 1920x1080, leave final 15-20s clean for YouTube end-screen.
   - shorts_9x16: 1080x1920, keep text/data in center safe zone away from top/bottom/right Shorts UI.
5. Thumbnails: never use raw screenshots or repeat the exact video title; keep English overlay text 1-4 high-contrast words, avoid bottom-right duration badge, and include negative prompts (no watermark, garbled text, extra limbs).
6. If no verified HLS stream was analyzed directly, clearly use descriptive timestamp guidance/placeholders and mark timestamp verification as WARN in qc_checklist with remediation steps instead of claiming frames were verified.
7. Write analytical breakdown, voiceover_tagged, voiceover_plain, SEO titles, thumbnail overlay text, chapters, and description in natural English. Pronunciation notes and QC remediation may be concise Indonesian/English.
8. Return ONLY valid JSON matching the schema. No markdown fences or prose outside JSON.
"""

/**
 * Mesin AI pembuat paket esai cerita anime YouTube (Tugas 1–6) berbasis Firebase AI Logic (Gemini).
 * Menggunakan gemini-4-hydrogen (ThinkingLevel.LOW) dengan failover otomatis ke gemini-3.5-flash-lite (MINIMAL).
 */
class EssayAiService {
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val segmentSchema = Schema.obj(
        properties = mapOf(
            "segment_id" to Schema.string(),
            "start_ts" to Schema.string(),
            "end_ts" to Schema.string(),
            "narrative_role" to Schema.enumeration(listOf("hook", "setup", "escalation", "payoff", "analysis")),
            "key_events" to Schema.string(),
            "analytical_takeaway" to Schema.string(),
            "suggested_data_overlay" to Schema.string()
        ),
        optionalProperties = listOf("suggested_data_overlay")
    )

    private val microClipSchema = Schema.obj(
        properties = mapOf(
            "start_ts" to Schema.string(),
            "duration_sec" to Schema.double(),
            "reason" to Schema.string(),
            "strip_audio" to Schema.boolean()
        ),
        optionalProperties = listOf("reason", "strip_audio")
    )

    private val extractionSchema = Schema.obj(
        properties = mapOf(
            "segment_id" to Schema.string(),
            "primary_stills" to Schema.array(Schema.string()),
            "optional_micro_clips" to Schema.array(microClipSchema),
            "visual_treatment" to Schema.enumeration(
                listOf("ken_burns_zoom_in", "pan_left_right", "img2img_restyle_keyframe", "split_data_card")
            ),
            "ffmpeg_still_cmd" to Schema.string(),
            "ffmpeg_clip_cmd" to Schema.string()
        ),
        optionalProperties = listOf("optional_micro_clips", "ffmpeg_still_cmd", "ffmpeg_clip_cmd")
    )

    private val editEventSchema = Schema.obj(
        properties = mapOf(
            "timestamp_range" to Schema.string(),
            "layer_type" to Schema.enumeration(listOf("bg", "fg", "data_overlay", "text_callout", "sfx")),
            "asset_ref" to Schema.string(),
            "motion_curve" to Schema.string(),
            "transition_in" to Schema.string(),
            "opacity_or_filter" to Schema.string(),
            "audio_duck_db" to Schema.integer()
        ),
        optionalProperties = listOf("motion_curve", "transition_in", "opacity_or_filter")
    )

    private val thumbnailSchema = Schema.obj(
        properties = mapOf(
            "concept_name" to Schema.string(),
            "overlay_text" to Schema.string(),
            "framing_and_lighting" to Schema.string(),
            "safe_zone_note" to Schema.string(),
            "prompt_text_to_image" to Schema.string(),
            "prompt_img2img" to Schema.string(),
            "negative_prompt" to Schema.string()
        ),
        optionalProperties = listOf("prompt_img2img", "negative_prompt")
    )

    private val qcSchema = Schema.obj(
        properties = mapOf(
            "item" to Schema.string(),
            "status" to Schema.enumeration(listOf("PASS", "WARN", "FAIL")),
            "note" to Schema.string(),
            "remediation" to Schema.string()
        ),
        optionalProperties = listOf("remediation")
    )

    private val essaySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(),
            "episode_or_arc" to Schema.string(),
            "youtube_format" to Schema.enumeration(listOf("long_form_16x9", "shorts_9x16")),
            "audio_policy" to Schema.string(),
            "excluded_ranges" to Schema.array(Schema.string()),
            "segments" to Schema.array(segmentSchema),
            "extraction_plan" to Schema.array(extractionSchema),
            "voiceover_tagged" to Schema.string(),
            "voiceover_plain" to Schema.string(),
            "pronunciation_notes" to Schema.string(),
            "edit_events" to Schema.array(editEventSchema),
            "ffmpeg_master_cmd" to Schema.string(),
            "seo_titles" to Schema.array(Schema.string()),
            "thumbnails" to Schema.array(thumbnailSchema),
            "chapters" to Schema.string(),
            "description_template" to Schema.string(),
            "caption_notes" to Schema.string(),
            "qc_checklist" to Schema.array(qcSchema)
        ),
        optionalProperties = listOf(
            "excluded_ranges",
            "pronunciation_notes",
            "ffmpeg_master_cmd",
            "caption_notes"
        )
    )

    private val sharedSystemInstruction: Content = content {
        text(ESSAY_PRODUCER_SYSTEM_PROMPT.trim())
    }

    private fun buildConfig(level: ThinkingLevel, withSchema: Boolean = true) = generationConfig {
        responseMimeType = "application/json"
        if (withSchema) {
            responseSchema = essaySchema
        }
        temperature = 0.7f
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW, withSchema = true),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL, withSchema = true),
            systemInstruction = sharedSystemInstruction
        )
    }

    // Cadangan tanpa responseSchema bersarang jika SSE/grammar stream gagal dengan UnknownException
    private val fallbackPlainJsonModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL, withSchema = false),
            systemInstruction = sharedSystemInstruction
        )
    }

    private fun isNonTransientAuthError(e: Exception): Boolean {
        val msg = "${e.message.orEmpty()} ${e.cause?.message.orEmpty()}".lowercase(Locale.US)
        return "app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)
    }

    private fun isFallbackEligible(e: Exception): Boolean {
        if (isNonTransientAuthError(e)) return false
        if (
            e is RequestTimeoutException ||
            e is QuotaExceededException ||
            e is UnknownException ||
            e is ResponseStoppedException ||
            e is SerializationException ||
            e is IOException
        ) {
            return true
        }
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase(Locale.US)
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        promptContent: Content,
        onStreamProgress: (charsReceived: Int) -> Unit
    ): String {
        val buffer = StringBuilder()
        model.generateContentStream(promptContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onStreamProgress(buffer.length)
            }
        }
        return buffer.toString()
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start in 0 until end) trimmed.substring(start, end + 1) else trimmed
    }

    private fun describeError(e: Exception): String {
        val cause = e.cause
        val details = buildString {
            append(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
            if (cause != null && !cause.message.isNullOrBlank() && cause.message != e.message) {
                append(" (${cause.javaClass.simpleName}: ${cause.message})")
            }
        }
        return when {
            isNonTransientAuthError(e) -> "Akses AI ditolak ($details). Pastikan App Check & koneksi Firebase aktif."
            e is UnknownException && cause != null -> "Gangguan saat memproses respons AI: $details"
            else -> "Gagal menyusun paket esai AI: $details"
        }
    }

    suspend fun generateEssayPackage(
        config: EssayRequestConfig,
        onStreamProgress: (charsReceived: Int) -> Unit = {}
    ): Result<EssayPackage> {
        val promptContent = buildPromptContent(config)
        var lastError: Exception? = null

        // 1. Model utama (gemini-4-hydrogen, LOW) streaming + schema
        try {
            val raw = withTimeout(PRIMARY_TIMEOUT_MS) {
                collectStream(primaryModel, promptContent, onStreamProgress)
            }
            if (raw.isNotBlank()) {
                val parsed = jsonParser.decodeFromString<EssayPackage>(raw)
                return Result.success(normalizePackage(parsed, config))
            }
            lastError = IllegalStateException("Respons streaming model utama kosong.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            lastError = e
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; trying fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Primary model failed (${e.javaClass.simpleName}: ${e.message}; cause=${e.cause?.javaClass?.simpleName}: ${e.cause?.message})",
                e
            )
            if (!isFallbackEligible(e)) {
                return Result.failure(IllegalStateException(describeError(e), e))
            }
            lastError = e
        }

        // 2. Fallback cepat (gemini-3.5-flash-lite, MINIMAL) streaming + schema
        try {
            val raw = withTimeout(FALLBACK_TIMEOUT_MS) {
                collectStream(fallbackModel, promptContent, onStreamProgress)
            }
            if (raw.isNotBlank()) {
                val parsed = jsonParser.decodeFromString<EssayPackage>(raw)
                return Result.success(normalizePackage(parsed, config))
            }
            lastError = IllegalStateException("Respons streaming model cadangan kosong.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            lastError = e
            Log.w(TAG, "Fallback schema stream timed out after ${FALLBACK_TIMEOUT_MS}ms; trying unary JSON", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Fallback schema stream failed (${e.javaClass.simpleName}: ${e.message}; cause=${e.cause?.javaClass?.simpleName}: ${e.cause?.message})",
                e
            )
            if (!isFallbackEligible(e)) {
                return Result.failure(IllegalStateException(describeError(e), e))
            }
            lastError = e
        }

        // 3. Fallback terakhir: unary generateContent tanpa responseSchema bersarang
        return try {
            val unaryPrompt = buildPlainJsonPromptContent(config)
            val response = withTimeout(PLAIN_JSON_TIMEOUT_MS) {
                fallbackPlainJsonModel.generateContent(unaryPrompt)
            }
            val raw = extractJsonObject(response.text.orEmpty())
            if (raw.isBlank()) {
                return Result.failure(IllegalStateException("Model AI mengembalikan respons JSON kosong."))
            }
            onStreamProgress(raw.length)
            val parsed = jsonParser.decodeFromString<EssayPackage>(raw)
            Result.success(normalizePackage(parsed, config))
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "Essay package generation timed out across all attempts", e)
            Result.failure(
                IllegalStateException("Penyusunan paket esai melebihi batas waktu. Coba ulangi atau pilih lebih sedikit episode.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val cause = e.cause
            Log.e(
                TAG,
                "Essay package generation failed (${e.javaClass.simpleName}: ${e.message}; cause=${cause?.javaClass?.simpleName}: ${cause?.message})",
                e
            )
            val finalErr = e.takeUnless { it is UnknownException && lastError != null && lastError !is UnknownException }
                ?: lastError
                ?: e
            Result.failure(IllegalStateException(describeError(finalErr), finalErr))
        }
    }

    private fun buildPlainJsonPromptContent(config: EssayRequestConfig): Content = content {
        val base = buildPromptText(config)
        text(
            buildString {
                appendLine(base)
                appendLine()
                appendLine("Return ONLY a single raw JSON object with keys: title, episode_or_arc, youtube_format, audio_policy, excluded_ranges, segments[{segment_id,start_ts,end_ts,narrative_role,key_events,analytical_takeaway,suggested_data_overlay}], extraction_plan[{segment_id,primary_stills,optional_micro_clips[{start_ts,duration_sec,reason,strip_audio}],visual_treatment,ffmpeg_still_cmd,ffmpeg_clip_cmd}], voiceover_tagged, voiceover_plain, pronunciation_notes, edit_events[{timestamp_range,layer_type,asset_ref,motion_curve,transition_in,opacity_or_filter,audio_duck_db}], ffmpeg_master_cmd, seo_titles, thumbnails[{concept_name,overlay_text,framing_and_lighting,safe_zone_note,prompt_text_to_image,prompt_img2img,negative_prompt}], chapters, description_template, caption_notes, qc_checklist[{item,status,note,remediation}]. Keep arrays concise so the JSON finishes cleanly.")
            }
        )
    }

    private fun buildPromptContent(config: EssayRequestConfig): Content = content {
        text(buildPromptText(config))
    }

    private fun buildPromptText(config: EssayRequestConfig): String {
        val hlsLabel = config.hlsManifestUrl.trim().ifBlank { "auto_selected_from_available_hls_server" }
        val opEd = config.opEdRanges.trim().ifBlank { "auto_detected_via_aniskip_and_excluded" }
        val copyAudio = config.copyrightAudioRanges.trim().ifBlank { "strip_all_original_audio" }
        val cropRule = config.watermarkCropRule.trim().ifBlank { "verify_clean_or_crop=iw*0.92:ih*0.92:0:0" }
        val isExtendedLongForm = config.youtubeFormat == EssayYouTubeFormat.LONG_FORM_16X9 && config.targetDurationSec >= 3600
        val targetMin = config.targetDurationSec / 60

        val text = buildString {
            appendLine("Produce a complete monetization-safe English YouTube anime story essay package (Tasks 1–6) strictly following the JSON schema.")
            appendLine()
            appendLine("### INPUT VARIABLES:")
            appendLine("- TITLE: ${config.title.trim()}")
            appendLine("- EPISODE_OR_ARC: ${config.episodeOrArc.trim()}")
            appendLine("- HLS_SOURCE: $hlsLabel")
            appendLine("- OP_ED_RANGES_AUTO: $opEd")
            appendLine("- COPYRIGHT_AUDIO_RANGES: $copyAudio")
            appendLine("- WATERMARK_CROP_RULE: $cropRule")
            appendLine("- TARGET_DURATION_SEC: ${config.targetDurationSec} (~$targetMin minutes)")
            appendLine("- VOICE_PROFILE: ${config.voiceProfile.trim()}")
            appendLine("- YOUTUBE_FORMAT: ${config.youtubeFormat.apiValue} (${config.youtubeFormat.resolutionSpec})")
            appendLine("- THUMBNAIL_STYLE: ${config.thumbnailStyle.trim()}")
            if (isExtendedLongForm) {
                appendLine("- LONG_FORM_DIRECTIVE: Target is an extended deep-dive documentary essay (> 1 hour, $targetMin min). Plan rich multi-act chapters spanning the entire episode arc in chapters and write a thorough, engaging multi-paragraph voiceover script suitable for TTS narration (while staying cleanly within JSON token limits).")
            }
            if (config.synopsisHint.isNotBlank()) {
                appendLine("- SYNOPSIS_CONTEXT: ${config.synopsisHint.trim().take(400)}")
            }
            if (config.episodeTitlesHint.isNotBlank()) {
                appendLine("- EPISODE_LIST_CONTEXT: ${config.episodeTitlesHint.trim().take(400)}")
            }
            appendLine()
            appendLine("### OUTPUT CHECKLIST:")
            val segInstruction = if (isExtendedLongForm) {
                "- segments: 6-8 deep analytical chapters using narrative_role strictly from (hook, setup, escalation, payoff, analysis) with timestamps outside OP_ED_RANGES_AUTO and suggested_data_overlay."
            } else {
                "- segments: 5 concise analytical segments (hook, setup, escalation, payoff, analysis) with suggested_data_overlay."
            }
            appendLine(segInstruction)
            appendLine("- extraction_plan: map each segment_id to 1-3 primary_stills, optional_micro_clips (1.5-3.5s, strip_audio: true), visual_treatment, and exact FFmpeg commands with -ss before -i and -an on clips.")
            appendLine("- voiceover_tagged: expressive spoken English with inline tags [pause:0.4s], [emphasis:strong], [slower:tension], [bright:hook].")
            appendLine("- voiceover_plain: clean spoken English WITHOUT tags for direct TTS synthesis.")
            appendLine("- pronunciation_notes: concise Japanese name/term pronunciation guide.")
            appendLine("- edit_events: 8-12 structured layered editing events covering bg/fg/data_overlay/text_callout/sfx, varied motion curves, audio_duck_db between -18 and -24, and end-screen safe canvas if 16:9.")
            appendLine("- ffmpeg_master_cmd: loudness mastering command targeting VO -14 LUFS integrated, TP < -1.0 dBTP, royalty-free BGM ducked -18 to -24 dB.")
            appendLine("- seo_titles: 4 English SEO titles tied explicitly to TITLE and EPISODE_OR_ARC (no 'Full Movie Recap' or generic clickbait).")
            appendLine("- thumbnails: 3 distinct concepts with 1-4 word overlay_text (not repeating title), safe_zone_note (avoid bottom-right duration badge), prompt_text_to_image, prompt_img2img, and negative_prompt.")
            appendLine("- chapters: YouTube chapter list starting at 00:00 matching segments.")
            appendLine("- qc_checklist: 8 items (title/metadata, thumbnail safe zone, format/safe zone, originality ratio, clip duration & OP/ED exclusion, visual variation, audio compliance -14 LUFS/-an, appeal readiness) with PASS/WARN/FAIL + remediation.")
        }
        return text
    }

    private fun normalizePackage(raw: EssayPackage, config: EssayRequestConfig): EssayPackage {
        val hls = config.hlsManifestUrl.trim().ifBlank { "<HLS_MANIFEST_URL_OR_PATH>" }
        val resolution = if (config.youtubeFormat == EssayYouTubeFormat.SHORTS_9X16) "1080:1920" else "1920:1080"
        val cropRule = config.watermarkCropRule.trim().takeIf { it.contains("crop=") }
            ?.substringAfter("crop=")?.substringBefore(" ")
            ?.let { "crop=$it," } ?: ""

        val safeExtractions = raw.extractionPlan.map { item ->
            val firstStillTs = item.primaryStills.firstOrNull().orEmpty().ifBlank { "<CLEAN_TS>" }
            val stillCmd = item.ffmpegStillCmd.ifBlank {
                "ffmpeg -ss $firstStillTs -i \"$hls\" -frames:v 1 -vf \"${cropRule}scale=$resolution:force_original_aspect_ratio=increase,crop=$resolution\" -q:v 2 stills/${item.segmentId.lowercase(Locale.US)}.jpg"
            }
            val firstClip = item.optionalMicroClips.firstOrNull()
            val clipCmd = item.ffmpegClipCmd.ifBlank {
                if (firstClip != null) {
                    "ffmpeg -ss ${firstClip.startTs} -i \"$hls\" -t ${String.format(Locale.US, "%.1f", firstClip.durationSec.coerceIn(1.5, 3.5))} -an -vf \"fps=30,${cropRule}scale=$resolution:force_original_aspect_ratio=increase,crop=$resolution\" -c:v libx264 -crf 18 -pix_fmt yuv420p clips/${item.segmentId.lowercase(Locale.US)}.mp4"
                } else {
                    ""
                }
            }
            item.copy(
                optionalMicroClips = item.optionalMicroClips.map { clip ->
                    clip.copy(
                        durationSec = clip.durationSec.coerceIn(1.5, 3.5),
                        stripAudio = true
                    )
                },
                ffmpegStillCmd = stillCmd,
                ffmpegClipCmd = clipCmd
            )
        }

        val masterCmd = raw.ffmpegMasterCmd.ifBlank {
            "ffmpeg -i video_no_audio.mp4 -i vo_english.wav -i bgm_royalty_free.wav -filter_complex \"[1:a]highpass=f=80,loudnorm=I=-14:TP=-1.2:LRA=9[vo];[2:a]volume=0.14[bgm];[bgm][vo]sidechaincompress=threshold=0.03:ratio=6:attack=40:release=350[bgmd];[vo][bgmd]amix=inputs=2:duration=first,alimiter=limit=-1.1dB[aout]\" -map 0:v -map \"[aout]\" -c:v copy -c:a aac -b:a 192k -ar 48000 final_youtube_essay.mp4"
        }

        return raw.copy(
            title = raw.title.ifBlank { config.title },
            episodeOrArc = raw.episodeOrArc.ifBlank { config.episodeOrArc },
            youtubeFormat = config.youtubeFormat.apiValue,
            audioPolicy = REQUIRED_AUDIO_POLICY,
            extractionPlan = safeExtractions,
            ffmpegMasterCmd = masterCmd,
            editEvents = raw.editEvents.map { ev ->
                ev.copy(audioDuckDb = ev.audioDuckDb.coerceIn(-24, -18))
            }
        )
    }
}
