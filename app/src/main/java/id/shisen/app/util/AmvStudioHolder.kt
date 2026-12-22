package id.shisen.app.util

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode

/**
 * Penampung sementara anime/film/episode yang dipilih saat membuka layar AMV Studio.
 */
object AmvStudioHolder {
    @Volatile
    var initialAnime: Anime? = null

    @Volatile
    var initialEpisodes: List<Episode> = emptyList()

    @Volatile
    var preselectedEpisodeNumbers: Set<Int> = emptySet()

    fun setSelection(
        anime: Anime?,
        episodes: List<Episode> = emptyList(),
        preselected: Set<Int> = emptySet()
    ) {
        initialAnime = anime
        initialEpisodes = episodes
        preselectedEpisodeNumbers = preselected
    }

    fun consumeSelection(): Triple<Anime?, List<Episode>, Set<Int>> {
        val result = Triple(initialAnime, initialEpisodes, preselectedEpisodeNumbers)
        initialAnime = null
        initialEpisodes = emptyList()
        preselectedEpisodeNumbers = emptySet()
        return result
    }
}
