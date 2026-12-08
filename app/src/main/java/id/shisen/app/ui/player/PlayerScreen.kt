package id.shisen.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.List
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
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
import id.shisen.app.util.HapticHelper
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    isInPictureInPicture: Boolean,
    onEnterPip: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by AppSettings.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.startFromHolder()
    }

    // Immersive landscape lifecycle management
    DisposableEffect(activity) {
        val window = activity?.window
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = previousOrientation
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var aspectMode by remember { mutableIntStateOf(0) } // 0=FIT, 1=ZOOM, 2=FILL
    var gestureHudText by remember { mutableStateOf<String?>(null) }

    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showFansubSearch by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showServerSpeedSheet by remember { mutableStateOf(false) }
    var showEpisodesDrawer by remember { mutableStateOf(false) }

    // Create ExoPlayer with custom TeeAudioProcessor -> AudioSpeechSyncEngine + offline CacheDataSource + custom Referer headers
    var dynamicHeaders by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val exoPlayer = remember(context) {
        val vadProcessor = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                AudioSpeechSyncEngine.configureFormat(sampleRateHz, channelCount)
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                AudioSpeechSyncEngine.ingestPcm(buffer, System.currentTimeMillis() * 1000L)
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
        }

        val okHttpFactory = OkHttpDataSource.Factory(HttpClientProvider.getClient())
            .setUserAgent(HttpClientProvider.USER_AGENT)

        val headerFactory = DataSource.Factory {
            val upstream = okHttpFactory.createDataSource()
            object : DataSource {
                override fun addTransferListener(tl: TransferListener) = upstream.addTransferListener(tl)
                override fun open(dataSpec: DataSpec): Long {
                    val merged = HashMap(dataSpec.httpRequestHeaders)
                    dynamicHeaders.forEach { (k, v) -> merged[k] = v }
                    if ("Referer" !in merged) {
                        val host = dataSpec.uri.host.orEmpty()
                        merged["Referer"] = NetworkConfig.resolveAppropriateReferer(host, "", dataSpec.uri.toString())
                    }
                    return upstream.open(dataSpec.buildUpon().setHttpRequestHeaders(merged).build())
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int) = upstream.read(buffer, offset, length)
                override fun getUri(): Uri? = upstream.uri
                override fun getResponseHeaders() = upstream.responseHeaders
                override fun close() = upstream.close()
            }
        }

        val cacheFactory = CacheDataSource.Factory()
            .setCache(EpisodeDownloadManager.getInstance(context).getCache())
            .setUpstreamDataSourceFactory(headerFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory))
            .build()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED && AppSettings.isAutoNextEnabled(context)) {
                    viewModel.saveProgress(exoPlayer.duration, exoPlayer.duration)
                    viewModel.playNextEpisode()
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            viewModel.saveProgress(exoPlayer.currentPosition, exoPlayer.duration)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Load new stream URL whenever streamSource changes
    val streamUrl = uiState.streamSource?.url
    LaunchedEffect(streamUrl) {
        val src = uiState.streamSource ?: return@LaunchedEffect
        dynamicHeaders = src.headers
        val item = MediaItem.Builder()
            .setUri(src.url)
            .build()
        exoPlayer.setMediaItem(item)
        exoPlayer.prepare()
        if (uiState.resumePositionMs > 3000L) {
            exoPlayer.seekTo(uiState.resumePositionMs)
        }
        exoPlayer.playWhenReady = true
    }

    // Playback speed sync
    LaunchedEffect(uiState.currentSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(uiState.currentSpeed)
    }

    // Position ticker (200ms) for subtitles + AniSkip + periodic history save
    LaunchedEffect(exoPlayer, streamUrl) {
        var tick = 0
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            currentPosMs = pos
            durationMs = dur
            viewModel.updatePlaybackPosition(pos, dur) { seekTarget ->
                exoPlayer.seekTo(seekTarget)
            }
            if (++tick % 25 == 0 && pos > 5000L) {
                viewModel.saveProgress(pos, dur)
            }
            delay(200L)
        }
    }

    // Auto-hide HUD after 4 seconds
    LaunchedEffect(uiState.showControls, isPlaying) {
        if (uiState.showControls && isPlaying && !uiState.isLocked) {
            delay(4000L)
            viewModel.setShowControls(false)
        }
    }

    // Clear gesture HUD banner cleanly
    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1100L)
            gestureHudText = null
        }
    }

    BackHandler {
        viewModel.saveProgress(exoPlayer.currentPosition, exoPlayer.duration)
        onBack()
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var brightnessFrac by remember { mutableFloatStateOf(0.5f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(uiState.isLocked) {
                detectTapGestures(
                    onTap = { viewModel.toggleControls() },
                    onDoubleTap = { offset ->
                        if (uiState.isLocked) return@detectTapGestures
                        val leftSide = offset.x < size.width / 2f
                        val delta = if (leftSide) -10_000L else 10_000L
                        val target = (exoPlayer.currentPosition + delta).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                        exoPlayer.seekTo(target)
                        gestureHudText = if (leftSide) "-10s" else "+10s"
                        if (AppSettings.isHapticEnabled(context)) {
                            activity?.window?.decorView?.let { HapticHelper.light(context, it) }
                        }
                    },
                    onLongPress = {
                        if (uiState.isLocked) return@detectTapGestures
                        val nextSpd = if (uiState.currentSpeed >= 1.9f) 1.0f else 2.0f
                        viewModel.setPlaybackSpeed(nextSpd)
                        gestureHudText = "${nextSpd}x Speed"
                    }
                )
            }
            .pointerInput(uiState.isLocked) {
                detectVerticalDragGestures { change, dragAmount ->
                    if (uiState.isLocked) return@detectVerticalDragGestures
                    change.consume()
                    val isLeft = change.position.x < size.width / 2f
                    val step = -dragAmount / (size.height.coerceAtLeast(300) * 0.7f)
                    if (isLeft) {
                        brightnessFrac = (brightnessFrac + step).coerceIn(0.05f, 1f)
                        activity?.window?.attributes = activity?.window?.attributes?.apply {
                            screenBrightness = brightnessFrac
                        }
                        gestureHudText = "Kecerahan ${(brightnessFrac * 100).toInt()}%"
                    } else {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        if (kotlin.math.abs(dragAmount) > 12f) {
                            val dir = if (dragAmount < 0) 1 else -1
                            val next = (curVol + dir).coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            gestureHudText = "Volume ${(next * 100 / maxVol)}%"
                        }
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                playerView.player = exoPlayer
                playerView.resizeMode = when (aspectMode) {
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Styled Subtitle Overlay
        val subColor = remember(settings.subTextColorHex) {
            runCatching { Color(android.graphics.Color.parseColor(settings.subTextColorHex)) }.getOrElse { Color.White }
        }
        val displayedSub = uiState.currentSubtitleText
        if (displayedSub.isNotBlank() || (uiState.isSubtitleLoading && uiState.subtitleStatusText != null)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp)
                    .padding(bottom = (if (uiState.showControls && !isInPictureInPicture) 92 else settings.subBottomPaddingDp).dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = settings.subBgAlpha / 255f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = displayedSub.ifBlank { uiState.subtitleStatusText.orEmpty() },
                        color = subColor,
                        fontSize = settings.subTextSizeSp.sp,
                        fontWeight = if (settings.subBold) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Loading / Stream Error center state
        if (uiState.isResolvingStream || isBuffering) {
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
                color = Color.Black.copy(alpha = 0.8f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(uiState.streamError ?: "Error", color = Color.White, textAlign = TextAlign.Center)
                    Button(onClick = { viewModel.loadEpisode(uiState.anime, uiState.episode, uiState.episodes) }) {
                        Text("Coba Lagi")
                    }
                }
            }
        }

        // Gesture feedback pill
        gestureHudText?.let { msg ->
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        // AniSkip Floating OP/ED Pill
        if (!isInPictureInPicture && uiState.activeSkipType != null && uiState.activeSkipEndMs > currentPosMs) {
            Button(
                onClick = { exoPlayer.seekTo(uiState.activeSkipEndMs) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = if (uiState.showControls) 96.dp else 32.dp)
                    .height(48.dp)
                    .testTag("player_skip_op_ed_button")
            ) {
                Text(
                    if (uiState.activeSkipType == "OP") stringResource(R.string.player_skip_op)
                    else stringResource(R.string.player_skip_ed)
                )
            }
        }

        // Controls HUD (hidden in PiP)
        AnimatedVisibility(
            visible = uiState.showControls && !isInPictureInPicture,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (uiState.isLocked) {
                Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    IconButton(
                        onClick = viewModel::toggleLock,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(16.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .testTag("player_unlock_button")
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.player_unlock), tint = Color.White)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.72f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    // Top Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = {
                                    viewModel.saveProgress(exoPlayer.currentPosition, exoPlayer.duration)
                                    onBack()
                                },
                                modifier = Modifier.size(48.dp).testTag("player_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Kembali", tint = Color.White)
                            }
                            Column(modifier = Modifier.padding(start = 4.dp)) {
                                Text(
                                    text = uiState.anime.displayTitle(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Episode ${uiState.episode.number} · ${uiState.streamSource?.tierLabel.orEmpty()} · ${uiState.subtitleModeLabel}",
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = onEnterPip,
                                modifier = Modifier.size(48.dp).testTag("player_pip_button")
                            ) {
                                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = stringResource(R.string.player_qs_pip), tint = Color.White)
                            }
                            IconButton(
                                onClick = { showSubtitleSheet = true },
                                modifier = Modifier.size(48.dp).testTag("player_subtitles_button")
                            ) {
                                Icon(Icons.Rounded.Subtitles, contentDescription = stringResource(R.string.player_qs_sub_track), tint = Color.White)
                            }
                            IconButton(
                                onClick = { showServerSpeedSheet = true },
                                modifier = Modifier.size(48.dp).testTag("player_settings_button")
                            ) {
                                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.player_dialog_main_title), tint = Color.White)
                            }
                        }
                    }

                    // Center Transport Row
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.playPreviousEpisode() },
                            modifier = Modifier.size(48.dp).testTag("player_prev_ep_button")
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Episode Sebelumnya", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier.size(48.dp).testTag("player_replay_10_button")
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                                .testTag("player_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val max = exoPlayer.duration.coerceAtLeast(0L)
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(max))
                            },
                            modifier = Modifier.size(48.dp).testTag("player_forward_10_button")
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(
                            onClick = { viewModel.playNextEpisode() },
                            modifier = Modifier.size(48.dp).testTag("player_next_ep_button")
                        ) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Episode Berikutnya", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }

                    // Bottom Scrubber & Quick Actions
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatPlayerTime(currentPosMs),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Slider(
                                value = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                                onValueChange = { frac ->
                                    if (durationMs > 0L) exoPlayer.seekTo((frac * durationMs).toLong())
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.weight(1f).testTag("player_seek_slider")
                            )
                            Text(
                                text = formatPlayerTime(durationMs),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = viewModel::toggleLock,
                                modifier = Modifier.size(48.dp).testTag("player_lock_button")
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = stringResource(R.string.player_settings_item_lock), tint = Color.White)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconButton(
                                    onClick = { showEpisodesDrawer = true },
                                    modifier = Modifier.size(48.dp).testTag("player_episodes_button")
                                ) {
                                    Icon(Icons.Rounded.List, contentDescription = stringResource(R.string.player_qs_episodes), tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSubtitleSheet) {
        SubtitlePickerSheet(
            uiState = uiState,
            onSelectSmartMergeId = viewModel::forceSmartMergeId,
            onSelectDeepTranslate = viewModel::triggerDeepTranslate,
            onSelectTrack = viewModel::switchToTrack,
            onDisableSubtitles = viewModel::disableSubtitles,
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
            servers = uiState.streamSource?.alternateServers.orEmpty(),
            currentSpeed = uiState.currentSpeed,
            aspectMode = aspectMode,
            onSelectServer = { srv -> viewModel.switchToStreamServer(srv.url, srv.headers) },
            onSelectSpeed = viewModel::setPlaybackSpeed,
            onToggleAspectMode = { aspectMode = (aspectMode + 1) % 3 },
            onDismiss = { showServerSpeedSheet = false }
        )
    }

    if (showEpisodesDrawer) {
        EpisodeDrawerSheet(
            episodes = uiState.episodes,
            currentEpisodeNumber = uiState.episode.number,
            onSelectEpisode = { ep -> viewModel.loadEpisode(uiState.anime, ep, uiState.episodes) },
            onDismiss = { showEpisodesDrawer = false }
        )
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
