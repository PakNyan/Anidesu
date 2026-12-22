package id.shisen.app.data.amv

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.util.Locale

private const val TAG = "AmvEdlAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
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

private const val AMV_DIRECTOR_SYSTEM_PROMPT = """
You are an expert Anime Music Video (AMV) editor and video analysis director.
You will be given one or more anime video clips/episodes and/or a music track (with audio or beat metadata).

Your job is to analyze the actual visual action, emotional tone, motion intensity, camera angles, and musical beats/drops, then produce a precise Edit Decision List (EDL) in STRICT JSON format so the backend (FFmpeg / video renderer) can assemble the AMV automatically.

Editing Rules:
1. Ground Every Timestamp:
   - Only use real timestamps present in the provided video(s). Do NOT invent scenes or timestamps outside the video duration.
2. Beat & Energy Sync:
   - Place high-motion cuts (combat, sakuga, explosions, speed lines, sudden expressions) strictly on strong beats, snare hits, or music drops.
   - Place calm pans, close-ups, and atmospheric shots during intros, verses, and outros.
   - Minimum clip length: 0.4s (unless flagged as a rapid impact flash cut inside a drop).
3. Narrative Flow:
   - Structure the AMV into a coherent arc: hook -> buildup -> drop/climax -> outro.
   - Respect `spoiler_free: true` by avoiding major deaths, final reveals, or ending credits.
4. Clean Framing:
   - Avoid OP/ED credits, static black frames, recap text, and watermarks.
   - Recommend the best `crop_focus` so 9:16 vertical exports keep the main character/action centered.
5. Output Format:
   - Return ONLY valid JSON matching the requested schema. No extra prose or markdown explanations.
"""

/**
 * Mesin AI pembuat EDL AMV otomatis berbasis Firebase AI Logic (Gemini) tanpa API key manual.
 * Menggunakan gemini-4-hydrogen (ThinkingLevel.LOW) dengan failover otomatis ke gemini-3.5-flash-lite (MINIMAL).
 */
class AmvEdlAiService {
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val cutSchema: Schema = Schema.obj(
        properties = mapOf(
            "index" to Schema.integer(description = "1-based cut sequence order"),
            "section" to Schema.enumeration(
                values = listOf("hook", "buildup", "drop", "climax", "outro"),
                description = "Narrative arc section"
            ),
            "source_label" to Schema.string(description = "Source anime/episode/clip label"),
            "episode_number" to Schema.integer(description = "Episode number (1 for movie or local clip)"),
            "start_sec" to Schema.double(description = "Grounded start timestamp in seconds within source duration"),
            "end_sec" to Schema.double(description = "Grounded end timestamp in seconds within source duration"),
            "duration_sec" to Schema.double(description = "Cut duration in seconds (>= 0.4 unless rapid flash cut)"),
            "beat_sync_type" to Schema.enumeration(
                values = listOf("downbeat", "snare", "drop", "riser", "vocal", "atmosphere"),
                description = "Musical trigger for this cut"
            ),
            "motion_intensity" to Schema.integer(description = "Visual motion intensity 1 (still) to 10 (sakuga/explosion)"),
            "camera_angle" to Schema.string(description = "Camera framing (e.g., wide_pan, close_up, low_angle, dutch_angle)"),
            "emotional_tone" to Schema.string(description = "Emotional vibe of the shot"),
            "visual_action" to Schema.string(description = "Short description of the cut visual action in Indonesian"),
            "crop_focus" to Schema.enumeration(
                values = listOf("center", "left", "right", "upper_center", "lower_center", "dynamic_pan"),
                description = "Recommended crop focus for 9:16 vertical export"
            ),
            "transition" to Schema.enumeration(
                values = listOf("hard_cut", "flash_white", "zoom_punch", "crossfade", "speed_ramp", "glitch"),
                description = "Transition into this cut"
            ),
            "speed_factor" to Schema.double(description = "Playback speed multiplier between 0.5 and 2.0"),
            "is_rapid_flash_cut" to Schema.boolean(description = "True only for <0.4s rapid impact flash cut inside a drop"),
            "effects" to Schema.array(
                items = Schema.string(),
                description = "FFmpeg/renderer visual hints (e.g., shake, glow, radial_blur, color_pop)"
            )
        )
    )

