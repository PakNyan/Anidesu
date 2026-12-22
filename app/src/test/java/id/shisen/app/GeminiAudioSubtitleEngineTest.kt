package id.shisen.app

import android.app.Application
import android.media.AudioFormat
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.data.subtitle.AudioAiSubMode
import id.shisen.app.data.subtitle.GeminiAudioSubtitleEngine
import id.shisen.app.data.subtitle.SubtitleManager
import id.shisen.app.ui.player.PlayerUiState
import id.shisen.app.ui.player.SubtitlePickerSheet
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class GeminiAudioSubtitleEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildWavBytesWritesValidRiffWaveHeader() {
        val pcm = ByteArray(3200) // 100ms of 16kHz mono 16-bit
        val wav = GeminiAudioSubtitleEngine.buildWavBytes(pcm, 16_000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM format
        assertEquals(1.toShort(), buf.getShort(22)) // mono
        assertEquals(16_000, buf.getInt(24))
        assertEquals(32_000, buf.getInt(28)) // byte rate
        assertEquals(16.toShort(), buf.getShort(34)) // bits per sample
        assertEquals(pcm.size, buf.getInt(40))
    }

    @Test
    fun downsamplePcmConverts48kStereoTo16kMono() {
        // 48000 Hz stereo for 10ms = 480 frames * 2 channels * 2 bytes = 1920 bytes
        val frames = 480
        val input = ByteBuffer.allocate(frames * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            input.putShort(10_000)
            input.putShort(10_000)
        }
        input.flip()

        val mono16k = GeminiAudioSubtitleEngine.downsamplePcmTo16kMono(
            buffer = input,
            srcSampleRate = 48_000,
            srcChannels = 2,
            encoding = AudioFormat.ENCODING_PCM_16BIT
        )
        // 16000 Hz mono for 10ms = 160 samples = 320 bytes
        assertEquals(320, mono16k.size)
        val outBuf = ByteBuffer.wrap(mono16k).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(9999.toShort().toInt(), outBuf.getShort(0).toInt())
        assertTrue(GeminiAudioSubtitleEngine.computePcm16Rms(mono16k) > 0.2f)
    }

    @Test
    fun parseHlsPlaylistHandlesMasterLowestVariantMediaSegmentsAndEncryption() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1920x1080
            high/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=600000,RESOLUTION=640x360
            low/index.m3u8
        """.trimIndent()
        val masterInfo = GeminiAudioSubtitleEngine.parseHlsPlaylist(master, "https://cdn.example/anime/master.m3u8")
        assertTrue(masterInfo.isMaster)
        assertEquals("https://cdn.example/anime/low/index.m3u8", masterInfo.lowestVariantUrl)

        val media = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:6.0,
            seg_0.m4s
            #EXTINF:4.5,
            seg_1.m4s
        """.trimIndent()
        val mediaInfo = GeminiAudioSubtitleEngine.parseHlsPlaylist(media, "https://cdn.example/anime/low/index.m3u8")
        assertFalse(mediaInfo.isMaster)
        assertFalse(mediaInfo.isEncrypted)
        assertEquals("https://cdn.example/anime/low/init.mp4", mediaInfo.initMapUrl)
        assertEquals(2, mediaInfo.segments.size)
        assertEquals(0L, mediaInfo.segments[0].startMs)
        assertEquals(6_000L, mediaInfo.segments[0].endMs)
        assertEquals(6_000L, mediaInfo.segments[1].startMs)
        assertEquals(10_500L, mediaInfo.segments[1].endMs)
        assertEquals("https://cdn.example/anime/low/seg_1.m4s", mediaInfo.segments[1].url)

        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:5.0,
            seg_0.ts
        """.trimIndent()
        assertTrue(GeminiAudioSubtitleEngine.parseHlsPlaylist(encrypted, "https://cdn.example/ep/index.m3u8").isEncrypted)
    }

    @Test
    fun parseGeminiAudioJsonParsesFencedAndFlexibleTimestampsWithOffset() {
        val raw = """
            ```json
            [
              {"start": "00:05.5", "end": "00:07.8", "text": "Tunggu sebentar!"},
              {"start": 0.4, "end": 2.9, "text": "Siapa kamu?"}
            ]
            ```
        """.trimIndent()
        val cues = GeminiAudioSubtitleEngine.parseGeminiAudioJson(raw, baseOffsetMs = 10_000L, clipDurationMs = 12_000L)
        assertEquals(2, cues.size)
        assertEquals(10_400L, cues[0].startMs)
        assertEquals(12_900L, cues[0].endMs)
        assertEquals("Siapa kamu?", cues[0].text)
        assertEquals(15_500L, cues[1].startMs)
        assertEquals(17_800L, cues[1].endMs)
        assertEquals("Tunggu sebentar!", cues[1].text)
    }

    @Test
    fun subtitleManagerMergesGeneratedAudioCuesWithoutDuplicates() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val manager = SubtitleManager(app)
        var lastLabel = ""
        manager.listener = object : SubtitleManager.Listener {
            override fun onSubtitleStatusChanged(statusText: String?, isLoading: Boolean) = Unit
            override fun onCuesReady(cues: List<SubtitleCue>, modeLabel: String) {
                lastLabel = modeLabel
            }
            override fun onError(message: String) = Unit
        }

        manager.prepareForAudioAiMode(AudioAiSubMode.LOOKAHEAD_BUFFER.id, AudioAiSubMode.LOOKAHEAD_BUFFER.label)
        manager.mergeGeneratedCues(
            listOf(SubtitleCue(10_000L, 12_000L, "Baris kedua")),
            AudioAiSubMode.LOOKAHEAD_BUFFER.label
        )
        manager.mergeGeneratedCues(
            listOf(
                SubtitleCue(1_000L, 3_000L, "Baris pertama"),
                SubtitleCue(10_050L, 12_050L, "Baris kedua (diperbarui)")
            ),
            AudioAiSubMode.LOOKAHEAD_BUFFER.label
        )

        assertEquals(2, manager.currentCues.size)
        assertEquals("Baris pertama", manager.currentCues[0].text)
        assertEquals("Baris kedua (diperbarui)", manager.currentCues[1].text)
        assertEquals(AudioAiSubMode.LOOKAHEAD_BUFFER.label, lastLabel)
    }

    @Test
    fun subtitlePickerShowsBothGeminiAudioMethodsAndPromptsForKeyWhenMissing() {
        var savedKey = ""
        var selectedMode: AudioAiSubMode? = null

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                SubtitlePickerSheet(
                    uiState = PlayerUiState(activeAudioAiMode = AudioAiSubMode.REALTIME_CHUNK),
                    onSelectSmartMergeId = {},
                    onSelectDeepTranslate = {},
                    onSelectGeminiAudioMode = { selectedMode = it },
                    onSaveGeminiKey = { savedKey = it },
                    onSelectTrack = {},
                    onDisableSubtitles = {},
                    onOpenFansubSearch = {},
                    onOpenSyncDialog = {},
                    onOpenStyleDialog = {},
                    onLoadCustomUrl = {},
                    onLoadLocalUri = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sub_option_gemini_audio_realtime").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sub_option_gemini_audio_lookahead").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Buffer Segmen Audio ke Depan").assertIsDisplayed()
        composeRule.onNodeWithTag("sub_option_gemini_audio_lookahead").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gemini_audio_key_input")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextReplacement("AIzaSyTestKey123456")
        composeRule.onNodeWithTag("gemini_audio_key_save_button")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("AIzaSyTestKey123456", savedKey)
        assertEquals(AudioAiSubMode.LOOKAHEAD_BUFFER, selectedMode)
    }
}
