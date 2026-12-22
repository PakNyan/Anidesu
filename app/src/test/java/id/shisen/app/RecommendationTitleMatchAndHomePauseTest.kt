package id.shisen.app

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.home.HeroSpotlightCarousel
import id.shisen.app.ui.player.PlayerScreen
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AnimeRecommender
import id.shisen.app.util.AppSettings
import id.shisen.app.util.MatchCandidate
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.TitleMatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class RecommendationTitleMatchAndHomePauseTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        PlaybackDataHolder.currentAnime = null
        PlaybackDataHolder.currentEpisode = null
        PlaybackDataHolder.currentEpisodeList = emptyList()
        PlaybackDataHolder.clearPlayback()
    }

    @Test
    fun recommenderRanksUnwatchedAnimeMatchingHistoryGenresAndYear() {
        val watched = listOf(
            Anime(
                id = 10,
                anilistId = 10,
                slug = "konosuba-10",
                title = "KONOSUBA",
                genres = listOf("Comedy", "Fantasy", "Adventure"),
                seasonYear = 2016
            )
        )
        val candidates = listOf(
            // Already watched -> excluded
            Anime(
                id = 10,
                anilistId = 10,
                slug = "konosuba-10",
                title = "KONOSUBA",
                score = 9.0,
                genres = listOf("Comedy", "Fantasy"),
                seasonYear = 2016
            ),
            // Unrelated genre & distant year -> lower rank
            Anime(
                id = 20,
                anilistId = 20,
                slug = "sports-drama-20",
                title = "Classic Sports",
                score = 8.9,
                genres = listOf("Sports", "Drama"),
                seasonYear = 1995
            ),
            // Same genres + matching release year -> top rank
            Anime(
                id = 30,
                anilistId = 30,
                slug = "rezero-30",
                title = "Re:ZERO",
                score = 8.4,
                genres = listOf("Fantasy", "Adventure", "Comedy"),
                seasonYear = 2016
            )
        )

        val profile = AnimeRecommender.buildProfile(watched)
        assertTrue(profile.topGenres.containsAll(listOf("Comedy", "Fantasy", "Adventure")))
        assertEquals(2016, profile.targetYear)

        val ranked = AnimeRecommender.rankRecommendations(candidates, profile, safeMode = true)
        assertEquals(2, ranked.size)
        assertEquals("rezero-30", ranked.first().slug)
    }

    @Test
    fun framelessHeroCarouselDisplaysPersonalizedLabelAndLargeArtwork() {
        val recs = listOf(
            Anime(
                id = 30,
                anilistId = 30,
                slug = "rezero-30",
                title = "Re:ZERO -Starting Life in Another World-",
                score = 8.4,
                genres = listOf("Fantasy", "Adventure"),
                seasonYear = 2016
            )
        )
        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                HeroSpotlightCarousel(
                    items = recs,
                    isPersonalized = true,
                    onAnimeClick = {},
                    onWatchNow = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hero_recommendation_carousel").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_recommendation_label", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("REKOMENDASI UNTUKMU", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hero_card_0").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_play_button_0").assertIsDisplayed()
        composeRule.onNodeWithText("Re:ZERO -Starting Life in Another World-", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun titleMatcherPrefersExactKonosubaTvOverSpinoffsAndRejectsWrongAnime() {
        val queries = listOf(
            "KONOSUBA -God's blessing on this wonderful world!",
            "Kono Subarashii Sekai ni Shukufuku wo!"
        )
        val candidates = listOf(
            MatchCandidate(
                primaryTitle = "KonoSuba: An Explosion on This Wonderful World!",
                alternateTitles = listOf("Kono Subarashii Sekai ni Bakuen wo!"),
                format = "TV"
            ),
            MatchCandidate(
                primaryTitle = "KonoSuba: God's Blessing on This Wonderful World! Legend of Crimson",
                format = "MOVIE"
            ),
            MatchCandidate(
                primaryTitle = "KonoSuba: God's Blessing on This Wonderful World! 2",
                format = "TV"
            ),
            MatchCandidate(
                primaryTitle = "KonoSuba: God's Blessing on This Wonderful World!",
                alternateTitles = listOf("Kono Subarashii Sekai ni Shukufuku wo!"),
                format = "TV"
            )
        )

        val matchedIndex = TitleMatcher.findBestAnimeMatchIndex(
            queries = queries,
            targetFormat = "TV",
            candidates = candidates,
            minScore = 0.54
        )
        assertEquals(3, matchedIndex)

        // Completely unrelated search candidates must return -1, never index 0
        val wrongIndex = TitleMatcher.findBestAnimeMatchIndex(
            queries = queries,
            targetFormat = "TV",
            candidates = listOf(
                MatchCandidate("One Piece", format = "TV"),
                MatchCandidate("World Trigger", format = "TV")
            ),
            minScore = 0.54
        )
        assertEquals(-1, wrongIndex)
    }

    @Test
    fun pressingHomeDoesNotEnterPipAndLifecyclePauseHandlesHomeLeave() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Invoke onUserLeaveHint as Android does when clicking Home button
        val leaveMethod = MainActivity::class.java.getDeclaredMethod("onUserLeaveHint")
        leaveMethod.isAccessible = true
        leaveMethod.invoke(activity)

        assertFalse("Pressing Home must not auto-enter Picture-in-Picture", activity.isInPictureInPictureMode)
        controller.pause().stop().destroy()
    }

    @Test
    fun playerScreenHandlesLifecyclePauseWithoutRequestingPip() {
        PlaybackDataHolder.currentAnime = Anime(
            id = 21202,
            anilistId = 21202,
            slug = "kono-subarashii-sekai-ni-shukufuku-wo-21202",
            title = "KONOSUBA -God's blessing on this wonderful world!",
            totalEpisodes = 10,
            format = "TV",
            seasonYear = 2016
        )
        PlaybackDataHolder.currentEpisode = Episode(1, "Ep 1")
        PlaybackDataHolder.currentEpisodeList = listOf(Episode(1, "Ep 1"))

        var pipRequested = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PlayerViewModel(app)
        val fakeLifecycleOwner = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
        fakeLifecycleOwner.registry.currentState = Lifecycle.State.RESUMED

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides fakeLifecycleOwner) {
                AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                    PlayerScreen(
                        viewModel = vm,
                        isInPictureInPicture = false,
                        onEnterPip = { pipRequested = true },
                        onBack = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            fakeLifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            fakeLifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        composeRule.waitForIdle()

        assertFalse("Background/Home pause must not invoke PiP", pipRequested)
    }
}
