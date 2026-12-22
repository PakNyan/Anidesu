package id.shisen.app

import android.util.Base64
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.service.AnimePaheClient
import id.shisen.app.data.service.SamehadakuClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.service.VidPlayMalClient
import id.shisen.app.data.service.ZokoAnimeParser
import id.shisen.app.ui.player.ServerAndSpeedSheet
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class DirectMalAndExtraServersTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun vidPlayDirectMalBuildsUrlAndParsesXorAndDirectM3u8Embeds() {
        assertEquals(
            "https://vidtube.site/stream/mal/52991/5/sub",
            VidPlayMalClient.buildDirectMalUrl("https://vidtube.site/stream/mal/%d/%d/sub", 52991, 5)
        )
        assertEquals(
            "https://vidtube.site/stream/mal/21/1/dub",
            VidPlayMalClient.buildDirectMalUrl("https://vidtube.site/stream/mal/%d/%d/dub", 21, 0)
        )

        val jsonPayload = """
            {
              "src": "https://cdn.vidtube.site/hls/52991/master.m3u8",
              "subtitles": [
                {"src": "/subs/id.vtt", "label": "Indonesian", "lang": "id", "default": true},
                {"src": "//cdn.vidtube.site/subs/en.vtt", "label": "English", "lang": "en"}
              ],
              "intro": {"start": 85.0, "end": 175.0},
              "outro": {"start": 1310.0, "end": 1400.0}
            }
        """.trimIndent()
        val key = "otaku-embed-v1".toByteArray(StandardCharsets.UTF_8)
        val plain = jsonPayload.toByteArray(StandardCharsets.UTF_8)
        val xored = ByteArray(plain.size) { i -> (plain[i].toInt() xor key[i % key.size].toInt()).toByte() }
        val encoded = Base64.encodeToString(xored, Base64.NO_WRAP)

        val xorHtml = "<script>window.__P = '$encoded';</script>"
        val parsedXor = ZokoAnimeParser.parseEmbedHtml(xorHtml, "https://vidtube.site")
        assertNotNull(parsedXor)
        assertEquals("VidPlay", parsedXor!!.serverName)
        assertEquals("https://cdn.vidtube.site/hls/52991/master.m3u8", parsedXor.url)
        assertTrue(parsedXor.isHls)
        assertEquals(2, parsedXor.subtitles.size)
        assertEquals("https://vidtube.site/subs/id.vtt", parsedXor.subtitles[0].url)
        assertEquals("id", parsedXor.subtitles[0].lang)
        assertEquals("https://cdn.vidtube.site/subs/en.vtt", parsedXor.subtitles[1].url)
        assertEquals(85.0, parsedXor.introStartSec, 0.1)
        assertEquals(1400.0, parsedXor.outroEndSec, 0.1)

        val directHtml = """<script>var hlsUrl = "https:\/\/edge.vidplay.online\/playlist\/ep1.m3u8?t=123";</script>"""
        val parsedDirect = ZokoAnimeParser.parseEmbedHtml(directHtml, "https://vidplay.online")
        assertNotNull(parsedDirect)
        assertEquals("VidPlay", parsedDirect!!.serverName)
        assertEquals("https://edge.vidplay.online/playlist/ep1.m3u8?t=123", parsedDirect.url)
        assertTrue(parsedDirect.isHls)
    }

    @Test
    fun animePaheParsesSearchReleaseAndDeanEdwardsKwikHls() {
        val searchJson = """
            {
              "data": [
                {"title": "Sousou no Frieren", "type": "TV", "session": "frieren-sess-01"},
                {"title": "Random OVA", "type": "OVA", "session": "other-sess"}
              ]
            }
        """.trimIndent()
        assertEquals(
            "frieren-sess-01",
            AnimePaheClient.matchShowSessionFromSearchJson(searchJson, listOf("Sousou no Frieren"), "TV")
        )

        val releaseJson = """
            {
              "data": [
                {"episode": 1, "session": "ep1-hash"},
                {"episode": 12, "session": "ep12-hash"}
              ]
            }
        """.trimIndent()
        assertEquals("ep12-hash", AnimePaheClient.extractEpisodeSessionFromReleaseJson(releaseJson, 12))

        val dict = listOf("var", "source", "https", "kwik", "cdn", "hls", "stream", "m3u8")
        val packedHtml = """
            <script>eval(function(p,a,c,k,e,d){return p}('0 1="2://3.4/5/6.7";',10,8,'${dict.joinToString("|")}'.split('|'),0,{}))</script>
        """.trimIndent()
        val unpacked = AnimePaheClient.unpackDeanEdwards("""0 1="2://3.4/5/6.7";""", 10, 8, dict)
        assertEquals("""var source="https://kwik.cdn/hls/stream.m3u8";""", unpacked)
        assertEquals("https://kwik.cdn/hls/stream.m3u8", AnimePaheClient.extractKwikHlsUrl(packedHtml))
    }

    @Test
    fun samehadakuParsesSearchEpisodeAndPlayerAjaxButtons() {
        val searchHtml = """
            <html><body>
              <div class="animpost">
                <a href="https://samehadaku.email/anime/shingeki-no-kyojin/" title="Shingeki no Kyojin">
                  <h2>Shingeki no Kyojin</h2>
                </a>
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://samehadaku.email/anime/shingeki-no-kyojin/",
            SamehadakuClient.matchAnimeUrlFromSearchHtml(searchHtml, "https://samehadaku.email", listOf("Shingeki no Kyojin"), "TV")
        )

        val animeHtml = """
            <html><body>
              <div class="lstepsiode">
                <ul>
                  <li><a href="https://samehadaku.email/shingeki-no-kyojin-episode-1/">Episode 1</a></li>
                  <li><a href="https://samehadaku.email/shingeki-no-kyojin-episode-3/">Episode 3</a></li>
                </ul>
              </div>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://samehadaku.email/shingeki-no-kyojin-episode-3/",
            SamehadakuClient.findEpisodeUrlFromHtml(animeHtml, "https://samehadaku.email", 3)
        )

        val epHtml = """
            <ul>
              <li class="east_player_option" data-post="4410" data-nume="1" data-type="schtml">Wibufile 1080p</li>
              <li class="east_player_option" data-post="4410" data-nume="2" data-type="schtml">StreamWish 720p</li>
            </ul>
        """.trimIndent()
        val buttons = SamehadakuClient.parsePlayerOptionButtons(epHtml)
        assertEquals(2, buttons.size)
        assertEquals("Wibufile 1080p", buttons[0].label)
        assertEquals("4410", buttons[0].postId)
        assertEquals("1", buttons[0].nume)
        assertEquals("schtml", buttons[0].type)
    }

    @Test
    fun networkConfigResolvesReferersForNewHosts() {
        assertEquals("https://vidtube.site/", NetworkConfig.resolveAppropriateReferer("vidtube.site", null, null))
        assertEquals("https://vidplay.online/", NetworkConfig.resolveAppropriateReferer("vidplay.online", null, null))
        assertEquals("https://kwik.si/", NetworkConfig.resolveAppropriateReferer("kwik.si", null, null))
        assertEquals("https://samehadaku.email/", NetworkConfig.resolveAppropriateReferer("samehadaku.email", null, null))
    }

    @Test
    fun serverAndSpeedSheetListsVidPlayDirectMalAndExtraProviders() {
        var pickedProvider: StreamProviderFilter? = null
        val servers = listOf(
            StreamServerOption(
                name = "VidPlay · Direct MAL (Sub)",
                url = "https://cdn.vidtube.site/master.m3u8",
                quality = "HD",
                category = "sub"
            )
        )

        composeRule.setContent {
            AnidesuTheme(themeId = AppSettings.THEME_KUROGANE) {
                ServerAndSpeedSheet(
                    servers = servers,
                    currentServerUrl = servers.first().url,
                    selectedProvider = StreamProviderFilter.AUTO,
                    isResolvingProvider = false,
                    currentSpeed = 1.0f,
                    aspectMode = 0,
                    onSelectServer = {},
                    onSelectProvider = { pickedProvider = it },
                    onSelectSpeed = {},
                    onToggleAspectMode = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("VidPlay · Direct MAL (Sub)").assertIsDisplayed()
        composeRule.onNodeWithText("VidPlay (Direct MAL · HLS)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("AnimePahe (Kwik HLS · Multi-Res)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Samehadaku (Sub Indo · HLS)").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("provider_option_vidplay_mal").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(StreamProviderFilter.VIDPLAY_MAL, pickedProvider)
    }
}
