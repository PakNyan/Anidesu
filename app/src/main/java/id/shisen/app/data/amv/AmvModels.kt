package id.shisen.app.data.amv

import android.graphics.Bitmap
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Daftar Keputusan Edit (Edit Decision List / EDL) ketat untuk rendering otomatis FFmpeg / Media3.
 */
@Serializable
data class AmvEdl(
    @SerialName("project_title") val projectTitle: String = "",
    @SerialName("aspect_ratio") val aspectRatio: String = "9:16",
    @SerialName("target_duration_sec") val targetDurationSec: Double = 30.0,
    @SerialName("bpm") val bpm: Int = 128,
    @SerialName("music_mood") val musicMood: String = "high_energy",
    @SerialName("spoiler_free") val spoilerFree: Boolean = true,
    @SerialName("narrative_arc") val narrativeArc: String = "",
    @SerialName("total_cuts") val totalCuts: Int = 0,
    @SerialName("ffmpeg_filter_summary") val ffmpegFilterSummary: String = "",
    @SerialName("cuts") val cuts: List<AmvCut> = emptyList()
)

@Serializable
data class AmvCut(
    @SerialName("index") val index: Int = 1,
    @SerialName("section") val section: String = "hook",
    @SerialName("source_label") val sourceLabel: String = "",
    @SerialName("episode_number") val episodeNumber: Int = 1,
    @SerialName("start_sec") val startSec: Double = 0.0,
    @SerialName("end_sec") val endSec: Double = 1.5,
    @SerialName("duration_sec") val durationSec: Double = 1.5,
    @SerialName("beat_sync_type") val beatSyncType: String = "downbeat",
    @SerialName("motion_intensity") val motionIntensity: Int = 5,
    @SerialName("camera_angle") val cameraAngle: String = "medium_shot",
    @SerialName("emotional_tone") val emotionalTone: String = "neutral",
    @SerialName("visual_action") val visualAction: String = "",
    @SerialName("crop_focus") val cropFocus: String = "center",
    @SerialName("transition") val transition: String = "hard_cut",
    @SerialName("speed_factor") val speedFactor: Double = 1.0,
    @SerialName("is_rapid_flash_cut") val isRapidFlashCut: Boolean = false,
    @SerialName("effects") val effects: List<String> = emptyList()
)

enum class AmvStylePreset(
    val id: String,
    val label: String,
    val description: String,
    val avgCutSec: Double,
    val minCutSec: Double,
    val maxCutSec: Double,
    val beatsPerCutNormal: Int,
    val beatsPerCutDrop: Int,
    val speedMin: Double,
    val speedMax: Double,
    val preferredTransitions: List<String>,
    val motionFloor: Int,
    val moodTag: String,
    val directorDirective: String
) {
    SHONEN_HYPE(
        id = "shonen_hype",
        label = "Shonen Hype",
        description = "Aksi cepat, impact cut di setiap drop",
        avgCutSec = 1.6,
        minCutSec = 0.65,
        maxCutSec = 2.6,
        beatsPerCutNormal = 4,
        beatsPerCutDrop = 2,
        speedMin = 0.95,
        speedMax = 1.35,
        preferredTransitions = listOf("zoom_punch", "hard_cut", "flash_white"),
        motionFloor = 7,
        moodTag = "explosive_hype",
        directorDirective = "Ritme cepat penuh energi shonen! Gunakan hard_cut, zoom_punch, dan flash_white tepat saat snare/drop. Prioritaskan ledakan, pertarungan, teriakan karakter, speed lines, dan benturan senjata."
    ),
    SAKUGA_FLEX(
        id = "sakuga_flex",
        label = "Sakuga Flex",
        description = "Fokus animasi puncak & camera sweep",
        avgCutSec = 2.3,
        minCutSec = 1.1,
        maxCutSec = 3.6,
        beatsPerCutNormal = 4,
        beatsPerCutDrop = 3,
        speedMin = 0.75,
        speedMax = 1.25,
        preferredTransitions = listOf("speed_ramp", "hard_cut", "zoom_punch"),
        motionFloor = 6,
        moodTag = "fluid_sakuga",
        directorDirective = "Tonjolkan koreografi animasi panjang dan gerakan kamera dinamis (tracking shot, smear frames, impact frames). Jangan memotong terlalu cepat sebelum gerakan puncak selesai."
    ),
    EMOTIONAL(
        id = "emotional",
        label = "Emosional",
        description = "Close-up lambat, transisi halus & atmosfer",
        avgCutSec = 3.8,
        minCutSec = 2.2,
        maxCutSec = 5.8,
        beatsPerCutNormal = 8,
        beatsPerCutDrop = 4,
        speedMin = 0.6,
        speedMax = 0.95,
        preferredTransitions = listOf("crossfade", "hard_cut"),
        motionFloor = 2,
        moodTag = "melancholic_emotional",
        directorDirective = "Gunakan tempo lambat dan menyentuh! Prioritaskan close-up ekspresi wajah, mata, air mata, siluet, momen sunyi, dan transisi crossfade panjang dengan slow motion ringan."
    ),
    AESTHETIC_CHILL(
        id = "aesthetic_chill",
        label = "Chill Aesthetic",
        description = "Pemandangan, pan pelan, warna lembut",
        avgCutSec = 4.2,
        minCutSec = 2.5,
        maxCutSec = 6.0,
        beatsPerCutNormal = 8,
        beatsPerCutDrop = 6,
        speedMin = 0.7,
        speedMax = 1.0,
        preferredTransitions = listOf("crossfade"),
        motionFloor = 1,
        moodTag = "dreamy_chill",
        directorDirective = "Tempo santai estetik (lo-fi / chill). Utamakan panorama langit, kota, cahaya senja, angin, pan kamera lembut, dan komposisi warna tenang dengan transisi crossfade."
    ),
    PHONK_FAST(
        id = "phonk_fast",
        label = "Phonk / Velocity",
        description = "Speed ramp agresif & rapid flash cut",
        avgCutSec = 1.05,
        minCutSec = 0.42,
        maxCutSec = 1.9,
        beatsPerCutNormal = 2,
        beatsPerCutDrop = 1,
        speedMin = 1.1,
        speedMax = 1.85,
        preferredTransitions = listOf("glitch", "flash_white", "speed_ramp", "zoom_punch"),
        motionFloor = 8,
        moodTag = "aggressive_phonk",
        directorDirective = "SUPER CEPAT & AGRESIF ala edit velocity/phonk! Potong hampir di setiap ketukan beat saat drop (0.45s-1.2s), gunakan speed_ramp agresif, glitch, flash_white, dan kamera low-angle badass."
    ),
    TRAILER(
        id = "trailer",
        label = "Trailer Sinematik",
        description = "Arc dramatis hook menuju klimaks epik",
        avgCutSec = 2.6,
        minCutSec = 0.9,
        maxCutSec = 4.5,
        beatsPerCutNormal = 6,
        beatsPerCutDrop = 2,
        speedMin = 0.75,
        speedMax = 1.2,
        preferredTransitions = listOf("crossfade", "hard_cut", "flash_white", "zoom_punch"),
        motionFloor = 5,
        moodTag = "epic_trailer",
        directorDirective = "Bangun ketegangan 3 babak ala trailer bioskop: Hook tenang & misterius (3.5-4.5s) -> Buildup makin cepat -> Drop/Klimaks cepat & epik (0.9-1.8s) -> Outro tenang dramatis."
    )
}

