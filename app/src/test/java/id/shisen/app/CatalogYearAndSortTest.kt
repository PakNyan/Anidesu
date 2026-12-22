package id.shisen.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import id.shisen.app.data.model.Anime
import id.shisen.app.data.service.AniListClient
import id.shisen.app.ui.home.CatalogFilterBottomSheet
import id.shisen.app.ui.home.HomeUiState
import id.shisen.app.ui.home.KatalogContent
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class CatalogYearAndSortTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun parseMediaNodeUsesSeasonYearAndFallsBackToStartDateYear() {
        val withSeasonYear = JSONObject(
            """
            {
              "id": 101,
              "title": { "romaji": "Sousou no Frieren", "english": "Frieren" },
              "seasonYear": 2023,
              "startDate": { "year": 2023 },
              "format": "TV",
              "episodes": 28,
              "averageScore": 91
            }
            """.trimIndent()
        )
        val parsedPrimary = AniListClient.parseMediaNode(withSeasonYear)
        assertNotNull(parsedPrimary)
        assertEquals(2023, parsedPrimary?.seasonYear)

        val classicWithoutSeasonYear = JSONObject(
            """
            {
              "id": 202,
              "title": { "romaji": "Akira" },
              "seasonYear": null,
              "startDate": { "year": 1988 },
              "format": "MOVIE",
              "episodes": 1,
              "averageScore": 81
            }
            """.trimIndent()
        )
        val parsedFallback = AniListClient.parseMediaNode(classicWithoutSeasonYear)
        assertNotNull(parsedFallback)
        assertEquals(1988, parsedFallback?.seasonYear)
    }

    @Test
    fun catalogAndSearchResultsDisplayReleaseYearAndOldestSortIndicator() {
        val sampleItems = listOf(
            Anime(
                id = 1,
                anilistId = 1,
                slug = "cowboy-bebop-1",
                title = "Cowboy Bebop",
                score = 8.7,
                format = "TV",
                totalEpisodes = 26,
                seasonYear = 1998
            ),
            Anime(
                id = 2,
                anilistId = 2,
                slug = "frieren-2",
                title = "Frieren",
                score = 9.1,
                format = "TV",
                totalEpisodes = 28,
                seasonYear = 2023
            )
        )

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                KatalogContent(
                    uiState = HomeUiState(
                        searchQuery = "bebop",
                        filterSort = "START_DATE",
                        catalogItems = sampleItems,
                        catalogPage = 1,
                        catalogTotalPages = 1,
                        catalogHasNext = false
                    ),
                    gridColumns = 2,
                    bottomSpacer = 20.dp,
                    onOpenFilters = {},
                    onResetFilters = {},
                    onPageChange = {},
                    onAnimeClick = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("catalog_search_label").assertIsDisplayed()
        composeRule.onNodeWithTag("catalog_active_sort_label").assertIsDisplayed()
        composeRule.onNodeWithText("Terlama ke Terbaru").assertIsDisplayed()
        composeRule.onNodeWithTag("anime_year_cowboy-bebop-1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("1998", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("anime_year_frieren-2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2023", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun filterSheetIncludesOldestToNewestAndAppliesStartDateSort() {
        var appliedSort: String? = null

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                CatalogFilterBottomSheet(
                    initialFormat = "ALL",
                    initialStatus = "ALL",
                    initialSeason = "ALL",
                    initialYear = 0,
                    initialSort = "POPULARITY_DESC",
                    onApply = { _, _, _, _, sort -> appliedSort = sort },
                    onReset = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Terlama ke Terbaru").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_sort_start_date")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_apply_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("START_DATE", appliedSort)
    }
}
