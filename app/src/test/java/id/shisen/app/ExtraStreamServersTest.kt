package id.shisen.app

import android.util.Base64
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.service.AniCrushClient
import id.shisen.app.data.service.AnimetsuClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.service.StreamResolver
import id.shisen.app.data.service.StreamScraperHelper
import id.shisen.app.data.service.VidLinkMalClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class ExtraStreamServersTest {

    @Test
    fun allFourteenNewProvidersAreRegisteredAndHardsubStayAtBottom() {
        val addedSoftsub = listOf(
            StreamProviderFilter.ANIKOTO,
            StreamProviderFilter.ANIMETSU,
            StreamProviderFilter.ANIZONE,
            StreamProviderFilter.REANIME,
            StreamProviderFilter.ANICRUSH,
            StreamProviderFilter.ANIMESUGE,
            StreamProviderFilter.NINEANIME_TV,
            StreamProviderFilter.ANIMEOWL,
            StreamProviderFilter.VIDLINK_MAL
        )
        val addedHardsub = listOf(
            StreamProviderFilter.OPLOVERZ,
            StreamProviderFilter.ANOBOY,
            StreamProviderFilter.NONTONANIME_ID,
            StreamProviderFilter.ANIMEKOMPI,
            StreamProviderFilter.WINBU
        )
        assertEquals(14, addedSoftsub.size + addedHardsub.size)
        val entries = StreamProviderFilter.entries
        addedSoftsub.forEach {
            assertTrue("Missing $it", it in entries)
            assertFalse("Expected softsub: $it", it.isHardsub)
        }
        addedHardsub.forEach {
            assertTrue("Missing $it", it in entries)
            assertTrue("Expected hardsub: $it", it.isHardsub)
        }
        val firstHardsubIdx = entries.indexOfFirst { it.isHardsub }
        assertTrue(firstHardsubIdx > 0)
        for (i in firstHardsubIdx until entries.size) {
            assertTrue("Expected hardsub at end: ${entries[i]}", entries[i].isHardsub)
        }
    }

    @Test
    fun animetsuAndAniCrushAndVidLinkParsersWork() {
        val animetsuJson = """
            {
              "sources": [{"url": "https://cdn.animetsu.cc/ep1.m3u8", "quality": "1080p", "type": "hls"}],
              "subtitles": [{"url": "https://cdn.animetsu.cc/en.vtt", "lang": "English"}],
              "intro": {"start": 10, "end": 95}
            }
        """.trimIndent()
        val src = AnimetsuClient.parseSourcesJson(animetsuJson, "https://animetsu.cc", "zoro")
        assertNotNull(src)
        assertTrue(src!!.isHls)
        assertEquals("Animetsu · Zoro", src.serverName)
        assertEquals(10.0, src.introStartSec, 0.01)

        val crushSearch = """
            {"result":{"movies":[{"id":"abc123","name":"Sousou no Frieren","name_english":"Frieren","type":"TV"}]}}
        """.trimIndent()
        assertEquals("abc123", AniCrushClient.extractMovieId(crushSearch, listOf("Frieren"), "TV"))
        assertTrue(AniCrushClient.extractEpisodeExists("""{"result":{"1-100":[{"number":1},{"number":2}]}}""", 2))
        assertEquals("https://vidlink.pro/anime/5/1/sub", VidLinkMalClient.buildDirectMalUrl(5, 1))
    }

    @Test
    fun helperDecodesBase64IframeBloggerAndZoroAjax() {
        val iframeHtml = """<iframe src="https://player.example.com/e/xyz.m3u8"></iframe>"""
        val b64 = Base64.encodeToString(iframeHtml.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        assertEquals("https://player.example.com/e/xyz.m3u8", StreamScraperHelper.decodeBase64IframeUrl(b64))

        val bloggerHtml = """var VIDEO_CONFIG = {"streams":[{"play_url":"https://lh3.googlevideo.com/v360","format_id":18},{"play_url":"https://lh3.googlevideo.com/v720","format_id":22}]};"""
        assertEquals("https://lh3.googlevideo.com/v720", StreamScraperHelper.extractPlayableFromHtml(bloggerHtml))

        val epHtml = """<a class="ep-item" data-id="991" data-number="1">1</a><a class="ep-item" data-id="992" data-number="2">2</a>"""
        assertEquals("992", StreamScraperHelper.parseZoroEpisodeId(epHtml, 2))
        val srvHtml = """<div class="server-item" data-type="sub" data-id="s1">HD-1</div><div class="server-item" data-type="dub" data-id="d1">HD-2</div>"""
        assertEquals(2, StreamScraperHelper.parseZoroServers(srvHtml).size)
    }

    @Test
    fun sortServerOptionsAndNetworkConfigKeepHardsubLast() {
        val options = listOf(
            StreamServerOption("Winbu · Server 1 (Hardsub ID)", "https://winbu.tv/1.m3u8", "720p", "id"),
            StreamServerOption("Oploverz · HLS (Hardsub ID)", "https://oploverz.org/1.m3u8", "720p", "id"),
            StreamServerOption("Anikoto · HD-1", "https://anikototv.to/1.m3u8", "1080p", "sub"),
            StreamServerOption("Animetsu · Zoro", "https://animetsu.cc/1.m3u8", "1080p", "sub"),
            StreamServerOption("VidLink · Direct MAL", "https://vidlink.pro/1.m3u8", "1080p", "sub")
        )
        val sorted = StreamResolver.sortServerOptions(options)
        assertTrue(sorted.last().isHardsubOption())
        assertTrue(sorted[sorted.lastIndex - 1].isHardsubOption())
        assertFalse(sorted.first().isHardsubOption())
        assertEquals("https://vidlink.pro/", NetworkConfig.resolveAppropriateReferer("vidlink.pro", null, null))
        assertEquals("https://oploverz.org/", NetworkConfig.resolveAppropriateReferer("oploverz.asia", null, null))
        assertEquals("https://anikototv.to/", NetworkConfig.resolveAppropriateReferer("anikoto.to", null, null))
    }
}
