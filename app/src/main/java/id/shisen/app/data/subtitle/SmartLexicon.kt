package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import java.util.Locale
import java.util.regex.Pattern

object SmartLexicon {
    val CORE_PROTECTED_TERMS: List<String> get() = SmartLexiconRules.CORE_PROTECTED_TERMS

    private val PLACEHOLDER_RE = Pattern.compile("(?:SX|ZX|QX)\\s*(\\d+)\\s*(?:XZ|ZQ)")
    private const val BAR_CHARS = "[|¦│┃｜∣ǀ]"
    private val ID_BAR_START_RE = Regex("(?<=^|[\\n.!?\"'—\\-(])$BAR_CHARS(?=\\s+(?:[a-z]|\\.\\.\\.|…))|(?<=^|\\n)\\s*$BAR_CHARS(?=\\s+[a-z])")
    private val ID_BAR_ELLIPSIS_RE = Regex("(?<=^|[\\s(\\[{\"'—\\-,.!?;:>])$BAR_CHARS(?=\\.{2,3}|…)")
    private val ID_BAR_MID_RE = Regex(
        "(?<=\\s)$BAR_CHARS(?=\\s+(?:nggak|gak|tidak|bukan|mau|bisa|akan|sudah|udah|belum|tahu|tau|rasa|pikir|kira|harus|boleh|pernah|juga|lagi|masih|cuma|hanya|memang|emang|benar|beneran|bilang|kata|lihat|dengar|denger|merasa|ingin|pengen|pergi|datang|pulang|cinta|suka|benci|janji|sumpah|yakin|minta|kasih|kembali|mencoba|coba|melakukan|lakuin|menjadi|jadi|punya|ada|salah|siap|takut|senang|sedih|marah|capek|lelah|lapar|sakit|kaget|bingung|lupa|ingat|paham|ngerti|mengerti|percaya|memberitahumu|memberitahu|berharap|berjanji|mengira|mendengar|melihat|menunggu)\\b)"
    )

    fun normalizeEnglishOcr(raw: String): String =
        SmartLexiconRulesExtra.normalizeEnglishOcr(raw)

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
        val sensitive = ArrayList<String>()
        val insensitive = ArrayList<String>()
        for (t in sorted) {
            canonicalLookup[t.lowercase(Locale.US)] = t
            val q = Pattern.quote(t)
            if (t.length <= 3) sensitive.add(q) else insensitive.add(q)
        }
        val parts = ArrayList<String>()
        if (insensitive.isNotEmpty()) parts.add("(?i:" + insensitive.joinToString("|") + ")")
        if (sensitive.isNotEmpty()) parts.add("(?-i:" + sensitive.joinToString("|") + ")")
        return Pattern.compile("\\b(" + parts.joinToString("|") + ")\\b")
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
        // Pulihkan sisa simbol OCR | yang menggantikan kata ganti orang pertama di hasil Indonesia
        out = ID_BAR_START_RE.replace(out, "Aku")
        out = ID_BAR_ELLIPSIS_RE.replace(out, "Aku")
        out = ID_BAR_MID_RE.replace(out, "aku")
        for (rule in SmartLexiconRules.LEXICON_RULES) {
            if (formalScene && rule.casualOnly) continue
            out = rule.pattern.matcher(out).replaceAll(rule.replacement)
        }
        if (formalScene) {
            out = out.replace(Regex("\\bnggak\\b", RegexOption.IGNORE_CASE), "tidak")
                .replace(Regex("\\budah\\b", RegexOption.IGNORE_CASE), "sudah")
                .replace(Regex("\\baja\\b", RegexOption.IGNORE_CASE), "saja")
        }
        return out.replace(Regex("\\s+([,.!?;:])"), "$1")
            .replace("''", "\"")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()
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
