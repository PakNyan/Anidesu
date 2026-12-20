package id.shisen.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.SubtitleCue
import com.sun.net.httpserver.HttpServer
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.AudioSpeechSyncEngine
import id.shisen.app.data.subtitle.GtxTranslator
import id.shisen.app.data.subtitle.SmartLexicon
import id.shisen.app.data.subtitle.SubtitleManager
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubtitleAiAndStabilityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AudioSpeechSyncEngine.reset()
    }

    @Test
    fun getCurrentSubtitleTextHandlesOverlappingAndShortCues() {
        val manager = SubtitleManager(context)
        val cues = listOf(
            SubtitleCue(startMs = 1000L, endMs = 6000L, text = "Tanda: Gerbang Utama"),
            SubtitleCue(startMs = 2000L, endMs = 3500L, text = "Selamat datang!"),
            SubtitleCue(startMs = 4000L, endMs = 5500L, text = "Ayo masuk sekarang.")
        )
        manager.loadRawCues(cues, "id", "test", "Test")

        assertEquals("Tanda: Gerbang Utama", manager.getCurrentSubtitleText(1500L))
        assertEquals("Tanda: Gerbang Utama\nSelamat datang!", manager.getCurrentSubtitleText(2500L))
        assertEquals("Tanda: Gerbang Utama\nAyo masuk sekarang.", manager.getCurrentSubtitleText(4500L))
        assertEquals("", manager.getCurrentSubtitleText(7000L))
    }

    @Test
    fun clearSubtitleCacheRemovesAllCachedFilesAndResetsSize() {
        val subCache = File(context.cacheDir, "sub_cache").apply { mkdirs() }
        val deepCache = File(context.cacheDir, "sub_deeptranslate").apply { mkdirs() }
        val f1 = File(subCache, "test_gtx.json").apply { writeText("""[{"s":0,"e":1000,"t":"Halo"}]""") }
        val f2 = File(deepCache, "test_deep.cache").apply { writeText("0|1000|Halo") }

        assertTrue(SubtitleManager.getSubtitleCacheSizeBytes(context) >= f1.length() + f2.length())

        val deleted = SubtitleManager.clearSubtitleCache(context)
        assertTrue(deleted >= 2)
        assertFalse(f1.exists())
        assertFalse(f2.exists())
        assertEquals(0L, SubtitleManager.getSubtitleCacheSizeBytes(context))
    }

    @Test
    fun parseIdLinesAcceptsStandardAndAlternativeAiFormats() {
        val raw = """
            1|Halo dunia!
            2. Apa kabarmu hari ini?
            3) Mari kita pergi ke kota.
            [4] Tunggu sebentar!
            **5**: Aku sudah siap.
        """.trimIndent()

        val parsed = AiSubtitleService.parseIdLines(raw, 5)
        assertEquals("Halo dunia!", parsed[1])
        assertEquals("Apa kabarmu hari ini?", parsed[2])
        assertEquals("Mari kita pergi ke kota.", parsed[3])
        assertEquals("Tunggu sebentar!", parsed[4])
        assertEquals("Aku sudah siap.", parsed[5])
    }

    @Test
    fun audioSpeechSyncEngineIgnoresUnsupportedEncodingsAndStaysSafe() {
        AudioSpeechSyncEngine.configureFormat(48000, 2, encoding = 4) // non-PCM16
        val buf = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
        repeat(512) { buf.putShort(2000) }
        buf.flip()

        AudioSpeechSyncEngine.ingestPcm(buf, 1_000_000L)
        assertFalse(AudioSpeechSyncEngine.hasEnoughTelemetry())

        AudioSpeechSyncEngine.configureFormat(48000, 1, encoding = 2) // PCM16
        val pcm = ByteBuffer.allocate(48000 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(48000 * 2) { pcm.putShort(3000) }
        pcm.flip()
        AudioSpeechSyncEngine.ingestPcm(pcm, 1_000_000L)
        assertTrue(AudioSpeechSyncEngine.hasEnoughTelemetry())
    }

    @Test
    fun normalizeEnglishOcrFixesPipeAndLowercaseLPronounsWithoutBreakingDividers() {
        assertEquals("I told you I wasn't lying.", SmartLexicon.normalizeEnglishOcr("| told you | wasn't lying."))
        assertEquals("I'm sorry, I'll go now.", SmartLexicon.normalizeEnglishOcr("|'m sorry, |'ll go now."))
        assertEquals("I'm here and I don't know.", SmartLexicon.normalizeEnglishOcr("l'm here and l don't know."))
        assertEquals("I know what you mean.", SmartLexicon.normalizeEnglishOcr("¦ know what you mean."))
        assertEquals("I... didn't mean it.", SmartLexicon.normalizeEnglishOcr("|... didn't mean it."))
        assertEquals("I'm sure don't stop.", SmartLexicon.normalizeEnglishOcr("I 'm sure don' t stop."))
        assertEquals("Title | Subtitle", SmartLexicon.normalizeEnglishOcr("Title | Subtitle"))
    }

    @Test
    fun sanitizeFansubIdFixesStrayPipeAndStiffPhrasingWhileRespectingFormalScene() {
        assertEquals("Aku nggak tahu.", SmartLexicon.sanitizeFansubId("| nggak tahu .", formalScene = false))
        assertEquals("Tapi aku mau pergi.", SmartLexicon.sanitizeFansubId("Tapi | mau pergi.", formalScene = false))
        assertEquals("Title | Subtitle", SmartLexicon.sanitizeFansubId("Title | Subtitle", formalScene = false))
        assertEquals("Kamu nggak apa-apa?", SmartLexicon.sanitizeFansubId("Apakah kamu baik-baik saja?", formalScene = false))
        assertEquals("Ayo kita pergi.", SmartLexicon.sanitizeFansubId("Mari kita pergi.", formalScene = false))
        assertEquals("Tapi aku capek banget.", SmartLexicon.sanitizeFansubId("Namun saya sangat lelah.", formalScene = false))
        assertEquals("Rasakan ini!", SmartLexicon.sanitizeFansubId("Ambil ini!", formalScene = false))
        assertEquals(
            "Aku tidak tahu, namun kamu sudah siap.",
            SmartLexicon.sanitizeFansubId("Saya tidak tahu, namun Anda sudah siap.", formalScene = true)
        )
        assertEquals(
            "Kamu sudah siap?",
            SmartLexicon.sanitizeFansubId("Anda sudah siap?", formalScene = true)
        )
        assertEquals(
            "Aku tidak tahu.",
            SmartLexicon.sanitizeFansubId("| tidak tahu.", formalScene = true)
        )
    }

    @Test
    fun isLikelyUntranslatedEnglishCatchesSingleWordsAndMixedLines() {
        assertTrue(SmartLexicon.isLikelyUntranslatedEnglish("Wait", "Wait"))
        assertTrue(SmartLexicon.isLikelyUntranslatedEnglish("Please", "Please"))
        assertTrue(SmartLexicon.isLikelyUntranslatedEnglish("Seriously", "Seriously"))
        assertTrue(SmartLexicon.isLikelyUntranslatedEnglish("I really don't know", "Aku really don't know"))
        assertTrue(SmartLexicon.isLikelyUntranslatedEnglish("What is this?", "What is this?"))
        assertFalse(SmartLexicon.isLikelyUntranslatedEnglish("I really don't know", "Aku beneran nggak tahu."))
        assertFalse(SmartLexicon.isLikelyUntranslatedEnglish("I used Passive Skill!", "Aku pakai Passive Skill!"))
        assertFalse(SmartLexicon.isLikelyUntranslatedEnglish("Senpai", "Senpai"))
    }

    @Test
    fun protectedMaskPatternDoesNotMaskOrdinaryEnglishWords() {
        val lookup = HashMap<String, String>()
        val pattern = SmartLexicon.compileSafeGtxMaskPattern(null, lookup)
        val termIdx = HashMap<String, Int>()
        val slots = ArrayList<String>()

        assertEquals(
            "Wait ten minutes and stand back.",
            SmartLexicon.maskProtectedTerms("Wait ten minutes and stand back.", pattern, lookup, termIdx, slots)
        )
        val masked = SmartLexicon.maskProtectedTerms("Use Passive Skill and Bankai!", pattern, lookup, termIdx, slots)
        assertTrue(masked.contains("SX0XZ"))
        assertTrue(masked.contains("SX1XZ"))
        assertEquals("Use Passive Skill and Bankai!", SmartLexicon.unmaskProtectedTerms(masked, slots))
    }

    @Test
    fun gtxTranslatorFallsBackToPlainTextWhenHtmlBatchLeavesEnglish() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        server.createContext("/gtx") { exchange ->
            val body = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val qEncoded = body.substringAfter("q=", "").substringBefore("&")
            val q = URLDecoder.decode(qEncoded, "UTF-8")
            val responseText = if (q.contains("<p id=")) {
                q.replace("Hello friend", "Halo teman")
            } else if (q.contains("I told you")) {
                "Aku sudah bilang padamu"
            } else {
                q
            }
            val json = JSONArray().put(responseText).toString()
            val bytes = json.toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val prevOverride = GtxTranslator.baseEndpointsOverride
        try {
            GtxTranslator.baseEndpointsOverride = arrayOf("http://127.0.0.1:$port/gtx?sl=en&tl=id")
            val cues = listOf(
                SubtitleCue(0L, 1000L, "Hello friend"),
                SubtitleCue(1000L, 2000L, "| told you")
            )
            val translated = GtxTranslator.translateBatchSync(cues)
            assertEquals("Halo teman", translated[0])
            assertEquals("Aku sudah bilang padamu", translated[1])
        } finally {
            GtxTranslator.baseEndpointsOverride = prevOverride
            server.stop(0)
        }
    }

    @Test
    fun parseIdLinesKeepsPipeDividersWhenLeftSideIsNotEnglish() {
        val raw = """
            1|Judul | Subjudul
            2|I didn't know | Aku nggak tahu
        """.trimIndent()
        val parsed = AiSubtitleService.parseIdLines(raw, 2)
        assertEquals("Judul | Subjudul", parsed[1])
        assertEquals("Aku nggak tahu", parsed[2])
    }
}

