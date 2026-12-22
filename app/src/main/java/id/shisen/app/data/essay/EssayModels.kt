package id.shisen.app.data.essay

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Format target publikasi YouTube untuk paket esai cerita anime.
 */
@Serializable
enum class EssayYouTubeFormat(
    val apiValue: String,
    val label: String,
    val resolutionSpec: String,
    val safeZoneNote: String
) {
    LONG_FORM_16X9(
        apiValue = "long_form_16x9",
        label = "16:9 Long-Form",
        resolutionSpec = "1920x1080 / 30fps / H.264 + AAC-LC",
        safeZoneNote = "Sisakan 15–20 detik terakhir bersih untuk end-screen YouTube."
    ),
    SHORTS_9X16(
        apiValue = "shorts_9x16",
        label = "9:16 Shorts",
        resolutionSpec = "1080x1920 / 30fps / H.264 + AAC-LC",
        safeZoneNote = "Jaga teks & data di zona aman tengah (hindari UI atas, bawah, kanan)."
    )
}

/**
 * Konfigurasi input lengkap untuk pipeline esai cerita anime YouTube.
 */
data class EssayRequestConfig(
    val title: String,
    val episodeOrArc: String,
    val hlsManifestUrl: String = "",
    val opEdRanges: String = "auto_detected_aniskip",
    val copyrightAudioRanges: String = "",
    val watermarkCropRule: String = "verify_clean_or_crop=iw*0.92:ih*0.92:0:0",
    val targetDurationSec: Int = 3600,
    val voiceProfile: String = "calm analytical dynamic narrator",
    val youtubeFormat: EssayYouTubeFormat = EssayYouTubeFormat.LONG_FORM_16X9,
    val thumbnailStyle: String = "dark editorial high-contrast, woodcut accents, split data-hook",
    val synopsisHint: String = "",
    val episodeTitlesHint: String = ""
)

@Serializable
data class EssayPackage(
    @SerialName("title") val title: String = "",
    @SerialName("episode_or_arc") val episodeOrArc: String = "",
    @SerialName("youtube_format") val youtubeFormat: String = "long_form_16x9",
    @SerialName("audio_policy") val audioPolicy: String = "strip_original_audio_use_royalty_free_or_ambient",
    @SerialName("excluded_ranges") val excludedRanges: List<String> = emptyList(),
    @SerialName("segments") val segments: List<EssaySegment> = emptyList(),
    @SerialName("extraction_plan") val extractionPlan: List<EssayExtractionItem> = emptyList(),
    @SerialName("voiceover_tagged") val voiceoverTagged: String = "",
    @SerialName("voiceover_plain") val voiceoverPlain: String = "",
    @SerialName("pronunciation_notes") val pronunciationNotes: String = "",
    @SerialName("edit_events") val editEvents: List<EssayEditEvent> = emptyList(),
    @SerialName("ffmpeg_master_cmd") val ffmpegMasterCmd: String = "",
    @SerialName("seo_titles") val seoTitles: List<String> = emptyList(),
    @SerialName("thumbnails") val thumbnails: List<EssayThumbnailConcept> = emptyList(),
    @SerialName("chapters") val chapters: String = "",
    @SerialName("description_template") val descriptionTemplate: String = "",
    @SerialName("caption_notes") val captionNotes: String = "",
    @SerialName("qc_checklist") val qcChecklist: List<EssayQcItem> = emptyList()
)

@Serializable
data class EssaySegment(
    @SerialName("segment_id") val segmentId: String = "",
    @SerialName("start_ts") val startTs: String = "",
    @SerialName("end_ts") val endTs: String = "",
    @SerialName("narrative_role") val narrativeRole: String = "analysis",
    @SerialName("key_events") val keyEvents: String = "",
    @SerialName("analytical_takeaway") val analyticalTakeaway: String = "",
    @SerialName("suggested_data_overlay") val suggestedDataOverlay: String = ""
)

@Serializable
data class EssayMicroClip(
    @SerialName("start_ts") val startTs: String = "",
    @SerialName("duration_sec") val durationSec: Double = 2.5,
    @SerialName("reason") val reason: String = "",
    @SerialName("strip_audio") val stripAudio: Boolean = true
)

@Serializable
data class EssayExtractionItem(
    @SerialName("segment_id") val segmentId: String = "",
    @SerialName("primary_stills") val primaryStills: List<String> = emptyList(),
    @SerialName("optional_micro_clips") val optionalMicroClips: List<EssayMicroClip> = emptyList(),
    @SerialName("visual_treatment") val visualTreatment: String = "split_data_card",
    @SerialName("ffmpeg_still_cmd") val ffmpegStillCmd: String = "",
    @SerialName("ffmpeg_clip_cmd") val ffmpegClipCmd: String = ""
)

@Serializable
data class EssayEditEvent(
    @SerialName("timestamp_range") val timestampRange: String = "",
    @SerialName("layer_type") val layerType: String = "fg",
    @SerialName("asset_ref") val assetRef: String = "",
    @SerialName("motion_curve") val motionCurve: String = "",
    @SerialName("transition_in") val transitionIn: String = "",
    @SerialName("opacity_or_filter") val opacityOrFilter: String = "",
    @SerialName("audio_duck_db") val audioDuckDb: Int = -20
)

@Serializable
data class EssayThumbnailConcept(
    @SerialName("concept_name") val conceptName: String = "",
    @SerialName("overlay_text") val overlayText: String = "",
    @SerialName("framing_and_lighting") val framingAndLighting: String = "",
    @SerialName("safe_zone_note") val safeZoneNote: String = "",
    @SerialName("prompt_text_to_image") val promptTextToImage: String = "",
    @SerialName("prompt_img2img") val promptImg2Img: String = "",
    @SerialName("negative_prompt") val negativePrompt: String = ""
)

@Serializable
data class EssayQcItem(
    @SerialName("item") val item: String = "",
    @SerialName("status") val status: String = "WARN",
    @SerialName("note") val note: String = "",
    @SerialName("remediation") val remediation: String = ""
)
