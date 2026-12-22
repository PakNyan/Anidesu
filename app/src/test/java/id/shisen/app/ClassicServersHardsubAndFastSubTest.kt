package id.shisen.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.service.AnimeKaiClient
import id.shisen.app.data.service.GogoAnitakuClient
import id.shisen.app.data.service.InternetArchiveClient
import id.shisen.app.data.service.KaidoClient
import id.shisen.app.data.service.KuramanimeClient
import id.shisen.app.data.service.MiruroClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.service.StreamResolver
import id.shisen.app.data.subtitle.GtxTranslator
import id.shisen.app.ui.player.ServerAndSpeedSheet
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class ClassicServersHardsubAndFastSubTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun gtxTranslatorUsesFastFirstBatchAndStreamsProgressiveResults() {
        val ranges = GtxTranslator.computeBatchRanges(45)
        assertEquals(listOf(0 until 10, 10 until 40, 40 until 45), ranges)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/translate") { exchange ->
            val rawBody = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val qEncoded = rawBody.substringAfter("q=", "")
            val qHtml = URLDecoder.decode(qEncoded, "UTF-8")
            val translatedHtml = qHtml.replace("Line ", "Baris ")
            val payload = JSONArray().apply {
                put(JSONArray().put(JSONArray().put(translatedHtml).put(qHtml)))
            }.toString()
            val bytes = payload.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        val prevOverride = GtxTranslator.baseEndpointsOverride
        val appCtx = ApplicationProvider.getApplicationContext<android.app.Application>()
        try {
            val port = server.address.port
            GtxTranslator.baseEndpointsOverride = arrayOf("http://127.0.0.1:$port/translate?sl=en&tl=id")
            val inputCues = (1..25).map { i ->
                SubtitleCue(startMs = i * 1000L, endMs = i * 1000L + 800L, text = "Line $i")
            }
            var firstBatchPartialCount = -1
            val doneLatch = CountDownLatch(1)
            var finalCues: List<SubtitleCue> = emptyList()

            GtxTranslator.translateAsync(
                context = appCtx,
                sourceIdentifier = "fast_batch_test_${System.nanoTime()}",
                cues = inputCues,
                forceRefresh = true,
                callback = object : GtxTranslator.TranslateCallback {
                    override fun onProgress(progress: Int, total: Int) {}

                    override fun onPartialSuccess(partialCues: List<SubtitleCue>) {
                        if (firstBatchPartialCount == -1 && partialCues.isNotEmpty()) {
                            firstBatchPartialCount = partialCues.size
                        }
                    }

                    override fun onSuccess(translatedCues: List<SubtitleCue>) {
                        finalCues = translatedCues
                        doneLatch.countDown()
                    }

                    override fun onError(error: String) {
                        doneLatch.countDown()
                    }
                }
            )

            assertTrue("Translation timed out", doneLatch.await(5, TimeUnit.SECONDS))
            assertTrue("Expected fast-start partial batch <= 25 cues, got $firstBatchPartialCount", firstBatchPartialCount in 1..25)
            assertEquals(25, finalCues.size)
            assertTrue(finalCues.all { it.text.startsWith("Baris ") })
        } finally {
            GtxTranslator.baseEndpointsOverride = prevOverride
            server.stop(0)
        }
    }

    @Test
    fun gogoAnitakuParsesClassicSeriesMovieAndDecryptsAesAjax() {
        val searchHtml = """
            <ul class="items">
              <li>
                <p class="name"><a href="/category/cowboy-bebop" title="Cowboy Bebop">Cowboy Bebop</a></p>
                <p class="released">Released: 1998</p>
              </li>
              <li>
                <p class="name"><a href="/category/cowboy-bebop-tengoku-no-tobira" title="Cowboy Bebop: Tengoku no Tobira Movie">Cowboy Bebop: Tengoku no Tobira</a></p>
                <p class="released">Movie 2001</p>
              </li>
            </ul>
        """.trimIndent()
        val seriesUrl = GogoAnitakuClient.matchAnimeUrlFromSearchHtml(
            searchHtml, "https://anitaku.bz", listOf("Cowboy Bebop"), "TV"
        )
        assertEquals("https://anitaku.bz/category/cowboy-bebop", seriesUrl)

        val movieUrl = GogoAnitakuClient.matchAnimeUrlFromSearchHtml(
            searchHtml, "https://anitaku.bz", listOf("Cowboy Bebop: Tengoku no Tobira"), "MOVIE"
        )
        assertEquals("https://anitaku.bz/category/cowboy-bebop-tengoku-no-tobira", movieUrl)

        val ajaxListHtml = """
            <ul id="episode_related">
              <li><a href="/cowboy-bebop-movie-episode-1"><div class="name">EP 1</div></a></li>
            </ul>
        """.trimIndent()
        assertEquals(
            "https://anitaku.bz/cowboy-bebop-movie-episode-1",
            GogoAnitakuClient.parseEpisodeUrlFromAjaxList(ajaxListHtml, "https://anitaku.bz", 1, isMovie = true)
        )

        val payloadJson = """{"source":[{"file":"https://cdn.gogocdn.net/hls/bebop.m3u8","label":"1080 P","type":"hls"}]}"""
        val encResponse = GogoAnitakuClient.encryptAesCbc(payloadJson, GogoAnitakuClient.DEFAULT_KEY2, GogoAnitakuClient.DEFAULT_IV)
        assertNotNull(encResponse)
        val decrypted = GogoAnitakuClient.decryptAesCbc(encResponse!!, GogoAnitakuClient.DEFAULT_KEY2, GogoAnitakuClient.DEFAULT_IV)
        val parsed = GogoAnitakuClient.parseEncryptAjaxJson(decrypted.orEmpty(), "https://playtaku.net")
        assertEquals(1, parsed.size)
        assertEquals("https://cdn.gogocdn.net/hls/bebop.m3u8", parsed[0].url)
        assertTrue(parsed[0].isHls)
    }

    @Test
    fun kaidoAnimeKaiMiruroAndKuramanimeParsersWorkForClassicAndMovies() {
        val kaidoEpHtml = """
            <a class="ssl-item ep-item" data-number="1" data-id="ep-9901">1</a>
            <a class="ssl-item ep-item" data-number="2" data-id="ep-9902">2</a>
        """.trimIndent()
        assertEquals("ep-9902", KaidoClient.extractEpisodeId(kaidoEpHtml, 2))

        val kaidoServersHtml = """
            <div class="servers-sub">
              <div class="server-item" data-id="srv1">Vidstreaming</div>
            </div>
            <div class="servers-dub">
              <div class="server-item" data-id="srv2">MegaCloud</div>
            </div>
        """.trimIndent()
        val kaidoServers = KaidoClient.parseServers(kaidoServersHtml)
        assertEquals(2, kaidoServers.size)
        assertEquals("sub", kaidoServers[0].category)
        assertEquals("dub", kaidoServers[1].category)

        val kaiHtml = """<div class="rate-box" data-ani-id="kai-1988"></div>"""
        assertEquals("kai-1988", AnimeKaiClient.extractAniId(kaiHtml))
        val kaiEpHtml = """<ul class="range"><li><a num="1" token="tok-akira">1</a></li></ul>"""
        assertEquals("tok-akira", AnimeKaiClient.extractEpisodeToken(kaiEpHtml, 1))
        val kaiSrvHtml = """
            <div class="server-items" data-id="softsub">
              <span class="server" data-lid="l1">Server 1</span>
            </div>
            <div class="server-items" data-id="sub">
              <span class="server" data-lid="l2">Server 2</span>
            </div>
        """.trimIndent()
        val kaiSrvs = AnimeKaiClient.parseServerItems(kaiSrvHtml)
        assertEquals(2, kaiSrvs.size)
        assertFalse(kaiSrvs[0].isHardsub)
        assertTrue(kaiSrvs[1].isHardsub)

        val miruroEpsJson = """
            {
              "providers": {
                "zoro": {
                  "episodes": {
                    "sub": [{"number": 1, "id": "neon-genesis-ep-1"}]
                  }
                }
              }
            }
        """.trimIndent()
        val miruroEps = MiruroClient.extractEpisodeIdsByProvider(miruroEpsJson, 1)
        assertEquals(listOf("zoro" to "neon-genesis-ep-1"), miruroEps)

        val miruroSrcJson = """
            {
              "streams": [{"url": "https://cdn.miruro.tv/hls/eva1.m3u8", "quality": "1080p", "type": "hls"}],
              "subtitles": [{"url": "https://cdn.miruro.tv/subs/eva1.vtt", "lang": "English"}]
            }
        """.trimIndent()
        val miruroSrc = MiruroClient.parseSourcesJson(miruroSrcJson, "https://www.miruro.tv", "zoro")
        assertNotNull(miruroSrc)
        assertEquals("https://cdn.miruro.tv/hls/eva1.m3u8", miruroSrc!!.url)
        assertEquals("en", miruroSrc.subtitles[0].lang)

        val kuramaSearch = """
            <div class="product__item">
              <div class="product__item__text">
                <h5><a href="/anime/32/akira">Akira Movie</a></h5>
                <ul><li>Movie</li></ul>
              </div>
            </div>
        """.trimIndent()
        assertEquals(
            "https://kuramanime.tel/anime/32/akira",
            KuramanimeClient.matchAnimeUrlFromSearchHtml(kuramaSearch, "https://kuramanime.tel", listOf("Akira"), "MOVIE")
        )

        val archiveMeta = """
            {
              "files": [
                {"name": "akira_1988.mp4"},
                {"name": "akira_1988_hls.m3u8"}
              ]
            }
        """.trimIndent()
        val archiveOpts = InternetArchiveClient.parseArchiveMediaFiles(archiveMeta, "akira-1988", 1, isMovie = true)
        assertEquals(2, archiveOpts.size)
        assertTrue(archiveOpts[0].isHls)
        assertEquals("Archive.org · HLS", archiveOpts[0].name)
        assertTrue(InternetArchiveClient.isClassicOrMovieAnime(Anime(title = "Akira", format = "MOVIE", seasonYear = 1988)))
    }

    @Test
    fun streamResolverPlacesHardsubStrictlyAtTheBottomAndLastInProviderList() {
        val sources = listOf(
            StreamSource(
                url = "https://ww2.otakudesu.biz/stream/ep1.m3u8",
                serverName = "Otakudesu · Putarin (Sub Indo)",
                tierLabel = "Otakudesu · Putarin (Sub Indo)"
            ),
            StreamSource(
                url = "https://megaplay.buzz/hls/ep1.m3u8",
                serverName = "MegaPlay HD",
                tierLabel = "MegaPlay HD"
            ),
            StreamSource(
                url = "https://samehadaku.email/hls/ep1.m3u8",
                serverName = "Samehadaku · Wibufile",
                tierLabel = "Samehadaku · Wibufile",
                alternateServers = listOf(
                    StreamServerOption(
                        name = "Anime-Indo · Mirror 1",
                        url = "https://anime-indo.lol/hls/1.m3u8",
                        category = "id"
                    ),
                    StreamServerOption(
                        name = "Kuramanime · KuroStream (Hardsub ID)",
                        url = "https://kuramanime.tel/hls/1.mp4",
                        category = "id"
                    ),
                    StreamServerOption(
                        name = "AnimeKai · Server 1 (Hardsub)",
                        url = "https://animekai.to/hardsub/1.m3u8",
                        category = "sub"
                    )
                )
            ),
            StreamSource(
                url = "https://cdn.miruro.tv/hls/ep1.m3u8",
                serverName = "Miruro · Zoro",
                tierLabel = "Miruro · Zoro"
            ),
            StreamSource(
                url = "https://playtaku.net/hls/ep1.m3u8",
                serverName = "Gogoanime · Vidstreaming",
                tierLabel = "Gogoanime · Vidstreaming"
            ),
            StreamSource(
                url = "https://hianime.at/dub/ep1.m3u8",
                serverName = "HiAnime · Dub",
                tierLabel = "HiAnime · Dub"
            ),
            StreamSource(
                url = "https://animekai.to/softsub/ep1.m3u8",
                serverName = "AnimeKai · Server 1 (Softsub)",
                tierLabel = "AnimeKai · Server 1 (Softsub)"
            )
        )

        val sorted = StreamResolver.collectAlternates(sources)
        val firstHardsubIdx = sorted.indexOfFirst { it.isHardsubOption() }
        assertTrue("Expected hardsub servers in sorted list", firstHardsubIdx >= 0)
        // Semua item sebelum firstHardsubIdx harus non-hardsub, dan semua item mulai firstHardsubIdx ke bawah harus hardsub
        for (i in 0 until firstHardsubIdx) {
            assertFalse("Unexpected hardsub before index $firstHardsubIdx: ${sorted[i].name}", sorted[i].isHardsubOption())
        }
        for (i in firstHardsubIdx until sorted.size) {
            assertTrue("Expected hardsub at bottom index $i, got ${sorted[i].name}", sorted[i].isHardsubOption())
        }
        // Pastikan MegaPlay berada di atas semua hardsub dan di bawah softsub reguler
        val megaIdx = sorted.indexOfFirst { it.name.contains("MegaPlay", true) }
        assertTrue("Expected MegaPlay after Softsub/Dub and before Hardsub", megaIdx in 1 until firstHardsubIdx)

        // Pastikan seluruh provider hardsub berada di paling akhir enum StreamProviderFilter
        val filters = StreamProviderFilter.entries
        val firstHardsubFilterIdx = filters.indexOfFirst { it.isHardsub }
        assertTrue(firstHardsubFilterIdx > 0)
        for (i in firstHardsubFilterIdx until filters.size) {
            assertTrue("Expected hardsub provider at end: ${filters[i]}", filters[i].isHardsub)
        }
        assertEquals("https://anitaku.bz/", NetworkConfig.resolveAppropriateReferer("gogocdn.co", null, null))
        assertEquals("https://www.miruro.tv/", NetworkConfig.resolveAppropriateReferer("miruro.tv", null, null))
    }

    @Test
    fun serverAndSpeedSheetDisplaysClassicProvidersAndBottomHardsubBadge() {
        val rawUnordered = listOf(
            StreamServerOption(
                name = "Kuramanime · KuroStream (Hardsub ID)",
                url = "https://kuramanime.tel/1.m3u8",
                quality = "720p",
                category = "id"
            ),
            StreamServerOption(
                name = "Miruro · Zoro",
                url = "https://cdn.miruro.tv/1.m3u8",
                quality = "1080p",
                category = "sub"
            )
        )

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                ServerAndSpeedSheet(
                    servers = rawUnordered,
                    currentServerUrl = "https://cdn.miruro.tv/1.m3u8",
                    selectedProvider = StreamProviderFilter.AUTO,
                    isResolvingProvider = false,
                    currentSpeed = 1.0f,
                    aspectMode = 0,
                    onSelectServer = {},
                    onSelectProvider = {},
                    onSelectSpeed = {},
                    onToggleAspectMode = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("server_option_native_Miruro · Zoro").assertIsDisplayed()
        composeRule.onNodeWithTag("server_option_native_Kuramanime · KuroStream (Hardsub ID)").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Hardsub").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("Miruro (Direct AniList · Klasik & Movie HLS)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Anitaku / Gogoanime (Arsip Klasik & Movie HLS)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Kuramanime (Sub Indo · Klasik & Movie Hardsub)").performScrollTo().assertIsDisplayed()
    }
}
