package id.shisen.app

import id.shisen.app.data.amv.AmvCut
import id.shisen.app.data.amv.AmvEdl
import id.shisen.app.data.amv.AmvEdlSanitizer
import id.shisen.app.data.amv.AmvFfmpegExporter
import id.shisen.app.data.amv.AudioBeatAnalyzer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmvStudioLogicTest {

    @Test
    fun sanitizerGroundsTimestampsAndEnforcesMinimumClipLength() {
        val raw = AmvEdl(
            projectTitle = "Test AMV",
            bpm = 300,
            cuts = listOf(
                AmvCut(index = 9, section = "unknown", startSec = -2.0, endSec = 0.1, isRapidFlashCut = false, cropFocus = "invalid"),
                AmvCut(index = 2, section = "drop", startSec = 10.0, endSec = 10.2, isRapidFlashCut = true, cropFocus = "upper_center"),
                AmvCut(index = 3, section = "outro", startSec = 50.0, endSec = 99.0, motionIntensity = 15, speedFactor = 9.0)
            )
        )

        val clean = AmvEdlSanitizer.sanitize(raw, maxSourceDurationSec = 30.0)
        assertEquals(220, clean.bpm)
        assertEquals(3, clean.totalCuts)

        // First cut clamped to >=0 and >=0.4s with center crop fallback
        assertEquals(1, clean.cuts[0].index)
        assertEquals(0.0, clean.cuts[0].startSec, 0.01)
        assertTrue(clean.cuts[0].durationSec >= 0.4)
        assertEquals("center", clean.cuts[0].cropFocus)

        // Rapid flash cut may be shorter than 0.4s
        assertEquals(2, clean.cuts[1].index)
        assertEquals(0.2, clean.cuts[1].durationSec, 0.01)
        assertEquals("upper_center", clean.cuts[1].cropFocus)

        // Out-of-bounds cut grounded inside 30.0s video duration
        assertEquals(3, clean.cuts[2].index)
        assertTrue(clean.cuts[2].endSec <= 30.0)
        assertEquals(10, clean.cuts[2].motionIntensity)
        assertEquals(1.35, clean.cuts[2].speedFactor, 0.01)
    }

    @Test
    fun ffmpegExporterGeneratesValidTrimCropConcatAndAudioMuxScript() {
        val edl = AmvEdl(
            projectTitle = "Jujutsu Hype",
            aspectRatio = "9:16",
            bpm = 140,
            spoilerFree = true,
            cuts = listOf(
                AmvCut(index = 1, section = "hook", startSec = 1.5, endSec = 3.2, cropFocus = "upper_center", transition = "hard_cut"),
                AmvCut(index = 2, section = "drop", startSec = 12.0, endSec = 13.4, cropFocus = "center", transition = "flash_white", speedFactor = 1.25)
            )
        )

        val script = AmvFfmpegExporter.buildShellScript(edl, "ep01.mp4", "beat.mp3", "out.mp4")
        assertTrue(script.contains("trim=start=1.50:end=3.20"))
        assertTrue(script.contains("trim=start=12.00:end=13.40"))
        assertTrue(script.contains("scale=1080:1920:force_original_aspect_ratio=increase"))
        assertTrue(script.contains("fade=t=in:st=0:d=0.10:color=white"))
        assertTrue(script.contains("concat=n=2:v=1:a=0[vout]"))
        assertTrue(script.contains("-map 1:a -shortest"))
    }

    @Test
    fun beatAnalyzerDetectsBeatsBpmAndDropsOnPeriodicEnergy() {
        // 50ms windows -> 10 windows = 0.5s per beat (~120 BPM), louder after 4s (index 80)
        val energy = (0 until 160).map { i ->
            val isBeat = (i % 10 == 0)
            when {
                i < 80 -> if (isBeat) 0.45 else 0.12
                else -> if (isBeat) 0.98 else 0.60
            }
        }
        val beats = AudioBeatAnalyzer.detectStrongBeats(energy)
        val bpm = AudioBeatAnalyzer.estimateBpm(beats)
        val drops = AudioBeatAnalyzer.detectDrops(energy)

        assertTrue("Expected detected beats", beats.size >= 6)
        assertTrue("Expected BPM near 120, got $bpm", bpm in 110..130)
        assertTrue("Expected at least one drop", drops.isNotEmpty())
    }

    @Test
    fun strictEdlJsonRoundTripPreservesSchemaKeys() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val edl = AmvEdl(
            projectTitle = "Roundtrip",
            aspectRatio = "9:16",
            bpm = 128,
            spoilerFree = true,
            cuts = listOf(AmvCut(index = 1, section = "hook", startSec = 2.0, endSec = 4.5, durationSec = 2.5))
        )
        val encoded = json.encodeToString(edl)
        assertTrue(encoded.contains("\"project_title\""))
        assertTrue(encoded.contains("\"spoiler_free\""))
        assertTrue(encoded.contains("\"crop_focus\""))
        val decoded = json.decodeFromString<AmvEdl>(encoded)
        assertEquals(edl.projectTitle, decoded.projectTitle)
        assertEquals(edl.cuts.first().startSec, decoded.cuts.first().startSec, 0.001)
    }

    @Test
    fun autocorrelationBpmAndPhaseLockedBeatsStayAlignedWith20msPrecision() {
        // Simulasi lagu 128 BPM (periode 0.46875s ≈ 23.44 jendela @ 20ms) mulai di 0.16s (index 8)
        val winSec = 0.02
        val periodWin = (60.0 / 128.0) / winSec
        val phaseOffsetWin = 8.0
        val count = 1000 // 20 detik
        val low = MutableList(count) { 0.1 }
        val full = MutableList(count) { 0.15 }

        var k = 0
        while (true) {
            val idx = (phaseOffsetWin + k * periodWin).toInt()
            if (idx >= count) break
            low[idx] = 0.98
            full[idx] = 0.95
            if (idx + 1 < count) {
                low[idx + 1] = 0.55
                full[idx + 1] = 0.50
            }
            // Tambah noise hi-hat off-beat di tengah (tidak boleh menipu detektor low-band!)
            val offIdx = (phaseOffsetWin + (k + 0.5) * periodWin).toInt()
            if (offIdx in 0 until count) {
                full[offIdx] = 0.72
            }
            k++
        }

        val onset = AudioBeatAnalyzer.computeCombinedOnset(low, full)
        val bpm = AudioBeatAnalyzer.estimateBpmByAutocorrelation(onset, winSec)
        assertTrue("Expected BPM near 128, got $bpm", bpm in 124..132)

        val beats = AudioBeatAnalyzer.detectPhaseLockedBeats(onset, low, bpm, winSec, ptsOffsetSec = 0.04)
        assertTrue("Expected dense phase-locked beat grid", beats.size >= 35)

        // Pastikan beat pertama jatuh dekat 0.16 + 0.04 = 0.20s (±40ms)
        val firstErr = kotlin.math.abs(beats.first() - 0.20)
        assertTrue("First beat ${beats.first()} must be within 40ms of 0.20s (err=$firstErr)", firstErr <= 0.045)
    }
}
