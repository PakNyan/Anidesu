package id.shisen.app.data.subtitle

import java.util.regex.Pattern

internal object SmartLexiconRules {
    data class ReplacementRule(
        val pattern: Pattern,
        val replacement: String,
        val casualOnly: Boolean = false
    )

    private fun rule(
        regex: String,
        replacement: String,
        caseInsensitive: Boolean = true,
        casualOnly: Boolean = false
    ): ReplacementRule {
        val flags = if (caseInsensitive) Pattern.CASE_INSENSITIVE else 0
        return ReplacementRule(Pattern.compile(regex, flags), replacement, casualOnly)
    }

    // Kata Inggris umum seperti Ten/Stand/Alchemy/Adventurer/Cultivation sengaja tidak masuk agar tidak gagal terjemah.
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
        "Nen", "Hatsu", "Zetsu", "Ren", "Gyo", "En",
        "Kagune", "Quinque", "Kakuja", "Geass", "Knightmare",
        "Hamon", "Homunculus", "Titan",
        "Isekai", "Demon Lord", "Yuusha", "Maou",
        "Grimoire", "Mana", "Aether", "Ki", "Qi", "Dao"
    )

    val LEXICON_RULES: List<ReplacementRule> = listOf(
        // Normalisasi kata ganti & anti-Melayu (casualOnly menghormati adegan formal)
        rule("\\btidak usah khawatir\\b", "nggak usah khawatir", casualOnly = true),
        rule("\\bjangan risau\\b", "jangan khawatir"),
        rule("\\bawak\\b", "kamu"),
        rule("\\bkerana\\b", "karena"),
        rule("\\bsahaja\\b", "saja"),
        rule("\\bialah\\b", "adalah"),
        rule("\\btengok\\b", "lihat"),
        rule("\\bpelik\\b", "aneh"),
        rule("\\bcomel\\b", "imut"),
        rule("\\bbilang padaku\\b", "kasih tahu aku", casualOnly = true),
        rule("\\bmemutuskan yang mana\\b", "menentukan"),
        rule("\\bApakah Anda berpikir\\b", "Memangnya kamu pikir", casualOnly = false),
        rule("\\bApakah menurut kamu\\b", "Memangnya menurutmu", casualOnly = true),
        rule("(^|[.!?…\\n\"'(]\\s*)Saya\\b", "$1Aku", caseInsensitive = false, casualOnly = false),
        rule("\\bSaya\\b", "aku", caseInsensitive = false, casualOnly = false),
        rule("\\bsaya\\b", "aku", caseInsensitive = false, casualOnly = false),
        rule("(^|[.!?…\\n\"'(]\\s*)Anda\\b", "$1Kamu", caseInsensitive = false, casualOnly = false),
        rule("\\bAnda\\b", "kamu", caseInsensitive = false, casualOnly = false),
        rule("\\banda\\b", "kamu", caseInsensitive = false, casualOnly = false),
        // Perbaikan idiom kaku terjemahan mesin
        rule("\\bTidak ada jalan\\b", "Mustahil"),
        rule("\\bItu tidak bisa ditolong\\b", "Mau gimana lagi", casualOnly = true),
        rule("\\bBeri aku istirahat\\b", "Yang benar saja", casualOnly = true),
        rule("\\bTutup mulutmu\\b", "Diam"),
        rule("\\bBagaimana dengan itu\\b", "Gimana tuh", casualOnly = true),
        rule("\\bAda apa dengan itu\\b", "Apaan tuh", casualOnly = true),
        rule("\\bLihat ke luar\\b", "Awas"),
        rule("\\bBerdiri kembali\\b", "Mundur"),
        rule("\\bAmbil ini(?=[!.,?\\s]|$)", "Rasakan ini"),
        rule("\\bMelayanimu dengan benar\\b", "Rasakan akibatnya!"),
        rule("\\bSeperti yang diharapkan\\b", "Sesuai dugaan"),
        rule("\\bSepotong kue\\b", "Gampang banget", casualOnly = true),
        rule("\\bLangsung di bawah hidung\\b", "Tepat di depan mata"),
        // Penghalusan kalimat dialog kaku (khusus adegan santai)
        rule("\\bApakah kamu baik-baik saja\\b", "Kamu nggak apa-apa", casualOnly = true),
        rule("\\bapakah kamu baik-baik saja\\b", "kamu nggak apa-apa", casualOnly = true),
        rule("\\bApakah kamu\\b", "Apa kamu", caseInsensitive = false, casualOnly = true),
        rule("\\bapakah kamu\\b", "apa kamu", caseInsensitive = false, casualOnly = true),
        rule("\\bApakah itu\\b", "Apa itu", caseInsensitive = false, casualOnly = true),
        rule("\\bapakah itu\\b", "apa itu", caseInsensitive = false, casualOnly = true),
        rule("\\bApakah ini\\b", "Apa ini", caseInsensitive = false, casualOnly = true),
        rule("\\bapakah ini\\b", "apa ini", caseInsensitive = false, casualOnly = true),
        rule("\\bApakah dia\\b", "Apa dia", caseInsensitive = false, casualOnly = true),
        rule("\\bapakah dia\\b", "apa dia", caseInsensitive = false, casualOnly = true),
        rule("\\bApakah mereka\\b", "Apa mereka", caseInsensitive = false, casualOnly = true),
        rule("\\bapakah mereka\\b", "apa mereka", caseInsensitive = false, casualOnly = true),
        rule("\\bAku baik-baik saja\\b", "Aku nggak apa-apa", caseInsensitive = false, casualOnly = true),
        rule("\\baku baik-baik saja\\b", "aku nggak apa-apa", caseInsensitive = false, casualOnly = true),
        rule("\\bAku tidak berpikir\\b", "Kurasa nggak", caseInsensitive = false, casualOnly = true),
        rule("\\baku tidak berpikir\\b", "kurasa nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bAku rasa tidak\\b", "Kurasa nggak", caseInsensitive = false, casualOnly = true),
        rule("\\baku rasa tidak\\b", "kurasa nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bAku tidak mengerti\\b", "Aku nggak ngerti", caseInsensitive = false, casualOnly = true),
        rule("\\baku tidak mengerti\\b", "aku nggak ngerti", caseInsensitive = false, casualOnly = true),
        rule("\\bApa yang sedang kamu lakukan\\b", "Kamu lagi ngapain", caseInsensitive = false, casualOnly = true),
        rule("\\bapa yang sedang kamu lakukan\\b", "kamu lagi ngapain", caseInsensitive = false, casualOnly = true),
        rule("\\bApa yang kamu lakukan(?=\\s*\\?)", "Kamu ngapain", caseInsensitive = false, casualOnly = true),
        rule("\\bapa yang kamu lakukan(?=\\s*\\?)", "kamu ngapain", caseInsensitive = false, casualOnly = true),
        rule("\\bApa yang salah(?=\\s*\\?)", "Ada apa", caseInsensitive = false, casualOnly = true),
        rule("\\bapa yang salah(?=\\s*\\?)", "ada apa", caseInsensitive = false, casualOnly = true),
        rule("\\bAda apa dengan kamu\\b", "Kamu kenapa sih", caseInsensitive = false, casualOnly = true),
        rule("\\bada apa dengan kamu\\b", "kamu kenapa sih", caseInsensitive = false, casualOnly = true),
        rule("\\bApa yang kamu maksud\\b", "Maksudmu apa", caseInsensitive = false, casualOnly = true),
        rule("\\bapa yang kamu maksud\\b", "maksudmu apa", caseInsensitive = false, casualOnly = true),
        rule("\\bApa maksud kamu\\b", "Maksudmu apa", caseInsensitive = false, casualOnly = true),
        rule("\\bapa maksud kamu\\b", "maksudmu apa", caseInsensitive = false, casualOnly = true),
        rule("\\bMari kita\\b", "Ayo kita", caseInsensitive = false, casualOnly = true),
        rule("\\bmari kita\\b", "ayo kita", caseInsensitive = false, casualOnly = true),
        rule("\\bOleh karena itu\\b", "Makanya", caseInsensitive = false, casualOnly = true),
        rule("\\boleh karena itu\\b", "makanya", caseInsensitive = false, casualOnly = true),
        rule("\\bItu sebabnya\\b", "Makanya", caseInsensitive = false, casualOnly = true),
        rule("\\bitu sebabnya\\b", "makanya", caseInsensitive = false, casualOnly = true),
        rule("\\bKarena itu\\b", "Makanya", caseInsensitive = false, casualOnly = true),
        rule("\\bkarena itu\\b", "makanya", caseInsensitive = false, casualOnly = true),
        rule("\\bNamun\\b", "Tapi", caseInsensitive = false, casualOnly = true),
        rule("\\bnamun\\b", "tapi", caseInsensitive = false, casualOnly = true),
        rule("\\bTetapi\\b", "Tapi", caseInsensitive = false, casualOnly = true),
        rule("\\btetapi\\b", "tapi", caseInsensitive = false, casualOnly = true),
        rule("\\bPada dasarnya\\b", "Intinya", caseInsensitive = false, casualOnly = true),
        rule("\\bpada dasarnya\\b", "intinya", caseInsensitive = false, casualOnly = true),
        rule("\\bTerlalu buruk\\b", "Sayang banget", caseInsensitive = false, casualOnly = true),
        rule("\\bterlalu buruk\\b", "sayang banget", caseInsensitive = false, casualOnly = true),
        rule("\\bTidak heran\\b", "Pantas aja", caseInsensitive = false, casualOnly = true),
        rule("\\btidak heran\\b", "pantas aja", caseInsensitive = false, casualOnly = true),
        rule("\\bBeritahu aku\\b", "Kasih tahu aku", caseInsensitive = false, casualOnly = true),
        rule("\\bberitahu aku\\b", "kasih tahu aku", caseInsensitive = false, casualOnly = true),
        rule("\\bKatakan padaku\\b", "Kasih tahu aku", caseInsensitive = false, casualOnly = true),
        rule("\\bkatakan padaku\\b", "kasih tahu aku", caseInsensitive = false, casualOnly = true),
        rule("\\bJika kamu\\b", "Kalau kamu", caseInsensitive = false, casualOnly = true),
        rule("\\bjika kamu\\b", "kalau kamu", caseInsensitive = false, casualOnly = true),
        rule("\\bJika aku\\b", "Kalau aku", caseInsensitive = false, casualOnly = true),
        rule("\\bjika aku\\b", "kalau aku", caseInsensitive = false, casualOnly = true),
        rule("\\bJika dia\\b", "Kalau dia", caseInsensitive = false, casualOnly = true),
        rule("\\bjika dia\\b", "kalau dia", caseInsensitive = false, casualOnly = true),
        rule("\\bJika itu\\b", "Kalau itu", caseInsensitive = false, casualOnly = true),
        rule("\\bjika itu\\b", "kalau itu", caseInsensitive = false, casualOnly = true),
        rule("\\bJika tidak\\b", "Kalau nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bjika tidak\\b", "kalau nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bJangan konyol\\b", "Jangan ngaco", caseInsensitive = false, casualOnly = true),
        rule("\\bjangan konyol\\b", "jangan ngaco", caseInsensitive = false, casualOnly = true),
        rule("\\bKamu pasti bercanda\\b", "Nggak mungkin serius", caseInsensitive = false, casualOnly = true),
        rule("\\bkamu pasti bercanda\\b", "nggak mungkin serius", caseInsensitive = false, casualOnly = true),
        rule("\\bsedang melakukan\\b", "lagi ngelakuin", casualOnly = true),
        rule("\\bsedang mencari\\b", "lagi nyari", casualOnly = true),
        rule("\\bsedang menunggu\\b", "lagi nunggu", casualOnly = true),
        rule("\\bsedang berbicara\\b", "lagi ngomong", casualOnly = true),
        rule("\\bsedang bicara\\b", "lagi ngomong", casualOnly = true),
        rule("\\bsedang memikirkan\\b", "lagi mikirin", casualOnly = true),
        // Bentuk "sangat <sifat>" -> "<sifat> banget" agar lebih luwes
        rule("\\bsangat lelah\\b", "capek banget", casualOnly = true),
        rule("\\bsangat sulit\\b", "susah banget", casualOnly = true),
        rule("\\bsangat mudah\\b", "gampang banget", casualOnly = true),
        rule("\\bsangat tampan\\b", "ganteng banget", casualOnly = true),
        rule("\\bsangat buruk\\b", "parah banget", casualOnly = true),
        rule("\\bsangat (bagus|besar|kecil|cepat|lambat|kuat|lemah|lucu|keren|aneh|senang|sedih|takut|marah|cantik|berbahaya|menarik|lapar|penting|jauh|dekat|panas|dingin|sakit|mahal|murah|banyak|sedikit)\\b", "$1 banget", casualOnly = true),
        // Perbaikan literal RPG/Game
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
        // Perbaikan istilah anime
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
        // Kontraksi santai (hanya di luar adegan formal)
        rule("\\btidak\\b", "nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bTidak\\b", "Nggak", caseInsensitive = false, casualOnly = true),
        rule("\\bsudah\\b", "udah", caseInsensitive = false, casualOnly = true),
        rule("\\bsaja\\b", "aja", caseInsensitive = false, casualOnly = true),
        rule("\\bBagaimana\\b", "Gimana", caseInsensitive = false, casualOnly = true),
        rule("\\bbagaimana\\b", "gimana", caseInsensitive = false, casualOnly = true),
        rule("\\bMengapa\\b", "Kenapa", caseInsensitive = false, casualOnly = true),
        rule("\\bmengapa\\b", "kenapa", caseInsensitive = false, casualOnly = true),
        rule("\\bhanya\\b", "cuma", caseInsensitive = false, casualOnly = true),
        rule("\\bseperti itu\\b", "kayak gitu", casualOnly = true),
        rule("\\bseperti ini\\b", "kayak gini", casualOnly = true)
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

    val STRONG_EN_CONTRACTION_RE: Regex = Regex(
        "(?i)\\b(i'm|i'll|i've|i'd|you're|you'll|you've|you'd|we're|we'll|we've|they're|they'll|they've|he's|she's|it's|that's|what's|who's|there's|here's|let's|can't|don't|doesn't|didn't|won't|wouldn't|couldn't|shouldn't|isn't|aren't|wasn't|weren't|haven't|hasn't|hadn't|ain't|gonna|wanna|gotta)\\b"
    )

    val UNTRANSLATED_EN_MARKER_RE: Regex = Regex(
        "(?i)\\b(the|this|that|these|those|what|where|when|why|who|whom|which|how|you|your|yours|they|their|theirs|we|our|ours|she|her|hers|his|him|is|am|are|was|were|be|been|being|have|has|had|will|would|could|should|shall|might|must|can|cannot|can't|don't|doesn't|didn't|won't|wouldn't|couldn't|shouldn't|isn't|aren't|wasn't|weren't|haven't|hasn't|hadn't|ain't|i'm|i'll|i've|i'd|you're|you'll|you've|we're|we'll|they're|it's|that's|what's|who's|there's|here's|he's|she's|let's|gonna|wanna|gotta|because|although|though|between|without|through|before|after|about|against|around|really|actually|seriously|definitely|probably|maybe|whatever|enough|impossible|unbelievable|wait|please|sorry|thanks|thank|stop|help|never|always|something|nothing|everything|anything|someone|everyone|nobody|going|want|need|know|think|believe|understand|remember|forget|bastard|idiot|fool|right|wrong|here|there|just|only|still|already|again|ever|very|much|more|most|some|many|other|another|same|different|good|bad|not|with|from|for|yeah|nope|goodbye)\\b"
    )
}

