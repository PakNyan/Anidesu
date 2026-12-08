package id.shisen.app.data.subtitle

import java.util.regex.Pattern

internal object SmartLexiconRules {
    data class ReplacementRule(
        val pattern: Pattern,
        val replacement: String
    )

    private fun rule(regex: String, replacement: String, caseInsensitive: Boolean = true): ReplacementRule {
        val flags = if (caseInsensitive) Pattern.CASE_INSENSITIVE else 0
        return ReplacementRule(Pattern.compile(regex, flags), replacement)
    }

    val CORE_PROTECTED_TERMS: List<String> = listOf(
        "Passive Skill", "Active Skill", "Ultimate Skill", "Hidden Quest",
        "Main Quest", "Sub Quest", "Bonus Quest", "Level Up",
        "Dungeon Break", "Magic Stone", "Mana Stone", "Health Potion", "Mana Potion",
        "Hit Points", "Mana Points", "Critical Hit", "Boss Monster",
        "Overgeared", "Satisfy", "Buff", "Debuff", "Cooldown",
        "Aggro", "DPS", "Tank", "Healer", "Raid", "Dungeon",
        "Guild", "Party", "Inventory", "Status Window", "Quest", "Skill",
        "Senpai", "Kouhai", "Sensei", "Sempai", "Shishou",
        "Genin", "Chunin", "Jonin", "Anbu", "Hokage", "Chakra", "Jutsu",
        "Taijutsu", "Ninjutsu", "Genjutsu", "Kunoichi", "Ryoiki Tenkai",
        "Bankai", "Shikai", "Zanpakuto", "Kido", "Reiatsu", "Hollow",
        "Haki", "Logia", "Paramecia", "Zoan", "Shichibukai", "Yonko",
        "Nen", "Hatsu", "Zetsu", "Ren", "Ten", "Gyo", "En",
        "Kagune", "Quinque", "Kakuja", "Geass", "Knightmare",
        "Stand", "Hamon", "Alchemy", "Homunculus", "Titan",
        "Isekai", "Demon Lord", "Yuusha", "Maou", "Adventurer",
        "Grimoire", "Mana", "Aether", "Ki", "Qi", "Cultivation", "Dao"
    )

