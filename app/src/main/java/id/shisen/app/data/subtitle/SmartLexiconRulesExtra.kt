package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue

internal object SmartLexiconRulesExtra {
    private const val BAR_CHARS = "[|¦│┃｜∣ǀ]"

    private val OCR_BAR_CONTRACTION_RE = Regex("(?i)$BAR_CHARS\\s*'\\s*(m|ll|ve|d)\\b")
    private val OCR_BAR_BEFORE_LOWER_RE = Regex("(?<=^|[\\s(\\[{\"'—\\-,.!?;:>])$BAR_CHARS(?=\\s+[a-z][a-z']*\\b)")
    private val OCR_BAR_BEFORE_ELLIPSIS_RE = Regex("(?<=^|[\\s(\\[{\"'—\\-,.!?;:>])$BAR_CHARS(?=\\.{2,3}|…)")
    private val OCR_BAR_AFTER_AUX_RE = Regex(
        "(?i)(?<=\\b(?:am|do|did|can|will|won't|shall|should|would|could|have|had|may|might|must|shouldn't|wouldn't|couldn't|didn't|can't|aren't|wasn't|weren't|neither|nor|so|than|but|and|if|that|when|because|though|as)\\s)$BAR_CHARS(?=[.,!?;:\"'\\)\\]]|\\s|$)"
    )
    private val OCR_L_CONTRACTION_RE = Regex("(?<=^|[\\s(\\[{\"'—\\-,.!?;:>])l'(m|ll|ve|d)\\b", RegexOption.IGNORE_CASE)
    private val OCR_L_BEFORE_VERB_RE = Regex(
        "(?<=^|[\\s(\\[{\"'—\\-,.!?;:>])l(?=\\s+(?:am|was|were|have|had|will|would|could|should|can|can't|don't|didn't|won't|wouldn't|couldn't|shouldn't|haven't|hadn't|do|did|think|thought|know|knew|guess|mean|meant|feel|felt|want|wanted|need|needed|got|get|just|really|see|saw|told|tell|heard|hear|said|say|love|loved|hate|hated|hope|hoped|swear|promise|never|always|might|must|shall|went|came|made|tried|still|also|even|only|already|actually|believe|wish|wonder|remember|forgot|forget)\\b)"
    )
    private val SPLIT_CONTRACTION_RE = Regex("(?i)\\b(I|you|we|they|he|she|it|that|what|who|where|there|here|let)\\s*'\\s*(m|re|ve|ll|d|s)\\b")
    private val SPLIT_NEG_CONTRACTION_RE = Regex("(?i)\\b(don|doesn|didn|can|couldn|won|wouldn|shouldn|isn|aren|wasn|weren|haven|hasn|hadn|ain|mustn|needn)\\s*'\\s*t\\b")

    private val NON_EN_MARKERS = setOf(
        "yang", "dan", "di", "ke", "dari", "itu", "ini", "untuk", "dengan", "dalam", "pada", "kepada",
        "aku", "saya", "kamu", "anda", "dia", "beliau", "kita", "kami", "kalian", "mereka", "nya",
        "nggak", "gak", "tidak", "bukan", "jangan", "sudah", "udah", "belum", "adalah", "seperti",
        "akan", "mau", "bisa", "harus", "boleh", "ada", "jadi", "kalau", "jika", "bahwa",
        "karena", "tapi", "namun", "tetapi", "atau", "juga", "saja", "aja", "hanya", "cuma",
        "banget", "sekali", "lagi", "masih", "apa", "siapa", "kenapa", "gimana", "kapan", "mana",
        "kok", "sih", "deh", "nih", "tuh", "lho", "kan", "dong", "nah", "wah", "aduh",
        "ya", "iya", "halo", "hai", "ayo", "mari", "oh", "tunggu", "pergi", "masuk", "keluar",
        "lihat", "dengar", "denger", "bilang", "kata", "makan", "minum", "tidur", "jalan", "lari",
        "cepat", "lambat", "besar", "kecil", "baik", "buruk", "benar", "salah", "maaf", "tolong",
        "terima", "kasih", "selamat", "sekarang", "nanti", "besok", "kemarin", "disini", "disana",
        "sini", "sana", "punya", "bikin", "buat", "pakai", "ikut", "coba", "tahu", "tau",
        "ngerti", "mengerti", "paham", "pikir", "rasa", "yakin", "suka", "cinta", "benci", "takut",
        "marah", "sedih", "senang", "parah", "keren", "aneh", "lucu", "mantap", "hebat", "gila",
        "bodoh", "payah", "sial", "brengsek", "tuan", "nona", "kakak", "adik", "ibu", "ayah", "pak", "bu"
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

    // Normalisasi kesalahan OCR umum (seperti | atau l menggantikan kata ganti I) tanpa merusak pemisah "Title | Subtitle".
    fun normalizeEnglishOcr(raw: String): String {
        if (raw.isEmpty()) return raw
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace('\u02BC', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
        text = SPLIT_CONTRACTION_RE.replace(text) { m -> "${m.groupValues[1]}'${m.groupValues[2]}" }
        text = SPLIT_NEG_CONTRACTION_RE.replace(text) { m -> "${m.groupValues[1]}'t" }
        text = OCR_BAR_CONTRACTION_RE.replace(text) { m -> "I'${m.groupValues[1].lowercase()}" }
        text = OCR_BAR_BEFORE_LOWER_RE.replace(text, "I")
        text = OCR_BAR_BEFORE_ELLIPSIS_RE.replace(text, "I")
        text = OCR_BAR_AFTER_AUX_RE.replace(text, "I")
        text = OCR_L_CONTRACTION_RE.replace(text) { m -> "I'${m.groupValues[1].lowercase()}" }
        text = OCR_L_BEFORE_VERB_RE.replace(text, "I")
        return text
    }

    fun preprocessEnglishForGtx(raw: String): String {
        var text = normalizeEnglishOcr(raw)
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
        val enMatches = SmartLexiconRules.UNTRANSLATED_EN_MARKER_RE.findAll(cTrim).count()
        val hasStrongContraction = SmartLexiconRules.STRONG_EN_CONTRACTION_RE.containsMatchIn(cTrim)

        if (hasStrongContraction && idCount <= 1) return true
        val normSrc = if (sTrim.isNotEmpty()) normalizeEnglishOcr(sTrim).trim() else ""
        if (sTrim.isNotEmpty() && (cTrim.equals(sTrim, ignoreCase = true) || cTrim.equals(normSrc, ignoreCase = true))) {
            if (cWords.size >= 2) return enMatches >= 1 || idCount == 0
            return enMatches >= 1 && idCount == 0
        }
        if (idCount >= 2 && enMatches < idCount * 2) return false
        if (enMatches >= 2 && (idCount == 0 || enMatches >= idCount * 2)) return true
        return false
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