enum class AmvAspectRatio(val value: String, val label: String, val width: Int, val height: Int) {
    VERTICAL_9_16("9:16", "9:16 Vertikal", 1080, 1920),
    LANDSCAPE_16_9("16:9", "16:9 Layar Lebar", 1920, 1080),
    SQUARE_1_1("1:1", "1:1 Kotak", 1080, 1080)
}

data class AmvAudioBeatInfo(
    val uriString: String,
    val displayName: String,
    val durationSec: Double,
    val sampleRate: Int,
    val estimatedBpm: Int,
    val strongBeatsSec: List<Double>,
    val dropTimestampsSec: List<Double>,
    val energyEnvelope: List<Double>
)

data class SampledVideoFrame(
    val timestampSec: Double,
    val bitmap: Bitmap,
    val episodeNumber: Int = 1
)

/**
 * Jendela waktu OP/ED nyata per episode (dari AniSkip / metadata stream) untuk mencegah cut mengambil intro/outro.
 */
data class EpisodeSkipWindow(
    val episodeNumber: Int,
    val totalDurationSec: Double,
    val introStartSec: Double = -1.0,
    val introEndSec: Double = -1.0,
    val outroStartSec: Double = -1.0,
    val outroEndSec: Double = -1.0
) {
    /** Kembalikan rentang [start, end] OP/ED yang dilarang dengan margin aman terhadap perbedaan offset mirror HLS. */
    fun excludedRanges(): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>(2)
        if (introStartSec >= 0.0 && introEndSec > introStartSec + 10.0) {
            val safeStart = if (introStartSec <= 45.0) 0.0 else (introStartSec - 6.0).coerceAtLeast(0.0)
            val safeEnd = (introEndSec + 8.0).coerceAtMost(totalDurationSec)
            out.add(safeStart to safeEnd)
        } else if (totalDurationSec > 480.0) {
            // Fallback ketat bila AniSkip tidak tersedia: lewati cold open + recap + OP (~16% / min 195 detik)
            val fallbackIntroEnd = maxOf(195.0, totalDurationSec * 0.16).coerceAtMost(totalDurationSec * 0.25)
            out.add(0.0 to fallbackIntroEnd)
        } else if (totalDurationSec > 240.0) {
            out.add(0.0 to (totalDurationSec * 0.12).coerceAtMost(90.0))
        }
        if (outroStartSec > 60.0 && outroStartSec < totalDurationSec) {
            // Blok mulai 8 detik sebelum ED hingga akhir video (termasuk next-episode preview & credit)
            val safeStart = (outroStartSec - 8.0).coerceAtLeast(0.0)
            out.add(safeStart to totalDurationSec)
        } else if (totalDurationSec > 480.0) {
            // Fallback ketat bila AniSkip tidak tersedia: lewati ED + preview (~14% / min 185 detik terakhir)
            val fallbackOutroSpan = maxOf(185.0, totalDurationSec * 0.14).coerceAtMost(totalDurationSec * 0.25)
            out.add((totalDurationSec - fallbackOutroSpan).coerceAtLeast(0.0) to totalDurationSec)
        } else if (totalDurationSec > 240.0) {
            out.add((totalDurationSec * 0.88).coerceAtLeast(0.0) to totalDurationSec)
        }
        return out
    }

    fun overlapsOpOrEd(startSec: Double, endSec: Double): Boolean =
        excludedRanges().any { (xs, xe) -> startSec < xe && endSec > xs }
}

/**
 * Jangkar adegan NYATA dari hasil sampling segmen HLS 1080p untuk mengunci timestamp EDL ke video asli.
 */
data class AnalyzedSceneAnchor(
    val anchorId: Int,
    val episodeNumber: Int,
    val startSec: Double,
    val endSec: Double,
    val midSec: Double
)

data class AmvLocalVideoInfo(
    val uriString: String,
    val displayName: String,
    val durationSec: Double,
    val width: Int,
    val height: Int,
    val sampledFrames: List<SampledVideoFrame> = emptyList()
)

