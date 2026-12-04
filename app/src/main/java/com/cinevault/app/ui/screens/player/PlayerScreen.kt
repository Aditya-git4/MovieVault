package com.cinevault.app.ui.screens.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.cinevault.app.ui.components.AppleGlassButton
import com.cinevault.app.ui.components.ApplePrimaryButton
import com.cinevault.app.ui.components.GlassFilterChip
import com.cinevault.app.ui.components.GlassIconButton
import com.cinevault.app.ui.components.GlassSurface
import com.cinevault.app.ui.components.springClickable
import com.cinevault.app.ui.theme.AppleBlue
import com.cinevault.app.ui.theme.AppleWhite
import com.cinevault.app.ui.theme.CinemaRose
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.util.Locale

private enum class PlayerSheet {
    NONE, SPEED, QUALITY, AUDIO, SUBTITLES, EPISODES
}

private enum class VideoResizeOption(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL);

    fun next(): VideoResizeOption = entries[(ordinal + 1) % entries.size]
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    onExitFullscreen: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val title by viewModel.title.collectAsStateWithLifecycle()
    val activeQuality by viewModel.activeQuality.collectAsStateWithLifecycle()
    val activeEpisode by viewModel.activeEpisode.collectAsStateWithLifecycle()
    val activeResolutionLabel by viewModel.activeResolutionLabel.collectAsStateWithLifecycle()
    val streamType by viewModel.streamType.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val showUpNextCard by viewModel.showUpNextCard.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isBuffering by viewModel.isBuffering.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val playbackSpeed by viewModel.playbackSpeed.collectAsStateWithLifecycle()
    val availableSubtitles by viewModel.availableSubtitles.collectAsStateWithLifecycle()
    val selectedSubtitleIndex by viewModel.selectedSubtitleIndex.collectAsStateWithLifecycle()
    val availableAudioTracks by viewModel.availableAudioTracks.collectAsStateWithLifecycle()
    val availableDubs by viewModel.availableDubs.collectAsStateWithLifecycle()
    val activeSubjectId by viewModel.activeSubjectId.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val availableVideoQualities by viewModel.availableVideoQualities.collectAsStateWithLifecycle()
    val availableStreamQualities by viewModel.availableStreamQualities.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var resizeOption by remember { mutableStateOf(VideoResizeOption.FIT) }
    var isLandscapeLocked by remember { mutableStateOf(true) }
    var interactionCounter by remember { mutableIntStateOf(0) }
    var dismissedNearEndUpNext by remember { mutableStateOf(false) }

    // Episode drawer browsing state
    val parsedCurEp = viewModel.currentSeasonEpisode()
    var drawerSeason by remember(parsedCurEp?.first) { mutableIntStateOf(parsedCurEp?.first ?: 1) }

    // Playback progress state
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Double-tap seek visual feedback
    var seekOverlayText by remember { mutableStateOf<String?>(null) }
    var seekOverlayOnLeft by remember { mutableStateOf(false) }

    // Brightness / Volume gesture HUD
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudValue by remember { mutableFloatStateOf(0.5f) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }

    val exitPlayer: () -> Unit = {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        viewModel.saveProgressAndRelease()
        onExitFullscreen()
    }

    BackHandler {
        when {
            activeSheet != PlayerSheet.NONE -> activeSheet = PlayerSheet.NONE
            isLocked -> showUnlockPill = true
            else -> exitPlayer()
        }
    }

    LaunchedEffect(Unit) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        viewModel.startPlayback()
    }

    LaunchedEffect(activeEpisode) {
        dismissedNearEndUpNext = false
    }

    // Poll player position smoothly
    LaunchedEffect(Unit) {
        while (true) {
            if (!isScrubbing) {
                currentPosMs = viewModel.currentPositionMs()
            }
            bufferedPosMs = viewModel.bufferedPositionMs()
            durationMs = viewModel.durationMs()
            delay(250)
        }
    }

    val isSeriesPlayback = activeEpisode != null
    val isNearEpisodeEnd = isSeriesPlayback &&
        durationMs > 60_000L &&
        currentPosMs > 0L &&
        (durationMs - currentPosMs) in 1L..35_000L
    val shouldShowUpNext = isSeriesPlayback &&
        !isLocked &&
        activeSheet == PlayerSheet.NONE &&
        errorMessage == null &&
        (showUpNextCard || (isNearEpisodeEnd && !dismissedNearEndUpNext))

    // Auto-hide controls after 3.5 seconds while playing
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, activeSheet, interactionCounter) {
        if (controlsVisible && isPlaying && !isScrubbing && activeSheet == PlayerSheet.NONE) {
            delay(3_500)
            controlsVisible = false
        }
    }

    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(2_500)
            showUnlockPill = false
        }
    }

    LaunchedEffect(seekOverlayText) {
        if (seekOverlayText != null) {
            delay(650)
            seekOverlayText = null
        }
    }

    LaunchedEffect(gestureHudLabel, gestureHudValue) {
        if (gestureHudLabel != null) {
            delay(1_100)
            gestureHudLabel = null
        }
    }

    DisposableEffect(Unit) {
        val window = activity?.window
        val insetsController = window?.let {
            WindowCompat.getInsetsController(it, it.decorView)
        }
        insetsController?.apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            viewModel.saveProgressAndRelease()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isLocked, activeSheet) {
                detectTapGestures(
                    onTap = {
                        if (activeSheet != PlayerSheet.NONE) {
                            activeSheet = PlayerSheet.NONE
                            return@detectTapGestures
                        }
                        if (isLocked) {
                            showUnlockPill = !showUnlockPill
                        } else {
                            controlsVisible = !controlsVisible
                            interactionCounter++
                        }
                    },
                    onDoubleTap = { offset ->
                        if (isLocked || activeSheet != PlayerSheet.NONE) return@detectTapGestures
                        val leftHalf = offset.x < size.width / 2f
                        if (leftHalf) {
                            viewModel.seekBy(-10_000L)
                            seekOverlayOnLeft = true
                            seekOverlayText = "-10s"
                        } else {
                            viewModel.seekBy(10_000L)
                            seekOverlayOnLeft = false
                            seekOverlayText = "+10s"
                        }
                        currentPosMs = viewModel.currentPositionMs()
                        interactionCounter++
                    }
                )
            }
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                var draggingLeftSide = true
                var startBrightness = 0.5f
                var startVolume = 0.5f
                var accumulatedDy = 0f

                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        draggingLeftSide = startOffset.x < size.width / 2f
                        accumulatedDy = 0f
                        if (draggingLeftSide) {
                            val current = activity?.window?.attributes?.screenBrightness ?: 0.5f
                            startBrightness = if (current < 0f) 0.5f else current
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            startVolume = curVol.toFloat() / maxVol.toFloat()
                        }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (size.height <= 0) return@detectVerticalDragGestures
                        accumulatedDy -= dragAmount
                        val delta = accumulatedDy / (size.height * 0.65f)
                        if (draggingLeftSide) {
                            val next = (startBrightness + delta).coerceIn(0.05f, 1f)
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = next
                                win.attributes = lp
                            }
                            gestureHudIsBrightness = true
                            gestureHudValue = next
                            gestureHudLabel = "${(next * 100).toInt()}%"
                        } else {
                            val next = (startVolume + delta).coerceIn(0f, 1f)
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val targetVol = (next * maxVol).toInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            gestureHudIsBrightness = false
                            gestureHudValue = next
                            gestureHudLabel = "${(next * 100).toInt()}%"
                        }
                    }
                )
            }
    ) {
        // Underlying Media3 ExoPlayer surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = viewModel.getPlayer()
                    useController = false
                    keepScreenOn = true
                    resizeMode = resizeOption.mode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                playerView.resizeMode = resizeOption.mode
            },
            modifier = Modifier.fillMaxSize()
        )

        // Subtle scrim when controls visible
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xBB000000),
                                0.35f to Color(0x33000000),
                                0.65f to Color(0x33000000),
                                1.0f to Color(0xCC000000)
                            )
                        )
                    )
            )
        }

        // Subtle status pill (e.g. "Refreshing stream..." or "Loading S1 E2...")
        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
        ) {
            GlassSurface(shape = RoundedCornerShape(50), darkTint = true) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        color = AppleBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = AppleWhite
                    )
                }
            }
        }

        // Buffering frosted indicator
        AnimatedVisibility(
            visible = isBuffering && errorMessage == null,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            GlassSurface(
                shape = CircleShape,
                darkTint = true,
                modifier = Modifier.size(68.dp)
            ) {
                CircularProgressIndicator(
                    color = AppleWhite,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .size(34.dp)
                        .align(Alignment.Center)
                )
            }
        }

        // Double-tap seek feedback pill
        AnimatedVisibility(
            visible = seekOverlayText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(if (seekOverlayOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 48.dp)
        ) {
            GlassSurface(shape = RoundedCornerShape(50), darkTint = true) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (seekOverlayOnLeft) Icons.Default.Replay10 else Icons.Default.Forward10,
                        contentDescription = null,
                        tint = AppleWhite,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = seekOverlayText.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = AppleWhite
                    )
                }
            }
        }

        // Brightness / Volume Apple Control Center HUD
        AnimatedVisibility(
            visible = gestureHudLabel != null,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(if (gestureHudIsBrightness) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 28.dp)
        ) {
            GlassSurface(shape = RoundedCornerShape(22.dp), darkTint = true) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (gestureHudIsBrightness) Icons.Default.Brightness6 else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = AppleWhite,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(8.dp)
                            .height(104.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(gestureHudValue.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(50))
                                .background(AppleWhite)
                        )
                    }
                    Text(
                        text = gestureHudLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }
            }
        }

        // Top Bar Controls
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassIconButton(
                    onClick = exitPlayer,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Exit player",
                    size = 44.dp
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank { "Now Playing" },
                        style = MaterialTheme.typography.titleLarge,
                        color = AppleWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val resBadge = activeResolutionLabel.ifBlank { activeQuality }
                    val activeDubName = availableDubs.firstOrNull { it.subjectId == activeSubjectId }?.label
                    val subtitleMeta = buildList {
                        parsedCurEp?.let { add("S${it.first} E${it.second}") }
                        if (!activeDubName.isNullOrBlank()) add(activeDubName)
                        if (resBadge.isNotBlank()) add(resBadge)
                        if (streamType.isNotBlank()) add(streamType)
                    }.joinToString("  •  ")
                    Text(
                        text = subtitleMeta,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                GlassIconButton(
                    onClick = {
                        resizeOption = resizeOption.next()
                        interactionCounter++
                    },
                    icon = Icons.Default.AspectRatio,
                    contentDescription = "Resize mode",
                    size = 42.dp
                )

                GlassIconButton(
                    onClick = {
                        isLandscapeLocked = !isLandscapeLocked
                        activity?.requestedOrientation = if (isLandscapeLocked) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                        interactionCounter++
                    },
                    icon = Icons.Default.ScreenRotation,
                    contentDescription = "Toggle orientation",
                    size = 42.dp
                )

                GlassIconButton(
                    onClick = {
                        isLocked = true
                        controlsVisible = false
                        activeSheet = PlayerSheet.NONE
                        showUnlockPill = true
                    },
                    icon = Icons.Default.Lock,
                    contentDescription = "Lock controls",
                    size = 42.dp
                )
            }
        }

        // Center Transport Controls (Rewind / Play-Pause / Forward / Next Ep)
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !isBuffering && errorMessage == null,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    onClick = {
                        viewModel.seekBy(-10_000L)
                        currentPosMs = viewModel.currentPositionMs()
                        interactionCounter++
                    },
                    icon = Icons.Default.Replay10,
                    contentDescription = "Rewind 10 seconds",
                    size = 54.dp,
                    iconSize = 26.dp
                )

                GlassIconButton(
                    onClick = {
                        viewModel.togglePlayPause()
                        interactionCounter++
                    },
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    size = 74.dp,
                    iconSize = 38.dp,
                    darkTint = false
                )

                GlassIconButton(
                    onClick = {
                        viewModel.seekBy(10_000L)
                        currentPosMs = viewModel.currentPositionMs()
                        interactionCounter++
                    },
                    icon = Icons.Default.Forward10,
                    contentDescription = "Forward 10 seconds",
                    size = 54.dp,
                    iconSize = 26.dp
                )

                if (isSeriesPlayback) {
                    GlassIconButton(
                        onClick = {
                            viewModel.playNextEpisode()
                            interactionCounter++
                        },
                        icon = Icons.Default.SkipNext,
                        contentDescription = "Next Episode",
                        size = 54.dp,
                        iconSize = 28.dp
                    )
                }
            }
        }

        // Apple TV+ Auto "Up Next" Floating Card near end of episode
        AnimatedVisibility(
            visible = shouldShowUpNext,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = if (controlsVisible) 132.dp else 28.dp)
        ) {
            GlassSurface(
                modifier = Modifier.widthIn(min = 240.dp, max = 300.dp),
                shape = RoundedCornerShape(22.dp),
                darkTint = true
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "UP NEXT  •  ${viewModel.nextEpisodeLabel().orEmpty()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppleBlue
                    )
                    Text(
                        text = title.ifBlank { "Next Episode" },
                        style = MaterialTheme.typography.titleMedium,
                        color = AppleWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ApplePrimaryButton(
                            onClick = { viewModel.playNextEpisode() },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Play Next", style = MaterialTheme.typography.labelLarge)
                        }
                        AppleGlassButton(
                            onClick = {
                                dismissedNearEndUpNext = true
                                viewModel.dismissUpNextCard()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text("Hide", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Bottom Frosted Glass Scrubber Dock & Pro Controls
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                darkTint = true
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val effectivePos = if (isScrubbing) scrubPositionMs else currentPosMs
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    val sliderValue = (effectivePos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    val bufferedFraction = (bufferedPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

                    // Scrubber with buffered bar underneath
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(bufferedFraction)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.36f))
                            )
                        }

                        Slider(
                            value = sliderValue,
                            onValueChange = { fraction ->
                                isScrubbing = true
                                scrubPositionMs = (fraction * safeDuration).toLong()
                                interactionCounter++
                            },
                            onValueChangeFinished = {
                                viewModel.seekTo(scrubPositionMs)
                                currentPosMs = scrubPositionMs
                                isScrubbing = false
                                interactionCounter++
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = AppleWhite,
                                activeTrackColor = AppleWhite,
                                inactiveTrackColor = Color.Transparent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                        )
                    }

                    // Timestamps + Scrollable Pro Controls Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = formatPlaybackTime(effectivePos),
                                style = MaterialTheme.typography.labelMedium,
                                color = AppleWhite
                            )
                            Text(
                                text = "/",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                            Text(
                                text = if (durationMs > 0L) formatPlaybackTime(durationMs) else "--:--",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isSeriesPlayback) {
                                PlayerDockPill(
                                    icon = Icons.Default.SkipNext,
                                    label = "Next Ep",
                                    highlighted = true,
                                    onClick = {
                                        viewModel.playNextEpisode()
                                        interactionCounter++
                                    }
                                )
                                PlayerDockPill(
                                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                    label = parsedCurEp?.let { "S${it.first} E${it.second}" } ?: "Episodes",
                                    highlighted = false,
                                    onClick = {
                                        activeSheet = PlayerSheet.EPISODES
                                        interactionCounter++
                                    }
                                )
                            }

                            // Audio / Dubbed Languages selector (MovieBox Dubs + In-Stream Tracks)
                            val activeDub = availableDubs.firstOrNull { it.subjectId == activeSubjectId }
                            val activeAudio = availableAudioTracks.firstOrNull { it.isSelected }
                            val audioPillLabel = activeDub?.label?.take(12)
                                ?: activeAudio?.label?.substringBefore(" •")?.take(12)
                                ?: "Audio"
                            PlayerDockPill(
                                icon = Icons.Default.Language,
                                label = audioPillLabel,
                                highlighted = availableDubs.size > 1 || availableAudioTracks.size > 1,
                                onClick = {
                                    activeSheet = PlayerSheet.AUDIO
                                    interactionCounter++
                                }
                            )

                            // Subtitles selector
                            PlayerDockPill(
                                icon = Icons.Default.ClosedCaption,
                                label = if (selectedSubtitleIndex in availableSubtitles.indices) {
                                    availableSubtitles[selectedSubtitleIndex].lang.take(10)
                                } else {
                                    "Subtitles"
                                },
                                highlighted = selectedSubtitleIndex >= 0,
                                onClick = {
                                    activeSheet = PlayerSheet.SUBTITLES
                                    interactionCounter++
                                }
                            )

                            // Live HD Quality selector
                            PlayerDockPill(
                                icon = Icons.Default.HighQuality,
                                label = activeResolutionLabel.ifBlank { activeQuality },
                                highlighted = activeResolutionLabel.contains("HD") || activeResolutionLabel.contains("4K"),
                                onClick = {
                                    activeSheet = PlayerSheet.QUALITY
                                    interactionCounter++
                                }
                            )

                            // Playback Speed
                            PlayerDockPill(
                                icon = Icons.Default.Speed,
                                label = "${formatSpeed(playbackSpeed)}x",
                                highlighted = playbackSpeed != 1.0f,
                                onClick = {
                                    activeSheet = PlayerSheet.SPEED
                                    interactionCounter++
                                }
                            )

                            // Aspect Ratio
                            PlayerDockPill(
                                icon = Icons.Default.AspectRatio,
                                label = resizeOption.label,
                                highlighted = resizeOption != VideoResizeOption.FIT,
                                onClick = {
                                    resizeOption = resizeOption.next()
                                    interactionCounter++
                                }
                            )
                        }
                    }
                }
            }
        }

        // Screen-locked unlock pill
        AnimatedVisibility(
            visible = isLocked && showUnlockPill,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 20.dp)
        ) {
            GlassSurface(
                shape = RoundedCornerShape(50),
                darkTint = true,
                modifier = Modifier.springClickable(pressedScale = 0.93f) {
                    isLocked = false
                    showUnlockPill = false
                    controlsVisible = true
                    interactionCounter++
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = "Unlock",
                        tint = AppleWhite,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Locked  •  Tap to Unlock",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppleWhite
                    )
                }
            }
        }

        // Floating Apple Frosted Selection Panel (Speed / Quality / Audio Languages / Subtitles / Episodes)
        AnimatedVisibility(
            visible = activeSheet != PlayerSheet.NONE,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 24.dp, top = 20.dp, bottom = 20.dp)
        ) {
            GlassSurface(
                modifier = Modifier.widthIn(min = 250.dp, max = 320.dp),
                shape = RoundedCornerShape(24.dp),
                darkTint = true
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sheetTitle = when (activeSheet) {
                        PlayerSheet.SPEED -> "Playback Speed"
                        PlayerSheet.QUALITY -> "Video Quality (HD)"
                        PlayerSheet.AUDIO -> "Audio Language"
                        PlayerSheet.SUBTITLES -> "Subtitles"
                        PlayerSheet.EPISODES -> "Episodes"
                        PlayerSheet.NONE -> ""
                    }
                    Text(
                        text = sheetTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppleWhite,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )

                    when (activeSheet) {
                        PlayerSheet.SPEED -> {
                            LazyColumn(
                                modifier = Modifier.height(210.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                itemsIndexed(viewModel.availableSpeeds) { _, speed ->
                                    GlassSheetOptionRow(
                                        label = if (speed == 1.0f) "Normal (1.0x)" else "${formatSpeed(speed)}x",
                                        selected = speed == playbackSpeed,
                                        onClick = {
                                            viewModel.setPlaybackSpeed(speed)
                                            activeSheet = PlayerSheet.NONE
                                            interactionCounter++
                                        }
                                    )
                                }
                            }
                        }

                        PlayerSheet.QUALITY -> {
                            LazyColumn(
                                modifier = Modifier.height(210.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (availableVideoQualities.size > 1) {
                                    item {
                                        GlassSheetOptionRow(
                                            label = "Auto (Best HD)",
                                            selected = false,
                                            onClick = {
                                                viewModel.selectVideoTrack(null)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                    itemsIndexed(availableVideoQualities) { _, track ->
                                        val kbps = if (track.bitrate > 0) " • ${track.bitrate / 1000} kbps" else ""
                                        GlassSheetOptionRow(
                                            label = "${track.label}$kbps",
                                            selected = track.isSelected,
                                            onClick = {
                                                viewModel.selectVideoTrack(track)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                } else {
                                    val resolvedSelectedQuality = availableStreamQualities.firstOrNull { q ->
                                        activeResolutionLabel.isNotBlank() &&
                                            activeResolutionLabel.startsWith(q, ignoreCase = true)
                                    } ?: activeQuality
                                    itemsIndexed(availableStreamQualities) { _, quality ->
                                        val displayLabel = when (quality) {
                                            "2160p" -> "4K UHD"
                                            "1440p" -> "1440p QHD"
                                            "1080p" -> "1080p HD"
                                            "720p" -> "720p HD"
                                            else -> quality
                                        }
                                        GlassSheetOptionRow(
                                            label = displayLabel,
                                            selected = quality.equals(resolvedSelectedQuality, ignoreCase = true),
                                            onClick = {
                                                viewModel.switchQualityFallback(quality)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        PlayerSheet.AUDIO -> {
                            LazyColumn(
                                modifier = Modifier.height(220.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (availableDubs.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "DUBBED RELEASES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppleBlue,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(availableDubs) { _, dub ->
                                        GlassSheetOptionRow(
                                            label = dub.label,
                                            selected = dub.subjectId == activeSubjectId,
                                            onClick = {
                                                viewModel.switchAudioDub(dub)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                }

                                if (availableAudioTracks.size > 1 || (availableDubs.isEmpty() && availableAudioTracks.isNotEmpty())) {
                                    item {
                                        Text(
                                            text = "STREAM TRACKS",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                    itemsIndexed(availableAudioTracks) { _, audio ->
                                        GlassSheetOptionRow(
                                            label = audio.label,
                                            selected = audio.isSelected,
                                            onClick = {
                                                viewModel.selectAudioTrack(audio)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                }

                                if (availableDubs.isEmpty() && availableAudioTracks.isEmpty()) {
                                    item {
                                        Text(
                                            text = "Default stream audio active",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        PlayerSheet.SUBTITLES -> {
                            LazyColumn(
                                modifier = Modifier.height(210.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                item {
                                    GlassSheetOptionRow(
                                        label = "Off",
                                        selected = selectedSubtitleIndex < 0,
                                        onClick = {
                                            viewModel.selectSubtitle(-1)
                                            activeSheet = PlayerSheet.NONE
                                            interactionCounter++
                                        }
                                    )
                                }
                                if (availableSubtitles.isEmpty()) {
                                    item {
                                        Text(
                                            text = "No subtitles provided by stream",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                } else {
                                    itemsIndexed(availableSubtitles) { index, subtitle ->
                                        GlassSheetOptionRow(
                                            label = subtitle.lang,
                                            selected = index == selectedSubtitleIndex,
                                            onClick = {
                                                viewModel.selectSubtitle(index)
                                                activeSheet = PlayerSheet.NONE
                                                interactionCounter++
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        PlayerSheet.EPISODES -> {
                            val effectiveSeasons = if (seasons.isNotEmpty()) {
                                seasons
                            } else {
                                listOf(
                                    com.cinevault.app.domain.model.SeasonInfo(
                                        seasonNumber = parsedCurEp?.first ?: 1,
                                        episodeCount = 12
                                    )
                                )
                            }
                            val selectedSeasonInfo = effectiveSeasons.firstOrNull { it.seasonNumber == drawerSeason }
                                ?: effectiveSeasons.first()
                            val detailsByEp = selectedSeasonInfo.episodes.associateBy { it.episodeNumber }

                            if (effectiveSeasons.size > 1) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    itemsIndexed(effectiveSeasons) { _, sInfo ->
                                        GlassFilterChip(
                                            label = "S${sInfo.seasonNumber}",
                                            selected = sInfo.seasonNumber == selectedSeasonInfo.seasonNumber,
                                            onClick = { drawerSeason = sInfo.seasonNumber }
                                        )
                                    }
                                }
                            }
                            LazyColumn(
                                modifier = Modifier.height(180.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(selectedSeasonInfo.episodeCount) { idx ->
                                    val ep = idx + 1
                                    val epTitle = detailsByEp[ep]?.title.orEmpty()
                                    val isCurrent = parsedCurEp?.first == selectedSeasonInfo.seasonNumber &&
                                        parsedCurEp.second == ep
                                    val label = if (epTitle.isNotBlank()) {
                                        "E$ep • $epTitle"
                                    } else {
                                        "Season ${selectedSeasonInfo.seasonNumber} • Episode $ep"
                                    }
                                    GlassSheetOptionRow(
                                        label = label,
                                        selected = isCurrent,
                                        onClick = {
                                            viewModel.playSpecificEpisode(selectedSeasonInfo.seasonNumber, ep)
                                            activeSheet = PlayerSheet.NONE
                                            interactionCounter++
                                        }
                                    )
                                }
                            }
                        }

                        PlayerSheet.NONE -> Unit
                    }
                }
            }
        }

        // Frosted Glass Error Overlay with Retry
        errorMessage?.let { message ->
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(24.dp),
                darkTint = true
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Playback Issue",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinemaRose
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ApplePrimaryButton(
                            onClick = { viewModel.retryPlayback() },
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", style = MaterialTheme.typography.labelLarge)
                        }
                        AppleGlassButton(
                            onClick = exitPlayer,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Close", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerDockPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier.springClickable(pressedScale = 0.92f, onClick = onClick),
        shape = RoundedCornerShape(50),
        elevated = highlighted,
        darkTint = !highlighted,
        borderWidth = 0.75.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) AppleBlue else AppleWhite,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = AppleWhite,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassSheetOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .springClickable(pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) AppleWhite else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = AppleBlue,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatSpeed(speed: Float): String {
    return if (speed % 1f == 0f) {
        String.format(Locale.US, "%.1f", speed)
    } else {
        speed.toString()
    }
}
