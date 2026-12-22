package id.shisen.app

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import id.shisen.app.data.model.Anime
import id.shisen.app.data.service.AniListClient
import id.shisen.app.ui.home.BerandaContent
import id.shisen.app.ui.home.HomeUiState
import id.shisen.app.ui.home.TayangContent
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class TayangAndBerandaSectionsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun cal(year: Int, month: Int, day: Int = 15): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
            set(year, month, day, 12, 0, 0)
        }

    private fun mediaNode(
        id: Int,
        romaji: String,
        format: String = "TV",
        status: String = "RELEASING",
        isAdult: Boolean = false
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", JSONObject().put("romaji", romaji))
        put("format", format)
        put("status", status)
        put("episodes", if (format == "MOVIE") 1 else 12)
        put("averageScore", 82)
        put("isAdult", isAdult)
    }

    @Test
    fun previousSeasonAndYearCalculatesAllFourTransitionsCorrectly() {
        assertEquals("FALL" to 2025, AniListClient.previousSeasonAndYear(cal(2026, Calendar.JANUARY)))
        assertEquals("WINTER" to 2026, AniListClient.previousSeasonAndYear(cal(2026, Calendar.MAY)))
        assertEquals("SPRING" to 2026, AniListClient.previousSeasonAndYear(cal(2026, Calendar.AUGUST)))
        assertEquals("SUMMER" to 2026, AniListClient.previousSeasonAndYear(cal(2026, Calendar.DECEMBER)))
    }

    @Test
    fun parseOngoingThreeLaneJsonPopulatesCurrentPreviousAndLongRunningWithoutOverlap() {
        val data = JSONObject().apply {
            put(
                "currentSeason",
                JSONObject().put(
                    "media",
                    JSONArray().apply {
                        put(mediaNode(101, "Fall Airing A", status = "RELEASING"))
                        put(mediaNode(102, "Fall Airing B", status = "RELEASING"))
                        put(mediaNode(103, "Fall Airing C", status = "RELEASING"))
                        put(mediaNode(104, "Fall Airing D", status = "RELEASING"))
                        put(mediaNode(105, "Fall Finished Early", status = "FINISHED"))
                    }
                )
            )
            put(
                "previousSeason",
                JSONObject().put(
                    "media",
                    JSONArray().apply {
                        put(mediaNode(101, "Fall Airing A", status = "RELEASING"))
                        put(mediaNode(201, "Summer Finished First", status = "FINISHED"))
                        put(mediaNode(202, "Summer Carryover Second", status = "RELEASING"))
                    }
                )
            )
            put(
                "longRunning",
                JSONObject().put(
                    "media",
                    JSONArray().apply {
                        put(mediaNode(101, "Fall Airing A", status = "RELEASING"))
                        put(mediaNode(202, "Summer Carryover Second", status = "RELEASING"))
                        put(mediaNode(21, "One Piece", status = "RELEASING"))
                    }
                )
            )
        }

        val lanes = AniListClient.parseOngoingThreeLaneJson(data, safeMode = true)
        assertEquals(listOf(101, 102, 103, 104), lanes["currentSeason"]?.map { it.anilistId })
        assertEquals(listOf(202, 201), lanes["previousSeason"]?.map { it.anilistId })
        assertEquals(listOf(21), lanes["longRunning"]?.map { it.anilistId })
    }

    @Test
    fun parseHomeDataJsonSeparatesLatestAnimeFromLatestMovies() {
        val data = JSONObject().apply {
            put(
                "trending",
                JSONObject().put("media", JSONArray().put(mediaNode(1, "Trending Show")))
            )
            put(
                "latestAnime",
                JSONObject().put(
                    "media",
                    JSONArray().apply {
                        put(mediaNode(10, "Shingeki Terbaru", format = "TV"))
                        put(mediaNode(99, "Stray Movie", format = "MOVIE"))
                    }
                )
            )
            put(
                "latestMovies",
                JSONObject().put(
                    "media",
                    JSONArray().apply {
                        put(mediaNode(20, "Gekijouban Kaze", format = "MOVIE", status = "FINISHED"))
                        put(mediaNode(98, "Stray TV", format = "TV"))
                    }
                )
            )
            put("seasonal", JSONObject().put("media", JSONArray().put(mediaNode(30, "Seasonal Show"))))
            put("popular", JSONObject().put("media", JSONArray().put(mediaNode(40, "Popular Show"))))
            put("topRated", JSONObject().put("media", JSONArray().put(mediaNode(50, "Top Show"))))
        }

        val sections = AniListClient.parseHomeDataJson(data, safeMode = true)
        assertEquals(listOf("Shingeki Terbaru"), sections["latestAnime"]?.map { it.title })
        assertEquals(listOf("Gekijouban Kaze"), sections["latestMovies"]?.map { it.title })
        assertEquals(listOf("Gekijouban Kaze"), sections["movies"]?.map { it.title })
    }

    @Test
    fun tayangContentDisplaysAllSeasonalAndPreviousLanesCorrectly() {
        val curAnime = Anime(id = 1, anilistId = 1, slug = "cur-1", title = "Dandadan S2", format = "TV", epsCounter = "12 Ep")
        val prevAnime = Anime(id = 2, anilistId = 2, slug = "prev-2", title = "Kaiju No. 8", format = "TV", epsCounter = "12 Ep")
        val longAnime = Anime(id = 21, anilistId = 21, slug = "one-piece-21", title = "One Piece", format = "TV", epsCounter = "1100 Ep")

        var currentFilter by mutableStateOf("ALL")
        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                TayangContent(
                    uiState = HomeUiState(
                        seasonLabel = "Fall 2026",
                        previousSeasonLabel = "Summer 2026",
                        ongoingFilter = currentFilter,
                        ongoingLanes = mapOf(
                            "currentSeason" to listOf(curAnime),
                            "previousSeason" to listOf(prevAnime),
                            "longRunning" to listOf(longAnime)
                        )
                    ),
                    gridColumns = 2,
                    bottomSpacer = 16.dp,
                    onFilterChanged = { currentFilter = it },
                    onAnimeClick = {},
                    onRefresh = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tayang_header_current").assertIsDisplayed()
        composeRule.onNodeWithText("Dandadan S2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tayang_lazy_grid").performScrollToNode(hasTestTag("tayang_header_previous"))
        composeRule.onNodeWithTag("tayang_header_previous").assertIsDisplayed()
        composeRule.onNodeWithText("Kaiju No. 8", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tayang_lazy_grid").performScrollToNode(hasTestTag("tayang_header_long"))
        composeRule.onNodeWithTag("tayang_header_long").assertIsDisplayed()

        composeRule.onNodeWithTag("tayang_lazy_grid").performScrollToNode(hasTestTag("tayang_filter_SEASONAL"))
        composeRule.onNodeWithTag("tayang_filter_SEASONAL").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dandadan S2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tayang_header_previous").assertDoesNotExist()
        composeRule.onNodeWithTag("tayang_header_long").assertDoesNotExist()

        composeRule.onNodeWithTag("tayang_filter_PREVIOUS").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tayang_header_previous").assertIsDisplayed()
        composeRule.onNodeWithText("Kaiju No. 8", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tayang_header_current").assertDoesNotExist()
    }

    @Test
    fun berandaContentDisplaysLatestAnimeAndSeparateLatestMovies() {
        val heroAnime = Anime(id = 1, anilistId = 1, slug = "hero-1", title = "Sakamoto Days", format = "TV", score = 8.4)
        val latestTv = Anime(id = 2, anilistId = 2, slug = "tv-2", title = "Gachiakuta", format = "TV", seasonYear = 2026)
        val latestMovie = Anime(id = 3, anilistId = 3, slug = "mov-3", title = "Chainsaw Man Reze-hen", format = "MOVIE", seasonYear = 2026)

        var browsedLatestAnime = false
        var browsedLatestMovies = false

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                BerandaContent(
                    uiState = HomeUiState(
                        isLoadingHome = false,
                        seasonLabel = "Fall 2026",
                        homeSections = mapOf(
                            "trending" to listOf(heroAnime),
                            "latestAnime" to listOf(latestTv),
                            "latestMovies" to listOf(latestMovie),
                            "seasonal" to listOf(heroAnime),
                            "popular" to listOf(heroAnime)
                        )
                    ),
                    layoutMode = "original",
                    gridColumns = 2,
                    safeModeEnabled = true,
                    history = emptyList(),
                    bottomSpacer = 16.dp,
                    listState = rememberLazyListState(),
                    onAnimeClick = {},
                    onWatchNow = {},
                    onSeeCatalog = {},
                    onBrowseLatestAnime = { browsedLatestAnime = true },
                    onBrowseLatestMovies = { browsedLatestMovies = true },
                    onRefresh = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("beranda_chip_all").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("beranda_chip_latest_anime").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("beranda_chip_latest_movies").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("section_header_latest_anime"))
        composeRule.onNodeWithTag("section_header_latest_anime").assertIsDisplayed()
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasText("Gachiakuta"))
        composeRule.onNodeWithText("Gachiakuta", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("section_header_latest_movies"))
        composeRule.onNodeWithTag("section_header_latest_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasText("Chainsaw Man Reze-hen"))
        composeRule.onNodeWithText("Chainsaw Man Reze-hen", useUnmergedTree = true).assertIsDisplayed()

        assertFalse(browsedLatestAnime)
        assertFalse(browsedLatestMovies)
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("section_header_latest_anime"))
        composeRule.onNode(
            hasClickAction() and hasAnyAncestor(hasTestTag("section_header_latest_anime")),
            useUnmergedTree = true
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("section_header_latest_movies"))
        composeRule.onNode(
            hasClickAction() and hasAnyAncestor(hasTestTag("section_header_latest_movies")),
            useUnmergedTree = true
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(browsedLatestAnime)
        assertTrue(browsedLatestMovies)

        // Pilih chip Movie Terbaru -> hanya menampilkan Movie Terbaru
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("beranda_chip_latest_movies"))
        composeRule.onNodeWithTag("beranda_chip_latest_movies").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("section_header_latest_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("section_header_latest_anime").assertDoesNotExist()

        // Pilih chip Anime Terbaru -> hanya menampilkan Anime Terbaru
        composeRule.onNodeWithTag("beranda_lazy_column")
            .performScrollToNode(hasTestTag("beranda_chip_latest_anime"))
        composeRule.onNodeWithTag("beranda_chip_latest_anime").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("section_header_latest_anime").assertIsDisplayed()
        composeRule.onNodeWithTag("section_header_latest_movies").assertDoesNotExist()
    }
}
