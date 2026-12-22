package id.shisen.app

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.service.AnimeIndoClient
import id.shisen.app.data.service.KickAssAnimeClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.subtitle.AiSubtitleService
import id.shisen.app.ui.player.ServerAndSpeedSheet
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class StreamProviderAndCustomAiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AiSubtitleService.saveKey(context, "")
        AiSubtitleService.saveCustomBaseUrl(context, "")
    }

    @Test
    fun kickAssAnimeParsesSearchEpisodeAndServers() {
        val searchJson = """
            {
              "result": [
                {"slug": "frieren-beyond-journeys-end-1234", "title": "Frieren: Beyond Journey's End", "title_en": "Frieren", "type": "TV"},
                {"slug": "other-show", "title": "Other Show", "type": "OVA"}
              ]
            }
        """.trimIndent()
        val matchedSlug = KickAssAnimeClient.matchShowSlugFromSearchJson(
            searchJson,
            listOf("Frieren: Beyond Journey's End"),
            "TV"
        )
        assertEquals("frieren-beyond-journeys-end-1234", matchedSlug)

        val episodesJson = """
            {
              "result": [
                {"slug": "ep-1-abcd", "episode_number": 1, "episode_string": "1"},
                {"slug": "ep-2-efgh", "episode_number": 2, "episode_string": "2"}
              ]
            }
        """.trimIndent()
        assertEquals("ep-2-efgh", KickAssAnimeClient.extractEpisodeSlugFromJson(episodesJson, 2))

        val epDetailJson = """
            {
              "servers": [
                {"name": "VidStreaming", "shortName": "Vid", "src": "/axplayer?id=abc"},
                {"name": "DuckStreaming", "shortName": "Duck", "src": "//stream.example/embed/xyz"}
              ]
            }
        """.trimIndent()
        val servers = KickAssAnimeClient.parseEpisodeServers(epDetailJson, "https://kickassanime.am")
        assertEquals(2, servers.size)
        assertEquals("VidStreaming", servers[0].name)
        assertEquals("https://kickassanime.am/axplayer?id=abc", servers[0].srcUrl)
        assertEquals("https://stream.example/embed/xyz", servers[1].srcUrl)
    }

    @Test
    fun animeIndoParsesSearchEpisodesAndServerCandidates() {
        val searchHtml = """
            <html><body>
              <div class="list-anime">
                <a href="https://anime-indo.lol/anime/sousou-no-frieren/" title="Sousou no Frieren">Sousou no Frieren</a>
                <a href="https://anime-indo.lol/anime/other-anime/" title="Other Anime">Other Anime</a>
              </div>
            </body></html>
        """.trimIndent()
        val animeUrl = AnimeIndoClient.matchAnimeUrlFromSearchHtml(
            searchHtml,
            "https://anime-indo.lol",
            listOf("Sousou no Frieren", "Frieren")
        )
        assertEquals("https://anime-indo.lol/anime/sousou-no-frieren/", animeUrl)

        val animeHtml = """
            <html><body>
              <div class="episodelist">
                <a href="https://anime-indo.lol/sousou-no-frieren-episode-1/">Episode 1</a>
                <a href="https://anime-indo.lol/sousou-no-frieren-episode-2/">Episode 2</a>
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://anime-indo.lol/sousou-no-frieren-episode-2/",
            AnimeIndoClient.findEpisodeUrlFromHtml(animeHtml, "https://anime-indo.lol/anime/sousou-no-frieren/", 2)
        )

        val epHtml = """
            <html><body>
              <div class="servers">
                <a data-video="https://cdn.example.com/stream.m3u8">B-Tube 1080p</a>
                <a data-src="/embed/player2">Mirror HD</a>
              </div>
            </body></html>
        """.trimIndent()
        val candidates = AnimeIndoClient.parseEpisodeServerCandidates(
            epHtml,
            "https://anime-indo.lol/sousou-no-frieren-episode-2/"
        )
        assertEquals(2, candidates.size)
        assertEquals("B-Tube 1080p" to "https://cdn.example.com/stream.m3u8", candidates[0])
        assertEquals("Mirror HD" to "https://anime-indo.lol/embed/player2", candidates[1])
    }

    @Test
    fun customAiProviderDetectionEndpointNormalizationAndConfigWork() {
        assertFalse(AiSubtitleService.hasAiConfig(context))

        assertEquals(
            AiSubtitleService.Provider.CUSTOM,
            AiSubtitleService.Provider.detect("", "http://192.168.1.10:11434")
        )
        assertEquals(
            AiSubtitleService.Provider.CUSTOM,
            AiSubtitleService.Provider.detect("ollama")
        )

        val ai = AiSubtitleService()
        ai.customBaseUrl = "http://localhost:11434"
        assertEquals(
            "http://localhost:11434/v1/chat/completions",
            ai.getEndpointUrl(AiSubtitleService.Provider.CUSTOM, "")
        )

        ai.customBaseUrl = "https://proxy.example.com/v1/"
        assertEquals(
            "https://proxy.example.com/v1/chat/completions",
            ai.getEndpointUrl(AiSubtitleService.Provider.CUSTOM, "")
        )

        ai.customBaseUrl = "https://proxy.example.com/api/v1/chat/completions"
        assertEquals(
            "https://proxy.example.com/api/v1/chat/completions",
            ai.getEndpointUrl(AiSubtitleService.Provider.CUSTOM, "")
        )

        AiSubtitleService.saveCustomBaseUrl(context, "http://127.0.0.1:11434/v1")
        assertTrue(AiSubtitleService.hasAiConfig(context))
        assertEquals(AiSubtitleService.Provider.CUSTOM, AiSubtitleService.getActiveProvider(context))
    }

    @Test
    fun serverAndSpeedSheetDisplaysAvailableStreamsAndProviders() {
        val servers = listOf(
            StreamServerOption(
                name = "KickAssAnime · VidStreaming",
                url = "https://cdn.kaa/master.m3u8",
                quality = "1080p",
                category = "sub"
            ),
            StreamServerOption(
                name = "AniChan · Akirax",
                url = "https://cdn.anichan/master.m3u8",
                quality = "HD",
                category = "sub"
            )
        )
        var pickedServer: StreamServerOption? = null
        var pickedProvider: StreamProviderFilter? = null

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                ServerAndSpeedSheet(
                    servers = servers,
                    currentServerUrl = servers.first().url,
                    selectedProvider = StreamProviderFilter.AUTO,
                    isResolvingProvider = false,
                    currentSpeed = 1.0f,
                    aspectMode = 0,
                    onSelectServer = { pickedServer = it },
                    onSelectProvider = { pickedProvider = it },
                    onSelectSpeed = {},
                    onToggleAspectMode = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("AVAILABLE STREAMS FOR THIS EPISODE").assertIsDisplayed()
        composeRule.onNodeWithText("KickAssAnime · VidStreaming").assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.onNodeWithText("RESOLVE FROM PROVIDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("KickAssAnime (1080p HLS · Multi-Sub)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Anime-Indo (Sub Indo HLS)").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("provider_option_anime_indo").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(StreamProviderFilter.ANIME_INDO, pickedProvider)

        composeRule.onNodeWithTag("server_option_native_AniChan · Akirax").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(servers[1].url, pickedServer?.url)
    }
}
