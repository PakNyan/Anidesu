package id.shisen.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewmodel.compose.viewModel
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.player.PlayerScreen
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import id.shisen.app.util.PlaybackDataHolder
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class PlayerPortraitLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun seedPlaybackHolder() {
        val anime = Anime(
            id = 21,
            anilistId = 21,
            slug = "test-anidesu-portrait",
            title = "Frieren: Beyond Journey's End",
            totalEpisodes = 3,
            status = "FINISHED",
            format = "TV"
        )
        val episodes = listOf(
            Episode(number = 1, title = "The Journey's End"),
            Episode(number = 2, title = "It Didn't Have to Be Magic"),
            Episode(number = 3, title = "Killing Magic")
        )
        PlaybackDataHolder.currentAnime = anime
        PlaybackDataHolder.currentEpisode = episodes.first()
        PlaybackDataHolder.currentEpisodeList = episodes
    }

    @After
    fun clearHolder() {
        PlaybackDataHolder.currentAnime = null
        PlaybackDataHolder.currentEpisode = null
        PlaybackDataHolder.currentEpisodeList = emptyList()
        PlaybackDataHolder.clearPlayback()
    }

    @Test
    fun opensInPortraitWithAvailableEpisodesBelowAndTogglesFullscreen() {
        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_SHINKANSEN) {
                val vm: PlayerViewModel = viewModel()
                PlayerScreen(
                    viewModel = vm,
                    isInPictureInPicture = false,
                    onEnterPip = {},
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()

        // Default view is portrait with video box on top and available episodes list below
        composeRule.onNodeWithTag("player_portrait_container").assertIsDisplayed()
        composeRule.onNodeWithTag("player_portrait_video_box").assertIsDisplayed()
        composeRule.onNodeWithTag("portrait_watch_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("portrait_anime_title").assertIsDisplayed()
        composeRule.onNodeWithTag("shinkansen_player_control_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("player_episode_item_1").assertIsDisplayed()
        composeRule.onNodeWithTag("player_episode_item_2").assertIsDisplayed()
        composeRule.onNodeWithTag("player_episode_item_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Episode 1", ignoreCase = true).assertIsDisplayed()

        // Clicking an available episode below switches active episode immediately
        composeRule.onNodeWithTag("player_episode_item_2").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_episode_item_2").assertIsDisplayed()

        // Toggle into fullscreen and back to portrait
        composeRule.onNodeWithTag("player_fullscreen_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_fullscreen_container").assertIsDisplayed()

        composeRule.onNodeWithTag("player_fullscreen_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_portrait_container").assertIsDisplayed()
        composeRule.onNodeWithTag("player_episode_item_3").performScrollTo().assertIsDisplayed()
    }
}