data class AmvRequestConfig(
    val anime: Anime?,
    val selectedEpisodes: List<Episode>,
    val localVideo: AmvLocalVideoInfo?,
    val audioBeatInfo: AmvAudioBeatInfo?,
    val stylePreset: AmvStylePreset,
    val aspectRatio: AmvAspectRatio,
    val targetDurationSec: Int,
    val spoilerFree: Boolean,
    val directorNotes: String,
    val hlsSampledFrames: List<SampledVideoFrame> = emptyList(),
    val analyzedAnchors: List<AnalyzedSceneAnchor> = emptyList(),
    val episodeDurationsSec: Map<Int, Double> = emptyMap(),
    val skipWindowsByEp: Map<Int, EpisodeSkipWindow> = emptyMap(),
    val resolvedHlsInfo: String = "",
    val audioTrimStartSec: Double = 0.0,
    val audioTrimEndSec: Double = 0.0
)

/**
 * Normalisasi dan ground setiap timestamp EDL terhadap durasi sumber nyata agar aman dikirim ke FFmpeg / Media3.
 */
object AmvEdlSanitizer {
    private const val MIN_SCENE_SEPARATION_SEC = 12.0

    fun sanitize(
        raw: AmvEdl,
        maxSourceDurationSec: Double?,
        episodeDurationsSec: Map<Int, Double> = emptyMap(),
        skipWindowsByEp: Map<Int, EpisodeSkipWindow> = emptyMap(),
        analyzedAnchors: List<AnalyzedSceneAnchor> = emptyList(),
        targetDurationSec: Double? = null,
        stylePreset: AmvStylePreset = AmvStylePreset.SHONEN_HYPE,
        audioBeatInfo: AmvAudioBeatInfo? = null,
        audioTrimStartSec: Double = 0.0,
        audioTrimEndSec: Double = 0.0
    ): AmvEdl {
        val defaultMax = maxSourceDurationSec?.takeIf { it > 0.5 }
        val usedRangesByEp = HashMap<Int, MutableList<Pair<Double, Double>>>()
        val usedAnchorIds = HashSet<Int>()
        val dedupedCuts = ArrayList<AmvCut>(raw.cuts.size)

        fun skipWindowFor(epNum: Int, epMax: Double?): EpisodeSkipWindow? {
            skipWindowsByEp[epNum]?.let { return it }
            val dur = epMax?.takeIf { it > 240.0 } ?: return null
            return EpisodeSkipWindow(episodeNumber = epNum, totalDurationSec = dur)
        }

        raw.cuts.forEachIndexed { idx, cut ->
            val minLen = if (cut.isRapidFlashCut) 0.18 else 0.4
            var epNum = cut.episodeNumber
            var start = cut.startSec.coerceAtLeast(0.0)
            var end = cut.endSec.coerceAtLeast(start + minLen)
            val desiredDur = (end - start).coerceIn(minLen, stylePreset.maxCutSec.coerceAtLeast(1.5))

            // 1. Prioritaskan anchor nyata hasil sampling HLS yang belum pernah dipakai & cukup jauh dari cut sebelumnya
            if (analyzedAnchors.isNotEmpty() && usedAnchorIds.size < analyzedAnchors.size) {
                val availableAnchors = analyzedAnchors.filter { a ->
                    if (a.anchorId in usedAnchorIds) return@filter false
                    val epMaxCheck = episodeDurationsSec[a.episodeNumber]?.takeIf { it > 0.5 } ?: defaultMax
                    val sw = skipWindowFor(a.episodeNumber, epMaxCheck)
                    if (sw != null && sw.overlapsOpOrEd(a.startSec, a.endSec)) return@filter false
                    val occ = usedRangesByEp[a.episodeNumber].orEmpty()
                    !hasOverlap(occ, a.startSec, a.endSec, MIN_SCENE_SEPARATION_SEC)
                }
                val matchingAnchor = availableAnchors.firstOrNull { a ->
                    a.episodeNumber == epNum &&
                        start >= a.startSec - 0.5 &&
                        start <= a.endSec + 0.5
                }
                val chosenAnchor = matchingAnchor ?: availableAnchors
                    .filter { it.episodeNumber == epNum }
                    .minByOrNull { kotlin.math.abs(it.midSec - start) }
                    ?: availableAnchors.minByOrNull { kotlin.math.abs(it.midSec - start) }

                if (chosenAnchor != null) {
                    usedAnchorIds.add(chosenAnchor.anchorId)
                    epNum = chosenAnchor.episodeNumber
                    val anchorSpan = (chosenAnchor.endSec - chosenAnchor.startSec).coerceAtLeast(minLen)
                    val clampedDur = desiredDur.coerceAtMost(anchorSpan)
                    start = start.coerceIn(chosenAnchor.startSec, (chosenAnchor.endSec - clampedDur).coerceAtLeast(chosenAnchor.startSec))
                    end = (start + clampedDur).coerceAtMost(chosenAnchor.endSec)
                }
            }

            val epMax = episodeDurationsSec[epNum]?.takeIf { it > 0.5 } ?: defaultMax
            if (epMax != null) {
                if (start >= epMax - minLen) {
                    start = (epMax - minLen - 0.1).coerceAtLeast(0.0)
                }
                end = end.coerceIn(start + minLen, epMax)
            }
            val duration = (end - start).coerceAtLeast(minLen)

            // 2. Blokir mutlak area Opening (OP) dan Ending (ED) beserta fallback konservatif
            val skipWin = skipWindowFor(epNum, epMax)
            val occupied = usedRangesByEp.getOrPut(epNum) { ArrayList() }
            val excluded = skipWin?.excludedRanges().orEmpty()
            val needsRelocate = (skipWin != null && skipWin.overlapsOpOrEd(start, end)) ||
                hasOverlap(occupied, start, end, MIN_SCENE_SEPARATION_SEC)

            if (needsRelocate) {
                val relocated = findSeparatedFreeSlot(
                    occupied = occupied,
                    excluded = excluded,
                    desiredStart = start,
                    duration = duration,
                    maxDur = epMax
                ) ?: return@forEachIndexed
                start = relocated.first
                end = relocated.second
            }

            occupied.add(start to end)

            val speed = cut.speedFactor.coerceIn(stylePreset.speedMin, stylePreset.speedMax)
            val normalizedCrop = when (cut.cropFocus.lowercase()) {
                "center", "left", "right", "upper_center", "lower_center", "dynamic_pan" -> cut.cropFocus.lowercase()
                else -> "center"
            }
            val normalizedSection = when (cut.section.lowercase()) {
                "hook", "buildup", "drop", "climax", "outro" -> cut.section.lowercase()
                else -> when {
                    idx == 0 -> "hook"
                    idx == raw.cuts.lastIndex -> "outro"
                    cut.motionIntensity >= 7 -> "drop"
                    else -> "buildup"
                }
            }
            val transition = if (cut.transition.lowercase() in stylePreset.preferredTransitions) {
                cut.transition.lowercase()
            } else {
                stylePreset.preferredTransitions[dedupedCuts.size % stylePreset.preferredTransitions.size]
            }
            dedupedCuts.add(
                cut.copy(
                    index = dedupedCuts.size + 1,
                    episodeNumber = epNum,
                    section = normalizedSection,
                    startSec = round2(start),
                    endSec = round2(end),
                    durationSec = round2((end - start).coerceAtLeast(minLen)),
                    motionIntensity = maxOf(cut.motionIntensity, stylePreset.motionFloor).coerceIn(1, 10),
                    cropFocus = normalizedCrop,
                    transition = transition,
                    speedFactor = round2(speed)
                )
            )
        }

        val safeTarget = targetDurationSec?.takeIf { it >= 5.0 }
            ?: if (dedupedCuts.isNotEmpty()) round2(dedupedCuts.sumOf { it.durationSec }) else null

        val epsPool = (episodeDurationsSec.keys.toList() + dedupedCuts.map { it.episodeNumber } + analyzedAnchors.map { it.episodeNumber })
            .distinct()
            .sorted()

        // 3. Jika ada trek musik MP3, bangun grid batas waktu NYATA tepat pada beat & drop lagu!
        if (safeTarget != null && dedupedCuts.isNotEmpty() && audioBeatInfo != null) {
            val trimStart = audioTrimStartSec.coerceIn(0.0, audioBeatInfo.durationSec)
            val trimEnd = audioTrimEndSec.takeIf { it > trimStart + 2.0 }
                ?.coerceAtMost(audioBeatInfo.durationSec) ?: audioBeatInfo.durationSec
            val effectiveTarget = safeTarget.coerceAtMost((trimEnd - trimStart).coerceAtLeast(5.0))

            val boundaries = buildBeatAlignedBoundaries(
                beatInfo = audioBeatInfo,
                trimStartSec = trimStart,
                targetDurationSec = effectiveTarget,
                stylePreset = stylePreset
            )
            val targetCutCount = (boundaries.size - 1).coerceAtLeast(1)

            // Siapkan urutan unik cut yang sudah lolos sanitasi
            val alignedCuts = ArrayList<AmvCut>(targetCutCount)
            val alignedUsedByEp = HashMap<Int, MutableList<Pair<Double, Double>>>()

            // Kumpulkan pool anchor bebas OP/ED yang belum dipakai untuk menambal bila jumlah beat > jumlah cut AI
            val anchorPool = analyzedAnchors
                .filter { a ->
                    val epMaxCheck = episodeDurationsSec[a.episodeNumber]?.takeIf { it > 0.5 } ?: defaultMax
                    val sw = skipWindowFor(a.episodeNumber, epMaxCheck)
                    sw == null || !sw.overlapsOpOrEd(a.startSec, a.endSec)
                }
                .toMutableList()
            val usedAlignedAnchorIds = HashSet<Int>()

            for (i in 0 until targetCutCount) {
                val bStart = boundaries[i].timeSec
                val bEnd = boundaries[i + 1].timeSec
                val dur = (bEnd - bStart).coerceAtLeast(0.4)
                val progressRatio = (bStart / effectiveTarget).coerceIn(0.0, 1.0)
                val beatType = boundaries[i + 1].type
                val section = sectionForBeat(progressRatio, beatType, stylePreset)

                val candidate = dedupedCuts.getOrNull(i)
                val epNum = candidate?.episodeNumber
                    ?: epsPool.getOrNull(i % epsPool.size.coerceAtLeast(1))
                    ?: 1
                val epMax = episodeDurationsSec[epNum]?.takeIf { it > 0.5 } ?: defaultMax ?: 1400.0
                val skipWin = skipWindowFor(epNum, epMax)
                val excluded = skipWin?.excludedRanges().orEmpty()
                val occ = alignedUsedByEp.getOrPut(epNum) { ArrayList() }

                var cStart: Double
                var cEnd: Double
                var finalEp = epNum
                var finalAction = candidate?.visualAction

                if (candidate != null &&
                    !(skipWin != null && skipWin.overlapsOpOrEd(candidate.startSec, (candidate.startSec + dur).coerceAtMost(epMax))) &&
                    candidate.startSec + dur <= epMax &&
                    !hasOverlap(occ, candidate.startSec, candidate.startSec + dur, MIN_SCENE_SEPARATION_SEC)
                ) {
                    cStart = candidate.startSec
                    cEnd = candidate.startSec + dur
                } else {
                    val freeAnchor = anchorPool.firstOrNull { a ->
                        a.anchorId !in usedAlignedAnchorIds &&
                            (a.endSec - a.startSec) >= dur &&
                            !hasOverlap(alignedUsedByEp[a.episodeNumber].orEmpty(), a.startSec, a.startSec + dur, MIN_SCENE_SEPARATION_SEC)
                    }
                    if (freeAnchor != null) {
                        usedAlignedAnchorIds.add(freeAnchor.anchorId)
                        finalEp = freeAnchor.episodeNumber
                        val aMax = episodeDurationsSec[finalEp]?.takeIf { it > 0.5 } ?: defaultMax ?: 1400.0
                        cStart = freeAnchor.startSec.coerceAtMost((aMax - dur).coerceAtLeast(0.0))
                        cEnd = cStart + dur
                    } else {
                        val hintStart = if (candidate != null) {
                            candidate.startSec
                        } else {
                            // Sebar merata di badan aman episode agar tidak mengumpul di satu area
                            val safeLow = excluded.firstOrNull { it.first <= 10.0 }?.second ?: (epMax * 0.17)
                            val safeHigh = excluded.lastOrNull { it.second >= epMax - 10.0 }?.first ?: (epMax * 0.84)
                            val usableSpan = (safeHigh - safeLow - dur).coerceAtLeast(10.0)
                            safeLow + (usableSpan * ((i * 0.61803398875) % 1.0))
                        }
                        val slot = findSeparatedFreeSlot(
                            occupied = occ,
                            excluded = excluded,
                            desiredStart = hintStart.coerceIn(0.0, (epMax - dur).coerceAtLeast(0.0)),
                            duration = dur,
                            maxDur = epMax
                        ) ?: epsPool.firstNotNullOfOrNull { altEp ->
                            val aMax = episodeDurationsSec[altEp]?.takeIf { it > 0.5 } ?: defaultMax ?: 1400.0
                            val aSw = skipWindowFor(altEp, aMax)
                            val aEx = aSw?.excludedRanges().orEmpty()
                            val aOcc = alignedUsedByEp.getOrPut(altEp) { ArrayList() }
                            val found = findSeparatedFreeSlot(aOcc, aEx, aMax * 0.22, dur, aMax)
                            if (found != null) {
                                finalEp = altEp
                                found
                            } else null
                        } ?: continue
                        cStart = slot.first
                        cEnd = slot.second
                        if (finalAction.isNullOrBlank()) {
                            finalAction = "Adegan unik Ep $finalEp sinkron $beatType (${stylePreset.label})"
                        }
                    }
                }

                alignedUsedByEp.getOrPut(finalEp) { ArrayList() }.add(cStart to cEnd)
                val baseSpeed = when (section) {
                    "drop", "climax" -> stylePreset.speedMax
                    "outro", "hook" -> stylePreset.speedMin
                    else -> (stylePreset.speedMin + stylePreset.speedMax) * 0.5
                }
                val transition = when {
                    beatType == "drop" && "flash_white" in stylePreset.preferredTransitions -> "flash_white"
                    beatType == "drop" && "zoom_punch" in stylePreset.preferredTransitions -> "zoom_punch"
                    else -> stylePreset.preferredTransitions[i % stylePreset.preferredTransitions.size]
                }
                alignedCuts.add(
                    (candidate ?: buildFillerCut(i + 1, finalEp, cStart, cEnd, progressRatio, stylePreset)).copy(
                        index = alignedCuts.size + 1,
                        episodeNumber = finalEp,
                        sourceLabel = "Ep $finalEp",
                        section = section,
                        startSec = round3(cStart),
                        endSec = round3(cStart + dur),
                        // Kunci persis ke jarak batas ketukan agar nol drift kumulatif dari awal sampai akhir lagu
                        durationSec = round3(dur),
                        beatSyncType = beatType,
                        motionIntensity = when (section) {
                            "drop", "climax" -> maxOf(stylePreset.motionFloor + 1, 8).coerceAtMost(10)
                            "buildup" -> maxOf(stylePreset.motionFloor, 5).coerceAtMost(9)
                            else -> stylePreset.motionFloor.coerceIn(2, 6)
                        },
                        transition = transition,
                        speedFactor = round2(baseSpeed.coerceIn(0.4, 2.5)),
                        visualAction = finalAction?.takeIf { it.isNotBlank() }
                            ?: "Adegan Ep $finalEp sinkron $beatType · ${stylePreset.label}"
                    )
                )
            }

            if (alignedCuts.isNotEmpty()) {
                val ordered = reorderVisualSourcesChronologically(
                    cuts = alignedCuts,
                    episodeDurationsSec = episodeDurationsSec,
                    defaultMax = defaultMax,
                    skipWindowFor = ::skipWindowFor
                )
                return raw.copy(
                    bpm = audioBeatInfo.estimatedBpm.coerceIn(60, 220),
                    musicMood = stylePreset.moodTag,
                    targetDurationSec = round3(ordered.sumOf { it.durationSec }),
                    totalCuts = ordered.size,
                    cuts = ordered
                )
            }
        }

        // 4. Jalur tanpa audio lokal: tetap pastikan total durasi EDL sesuai targetDurationSec & gaya editing!
        if (safeTarget != null && dedupedCuts.isNotEmpty()) {
            var totalDur = dedupedCuts.sumOf { it.durationSec }

            // 4a. Tambah dari anchor yang belum terpakai & terpisah minimal 12 detik
            val unusedAnchors = analyzedAnchors.filter { it.anchorId !in usedAnchorIds }
            for (anchor in unusedAnchors) {
                if (totalDur >= safeTarget - 0.5) break
                val remaining = safeTarget - totalDur
                val epMax = episodeDurationsSec[anchor.episodeNumber]?.takeIf { it > 0.5 } ?: defaultMax
                val skipWin = skipWindowFor(anchor.episodeNumber, epMax)
                val occ = usedRangesByEp.getOrPut(anchor.episodeNumber) { ArrayList() }
                if (skipWin != null && skipWin.overlapsOpOrEd(anchor.startSec, anchor.endSec)) continue
                if (hasOverlap(occ, anchor.startSec, anchor.endSec, MIN_SCENE_SEPARATION_SEC)) continue
                val span = (anchor.endSec - anchor.startSec).coerceAtLeast(0.4)
                val addLen = remaining.coerceIn(0.4, span.coerceAtMost(stylePreset.maxCutSec))
                val cStart = anchor.startSec
                val cEnd = (cStart + addLen).coerceAtMost(anchor.endSec)
                occ.add(cStart to cEnd)
                usedAnchorIds.add(anchor.anchorId)
                dedupedCuts.add(
                    buildFillerCut(
                        index = dedupedCuts.size + 1,
                        epNum = anchor.episodeNumber,
                        startSec = cStart,
                        endSec = cEnd,
                        progressRatio = (totalDur / safeTarget).coerceIn(0.0, 1.0),
                        stylePreset = stylePreset
                    )
                )
                totalDur += (cEnd - cStart)
            }

            // 4b. Jika masih kurang dari target, isi dari area aman bebas OP/ED dengan sebaran acak-emas (tanpa duplikasi)
            var guard = 0
            while (totalDur < safeTarget - 0.5 && epsPool.isNotEmpty() && guard < 160) {
                val epNum = epsPool[guard % epsPool.size]
                guard++
                val epMax = episodeDurationsSec[epNum]?.takeIf { it > 5.0 } ?: defaultMax ?: 1400.0
                val skipWin = skipWindowFor(epNum, epMax)
                val excluded = skipWin?.excludedRanges().orEmpty()
                val remaining = safeTarget - totalDur
                val desiredLen = remaining.coerceIn(
                    stylePreset.minCutSec.coerceAtLeast(0.45),
                    stylePreset.maxCutSec.coerceAtLeast(1.2)
                )
                val safeLow = excluded.firstOrNull { it.first <= 10.0 }?.second ?: (epMax * 0.17)
                val safeHigh = excluded.lastOrNull { it.second >= epMax - 10.0 }?.first ?: (epMax * 0.84)
                val usableSpan = (safeHigh - safeLow - desiredLen).coerceAtLeast(10.0)
                val startHint = safeLow + (usableSpan * ((guard * 0.61803398875) % 1.0))
                val occ = usedRangesByEp.getOrPut(epNum) { ArrayList() }
                val slot = findSeparatedFreeSlot(
                    occupied = occ,
                    excluded = excluded,
                    desiredStart = startHint.coerceIn(0.0, (epMax - desiredLen).coerceAtLeast(0.0)),
                    duration = desiredLen,
                    maxDur = epMax
                ) ?: continue
                occ.add(slot)
                dedupedCuts.add(
                    buildFillerCut(
                        index = dedupedCuts.size + 1,
                        epNum = epNum,
                        startSec = slot.first,
                        endSec = slot.second,
                        progressRatio = (totalDur / safeTarget).coerceIn(0.0, 1.0),
                        stylePreset = stylePreset
                    )
                )
                totalDur += (slot.second - slot.first)
            }

            // 4c. Jika sedikit berlebih (> target + 2s), pangkas dari belakang agar pas
            while (dedupedCuts.size > 1 && dedupedCuts.sumOf { it.durationSec } > safeTarget + 2.0) {
                val overflow = dedupedCuts.sumOf { it.durationSec } - safeTarget
                val last = dedupedCuts.last()
                if (last.durationSec - overflow >= 0.6) {
                    val newDur = round2(last.durationSec - overflow)
                    dedupedCuts[dedupedCuts.lastIndex] = last.copy(
                        endSec = round2(last.startSec + newDur),
                        durationSec = newDur
                    )
                    break
                } else {
                    dedupedCuts.removeAt(dedupedCuts.lastIndex)
                }
            }
        }

        val ordered = reorderVisualSourcesChronologically(
            cuts = dedupedCuts,
            episodeDurationsSec = episodeDurationsSec,
            defaultMax = defaultMax,
            skipWindowFor = ::skipWindowFor
        )
        return raw.copy(
            bpm = raw.bpm.coerceIn(60, 220),
            musicMood = stylePreset.moodTag,
            targetDurationSec = safeTarget ?: round3(ordered.sumOf { it.durationSec }),
            totalCuts = ordered.size,
            cuts = ordered
        )
    }

