package id.shisen.app

import android.app.Application
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.service.AniListClient
import id.shisen.app.data.service.HanimeTvClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.ui.detail.DetailScreen
import id.shisen.app.ui.detail.DetailViewModel
import id.shisen.app.ui.home.AnimePosterCard
import id.shisen.app.ui.home.CatalogFilterBottomSheet
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class MovieEpisodeStudioAndAdultTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun movieWith25StreamingEpisodesReturnsOneEpisodeEverywhere() {
        val fakeStreaming = JSONArray().apply {
            for (i in 1..25) {
                put(JSONObject().put("title", "Clip / Preview $i"))
            }
        }
        val movieNode = JSONObject().apply {
            put("id", 9001)
            put("title", JSONObject().put("romaji", "Suzume no Tojimari").put("english", "Suzume"))
            put("format", "MOVIE")
            put("status", "FINISHED")
            put("episodes", 1)
            put("averageScore", 84)
            put("streamingEpisodes", fakeStreaming)
        }

        val parsed = AniListClient.parseMediaNode(movieNode)
        assertNotNull(parsed)
        assertEquals("1 Ep", parsed?.epsCounter)
        assertEquals(1, parsed?.inferReleasedEpisodeCount())

        val tbaMovie = Anime(
            id = 9002,
            slug = "tba-movie-9002",
            title = "TBA Movie",
            format = "MOVIE",
            status = "FINISHED",
            totalEpisodes = 0,
            streamingEpisodesCount = 25
        )
        assertEquals(1, tbaMovie.inferReleasedEpisodeCount())

        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DetailViewModel(app)
        vm.bindAnime(parsed!!)
        assertEquals(1, vm.uiState.value.episodes.size)
        assertEquals(1, vm.uiState.value.episodes.first().number)
    }

    @Test
    fun movieWith25TotalEpisodesClampsToOneInParserDetailAndPlayer() {
        val badMovieNode = JSONObject().apply {
            put("id", 9003)
            put("title", JSONObject().put("romaji", "Bad Meta Movie").put("english", "Bad Meta Movie"))
            put("format", "MOVIE")
            put("status", "FINISHED")
            put("episodes", 25)
            put("averageScore", 80)
        }
        val parsed = AniListClient.parseMediaNode(badMovieNode)
        assertNotNull(parsed)
        assertEquals(1, parsed?.totalEpisodes)
        assertEquals("1 Ep", parsed?.epsCounter)
        assertEquals(1, parsed?.inferReleasedEpisodeCount())

        val staleCachedMovie = Anime(
            id = 9004,
            anilistId = 9004,
            slug = "stale-movie-9004",
            title = "Stale Cached Movie",
            format = "MOVIE",
            status = "FINISHED",
            epsCounter = "25 Ep",
            totalEpisodes = 25,
            streamingEpisodesCount = 25
        )
        assertEquals(1, staleCachedMovie.inferReleasedEpisodeCount())

        val app = ApplicationProvider.getApplicationContext<Application>()
        val detailVm = DetailViewModel(app)
        detailVm.bindAnime(staleCachedMovie)
        assertEquals(1, detailVm.uiState.value.episodes.size)
        assertEquals(1, detailVm.uiState.value.anime.totalEpisodes)
        assertEquals("1 Ep", detailVm.uiState.value.anime.epsCounter)

        val playerVm = PlayerViewModel(app)
        val bogus25Episodes = (1..25).map { Episode(number = it, title = "Episode $it") }
        playerVm.loadEpisode(staleCachedMovie, Episode(number = 25, title = "Episode 25"), bogus25Episodes)
        assertEquals(1, playerVm.uiState.value.episodes.size)
        assertEquals(1, playerVm.uiState.value.episode.number)
        assertEquals("Stale Cached Movie", playerVm.uiState.value.episode.title)
        assertEquals("1 Ep", playerVm.uiState.value.anime.epsCounter)
    }

    @Test
    fun parseMediaNodeExtractsMainAnimationStudioWithFallback() {
        val node = JSONObject(
            """
            {
              "id": 101922,
              "title": { "romaji": "Kimetsu no Yaiba", "english": "Demon Slayer" },
              "format": "TV",
              "episodes": 26,
              "averageScore": 85,
              "studios": {
                "edges": [
                  { "isMain": false, "node": { "name": "Aniplex", "isAnimationStudio": false } },
                  { "isMain": true, "node": { "name": "ufotable", "isAnimationStudio": true } }
                ]
              }
            }
            """.trimIndent()
        )
        val parsed = AniListClient.parseMediaNode(node)
        assertNotNull(parsed)
        assertEquals("ufotable", parsed?.studio)

        val multiStudioNode = JSONObject(
            """
            {
              "id": 101923,
              "title": { "romaji": "Collab Anime" },
              "format": "TV",
              "episodes": 12,
              "studios": {
                "edges": [
                  { "isMain": true, "node": { "name": "MAPPA", "isAnimationStudio": true } },
                  { "isMain": true, "node": { "name": "Madhouse", "isAnimationStudio": true } }
                ]
              }
            }
            """.trimIndent()
        )
        assertEquals("MAPPA, Madhouse", AniListClient.parseMediaNode(multiStudioNode)?.studio)
    }

    @Test
    fun romajiTitleIsPreferredOverEnglishForDisplay() {
        val node = JSONObject(
            """
            {
              "id": 16498,
              "title": { "romaji": "Shingeki no Kyojin", "english": "Attack on Titan", "native": "進撃の巨人" },
              "format": "TV",
              "episodes": 25,
              "averageScore": 85
            }
            """.trimIndent()
        )
        val parsed = AniListClient.parseMediaNode(node)
        assertNotNull(parsed)
        assertEquals("Shingeki no Kyojin", parsed?.title)
        assertEquals("Shingeki no Kyojin", parsed?.displayTitle())
        assertEquals("Attack on Titan", parsed?.englishTitle)

        val staleEnglishCached = Anime(
            id = 16498,
            anilistId = 16498,
            slug = "shingeki-no-kyojin-16498",
            title = "Attack on Titan",
            romajiTitle = "Shingeki no Kyojin",
            englishTitle = "Attack on Titan"
        )
        assertEquals("Shingeki no Kyojin", staleEnglishCached.displayTitle())
    }

    @Test
    fun safeModeGatesEcchiHentaiAndAdultStudiosWhileKeepingHanimeProvider() {
        val unsafeGenres = AniListClient.visibleOfficialGenres(safeMode = false)
        assertTrue("Ecchi" in unsafeGenres)
        assertTrue("Hentai" in unsafeGenres)

        val safeGenres = AniListClient.visibleOfficialGenres(safeMode = true)
        assertFalse("Ecchi" in safeGenres)
        assertFalse("Hentai" in safeGenres)

        val unsafeStudios = AniListClient.visiblePopularStudios(safeMode = false)
        assertTrue("Pink Pineapple" in unsafeStudios)
        val safeStudios = AniListClient.visiblePopularStudios(safeMode = true)
        assertFalse("Pink Pineapple" in safeStudios)

        assertTrue(StreamProviderFilter.entries.any { it == StreamProviderFilter.HANIME_TV })
    }

    @Test
    fun hanimeTvClientParsesSearchNuxtManifestAndRankedStreams() {
        val searchPayload = JSONObject().apply {
            val hits = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("slug", "overflow-1")
                        put("name", "Overflow 1")
                        put("titles", JSONArray().put("Overflow"))
                    }
                )
            }
            put("hits", hits.toString())
        }.toString()

        val matched = HanimeTvClient.matchVideoSlugFromSearchJson(
            searchJson = searchPayload,
            targetTitles = listOf("Overflow"),
            targetFormat = "OVA"
        )
        assertEquals("overflow-1", matched)

        val html = """
            <html><body><script>window.__NUXT__={
              "state": {
                "data": {
                  "video": {
                    "hentai_franchise_hentai_videos": [
                      { "slug": "overflow-1", "name": "Overflow 1" },
                      { "slug": "overflow-2", "name": "Overflow 2" }
                    ],
                    "videos_manifest": {
                      "servers": [
                        {
                          "name": "Server 1",
                          "streams": [
                            { "url": "https://cdn.hanime/480.mp4", "height": "480", "mime_type": "video/mp4", "is_guest_allowed": true },
                            { "url": "https://cdn.hanime/1080.m3u8", "height": "1080", "mime_type": "application/x-mpegURL", "is_guest_allowed": true },
                            { "url": "https://cdn.hanime/locked.mp4", "height": "1080", "mime_type": "video/mp4", "is_guest_allowed": false }
                          ]
                        }
                      ]
                    }
                  }
                }
              }
            };</script></body></html>
        """.trimIndent()

        val extractedJson = HanimeTvClient.extractNuxtJsonFromHtml(html)
        assertNotNull(extractedJson)
        assertEquals(
            "overflow-2",
            HanimeTvClient.resolveEpisodeSlugFromManifestJson(extractedJson!!, "overflow-1", 2)
        )

        val streams = HanimeTvClient.parseVideoManifestStreams(extractedJson)
        assertEquals(2, streams.size)
        assertEquals("1080p", streams[0].quality)
        assertTrue(streams[0].isHls)
        assertEquals("https://cdn.hanime/1080.m3u8", streams[0].url)
        assertEquals("480p", streams[1].quality)
    }

    @Test
    fun studioRendersOnPosterCardAndAppliesFromFilterSheet() {
        var appliedStudio = ""
        val sample = Anime(
            id = 21827,
            anilistId = 21827,
            slug = "violet-evergarden-21827",
            title = "Violet Evergarden",
            score = 8.7,
            format = "TV",
            epsCounter = "13 Ep",
            totalEpisodes = 13,
            studio = "Kyoto Animation"
        )

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                AnimePosterCard(anime = sample, onClick = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("anime_studio_violet-evergarden-21827", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Kyoto Animation", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun filterSheetStudioInputAppliesStudioFilter() {
        var appliedStudio = ""

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                CatalogFilterBottomSheet(
                    initialFormat = "ALL",
                    initialStatus = "ALL",
                    initialSeason = "ALL",
                    initialYear = 0,
                    initialSort = "POPULARITY_DESC",
                    initialStudio = "",
                    safeModeEnabled = false,
                    onApplyStudio = { appliedStudio = it },
                    onApply = { _, _, _, _, _ -> },
                    onReset = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_studio_input")
            .performScrollTo()
            .performTextReplacement("ufotable")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("filter_apply_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("ufotable", appliedStudio)
    }

    @Test
    fun detailScreenStudioChipTriggersStudioSearch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DetailViewModel(app)
        val sample = Anime(
            id = 113415,
            anilistId = 113415,
            slug = "jujutsu-kaisen-113415",
            title = "Jujutsu Kaisen",
            format = "TV",
            totalEpisodes = 24,
            studio = "MAPPA",
            genres = listOf("Action", "Supernatural")
        )
        var clickedStudio: String? = null

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                DetailScreen(
                    initialAnime = sample,
                    viewModel = vm,
                    widthSizeClass = WindowWidthSizeClass.Compact,
                    onBack = {},
                    onPlayEpisode = { _, _, _ -> },
                    onSelectRelated = {},
                    onGenreSelected = {},
                    onStudioSelected = { clickedStudio = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail_studio_chip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("detail_studio_chip").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("MAPPA", clickedStudio)
    }
}
