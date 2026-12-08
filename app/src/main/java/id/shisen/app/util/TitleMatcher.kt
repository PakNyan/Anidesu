package id.shisen.app.util

import java.util.Locale

object TitleMatcher {
    private val STOP_WORDS = setOf(
        "the", "a", "an", "of", "and", "to", "in", "no", "wa", "wo", "ga", "ni",
        "season", "part", "cour", "tv", "ova", "ona", "special", "movie",
        "2nd", "3rd", "4th", "5th"
    )

    fun normalizeTitle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.lowercase(Locale.US)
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
        Regex("(?:season|cour|s)\\s*(\\d+)").find(lower)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1
        }
        Regex("(\\d+)(?:nd|rd|th)\\s+season").find(lower)?.let {
            return it.groupValues[1].toIntOrNull() ?: 1
        }
        if (lower.contains(" iii") || lower.endsWith(" 3")) return 3
        if (lower.contains(" ii") || lower.endsWith(" 2")) return 2
        if (lower.contains(" iv") || lower.endsWith(" 4")) return 4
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
            return if (cNorm.contains(qNorm) || qNorm.contains(cNorm)) 0.65 else 0.0
        }

        val intersection = qTokens.intersect(cTokens).size
        val union = qTokens.union(cTokens).size
        var score = if (union > 0) intersection.toDouble() / union else 0.0

        val qSeason = extractSeasonNumber(query)
        val cSeason = extractSeasonNumber(candidate)
        if (qSeason != cSeason) {
            score *= 0.45
        } else if (cNorm.contains(qNorm) || qNorm.contains(cNorm)) {
            score = maxOf(score, 0.82)
        }
        return score
    }

    fun findBestMatchIndex(queries: List<String>, candidates: List<String>): Int {
        var bestIdx = -1
        var bestScore = 0.0
        for (i in candidates.indices) {
            val cand = candidates[i]
            for (q in queries) {
                val sc = similarityScore(q, cand)
                if (sc > bestScore) {
                    bestScore = sc
                    bestIdx = i
                }
            }
        }
        return if (bestScore >= 0.42) bestIdx else -1
    }
}
