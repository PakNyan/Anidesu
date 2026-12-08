package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import java.util.Locale
import java.util.regex.Pattern

object SmartLexicon {
    val CORE_PROTECTED_TERMS: List<String> get() = SmartLexiconRules.CORE_PROTECTED_TERMS

    private val PLACEHOLDER_RE = Pattern.compile("(?:SX|ZX|QX)\\s*(\\d+)\\s*(?:XZ|ZQ)")

    fun preprocessEnglishForGtx(raw: String): String =
        SmartLexiconRulesExtra.preprocessEnglishForGtx(raw)

    fun isLikelyUntranslatedEnglish(srcText: String?, candidate: String?): Boolean =
        SmartLexiconRulesExtra.isLikelyUntranslatedEnglish(srcText, candidate)

    fun extractCandidateTerms(cues: List<SubtitleCue>, limit: Int = 80): List<String> =
        SmartLexiconRulesExtra.extractCandidateTerms(cues, limit)

    fun compileSafeGtxMaskPattern(
        extraTerms: List<String>?,
        canonicalLookup: MutableMap<String, String>
    ): Pattern? {
        val allTerms = LinkedHashSet<String>(CORE_PROTECTED_TERMS)
        extraTerms?.forEach { if (it.isNotBlank()) allTerms.add(it.trim()) }
        val sorted = allTerms.sortedByDescending { it.length }
        if (sorted.isEmpty()) return null
        val escaped = sorted.map { t ->
            canonicalLookup[t.lowercase(Locale.US)] = t
            Pattern.quote(t)
        }
        return Pattern.compile("(?i)\\b(" + escaped.joinToString("|") + ")\\b")
    }

    fun maskProtectedTerms(
        input: String,
        maskPattern: Pattern?,
        canonicalLookup: Map<String, String>,
        termIndexMap: MutableMap<String, Int>,
        slotList: MutableList<String>
    ): String {
        if (maskPattern == null || input.isEmpty()) return input
        val m = maskPattern.matcher(input)
        val sb = StringBuffer()
        while (m.find()) {
            val matched = m.group(1) ?: continue
            val canonical = canonicalLookup[matched.lowercase(Locale.US)] ?: matched
            val idx = termIndexMap.getOrPut(canonical) {
                slotList.add(canonical)
                slotList.size - 1
            }
            m.appendReplacement(sb, "SX${idx}XZ")
        }
        m.appendTail(sb)
        return sb.toString()
    }

    fun unmaskProtectedTerms(input: String, slotList: List<String>): String {
        if (slotList.isEmpty() || input.isEmpty()) return input
        val m = PLACEHOLDER_RE.matcher(input)
        val sb = StringBuffer()
        while (m.find()) {
            val idx = m.group(1)?.toIntOrNull()
            val rep = if (idx != null && idx in slotList.indices) slotList[idx] else m.group(0)
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(rep))
        }
        m.appendTail(sb)
        return sb.toString()
    }

    fun sanitizeAdsAndWatermarks(cues: List<SubtitleCue>): List<SubtitleCue> {
        return cues.filterNot { c ->
            SmartLexiconRules.AD_WATERMARK_RE.containsMatchIn(c.text)
        }
    }

    fun applyUniversalLexicon(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return sanitizeFansubId(text, formalScene = false)
    }

    fun sanitizeFansubId(text: String, formalScene: Boolean = false): String {
        var out = text.replace("\u200B", "").trim()
        for (rule in SmartLexiconRules.LEXICON_RULES) {
            if (formalScene && (rule.replacement == "nggak" || rule.replacement == "udah" ||
                    rule.replacement == "aja" || rule.replacement == "gimana" ||
                    rule.replacement == "kenapa" || rule.replacement == "kayak gitu" ||
                    rule.replacement == "kayak gini")
            ) {
                continue
            }
            out = rule.pattern.matcher(out).replaceAll(rule.replacement)
        }
        if (formalScene) {
            out = out.replace(Regex("\\bnggak\\b", RegexOption.IGNORE_CASE), "tidak")
                .replace(Regex("\\budah\\b", RegexOption.IGNORE_CASE), "sudah")
                .replace(Regex("\\baja\\b", RegexOption.IGNORE_CASE), "saja")
        }
        return out.replace(Regex("[ \\t]{2,}"), " ").trim()
    }

    fun sanitizeCuesWithContext(
        cues: List<SubtitleCue>,
        mode: String = "fansub",
        windowSize: Int = 3,
        maxGapSec: Double = 15.0
    ): List<SubtitleCue> {
        if (cues.isEmpty()) return cues
        val gapMs = (maxGapSec * 1000.0).toLong()
        val result = ArrayList<SubtitleCue>(cues.size)
        for (i in cues.indices) {
            val c = cues[i]
            var formalScene = SmartLexiconRules.FORMAL_SCENE_INDICATORS.containsMatchIn(c.text)
            if (!formalScene) {
                val lo = maxOf(0, i - windowSize)
                val hi = minOf(cues.lastIndex, i + windowSize)
                for (j in lo..hi) {
                    if (kotlin.math.abs(cues[j].startMs - c.startMs) <= gapMs &&
                        SmartLexiconRules.FORMAL_SCENE_INDICATORS.containsMatchIn(cues[j].text)
                    ) {
                        formalScene = true
                        break
                    }
                }
            }
            val cleaned = if (mode.isNotEmpty()) sanitizeFansubId(c.text, formalScene) else c.text
            result.add(SubtitleCue(c.startMs, c.endMs, cleaned))
        }
        return result
    }

    fun automateOpenSubtitlesPronouns(cues: List<SubtitleCue>): List<SubtitleCue> =
        sanitizeCuesWithContext(cues, "opensub", 3, 15.0)
}
