package id.shisen.app.util

import java.util.Locale

data class MatchCandidate(
    val primaryTitle: String,
    val alternateTitles: List<String> = emptyList(),
    val format: String = ""
)

object TitleMatcher {
    private val STOP_WORDS = setOf(
        "the", "a", "an", "of", "and", "to", "in", "no", "wa", "wo", "ga", "ni",
        "season", "part", "cour", "tv", "ova", "ona", "special", "movie",
        "animation", "hentai", "episode", "ep", "edition", "censored",
        "2nd", "3rd", "4th", "5th",
        "sub", "indo", "subtitle", "indonesia", "dub", "dubbed", "uncensored", "bluray", "bd", "batch"
    )

    private val SPINOFF_MARKERS = setOf(
        "explosion", "crimson", "movie", "ova", "special", "specials",
        "chibi", "mini", "gekijouban", "recap", "drama", "spin", "spinoff", "side", "gaiden",
        "bakuen", "kurenai", "legend", "densetsu", "prequel", "sequel", "alternative"
    )

    fun normalizeTitle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.lowercase(Locale.US)
            .replace(Regex("(?i)\\b(?:subtitle indonesia|sub indo|multi[- ]?sub|bluray|uncensored|batch)\\b"), " ")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun slugify(raw: String?): String {
        if (raw.isNullOrBlank()) return "anime"
        return raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "anime" }
    }

    fun extractSeasonNumber(title: String?): Int {
        if (title.isNullOrBlank()) return 1
        val lower = title.lowercase(Locale.US)
        Regex("\\b(?:season|cour|s)\\s*(\\d+)\\b").find(lower)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1
        }
        Regex("\\b(\\d+)(?:nd|rd|th)\\s+season\\b").find(lower)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1
        }
        if (Regex("\\biii\\b").containsMatchIn(lower) || lower.endsWith(" 3")) return 3
        if (Regex("\\bii\\b").containsMatchIn(lower) || lower.endsWith(" 2")) return 2
        if (Regex("\\biv\\b").containsMatchIn(lower) || lower.endsWith(" 4")) return 4
        return 1
    }

    fun tokenize(title: String?): Set<String> {
        val norm = normalizeTitle(title)
        if (norm.isEmpty()) return emptySet()
        return norm.split(' ')
            .asSequence()
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()
    }

    fun similarityScore(query: String?, candidate: String?): Double {
        val qNorm = normalizeTitle(query)
        val cNorm = normalizeTitle(candidate)
        if (qNorm.isEmpty() || cNorm.isEmpty()) return 0.0
        if (qNorm == cNorm) return 1.0

        val qTokens = tokenize(qNorm)
        val cTokens = tokenize(cNorm)
        if (qTokens.isEmpty() || cTokens.isEmpty()) {
            return if (minOf(qNorm.length, cNorm.length) >= 6 &&
                (cNorm.contains(qNorm) || qNorm.contains(cNorm))
            ) 0.55 else 0.0
        }

        val intersection = qTokens.intersect(cTokens).size
        if (intersection == 0) return 0.0

        val union = qTokens.union(cTokens).size
        var score = if (union > 0) intersection.toDouble() / union else 0.0

        val qSeason = extractSeasonNumber(query)
        val cSeason = extractSeasonNumber(candidate)
        val qMarkers = qTokens.intersect(SPINOFF_MARKERS)
        val cMarkers = cTokens.intersect(SPINOFF_MARKERS)

        if (qSeason != cSeason) {
            score *= 0.15
        } else if (qMarkers.isEmpty() && cMarkers.isNotEmpty()) {
            // Strictly reject spin-offs/movies/OVAs when searching for main TV series (e.g. Megumin Bakuen vs Konosuba)
            score *= 0.15
        } else if (qMarkers != cMarkers) {
            score *= 0.35
        } else if (minOf(qNorm.length, cNorm.length) >= 10 &&
            (cNorm.contains(qNorm) || qNorm.contains(cNorm)) &&
            kotlin.math.abs(qTokens.size - cTokens.size) <= 2
        ) {
            score = maxOf(score, 0.85)
        }
        return score
    }

    fun findBestMatchIndex(
        queries: List<String>,
        candidates: List<String>,
        minScore: Double = 0.50
    ): Int {
        val wrapped = candidates.map { MatchCandidate(primaryTitle = it) }
        return findBestAnimeMatchIndex(queries, targetFormat = "", candidates = wrapped, minScore = minScore)
    }

    fun findBestAnimeMatchIndex(
        queries: List<String>,
        targetFormat: String,
        candidates: List<MatchCandidate>,
        minScore: Double = 0.50
    ): Int {
        var bestIdx = -1
        var bestScore = 0.0
        val cleanTargetFmt = normalizeFormat(targetFormat)

        for (i in candidates.indices) {
            val cand = candidates[i]
            val allCandNames = buildList {
                if (cand.primaryTitle.isNotBlank()) add(cand.primaryTitle)
                cand.alternateTitles.forEach { if (it.isNotBlank() && it !in this) add(it) }
            }
            var maxTitleScore = 0.0
            for (candName in allCandNames) {
                for (q in queries) {
                    val sc = similarityScore(q, candName)
                    if (sc > maxTitleScore) maxTitleScore = sc
                }
            }
            if (maxTitleScore < minScore) continue

            val cleanCandFmt = normalizeFormat(cand.format)
            val formatFactor = when {
                cleanTargetFmt.isBlank() || cleanCandFmt.isBlank() -> 1.0
                cleanTargetFmt == cleanCandFmt -> 1.05
                cleanTargetFmt == "TV" && cleanCandFmt in setOf("MOVIE", "OVA", "SPECIAL") -> 0.55
                cleanTargetFmt == "MOVIE" && cleanCandFmt != "MOVIE" -> 0.55
                else -> 0.85
            }
            val finalScore = maxTitleScore * formatFactor
            if (finalScore >= minScore && finalScore > bestScore) {
                bestScore = finalScore
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun stripTrailingEpisodeSuffix(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .replace(Regex("(?i)\\s*[-:]?\\s*(?:the\\s+animation|animation|uncensored|censored)\\s*$"), "")
            .replace(Regex("(?i)\\s*(?:#|ep\\.?|episode)?\\s*\\d+\\s*$"), "")
            .trim()
    }

    fun buildCleanSearchQueries(titles: List<String>): List<String> = buildList {
        for (raw in titles) {
            val t = raw.trim()
            if (t.isBlank()) continue
            if (t !in this) add(t)
            val cleaned = t.replace(Regex("[^A-Za-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.length >= 3 && cleaned !in this) add(cleaned)
            val beforeSubtitle = t.substringBefore(':').substringBefore(" -").trim()
            if (beforeSubtitle.length >= 4 && beforeSubtitle !in this) add(beforeSubtitle)
        }
        // Variasi tambahan tanpa sufiks "The Animation" dan awalan pendek untuk katalog Hentai/OVA
        val baseSnapshot = toList()
        for (entry in baseSnapshot) {
            val noAnim = entry
                .replace(Regex("(?i)\\b(?:the\\s+animation|animation|uncensored|ova)\\b"), " ")
                .replace(Regex("[^A-Za-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (noAnim.length >= 3 && noAnim !in this) add(noAnim)
            val words = noAnim.split(' ').filter { it.isNotBlank() }
            if (words.size >= 4) {
                val shortPrefix = words.take(3).joinToString(" ")
                if (shortPrefix.length >= 4 && shortPrefix !in this) add(shortPrefix)
            }
            if (words.size >= 3) {
                val twoWords = words.take(2).joinToString(" ")
                if (twoWords.length >= 4 && twoWords !in this) add(twoWords)
            }
        }
    }

    private fun normalizeFormat(raw: String): String {
        val up = raw.trim().uppercase(Locale.US)
        return when {
            up.contains("MOVIE") -> "MOVIE"
            up.contains("OVA") -> "OVA"
            up.contains("ONA") -> "ONA"
            up.contains("SPECIAL") -> "SPECIAL"
            up.contains("TV") -> "TV"
            else -> ""
        }
    }
}
