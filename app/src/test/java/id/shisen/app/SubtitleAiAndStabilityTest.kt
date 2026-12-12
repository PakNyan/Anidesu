package id.shisen.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.AudioSpeechSyncEngine
import id.shisen.app.data.subtitle.SubtitleManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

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
}