    val LEXICON_RULES: List<ReplacementRule> = listOf(
        // Pronoun & Indonesian colloquial normalization (anti-Malay & anti-MTL)
        rule("\\btidak usah khawatir\\b", "nggak usah khawatir"),
        rule("\\bjangan risau\\b", "jangan khawatir"),
        rule("\\bawak\\b", "kamu"),
        rule("\\bkerana\\b", "karena"),
        rule("\\bsahaja\\b", "saja"),
        rule("\\bialah\\b", "adalah"),
        rule("\\btengok\\b", "lihat"),
        rule("\\bpelik\\b", "aneh"),
        rule("\\bcomel\\b", "imut"),
        rule("\\bbilang padaku\\b", "kasih tahu aku"),
        rule("\\bmemutuskan yang mana\\b", "menentukan"),
        rule("\\bApakah Anda berpikir\\b", "Memangnya kau pikir"),
        rule("\\bApakah menurut kamu\\b", "Memangnya menurutmu"),
        rule("\\bSaya\\b", "Aku", caseInsensitive = false),
        rule("\\bsaya\\b", "aku", caseInsensitive = false),
        rule("\\bAnda\\b", "Kamu", caseInsensitive = false),
        rule("\\banda\\b", "kamu", caseInsensitive = false),
        rule("\\bTidak ada jalan\\b", "Mustahil"),
        rule("\\bItu tidak bisa ditolong\\b", "Mau gimana lagi"),
        rule("\\bBeri aku istirahat\\b", "Yang benar saja"),
        rule("\\bTutup mulutmu\\b", "Diam"),
        rule("\\bJangan salah paham\\b", "Jangan salah paham"),
        rule("\\bBagaimana dengan itu\\b", "Gimana tuh"),
        rule("\\bAda apa dengan itu\\b", "Apaan tuh"),
        rule("\\bLihat ke luar\\b", "Awas"),
        rule("\\bBerdiri kembali\\b", "Mundur"),
        rule("\\bAmbil ini!\\b", "Rasakan ini!"),
        rule("\\bMelayanimu dengan benar\\b", "Rasakan akibatnya!"),
        rule("\\bSeperti yang diharapkan\\b", "Sesuai dugaan"),
        rule("\\bSepotong kue\\b", "Gampang banget"),
        rule("\\bLangsung di bawah hidung\\b", "Tepat di depan mata"),
        // RPG/Game literal fixes
        rule("\\bKeahlian\\s*:\\s*Setrum\\b", "Skill: Stun"),
        rule("\\bKeahlian Pasif\\b", "Passive Skill"),
        rule("\\bKeahlian Aktif\\b", "Active Skill"),
        rule("\\bPenjara bawah tanah\\b", "Dungeon"),
        rule("\\bMemuaskan\\b(?=.*game|VR|kapsul|sistem|pemain|login)", "Satisfy"),
        rule("\\bKewalahan\\b(?=.*Overgeared|game|Satisfy)", "Overgeared"),
        rule("\\bWaktu tunggu\\b", "Cooldown"),
        rule("\\bCooldown aku\\b", "cooldown-ku"),
        rule("\\bParty aku\\b", "party-ku"),
        rule("\\bGuild aku\\b", "guild-ku"),
        rule("\\bPartai Anda\\b", "party-mu"),
        rule("\\bPartai kamu\\b", "party-mu"),
        rule("\\bHP aku\\b", "HP-ku"),
        rule("\\bMP aku\\b", "MP-ku"),
        rule("\\btelah diaktifkan\\b", "aktif!"),
        // Anime idiom cleanup
        rule("\\bRumah Daun\\b", "Desa Konoha"),
        rule("\\bDaun Tersembunyi\\b", "Desa Konoha"),
        rule("\\bPasir Tersembunyi\\b", "Desa Suna"),
        rule("\\bSeni Ninja\\b", "Jutsu"),
        rule("\\bNinja Merah\\b", "Ninja Pelarian"),
        rule("\\bRouge Ninja\\b", "Ninja Pelarian"),
        rule("\\bRoh Terkutuk\\b", "Kutukan"),
        rule("\\bEnergi Terkutuk\\b", "Energi Kutukan"),
        rule("\\bEkspansi Domain\\b", "Ryoiki Tenkai"),
        rule("\\bPresiden OSIS\\b", "Ketua OSIS"),
        rule("\\bTubuh siswa\\b", "Seluruh murid"),
        rule("\\bSkak Mat\\b", "Skakmat"),
        rule("\\bSekali seumur hidup permintaanku\\b", "Permintaan sekali seumur hidup"),
        rule("\\bBerapa curiga\\b", "Mencurigakan banget"),
        rule("\\bKamar mayat\\b", "Kamar jenazah"),
        rule("\\bKatak katak\\b", "Tonggeret"),
        rule("\\bKutu komputer\\b(?=.*hutan|pohon|alam|malam)", "Serangga"),
        // Casual contraction smoothing
        rule("\\btidak\\b", "nggak", caseInsensitive = false),
        rule("\\bTidak\\b", "Nggak", caseInsensitive = false),
        rule("\\bsudah\\b", "udah", caseInsensitive = false),
        rule("\\bsaja\\b", "aja", caseInsensitive = false),
        rule("\\bBagaimana\\b", "Gimana", caseInsensitive = false),
        rule("\\bbagaimana\\b", "gimana", caseInsensitive = false),
        rule("\\bMengapa\\b", "Kenapa", caseInsensitive = false),
        rule("\\bmengapa\\b", "kenapa", caseInsensitive = false),
        rule("\\bhanya\\b", "cuma", caseInsensitive = false),
        rule("\\bseperti itu\\b", "kayak gitu"),
        rule("\\bseperti ini\\b", "kayak gini")
    )

    val FORMAL_SCENE_INDICATORS: Regex = Regex(
        "(?i)\\b(Yang Mulia|Paduka|Tuanku|Nona|Hamba|Baginda|Kaisar|Raja|Ratu|Pangeran|Putri|Ksatria|Komandan|Panglima|Dewan|Kerajaan|Takhta)\\b"
    )

    val ROUGH_SCENE_INDICATORS: Regex = Regex(
        "(?i)\\b(Brengsek|Sialan|Kurang ajar|Mampus|Bedebah|Sampah|Pecundang|Berandal)\\b"
    )

    val AD_WATERMARK_RE: Regex = Regex(
        "(?i)(?:opensubtitles\\.org|subscene|animetosho|kitsunekko|twitter\\.com/|@\\w+|https?://\\S+|www\\.\\S+|downloaded from|encoded by|synced and corrected)"
    )

    val UNTRANSLATED_EN_MARKER_RE: Regex = Regex(
        "(?i)\\b(the|this|that|what|where|when|why|who|how|you|your|they|their|we|our|she|her|his|have|has|had|was|were|will|would|could|should|can't|don't|didn't|isn't|aren't|because|really|actually|please|sorry|thanks)\\b"
    )
}
