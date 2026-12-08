package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object SubtitleMergeEngine {
    data class MergeResult(
        val mergedCues: List<SubtitleCue>,
        val offsetMs: Long,
        val snappedCount: Int,
        val gapFilledCount: Int
    )

    fun estimateOptimalOffset(
        builtinCues: List<SubtitleCue>,
        externalCues: List<SubtitleCue>
    ): Long {
        if (builtinCues.isEmpty() || externalCues.isEmpty()) return 0L
        val buckets = HashMap<Long, Int>()
        val limitB = min(builtinCues.size, 300)
        val limitO = min(externalCues.size, 300)
        val stepB = if (builtinCues.size > 300) builtinCues.size.toDouble() / limitB else 1.0
        val stepO = if (externalCues.size > 300) externalCues.size.toDouble() / limitO else 1.0

        for (i in 0 until limitB) {
            val bs = builtinCues[(i * stepB).toInt()].startMs
            for (j in 0 until limitO) {
                val os = externalCues[(j * stepO).toInt()].startMs
                val diff = bs - os
                if (abs(diff) <= 45_000L) {
                    val q = (diff / 100.0).roundToLong() * 100L
                    buckets[q] = (buckets[q] ?: 0) + 1
                }
            }
        }
        if (buckets.isEmpty()) return 0L
        val bestEntry = buckets.maxByOrNull { it.value } ?: return 0L
        val minRequired = max(2, min(limitB, limitO) / 10)
        return if (bestEntry.value >= minRequired) bestEntry.key else 0L
    }

    fun merge(
        builtinCues: List<SubtitleCue>,
        externalCues: List<SubtitleCue>,
        offsetMs: Long,
        translatedGaps: Map<Int, String>? = null
    ): MergeResult {
        if (externalCues.isEmpty()) {
            return MergeResult(builtinCues, 0L, 0, 0)
        }
        if (builtinCues.isEmpty()) {
            val shifted = externalCues.mapNotNull { c ->
                if (c.text.isBlank()) null
                else {
                    val os = max(0L, c.startMs + offsetMs)
                    val oe = max(os + 100L, c.endMs + offsetMs)
                    SubtitleCue(os, oe, c.text)
                }
            }
            return MergeResult(shifted, offsetMs, 0, 0)
        }

        val merged = ArrayList<SubtitleCue>()
        var snappedCount = 0
        var gapFilledCount = 0
        val matchedBuiltinIndices = HashSet<Int>()

        for (oc in externalCues) {
            if (oc.text.isBlank()) continue
            val os = max(0L, oc.startMs + offsetMs)
            val oe = max(os + 100L, oc.endMs + offsetMs)

            var bestIdx = -1
            var bestDist = Long.MAX_VALUE
            for (b in builtinCues.indices) {
                val bc = builtinCues[b]
                val overlap = min(oe, bc.endMs) - max(os, bc.startMs)
                if (overlap >= -250L || abs(os - bc.startMs) <= 650L) {
                    matchedBuiltinIndices.add(b)
                    val dist = abs(os - bc.startMs) + abs(oe - bc.endMs)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestIdx = b
                    }
                }
            }

            var finalS = os
            var finalE = oe
            if (bestIdx >= 0) {
                val bc = builtinCues[bestIdx]
                if (abs(os - bc.startMs) <= 1500L && abs(oe - bc.endMs) <= 2000L) {
                    finalS = bc.startMs
                    finalE = bc.endMs
                    snappedCount++
                }
            }
            merged.add(SubtitleCue(finalS, finalE, oc.text))
        }

        // Fill gaps ONLY when translated text exists (NEVER inject raw English!)
        for (b in builtinCues.indices) {
            if (b !in matchedBuiltinIndices) {
                val bc = builtinCues[b]
                if (bc.text.isNotEmpty()) {
                    val gapText = translatedGaps?.get(b)
                    if (!gapText.isNullOrEmpty()) {
                        merged.add(SubtitleCue(bc.startMs, bc.endMs, gapText))
                        gapFilledCount++
                    }
                }
            }
        }

        return MergeResult(
            mergedCues = SubtitleParser.mergeOverlappingCues(merged),
            offsetMs = offsetMs,
            snappedCount = snappedCount,
            gapFilledCount = gapFilledCount
        )
    }

    fun findUnmatchedBuiltinIndices(
        builtinCues: List<SubtitleCue>,
        externalCues: List<SubtitleCue>,
        offsetMs: Long
    ): List<Int> {
        val result = ArrayList<Int>()
        for (b in builtinCues.indices) {
            val bc = builtinCues[b]
            if (bc.text.isEmpty()) continue
            var matched = false
            for (oc in externalCues) {
                val os = max(0L, oc.startMs + offsetMs)
                val oe = max(os + 100L, oc.endMs + offsetMs)
                val overlap = min(oe, bc.endMs) - max(os, bc.startMs)
                if (overlap >= -250L || abs(os - bc.startMs) <= 650L) {
                    matched = true
                    break
                }
            }
            if (!matched) result.add(b)
        }
        return result
    }

    fun isMatchValid(mr: MergeResult?, builtinCount: Int, externalCount: Int): Boolean {
        if (mr == null) return false
        if (builtinCount <= 0 || externalCount <= 0) return true
        val minCount = min(builtinCount, externalCount)
        return if (minCount >= 30) {
            val ratio = mr.snappedCount.toDouble() / minCount.toDouble()
            ratio >= 0.35 && mr.snappedCount >= 12
        } else {
            mr.snappedCount >= 3
        }
    }
}
