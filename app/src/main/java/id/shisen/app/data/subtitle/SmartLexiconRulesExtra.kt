package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue

internal object SmartLexiconRulesExtra {
    private val NON_EN_MARKERS = setOf(
        "yang", "dan", "di", "ke", "dari", "itu", "ini", "untuk", "dengan",
        "aku", "kamu", "dia", "kita", "kami", "kalian", "mereka", "nya",
        "nggak", "gak", "tidak", "bukan", "jangan", "sudah", "udah", "belum",
        "akan", "mau", "bisa", "harus", "boleh", "ada", "jadi", "kalau",
        "karena", "tapi", "atau", "juga", "saja", "aja", "banget", "sekali",
        "lagi", "masih", "apa", "siapa", "kenapa", "gimana", "kapan", "mana",
        "kok", "sih", "deh", "nih", "lho", "kan", "dong", "wah", "aduh",
        "tuan", "nona", "kakak", "adik", "ibu", "ayah", "pak", "bu"
    )

    private val PRE_GTX_PHRASES: List<Pair<Regex, String>> = listOf(
        Regex("(?i)\\bNow, now\\b") to "Sudahlah",
        Regex("(?i)\\bThere, there\\b") to "Tenanglah",
        Regex("(?i)\\bHold on a sec(ond)?\\b") to "Tunggu sebentar",
        Regex("(?i)\\bIt can't be helped\\b") to "Mau bagaimana lagi",
        Regex("(?i)\\bWhat a drag\\b") to "Merepotkan sekali",
        Regex("(?i)\\bGive me a break\\b") to "Yang benar saja",
        Regex("(?i)\\bServes you right\\b") to "Rasakan itu",
        Regex("(?i)\\bDon't let your guard down\\b") to "Jangan lengah",
        Regex("(?i)\\bPull yourself together\\b") to "Kuatkan dirimu",
        Regex("(?i)\\bLeave it to me\\b") to "Serahkan ini padaku",
        Regex("(?i)\\bAs expected\\b") to "Sesuai dugaan",
        Regex("(?i)\\bYou guys\\b") to "Kalian",
        Regex("(?i)\\bI see\\b") to "Begitu ya",
        Regex("(?i)\\bNo way!\\b") to "Mustahil!"
    )

    fun preprocessEnglishForGtx(raw: String): String {
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        for ((re, rep) in PRE_GTX_PHRASES) {
            text = re.replace(text, rep)
        }
        return text
    }

    fun isLikelyUntranslatedEnglish(srcText: String?, candidate: String?): Boolean {
        if (candidate.isNullOrBlank()) return true
        val cTrim = candidate.trim()
        val sTrim = srcText?.trim() ?: ""
        if (!cTrim.any { it.isLetter() }) return false

        val cWords = cTrim.lowercase().split(Regex("[^a-z']+")).filter { it.length >= 2 }
        if (cWords.isEmpty()) return false

        val idCount = cWords.count { it in NON_EN_MARKERS }
        if (idCount >= 2) return false

        val enMatches = SmartLexiconRules.UNTRANSLATED_EN_MARKER_RE.findAll(cTrim).count()
        if (sTrim.isNotEmpty() && cTrim.equals(sTrim, ignoreCase = true) && cWords.size >= 2) {
            return enMatches >= 1 || cWords.none { it in NON_EN_MARKERS }
        }
        return enMatches >= 3 && idCount == 0
    }

    fun extractCandidateTerms(cues: List<SubtitleCue>, limit: Int): List<String> {
        val counts = LinkedHashMap<String, Int>()
        val capPhrase = Regex("\\b([A-Z][a-zA-Z0-9'-]+(?:\\s+[A-Z][a-zA-Z0-9'-]+){0,2})\\b")
        for (c in cues) {
            for (m in capPhrase.findAll(c.text)) {
                val term = m.groupValues[1].trim()
                if (term.length in 3..32 && !term.equals("I", true)) {
                    counts[term] = (counts[term] ?: 0) + 1
                }
            }
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }
}
