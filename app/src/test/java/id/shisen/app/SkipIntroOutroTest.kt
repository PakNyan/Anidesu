package id.shisen.app

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.SkipResult
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.service.AniSkipClient
import id.shisen.app.ui.player.PlayerUiState
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.player.PortraitWatchContent
import id.shisen.app.ui.settings.SettingsBottomSheet
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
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
class SkipIntroOutroTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        AppSettings.setAutoSkipEnabled(app, true)
    }

    @Test
    fun aniSkipRejectsRecapsAndBogusIntervalsAndPicksValidOpEd() {
        val rawJson = """
            {
              "found": true,
              "results": [
                {"skipType": "recap", "interval": {"startTime": 10.0, "endTime": 100.0}, "episodeLength": 1440.0},
                {"skipType": "op", "interval": {"startTime": 0.0, "endTime": 6.0}, "episodeLength": 1440.0},
                {"skipType": "op", "interval": {"startTime": 75.0, "endTime": 165.0}, "episodeLength": 1440.0},
                {"skipType": "ed", "interval": {"startTime": 15.0, "endTime": 105.0}, "episodeLength": 1440.0},
                {"skipType": "ed", "interval": {"startTime": 1290.0, "endTime": 1380.0}, "episodeLength": 1440.0}
              ]
            }
        """.trimIndent()

        val parsed = AniSkipClient.parseAniSkipResponse(rawJson, episodeDurationSec = 1440.0)
        assertEquals(75.0, parsed.introStartSec, 0.01)
        assertEquals(165.0, parsed.introEndSec, 0.01)
        assertEquals(1290.0, parsed.outroStartSec, 0.01)
        assertEquals(1380.0, parsed.outroEndSec, 0.01)

        // Bogus long/overlapping scraper intervals are discarded cleanly
        val badSanitized = AniSkipClient.sanitizeSkipResult(
            SkipResult(introStartSec = 0.0, introEndSec = 400.0, outroStartSec = 30.0, outroEndSec = 900.0),
            episodeDurationSec = 1440.0
        )
        assertTrue(badSanitized.introStartSec < 0.0)
        assertTrue(badSanitized.outroStartSec < 0.0)
    }

    @Test
    fun autoSkipWaitsForGraceWindowAndOnlySkipsOpeningAndEndingOnce() {
        val vm = PlayerViewModel(app)
        vm.updateStreamSkipForTesting(
            StreamSource(
                url = "https://cdn.example/master.m3u8",
                introStartSec = 60.0,
                introEndSec = 150.0,
                outroStartSec = 1280.0,
                outroEndSec = 1370.0
            )
        )

        val seeks = mutableListOf<Long>()
        val durMs = 1_440_000L

        // Cold open (0:20) -> neither skip active, no seek
        vm.updatePlaybackPosition(20_000L, durMs) { seeks.add(it) }
        assertFalse(vm.uiState.value.canSkipIntro)
        assertFalse(vm.uiState.value.canSkipOutro)
        assertNull(vm.uiState.value.activeSkipType)
        assertTrue(seeks.isEmpty())

        // Opening just started (+200ms) -> active, auto-skip waits 700ms grace
        vm.updatePlaybackPosition(60_200L, durMs) { seeks.add(it) }
        assertTrue(vm.uiState.value.canSkipIntro)
        assertEquals("OP", vm.uiState.value.activeSkipType)
        assertTrue(seeks.isEmpty())

        // Past grace window (+800ms) -> auto-skips once to ~149,800ms
        vm.updatePlaybackPosition(60_800L, durMs) { seeks.add(it) }
        assertEquals(listOf(149_800L), seeks)

        // Mid-episode (10:00) -> no skip available
        vm.updatePlaybackPosition(600_000L, durMs) { seeks.add(it) }
        assertFalse(vm.uiState.value.canSkipIntro)
        assertFalse(vm.uiState.value.canSkipOutro)
        assertNull(vm.uiState.value.activeSkipType)

        // Disable Auto-Skip and test manual skipOutro inside Ending
        AppSettings.setAutoSkipEnabled(app, false)
        vm.updatePlaybackPosition(1_285_000L, durMs) { seeks.add(it) }
        assertTrue(vm.uiState.value.canSkipOutro)
        assertEquals("ED", vm.uiState.value.activeSkipType)

        vm.skipOutro { seeks.add(it) }
        assertEquals(listOf(149_800L, 1_369_800L), seeks)
        assertFalse(vm.uiState.value.canSkipOutro)
    }

    @Test
    fun independentSettingsTogglesControlOpeningAndEndingAutoSkip() {
        val vm = PlayerViewModel(app)
        vm.updateStreamSkipForTesting(
            StreamSource(
                url = "https://cdn.example/master.m3u8",
                introStartSec = 60.0,
                introEndSec = 150.0,
                outroStartSec = 1280.0,
                outroEndSec = 1370.0
            )
        )

        val seeks = mutableListOf<Long>()
        val durMs = 1_440_000L

        // Hanya Outro aktif, Intro dimatikan -> Opening tidak auto-skip, Ending auto-skip
        AppSettings.setAutoSkipIntroEnabled(app, false)
        AppSettings.setAutoSkipOutroEnabled(app, true)

        vm.updatePlaybackPosition(61_000L, durMs) { seeks.add(it) }
        assertTrue(seeks.isEmpty())
        assertEquals("OP", vm.uiState.value.activeSkipType)

        vm.updatePlaybackPosition(1_282_000L, durMs) { seeks.add(it) }
        assertEquals(listOf(1_369_800L), seeks)
    }

    @Test
    fun manualSkipFallbackWorksWhenAniSkipMissingAndProtectsMidEpisode() {
        val vm = PlayerViewModel(app)
        AppSettings.setAutoSkipEnabled(app, false)
        vm.updateStreamSkipForTesting(StreamSource(url = "https://cdn.example/master.m3u8"))

        val seeks = mutableListOf<Long>()
        val durMs = 1_440_000L

        // At 0:10 without AniSkip -> Skip Intro jumps +85s
        vm.updatePlaybackPosition(10_000L, durMs) { seeks.add(it) }
        vm.skipIntro { seeks.add(it) }
        assertEquals(listOf(95_000L), seeks)

        // At 10:00 mid-episode -> Skip Outro does NOT skip whole episode
        vm.updatePlaybackPosition(600_000L, durMs) { seeks.add(it) }
        vm.skipOutro { seeks.add(it) }
        assertEquals(listOf(95_000L), seeks)

        // Near end (22:00) -> Skip Outro jumps +85s cleanly before EOF
        vm.updatePlaybackPosition(1_320_000L, durMs) { seeks.add(it) }
        vm.skipOutro { seeks.add(it) }
        assertEquals(listOf(95_000L, 1_405_000L), seeks)
    }

    @Test
    fun portraitControlsDoNotShowSkipIntroOrOutroBelowPlayer() {
        val state = PlayerUiState(
            anime = Anime(id = 1, slug = "test-anime", title = "Test Anime"),
            episode = Episode(number = 1, title = "Ep 1"),
            episodes = listOf(Episode(1), Episode(2)),
            streamSource = StreamSource(url = "https://cdn.example/master.m3u8"),
            canSkipIntro = true,
            canSkipOutro = true
        )

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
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

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("portrait_next_ep_button").assertIsDisplayed()
        composeRule.onNodeWithTag("portrait_skip_intro_button").assertDoesNotExist()
        composeRule.onNodeWithTag("portrait_skip_outro_button").assertDoesNotExist()
    }

    @Test
    fun settingsBottomSheetControlsSkipIntroAndOutroIndependently() {
        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                SettingsBottomSheet(
                    onDismiss = {},
                    onOpenDownloads = {},
                    onCheckUpdate = {},
                    onToast = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_switch_auto_skip_intro").performScrollTo().assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithTag("settings_switch_auto_skip_outro").performScrollTo().assertIsDisplayed().assertIsOn()

        composeRule.onNodeWithTag("settings_switch_auto_skip_intro").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertFalse(AppSettings.isAutoSkipIntroEnabled(app))
        assertTrue(AppSettings.isAutoSkipOutroEnabled(app))
        composeRule.onNodeWithTag("settings_switch_auto_skip_intro").assertIsOff()
        composeRule.onNodeWithTag("settings_switch_auto_skip_outro").assertIsOn()

        composeRule.onNodeWithTag("settings_switch_auto_skip_outro").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertFalse(AppSettings.isAutoSkipIntroEnabled(app))
        assertFalse(AppSettings.isAutoSkipOutroEnabled(app))
        composeRule.onNodeWithTag("settings_switch_auto_skip_outro").assertIsOff()

        composeRule.onNodeWithTag("settings_check_update_button").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_trakteer_button").assertDoesNotExist()
        composeRule.onNodeWithText("Trakteer").assertDoesNotExist()
    }
}
