package id.shisen.app

import id.shisen.app.data.amv.AmvAspectRatio
import id.shisen.app.data.amv.AmvCut
import id.shisen.app.data.amv.AmvEdl
import id.shisen.app.data.amv.AmvEdlSanitizer
import id.shisen.app.data.amv.AmvHlsClipFetcher
import id.shisen.app.data.amv.AmvMedia3Renderer
import id.shisen.app.data.amv.AnalyzedSceneAnchor
import id.shisen.app.data.amv.EpisodeSkipWindow
import id.shisen.app.data.amv.HlsSegment
import id.shisen.app.data.amv.ParsedHlsPlaylist
import id.shisen.app.data.amv.ResolvedHlsEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class AmvHlsClipFetcherTest {

    @Test
    fun masterPlaylistSelects1080pVariantAndResolvesRelativeUrl() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            720p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080p/index.m3u8
        """.trimIndent()

        val chosen = AmvHlsClipFetcher.parseMasterPlaylistVariant(master, "https://cdn.example.com/anime/master.m3u8")
        assertEquals("https://cdn.example.com/anime/1080p/index.m3u8", chosen)
    }

    @Test
    fun serverRankingPrefersClean1080pSoftsubOverHardsubOrWatermark() {
        val clean1080 = AmvHlsClipFetcher.rankServerCandidate(
            name = "MegaCloud HD-1 (Softsub)",
            quality = "1080p",
            isHardsub = false,
            url = "https://cdn.hianime.example/1080/master.m3u8"
        )
        val hardsub1080 = AmvHlsClipFetcher.rankServerCandidate(
            name = "Otakudesu Hardsub",
            quality = "1080p",
            isHardsub = true,
            url = "https://otakudesu.example/1080/index.m3u8"
        )
        val clean720 = AmvHlsClipFetcher.rankServerCandidate(
            name = "VidPlay HD-2",
            quality = "720p",
            isHardsub = false,
            url = "https://vidplay.example/720/master.m3u8"
        )
        assertTrue(clean1080 > clean720)
        assertTrue(clean720 > hardsub1080)
    }

    @Test
    fun mediaPlaylistParsesFmp4InitSegmentsKeysAndSelectsExactCutRange() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:5
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x0000000000000000000000000000000A
            #EXTINF:4.0,
            seg_10.m4s
            #EXTINF:4.0,
            seg_11.m4s
            #EXTINF:4.0,
            seg_12.m4s
            #EXTINF:4.0,
            seg_13.m4s
        """.trimIndent()

        val parsed = AmvHlsClipFetcher.parseMediaPlaylist(media, "https://cdn.example.com/anime/720p/index.m3u8")
        assertTrue(parsed.isFmp4)
        assertEquals("https://cdn.example.com/anime/720p/init.mp4", parsed.initSegmentUri)
        assertEquals(4, parsed.segments.size)
        assertEquals(16.0, parsed.totalDurationSec, 0.01)
        assertEquals("https://cdn.example.com/anime/720p/key.bin", parsed.segments.first().keyUri)
        assertEquals(10L, parsed.segments.first().sequence)

        // Cut from 5.0s to 7.2s should ONLY download seg_11.m4s (covers 4.0..8.0s)
        val sel = AmvHlsClipFetcher.selectSegmentsForCut(parsed, 5.0, 7.2)
        assertNotNull(sel)
        assertEquals(1, sel!!.segments.size)
        assertEquals("https://cdn.example.com/anime/720p/seg_11.m4s", sel.segments.first().uri)
        assertEquals(1000L, sel.clipStartMs)
        assertEquals(3200L, sel.clipEndMs)

        // Out-of-bounds cut gets safely clamped inside real 16.0s duration
        val clamped = AmvHlsClipFetcher.selectSegmentsForCut(parsed, 99.0, 102.0)
        assertNotNull(clamped)
        assertTrue(clamped!!.clampedEndSec <= 16.0)
    }

    @Test
    fun aes128DecryptsSegmentAccuratelyWithExplicitIvAndSequenceIv() {
        val key = "0123456789abcdef".toByteArray(Charsets.UTF_8)
        val plain = "ANIDESU_HLS_AMV_TEST_PAYLOAD".toByteArray(Charsets.UTF_8)

        // Explicit IV
        val ivHex = "00000000000000000000000000000005"
        val ivBytes = ByteArray(16).apply { this[15] = 5 }
        val enc = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ivBytes))
        }.doFinal(plain)

        val decExplicit = AmvHlsClipFetcher.decryptAes128(enc, key, ivHex, sequence = 99L)
        assertEquals(String(plain), String(decExplicit))

        // Sequence-number IV (RFC 8216 default)
        val decSeq = AmvHlsClipFetcher.decryptAes128(enc, key, ivHex = null, sequence = 5L)
        assertEquals(String(plain), String(decSeq))
    }

    @Test
    fun stripFakeTsPrefixRemovesDisguisedPngHeaderBeforeValidSyncBytes() {
        val fakeHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val tsPayload = ByteArray(188 * 3)
        tsPayload[0] = 0x47
        tsPayload[188] = 0x47
        tsPayload[376] = 0x47
        tsPayload[1] = 0x55

        val combined = fakeHeader + tsPayload
        val cleaned = AmvHlsClipFetcher.stripFakeTsPrefix(combined)
        assertEquals(tsPayload.size, cleaned.size)
        assertEquals(0x47, cleaned[0].toInt() and 0xFF)
        assertEquals(0x55, cleaned[1].toInt() and 0xFF)

        // Clean TS stays untouched
        val alreadyClean = AmvHlsClipFetcher.stripFakeTsPrefix(tsPayload)
        assertEquals(tsPayload.size, alreadyClean.size)
    }

    @Test
    fun rendererTargetDimensionsPreserve1080pAspectRatio() {
        assertEquals(1080 to 1920, AmvMedia3Renderer.computeTargetDimensions(AmvAspectRatio.VERTICAL_9_16))
        assertEquals(1920 to 1080, AmvMedia3Renderer.computeTargetDimensions(AmvAspectRatio.LANDSCAPE_16_9))
        assertEquals(1080 to 1080, AmvMedia3Renderer.computeTargetDimensions(AmvAspectRatio.SQUARE_1_1))
    }

    @Test
    fun edlSanitizerEliminatesOverlappingDuplicateCutsOnSameEpisode() {
        val edl = AmvEdl(
            cuts = listOf(
                AmvCut(index = 1, episodeNumber = 1, startSec = 120.0, endSec = 122.0),
                AmvCut(index = 2, episodeNumber = 1, startSec = 120.5, endSec = 122.5),
                AmvCut(index = 3, episodeNumber = 2, startSec = 120.0, endSec = 122.0)
            )
        )
        val clean = AmvEdlSanitizer.sanitize(
            raw = edl,
            maxSourceDurationSec = 1400.0,
            episodeDurationsSec = mapOf(1 to 1400.0, 2 to 1400.0)
        )
        assertEquals(3, clean.cuts.size)
        val ep1Cuts = clean.cuts.filter { it.episodeNumber == 1 }
        assertEquals(2, ep1Cuts.size)
        assertTrue(ep1Cuts[1].startSec >= ep1Cuts[0].endSec)
    }

    @Test
    fun watermarkAndHardsubFilterBlocksRiskyProvidersAndAllowsCleanSoftsub() {
        assertTrue(AmvHlsClipFetcher.isHardsubOrWatermarked("Otakudesu 1080p", "https://otakudesu.example/a.m3u8", false))
        assertTrue(AmvHlsClipFetcher.isHardsubOrWatermarked("MegaPlay HD", "https://megaplay.example/a.m3u8", false))
        assertTrue(AmvHlsClipFetcher.isHardsubOrWatermarked("AnimeKai", "https://animekai.example/a.m3u8", false))
        assertFalse(AmvHlsClipFetcher.isHardsubOrWatermarked("Miruro 1080p", "https://miruro.example/a.m3u8", false))
        assertFalse(AmvHlsClipFetcher.isHardsubOrWatermarked("AnimePahe Kwik", "https://kwik.example/a.m3u8", false))
        assertFalse(AmvHlsClipFetcher.isHardsubOrWatermarked("AniChan Softsub", "https://anichan.example/a.m3u8", false))
    }

    @Test
    fun opEdExclusionSkipsColdOpenIntroAndEndingSegments() {
        val segments = (0 until 30).map { i ->
            HlsSegment(
                uri = "https://cdn.example.com/seg_$i.ts",
                startSec = i * 50.0,
                durationSec = 50.0,
                sequence = i.toLong()
            )
        }
        val playlist = ParsedHlsPlaylist(totalDurationSec = 1500.0, segments = segments)
        val skip = EpisodeSkipWindow(
            episodeNumber = 1,
            totalDurationSec = 1500.0,
            introStartSec = 120.0,
            introEndSec = 210.0,
            outroStartSec = 1320.0,
            outroEndSec = 1410.0
        )
        val resolved = ResolvedHlsEpisode(
            serverLabel = "Miruro",
            playlist = playlist,
            headers = emptyMap(),
            introStartSec = 120.0,
            introEndSec = 210.0,
            outroStartSec = 1320.0,
            outroEndSec = 1410.0,
            variantHeight = 1080
        )
        val picked = AmvHlsClipFetcher.pickNonOpEdSegments(resolved, skip, count = 10)
        assertTrue(picked.isNotEmpty())
        picked.forEach { seg ->
            assertFalse(
                "Segment ${seg.startSec}..${seg.startSec + seg.durationSec} must not overlap OP/ED",
                skip.overlapsOpOrEd(seg.startSec, seg.startSec + seg.durationSec)
            )
        }
    }

    @Test
    fun edlSanitizerLocksCutsToUniqueAnalyzedAnchorsOutsideOpEd() {
        val skip = EpisodeSkipWindow(
            episodeNumber = 1,
            totalDurationSec = 1400.0,
            introStartSec = 90.0,
            introEndSec = 180.0,
            outroStartSec = 1280.0,
            outroEndSec = 1370.0
        )
        val anchors = listOf(
            AnalyzedSceneAnchor(1, 1, 300.0, 306.0, 303.0),
            AnalyzedSceneAnchor(2, 1, 520.0, 526.0, 523.0),
            AnalyzedSceneAnchor(3, 1, 880.0, 886.0, 883.0)
        )
        val raw = AmvEdl(
            cuts = listOf(
                // Sengaja mengarah ke area OP (100s) dan duplikat 301s
                AmvCut(index = 1, episodeNumber = 1, startSec = 100.0, endSec = 102.0),
                AmvCut(index = 2, episodeNumber = 1, startSec = 301.0, endSec = 303.0),
                AmvCut(index = 3, episodeNumber = 1, startSec = 301.5, endSec = 303.5)
            )
        )
        val clean = AmvEdlSanitizer.sanitize(
            raw = raw,
            maxSourceDurationSec = 1400.0,
            episodeDurationsSec = mapOf(1 to 1400.0),
            skipWindowsByEp = mapOf(1 to skip),
            analyzedAnchors = anchors
        )
        assertEquals(3, clean.cuts.size)
        clean.cuts.forEach { cut ->
            assertFalse(skip.overlapsOpOrEd(cut.startSec, cut.endSec))
            val insideSomeAnchor = anchors.any { a ->
                cut.episodeNumber == a.episodeNumber && cut.startSec >= a.startSec && cut.endSec <= a.endSec
            }
            assertTrue("Cut $cut must be locked inside an analyzed anchor", insideSomeAnchor)
        }
    }

    @Test
    fun edlSanitizerTopsUpShortEdlToMatch60sTargetWithoutOverlapOrOpEd() {
        val skip = EpisodeSkipWindow(
            episodeNumber = 1,
            totalDurationSec = 1400.0,
            introStartSec = 90.0,
            introEndSec = 180.0,
            outroStartSec = 1280.0,
            outroEndSec = 1370.0
        )
        val anchors = (0 until 12).map { i ->
            val start = 220.0 + i * 70.0
            AnalyzedSceneAnchor(
                anchorId = i + 1,
                episodeNumber = 1,
                startSec = start,
                endSec = start + 6.0,
                midSec = start + 3.0
            )
        }
        // Simulasi EDL mentah yang hanya ~21 detik (7 potongan × 3 detik) saat target 60 detik
        val rawCuts = (0 until 7).map { i ->
            val start = 220.0 + i * 70.0
            AmvCut(index = i + 1, episodeNumber = 1, startSec = start, endSec = start + 3.0)
        }
        val clean = AmvEdlSanitizer.sanitize(
            raw = AmvEdl(targetDurationSec = 60.0, cuts = rawCuts),
            maxSourceDurationSec = 1400.0,
            episodeDurationsSec = mapOf(1 to 1400.0),
            skipWindowsByEp = mapOf(1 to skip),
            analyzedAnchors = anchors,
            targetDurationSec = 60.0
        )

        val totalDur = clean.cuts.sumOf { (it.endSec - it.startSec).coerceAtLeast(0.0) }
        assertTrue("Total EDL duration ($totalDur) must be close to 60s", totalDur in 58.0..62.0)
        assertEquals(60.0, clean.targetDurationSec, 0.01)

        // Pastikan bebas OP/ED dan tidak ada overlap di episode yang sama
        clean.cuts.forEach { cut ->
            assertFalse("Cut $cut must not overlap OP/ED", skip.overlapsOpOrEd(cut.startSec, cut.endSec))
        }
        val sorted = clean.cuts.sortedBy { it.startSec }
        for (i in 1 until sorted.size) {
            assertTrue(
                "Cuts must not overlap: ${sorted[i - 1]} vs ${sorted[i]}",
                sorted[i].startSec >= sorted[i - 1].endSec - 0.01
            )
        }
    }

    @Test
    fun opEdFallbackBlocksColdOpenOpAndEndingPreviewWhenAniSkipMissing() {
        val noSkip = EpisodeSkipWindow(episodeNumber = 1, totalDurationSec = 1440.0)
        assertTrue("Cold open/OP at 130s must be blocked", noSkip.overlapsOpOrEd(130.0, 134.0))
        assertTrue("ED at 1290s must be blocked", noSkip.overlapsOpOrEd(1290.0, 1295.0))
        assertFalse("Middle body at 600s must be allowed", noSkip.overlapsOpOrEd(600.0, 604.0))
    }

    @Test
    fun sanitizerEnforcesMinSceneSeparationAndNoIntroOutroRepeat() {
        val raw = AmvEdl(
            cuts = listOf(
                AmvCut(index = 1, episodeNumber = 1, startSec = 300.0, endSec = 302.5, section = "hook"),
                // Sengaja mengulang adegan intro di akhir video
                AmvCut(index = 2, episodeNumber = 1, startSec = 303.0, endSec = 305.5, section = "outro"),
                AmvCut(index = 3, episodeNumber = 1, startSec = 300.2, endSec = 302.2, section = "outro")
            )
        )
        val clean = AmvEdlSanitizer.sanitize(
            raw = raw,
            maxSourceDurationSec = 1420.0,
            episodeDurationsSec = mapOf(1 to 1420.0)
        )
        assertEquals(3, clean.cuts.size)
        val sorted = clean.cuts.sortedBy { it.startSec }
        for (i in 1 until sorted.size) {
            val gap = sorted[i].startSec - sorted[i - 1].endSec
            assertTrue("Scene gap ($gap s) must be >= 12s to avoid repeated shots", gap >= 12.0)
        }
    }

    @Test
    fun sanitizerAlignsCutsToUploadedAudioBeatsAndDifferentiatesStylePresets() {
        val audio = id.shisen.app.data.amv.AmvAudioBeatInfo(
            uriString = "content://audio/test.mp3",
            displayName = "test.mp3",
            durationSec = 120.0,
            sampleRate = 44100,
            estimatedBpm = 128,
            strongBeatsSec = (1..120).map { it * 0.47 }.filter { it <= 118.0 },
            dropTimestampsSec = listOf(42.0, 62.0),
            energyEnvelope = List(64) { 0.5 }
        )
        val baseEdl = AmvEdl(
            cuts = listOf(
                AmvCut(index = 1, episodeNumber = 1, startSec = 300.0, endSec = 302.0),
                AmvCut(index = 2, episodeNumber = 1, startSec = 420.0, endSec = 422.0),
                AmvCut(index = 3, episodeNumber = 1, startSec = 540.0, endSec = 542.0)
            )
        )
        val phonk = AmvEdlSanitizer.sanitize(
            raw = baseEdl,
            maxSourceDurationSec = 1420.0,
            episodeDurationsSec = mapOf(1 to 1420.0, 2 to 1420.0),
            targetDurationSec = 30.0,
            stylePreset = id.shisen.app.data.amv.AmvStylePreset.PHONK_FAST,
            audioBeatInfo = audio,
            audioTrimStartSec = 30.0,
            audioTrimEndSec = 60.0
        )
        val emotional = AmvEdlSanitizer.sanitize(
            raw = baseEdl,
            maxSourceDurationSec = 1420.0,
            episodeDurationsSec = mapOf(1 to 1420.0, 2 to 1420.0),
            targetDurationSec = 30.0,
            stylePreset = id.shisen.app.data.amv.AmvStylePreset.EMOTIONAL,
            audioBeatInfo = audio,
            audioTrimStartSec = 30.0,
            audioTrimEndSec = 60.0
        )
        assertTrue(
            "Phonk (${phonk.totalCuts} cuts) must cut significantly faster than Emotional (${emotional.totalCuts} cuts)",
            phonk.totalCuts > emotional.totalCuts
        )
        assertTrue("Phonk transition must match aggressive palette", phonk.cuts.all { it.transition in setOf("glitch", "flash_white", "speed_ramp", "zoom_punch") })
        assertTrue("Emotional transition must match smooth palette", emotional.cuts.all { it.transition in setOf("crossfade", "hard_cut") })
        assertTrue("Phonk total duration must match 30s trimmed audio", phonk.cuts.sumOf { it.durationSec } in 28.5..31.5)
        assertTrue("Emotional total duration must match 30s trimmed audio", emotional.cuts.sumOf { it.durationSec } in 28.5..31.5)
        assertTrue("Drop at 12s relative (42s - 30s) must be aligned on cut boundary", phonk.cuts.any { it.beatSyncType == "drop" })
    }

    @Test
    fun sanitizerOrdersEpisodesAndTimestampsChronologicallyWithoutBreakingBeatDurations() {
        val raw = AmvEdl(
            cuts = listOf(
                AmvCut(index = 1, episodeNumber = 3, startSec = 500.0, endSec = 501.2, durationSec = 1.2, beatSyncType = "downbeat"),
                AmvCut(index = 2, episodeNumber = 1, startSec = 600.0, endSec = 602.0, durationSec = 2.0, beatSyncType = "snare"),
                AmvCut(index = 3, episodeNumber = 2, startSec = 350.0, endSec = 350.9, durationSec = 0.9, beatSyncType = "drop"),
                AmvCut(index = 4, episodeNumber = 1, startSec = 260.0, endSec = 261.5, durationSec = 1.5, beatSyncType = "atmosphere")
            )
        )
        val clean = AmvEdlSanitizer.sanitize(
            raw = raw,
            maxSourceDurationSec = 1420.0,
            episodeDurationsSec = mapOf(1 to 1420.0, 2 to 1420.0, 3 to 1420.0)
        )
        assertEquals(4, clean.cuts.size)
        // Harus urut strictly Episode 1 -> Episode 1 (lebih lambat) -> Episode 2 -> Episode 3
        assertEquals(listOf(1, 1, 2, 3), clean.cuts.map { it.episodeNumber })
        assertTrue(
            "Inside Ep 1, second cut start (${clean.cuts[1].startSec}) must be strictly after first cut end (${clean.cuts[0].endSec})",
            clean.cuts[1].startSec >= clean.cuts[0].endSec
        )
    }
}