    private val edlSchema: Schema = Schema.obj(
        properties = mapOf(
            "project_title" to Schema.string(description = "AMV project title"),
            "aspect_ratio" to Schema.string(description = "Target aspect ratio (9:16, 16:9, or 1:1)"),
            "target_duration_sec" to Schema.double(description = "Planned AMV duration in seconds"),
            "bpm" to Schema.integer(description = "Music BPM used for beat sync"),
            "music_mood" to Schema.string(description = "Overall musical mood"),
            "spoiler_free" to Schema.boolean(description = "Whether major spoilers/endings were avoided"),
            "narrative_arc" to Schema.string(description = "Brief arc summary in Indonesian: hook -> buildup -> drop/climax -> outro"),
            "total_cuts" to Schema.integer(description = "Total number of cuts"),
            "ffmpeg_filter_summary" to Schema.string(description = "Summary of recommended FFmpeg filter strategy"),
            "cuts" to Schema.array(
                items = cutSchema,
                description = "Ordered Edit Decision List cuts"
            )
        )
    )

    private val sharedSystemInstruction: Content = content {
        text(AMV_DIRECTOR_SYSTEM_PROMPT.trim())
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = edlSchema
        // Beri variasi kreatif agar pilihan gaya/energi AMV yang berbeda menghasilkan arah editing nyata
        temperature = 0.85f
        // Token thinking berbagi kuota dengan maxOutputTokens; gunakan 8192 untuk daftar cut panjang.
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateEdl(
        config: AmvRequestConfig,
        onStreamProgress: (charsReceived: Int) -> Unit = {}
    ): Result<AmvEdl> {
        return try {
            val promptContent = buildPromptContent(config)
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onStreamProgress(buffer.length)
                    }
                }
                buffer.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Model AI mengembalikan respons JSON kosong."))
            }
            val parsed = jsonParser.decodeFromString<AmvEdl>(rawJson)
            val maxDuration = config.localVideo?.durationSec
                ?: config.episodeDurationsSec.values.maxOrNull()
                ?: if (config.anime?.format.equals("MOVIE", true)) 5400.0 else 1420.0
            val grounded = AmvEdlSanitizer.sanitize(
                raw = parsed,
                maxSourceDurationSec = maxDuration,
                episodeDurationsSec = config.episodeDurationsSec,
                skipWindowsByEp = config.skipWindowsByEp,
                analyzedAnchors = config.analyzedAnchors,
                targetDurationSec = config.targetDurationSec.toDouble(),
                stylePreset = config.stylePreset,
                audioBeatInfo = config.audioBeatInfo,
                audioTrimStartSec = config.audioTrimStartSec,
                audioTrimEndSec = config.audioTrimEndSec
            )
            Result.success(grounded)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AMV EDL generation timed out after fallback attempt", e)
            Result.failure(IllegalStateException("Analisis AI melebihi batas waktu. Coba kurangi durasi target atau ulangi."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AMV EDL generation failed", e)
            Result.failure(e)
        }
    }