    /**
     * Mengurutkan sumber klip visual secara kronologis ketat:
     * episode kecil -> episode besar, dan di dalam episode yang sama timestamp selalu maju.
     * Durasi/ketukan beat/arc tiap slot putar tetap dipertahankan persis agar sinkronisasi musik tidak bergeser!
     */
    private fun reorderVisualSourcesChronologically(
        cuts: List<AmvCut>,
        episodeDurationsSec: Map<Int, Double>,
        defaultMax: Double?,
        skipWindowFor: (Int, Double?) -> EpisodeSkipWindow?
    ): List<AmvCut> {
        if (cuts.size <= 1) return cuts.mapIndexed { i, c -> c.copy(index = i + 1) }

        val sortedSources = cuts.sortedWith(
            compareBy<AmvCut>({ it.episodeNumber }, { it.startSec })
        )
        var lastEp = -1
        var lastEndSec = -1.0

        return cuts.mapIndexed { i, timingSlot ->
            val src = sortedSources[i]
            val minLen = if (timingSlot.isRapidFlashCut) 0.18 else 0.4
            val dur = timingSlot.durationSec.coerceAtLeast(minLen)
            val epNum = src.episodeNumber
            val epMax = episodeDurationsSec[epNum]?.takeIf { it > 0.5 } ?: defaultMax
            var start = src.startSec.coerceAtLeast(0.0)

            // Di dalam episode yang sama, pastikan cut berikutnya tidak pernah mundur atau menimpa cut sebelumnya
            if (epNum == lastEp && start < lastEndSec + 0.1) {
                start = lastEndSec + 0.25
            }
            if (epMax != null && start + dur > epMax) {
                start = (epMax - dur).coerceAtLeast(if (epNum == lastEp) lastEndSec else 0.0)
            }
            val end = if (epMax != null) (start + dur).coerceAtMost(epMax) else (start + dur)
            val skipWin = skipWindowFor(epNum, epMax)
            if (skipWin != null && skipWin.overlapsOpOrEd(start, end)) {
                val safeFloor = if (epNum == lastEp) lastEndSec + 0.25 else start
                val safeSlot = findSeparatedFreeSlot(
                    occupied = if (epNum == lastEp) listOf(0.0 to lastEndSec) else emptyList(),
                    excluded = skipWin.excludedRanges(),
                    desiredStart = safeFloor,
                    duration = dur,
                    maxDur = epMax
                )
                if (safeSlot != null) {
                    start = safeSlot.first
                }
            }
            val finalEnd = start + dur
            lastEp = epNum
            lastEndSec = finalEnd

            timingSlot.copy(
                index = i + 1,
                episodeNumber = epNum,
                sourceLabel = src.sourceLabel.ifBlank { "Ep $epNum" },
                startSec = round3(start),
                endSec = round3(finalEnd),
                durationSec = round3(dur),
                cameraAngle = src.cameraAngle,
                emotionalTone = src.emotionalTone,
                visualAction = src.visualAction,
                cropFocus = src.cropFocus,
                effects = src.effects
            )
        }
    }

