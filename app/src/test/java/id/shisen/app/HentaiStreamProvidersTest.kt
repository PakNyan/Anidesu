package id.shisen.app

import android.util.Base64
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.service.HanimeTvClient
import id.shisen.app.data.service.HentaiMamaClient
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.data.service.WatchHentaiClient
import id.shisen.app.util.TitleMatcher
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class HentaiStreamProvidersTest {

    @Test
    fun titleMatcherHandlesTheAnimationAndTrailingEpisodeNumbers() {
        val queries = TitleMatcher.buildCleanSearchQueries(
            listOf("Rance 01: Hikari wo Motomete The Animation")
        )
        assertTrue(queries.any { it.equals("Rance 01", ignoreCase = true) })
        assertTrue(queries.any { it.contains("Hikari wo Motomete", ignoreCase = true) && !it.contains("Animation", ignoreCase = true) })
        assertEquals("Euphoria", TitleMatcher.stripTrailingEpisodeSuffix("Euphoria 2"))
        assertEquals("Master Piece", TitleMatcher.stripTrailingEpisodeSuffix("Master Piece The Animation"))

        val searchPayload = JSONObject().apply {
            val hits = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("slug", "euphoria-2")
                        put("name", "Euphoria 2")
                    }
                )
                put(
                    JSONObject().apply {
                        put("slug", "rance-01-hikari-o-motomete-2")
                        put("name", "Rance 01 Hikari o Motomete 2")
                    }
                )
            }
            put("hits", hits.toString())
        }.toString()

        assertEquals(
            "euphoria-2",
            HanimeTvClient.matchVideoSlugFromSearchJson(
                searchJson = searchPayload,
                targetTitles = listOf("Euphoria"),
                targetFormat = "OVA"
            )
        )
        assertEquals(
            "rance-01-hikari-o-motomete-2",
            HanimeTvClient.matchVideoSlugFromSearchJson(
                searchJson = searchPayload,
                targetTitles = listOf("Rance 01: Hikari wo Motomete The Animation"),
                targetFormat = "OVA"
            )
        )
    }

    @Test
    fun hanimeFallbackHtmlExtractorRecoversDirectStreamsFromNonJsonNuxt() {
        val jsHtml = """
            <script>window.__NUXT__=(function(a,b){return {url:"https:\/\/cdn.hanime.tv\/hls\/720p.m3u8?token=abc",thumb:"https://cdn.hanime.tv/thumb.mp4"};}("x","y"));</script>
        """.trimIndent()
        val fallbackJson = HanimeTvClient.extractFallbackManifestJsonFromHtml(jsHtml)
        assertNotNull(fallbackJson)
        val streams = HanimeTvClient.parseVideoManifestStreams(fallbackJson!!)
        assertEquals(1, streams.size)
        assertEquals("https://cdn.hanime.tv/hls/720p.m3u8?token=abc", streams[0].url)
        assertTrue(streams[0].isHls)
        assertEquals("720p", streams[0].quality)
    }

    @Test
    fun hentaiMamaClientParsesSearchEpisodeTokensAndPackedVideo() {
        val searchHtml = """
            <div class="search-page">
              <article class="item">
                <div class="title"><a href="https://hentaimama.io/tvshows/kuroinu/">Kuroinu The Animation</a></div>
              </article>
            </div>
        """.trimIndent()
        assertEquals(
            "https://hentaimama.io/tvshows/kuroinu/",
            HentaiMamaClient.matchSeriesUrlFromSearchHtml(
                searchHtml,
                "https://hentaimama.io",
                listOf("Kuroinu: Kedakaki Seijo wa Hakudaku ni Somaru", "Kuroinu")
            )
        )

        val seriesHtml = """
            <div class="episodios">
              <li><a href="/episodes/kuroinu-episode-1/">Episode 1</a></li>
              <li><a href="/episodes/kuroinu-episode-2/">Episode 2</a></li>
            </div>
        """.trimIndent()
        assertEquals(
            "https://hentaimama.io/episodes/kuroinu-episode-2/",
            HentaiMamaClient.findEpisodeUrlFromHtml(seriesHtml, "https://hentaimama.io/tvshows/kuroinu/", 2)
        )

        val epHtml = """
            <script>
              jQuery.post('/wp-admin/admin-ajax.php', { action: 'get_player_content', a: 'token12345abc' });
            </script>
        """.trimIndent()
        assertEquals(listOf("token12345abc"), HentaiMamaClient.parseAjaxPlayerTokens(epHtml))

        val packedEmbedHtml = """
            <script>eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}('0("1://2.3/4/5.6");',7,7,'play|https|cdn|hentaimama|vid|720p|mp4'.split('|')))</script>
        """.trimIndent()
        val urls = HentaiMamaClient.extractPlayableUrlsFromEmbedHtml(packedEmbedHtml, "https://hentaimama.io")
        assertTrue(urls.contains("https://cdn.hentaimama/vid/720p.mp4"))
    }

    @Test
    fun watchHentaiClientParsesSearchDooPlayAndBase64Mirrors() {
        val searchHtml = """
            <div class="listupd">
              <article>
                <h2><a href="/hentai/mankitsu-happening/">Mankitsu Happening</a></h2>
              </article>
            </div>
        """.trimIndent()
        assertEquals(
            "https://watchhentai.net/hentai/mankitsu-happening/",
            WatchHentaiClient.matchSeriesUrlFromSearchHtml(
                searchHtml,
                "https://watchhentai.net",
                listOf("Mankitsu Happening")
            )
        )

        val b64Iframe = Base64.encodeToString(
            "<iframe src=\"https://embed.watchhentai.net/player/123\"></iframe>".toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
        val epHtml = """
            <ul>
              <li class="dooplay_player_option" data-post="555" data-nume="1" data-type="tv"><span class="title">Main Server</span></li>
            </ul>
            <select class="mirror">
              <option value="$b64Iframe">Mirror HLS</option>
            </select>
            <script>jwplayer("v").setup({file: "https://cdn.watchhentai.net/master.m3u8"});</script>
        """.trimIndent()

        val dooOpts = WatchHentaiClient.parseDooPlayPlayerOptions(epHtml)
        assertEquals(1, dooOpts.size)
        assertEquals("555", dooOpts[0].postId)
        assertEquals("1", dooOpts[0].nume)

        val opts = mutableListOf<StreamServerOption>()
        val embeds = linkedSetOf<Pair<String, String>>()
        WatchHentaiClient.extractCandidatesFromEpisodeHtml(
            epHtml = epHtml,
            epUrl = "https://watchhentai.net/episodes/mankitsu-happening-episode-1/",
            mirrorLabel = "WatchHentai",
            options = opts,
            embedTargets = embeds
        )
        assertTrue(opts.any { it.url == "https://cdn.watchhentai.net/master.m3u8" && it.isHls })
        assertTrue(embeds.any { it.second == "https://embed.watchhentai.net/player/123" })
        assertTrue(StreamProviderFilter.HENTAIMAMA in StreamProviderFilter.entries)
        assertTrue(StreamProviderFilter.WATCHHENTAI in StreamProviderFilter.entries)
    }
}
