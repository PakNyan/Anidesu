package id.shisen.app.util

import id.shisen.app.data.model.Anime
import java.util.Locale
import kotlin.math.abs

data class WatchedTasteProfile(
    val topGenres: List<String> = emptyList(),
    val genreWeights: Map<String, Double> = emptyMap(),
    val targetYear: Int = 0,
    val watchedSlugs: Set<String> = emptySet(),
    val watchedIds: Set<Int> = emptySet()
)

object AnimeRecommender {
    fun buildProfile(
        history: List<Anime>,
        knownCatalog: List<Anime> = emptyList()
    ): WatchedTasteProfile {
        if (history.isEmpty()) return WatchedTasteProfile()
        val bySlug = knownCatalog.filter { it.slug.isNotBlank() }.associateBy { it.slug }
        val byId = knownCatalog.filter { it.anilistId > 0 }.associateBy { it.anilistId }

        val genreScores = LinkedHashMap<String, Double>()
        val yearSamples = ArrayList<Pair<Int, Double>>()
        val watchedSlugs = LinkedHashSet<String>()
        val watchedIds = LinkedHashSet<Int>()

        history.forEachIndexed { idx, raw ->
            if (raw.slug.isNotBlank()) watchedSlugs.add(raw.slug)
            val aid = raw.anilistId.takeIf { it > 0 } ?: raw.slug.substringAfterLast('-').toIntOrNull() ?: 0
            if (aid > 0) watchedIds.add(aid)

            val enriched = bySlug[raw.slug] ?: byId[aid]
            val genres = raw.genres.ifEmpty { enriched?.genres.orEmpty() }
            val year = raw.seasonYear.takeIf { it > 0 } ?: enriched?.seasonYear ?: 0

            val recencyWeight = 1.0 + 0.6 / (idx + 1)
            genres.forEach { g ->
                val clean = g.trim()
                if (clean.isNotBlank()) {
                    genreScores[clean] = (genreScores[clean] ?: 0.0) + recencyWeight
                }
            }
            if (year > 1950) {
                yearSamples.add(year to recencyWeight)
            }
        }

        val sortedGenres = genreScores.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)

        val totalYearWeight = yearSamples.sumOf { it.second }
        val targetYear = if (totalYearWeight > 0.0) {
            (yearSamples.sumOf { it.first * it.second } / totalYearWeight).toInt()
        } else 0

        return WatchedTasteProfile(
            topGenres = sortedGenres,
            genreWeights = genreScores,
            targetYear = targetYear,
            watchedSlugs = watchedSlugs,
            watchedIds = watchedIds
        )
    }

    fun rankRecommendations(
        candidates: List<Anime>,
        profile: WatchedTasteProfile,
        safeMode: Boolean,
        limit: Int = 8
    ): List<Anime> {
        if (candidates.isEmpty()) return emptyList()
        val deduped = candidates.distinctBy { it.anilistId.takeIf { id -> id > 0 } ?: it.slug }
            .filter { cand ->
                val notWatched = cand.slug !in profile.watchedSlugs &&
                    (cand.anilistId <= 0 || cand.anilistId !in profile.watchedIds)
                val safeOk = !safeMode || (!cand.isAdult && cand.genres.none { it.equals("Hentai", true) || it.equals("Ecchi", true) })
                notWatched && safeOk
            }

        if (profile.topGenres.isEmpty() && profile.targetYear <= 0) {
            return deduped.sortedByDescending { it.score }.take(limit)
        }

        val topGenreLower = profile.genreWeights.entries.associate { it.key.lowercase(Locale.US) to it.value }

        return deduped.sortedByDescending { cand ->
            val genreAffinity = cand.genres.sumOf { g ->
                topGenreLower[g.trim().lowercase(Locale.US)] ?: 0.0
            } * 4.0

            val yearBonus = if (profile.targetYear > 0 && cand.seasonYear > 0) {
                val diff = abs(cand.seasonYear - profile.targetYear)
                when {
                    diff <= 1 -> 5.0
                    diff <= 3 -> 3.8
                    diff <= 6 -> 2.2
                    diff <= 10 -> 1.0
                    else -> 0.0
                }
            } else 0.0

            val scoreBonus = cand.score * 0.35
            genreAffinity + yearBonus + scoreBonus
        }.take(limit)
    }
}
