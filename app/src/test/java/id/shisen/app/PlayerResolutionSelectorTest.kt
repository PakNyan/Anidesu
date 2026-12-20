package id.shisen.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.ui.player.PlayerUiState
import id.shisen.app.ui.player.PortraitWatchContent
import id.shisen.app.ui.player.ResolutionChoice
import id.shisen.app.ui.player.computeResolutionChoices
import id.shisen.app.ui.player.parseResolutionHeight
import id.shisen.app.ui.player.serverFamilyKey
import id.shisen.app.ui.theme.ShisenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class PlayerResolutionSelectorTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun separateResolutionOptionsGroupByServerFamilyAndCategory() {
        val pahe720 = StreamServerOption("AnimePahe · Kwik 720p", "https://cdn.example/720.m3u8", "720p", "sub", isHls = true)
        val pahe1080 = StreamServerOption("AnimePahe · Kwik 1080p", "https://cdn.example/1080.m3u8", "1080p", "sub", isHls = true)
        val pahe360 = StreamServerOption("AnimePahe · Kwik 360p", "https://cdn.example/360.m3u8", "360p", "sub", isHls = true)
        val paheDub480 = StreamServerOption("AnimePahe · Kwik 480p", "https://cdn.example/dub480.m3u8", "480p", "dub", isHls = true)
        val otherServer480 = StreamServerOption("Otakudesu · Mirror 480p", "https://other.example/480.mp4", "480p", "sub", isHls = false)

        val source = StreamSource(
            url = pahe720.url,
            isHls = true,
            quality = "720p",
            serverName = pahe720.name,
            tierLabel = pahe720.name,
            alternateServers = listOf(pahe720, pahe1080, pahe360, paheDub480, otherServer480)
        )

        val choices = computeResolutionChoices(source, adaptiveHeights = listOf(720))
        assertEquals(listOf("1080p", "720p", "360p"), choices.map { it.label })
        assertEquals(pahe1080.url, choices.first().serverOption?.url)
        assertEquals("animepahe", serverFamilyKey("AnimePahe · Kwik 720p"))
        assertNull(parseResolutionHeight("Auto"))
        assertNull(parseResolutionHeight("HD"))
    }

    @Test
    fun adaptiveHlsHeightsProduceAutoPlusDescendingChoicesAndTakePriority() {
        val srv1 = StreamServerOption("HiAnime · HD-1", "https://hls.example/master.m3u8", "1080p", "sub", isHls = true)
        val srv2 = StreamServerOption("HiAnime · HD-2", "https://hls2.example/master.m3u8", "720p", "sub", isHls = true)
        val source = StreamSource(
            url = srv1.url,
            isHls = true,
            quality = "1080p",
            serverName = srv1.name,
            tierLabel = srv1.name,
            alternateServers = listOf(srv1, srv2)
        )

        val choices = computeResolutionChoices(source, adaptiveHeights = listOf(480, 1080, 720, 720, 360))
        assertEquals(listOf("Auto", "1080p", "720p", "480p", "360p"), choices.map { it.label })
        assertNull(choices[0].heightPx)
        assertNull(choices[0].serverOption)
        assertEquals(1080, choices[1].heightPx)
        assertNull(choices[1].serverOption)
    }

    @Test
    fun singleResolutionWithoutAdaptiveChoicesReturnsEmptyList() {
        val onlyOne = StreamServerOption("Otakudesu · Direct", "https://ota.example/720.mp4", "720p", "id", isHls = false)
        val otherProvider = StreamServerOption("Samehadaku · Blogger", "https://same.example/480.mp4", "480p", "id", isHls = false)
        val source = StreamSource(
            url = onlyOne.url,
            isHls = false,
            quality = "720p",
            serverName = onlyOne.name,
            tierLabel = onlyOne.name,
            alternateServers = listOf(onlyOne, otherProvider)
        )

        assertTrue(computeResolutionChoices(source, adaptiveHeights = emptyList()).isEmpty())
        assertTrue(computeResolutionChoices(source, adaptiveHeights = listOf(720)).isEmpty())
    }

    @Test
    fun portraitWatchContentShowsResolutionButtonWithoutRedundantTopBar() {
        var qualitySheetOpened = false
        val ep1 = Episode(1, "Episode 1")
        val state = PlayerUiState(
            anime = Anime(title = "Demo Anime", totalEpisodes = 1),
            episode = ep1,
            episodes = listOf(ep1),
            isResolvingStream = false,
            streamSource = StreamSource(
                url = "https://hls.example/master.m3u8",
                isHls = true,
                quality = "Auto",
                serverName = "HiAnime · HD-1",
                tierLabel = "HiAnime · HD-1"
            ),
            adaptiveVideoHeights = listOf(1080, 720, 480)
        )

        composeRule.setContent {
            ShisenTheme {
                PortraitWatchContent(
                    uiState = state,
                    watchedEpisodes = emptySet(),
                    progressMap = emptyMap(),
                    onSelectEpisode = {},
                    onPreviousEpisode = {},
                    onNextEpisode = {},
                    onOpenSubtitleSheet = {},
                    onOpenServerSpeedSheet = {},
                    onOpenQualitySheet = { qualitySheetOpened = true },
                    onEnterFullscreen = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_resolution_row").assertDoesNotExist()
        composeRule.onNodeWithTag("portrait_quality_button").assertIsDisplayed().performClick()
        assertTrue(qualitySheetOpened)
    }

    @Test
    fun portraitWatchContentHidesResolutionBarAndButtonWhenNoChoicesExist() {
        val ep1 = Episode(1, "Episode 1")
        val state = PlayerUiState(
            anime = Anime(title = "Demo Anime", totalEpisodes = 1),
            episode = ep1,
            episodes = listOf(ep1),
            isResolvingStream = false,
            streamSource = StreamSource(
                url = "https://cdn.example/single.mp4",
                isHls = false,
                quality = "720p",
                serverName = "Direct · MP4",
                tierLabel = "Direct · MP4"
            ),
            adaptiveVideoHeights = listOf(720)
        )

        composeRule.setContent {
            ShisenTheme {
                PortraitWatchContent(
                    uiState = state,
                    watchedEpisodes = emptySet(),
                    progressMap = emptyMap(),
                    onSelectEpisode = {},
                    onPreviousEpisode = {},
                    onNextEpisode = {},
                    onOpenSubtitleSheet = {},
                    onOpenServerSpeedSheet = {},
                    onOpenQualitySheet = {},
                    onEnterFullscreen = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_resolution_row").assertDoesNotExist()
        composeRule.onNodeWithTag("portrait_quality_button").assertDoesNotExist()
    }
}
