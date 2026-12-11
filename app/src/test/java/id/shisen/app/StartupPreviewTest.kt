package id.shisen.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.util.AppSettings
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
    fun mainActivityLaunchesAndDisplaysHomeHeaderAndTabs() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("boot_splash_overlay").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(1800L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("boot_splash_overlay").assertDoesNotExist()

        composeRule.onNodeWithText("Anidesu").assertIsDisplayed()
        composeRule.onNodeWithTag("header_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_beranda").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_katalog").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_genre").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("genre_chip_action").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_favorit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_favorites_segment").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tab_beranda").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Anidesu").assertIsDisplayed()
    }

    @Test
    fun allFourDarkThemesSwitchCleanlyWithoutCrash() {
        composeRule.mainClock.advanceTimeBy(1800L)
        composeRule.waitForIdle()

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val themes = listOf(
            AppSettings.THEME_SUMI,
            AppSettings.THEME_MATCHA,
            AppSettings.THEME_YOZORA,
            AppSettings.THEME_KUROGANE
        )
        for (themeId in themes) {
            AppSettings.setTheme(ctx, themeId)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Anidesu").assertIsDisplayed()
        }
        assertNotNull(ctx.getDrawable(R.drawable.ic_launcher_foreground_img))
    }
}
