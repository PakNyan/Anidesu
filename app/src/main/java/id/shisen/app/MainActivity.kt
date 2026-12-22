package id.shisen.app

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Base64
import android.util.Rational
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.ui.amv.AmvStudioScreen
import id.shisen.app.ui.amv.AmvStudioViewModel
import id.shisen.app.ui.detail.DetailScreen
import id.shisen.app.ui.detail.DetailViewModel
import id.shisen.app.ui.downloads.DownloadsBottomSheet
import id.shisen.app.ui.essay.EssayStudioHolder
import id.shisen.app.ui.essay.EssayStudioScreen
import id.shisen.app.ui.essay.EssayStudioViewModel
import id.shisen.app.ui.home.HomeScreen
import id.shisen.app.ui.home.HomeViewModel
import id.shisen.app.ui.navigation.AmvStudioRoute
import id.shisen.app.ui.navigation.DetailRoute
import id.shisen.app.ui.navigation.EssayStudioRoute
import id.shisen.app.ui.navigation.HomeRoute
import id.shisen.app.ui.navigation.PlayerRoute
import id.shisen.app.ui.player.PlaybackService
import id.shisen.app.ui.player.PlayerScreen
import id.shisen.app.ui.player.PlayerViewModel
import id.shisen.app.ui.settings.AppUpdateDialogs
import id.shisen.app.ui.settings.SettingsBottomSheet
import id.shisen.app.ui.theme.AnidesuAtmosphericBackdrop
import id.shisen.app.ui.theme.AnidesuTheme
import id.shisen.app.util.AmvStudioHolder
import id.shisen.app.util.AppSettings
import id.shisen.app.util.AppUpdateManager
import id.shisen.app.util.LocaleHelper
import id.shisen.app.util.PlaybackDataHolder
import id.shisen.app.util.SleepAndIdleManager
import id.shisen.app.util.configureAppCheck
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class MainActivity : ComponentActivity() {
    private val navJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var isCurrentlyInPip by mutableStateOf(false)
    private var isPlayerDestinationActive by mutableStateOf(false)
    private var pendingApkInstallFile by mutableStateOf<File?>(null)

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val file = pendingApkInstallFile
        pendingApkInstallFile = null
        if (file != null && file.isFile) {
            AppUpdateManager.onInstallPermissionResult(this, file)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase))
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

        setContent {
            val settings by AppSettings.state.collectAsStateWithLifecycle()
            val sleepState by SleepAndIdleManager.state.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            val widthSizeClass = calculateWindowSizeClass(this).widthSizeClass
            val navController = rememberNavController()
            val homeViewModel: HomeViewModel = viewModel()
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val downloads by homeViewModel.downloadsFlow.collectAsStateWithLifecycle()

            var showSettingsSheet by remember { mutableStateOf(false) }
            var showDownloadsSheet by remember { mutableStateOf(false) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(lifecycleOwner) {
                SleepAndIdleManager.recordInteraction()
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        delay(1000L)
                        SleepAndIdleManager.tick()
                    }
                }
            }

            LaunchedEffect(sleepState.shutdownReason) {
                if (sleepState.shutdownReason != null) {
                    runCatching { stopService(Intent(this@MainActivity, PlaybackService::class.java)) }
                    PlaybackDataHolder.clearPlayback()
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    window.attributes = window.attributes.apply {
                        screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                    SleepAndIdleManager.consumeShutdown()
                    if (!isFinishing && !isDestroyed) {
                        finishAndRemoveTask()
                    }
                }
            }

            var wasPlayerActive by remember { mutableStateOf(false) }
            val backStackEntry by navController.currentBackStackEntryAsState()
            LaunchedEffect(backStackEntry) {
                val route = backStackEntry?.destination?.route.orEmpty()
                isPlayerDestinationActive = route.contains("PlayerRoute")
            }

            LaunchedEffect(homeUiState.toastMessage) {
                val msg = homeUiState.toastMessage ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg)
                homeViewModel.consumeToast()
            }

            val systemIsDark = isSystemInDarkTheme()
            val isDarkAppearance = AppSettings.resolveIsDark(settings.appearanceMode, systemIsDark)

            LaunchedEffect(isPlayerDestinationActive, isDarkAppearance) {
                val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                val useLightSystemBars = !isDarkAppearance && !isPlayerDestinationActive
                controller.isAppearanceLightStatusBars = useLightSystemBars
                controller.isAppearanceLightNavigationBars = useLightSystemBars
                if (isPlayerDestinationActive) {
                    wasPlayerActive = true
                } else {
                    controller.systemBarsBehavior =
                        androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    if (wasPlayerActive && resources.configuration.smallestScreenWidthDp < 600) {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    wasPlayerActive = false
                    window.decorView.requestApplyInsets()
                }
            }

            AnidesuTheme(themeId = settings.themeId, isDark = isDarkAppearance) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!isPlayerDestinationActive) {
                        AnidesuAtmosphericBackdrop(themeId = settings.themeId)
                    }

                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = HomeRoute
                            ) {
                                composable<HomeRoute> {
                                    HomeScreen(
                                        viewModel = homeViewModel,
                                        widthSizeClass = widthSizeClass,
                                        onAnimeClick = { anime ->
                                            navController.navigate(DetailRoute(encodeAnime(anime)))
                                        },
                                        onWatchNow = { anime ->
                                            val isMovie = anime.format.equals("MOVIE", ignoreCase = true)
                                            val normalized = if (isMovie) anime.copy(totalEpisodes = 1, epsCounter = "1 Ep") else anime
                                            PlaybackDataHolder.currentAnime = normalized
                                            val epNum = if (isMovie) 1 else normalized.lastPlayedEp.takeIf { it > 0 } ?: 1
                                            val total = if (isMovie) 1 else normalized.inferReleasedEpisodeCount().coerceAtLeast(epNum)
                                            val eps = (1..total).map { n ->
                                                Episode(
                                                    number = n,
                                                    title = if (isMovie) normalized.displayTitle() else "Episode $n",
                                                    thumbnail = normalized.bannerImage.ifBlank { normalized.poster }
                                                )
                                            }
                                            PlaybackDataHolder.currentEpisode = eps.firstOrNull { it.number == epNum } ?: eps.first()
                                            PlaybackDataHolder.currentEpisodeList = eps
                                            navController.navigate(PlayerRoute) { launchSingleTop = true }
                                        },
                                        onOpenSettings = { showSettingsSheet = true },
                                        onOpenDownloads = { showDownloadsSheet = true },
                                        onOpenAmvStudio = {
                                            AmvStudioHolder.setSelection(null)
                                            navController.navigate(AmvStudioRoute) { launchSingleTop = true }
                                        }
                                    )
                                }

                                composable<DetailRoute> { entry ->
                                    val route: DetailRoute = entry.toRoute()
                                    val initialAnime = remember(route.animeJson) { decodeAnime(route.animeJson) }
                                    val detailVm: DetailViewModel = viewModel()
                                    DetailScreen(
                                        initialAnime = initialAnime,
                                        viewModel = detailVm,
                                        widthSizeClass = widthSizeClass,
                                        onBack = { navController.popBackStack() },
                                        onPlayEpisode = { anime, ep, epList ->
                                            PlaybackDataHolder.currentAnime = anime
                                            PlaybackDataHolder.currentEpisode = ep
                                            PlaybackDataHolder.currentEpisodeList = epList
                                            navController.navigate(PlayerRoute) { launchSingleTop = true }
                                        },
                                        onSelectRelated = { rel ->
                                            navController.navigate(DetailRoute(encodeAnime(rel)))
                                        },
                                        onGenreSelected = { genre ->
                                            homeViewModel.applySingleGenreAndBrowse(genre)
                                            navController.popBackStack(HomeRoute, inclusive = false)
                                        },
                                        onStudioSelected = { studio ->
                                            homeViewModel.applyStudioFilter(studio)
                                            navController.popBackStack(HomeRoute, inclusive = false)
                                        },
                                        onOpenAmvStudio = { anime, episodes ->
                                            AmvStudioHolder.setSelection(
                                                anime = anime,
                                                episodes = episodes,
                                                preselected = episodes.take(3).map { it.number }.toSet()
                                            )
                                            navController.navigate(AmvStudioRoute) { launchSingleTop = true }
                                        },
                                        onOpenEssayStudio = { anime, episodes ->
                                            EssayStudioHolder.setSelection(anime = anime, episodes = episodes)
                                            navController.navigate(EssayStudioRoute) { launchSingleTop = true }
                                        }
                                    )
                                }

                                composable<PlayerRoute>(
                                    enterTransition = { fadeIn(tween(150)) },
                                    exitTransition = { ExitTransition.None },
                                    popExitTransition = { ExitTransition.None }
                                ) {
                                    val playerVm: PlayerViewModel = viewModel()
                                    PlayerScreen(
                                        viewModel = playerVm,
                                        isInPictureInPicture = isCurrentlyInPip,
                                        onEnterPip = { enterPlayerPip() },
                                        onBack = { navController.popBackStack() },
                                        onOpenAmvStudio = { anime, episodes, epNumber ->
                                            AmvStudioHolder.setSelection(
                                                anime = anime,
                                                episodes = episodes,
                                                preselected = setOf(epNumber)
                                            )
                                            navController.navigate(AmvStudioRoute) { launchSingleTop = true }
                                        }
                                    )
                                }

                                composable<AmvStudioRoute> {
                                    val amvVm: AmvStudioViewModel = viewModel()
                                    AmvStudioScreen(
                                        viewModel = amvVm,
                                        onBack = { navController.popBackStack() },
                                        onToast = { msg -> homeViewModel.showToast(msg) },
                                        onOpenEssayStudio = { anime, episodes ->
                                            EssayStudioHolder.setSelection(anime = anime, episodes = episodes)
                                            navController.navigate(EssayStudioRoute) { launchSingleTop = true }
                                        }
                                    )
                                }

                                composable<EssayStudioRoute> {
                                    val essayVm: EssayStudioViewModel = viewModel()
                                    EssayStudioScreen(
                                        viewModel = essayVm,
                                        onBack = { navController.popBackStack() },
                                        onToast = { msg -> homeViewModel.showToast(msg) }
                                    )
                                }
                            }
                        }
                    }

                    if (showSettingsSheet) {
                        SettingsBottomSheet(
                            onDismiss = { showSettingsSheet = false },
                            onOpenDownloads = {
                                showSettingsSheet = false
                                showDownloadsSheet = true
                            },
                            onCheckUpdate = {
                                showSettingsSheet = false
                                homeViewModel.checkForUpdate(manual = true)
                            },
                            onToast = { msg -> homeViewModel.showToast(msg) }
                        )
                    }

                    if (showDownloadsSheet) {
                        DownloadsBottomSheet(
                            downloads = downloads,
                            onDismiss = { showDownloadsSheet = false },
                            onPlayOffline = { anime, ep ->
                                showDownloadsSheet = false
                                PlaybackDataHolder.currentAnime = anime
                                PlaybackDataHolder.currentEpisode = ep
                                PlaybackDataHolder.currentEpisodeList = listOf(ep)
                                navController.navigate(PlayerRoute) { launchSingleTop = true }
                            }
                        )
                    }

                    homeUiState.pendingUpdate?.let { release ->
                        AppUpdateDialogs(
                            releaseInfo = release,
                            onDismiss = homeViewModel::dismissUpdateDialog,
                            onRequestInstallPermission = { apkPath ->
                                val file = File(apkPath)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                    !packageManager.canRequestPackageInstalls()
                                ) {
                                    pendingApkInstallFile = file
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:$packageName")
                                    )
                                    unknownSourcesLauncher.launch(intent)
                                } else {
                                    AppUpdateManager.onInstallPermissionResult(this@MainActivity, file)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        SleepAndIdleManager.recordInteraction()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        SleepAndIdleManager.recordInteraction()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null && (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE)) {
            SleepAndIdleManager.recordInteraction()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        SleepAndIdleManager.recordInteraction()
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Do not auto-enter Picture-in-Picture on Home button press; PlayerScreen pauses playback on ON_PAUSE/ON_STOP.
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isCurrentlyInPip = isInPictureInPictureMode
    }

    private fun enterPlayerPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun encodeAnime(anime: Anime): String {
        val raw = navJson.encodeToString(anime)
        return Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
    }

    private fun decodeAnime(encoded: String): Anime {
        return runCatching {
            val raw = String(Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP), Charsets.UTF_8)
            navJson.decodeFromString<Anime>(raw)
        }.getOrElse { Anime() }
    }
}