    private data class BeatBoundary(val timeSec: Double, val type: String)

    /**
     * Membangun daftar timestamp pergantian adegan (mulai 0.0 s/d targetDurationSec)
     * yang terkunci tepat pada ketukan beat/drop NYATA dari trek musik yang diunggah.
     */
    private fun buildBeatAlignedBoundaries(
        beatInfo: AmvAudioBeatInfo,
        trimStartSec: Double,
        targetDurationSec: Double,
        stylePreset: AmvStylePreset
    ): List<BeatBoundary> {
        val trimEndSec = trimStartSec + targetDurationSec
        val dropsRel = beatInfo.dropTimestampsSec
            .filter { it in (trimStartSec + 0.4)..(trimEndSec - 0.4) }
            .map { round2(it - trimStartSec) }
            .sorted()

        val rawBeatsRel = beatInfo.strongBeatsSec
            .filter { it in (trimStartSec + 0.25)..(trimEndSec - 0.25) }
            .map { round2(it - trimStartSec) }
            .sorted()

        val beatStepSec = (60.0 / beatInfo.estimatedBpm.coerceIn(70, 185))
        // Bangun kandidat beat tergabung: gunakan beat nyata + tambal celah > 1.8x grid BPM
        val mergedBeats = ArrayList<Double>()
        if (rawBeatsRel.isNotEmpty()) {
            mergedBeats.addAll(rawBeatsRel)
        } else {
            var t = beatStepSec
            while (t < targetDurationSec - 0.3) {
                mergedBeats.add(round2(t))
                t += beatStepSec
            }
        }
        // Tambahkan beat sintetis BPM di celah panjang bila trek sempat pelan/sunyi
        val denseGrid = ArrayList<Double>()
        var prev = 0.0
        for (b in mergedBeats) {
            while (b - prev > beatStepSec * 2.2) {
                prev += beatStepSec
                if (prev < b - 0.25) denseGrid.add(round2(prev))
            }
            denseGrid.add(b)
            prev = b
        }
        while (targetDurationSec - prev > beatStepSec * 1.8) {
            prev += beatStepSec
            if (prev < targetDurationSec - 0.35) denseGrid.add(round2(prev))
        }

        val out = ArrayList<BeatBoundary>()
        out.add(BeatBoundary(0.0, "downbeat"))
        var cursor = 0.0

        while (cursor < targetDurationSec - stylePreset.minCutSec) {
            val remaining = targetDurationSec - cursor
            if (remaining <= stylePreset.maxCutSec * 1.05 && dropsRel.none { it in (cursor + stylePreset.minCutSec)..(targetDurationSec - stylePreset.minCutSec) }) {
                break
            }
            val progress = (cursor / targetDurationSec).coerceIn(0.0, 1.0)
            val nearDrop = dropsRel.any { kotlin.math.abs(it - cursor) <= 4.0 }
            val desiredDur = when (stylePreset) {
                AmvStylePreset.TRAILER -> when {
                    progress < 0.22 -> 3.6
                    progress < 0.55 -> 2.0
                    progress < 0.85 -> 1.1
                    else -> 2.8
                }
                else -> {
                    val beatsCount = if (nearDrop || progress in 0.45..0.82) {
                        stylePreset.beatsPerCutDrop
                    } else {
                        stylePreset.beatsPerCutNormal
                    }
                    (beatStepSec * beatsCount).coerceIn(stylePreset.minCutSec, stylePreset.maxCutSec)
                }
            }

            // Wajib berhenti tepat pada DROP jika drop berada dalam jendela yang diizinkan
            val forcedDrop = dropsRel.firstOrNull { d ->
                d >= cursor + stylePreset.minCutSec && d <= cursor + desiredDur + 1.2 && d <= targetDurationSec - 0.4
            }
            val nextTimeAndType: Pair<Double, String> = if (forcedDrop != null) {
                forcedDrop to "drop"
            } else {
                val targetT = (cursor + desiredDur).coerceAtMost(targetDurationSec - 0.4)
                val snappedBeat = denseGrid
                    .filter { it >= cursor + stylePreset.minCutSec && it <= minOf(cursor + stylePreset.maxCutSec + 0.6, targetDurationSec - 0.4) }
                    .minByOrNull { kotlin.math.abs(it - targetT) }
                if (snappedBeat != null) {
                    val type = if (dropsRel.any { kotlin.math.abs(it - snappedBeat) <= 0.35 }) "drop"
                    else if (rawBeatsRel.any { kotlin.math.abs(it - snappedBeat) <= 0.25 }) "snare"
                    else "downbeat"
                    snappedBeat to type
                } else {
                    round2(targetT) to "downbeat"
                }
            }

            if (nextTimeAndType.first <= cursor + 0.35) break
            out.add(BeatBoundary(round2(nextTimeAndType.first), nextTimeAndType.second))
            cursor = nextTimeAndType.first
        }

        out.add(BeatBoundary(round2(targetDurationSec), "atmosphere"))
        return out
    }

