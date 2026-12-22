package id.shisen.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import id.shisen.app.R
import id.shisen.app.data.download.EpisodeDownloadManager
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.subtitle.AudioSpeechSyncEngine
import id.shisen.app.util.AppSettings
import id.shisen.app.util.EpisodeEndAction
import id.shisen.app.util.HapticHelper
import id.shisen.app.util.SettingsSnapshot
import id.shisen.app.util.SleepAndIdleManager
import id.shisen.app.util.SleepShutdownReason
import id.shisen.app.util.SleepTimerState
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    isInPictureInPicture: Boolean,
    onEnterPip: () -> Unit,
    onBack: () -> Unit,
    onOpenAmvStudio: (id.shisen.app.data.model.Anime, List<id.shisen.app.data.model.Episode>, Int) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val config = LocalConfiguration.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val watchedEpisodes by viewModel.watchedEpisodesFlow.collectAsStateWithLifecycle()
    val progressMap by viewModel.progressMapFlow.collectAsStateWithLifecycle()
    val settings by AppSettings.state.collectAsStateWithLifecycle()
    val sleepState by SleepAndIdleManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.startFromHolder()
    }

    // Default to portrait watch view; user can toggle fullscreen landscape explicitly.
    var isFullscreen by rememberSaveable { mutableStateOf(false) }

    val isTablet = remember(config) { config.smallestScreenWidthDp >= 600 }
    val previousOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    val wasPortrait = remember(activity) {
        (activity?.resources?.configuration?.orientation ?: Configuration.ORIENTATION_PORTRAIT) == Configuration.ORIENTATION_PORTRAIT
    }

    val restoreOrientationAndBars = remember(activity, isTablet, wasPortrait, previousOrientation) {
        {
            val win = activity?.window
            if (win != null) {
                win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                win.attributes = win.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                val controller = WindowCompat.getInsetsController(win, win.decorView)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                controller.show(WindowInsetsCompat.Type.systemBars())
                win.decorView.requestApplyInsets()
            }
            activity?.requestedOrientation = when {
                !isTablet -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                wasPortrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else -> previousOrientation
            }
        }
    }

    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            restoreOrientationAndBars()
        }
    }

    LaunchedEffect(isFullscreen, isInPictureInPicture, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (isFullscreen && !isInPictureInPicture) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity.requestedOrientation = if (!isTablet) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else previousOrientation
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            window.decorView.requestApplyInsets()
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var aspectMode by remember { mutableIntStateOf(0) } // 0=FIT, 1=ZOOM, 2=FILL
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var gestureHudProgress by remember { mutableStateOf<Float?>(null) }

    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showFansubSearch by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showServerSpeedSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showEpisodesDrawer by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }

    val dynamicHeadersRef = remember { AtomicReference<Map<String, String>>(emptyMap()) }
    val playerViewRef = remember { AtomicReference<PlayerView?>(null) }
    val currentPosAtomicMs = remember { AtomicLong(0L) }
    val isPlayerReleased = remember { AtomicBoolean(false) }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.consumeToast()
    }

    val exoPlayer = remember(context) {
        val vadProcessor = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                runCatching { AudioSpeechSyncEngine.configureFormat(sampleRateHz, channelCount, encoding) }
                runCatching { viewModel.configureAudioFormat(sampleRateHz, channelCount, encoding) }
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                val posMs = currentPosAtomicMs.get()
                runCatching { AudioSpeechSyncEngine.ingestPcm(buffer, posMs * 1000L) }
                runCatching { viewModel.ingestAudioPcm(buffer, posMs) }
            }
        })

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                ctx: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(ctx)
                    .setAudioProcessors(arrayOf(vadProcessor))
                    .build()
            }
        }.setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(12_000, 35_000, 800, 1_500)
            .build()

        val okHttpFactory = OkHttpDataSource.Factory(HttpClientProvider.getClient())
            .setUserAgent(HttpClientProvider.USER_AGENT)

        val headerFactory = DataSource.Factory {
            val upstream = okHttpFactory.createDataSource()
            object : DataSource {
                override fun addTransferListener(tl: TransferListener) = upstream.addTransferListener(tl)
                override fun open(dataSpec: DataSpec): Long {
                    val merged = HashMap<String, String>()
                    dataSpec.httpRequestHeaders.forEach { (k, v) ->
                        val ck = k.replace("\r", "").replace("\n", "").trim()
                        val cv = v.replace("\r", "").replace("\n", "").trim()
                        if (ck.isNotEmpty() && cv.isNotEmpty()) merged[ck] = cv
                    }
                    dynamicHeadersRef.get().forEach { (k, v) ->
                        val ck = k.replace("\r", "").replace("\n", "").trim()
                        val cv = v.replace("\r", "").replace("\n", "").trim()
                        if (ck.isNotEmpty() && cv.isNotEmpty()) merged[ck] = cv
                    }
                    if ("Referer" !in merged) {
                        val host = dataSpec.uri.host.orEmpty()
                        val ref = NetworkConfig.resolveAppropriateReferer(host, "", dataSpec.uri.toString())
                            .replace("\r", "").replace("\n", "").trim()
                        if (ref.isNotBlank()) merged["Referer"] = ref
                    }
                    return upstream.open(dataSpec.buildUpon().setHttpRequestHeaders(merged).build())
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int) = upstream.read(buffer, offset, length)
                override fun getUri(): Uri? = upstream.uri
                override fun getResponseHeaders() = upstream.responseHeaders
                override fun close() = upstream.close()
            }
        }

        // Read-only offline cache lookup: prevents main-thread blocking and concurrent writes during streaming
        val safeDataSourceFactory = DataSource.Factory {
            val readyCache = EpisodeDownloadManager.getInstance(context).getCacheIfReady()
            if (readyCache != null) {
                CacheDataSource.Factory()
                    .setCache(readyCache)
                    .setUpstreamDataSourceFactory(headerFactory)
                    .setCacheWriteDataSinkFactory(null)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
            } else {
                headerFactory.createDataSource()
            }
        }

        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(safeDataSourceFactory))
            .build()
    }

    val saveCurrentProgress = remember(exoPlayer, viewModel) {
        {
            if (!isPlayerReleased.get()) {
                runCatching { viewModel.saveProgress(exoPlayer.currentPosition, exoPlayer.duration) }
            }
            Unit
        }
    }

    DisposableEffect(exoPlayer) {
        val cleanupHook: () -> Unit = {
            if (!isPlayerReleased.get()) {
                saveCurrentProgress()
                runCatching {
                    exoPlayer.playWhenReady = false
                    exoPlayer.pause()
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                }
            }
            playerViewRef.get()?.keepScreenOn = false
            restoreOrientationAndBars()
        }
        SleepAndIdleManager.registerPlayerCleanup(cleanupHook)

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isPlayerReleased.get()) return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    runCatching { viewModel.saveProgress(exoPlayer.duration, exoPlayer.duration) }
                    when (SleepAndIdleManager.onEpisodeCompleted()) {
                        EpisodeEndAction.TRIGGER_SLEEP_SHUTDOWN -> Unit
                        EpisodeEndAction.ADVANCE_NEXT_EPISODE -> {
                            if (!viewModel.playNextEpisode()) {
                                SleepAndIdleManager.triggerShutdown(SleepShutdownReason.EPISODE_TIMER)
                            }
                        }
                        EpisodeEndAction.NONE -> {
                            if (AppSettings.isAutoNextEnabled(context)) {
                                viewModel.playNextEpisode()
                            }
                        }
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (!isPlayerReleased.get()) isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (isPlayerReleased.get()) return
                val heights = buildSet {
                    for (group in tracks.groups) {
                        if (group.type != C.TRACK_TYPE_VIDEO) continue
                        for (i in 0 until group.length) {
                            val h = group.getTrackFormat(i).height
                            if (h in 144..4320) add(h)
                        }
                    }
                }.sortedDescending()
                viewModel.updateAdaptiveVideoHeights(heights)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (isPlayerReleased.get()) return
                isBuffering = false
                viewModel.reportPlaybackError(error.errorCodeName)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            SleepAndIdleManager.unregisterPlayerCleanup(cleanupHook)
            if (isPlayerReleased.compareAndSet(false, true)) {
                runCatching { viewModel.saveProgress(exoPlayer.currentPosition, exoPlayer.duration) }
                runCatching { exoPlayer.removeListener(listener) }
                runCatching { playerViewRef.getAndSet(null)?.player = null }
                runCatching { exoPlayer.release() }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer, activity) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (isPlayerReleased.get()) return@LifecycleEventObserver
            val inPip = isInPictureInPicture || (activity?.isInPictureInPictureMode == true)
            if ((event == Lifecycle.Event.ON_PAUSE && !inPip) || event == Lifecycle.Event.ON_STOP) {
                saveCurrentProgress()
                runCatching {
                    if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                        exoPlayer.playWhenReady = false
                        exoPlayer.pause()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    val activeSource = uiState.streamSource

    LaunchedEffect(activeSource?.url, uiState.streamReloadToken) {
        if (isPlayerReleased.get()) return@LaunchedEffect
        val src = activeSource
        if (src == null) {
            isBuffering = false
            runCatching {
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            }
            return@LaunchedEffect
        }
        dynamicHeadersRef.set(src.headers)
        isBuffering = true
        val startPos = if (uiState.resumePositionMs > 3000L) uiState.resumePositionMs else 0L
        val itemBuilder = MediaItem.Builder().setUri(src.url)
        if (src.isHls || src.url.contains(".m3u8", ignoreCase = true)) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (src.url.contains(".mp4", ignoreCase = true)) {
            itemBuilder.setMimeType(MimeTypes.VIDEO_MP4)
        }
        runCatching {
            exoPlayer.setMediaItem(itemBuilder.build(), startPos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }.onFailure { err ->
            isBuffering = false
            viewModel.reportPlaybackError(err.message ?: "PLAYER_PREPARE_FAILED")
        }
    }

    LaunchedEffect(uiState.currentSpeed) {
        if (!isPlayerReleased.get()) {
            runCatching { exoPlayer.playbackParameters = PlaybackParameters(uiState.currentSpeed) }
        }
    }

    LaunchedEffect(exoPlayer, uiState.selectedAdaptiveHeight, uiState.streamReloadToken) {
        if (isPlayerReleased.get()) return@LaunchedEffect
        applyAdaptiveHeightSelection(exoPlayer, uiState.selectedAdaptiveHeight)
    }

    LaunchedEffect(exoPlayer, activeSource?.url) {
        var tick = 0
        while (!isPlayerReleased.get()) {
            val pos = runCatching { exoPlayer.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
            val dur = runCatching { exoPlayer.duration }.getOrDefault(0L).coerceAtLeast(0L)
            currentPosAtomicMs.set(pos)
            currentPosMs = pos
            durationMs = dur
            viewModel.updatePlaybackPosition(pos, dur) { seekTarget ->
                if (!isPlayerReleased.get()) runCatching { exoPlayer.seekTo(seekTarget) }
            }
            if (++tick % 25 == 0 && pos > 5000L) {
                viewModel.saveProgress(pos, dur)
            }
            delay(200L)
        }
    }

    LaunchedEffect(uiState.showControls, isPlaying) {
        if (uiState.showControls && isPlaying && !uiState.isLocked) {
            delay(4000L)
            viewModel.setShowControls(false)
        }
    }

    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1100L)
            gestureHudText = null
            gestureHudProgress = null
        }
    }

    val exitPlayerCleanly = {
        saveCurrentProgress()
        restoreOrientationAndBars()
        onBack()
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            exitPlayerCleanly()
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var brightnessFrac by remember {
        val winBright = activity?.window?.attributes?.screenBrightness ?: -1f
        val init = if (winBright in 0f..1f) winBright else {
            runCatching {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
            }.getOrDefault(0.5f).coerceIn(0.05f, 1f)
        }
        mutableFloatStateOf(init)
    }

    val playerSurface: @Composable (Modifier) -> Unit = { surfaceModifier ->
        VideoPlayerSurface(
            modifier = surfaceModifier,
            exoPlayer = exoPlayer,
            playerViewRef = playerViewRef,
            uiState = uiState,
            settings = settings,
            sleepState = sleepState,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            currentPosMs = currentPosMs,
            durationMs = durationMs,
            aspectMode = aspectMode,
            isFullscreen = isFullscreen,
            isInPictureInPicture = isInPictureInPicture,
            gestureHudText = gestureHudText,
            gestureHudProgress = gestureHudProgress,
            onToggleControls = viewModel::toggleControls,
            onDoubleTapSeek = { leftSide ->
                if (!isPlayerReleased.get()) {
                    runCatching {
                        val delta = if (leftSide) -10_000L else 10_000L
                        val maxDur = exoPlayer.duration.coerceAtLeast(0L)
                        val basePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val target = if (maxDur > 0L) (basePos + delta).coerceIn(0L, maxDur)
                        else (basePos + delta).coerceAtLeast(0L)
                        exoPlayer.seekTo(target)
                        currentPosMs = target
                        gestureHudProgress = null
                        gestureHudText = if (leftSide) "⏪ -10 detik" else "⏩ +10 detik"
                        if (AppSettings.isHapticEnabled(context)) {
                            activity?.window?.decorView?.let { HapticHelper.light(context, it) }
                        }
                    }
                }
            },
            onLongPressSpeed = {
                val nextSpd = if (uiState.currentSpeed >= 1.9f) 1.0f else 2.0f
                viewModel.setPlaybackSpeed(nextSpd)
                gestureHudProgress = null
                gestureHudText = "${nextSpd}x Kecepatan"
            },
            onAdjustBrightness = { delta ->
                brightnessFrac = (brightnessFrac + delta).coerceIn(0.02f, 1f)
                activity?.window?.attributes = activity?.window?.attributes?.apply {
                    screenBrightness = brightnessFrac
                }
                gestureHudProgress = brightnessFrac
                gestureHudText = "Kecerahan ${(brightnessFrac * 100).roundToInt()}%"
            },
            onAdjustVolume = { nextFrac ->
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val nextVol = (nextFrac * maxVol).roundToInt().coerceIn(0, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                gestureHudProgress = nextFrac
                gestureHudText = "Volume ${(nextFrac * 100).roundToInt()}%"
            },
            readCurrentVolumeFraction = {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                curVol.toFloat() / maxVol.toFloat()
            },
            onBackClick = {
                if (isFullscreen) isFullscreen = false else exitPlayerCleanly()
            },
            onEnterPip = onEnterPip,
            onOpenSubtitleSheet = { showSubtitleSheet = true },
            onOpenServerSpeedSheet = { showServerSpeedSheet = true },
            onOpenSleepSheet = { showSleepSheet = true },
            onOpenEpisodesDrawer = { showEpisodesDrawer = true },
            onToggleFullscreen = { isFullscreen = !isFullscreen },
            onToggleLock = viewModel::toggleLock,
            onPlayPrevious = {
                saveCurrentProgress()
                viewModel.playPreviousEpisode()
            },
            onPlayNext = {
                saveCurrentProgress()
                viewModel.playNextEpisode()
            },
            onSkipActiveSegment = {
                viewModel.skipActiveSegment { target ->
                    if (!isPlayerReleased.get()) {
                        runCatching {
                            exoPlayer.seekTo(target)
                            currentPosMs = target
                        }
                    }
                }
            },
            onRetryStream = {
                viewModel.loadEpisode(uiState.anime, uiState.episode, uiState.episodes, clearCaches = true)
            }
        )
    }

    val fullscreenOrPip = isFullscreen || isInPictureInPicture
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (fullscreenOrPip) Color.Black else MaterialTheme.colorScheme.background)
            .testTag(if (fullscreenOrPip) "player_fullscreen_container" else "player_portrait_container")
    ) {
        // Keep status-bar placeholder in the tree (collapsing to 0dp in fullscreen/PiP) so PlayerView is never destroyed mid-playback
        Box(
            modifier = if (fullscreenOrPip) {
                Modifier.fillMaxWidth().height(0.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .windowInsetsPadding(WindowInsets.statusBars)
            }
        )

        key("persistent_player_surface") {
            playerSurface(
                if (fullscreenOrPip) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .testTag("player_portrait_video_box")
                }
            )
        }

        if (!fullscreenOrPip) {
            PortraitWatchContent(
                uiState = uiState,
                watchedEpisodes = watchedEpisodes,
                progressMap = progressMap,
                sleepState = sleepState,
                onSelectEpisode = { ep ->
                    if (ep.number != uiState.episode.number) {
                        saveCurrentProgress()
                        viewModel.loadEpisode(uiState.anime, ep, uiState.episodes)
                    }
                },
                onPreviousEpisode = {
                    saveCurrentProgress()
                    viewModel.playPreviousEpisode()
                },
                onNextEpisode = {
                    saveCurrentProgress()
                    viewModel.playNextEpisode()
                },
                onOpenSubtitleSheet = { showSubtitleSheet = true },
                onOpenServerSpeedSheet = { showServerSpeedSheet = true },
                onOpenQualitySheet = { showQualitySheet = true },
                onSelectResolution = viewModel::selectResolutionChoice,
                onOpenSleepSheet = { showSleepSheet = true },
                onOpenAmvStudio = {
                    saveCurrentProgress()
                    onOpenAmvStudio(uiState.anime, uiState.episodes, uiState.episode.number)
                },
                onEnterFullscreen = { isFullscreen = true },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showSubtitleSheet) {
        SubtitlePickerSheet(
            uiState = uiState,
            onSelectSmartMergeId = viewModel::forceSmartMergeId,
            onSelectDeepTranslate = viewModel::triggerDeepTranslate,
            onSelectGeminiAudioMode = viewModel::startGeminiAudioSubtitles,
            onSaveGeminiKey = viewModel::saveGeminiApiKey,
            onSelectTrack = viewModel::switchToTrack,
            onDisableSubtitles = viewModel::disableSubtitles,
            onClearSubtitleCache = { viewModel.clearSubtitleCache(context) },
            onOpenFansubSearch = {
                viewModel.searchFansubSubtitles(uiState.anime.displayTitle(), uiState.episode.number)
                showFansubSearch = true
            },
            onOpenSyncDialog = { showSyncDialog = true },
            onOpenStyleDialog = { showStyleDialog = true },
            onLoadCustomUrl = viewModel::loadCustomSubtitleUrl,
            onLoadLocalUri = { uri -> viewModel.loadLocalSubtitleUri(context, uri) },
            onDismiss = { showSubtitleSheet = false }
        )
    }

    if (showFansubSearch) {
        FansubSearchDialog(
            uiState = uiState,
            onSearch = viewModel::searchFansubSubtitles,
            onSelectItem = viewModel::applyFansubSearchItem,
            onDismiss = { showFansubSearch = false }
        )
    }

    if (showSyncDialog) {
        SubtitleSyncDialog(
            uiState = uiState,
            onAdjustOffset = viewModel::adjustOffset,
            onSetFpsRatio = viewModel::setFpsSpeedRatio,
            onRunVadSync = viewModel::runVadAutoSync,
            onReset = viewModel::resetOffsetAndFps,
            onDismiss = { showSyncDialog = false }
        )
    }

    if (showStyleDialog) {
        SubtitleStyleDialog(
            settings = settings,
            onDismiss = { showStyleDialog = false }
        )
    }

    if (showServerSpeedSheet) {
        ServerAndSpeedSheet(
            servers = uiState.allAvailableServers(),
            currentServerUrl = uiState.streamSource?.url,
            selectedProvider = uiState.selectedStreamProvider,
            isResolvingProvider = uiState.isResolvingProvider,
            currentSpeed = uiState.currentSpeed,
            aspectMode = aspectMode,
            onSelectServer = { srv -> viewModel.switchToStreamServer(srv) },
            onSelectProvider = { prov -> viewModel.resolveFromProvider(prov) },
            onSelectSpeed = viewModel::setPlaybackSpeed,
            onToggleAspectMode = { aspectMode = (aspectMode + 1) % 3 },
            onDismiss = { showServerSpeedSheet = false }
        )
    }

    if (showQualitySheet) {
        QualityPickerSheet(
            uiState = uiState,
            onSelectResolution = viewModel::selectResolutionChoice,
            onDismiss = { showQualitySheet = false }
        )
    }

    if (showEpisodesDrawer) {
        EpisodeDrawerSheet(
            episodes = uiState.episodes,
            currentEpisodeNumber = uiState.episode.number,
            onSelectEpisode = { ep ->
                saveCurrentProgress()
                viewModel.loadEpisode(uiState.anime, ep, uiState.episodes)
            },
            onDismiss = { showEpisodesDrawer = false }
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            sleepState = sleepState,
            onSetDurationMs = { durationMs -> SleepAndIdleManager.setDurationTimer(durationMs) },
            onSetEpisodeCount = { count -> SleepAndIdleManager.setEpisodeTimer(count) },
            onCancelTimer = { SleepAndIdleManager.cancelSleepTimer() },
            onDismiss = { showSleepSheet = false }
        )
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoPlayerSurface(
    modifier: Modifier,
    exoPlayer: ExoPlayer,
    playerViewRef: AtomicReference<PlayerView?>,
    uiState: PlayerUiState,
    settings: SettingsSnapshot,
    sleepState: SleepTimerState,
    isPlaying: Boolean,
    isBuffering: Boolean,
    currentPosMs: Long,
    durationMs: Long,
    aspectMode: Int,
    isFullscreen: Boolean,
    isInPictureInPicture: Boolean,
    gestureHudText: String?,
    gestureHudProgress: Float?,
    onToggleControls: () -> Unit,
    onDoubleTapSeek: (leftSide: Boolean) -> Unit,
    onLongPressSpeed: () -> Unit,
    onAdjustBrightness: (Float) -> Unit,
    onAdjustVolume: (Float) -> Unit,
    readCurrentVolumeFraction: () -> Float,
    onBackClick: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSubtitleSheet: () -> Unit,
    onOpenServerSpeedSheet: () -> Unit,
    onOpenSleepSheet: () -> Unit,
    onOpenEpisodesDrawer: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onSkipActiveSegment: () -> Unit,
    onRetryStream: () -> Unit
) {
    var dragStartIsLeft by remember { mutableStateOf(true) }
    var accumulatedVolFrac by remember { mutableFloatStateOf(0.5f) }

    Box(
        modifier = modifier.background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isClickable = false
                    isFocusable = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                playerViewRef.set(playerView)
                if (playerView.player !== exoPlayer) {
                    playerView.player = exoPlayer
                }
                val targetResize = when (aspectMode) {
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                if (playerView.resizeMode != targetResize) {
                    playerView.resizeMode = targetResize
                }
            },
            onRelease = { playerView ->
                playerView.player = null
                playerViewRef.compareAndSet(playerView, null)
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture layer: 1x tap toggles overlay, double tap left/right -/+10s, vertical swipe left/right brightness/volume.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(uiState.isLocked) {
                    detectTapGestures(
                        onTap = {
                            SleepAndIdleManager.recordInteraction()
                            onToggleControls()
                        },
                        onDoubleTap = { offset ->
                            SleepAndIdleManager.recordInteraction()
                            if (uiState.isLocked) return@detectTapGestures
                            onDoubleTapSeek(offset.x < size.width / 2f)
                        },
                        onLongPress = {
                            SleepAndIdleManager.recordInteraction()
                            if (uiState.isLocked) return@detectTapGestures
                            onLongPressSpeed()
                        }
                    )
                }
                .pointerInput(uiState.isLocked) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            SleepAndIdleManager.recordInteraction()
                            dragStartIsLeft = startOffset.x < size.width / 2f
                            accumulatedVolFrac = readCurrentVolumeFraction()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            SleepAndIdleManager.recordInteraction()
                            if (uiState.isLocked) return@detectVerticalDragGestures
                            change.consume()
                            val step = -dragAmount / (size.height.coerceAtLeast(240) * 0.65f)
                            if (dragStartIsLeft) {
                                onAdjustBrightness(step)
                            } else {
                                accumulatedVolFrac = (accumulatedVolFrac + step).coerceIn(0f, 1f)
                                onAdjustVolume(accumulatedVolFrac)
                            }
                        }
                    )
                }
        )

        // Subtitle overlay
        val subColor = remember(settings.subTextColorHex) {
            runCatching { Color(android.graphics.Color.parseColor(settings.subTextColorHex)) }.getOrElse { Color.White }
        }
        val displayedSub = uiState.currentSubtitleText
        if (displayedSub.isNotBlank() || (uiState.isSubtitleLoading && uiState.subtitleStatusText != null)) {
            val bottomOffset = when {
                isInPictureInPicture -> 8.dp
                uiState.showControls && isFullscreen -> 92.dp
                uiState.showControls && !isFullscreen -> 64.dp
                !isFullscreen -> minOf(settings.subBottomPaddingDp, 18).dp
                else -> settings.subBottomPaddingDp.dp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = bottomOffset)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = settings.subBgAlpha / 255f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = displayedSub.ifBlank { uiState.subtitleStatusText.orEmpty() },
                        color = subColor,
                        fontSize = (if (isFullscreen) settings.subTextSizeSp else (settings.subTextSizeSp - 2f).coerceAtLeast(12f)).sp,
                        fontWeight = if (settings.subBold) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            shadow = if (settings.subOutlineEnabled) {
                                Shadow(color = Color.Black, offset = Offset(1.5f, 1.5f), blurRadius = 3f)
                            } else null
                        ),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Loading / Stream Error center state
        if (uiState.isResolvingStream || (isBuffering && uiState.streamError == null)) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                if (uiState.isResolvingStream) {
                    Text(
                        text = stringResource(R.string.player_preparing_stream),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        } else if (uiState.streamError != null) {
            Surface(
                color = Color.Black.copy(alpha = 0.86f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = uiState.streamError ?: "Stream tidak tersedia",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRetryStream,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Coba Lagi")
                        }
                        OutlinedButton(
                            onClick = onOpenServerSpeedSheet,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("player_error_server_button")
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pilih Server")
                        }
                    }
                }
            }
        }

        // Gesture feedback pill
        gestureHudText?.let { msg ->
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                    gestureHudProgress?.let { frac ->
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            modifier = Modifier
                                .width(110.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                        )
                    }
                }
            }
        }

        // AniSkip OP/ED Pill
        if (!isInPictureInPicture && uiState.activeSkipType != null && uiState.activeSkipEndMs > currentPosMs) {
            Button(
                onClick = onSkipActiveSegment,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 16.dp,
                        bottom = when {
                            uiState.showControls && isFullscreen -> 96.dp
                            uiState.showControls && !isFullscreen -> 64.dp
                            !isFullscreen -> 14.dp
                            else -> 32.dp
                        }
                    )
                    .height(48.dp)
                    .testTag("player_skip_op_ed_button")
            ) {
                Text(
                    if (uiState.activeSkipType == "OP") stringResource(R.string.player_skip_op)
                    else stringResource(R.string.player_skip_ed)
                )
            }
        }

        // Controls HUD
        AnimatedVisibility(
            visible = uiState.showControls && !isInPictureInPicture,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val hudContainerModifier = if (isFullscreen) {
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            } else {
                Modifier.fillMaxSize()
            }

            if (uiState.isLocked) {
                Box(modifier = hudContainerModifier) {
                    IconButton(
                        onClick = onToggleLock,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(16.dp)
                            .size(48.dp)
                            .testTag("player_unlock_button")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = stringResource(R.string.player_unlock),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                val topBtnVisual = if (isFullscreen) 36.dp else 32.dp
                val topIconSize = if (isFullscreen) 19.dp else 17.dp
                val centerBtnVisual = if (isFullscreen) 42.dp else 34.dp
                val centerIconSize = if (isFullscreen) 24.dp else 20.dp
                val playPadSize = if (isFullscreen) 56.dp else 44.dp
                val sliderFraction = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.78f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.82f)
                                )
                            )
                        )
                        .then(if (isFullscreen) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier)
                ) {
                    // Top Bar: Shinkansen cabin header + framed ticket action buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = if (isFullscreen) 12.dp else 2.dp, vertical = if (isFullscreen) 6.dp else 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            ShinkansenHudIconButton(
                                onClick = onBackClick,
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Kembali",
                                visualSize = topBtnVisual,
                                iconSize = topIconSize,
                                touchSize = 48.dp,
                                modifier = Modifier.testTag("player_back_button")
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(start = 2.dp, end = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.5.dp)
                                        .height(24.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Column {
                                    Text(
                                        text = uiState.anime.displayTitle(),
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "EP ${uiState.episode.number} · ${uiState.streamSource?.tierLabel.orEmpty().uppercase(Locale.US)}",
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.5.sp,
                                        letterSpacing = 0.4.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 4.dp else 0.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShinkansenHudIconButton(
                                onClick = onOpenSleepSheet,
                                icon = Icons.Rounded.Bedtime,
                                contentDescription = stringResource(R.string.player_sleep_timer),
                                highlighted = sleepState.isActive,
                                visualSize = topBtnVisual,
                                iconSize = topIconSize,
                                touchSize = if (isFullscreen) 48.dp else 44.dp,
                                modifier = Modifier.testTag("player_sleep_button")
                            )
                            ShinkansenHudIconButton(
                                onClick = onEnterPip,
                                icon = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.player_qs_pip),
                                visualSize = topBtnVisual,
                                iconSize = topIconSize,
                                touchSize = if (isFullscreen) 48.dp else 44.dp,
                                modifier = Modifier.testTag("player_pip_button")
                            )
                            ShinkansenHudIconButton(
                                onClick = onOpenSubtitleSheet,
                                icon = Icons.Rounded.Subtitles,
                                contentDescription = stringResource(R.string.player_qs_sub_track),
                                visualSize = topBtnVisual,
                                iconSize = topIconSize,
                                touchSize = if (isFullscreen) 48.dp else 44.dp,
                                modifier = Modifier.testTag("player_subtitles_button")
                            )
                            ShinkansenHudIconButton(
                                onClick = onOpenServerSpeedSheet,
                                icon = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.player_dialog_main_title),
                                visualSize = topBtnVisual,
                                iconSize = topIconSize,
                                touchSize = if (isFullscreen) 48.dp else 44.dp,
                                modifier = Modifier.testTag("player_settings_button")
                            )
                        }
                    }

                    // Center Transport Console bergaya dek kontrol Shinkansen
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.56f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isFullscreen) 10.dp else 4.dp, vertical = if (isFullscreen) 6.dp else 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 10.dp else 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(if (isFullscreen) 26.dp else 18.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
                            )
                            ShinkansenHudIconButton(
                                onClick = onPlayPrevious,
                                icon = Icons.Rounded.SkipPrevious,
                                contentDescription = "Episode Sebelumnya",
                                visualSize = centerBtnVisual,
                                iconSize = centerIconSize,
                                touchSize = if (isFullscreen) 48.dp else 42.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_prev_ep_button")
                            )
                            ShinkansenHudIconButton(
                                onClick = {
                                    runCatching {
                                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                    }
                                },
                                icon = Icons.Rounded.Replay10,
                                contentDescription = "-10s",
                                visualSize = centerBtnVisual,
                                iconSize = centerIconSize,
                                touchSize = if (isFullscreen) 48.dp else 42.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_replay_10_button")
                            )
                            IconButton(
                                onClick = {
                                    runCatching {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    }
                                },
                                modifier = Modifier
                                    .size(if (isFullscreen) 64.dp else 48.dp)
                                    .testTag("player_play_pause_button")
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                                ) {
                                    Box(
                                        modifier = Modifier.size(playPadSize),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) "Jeda" else "Putar",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(if (isFullscreen) 32.dp else 24.dp)
                                        )
                                    }
                                }
                            }
                            ShinkansenHudIconButton(
                                onClick = {
                                    runCatching {
                                        val max = exoPlayer.duration.coerceAtLeast(0L)
                                        exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(max))
                                    }
                                },
                                icon = Icons.Rounded.Forward10,
                                contentDescription = "+10s",
                                visualSize = centerBtnVisual,
                                iconSize = centerIconSize,
                                touchSize = if (isFullscreen) 48.dp else 42.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_forward_10_button")
                            )
                            ShinkansenHudIconButton(
                                onClick = onPlayNext,
                                icon = Icons.Rounded.SkipNext,
                                contentDescription = "Episode Berikutnya",
                                visualSize = centerBtnVisual,
                                iconSize = centerIconSize,
                                touchSize = if (isFullscreen) 48.dp else 42.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_next_ep_button")
                            )
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(if (isFullscreen) 26.dp else 18.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
                            )
                        }
                    }

                    // Bottom Bar: Framed Shinkansen rail seekbar console
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.62f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = if (isFullscreen) 14.dp else 8.dp, vertical = if (isFullscreen) 8.dp else 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ShinkansenHudIconButton(
                                onClick = onToggleLock,
                                icon = Icons.Rounded.LockOpen,
                                contentDescription = stringResource(R.string.player_settings_item_lock),
                                visualSize = if (isFullscreen) 34.dp else 28.dp,
                                iconSize = if (isFullscreen) 18.dp else 16.dp,
                                touchSize = if (isFullscreen) 44.dp else 38.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_lock_button")
                            )

                            Text(
                                text = formatPlayerTime(currentPosMs),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )

                            Slider(
                                value = sliderFraction,
                                onValueChange = { frac ->
                                    if (durationMs > 0L) runCatching { exoPlayer.seekTo((frac * durationMs).toLong()) }
                                },
                                thumb = {
                                    Surface(
                                        shape = RoundedCornerShape(2.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f)),
                                        modifier = Modifier
                                            .width(6.dp)
                                            .height(16.dp)
                                    ) {}
                                },
                                track = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color.White.copy(alpha = 0.28f))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(sliderFraction)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .padding(horizontal = 4.dp)
                                    .testTag("player_seek_slider")
                            )

                            Text(
                                text = formatPlayerTime(durationMs),
                                color = Color.White.copy(alpha = 0.85f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )

                            if (isFullscreen) {
                                ShinkansenHudIconButton(
                                    onClick = onOpenEpisodesDrawer,
                                    icon = Icons.AutoMirrored.Rounded.List,
                                    contentDescription = stringResource(R.string.player_qs_episodes),
                                    visualSize = 34.dp,
                                    iconSize = 19.dp,
                                    touchSize = 44.dp,
                                    filledSurface = false,
                                    modifier = Modifier.testTag("player_episodes_button")
                                )
                            }

                            ShinkansenHudIconButton(
                                onClick = onToggleFullscreen,
                                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) stringResource(R.string.player_portrait) else stringResource(R.string.player_fullscreen),
                                visualSize = if (isFullscreen) 34.dp else 28.dp,
                                iconSize = if (isFullscreen) 19.dp else 17.dp,
                                touchSize = if (isFullscreen) 44.dp else 38.dp,
                                filledSurface = false,
                                modifier = Modifier.testTag("player_fullscreen_button")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShinkansenHudIconButton(
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    visualSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    touchSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    filledSurface: Boolean = true
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(touchSize)
    ) {
        if (filledSurface || highlighted) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.54f),
                border = BorderStroke(
                    1.dp,
                    if (highlighted) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.22f)
                )
            ) {
                Box(
                    modifier = Modifier.size(visualSize),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = if (highlighted) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier.size(visualSize),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
}

private fun applyAdaptiveHeightSelection(exoPlayer: ExoPlayer, targetHeightPx: Int?) {
    runCatching {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (targetHeightPx == null || targetHeightPx <= 0) {
            builder
                .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                .setMinVideoSize(0, 0)
        } else {
            // Prioritaskan override track group eksak agar ExoPlayer mengunci tepat pada resolusi yang dipilih
            val matchedGroup = exoPlayer.currentTracks.groups.firstOrNull { group ->
                group.type == C.TRACK_TYPE_VIDEO && (0 until group.length).any { idx ->
                    group.getTrackFormat(idx).height == targetHeightPx
                }
            }
            if (matchedGroup != null) {
                val trackIndices = (0 until matchedGroup.length).filter { idx ->
                    matchedGroup.getTrackFormat(idx).height == targetHeightPx
                }
                builder
                    .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    .setMinVideoSize(0, 0)
                    .addOverride(TrackSelectionOverride(matchedGroup.mediaTrackGroup, trackIndices))
            } else {
                builder
                    .setMinVideoSize(0, 0)
                    .setMaxVideoSize(Int.MAX_VALUE, targetHeightPx)
            }
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}