    private fun buildPromptContent(config: AmvRequestConfig): Content = content {
        val anime = config.anime
        val localVideo = config.localVideo
        val audio = config.audioBeatInfo
        val episodeListText = if (config.selectedEpisodes.isNotEmpty()) {
            config.selectedEpisodes.joinToString(", ") { "Ep ${it.number}: ${it.title.ifBlank { "Episode ${it.number}" }}" }
        } else if (anime?.format.equals("MOVIE", true)) {
            "Movie Penuh"
        } else {
            "Belum ditentukan"
        }

        val maxSourceSec = localVideo?.durationSec
            ?: if (anime?.format.equals("MOVIE", true)) 5400.0 else 1420.0

        val instructions = buildString {
            appendLine("Buat Edit Decision List (EDL) AMV dalam format JSON ketat sesuai skema.")
            appendLine()
            appendLine("### SUMBER VISUAL:")
            if (anime != null) {
                appendLine("- Judul Anime/Film: ${anime.displayTitle()}")
                appendLine("- Format: ${anime.format.ifBlank { "TV" }} | Status: ${anime.status} | Studio: ${anime.studio}")
                appendLine("- Genre: ${anime.genres.joinToString(", ").ifBlank { "-" }}")
                if (anime.synopsis.isNotBlank()) {
                    appendLine("- Sinopsis ringkas: ${anime.synopsis.take(360)}")
                }
                appendLine("- Episode dipilih: $episodeListText")
            }
            if (localVideo != null) {
                appendLine("- Klip Video Lokal: ${localVideo.displayName}")
                appendLine("- Durasi Nyata Video: ${String.format(Locale.US, "%.2f", localVideo.durationSec)} detik")
                appendLine("- Resolusi Asli: ${localVideo.width}x${localVideo.height}")
                appendLine("- PENTING: Semua start_sec dan end_sec WAJIB berada di dalam rentang 0.00 sampai ${String.format(Locale.US, "%.2f", localVideo.durationSec)} detik!")
            } else if (config.hlsSampledFrames.isNotEmpty()) {
                if (config.resolvedHlsInfo.isNotBlank()) {
                    appendLine("- Server Stream HLS: ${config.resolvedHlsInfo}")
                }
                if (config.episodeDurationsSec.isNotEmpty()) {
                    val durList = config.episodeDurationsSec.entries
                        .sortedBy { it.key }
                        .joinToString(", ") { (ep, sec) -> "Ep $ep = ${String.format(Locale.US, "%.1f", sec)}s" }
                    appendLine("- Durasi Nyata HLS per Episode: $durList")
                }
                if (config.skipWindowsByEp.isNotEmpty()) {
                    appendLine("- Rentang OP/ED TERLARANG (jangan pernah dipakai):")
                    config.skipWindowsByEp.entries.sortedBy { it.key }.forEach { (ep, sw) ->
                        val ranges = sw.excludedRanges().joinToString(", ") { (s, e) ->
                            "${String.format(Locale.US, "%.1f", s)}s..${String.format(Locale.US, "%.1f", e)}s"
                        }
                        appendLine("  • Ep $ep: [$ranges]")
                    }
                }
                if (config.analyzedAnchors.isNotEmpty()) {
                    appendLine("- DAFTAR ANCHOR ADEGAN NYATA (SUDAH BEBAS OP/ED, URUT KRONOLOGIS):")
                    val orderedAnchors = config.analyzedAnchors.sortedWith(
                        compareBy({ it.episodeNumber }, { it.startSec })
                    )
                    orderedAnchors.forEach { a ->
                        appendLine(
                            "  • Anchor #${a.anchorId}: Ep ${a.episodeNumber} | ${String.format(Locale.US, "%.2f", a.startSec)}s..${String.format(Locale.US, "%.2f", a.endSec)}s"
                        )
                    }
                }
                appendLine("- ATURAN WAJIB 100%: Prioritaskan memakai Anchor unik dari daftar di atas dengan episode_number & start_sec..end_sec di dalam rentang anchor tersebut. Bila jumlah target cut lebih banyak daripada anchor, tambahkan rentang unik lain (minimal berjarak 12 detik dari cut sebelumnya di episode yang sama) di luar OP/ED agar total durasi TEPAT mencapai target!")
                appendLine("- WAJIB URUTAN KRONOLOGIS: Urutkan cut dari episode terkecil ke terbesar (Ep awal → Ep akhir), dan di dalam episode yang sama start_sec WAJIB naik maju terus (tidak boleh lompat bolak-balik/mundur)!")
                appendLine("- DILARANG mengulang Anchor/timestamp/adegan yang sama (baik di intro maupun outro) dan DILARANG memakai OP/ED!")
            } else {
                appendLine("- Catatan Sumber: Pengguna memilih episode streaming dari katalog (durasi standar ≈ ${maxSourceSec.toInt()} detik). Hindari cold open/OP (~0-195s) dan ED/preview (~185s terakhir).")
            }
            appendLine()
            appendLine("### METADATA MUSIK & BEAT:")
            if (audio != null) {
                val trimStart = config.audioTrimStartSec.coerceIn(0.0, audio.durationSec)
                val trimEnd = config.audioTrimEndSec.takeIf { it > trimStart + 1.0 }
                    ?.coerceAtMost(audio.durationSec) ?: audio.durationSec
                val trimmedDrops = audio.dropTimestampsSec
                    .filter { it in trimStart..trimEnd }
                    .map { kotlin.math.round((it - trimStart) * 100.0) / 100.0 }
                val trimmedBeats = audio.strongBeatsSec
                    .filter { it in trimStart..trimEnd }
                    .map { kotlin.math.round((it - trimStart) * 100.0) / 100.0 }
                    .take(120)
                appendLine("- Trek Musik: ${audio.displayName}")
                appendLine("- Bagian Musik Dipilih: ${String.format(Locale.US, "%.1f", trimStart)}s sampai ${String.format(Locale.US, "%.1f", trimEnd)}s (durasi ${String.format(Locale.US, "%.1f", trimEnd - trimStart)} detik dari total ${String.format(Locale.US, "%.1f", audio.durationSec)}s)")
                appendLine("- Estimasi BPM Nyata: ${audio.estimatedBpm}")
                appendLine("- Timestamp Drop Energi Tinggi (relatif mulai 0s): ${trimmedDrops.joinToString(", ").ifBlank { "-" }}")
                appendLine("- Timestamp Beat/Snare Kuat (relatif mulai 0s): ${trimmedBeats.joinToString(", ").ifBlank { "-" }}")
                appendLine("- WAJIB BEAT SYNC: Jumlah kumulatif duration_sec dari setiap cut HARUS bertepatan dengan timestamp Beat/Snare & Drop di atas!")
            } else {
                appendLine("- Tidak ada file musik lokal diunggah. Pilih BPM ideal yang cocok dengan gaya '${config.stylePreset.label}'.")
            }
            appendLine()
            appendLine("### KONFIGURASI SUTRADARA (${config.stylePreset.label.uppercase(Locale.US)}):")
            appendLine("- Gaya AMV: ${config.stylePreset.label} (${config.stylePreset.description})")
            appendLine("- Arahan Gaya WAJIB: ${config.stylePreset.directorDirective}")
            appendLine("- Transisi prioritas: ${config.stylePreset.preferredTransitions.joinToString(", ")}")
            appendLine("- Rentang speed_factor: ${String.format(Locale.US, "%.2f", config.stylePreset.speedMin)}x - ${String.format(Locale.US, "%.2f", config.stylePreset.speedMax)}x")
            appendLine("- Rentang durasi tiap cut: ${String.format(Locale.US, "%.2f", config.stylePreset.minCutSec)}s - ${String.format(Locale.US, "%.2f", config.stylePreset.maxCutSec)}s (rata-rata ~${String.format(Locale.US, "%.2f", config.stylePreset.avgCutSec)}s)")
            appendLine("- Rasio Aspek Target: ${config.aspectRatio.value}")
            appendLine("- Durasi Target AMV: ${config.targetDurationSec} detik")
            appendLine("- spoiler_free: ${config.spoilerFree}")
            val desiredCuts = (config.targetDurationSec / config.stylePreset.avgCutSec).toInt().coerceIn(5, 65)
            appendLine("- Target jumlah cut: sekitar $desiredCuts cut (terstruktur rapi sesuai gaya ${config.stylePreset.label}: hook -> buildup -> drop/climax -> outro).")
            appendLine("- WAJIB DURASI PENUH: Jumlah TOTAL duration_sec dari semua cut WAJIB mendekati ${config.targetDurationSec} detik (±2 detik)! Jangan terlalu pendek!")
            if (config.directorNotes.isNotBlank()) {
                appendLine("- Catatan tambahan pengguna: ${config.directorNotes.trim()}")
            }
            appendLine()
            appendLine("Pastikan output JSON ketat, rapi, TIDAK ada dua cut yang memakai adegan/timestamp berdekatan (<12 detik di episode yang sama), bebas OP/ED, durasi cut sesuai gaya & beat musik, dan deskripsi visual_action dalam Bahasa Indonesia sesuai gambar frame nyata.")
        }

        text(instructions)

        // Sertakan sampel frame visual nyata (maks 24 frame @ 384px) untuk grounding timestamp visual menyeluruh
        if (localVideo != null && localVideo.sampledFrames.isNotEmpty()) {
            text("Berikut frame sampel nyata dari klip video lokal dengan timestamp aslinya:")
            localVideo.sampledFrames.forEach { frame ->
                text("[Frame nyata @ ${String.format(Locale.US, "%.2f", frame.timestampSec)}s]")
                image(frame.bitmap)
            }
        } else if (config.hlsSampledFrames.isNotEmpty()) {
            text("Berikut frame sampel NYATA dari setiap episode terpilih (stream HLS 1080p bersih, bebas OP/ED) beserta ID Anchor & rentang detiknya:")
            config.hlsSampledFrames.forEachIndexed { i, frame ->
                val anchor = config.analyzedAnchors.getOrNull(i)
                val secInt = frame.timestampSec.toInt().coerceAtLeast(0)
                val mmss = String.format(Locale.US, "%02d:%02d", secInt / 60, secInt % 60)
                val tag = if (anchor != null) {
                    "[Anchor #${anchor.anchorId} · Ep ${anchor.episodeNumber} @ $mmss · rentang valid ${String.format(Locale.US, "%.2f", anchor.startSec)}s..${String.format(Locale.US, "%.2f", anchor.endSec)}s]"
                } else {
                    "[Frame nyata Ep ${frame.episodeNumber} @ $mmss (${String.format(Locale.US, "%.2f", frame.timestampSec)}s)]"
                }
                text(tag)
                image(frame.bitmap)
            }
        }
    }
}