    private fun sectionForBeat(progressRatio: Double, beatType: String, stylePreset: AmvStylePreset): String = when {
        progressRatio < 0.14 -> "hook"
        progressRatio > 0.88 -> "outro"
        beatType == "drop" -> if (progressRatio > 0.62) "climax" else "drop"
        stylePreset == AmvStylePreset.PHONK_FAST && progressRatio in 0.28..0.85 -> if (progressRatio > 0.65) "climax" else "drop"
        progressRatio < 0.40 -> "buildup"
        progressRatio < 0.72 -> "drop"
        else -> "climax"
    }

    private fun buildFillerCut(
        index: Int,
        epNum: Int,
        startSec: Double,
        endSec: Double,
        progressRatio: Double,
        stylePreset: AmvStylePreset
    ): AmvCut {
        val section = when {
            progressRatio < 0.15 -> "hook"
            progressRatio < 0.40 -> "buildup"
            progressRatio < 0.70 -> "drop"
            progressRatio < 0.88 -> "climax"
            else -> "outro"
        }
        val intensity = when (section) {
            "drop", "climax" -> maxOf(stylePreset.motionFloor + 1, 7).coerceAtMost(10)
            "buildup" -> stylePreset.motionFloor.coerceIn(3, 8)
            else -> (stylePreset.motionFloor - 1).coerceIn(2, 6)
        }
        val transition = stylePreset.preferredTransitions[index % stylePreset.preferredTransitions.size]
        val speed = if (section == "drop" || section == "climax") stylePreset.speedMax else stylePreset.speedMin
        return AmvCut(
            index = index,
            section = section,
            sourceLabel = "Ep $epNum",
            episodeNumber = epNum,
            startSec = round2(startSec),
            endSec = round2(endSec),
            durationSec = round2((endSec - startSec).coerceAtLeast(0.4)),
            beatSyncType = if (section == "drop" || section == "climax") "drop" else "downbeat",
            motionIntensity = intensity,
            cameraAngle = when {
                stylePreset == AmvStylePreset.EMOTIONAL -> "close_up"
                stylePreset == AmvStylePreset.AESTHETIC_CHILL -> "wide_pan"
                section == "drop" || section == "climax" -> "dynamic_shot"
                else -> "medium_shot"
            },
            emotionalTone = if (stylePreset == AmvStylePreset.EMOTIONAL || section == "outro") "calm" else "intense",
            visualAction = "Adegan unik Ep $epNum (${stylePreset.label}, bebas OP/ED)",
            cropFocus = "center",
            transition = transition,
            speedFactor = round2(speed.coerceIn(0.4, 2.5))
        )
    }

