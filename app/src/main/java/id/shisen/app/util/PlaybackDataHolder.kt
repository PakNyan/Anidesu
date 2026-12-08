package id.shisen.app.util

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamSource
import java.util.concurrent.ConcurrentHashMap

object PlaybackDataHolder {
    var currentAnime: Anime? = null
    var currentEpisode: Episode? = null
    var currentEpisodeList: List<Episode> = emptyList()
    var currentStreamSource: StreamSource? = null
    var currentDetailAnime: Anime? = null

    private val hiAnimeSlugs = ConcurrentHashMap<String, String>()
    private val aniChanIds = ConcurrentHashMap<String, String>()

    fun putHiAnimeSlug(animeSlug: String, hiSlug: String) {
        if (animeSlug.isNotBlank() && hiSlug.isNotBlank()) {
            hiAnimeSlugs[animeSlug] = hiSlug
        }
    }

    fun getHiAnimeSlug(animeSlug: String): String? = hiAnimeSlugs[animeSlug]

    fun putAniChanId(animeSlug: String, aniChanId: String) {
        if (animeSlug.isNotBlank() && aniChanId.isNotBlank()) {
            aniChanIds[animeSlug] = aniChanId
        }
    }

    fun getAniChanId(animeSlug: String): String? = aniChanIds[animeSlug]

    fun clearPlayback() {
        currentStreamSource = null
    }
}
