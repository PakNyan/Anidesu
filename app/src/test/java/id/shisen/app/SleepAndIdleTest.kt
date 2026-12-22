package id.shisen.app

import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.viewmodel.compose.viewModel
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.player.PlayerScreen
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import id.shisen.app.util.EpisodeEndAction
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.SleepAndIdleManager
import id.shisen.app.util.SleepShutdownReason
import id.shisen.app.util.SleepTimerMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class SleepAndIdleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var fakeClockMs = 10_000L

    @Before
    fun setup() {
        fakeClockMs = 10_000L
        SleepAndIdleManager.elapsedClockMs = { fakeClockMs }
        SleepAndIdleManager.resetForTest()
    }

    @After
    fun tearDown() {
        SleepAndIdleManager.elapsedClockMs = { SystemClock.elapsedRealtime() }
        SleepAndIdleManager.resetForTest()
        PlaybackDataHolder.currentAnime = null
        PlaybackDataHolder.currentEpisode = null
        PlaybackDataHolder.currentEpisodeList = emptyList()
        PlaybackDataHolder.clearPlayback()
    }

    @Test
    fun durationSleepTimerStopsPlaybackAndTriggersShutdown() {
        var cleanupCalled = false
        SleepAndIdleManager.registerPlayerCleanup { cleanupCalled = true }

        SleepAndIdleManager.setDurationTimer(10 * 60_000L) // 10 menit
        assertEquals(SleepTimerMode.DURATION, SleepAndIdleManager.state.value.mode)

        fakeClockMs += 5 * 60_000L
        SleepAndIdleManager.tick()
        assertFalse(cleanupCalled)
        assertNull(SleepAndIdleManager.state.value.shutdownReason)
        assertEquals(5 * 60_000L, SleepAndIdleManager.state.value.remainingDurationMs)

        fakeClockMs += 5 * 60_000L
        SleepAndIdleManager.tick()
        assertTrue(cleanupCalled)
        assertEquals(SleepShutdownReason.DURATION_TIMER, SleepAndIdleManager.state.value.shutdownReason)
        assertEquals(SleepTimerMode.OFF, SleepAndIdleManager.state.value.mode)
    }

    @Test
    fun episodeSleepTimerCountsCompletedEpisodesAndTriggersShutdown() {
        var cleanupCalled = false
        SleepAndIdleManager.registerPlayerCleanup { cleanupCalled = true }

        SleepAndIdleManager.setEpisodeTimer(2)
        assertEquals(SleepTimerMode.EPISODES, SleepAndIdleManager.state.value.mode)
        assertEquals(2, SleepAndIdleManager.state.value.episodesRemaining)

        val firstAction = SleepAndIdleManager.onEpisodeCompleted()
        assertEquals(EpisodeEndAction.ADVANCE_NEXT_EPISODE, firstAction)
        assertEquals(1, SleepAndIdleManager.state.value.episodesRemaining)
        assertFalse(cleanupCalled)

        val secondAction = SleepAndIdleManager.onEpisodeCompleted()
        assertEquals(EpisodeEndAction.TRIGGER_SLEEP_SHUTDOWN, secondAction)
        assertTrue(cleanupCalled)
        assertEquals(SleepShutdownReason.EPISODE_TIMER, SleepAndIdleManager.state.value.shutdownReason)
    }

    @Test
    fun inactivityOver15MinutesTriggersShutdownAndTouchResetsClock() {
        var cleanupCalled = false
        SleepAndIdleManager.registerPlayerCleanup { cleanupCalled = true }
        SleepAndIdleManager.recordInteraction()

        // 14 minutes without touch: still active
        fakeClockMs += 14 * 60_000L
        SleepAndIdleManager.tick()
        assertFalse(cleanupCalled)
        assertNull(SleepAndIdleManager.state.value.shutdownReason)

        // Touch at minute 14 resets 15-minute window
        SleepAndIdleManager.recordInteraction()
        fakeClockMs += 15 * 60_000L // exactly 15:00 -> not strictly > 15 min yet
        SleepAndIdleManager.tick()
        assertFalse(cleanupCalled)

        // Exceed 15 minutes without touch -> shutdown
        fakeClockMs += 1000L
        SleepAndIdleManager.tick()
        assertTrue(cleanupCalled)
        assertEquals(SleepShutdownReason.INACTIVITY_TIMEOUT, SleepAndIdleManager.state.value.shutdownReason)
    }

    @Test
    fun sleepTimerSheetOpensFromPortraitPlayerAndAppliesCustomTimeAndEpisodeCount() {
        val anime = Anime(
            id = 55,
            anilistId = 55,
            slug = "sleep-test-anime",
            title = "Mushishi",
            totalEpisodes = 4,
            status = "FINISHED"
        )
        val eps = (1..4).map { Episode(number = it) }
        PlaybackDataHolder.currentAnime = anime
        PlaybackDataHolder.currentEpisode = eps.first()
        PlaybackDataHolder.currentEpisodeList = eps

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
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
        composeRule.onNodeWithTag("portrait_sleep_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sleep_timer_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_preset_min_15").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(SleepTimerMode.DURATION, SleepAndIdleManager.state.value.mode)
        assertEquals(15 * 60_000L, SleepAndIdleManager.state.value.remainingDurationMs)
        composeRule.onNodeWithText("Sleep · 15:00", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()

        // Re-open and test custom 1 hour 15 minutes
        composeRule.onNodeWithTag("portrait_sleep_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sleep_status_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_custom_hours_input").performScrollTo().performTextReplacement("1")
        composeRule.onNodeWithTag("sleep_custom_minutes_input").performScrollTo().performTextReplacement("15")
        composeRule.onNodeWithTag("sleep_apply_time_button").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(SleepTimerMode.DURATION, SleepAndIdleManager.state.value.mode)
        assertEquals(75 * 60_000L, SleepAndIdleManager.state.value.remainingDurationMs)
        composeRule.onNodeWithText("Sleep · 1:15:00", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()

        // Re-open and switch to 2 episodes
        composeRule.onNodeWithTag("portrait_sleep_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sleep_preset_ep_2").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(SleepTimerMode.EPISODES, SleepAndIdleManager.state.value.mode)
        assertEquals(2, SleepAndIdleManager.state.value.episodesRemaining)
        composeRule.onNodeWithText("Sleep · 2 Ep", ignoreCase = true).performScrollTo().assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InactivityActivityShutdownTest {

    @get:Rule
    val activityRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityClosesAndClearsKeepScreenOnWhenInactivityExceeds15Minutes() {
        activityRule.waitForIdle()
        val activity = activityRule.activity
        activity.runOnUiThread {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        assertFalse(activity.isFinishing)

        SleepAndIdleManager.triggerShutdown(SleepShutdownReason.INACTIVITY_TIMEOUT)
        activityRule.waitForIdle()

        val hasKeepScreenOn = (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        assertFalse(hasKeepScreenOn)
        assertTrue(activity.isFinishing)
    }
}