    private fun hasOverlap(
        occupied: List<Pair<Double, Double>>,
        start: Double,
        end: Double,
        minSeparationSec: Double = 0.05
    ): Boolean {
        return occupied.any { (os, oe) ->
            start < (oe + minSeparationSec) && end > (os - minSeparationSec)
        }
    }

    private fun findSeparatedFreeSlot(
        occupied: List<Pair<Double, Double>>,
        excluded: List<Pair<Double, Double>>,
        desiredStart: Double,
        duration: Double,
        maxDur: Double?
    ): Pair<Double, Double>? {
        val separations = listOf(MIN_SCENE_SEPARATION_SEC, 4.0, 1.0)
        for (sep in separations) {
            val paddedOccupied = occupied.map { (s, e) -> (s - sep).coerceAtLeast(0.0) to (e + sep) }
            val blocked = paddedOccupied + excluded
            findNextFreeSlot(blocked, desiredStart, duration, maxDur)?.let { return it }
            findNextFreeSlot(blocked, 0.0, duration, maxDur)?.let { return it }
        }
        return null
    }

    private fun findNextFreeSlot(
        occupied: List<Pair<Double, Double>>,
        desiredStart: Double,
        duration: Double,
        maxDur: Double?
    ): Pair<Double, Double>? {
        val sorted = occupied.sortedBy { it.first }
        var candidate = desiredStart.coerceAtLeast(0.0)
        val limit = maxDur ?: (desiredStart + 300.0)
        for ((os, oe) in sorted) {
            if (candidate + duration <= os - 0.1) {
                return candidate to (candidate + duration)
            }
            if (candidate < oe + 0.5) {
                candidate = oe + 0.5
            }
        }
        return if (candidate + duration <= limit) {
            candidate to (candidate + duration)
        } else {
            null
        }
    }

    private fun round2(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
    private fun round3(value: Double): Double = kotlin.math.round(value * 1000.0) / 1000.0
}
