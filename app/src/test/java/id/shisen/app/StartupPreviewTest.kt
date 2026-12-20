package id.shisen.app

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.util.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartupPreviewTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesShinkansenRailAndSwitchesTabs() {
        composeRule.waitForIdle()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(AppSettings.THEME_SHINKANSEN, AppSettings.getTheme(ctx))

        composeRule.onNodeWithTag("shinkansen_left_tool_rail").assertDoesNotExist()
        composeRule.onNodeWithTag("header_surprise_button").assertDoesNotExist()
        composeRule.onNodeWithTag("shinkansen_right_spine_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("header_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("header_theme_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("header_downloads_button").assertIsDisplayed()
        composeRule.onNodeWithTag("header_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_beranda").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_katalog").assertIsDisplayed()

        // Toggle inline search from right rail & close it
        composeRule.onNodeWithTag("header_search_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("header_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("header_search_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_jadwal").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("schedule_quick_search").assertIsDisplayed()
        composeRule.onNodeWithText("SEN").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_genre").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genre_chip_action").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_favorit").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_favorites_segment").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_beranda").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shinkansen_right_spine_rail").assertIsDisplayed()
    }

    @Test
    fun headerToggleAndSettingsSwitchLightDarkAndAllThemesCleanly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        composeRule.waitForIdle()

        // Default is Light -> toggle to Dark via rail button
        assertEquals(AppSettings.APPEARANCE_LIGHT, AppSettings.getAppearanceMode(ctx))
        composeRule.onNodeWithTag("header_theme_toggle").performClick()
        composeRule.waitForIdle()
        assertEquals(AppSettings.APPEARANCE_DARK, AppSettings.getAppearanceMode(ctx))

        // Open settings & switch back to Light via appearance button
        composeRule.onNodeWithTag("header_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_appearance_light")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(AppSettings.APPEARANCE_LIGHT, AppSettings.getAppearanceMode(ctx))
        composeRule.onNodeWithTag("settings_theme_shinkansen").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_layout_original").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_close_button")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        val themes = listOf(
            AppSettings.THEME_SHINKANSEN,
            AppSettings.THEME_SUMI,
            AppSettings.THEME_MATCHA,
            AppSettings.THEME_YOZORA,
            AppSettings.THEME_KUROGANE
        )
        for (mode in listOf(AppSettings.APPEARANCE_LIGHT, AppSettings.APPEARANCE_DARK)) {
            AppSettings.setAppearanceMode(ctx, mode)
            for (themeId in themes) {
                AppSettings.setTheme(ctx, themeId)
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("shinkansen_right_spine_rail").assertIsDisplayed()
            }
        }
        assertNotNull(ctx.getDrawable(R.drawable.ic_launcher_foreground_img))
    }
}
