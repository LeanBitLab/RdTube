package com.lean.reddittube.ui.main

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.lean.reddittube.ui.tv.isTvMode
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lean.reddittube.data.RedditPost
import com.lean.reddittube.ui.main.components.MinimalButton
import com.lean.reddittube.ui.main.components.PlayerSlider
import com.lean.reddittube.ui.main.components.QualityBottomSheet
import com.lean.reddittube.utils.DownloadHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import com.lean.reddittube.theme.*

// Single video page with ExoPlayer, edge gestures, metadata, quick actions, player slider
@Composable
fun VideoPage(
    post: RedditPost,
    isActive: Boolean,
    subscribedSet: Set<String> = emptySet(),
    onSubscribeToggle: (String) -> Unit = {},
    isPinned: Boolean = false,
    onPinToggle: (String) -> Unit = {},
    onRemoveVideo: (RedditPost) -> Unit = {},
    onLike: (RedditPost) -> Unit = {},
    isLiked: Boolean = false,
    onSwipeAdvance: () -> Unit = {},
    onNext: () -> Unit = {},
    onPreviousVideo: () -> Unit = {},
    onNextVideo: () -> Unit = {},
    onSubredditClick: (String) -> Unit = {},
    isMuted: Boolean = false,
    onMuteChange: (Boolean) -> Unit = {},
    isRotationLocked: Boolean = true,
    onRotationLockChange: (Boolean) -> Unit = {},
    onCommentClick: (RedditPost) -> Unit = {},
    onBack: (() -> Unit)? = null,
    onRefresh: () -> Unit = {},
    onEdgeGesture: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val isTv = remember { isTvMode(context) }
    val sharedPreferences = remember { context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE) }

    // Onboarding, Seek Feedback & Refresh state
    var showOnboarding by remember { mutableStateOf(!isTv && !sharedPreferences.getBoolean("has_seen_onboarding", false)) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var seekFeedbackJob by remember { mutableStateOf<Job?>(null) }
    var showRefreshingIndicator by remember { mutableStateOf(false) }
    var refreshingJob by remember { mutableStateOf<Job?>(null) }

    // Player state
    var currentQuality by remember { mutableStateOf(sharedPreferences.getString("saved_quality", "Auto") ?: "Auto") }
    var currentSpeed by remember { mutableStateOf(1.0f) }
    var showQualitySheet by remember { mutableStateOf(false) }

    val perfController = remember { com.lean.reddittube.util.PerfTelemetryController.getInstance(context) }

    val exoPlayer = remember(post.id) {
        val candidate = post.contentUrl.ifEmpty { post.videoUrl }
        val cached = com.lean.reddittube.utils.ExternalMediaResolver.getCachedRedgifsVideo(candidate)
        val url = cached ?: (post.dashUrl.ifEmpty { post.hlsUrl }.ifEmpty { post.videoUrl })
        val cacheDataSourceFactory = com.lean.reddittube.util.MediaCacheManager.getCacheDataSourceFactory(context)
        val perfParams = perfController.params.value
        val loadControl = com.lean.reddittube.util.MediaCacheManager.getAdaptiveLoadControl(
            bufferPlayMs = perfParams.bufferPlayMs,
            bufferRebufferMs = perfParams.bufferRebufferMs,
            bufferMaxMs = perfParams.bufferMaxMs
        )
        val player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheDataSourceFactory))
            .setLoadControl(loadControl)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.apply {
            repeatMode = if (sharedPreferences.getBoolean("loop_video", true)) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            setAudioAttributes(androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.CONTENT_TYPE_MOVIE)
                .build(), true)
            volume = if (isMuted) 0f else 1f
            setMediaItem(MediaItem.Builder().setUri(Uri.parse(url)).build())
            playWhenReady = false
            prepare()
        }
        PlayerHolder(player)
    }.player

    var showOverlay by remember { mutableStateOf(true) }
    val linkCandidate = post.contentUrl.ifEmpty { post.videoUrl.ifEmpty { post.fallbackUrl } }
    // While true, a failure of the first link is not final: the direct link replaces it
    var resolvingLink by remember(post.id) {
        mutableStateOf(com.lean.reddittube.utils.ExternalMediaResolver.isRedgifsUrl(linkCandidate))
    }

    // Resolve direct Redgifs audio/video stream asynchronously if candidate is from Redgifs
    LaunchedEffect(post.id) {
        if (resolvingLink) {
            val directUrl = com.lean.reddittube.utils.ExternalMediaResolver.resolveRedgifsVideo(linkCandidate)
            resolvingLink = false
            val currentUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            if (!directUrl.isNullOrEmpty() && currentUri != directUrl) {
                // Volume and play/pause stay as they are in the player: they may have changed while resolving
                val currentPos = exoPlayer.currentPosition
                exoPlayer.setMediaItem(MediaItem.Builder().setUri(Uri.parse(directUrl)).build())
                exoPlayer.prepare()
                if (currentPos > 0) exoPlayer.seekTo(currentPos)
            } else if (exoPlayer.playerError != null) {
                exoPlayer.pause()
                showOverlay = true
            }
        }
    }

    // Buffering & playback status
    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    // What the user asked for: flips the moment play()/pause() is called, even while buffering
    var playRequested by remember { mutableStateOf(exoPlayer.playWhenReady) }
    var pendingAutoPlay by remember { mutableStateOf(false) }

    val currentOnNext by rememberUpdatedState(onNext)
    // The swipe handler below lives in pointerInput(Unit), which keeps the first callback it saw
    val currentOnSwipeAdvance by rememberUpdatedState(onSwipeAdvance)
    val currentIsActive by rememberUpdatedState(isActive)
    val currentAutoNext by rememberUpdatedState(sharedPreferences.getBoolean("auto_next", false))
    val currentOnRemoveVideo by rememberUpdatedState(onRemoveVideo)
    val currentPost by rememberUpdatedState(post)
    val currentIsLiked by rememberUpdatedState(isLiked)

    var hasMarkedWatched by remember(post.id) { mutableStateOf(false) }
    var activeWatchedMs by remember(post.id) { mutableStateOf(0L) }
    var lastKnownPositionMs by remember(post.id) { mutableStateOf(0L) }
    var lastKnownDurationMs by remember(post.id) { mutableStateOf(0L) }

    fun requiredWatchMsFor(durationMs: Long): Long {
        if (durationMs <= 0L) return 2500L
        val thirtyPercent = (durationMs * 30L) / 100L
        return minOf(2500L, maxOf(800L, thirtyPercent)).coerceAtMost(durationMs)
    }

    fun markWatchedIfEligible(forceOnComplete: Boolean = false) {
        if (hasMarkedWatched) return
        val requiredMs = requiredWatchMsFor(lastKnownDurationMs)
        val crossedPosition = lastKnownDurationMs > 0L &&
            lastKnownPositionMs >= (lastKnownDurationMs * 30L) / 100L &&
            activeWatchedMs >= 500L
        if (forceOnComplete || activeWatchedMs >= requiredMs || crossedPosition) {
            hasMarkedWatched = true
            currentOnRemoveVideo(currentPost)
        }
    }

    DisposableEffect(post.id) {
        val tag = "VideoPlayer"
        val initTime = android.os.SystemClock.elapsedRealtime()
        val listener = object : Player.Listener {
            // Buffering after a start, seek or new link is expected; only a break in playback is a stall
            private var expectedBuffering = true
            private var stallStartMs = 0L

            fun trackStall() {
                val stalled = !expectedBuffering && currentIsActive && exoPlayer.playWhenReady &&
                    exoPlayer.playbackState == Player.STATE_BUFFERING
                val now = android.os.SystemClock.elapsedRealtime()
                if (stalled && stallStartMs == 0L) {
                    stallStartMs = now
                } else if (!stalled && stallStartMs > 0L) {
                    perfController.recordStall(now - stallStartMs)
                    stallStartMs = 0L
                }
            }

            fun endStall() {
                expectedBuffering = true
                trackStall()
            }

            override fun onRenderedFirstFrame() {
                val startupMs = android.os.SystemClock.elapsedRealtime() - initTime
                perfController.recordStartupTime(startupMs)
            }
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) expectedBuffering = false
                if (state == Player.STATE_IDLE) expectedBuffering = true
                trackStall()
                if (state == Player.STATE_ENDED) {
                    if (currentIsActive) {
                        markWatchedIfEligible(forceOnComplete = true)
                    }
                    val isAutoNextOn = currentAutoNext || sharedPreferences.getBoolean("auto_next", false)
                    if (isAutoNextOn && currentIsActive) {
                        currentOnNext()
                    }
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_REMOVE) endStall()
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && currentIsActive && activeWatchedMs >= 300L) {
                    markWatchedIfEligible(forceOnComplete = true)
                }
            }
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playRequested = playWhenReady
                trackStall()
            }
            override fun onPlayerError(error: PlaybackException) {
                Log.e(tag, "error=${error.localizedMessage}, cause=${error.cause?.localizedMessage}")
                isPlaying = false // never reported if it failed before playing; it keeps the screen on
                if (!resolvingLink) {
                    exoPlayer.pause()
                    showOverlay = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val dur = exoPlayer.duration
            if (dur > 0L) lastKnownDurationMs = dur
            val pos = exoPlayer.currentPosition
            if (pos > 0L) lastKnownPositionMs = pos
            markWatchedIfEligible()
            listener.endStall()
            exoPlayer.removeListener(listener)
        }
    }

    // Play/pause for active page
    LaunchedEffect(isActive) {
        if (isActive) {
            exoPlayer.resumePlayback()
            pendingAutoPlay = true
        } else {
            exoPlayer.pause()
        }
    }

    // Pause player when app enters background or user moves away
    val lifecycleOwner = LocalLifecycleOwner.current
    var wasPlayingBeforeBackground by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner, isActive) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    // ON_PAUSE pauses the player, so ON_STOP must not overwrite what ON_PAUSE remembered
                    // playWhenReady stays true at the end of a video: an ended one must not replay on return
                    if (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED) wasPlayingBeforeBackground = true
                    exoPlayer.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (isActive && wasPlayingBeforeBackground) {
                        exoPlayer.resumePlayback()
                    }
                    wasPlayingBeforeBackground = false
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Quality settings
    LaunchedEffect(currentQuality) {
        applyQualitySetting(exoPlayer, currentQuality)
    }

    // Playback speed
    LaunchedEffect(currentSpeed) {
        exoPlayer.setPlaybackSpeed(currentSpeed)
    }

    // Mute
    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    // Auto-next & Loop Video repeat mode (single source of truth, reacts live to settings toggles)
    var autoNextEnabled by remember { mutableStateOf(sharedPreferences.getBoolean("auto_next", false)) }
    var isLoopEnabled by remember { mutableStateOf(sharedPreferences.getBoolean("loop_video", true)) }

    DisposableEffect(sharedPreferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "loop_video") {
                isLoopEnabled = prefs.getBoolean("loop_video", true)
            } else if (key == "auto_next") {
                autoNextEnabled = prefs.getBoolean("auto_next", false)
            }
        }
        sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    LaunchedEffect(isLoopEnabled, autoNextEnabled) {
        exoPlayer.repeatMode = if (isLoopEnabled && !autoNextEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Swipe-to-like / swipe-to-history live indicator
    var swipeProgress by remember { mutableStateOf(0f) } // -1 left (history) .. +1 right (like)
    var brightnessPercentage by remember { mutableStateOf(-1f) }
    var volumePercentage by remember { mutableStateOf(-1f) }
    var showBrightnessHud by remember { mutableStateOf(false) }
    var showVolumeHud by remember { mutableStateOf(false) }
    var hudJob by remember { mutableStateOf<Job?>(null) }

    // Downloader status
    val downloadProgress = DownloadHelper.running[post.id]
    val startDownload: () -> Unit = {
        if (post.id !in DownloadHelper.running) {
            val appContext = context.applicationContext
            DownloadHelper.running[post.id] = "Starting download..."
            DownloadHelper.scope.launch {
                val dlUrl = com.lean.reddittube.utils.ExternalMediaResolver.getCachedRedgifsVideo(post.contentUrl.ifEmpty { post.videoUrl }) ?: post.fallbackUrl
                DownloadHelper.downloadRedditVideo(
                    context = appContext,
                    fallbackUrl = dlUrl,
                    dashUrl = if (com.lean.reddittube.utils.ExternalMediaResolver.isRedgifsUrl(post.contentUrl)) "" else post.dashUrl,
                    title = post.title,
                    onProgress = { text -> DownloadHelper.running[post.id] = text },
                    onComplete = { success, result ->
                        DownloadHelper.running.remove(post.id)
                        if (success) Toast.makeText(appContext, "Saved to Downloads: $result", Toast.LENGTH_LONG).show()
                        else Toast.makeText(appContext, "Download failed: $result", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }
    // Android 9 and below cannot write to the shared Downloads folder without this permission
    val storagePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startDownload()
        else Toast.makeText(context, "Storage permission is needed to save videos", Toast.LENGTH_LONG).show()
    }

    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // Saved once per gesture, not per drag frame (each apply() rewrites the whole prefs file)
    val persistBrightness: () -> Unit = {
        if (brightnessPercentage >= 0f) sharedPreferences.edit().putFloat("pref_brightness", brightnessPercentage).apply()
    }

    LaunchedEffect(Unit) {
        val savedBright = sharedPreferences.getFloat("pref_brightness", -1f)
        if (savedBright > 0f) {
            brightnessPercentage = savedBright
        }
    }

    // Keep screen on while video is actively playing
    // isPlaying is false while buffering, so a long stall counts too
    val keepScreenOn = isActive && (isPlaying || (isBuffering && playRequested))
    DisposableEffect(keepScreenOn, activity) {
        if (keepScreenOn) {
            activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val seekBy: (Long) -> Unit = { deltaMs ->
        val target = exoPlayer.currentPosition + deltaMs
        exoPlayer.seekTo(if (deltaMs < 0) target.coerceAtLeast(0) else target.coerceAtMost(exoPlayer.duration.coerceAtLeast(0)))
        seekFeedback = if (deltaMs < 0) "« 10s" else "10s »"
        seekFeedbackJob?.cancel()
        seekFeedbackJob = coroutineScope.launch {
            delay(800)
            seekFeedback = null
        }
    }

    // Overlay visibility (auto-hide)
    var overlayJob by remember { mutableStateOf<Job?>(null) }
    var isTitleExpanded by remember(post.id) { mutableStateOf(false) }
    var isSeeking by remember { mutableStateOf(false) }

    val resetOverlayTimer: (Long) -> Unit = { delayMs ->
        overlayJob?.cancel()
        // The gesture handlers keep the first lambda they got, from before a prefetched page became active
        if (currentIsActive && !isTitleExpanded && !isSeeking) {
            overlayJob = coroutineScope.launch {
                delay(delayMs)
                snapshotFlow { playRequested && !isBuffering }.first { it }
                if (exoPlayer.isPlaying && !isTitleExpanded && !isSeeking) {
                    showOverlay = false
                }
            }
        }
    }

    // Apply orientation on active video
    LaunchedEffect(isActive, isRotationLocked) {
        // A TV has a fixed landscape screen and no rotation sensor
        if (!isTv && isActive && activity != null) {
            activity.requestedOrientation = if (isRotationLocked) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR
            }
        }
    }

    // Show overlay briefly on start, then auto-hide (paused while seeking or reading expanded title)
    LaunchedEffect(isActive, isTitleExpanded, isSeeking) {
        if (isActive) {
            if (isTitleExpanded || isSeeking) {
                overlayJob?.cancel()
            } else {
                showOverlay = true
                resetOverlayTimer(4000L)
            }
        }
    }

    val canvasFocus = remember { FocusRequester() }
    var showTvPanel by remember { mutableStateOf(false) }
    var pickingQuality by remember { mutableStateOf(false) }
    var openedQuality by remember { mutableStateOf(false) }
    val playFocus = remember { FocusRequester() }
    val tvPaused = !playRequested || exoPlayer.playbackState == Player.STATE_ENDED
    val togglePlayPause: () -> Unit = {
        val ended = exoPlayer.playbackState == Player.STATE_ENDED
        pendingAutoPlay = false
        if (exoPlayer.playWhenReady && !ended) exoPlayer.pause() else exoPlayer.resumePlayback()
        showOverlay = true
        resetOverlayTimer(4000L)
    }
    // Back hides the overlay before it leaves the player
    BackHandler(enabled = isTv && isActive && showOverlay && !showTvPanel) { showOverlay = false }
    // Paused with the overlay up, the play button has the focus (Left of it: the controls panel).
    // Otherwise the video does.
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(isActive, showOverlay, showTvPanel, tvPaused) {
        if (isTv && isActive && !showTvPanel) {
            inputMode.requestInputMode(InputMode.Keyboard)
            if (tvPaused && showOverlay) {
                withFrameNanos { } // the button may only just have appeared
                playFocus.requestFocus()
            } else canvasFocus.requestFocus()
        }
    }

    val onPlayerKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = key@{ event ->
            val isOk = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
            // TV acts on key up: pausing moves the focus to the play button, which must not get the same press
            if (isTv && isOk) {
                if (event.type == KeyEventType.KeyUp) togglePlayPause()
                return@key true
            }
            if (event.type != KeyEventType.KeyDown) return@key false
            // Play/pause keys work with the overlay up or down (it stays up while paused)
            when (event.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                    val ended = exoPlayer.playbackState == Player.STATE_ENDED
                    val pause = when (event.key) {
                        Key.MediaPlay -> false
                        Key.MediaPause -> true
                        else -> exoPlayer.playWhenReady && !ended
                    }
                    pendingAutoPlay = false
                    if (pause) exoPlayer.pause() else exoPlayer.resumePlayback()
                    showOverlay = true
                    resetOverlayTimer(4000L)
                    return@key true
                }
            }
            // Same keys with the overlay up or down: Left/Right seek, Up/Down change video
            when (event.key) {
                Key.DirectionLeft, Key.MediaRewind -> { seekBy(-10000L); true }
                Key.DirectionRight, Key.MediaFastForward -> { seekBy(10000L); true }
                Key.DirectionUp, Key.PageUp, Key.ChannelUp, Key.MediaPrevious -> { onPreviousVideo(); true }
                Key.DirectionDown, Key.PageDown, Key.ChannelDown, Key.MediaNext -> { onNextVideo(); true }
                else -> false
            }
        }

Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && showOverlay) resetOverlayTimer(4000L)
                false
            }
    ) {
        // ExoPlayer canvas — tap toggles overlay (reveal never pauses; pause only on a visible-surface tap)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(canvasFocus)
                .focusable()
                .onKeyEvent(onPlayerKey)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            val width = size.width
                            val isLeftThird = offset.x < width / 3f
                            val isRightThird = offset.x > (width * 2f / 3f)
                            val isHaptic = sharedPreferences.getBoolean("pref_haptic_feedback", true)
                            if (isLeftThird || isRightThird) {
                                if (isHaptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                seekBy(if (isLeftThird) -10000L else 10000L)
                            }
                        },
                        onTap = {
                            showOverlay = !showOverlay
                            if (showOverlay) {
                                resetOverlayTimer(4000L)
                            }
                            val isEnded = exoPlayer.playbackState == Player.STATE_ENDED
                            if (pendingAutoPlay) {
                                pendingAutoPlay = false
                                if (!exoPlayer.isPlaying) exoPlayer.resumePlayback()
                            } else if (isEnded) {
                                exoPlayer.resumePlayback()
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    // swipe left -> history (mark watched), swipe right -> like. Horizontal only,
                    // so it never conflicts with vertical pager nav or edge volume/brightness.
                    // Not on TV: an air mouse drifting during a click must not like or remove a video.
                    if (isTv) return@pointerInput
                    var totalX = 0f
                    var totalY = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalX = 0f; totalY = 0f },
                        onDragCancel = { totalX = 0f; swipeProgress = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalX += dragAmount
                            totalY += change.position.y - change.previousPosition.y
                            val threshold = size.width * 0.25f
                            swipeProgress = (totalX / threshold).coerceIn(-1f, 1f)
                        },
                        onDragEnd = {
                            val threshold = size.width * 0.25f
                            val isHaptic = sharedPreferences.getBoolean("pref_haptic_feedback", true)
                            // A volume or brightness drag that starts sideways is not a swipe
                            if (kotlin.math.abs(totalY) > kotlin.math.abs(totalX)) totalX = 0f
                            if (totalX <= -threshold) {
                                if (isHaptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnRemoveVideo(currentPost)
                                currentOnSwipeAdvance()
                            } else if (totalX >= threshold) {
                                if (isHaptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                // The swipe only adds a like; onLike toggles
                                if (!currentIsLiked) onLike(currentPost)
                                currentOnSwipeAdvance()
                            }
                            totalX = 0f
                            swipeProgress = 0f
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    // A SurfaceView re-syncs with the compositor every frame while the pager scrolls, which
                    // dropped ~40% of frames on page changes; a TextureView scrolls like any other view
                    (if (isTv) android.view.LayoutInflater.from(ctx).inflate(com.lean.reddittube.R.layout.player_view_texture, null) as PlayerView else PlayerView(ctx)).apply {
                        player = exoPlayer
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { pv ->
                    pv.player = exoPlayer
                    pv.keepScreenOn = keepScreenOn
                },
                modifier = Modifier.fillMaxSize()
            )

            // The edge zones are children of the gesture surface, so taps and sideways swipes they do not use reach it
            // Left edge: brightness edge drag gesture (systemGestureExclusion prevents OS edge back gesture conflict)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .align(Alignment.CenterStart)
                    // Inset from the edge (system back gesture lives there) and wide enough to grab
                    .padding(start = 12.dp)
                    .width(52.dp)
                    .systemGestureExclusion()
                    .edgeGestureLock { onEdgeGesture(it) }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                // Start from the level in use: another page may have changed it (negative: system level)
                                if (activity != null) brightnessPercentage = activity.window.attributes.screenBrightness
                                showBrightnessHud = true
                                showVolumeHud = false
                            },
                            onDragEnd = {
                                persistBrightness()
                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(800)
                                    showBrightnessHud = false
                                }
                            },
                            onDragCancel = {
                                persistBrightness()
                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(800)
                                    showBrightnessHud = false
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (activity != null) {
                                    val sensitivity = 0.003f
                                    val currentBright = if (brightnessPercentage < 0f) {
                                        val lp = activity.window.attributes
                                        if (lp.screenBrightness < 0f) {
                                            Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                                        } else lp.screenBrightness
                                    } else brightnessPercentage
                                    val nextBright = (currentBright - dragAmount * sensitivity).coerceIn(0.01f, 1f)
                                    val lp = activity.window.attributes
                                    lp.screenBrightness = nextBright
                                    activity.window.attributes = lp
                                    brightnessPercentage = nextBright
                                }

                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(1000)
                                    showBrightnessHud = false
                                }
                            }
                        )
                    }
            )

            // Right edge: volume edge drag gesture (System Volume via AudioManager, systemGestureExclusion prevents OS gesture conflict)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .width(52.dp)
                    .systemGestureExclusion()
                    .edgeGestureLock { onEdgeGesture(it) }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                // Start from the level in use: the hardware keys may have changed it
                                volumePercentage = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                    audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                showVolumeHud = true
                                showBrightnessHud = false
                            },
                            onDragEnd = {
                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(800)
                                    showVolumeHud = false
                                }
                            },
                            onDragCancel = {
                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(800)
                                    showVolumeHud = false
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val sensitivity = 0.003f
                                val baseVolume = if (volumePercentage in 0f..1f) volumePercentage else (curVol.toFloat() / maxVol)
                                val nextVol = (baseVolume - dragAmount * sensitivity).coerceIn(0f, 1f)
                                volumePercentage = nextVol

                                val targetVol = kotlin.math.round(nextVol * maxVol).toInt().coerceIn(0, maxVol)
                                if (targetVol != curVol) {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                    // Turning a muted video down must not unmute it
                                    if (targetVol == 0) onMuteChange(true) else if (targetVol > curVol) onMuteChange(false)
                                }

                                hudJob?.cancel()
                                hudJob = coroutineScope.launch {
                                    delay(1000)
                                    showVolumeHud = false
                                }
                            }
                        )
                    }
            )
        }

        // Auto-track watched using active playback time, loop completion, or 30% progress
        LaunchedEffect(isActive, post.id) {
            if (isActive) {
                var lastTickMs = android.os.SystemClock.elapsedRealtime()
                while (isActive) {
                    // Once marked, the tick only feeds the stall ratio
                    delay(if (hasMarkedWatched) 1000 else 200)
                    val now = android.os.SystemClock.elapsedRealtime()
                    val dur = exoPlayer.duration
                    if (dur > 0L) lastKnownDurationMs = dur
                    val pos = exoPlayer.currentPosition
                    if (pos > 0L) lastKnownPositionMs = pos

                    if (exoPlayer.isPlaying) {
                        perfController.recordWatchTime((now - lastTickMs).coerceIn(0L, 1500L))
                        activeWatchedMs += (now - lastTickMs).coerceIn(0L, 500L)
                        markWatchedIfEligible()
                    }
                    lastTickMs = now
                }
            }
        }

        // Flush watched state when swiping to another page or leaving without querying released ExoPlayer
        DisposableEffect(isActive, post.id) {
            onDispose {
                markWatchedIfEligible()
            }
        }

        // Bottom gradient overlay for readability
        AnimatedVisibility(
            visible = showOverlay,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )
        }

        // edge zones removed — unified gesture surface above classifies by start X.

        // Swipe-to-like / swipe-to-history minimal glassmorphic visualizer
        SwipeIndicator({ swipeProgress }, Alignment.CenterEnd, Icons.Default.ThumbUp, "Liked")
        SwipeIndicator({ -swipeProgress }, Alignment.CenterStart, Icons.Default.History, "History")

        // Buffering indicator
        AnimatedVisibility(
            visible = isBuffering || (resolvingLink && exoPlayer.playerError != null),
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150))
        ) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(48.dp)
            )
        }

        // Center Replay / Play action button when video ends or when overlay is open.
        // While playing it hides after 1.5s, well before the rest of the overlay (4s):
        // it covers the video, the progress bar and actions don't.
        val isEnded = exoPlayer.playbackState == Player.STATE_ENDED
        var centerButtonVisible by remember { mutableStateOf(showOverlay) }
        LaunchedEffect(showOverlay, isPlaying) {
            centerButtonVisible = showOverlay
            if (showOverlay && isPlaying) {
                delay(1500)
                centerButtonVisible = false
            }
        }
        AnimatedVisibility(
            visible = centerButtonVisible || isEnded,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.85f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.70f))
                    .focusRequester(playFocus)
                    // Left goes to the controls button; the other keys drive playback as on the video
                    .onKeyEvent { it.key != Key.DirectionLeft && onPlayerKey(it) }
                    .clickable(interactionSource = null, indication = com.lean.reddittube.theme.CircleRippleWithFocusRing) {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        pendingAutoPlay = false
                        if (exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED) exoPlayer.pause()
                        else exoPlayer.resumePlayback()
                        resetOverlayTimer(4000L)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isEnded -> Icons.Default.Replay
                        playRequested -> Icons.Default.Pause
                        else -> Icons.Default.PlayArrow
                    },
                    contentDescription = when {
                        isEnded -> "Replay Video"
                        playRequested -> "Pause Video"
                        else -> "Play Video"
                    },
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        if (isTv && isActive && tvPaused && showOverlay && !showTvPanel) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .absoluteOffset(x = (-96).dp) // Left in right-to-left too, matching the Left key
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.70f))
                    // Focusing the button is enough to open the panel
                    .onFocusChanged { if (it.isFocused) showTvPanel = true }
                    .clickable(interactionSource = null, indication = com.lean.reddittube.theme.CircleRippleWithFocusRing) { showTvPanel = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Tune, contentDescription = "Video options", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }

        // Transient seek feedback visual ("« 10s" / "10s »")
        AnimatedVisibility(
            visible = seekFeedback != null,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.8f),
            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.8f)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = SurfacePill
            ) {
                Text(
                    text = seekFeedback ?: "",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }

        // Top back button overlay (auto-hides with controls overlay)
        AnimatedVisibility(
            visible = !isTv && showOverlay && onBack != null, // the remote has its own Back
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = HPad, top = 8.dp),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable { onBack?.invoke() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        // TV controls: opened from the button left of play while paused, slides over the left edge like the home rail
        if (isTv && isActive && showTvPanel) {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            val subbed = subscribedSet.contains(post.subreddit.lowercase())
            val qualities = com.lean.reddittube.ui.main.components.VIDEO_QUALITIES
            fun onOff(b: Boolean) = if (b) "On" else "Off"
            // Its own window: focus moving in it must not scroll the video pager behind.
            // A new panel for each list, so the focus starts on the right row
            val closePanel = { if (pickingQuality) pickingQuality = false else { showTvPanel = false; openedQuality = false } }
            com.lean.reddittube.ui.tv.TvSideDialog(closePanel) { key(pickingQuality) { com.lean.reddittube.ui.tv.TvPlayerPanel(
                items = if (pickingQuality) qualities.map { qual ->
                    com.lean.reddittube.ui.tv.TvPanelItem(if (qual == currentQuality) Icons.Default.Check else Icons.Default.Settings, qual) {
                        currentQuality = qual
                        sharedPreferences.edit().putString("saved_quality", qual).apply()
                        pickingQuality = false
                    }
                } else listOf(
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.Speed, "Speed", "${currentSpeed}x") {
                        currentSpeed = speeds[(speeds.indexOfFirst { it >= currentSpeed - 0.01f }.coerceAtLeast(0) + 1) % speeds.size]
                    },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.Settings, "Quality", currentQuality) { pickingQuality = true; openedQuality = true },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.ChatBubbleOutline, "Comments", if (post.numComments > 0) com.lean.reddittube.utils.formatScore(post.numComments) else null, closeAfter = true) { onCommentClick(post) },
                    com.lean.reddittube.ui.tv.TvPanelItem(if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (isLiked) "Liked" else "Like") { onLike(post) },
                    com.lean.reddittube.ui.tv.TvPanelItem(if (subbed) Icons.Default.Check else Icons.Default.Add, if (subbed) "Subscribed" else "Subscribe") { onSubscribeToggle(post.subreddit.lowercase()) },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.Subscriptions, "Open r/${post.subreddit}", closeAfter = true) { onSubredditClick(post.subreddit) },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.PushPin, if (isPinned) "Unpin from sidebar" else "Pin to sidebar") { onPinToggle(post.subreddit) },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.VisibilityOff, "Hide video", closeAfter = true) { onRemoveVideo(post); onSwipeAdvance() },
                    com.lean.reddittube.ui.tv.TvPanelItem(if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (isMuted) "Muted" else "Mute") { onMuteChange(!isMuted) },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.Repeat, "Loop", onOff(isLoopEnabled)) {
                        isLoopEnabled = !isLoopEnabled
                        sharedPreferences.edit().putBoolean("loop_video", isLoopEnabled).apply()
                    },
                    com.lean.reddittube.ui.tv.TvPanelItem(Icons.Default.SkipNext, "Auto-next", onOff(autoNextEnabled)) {
                        autoNextEnabled = !autoNextEnabled
                        sharedPreferences.edit().putBoolean("auto_next", autoNextEnabled).apply()
                    }
                ),
                // Back and Right leave the quality list first
                onClose = closePanel,
                initialRow = when {
                    pickingQuality -> qualities.indexOf(currentQuality).coerceAtLeast(0)
                    openedQuality -> 1 // back on the Quality row
                    else -> 0
                }
            ) } }
        }

        // First-run gesture onboarding overlay
        if (showOnboarding && isActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable {
                        showOnboarding = false
                        sharedPreferences.edit().putBoolean("has_seen_onboarding", true).apply()
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .padding(24.dp)
                        .fillMaxWidth(0.9f),
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceCard
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Player Gestures",
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(14.dp))
                        Text("↔ Swipe Left / Right to dismiss or like video", color = TextPrimary, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("↕ Drag Left / Right edges for Brightness & Volume", color = TextPrimary, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("⏩ Double-Tap sides to Seek 10 seconds", color = TextPrimary, fontSize = 13.sp)
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = {
                                showOnboarding = false
                                sharedPreferences.edit().putBoolean("has_seen_onboarding", true).apply()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Got it!", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Bottom metadata, quick actions, and player slider overlay
        AnimatedVisibility(
            visible = showOverlay,
            modifier = Modifier.align(Alignment.BottomStart),
            enter = fadeIn(tween(160)) + slideInVertically(tween(160), initialOffsetY = { it / 4 }),
            exit = fadeOut(tween(140)) + slideOutVertically(tween(140), targetOffsetY = { it / 4 })
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .pointerInput(Unit) {
                        detectTapGestures {
                            resetOverlayTimer(4000L)
                        }
                    }
            ) {
                // Subreddit/author with subscribe toggle
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "r/${post.subreddit}",
                        color = BrandRed,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onSubredditClick(post.subreddit) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val isSubbed = subscribedSet.contains(post.subreddit.lowercase())
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(BrandRed.copy(alpha = if (isSubbed) 0.2f else 0.15f))
                            .clickable {
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSubscribeToggle(post.subreddit.lowercase())
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSubbed) Icons.Default.Check else Icons.Default.Add,
                            contentDescription = if (isSubbed) "Unsubscribe" else "Subscribe",
                            tint = BrandRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (post.author.isNotBlank()) { // feed posts carry no author
                        Text(
                            text = "\u2022 u/${post.author}",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))

                // Post title with expandable support for long titles
                val isLongTitle = post.title.length > 55

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                ) {
                    Text(
                        text = post.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        maxLines = if (isTitleExpanded) 12 else 2,
                        overflow = if (isTitleExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (isLongTitle) {
                                    isTitleExpanded = !isTitleExpanded
                                    resetOverlayTimer(4000L)
                                }
                            }
                        )
                    )
                    if (isLongTitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isTitleExpanded = !isTitleExpanded
                                    resetOverlayTimer(4000L)
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                        ) {
                            Text(
                                text = if (isTitleExpanded) "Show less" else "Show more",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = if (isTitleExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isTitleExpanded) "Show less" else "Show more",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                // Horizontal row of quick action buttons: scrolls when the 8 buttons
                // are wider than the screen (narrow phones, large font or display size)
                // A TV has no touch: its controls live in the panel opened from the paused overlay
                if (!isTv) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Comments button
                    MinimalButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCommentClick(post)
                        },
                        label = if (post.numComments > 0) com.lean.reddittube.utils.formatScore(post.numComments) else ""
                    ) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(14.dp))
                    }

                    // Quality / Speed
                    MinimalButton(
                        onClick = { showQualitySheet = true },
                        label = currentQuality
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = "Quality", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
// Rotation lock (not on a TV)
                    if (!isTv) MinimalButton(
                        onClick = {
                            val nextLocked = !isRotationLocked
                            onRotationLockChange(nextLocked)
                            if (activity != null) {
                                activity.requestedOrientation = if (nextLocked) {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                }
                            }
                        },
                        label = ""
                    ) {
                        Icon(
                            if (isRotationLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = "Rotation",
                            tint = if (isRotationLocked) BrandRed else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Mute/unmute
                    MinimalButton(
                        onClick = { onMuteChange(!isMuted) },
                        label = ""
                    ) {
                        Icon(
                            if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute",
                            tint = if (isMuted) BrandRed else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Auto-next
                    MinimalButton(
                        onClick = {
                            autoNextEnabled = !autoNextEnabled
                            sharedPreferences.edit().putBoolean("auto_next", autoNextEnabled).apply()
                        },
                        label = ""
                    ) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = "Auto-next",
                            tint = if (autoNextEnabled) Color.White else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // Loop Video
                    MinimalButton(
                        onClick = {
                            isLoopEnabled = !isLoopEnabled
                            sharedPreferences.edit().putBoolean("loop_video", isLoopEnabled).apply()
                            Toast.makeText(context, if (isLoopEnabled) "Loop on" else "Loop off", Toast.LENGTH_SHORT).show()
                        },
                        label = ""
                    ) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = "Loop video",
                            tint = if (isLoopEnabled) Color.White else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }

// Download / Save
                    MinimalButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                            ) {
                                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                startDownload()
                            }
                        },
                        label = ""
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Download", tint = Color.White, modifier = Modifier.size(14.dp))
                    }

                    // Share button
                    MinimalButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "https://reddit.com${post.permalink}")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share video link"))
                        },
                        label = ""
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share video", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Player seek slider
                // A timeline runs left to right in every language, like the drag on it
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    PlayerSlider(
                        player = exoPlayer,
                        onSeekStart = {
                            isSeeking = true
                            overlayJob?.cancel()
                        },
                        onSeekEnd = {
                            isSeeking = false
                            resetOverlayTimer(4000L)
                        }
                    )
                }
            }
        }

        // Two-finger refresh transient indicator
        AnimatedVisibility(
            visible = showRefreshingIndicator,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(top = 16.dp),
            enter = fadeIn(tween(150)) + slideInVertically(tween(150), initialOffsetY = { -it }),
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150), targetOffsetY = { -it })
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfacePill,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("Refreshing feed…", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Brightness HUD (Left Edge Vertical Pill)
        AnimatedVisibility(
            visible = showBrightnessHud,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp),
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.85f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f)
        ) {
            val displayBright = if (brightnessPercentage < 0f && activity != null) {
                val lp = activity.window.attributes
                if (lp.screenBrightness < 0f) {
                    Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                } else lp.screenBrightness
            } else brightnessPercentage
            VerticalGestureHUD(
                progress = displayBright.coerceIn(0f, 1f),
                icon = { Icon(Icons.Default.BrightnessHigh, contentDescription = "Brightness", tint = Color.White, modifier = Modifier.size(20.dp)) }
            )
        }

        // Volume HUD (Right Edge Vertical Pill)
        AnimatedVisibility(
            visible = showVolumeHud,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 20.dp),
            enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.85f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f)
        ) {
            val maxV = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curV = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val displayVol = if (volumePercentage >= 0f) volumePercentage else (curV.toFloat() / maxV)
            VerticalGestureHUD(
                progress = displayVol.coerceIn(0f, 1f),
                icon = {
                    Icon(
                        if (displayVol <= 0f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Volume",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }

        // Download progress overlay
        downloadProgress?.let { text ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                    .background(Color.Black.copy(alpha = 0.7f), shape = RoundedCornerShape(8.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = BrandRed,
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(text = text, color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }

    // Quality bottom sheet
    if (showQualitySheet) {
        QualityBottomSheet(
            currentQuality = currentQuality,
            currentSpeed = currentSpeed,
            onQualitySelected = { qual ->
                currentQuality = qual
                sharedPreferences.edit().putString("saved_quality", qual).apply()
            },
            onSpeedSelected = { speed -> currentSpeed = speed },
            onDismiss = { showQualitySheet = false }
        )
    }
}

/** Releases the player when its page leaves, and also when a prefetched composition is dropped before use. */
private class PlayerHolder(val player: ExoPlayer) : RememberObserver {
    override fun onRemembered() {}
    override fun onForgotten() = player.release()
    override fun onAbandoned() = player.release()
}

/** play() alone does nothing after an error (needs prepare) or at the end (needs a seek). */
private fun Player.resumePlayback() {
    if (playbackState == Player.STATE_IDLE) prepare()
    if (playbackState == Player.STATE_ENDED) seekTo(0)
    play()
}

/** Reads [progress] here, so a drag frame recomposes only this badge and not the whole page. */
@Composable
private fun BoxScope.SwipeIndicator(
    progress: () -> Float,
    alignment: Alignment,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    val alpha = progress().coerceIn(0f, 1f)
    if (alpha <= 0.05f) return
    Surface(
        modifier = Modifier
            .align(alignment)
            .padding(horizontal = 28.dp)
            .alpha(alpha)
            .scale(0.85f + alpha * 0.15f),
        shape = RoundedCornerShape(20.dp),
        color = SurfacePill
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun VerticalGestureHUD(
    progress: Float,
    icon: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0xE6141414),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .width(46.dp)
                .height(150.dp)
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            icon()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .width(5.dp)
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(progress.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(BrandRed)
                )
            }
            Text(
                text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun applyQualitySetting(player: ExoPlayer, quality: String) {
    // The player checks width and height separately, so limit both to the long edge: a 720p portrait video is 720x1280.
    // shortcut: a square video can exceed the chosen quality a little, compare the short edge if that matters
    val longEdge = when (quality) {
        "240p" -> 426
        "360p" -> 640
        "480p" -> 854
        "720p" -> 1280
        "1080p" -> 1920
        else -> Int.MAX_VALUE
    }
    val parameters = player.trackSelectionParameters.buildUpon()
        .setMaxVideoSize(longEdge, longEdge)
        .build()
    player.trackSelectionParameters = parameters
}

/**
 * Reports true while a finger is down on this node. Used to stop the vertical pager from also
 * scrolling during a volume or brightness drag; the pager can start its own drag otherwise.
 */
private fun Modifier.edgeGestureLock(onActive: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onActive(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            onActive(false)
        }
    }
}
