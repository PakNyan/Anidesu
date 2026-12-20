package id.shisen.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class Anime(
    var id: Int = 0,
    var anilistId: Int = 0,
    var idMal: Int = 0,
    var slug: String = "",
    var title: String = "",
    var romajiTitle: String = "",
    var englishTitle: String = "",
    var nativeTitle: String = "",
    var synonyms: List<String> = emptyList(),
    var poster: String = "",
    var bannerImage: String = "",
    var trailerThumbnail: String = "",
    var score: Double = 0.0,
    var format: String = "TV",
    var status: String = "",
    var synopsis: String = "",
    var epsCounter: String = "-",
    var totalEpisodes: Int = 0,
    var nextAiringEpisode: Int = 0,
    var nextAiringAt: Long = 0L,
    var genres: List<String> = emptyList(),
    var studio: String = "",
    var season: String = "",
    var seasonYear: Int = 0,
    var duration: Int = 24,
    var source: String = "",
    var countryOfOrigin: String = "JP",
    var isAdult: Boolean = false,
    var lastPlayedEp: Int = 0,
    var lastPlayedProgressMs: Long = 0L,
    var isFavorite: Boolean = false,
    var relationType: String = "",
    var relations: List<Anime> = emptyList(),
    var airingScheduleTime: String = "",
    var hasUnairedGap: Boolean = false,
    var sourceUrl: String = "",
    var streamingEpisodesCount: Int = 0
) {
    fun bestCoverOrBanner(): String {
        val raw = bannerImage.ifBlank { trailerThumbnail.ifBlank { poster } }
        return if (raw.contains("ytimg.com/vi/", ignoreCase = true)) {
            raw.replace("/hqdefault.jpg", "/mqdefault.jpg")
                .replace("/sddefault.jpg", "/mqdefault.jpg")
        } else {
            raw
        }
    }

    fun displayTitle(): String =
        romajiTitle.ifBlank { title.ifBlank { nativeTitle.ifBlank { englishTitle.ifBlank { slug } } } }

    fun allSearchTitles(): List<String> = buildList {
        if (title.isNotBlank()) add(title)
        if (romajiTitle.isNotBlank() && romajiTitle !in this) add(romajiTitle)
        if (englishTitle.isNotBlank() && englishTitle !in this) add(englishTitle)
        synonyms.forEach { if (it.isNotBlank() && it !in this) add(it) }
    }

    fun inferReleasedEpisodeCount(): Int {
        if (format.equals("MOVIE", ignoreCase = true)) {
            return 1
        }
        if (status.equals("RELEASING", ignoreCase = true)) {
            if (nextAiringEpisode > 1) return nextAiringEpisode - 1
            if (streamingEpisodesCount > 0) return streamingEpisodesCount
        }
        if (totalEpisodes > 0 && !status.equals("RELEASING", ignoreCase = true)) return totalEpisodes
        if (streamingEpisodesCount > 0) return streamingEpisodesCount
        val parsed = Regex("\\d+").find(epsCounter)?.value?.toIntOrNull() ?: 0
        if (parsed > 0) return parsed
        return if (totalEpisodes > 0) totalEpisodes else 0
    }
}

@Serializable
data class Episode(
    val number: Int,
    val title: String = "Episode $number",
    val slug: String = "",
    val sourceUrl: String = "",
    val thumbnail: String = "",
    val isFiller: Boolean = false,
    val isWatched: Boolean = false,
    val progressMs: Long = 0L,
    val durationMs: Long = 0L
)

@Serializable
data class SubtitleTrack(
    val url: String = "",
    val lang: String = "",
    val label: String = "",
    val isDefault: Boolean = false
) {
    fun isIndonesian(): Boolean {
        val low = "$lang $label".lowercase()
        return low.contains("indones") || low == "id" || low == "ind" || low.contains("(id)")
    }

    fun isEnglish(): Boolean {
        val low = "$lang $label".lowercase()
        return low.contains("english") || low == "en" || low == "eng" || low.contains("(en)")
    }

    companion object {
        fun findFullIndonesianTrack(tracks: List<SubtitleTrack>): SubtitleTrack? {
            return tracks.firstOrNull { t ->
                t.url.isNotBlank() && t.isIndonesian() && !t.label.lowercase().contains("signs")
            }
        }

        fun findEnglishTrack(tracks: List<SubtitleTrack>): SubtitleTrack? {
            return tracks.firstOrNull { t ->
                t.url.isNotBlank() && t.isEnglish() && !t.label.lowercase().contains("signs")
            } ?: tracks.firstOrNull { it.url.isNotBlank() && it.isEnglish() }
        }
    }
}

data class StreamServerOption(
    val name: String,
    val url: String,
    val quality: String = "HD",
    val category: String = "sub",
    val headers: Map<String, String> = emptyMap(),
    val isHls: Boolean = true,
    val isWebEmbed: Boolean = false
) {
    fun isHardsubOption(): Boolean {
        val nameLow = name.lowercase()
        val urlLow = url.lowercase()
        if (nameLow.contains("softsub")) return false
        return category.equals("id", ignoreCase = true) ||
            nameLow.contains("hardsub") ||
            nameLow.contains("otakudesu") ||
            nameLow.contains("samehadaku") ||
            nameLow.contains("anime-indo") ||
            nameLow.contains("kuramanime") ||
            nameLow.contains("oploverz") ||
            nameLow.contains("anoboy") ||
            nameLow.contains("nontonanimeid") ||
            nameLow.contains("animekompi") ||
            nameLow.contains("winbu") ||
            nameLow.contains("putarin") ||
            nameLow.contains("puterin") ||
            urlLow.contains("putarin") ||
            urlLow.contains("puterin") ||
            urlLow.contains("samehadaku") ||
            urlLow.contains("otakudesu") ||
            urlLow.contains("anime-indo") ||
            urlLow.contains("kuramanime") ||
            urlLow.contains("oploverz") ||
            urlLow.contains("anoboy") ||
            urlLow.contains("nontonanimeid") ||
            urlLow.contains("animekompi") ||
            urlLow.contains("winbu")
    }
}

data class StreamSource(
    val url: String,
    val isHls: Boolean = true,
    val quality: String = "HD",
    val serverName: String = "Default",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val introStartSec: Double = -1.0,
    val introEndSec: Double = -1.0,
    val outroStartSec: Double = -1.0,
    val outroEndSec: Double = -1.0,
    val alternateServers: List<StreamServerOption> = emptyList(),
    val tierLabel: String = "",
    val isWebEmbed: Boolean = false
)

@Serializable
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    var text: String
)

data class SkipInterval(
    val type: String, // "op", "ed", "recap"
    val startSec: Double,
    val endSec: Double
)

data class SkipResult(
    val introStartSec: Double = -1.0,
    val introEndSec: Double = -1.0,
    val outroStartSec: Double = -1.0,
    val outroEndSec: Double = -1.0
)

data class RelationsResult(
    val seasons: List<Anime> = emptyList(),
    val movies: List<Anime> = emptyList(),
    val others: List<Anime> = emptyList(),
    val related: List<Anime> = emptyList()
)

data class CatalogResult(
    val items: List<Anime> = emptyList(),
    val hasNextPage: Boolean = false,
    val currentPage: Int = 1,
    val totalPages: Int = 1
)
