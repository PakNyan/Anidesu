package id.shisen.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import id.shisen.app.data.db.FeedCache
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.network.DnsFallbackResolver
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.service.StreamProviderFilter
import id.shisen.app.ui.detail.DetailViewModel
import id.shisen.app.ui.home.HomeViewModel
import id.shisen.app.ui.player.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.net.InetAddress
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfflineResilienceTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        HttpClientProvider.prepare(app)
        FeedCache.clearMemory()
        setNetworkConnected(false)
    }

    @After
    fun tearDown() {
        setNetworkConnected(true)
        FeedCache.clearMemory()
    }

    @Suppress("DEPRECATION")
    private fun setNetworkConnected(connected: Boolean) {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        if (!connected) {
            shadowCm.clearAllNetworks()
            shadowCm.setActiveNetworkInfo(null)
            shadowCm.setDefaultNetworkActive(false)
        } else {
            val ni = org.robolectric.shadows.ShadowNetworkInfo.newInstance(
                android.net.NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_WIFI,
                0,
                true,
                true
            )
            shadowCm.setActiveNetworkInfo(ni)
            shadowCm.setDefaultNetworkActive(true)
        }
    }

    @Test
    fun offlineCheckAndDnsLookupFailFastWithoutHanging() {
        assertFalse(HttpClientProvider.isNetworkAvailable(app))

        val resolver = DnsFallbackResolver(OkHttpClient())
        val start = System.currentTimeMillis()
        var thrown: Throwable? = null
        try {
            resolver.lookup("graphql.anilist.co")
        } catch (t: Throwable) {
            thrown = t
        }
        val elapsedMs = System.currentTimeMillis() - start

        assertTrue(thrown is UnknownHostException)
        assertTrue("Offline DNS took too long: ${elapsedMs}ms", elapsedMs < 1500L)

        // Loopback remains resolvable even when offline
        val loopback = resolver.lookup("127.0.0.1")
        assertTrue(loopback.isNotEmpty() && loopback.first() == InetAddress.getByName("127.0.0.1"))
    }

    @Test
    fun homeViewModelUsesStaleCacheAndHandlesAllActionsOfflineWithoutCrash() = runBlocking {
        val repo = AnidesuRepository.getInstance(app)
        val cachedItems = listOf(
            Anime(id = 101, anilistId = 101, slug = "cached-offline-101", title = "Cached Anime")
        )
        // Store expired cache entry (ttlMs = -10_000L) so fresh get() misses and stale getStale() recovers
        repo.setCache("feed_trending_false", Json.encodeToString(cachedItems), -10_000L)

        val vm = HomeViewModel(app)
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoadingHome) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(50L)
            }
        }

        assertFalse(vm.uiState.value.homeError)
        assertEquals(1, vm.uiState.value.homeSections["trending"]?.size)

        vm.loadOngoing(force = true)
        vm.loadSchedule()
        vm.loadCatalog(1)
        vm.openSurpriseCard()
        vm.checkForUpdate(manual = true)
        ShadowLooper.idleMainLooper()

        assertFalse(vm.uiState.value.isLoadingOngoing)
        assertFalse(vm.uiState.value.isLoadingSchedule)
        assertFalse(vm.uiState.value.isLoadingCatalog)
        assertFalse(vm.uiState.value.isCheckingUpdate)
    }

    @Test
    fun detailAndPlayerViewModelsSurviveOfflineStateCleanly() = runBlocking {
        val anime = Anime(id = 202, anilistId = 202, slug = "offline-anime-202", title = "Offline Test", totalEpisodes = 3)
        val detailVm = DetailViewModel(app)
        detailVm.bindAnime(anime)

        withTimeout(5_000L) {
            while (detailVm.uiState.value.isLoadingDetails) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(50L)
            }
        }
        assertEquals(3, detailVm.uiState.value.episodes.size)

        val playerVm = PlayerViewModel(app)
        val ep = Episode(number = 1, title = "Episode 1")
        playerVm.loadEpisode(anime, ep, listOf(ep))

        withTimeout(5_000L) {
            while (playerVm.uiState.value.isResolvingStream) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(50L)
            }
        }

        assertNotNull(playerVm.uiState.value.streamError)
        playerVm.resolveFromProvider(StreamProviderFilter.HIANIME)
        playerVm.searchFansubSubtitles("Offline Test", 1)
        playerVm.reportPlaybackError("Offline")
        ShadowLooper.idleMainLooper()
        assertFalse(playerVm.uiState.value.isResolvingProvider)
        assertFalse(playerVm.uiState.value.isSearchingFansub)
    }
}
