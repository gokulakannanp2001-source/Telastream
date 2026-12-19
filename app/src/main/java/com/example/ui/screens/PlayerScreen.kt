package com.example.ui.screens

import android.media.MediaCodecList
import android.net.Uri
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.compose.PlayerSurface
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.PlayerPreferences
import com.example.data.model.FileDownloadState
import com.example.data.model.MediaKind
import com.example.data.model.TelegramMediaItem
import com.example.data.telegram.TelegramClientManager
import com.example.player.PlaybackEngine
import com.example.player.TdLibDataSourceFactory
import com.example.player.TdLibLocalStreamServer
import com.example.player.VlcPlayerHandle
import com.example.player.VlcVideoPlayerView
import com.example.ui.components.TvFocusIconButton
import com.example.ui.components.TvFocusPillButton
import com.example.ui.components.isTelevisionDevice
import com.example.ui.theme.LocalTeleStreamColors
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private enum class ResizeMode(val label: String) {
    FIT("Fit"),
    ZOOM("Zoom"),
    STRETCH("Stretch")
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    playlist: List<TelegramMediaItem>,
    currentIndex: Int,
    clientManager: TelegramClientManager,
    fileCache: Map<Int, FileDownloadState>,
    preferences: PlayerPreferences,
    onSelectIndex: (Int) -> Unit,
    onSaveProgress: (TelegramMediaItem, Long, Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = playlist.getOrNull(currentIndex) ?: run {
        onBack()
        return
    }

    val context = LocalContext.current
    val view = LocalView.current
    val isTv = isTelevisionDevice()
    val extColors = LocalTeleStreamColors.current

    var activeEngine by remember(item.stableKey) { mutableStateOf(PlaybackEngine.EXO) }
    var didAutoFallback by remember(item.stableKey) { mutableStateOf(false) }
    var vlcHandle by remember { mutableStateOf<VlcPlayerHandle?>(null) }
    var vlcStreamUrl by remember(item.stableKey) { mutableStateOf<String?>(null) }
    var vlcTrackTick by remember { mutableIntStateOf(0) }

    val localStreamServer = remember(clientManager) {
        TdLibLocalStreamServer(clientManager)
    }

    DisposableEffect(localStreamServer) {
        onDispose { localStreamServer.close() }
    }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var currentPosMs by remember { mutableLongStateOf(item.resumePositionMs) }
    var durationMs by remember { mutableLongStateOf(item.durationMs) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(preferences.defaultPlaybackSpeed) }
    var resizeMode by remember { mutableStateOf(ResizeMode.FIT) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var videoDimensions by remember {
        mutableStateOf(if (item.width > 0 && item.height > 0) "${item.width}×${item.height}" else "")
    }
    var seekBadgeText by remember { mutableStateOf<String?>(null) }

    var showTracksPanel by remember { mutableStateOf(false) }
    var showSpeedPanel by remember { mutableStateOf(false) }
    var showQueuePanel by remember { mutableStateOf(false) }
    var showInfoCard by remember { mutableStateOf(false) }
    var availableTracks by remember { mutableStateOf<Tracks>(Tracks.EMPTY) }
    var activeCues by remember(item.stableKey) { mutableStateOf<List<androidx.media3.common.text.Cue>>(emptyList()) }
    var lastInteractionStamp by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val playPauseFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }

    val exoPlayer = remember(context) {
        val renderersFactory = DefaultRenderersFactory(context).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
        }
        // Prevent MediaCodecVideoRenderer from starting/crashing on tracks marked NO_EXCEEDS_CAPABILITIES
        // (such as 4K 10-bit HEVC on devices/emulators that cannot decode it); onTracksChanged hands off to VLC SW cleanly.
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setExceedRendererCapabilitiesIfNecessary(false)
                .setExceedVideoConstraintsIfNecessary(false)
                .build()
        }
        val dataSourceFactory = TdLibDataSourceFactory(clientManager)
        val mediaSourceFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
    }

    val anyOverlayOpen = showTracksPanel || showSpeedPanel || showQueuePanel

    fun bumpInteraction() {
        lastInteractionStamp = System.currentTimeMillis()
    }

    fun currentPositionActive(): Long {
        return when (activeEngine) {
            PlaybackEngine.EXO -> exoPlayer.currentPosition.coerceAtLeast(0L)
            PlaybackEngine.VLC -> vlcHandle?.mediaPlayer?.time?.coerceAtLeast(0L) ?: currentPosMs
        }
    }

    fun switchEngine(target: PlaybackEngine, automatic: Boolean = false, stopExoNow: Boolean = true) {
        if (activeEngine == target) return
        val resumeAt = currentPosMs.coerceAtLeast(item.resumePositionMs)
        playbackError = null
        isBuffering = true
        if (target == PlaybackEngine.VLC) {
            if (stopExoNow && exoPlayer.playerError == null && exoPlayer.playbackState != Player.STATE_IDLE) {
                runCatching {
                    exoPlayer.playWhenReady = false
                    exoPlayer.stop()
                }
            }
            currentPosMs = resumeAt
            activeEngine = PlaybackEngine.VLC
            seekBadgeText = if (automatic) "Software Decoder (VLC)" else "Engine: VLC SW"
        } else {
            vlcHandle?.pause()
            currentPosMs = resumeAt
            activeEngine = PlaybackEngine.EXO
            seekBadgeText = "Engine: ExoPlayer"
        }
        bumpInteraction()
    }

    fun togglePlayPause() {
        when (activeEngine) {
            PlaybackEngine.EXO -> {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                } else {
                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                        exoPlayer.seekTo(0L)
                    }
                    exoPlayer.play()
                }
            }
            PlaybackEngine.VLC -> {
                vlcHandle?.togglePlayPause()
            }
        }
        bumpInteraction()
    }

    fun seekToPosition(targetMs: Long, badge: String? = null) {
        val safeMax = durationMs.coerceAtLeast(1L)
        val clamped = targetMs.coerceIn(0L, safeMax)
        when (activeEngine) {
            PlaybackEngine.EXO -> exoPlayer.seekTo(clamped)
            PlaybackEngine.VLC -> vlcHandle?.seekTo(clamped)
        }
        currentPosMs = clamped
        if (badge != null) {
            seekBadgeText = badge
        }
        bumpInteraction()
    }

    fun seekBy(deltaMs: Long) {
        val basePos = currentPositionActive()
        val target = basePos + deltaMs
        val secs = deltaMs / 1000L
        val label = if (secs >= 0) "+${secs}s" else "${secs}s"
        seekToPosition(target, label)
    }

    fun toggleMute() {
        val nextMuted = !isMuted
        isMuted = nextMuted
        exoPlayer.volume = if (nextMuted) 0f else 1f
        vlcHandle?.setMuted(nextMuted)
        seekBadgeText = if (nextMuted) "Muted" else "Unmuted"
        bumpInteraction()
    }

    fun cycleResizeMode() {
        val modes = ResizeMode.entries
        resizeMode = modes[(modes.indexOf(resizeMode) + 1) % modes.size]
        seekBadgeText = "Aspect: ${resizeMode.label}"
        bumpInteraction()
    }

    DisposableEffect(view, isPlaying) {
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = false }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                if (activeEngine == PlaybackEngine.EXO) {
                    isPlaying = playing
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (activeEngine != PlaybackEngine.EXO) return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playbackError = null
                    if (exoPlayer.duration > 0L) {
                        durationMs = exoPlayer.duration
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    onSaveProgress(item, durationMs, durationMs)
                    if (preferences.autoPlayNext && currentIndex + 1 < playlist.size) {
                        onSelectIndex(currentIndex + 1)
                    } else {
                        showControls = true
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoAspectRatio =
                        (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                            videoSize.height.toFloat()
                    videoDimensions = "${videoSize.width}×${videoSize.height}"
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                availableTracks = tracks
                if (activeEngine == PlaybackEngine.EXO && !didAutoFallback && item.mediaKind == MediaKind.VIDEO) {
                    val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    if (videoGroups.isNotEmpty()) {
                        val hasPlayableVideo = videoGroups.any { group ->
                            (0 until group.length).any { idx ->
                                group.getTrackSupport(idx) == C.FORMAT_HANDLED
                            }
                        }
                        if (!hasPlayableVideo) {
                            didAutoFallback = true
                            runCatching {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                                    .build()
                                exoPlayer.playWhenReady = false
                            }
                            switchEngine(PlaybackEngine.VLC, automatic = true, stopExoNow = false)
                        }
                    }
                }
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                activeCues = cueGroup.cues
            }

            override fun onPlayerError(error: PlaybackException) {
                if (activeEngine != PlaybackEngine.EXO) return
                val rootCauseMsg = error.cause?.message ?: error.localizedMessage
                if (com.example.player.SplitStreamHelper.isPermanentArchiveError(rootCauseMsg)) {
                    playbackError = rootCauseMsg ?: "Unsupported archive format"
                    isBuffering = false
                    showControls = true
                    return
                }
                if (!didAutoFallback) {
                    didAutoFallback = true
                    // Do not call exoPlayer.stop() synchronously inside onPlayerError because a crashed
                    // MediaCodec may already be released and flush() throws IllegalStateException.
                    switchEngine(PlaybackEngine.VLC, automatic = true, stopExoNow = false)
                } else {
                    playbackError = rootCauseMsg ?: "Unable to decode Telegram stream"
                    isBuffering = false
                    showControls = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onSaveProgress(item, currentPositionActive(), durationMs)
            exoPlayer.removeListener(listener)
            runCatching { exoPlayer.release() }
        }
    }

    // Safely quiesce ExoPlayer after switching to VLC so we never flush a crashed/released codec
    LaunchedEffect(activeEngine) {
        if (activeEngine == PlaybackEngine.VLC) {
            runCatching {
                if (exoPlayer.playerError == null && exoPlayer.playbackState != Player.STATE_IDLE) {
                    exoPlayer.playWhenReady = false
                    exoPlayer.stop()
                    exoPlayer.clearMediaItems()
                }
            }
        }
    }

    // Prepare local HTTP stream URL whenever VLC engine is selected
    LaunchedEffect(activeEngine, item.stableKey) {
        if (activeEngine == PlaybackEngine.VLC) {
            val isDirectSingleFile = item.effectiveFileIds.size == 1 &&
                item.isDownloaded &&
                !item.localPath.isNullOrBlank() &&
                !item.mimeType.equals("application/zip", ignoreCase = true)
            vlcStreamUrl = if (isDirectSingleFile) {
                Uri.fromFile(File(item.localPath!!)).toString()
            } else {
                withContext(Dispatchers.IO) {
                    localStreamServer.buildStreamUrl(item.effectiveFileIds, item.mimeType)
                }
            }
        }
    }

    // Prepare ExoPlayer whenever EXO engine is selected for an item
    LaunchedEffect(item.stableKey, item.resumePositionMs, activeEngine) {
        if (activeEngine != PlaybackEngine.EXO) return@LaunchedEffect
        // Proactively route oversized video (e.g. 4K HEVC exceeding device decoder capabilities) straight to VLC SW
        if (item.mediaKind == MediaKind.VIDEO && item.width >= 2560 && !didAutoFallback &&
            !deviceSupportsVideoSize(item.mimeType, item.width, item.height)
        ) {
            didAutoFallback = true
            switchEngine(PlaybackEngine.VLC, automatic = true, stopExoNow = false)
            return@LaunchedEffect
        }
        playbackError = null
        isBuffering = true
        val startPos = currentPosMs.takeIf { it > 0L } ?: item.resumePositionMs
        currentPosMs = startPos
        if (durationMs <= 0L) durationMs = item.durationMs
        val isDirectSingleFile = item.effectiveFileIds.size == 1 &&
            item.isDownloaded &&
            !item.localPath.isNullOrBlank() &&
            !item.mimeType.equals("application/zip", ignoreCase = true)
        val uri = if (isDirectSingleFile) {
            Uri.fromFile(File(item.localPath!!))
        } else {
            val partsStr = if (item.effectiveFileIds.size > 1) "?parts=${item.effectiveFileIds.joinToString(",")}" else ""
            Uri.parse("tdlib://file/${item.fileId}$partsStr")
        }
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exoPlayer.volume = if (isMuted) 0f else 1f
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        if (startPos > 2_000L) {
            exoPlayer.seekTo(startPos)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(exoPlayer, item.stableKey, activeEngine) {
        var tick = 0
        while (true) {
            delay(500L)
            if (activeEngine == PlaybackEngine.EXO && !isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }
            tick++
            if (tick % 10 == 0 && currentPositionActive() > 0L) {
                onSaveProgress(item, currentPositionActive(), durationMs)
            }
        }
    }

    LaunchedEffect(showControls, isPlaying, anyOverlayOpen, playbackError, lastInteractionStamp) {
        if (showControls && isPlaying && !anyOverlayOpen && playbackError == null) {
            delay(4500L)
            showControls = false
        }
    }

    LaunchedEffect(showControls, playbackError, anyOverlayOpen) {
        if (!anyOverlayOpen) {
            delay(16L)
            if (playbackError != null) {
                runCatching { retryFocusRequester.requestFocus() }
            } else if (showControls && !isLocked) {
                runCatching { playPauseFocusRequester.requestFocus() }
            } else {
                runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }

    LaunchedEffect(seekBadgeText) {
        if (seekBadgeText != null) {
            delay(1100L)
            seekBadgeText = null
        }
    }

    BackHandler {
        when {
            showTracksPanel -> showTracksPanel = false
            showSpeedPanel -> showSpeedPanel = false
            showQueuePanel -> showQueuePanel = false
            showInfoCard -> showInfoCard = false
            showControls && isTv && playbackError == null -> showControls = false
            else -> {
                onSaveProgress(item, currentPositionActive(), durationMs)
                onBack()
            }
        }
    }

    val liveFileState = fileCache[item.fileId]
    val downloadedBytes = liveFileState?.downloadedSize ?: item.downloadedBytes
    val totalBytes = (liveFileState?.totalSize ?: item.fileSizeBytes).coerceAtLeast(1L)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = keyEvent.nativeKeyEvent.keyCode
                when (code) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_SPACE -> {
                        togglePlayPause()
                        showControls = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (activeEngine == PlaybackEngine.EXO) exoPlayer.play() else vlcHandle?.play()
                        showControls = true
                        bumpInteraction()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (activeEngine == PlaybackEngine.EXO) exoPlayer.pause() else vlcHandle?.pause()
                        showControls = true
                        bumpInteraction()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_STOP -> {
                        onSaveProgress(item, currentPositionActive(), durationMs)
                        onBack()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        if (currentIndex + 1 < playlist.size) {
                            onSaveProgress(item, currentPositionActive(), durationMs)
                            onSelectIndex(currentIndex + 1)
                            showControls = true
                        }
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        if (currentIndex > 0) {
                            onSaveProgress(item, currentPositionActive(), durationMs)
                            onSelectIndex(currentIndex - 1)
                        } else {
                            seekToPosition(0L, "Restart")
                        }
                        showControls = true
                        true
                    }
                    KeyEvent.KEYCODE_CAPTIONS -> {
                        showTracksPanel = !showTracksPanel
                        showControls = true
                        true
                    }
                    KeyEvent.KEYCODE_INFO,
                    KeyEvent.KEYCODE_MENU -> {
                        showInfoCard = !showInfoCard
                        showControls = true
                        bumpInteraction()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> {
                        if (!showControls && !anyOverlayOpen) {
                            togglePlayPause()
                            showControls = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!showControls && !anyOverlayOpen) {
                            seekBy(-preferences.seekIncrementSeconds * 1000L)
                            showControls = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!showControls && !anyOverlayOpen) {
                            seekBy(preferences.seekIncrementSeconds * 1000L)
                            showControls = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!showControls && !anyOverlayOpen) {
                            showControls = true
                            bumpInteraction()
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .pointerInput(isLocked) {
                detectTapGestures(
                    onTap = {
                        showControls = !showControls
                        bumpInteraction()
                    },
                    onDoubleTap = { offset ->
                        if (isLocked) return@detectTapGestures
                        if (offset.x < size.width / 2f) {
                            seekBy(-preferences.seekIncrementSeconds * 1000L)
                        } else {
                            seekBy(preferences.seekIncrementSeconds * 1000L)
                        }
                    }
                )
            }
    ) {
        // Video / Audio Stage
        if (activeEngine == PlaybackEngine.VLC && vlcStreamUrl != null) {
            VlcVideoPlayerView(
                sourceUri = Uri.parse(vlcStreamUrl),
                initialSeekMs = currentPosMs.coerceAtLeast(item.resumePositionMs),
                playbackSpeed = playbackSpeed,
                isMuted = isMuted,
                resizeModeName = resizeMode.name,
                isVideo = item.mediaKind == MediaKind.VIDEO,
                onHandleReady = { vlcHandle = it },
                onPlayingChanged = { playing ->
                    if (activeEngine == PlaybackEngine.VLC) isPlaying = playing
                },
                onBufferingChanged = { buffering ->
                    if (activeEngine == PlaybackEngine.VLC) isBuffering = buffering
                },
                onProgress = { pos, dur ->
                    if (activeEngine == PlaybackEngine.VLC && !isScrubbing) {
                        currentPosMs = pos
                        if (dur > 0L) durationMs = dur
                    }
                },
                onTracksUpdated = { vlcTrackTick++ },
                onCompleted = {
                    onSaveProgress(item, durationMs, durationMs)
                    if (preferences.autoPlayNext && currentIndex + 1 < playlist.size) {
                        onSelectIndex(currentIndex + 1)
                    } else {
                        showControls = true
                    }
                },
                onError = { msg ->
                    if (activeEngine == PlaybackEngine.VLC) {
                        playbackError = msg
                        isBuffering = false
                        showControls = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (item.mediaKind == MediaKind.VIDEO && activeEngine == PlaybackEngine.EXO) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                val ratio = videoAspectRatio.coerceIn(0.3f, 3.0f)
                val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 16f / 9f
                val videoModifier = when (resizeMode) {
                    ResizeMode.FIT -> {
                        if (containerRatio > ratio) {
                            Modifier.height(maxHeight).width(maxHeight * ratio)
                        } else {
                            Modifier.width(maxWidth).height(maxWidth / ratio)
                        }
                    }
                    ResizeMode.ZOOM -> {
                        if (containerRatio > ratio) {
                            Modifier.width(maxWidth).height(maxWidth / ratio)
                        } else {
                            Modifier.height(maxHeight).width(maxHeight * ratio)
                        }
                    }
                    ResizeMode.STRETCH -> Modifier.fillMaxSize()
                }
                PlayerSurface(
                    player = exoPlayer,
                    modifier = videoModifier
                )
            }

            if (activeCues.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (showControls) 104.dp else 24.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        color = Color(0xCC000000),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        val cueText = activeCues.mapNotNull { it.text }.joinToString("\n")
                        if (cueText.isNotBlank()) {
                            Text(
                                text = cueText,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        } else if (item.mediaKind == MediaKind.AUDIO) {
            // Apple Music-style Now Playing Canvas for Audio Streams
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF1A2538), Color(0xFF06080D))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.size(if (isTv) 200.dp else 160.dp)
                    ) {
                        if (!item.thumbnailPath.isNullOrBlank()) {
                            AsyncImage(
                                model = File(item.thumbnailPath),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AudioFile,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(64.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.chatTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        }

        if (isBuffering && playbackError == null) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        text = if (activeEngine == PlaybackEngine.VLC) {
                            "Starting Software Decoder (VLC)..."
                        } else {
                            "Buffering Telegram stream..."
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        if (seekBadgeText != null && playbackError == null) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                color = Color(0xCC121620),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
            ) {
                Text(
                    text = seekBadgeText!!,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                )
            }
        }

        // Apple TV Frosted Glass Player Overlay
        AnimatedVisibility(
            visible = showControls || playbackError != null,
            enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(120)),
            exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(90)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xB804060A),
                            0.18f to Color.Transparent,
                            0.74f to Color.Transparent,
                            1.0f to Color(0xE804060A)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                // Top Header Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(
                            horizontal = if (isTv) 28.dp else 12.dp,
                            vertical = if (isTv) 10.dp else 6.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvFocusIconButton(
                            onClick = {
                                onSaveProgress(item, currentPositionActive(), durationMs)
                                onBack()
                            },
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            modifier = Modifier.testTag("player_back_button")
                        )

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    item.chatTitle.takeIf { it.isNotBlank() },
                                    videoDimensions.takeIf { it.isNotBlank() },
                                    FormatUtils.formatBytes(totalBytes)
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isLocked && !isTv) {
                            TvFocusIconButton(
                                onClick = {
                                    isLocked = true
                                    bumpInteraction()
                                },
                                icon = Icons.Filled.LockOpen,
                                contentDescription = stringResource(R.string.cd_lock_controls)
                            )
                        } else if (isLocked) {
                            TvFocusPillButton(
                                text = "Unlock",
                                icon = Icons.Filled.Lock,
                                isPrimary = true,
                                onClick = {
                                    isLocked = false
                                    bumpInteraction()
                                }
                            )
                        }
                    }

                    if (preferences.showDebugHud && !isLocked) {
                        Surface(
                            color = Color(0x99121824),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, extColors.streamGreen.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = if (item.isDownloaded) {
                                    "${activeEngine.shortLabel} • Offline Cached • ${FormatUtils.formatBytes(totalBytes)}"
                                } else {
                                    "${activeEngine.shortLabel} • TDLib Stream • ${FormatUtils.formatBytes(downloadedBytes)} / ${FormatUtils.formatBytes(totalBytes)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = extColors.streamGreen,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (showInfoCard && !isLocked) {
                        StreamInfoGlassCard(
                            item = item,
                            activeEngine = activeEngine,
                            videoDimensions = videoDimensions,
                            tracks = availableTracks,
                            vlcHandle = vlcHandle,
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            onClose = { showInfoCard = false }
                        )
                    }
                }

                // Error Card (no overlapping controls)
                if (playbackError != null) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 520.dp),
                        color = Color(0xEE1F1116),
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "Playback Interrupted",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = playbackError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TvFocusPillButton(
                                    text = "Retry",
                                    icon = Icons.Filled.Refresh,
                                    isPrimary = true,
                                    modifier = Modifier.focusRequester(retryFocusRequester),
                                    onClick = {
                                        playbackError = null
                                        isBuffering = true
                                        if (activeEngine == PlaybackEngine.EXO) {
                                            exoPlayer.prepare()
                                            exoPlayer.playWhenReady = true
                                        } else {
                                            vlcHandle?.play()
                                        }
                                    }
                                )
                                val altEngine = if (activeEngine == PlaybackEngine.EXO) {
                                    PlaybackEngine.VLC
                                } else {
                                    PlaybackEngine.EXO
                                }
                                TvFocusPillButton(
                                    text = "Use ${altEngine.shortLabel}",
                                    icon = Icons.Filled.Memory,
                                    onClick = { switchEngine(altEngine, automatic = false) }
                                )
                                TvFocusPillButton(
                                    text = "Audio Tracks",
                                    icon = Icons.Filled.Subtitles,
                                    onClick = { showTracksPanel = true }
                                )
                            }
                        }
                    }
                } else if (!isLocked) {
                    // Compact Cinema Bottom Control Bar anchored at the very bottom edge
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(
                                start = if (isTv) 16.dp else 8.dp,
                                end = if (isTv) 16.dp else 8.dp,
                                bottom = 4.dp
                            ),
                        color = Color(0xCC0A0D14),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = if (isTv) 14.dp else 10.dp,
                                vertical = 4.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            // Row 1: Inline timestamps + sleek scrubber bar
                            val displayPos = if (isScrubbing) scrubPositionMs else currentPosMs
                            val bufferedFraction = when {
                                durationMs > 0L && bufferedPosMs > 0L && activeEngine == PlaybackEngine.EXO ->
                                    (bufferedPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                                totalBytes > 0L ->
                                    (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                else -> 0f
                            }
                            val remainingMs = (durationMs - displayPos).coerceAtLeast(0L)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = FormatUtils.formatDuration(displayPos),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1
                                )
                                AppleTvScrubBar(
                                    positionMs = displayPos,
                                    durationMs = durationMs,
                                    bufferedFraction = bufferedFraction,
                                    seekStepMs = preferences.seekIncrementSeconds * 1000L,
                                    onScrubPreview = { previewMs ->
                                        isScrubbing = true
                                        scrubPositionMs = previewMs
                                        bumpInteraction()
                                    },
                                    onScrubCommit = { targetMs ->
                                        isScrubbing = false
                                        seekToPosition(targetMs)
                                    },
                                    onTogglePlayPause = ::togglePlayPause,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("player_seek_slider")
                                )
                                Text(
                                    text = "-${FormatUtils.formatDuration(remainingMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1
                                )
                            }

                            // Row 2: Single ultra-slim horizontal transport + action strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    TvFocusIconButton(
                                        onClick = {
                                            if (currentIndex > 0) {
                                                onSaveProgress(item, currentPositionActive(), durationMs)
                                                onSelectIndex(currentIndex - 1)
                                            } else {
                                                seekToPosition(0L, "Restart")
                                            }
                                            bumpInteraction()
                                        },
                                        icon = Icons.Filled.SkipPrevious,
                                        contentDescription = "Previous",
                                        sizeDp = 48,
                                        enabled = currentIndex > 0 || currentPosMs > 3_000L
                                    )
                                    TvFocusIconButton(
                                        onClick = { seekBy(-preferences.seekIncrementSeconds * 1000L) },
                                        icon = Icons.Filled.FastRewind,
                                        contentDescription = stringResource(R.string.cd_rewind_media),
                                        sizeDp = 48
                                    )
                                    TvFocusIconButton(
                                        onClick = ::togglePlayPause,
                                        icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) {
                                            stringResource(R.string.cd_pause_media)
                                        } else {
                                            stringResource(R.string.cd_play_media)
                                        },
                                        isPrimary = true,
                                        sizeDp = 48,
                                        modifier = Modifier
                                            .focusRequester(playPauseFocusRequester)
                                            .testTag("player_play_pause_button")
                                    )
                                    TvFocusIconButton(
                                        onClick = { seekBy(preferences.seekIncrementSeconds * 1000L) },
                                        icon = Icons.Filled.FastForward,
                                        contentDescription = stringResource(R.string.cd_forward_media),
                                        sizeDp = 48
                                    )
                                    TvFocusIconButton(
                                        onClick = {
                                            onSaveProgress(item, currentPositionActive(), durationMs)
                                            onSelectIndex(currentIndex + 1)
                                            bumpInteraction()
                                        },
                                        icon = Icons.Filled.SkipNext,
                                        contentDescription = "Next",
                                        sizeDp = 48,
                                        enabled = currentIndex + 1 < playlist.size
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "${playbackSpeed}x • ${resizeMode.label} • ${activeEngine.shortLabel}" +
                                            if (playlist.size > 1) " • ${currentIndex + 1}/${playlist.size}" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                    TvFocusIconButton(
                                        onClick = {
                                            showTracksPanel = true
                                            bumpInteraction()
                                        },
                                        icon = Icons.Filled.Subtitles,
                                        contentDescription = stringResource(R.string.cd_audio_tracks),
                                        isActive = showTracksPanel,
                                        sizeDp = 48
                                    )
                                    TvFocusIconButton(
                                        onClick = {
                                            showSpeedPanel = true
                                            bumpInteraction()
                                        },
                                        icon = Icons.Filled.Speed,
                                        contentDescription = stringResource(R.string.cd_speed_mode),
                                        isActive = showSpeedPanel,
                                        sizeDp = 48
                                    )
                                    if (item.mediaKind == MediaKind.VIDEO) {
                                        TvFocusIconButton(
                                            onClick = ::cycleResizeMode,
                                            icon = Icons.Filled.AspectRatio,
                                            contentDescription = stringResource(R.string.cd_aspect_mode),
                                            sizeDp = 48
                                        )
                                    }
                                    TvFocusIconButton(
                                        onClick = ::toggleMute,
                                        icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = stringResource(R.string.cd_mute_audio),
                                        isActive = isMuted,
                                        sizeDp = 48
                                    )
                                    TvFocusIconButton(
                                        onClick = {
                                            val next = if (activeEngine == PlaybackEngine.EXO) {
                                                PlaybackEngine.VLC
                                            } else {
                                                PlaybackEngine.EXO
                                            }
                                            switchEngine(next, automatic = false)
                                        },
                                        icon = Icons.Filled.Memory,
                                        contentDescription = "Switch decoder (${activeEngine.shortLabel})",
                                        isActive = activeEngine == PlaybackEngine.VLC,
                                        sizeDp = 48
                                    )
                                    if (playlist.size > 1) {
                                        TvFocusIconButton(
                                            onClick = {
                                                showQueuePanel = true
                                                bumpInteraction()
                                            },
                                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = stringResource(R.string.cd_up_next_queue),
                                            isActive = showQueuePanel,
                                            sizeDp = 48
                                        )
                                    }
                                    TvFocusIconButton(
                                        onClick = {
                                            showInfoCard = !showInfoCard
                                            bumpInteraction()
                                        },
                                        icon = Icons.Filled.Info,
                                        contentDescription = stringResource(R.string.cd_stream_info),
                                        isActive = showInfoCard,
                                        sizeDp = 48
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTracksPanel) {
        TrackPickerDialog(
            activeEngine = activeEngine,
            tracks = availableTracks,
            vlcHandle = vlcHandle,
            vlcTrackTick = vlcTrackTick,
            audioDisabled = if (activeEngine == PlaybackEngine.EXO) {
                exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)
            } else {
                vlcHandle?.isAudioDisabled() ?: false
            },
            subtitlesDisabled = if (activeEngine == PlaybackEngine.EXO) {
                exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
            } else {
                vlcHandle?.isSubtitlesDisabled() ?: true
            },
            onSelectExoTrack = { group, trackIndex ->
                playbackError = null
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(group.type, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
                    .also { builder ->
                        if (group.type == C.TRACK_TYPE_TEXT) {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        }
                    }
                    .build()
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }
                exoPlayer.playWhenReady = true
                showTracksPanel = false
                bumpInteraction()
            },
            onSelectVlcAudio = { id ->
                vlcHandle?.selectAudioTrack(id)
                vlcTrackTick++
                showTracksPanel = false
                bumpInteraction()
            },
            onSelectVlcSubtitle = { id ->
                vlcHandle?.selectSubtitleTrack(id)
                vlcTrackTick++
                showTracksPanel = false
                bumpInteraction()
            },
            onDisableAudio = {
                playbackError = null
                if (activeEngine == PlaybackEngine.EXO) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .build()
                    if (exoPlayer.playbackState == Player.STATE_IDLE) {
                        exoPlayer.prepare()
                    }
                    exoPlayer.playWhenReady = true
                } else {
                    vlcHandle?.selectAudioTrack(-1)
                    vlcTrackTick++
                }
                showTracksPanel = false
                bumpInteraction()
            },
            onDisableSubtitles = {
                if (activeEngine == PlaybackEngine.EXO) {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                } else {
                    vlcHandle?.selectSubtitleTrack(-1)
                    vlcTrackTick++
                }
                showTracksPanel = false
                bumpInteraction()
            },
            onDismiss = { showTracksPanel = false }
        )
    }

    if (showSpeedPanel) {
        SpeedPickerDialog(
            currentSpeed = playbackSpeed,
            onSelectSpeed = { speed ->
                playbackSpeed = speed
                exoPlayer.setPlaybackSpeed(speed)
                vlcHandle?.setRate(speed)
                showSpeedPanel = false
                seekBadgeText = "Speed ${speed}x"
                bumpInteraction()
            },
            onDismiss = { showSpeedPanel = false }
        )
    }

    if (showQueuePanel) {
        UpNextQueueDialog(
            playlist = playlist,
            currentIndex = currentIndex,
            onSelect = { idx ->
                onSaveProgress(item, currentPositionActive(), durationMs)
                onSelectIndex(idx)
                showQueuePanel = false
                bumpInteraction()
            },
            onDismiss = { showQueuePanel = false }
        )
    }
}

@Composable
private fun AppleTvScrubBar(
    positionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    seekStepMs: Long,
    onScrubPreview: (Long) -> Unit,
    onScrubCommit: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }
    var dragPosMs by remember { mutableLongStateOf(positionMs) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val playFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        val target = (positionMs - seekStepMs).coerceIn(0L, safeDuration)
                        onScrubCommit(target)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val target = (positionMs + seekStepMs).coerceIn(0L, safeDuration)
                        onScrubCommit(target)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> {
                        onTogglePlayPause()
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                    onScrubCommit((safeDuration * fraction).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val fraction = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        dragPosMs = (safeDuration * fraction).toLong()
                        onScrubPreview(dragPosMs)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                        dragPosMs = (safeDuration * fraction).toLong()
                        onScrubPreview(dragPosMs)
                    },
                    onDragEnd = { onScrubCommit(dragPosMs) },
                    onDragCancel = { onScrubCommit(dragPosMs) }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val trackHeight = if (isFocused) 9.dp else 6.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.22f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(bufferedFraction.coerceIn(0f, 1f))
                    .height(trackHeight)
                    .background(Color.White.copy(alpha = 0.36f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(playFraction)
                    .height(trackHeight)
                    .background(if (isFocused) Color.White else MaterialTheme.colorScheme.primary)
            )
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            if (playFraction > 0.005f) {
                Spacer(modifier = Modifier.weight(playFraction))
            }
            Surface(
                shape = CircleShape,
                color = Color.White,
                border = if (isFocused) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.size(if (isFocused) 18.dp else 13.dp)
            ) {}
            val remain = (1f - playFraction).coerceAtLeast(0f)
            if (remain > 0.005f) {
                Spacer(modifier = Modifier.weight(remain))
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StreamInfoGlassCard(
    item: TelegramMediaItem,
    activeEngine: PlaybackEngine,
    videoDimensions: String,
    tracks: Tracks,
    vlcHandle: VlcPlayerHandle?,
    downloadedBytes: Long,
    totalBytes: Long,
    onClose: () -> Unit
) {
    val activeAudioFormat = tracks.groups
        .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { group ->
            (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { group.getTrackFormat(it) }
        }

    val audioLabel = if (activeEngine == PlaybackEngine.VLC) {
        vlcHandle?.audioOptions()?.firstOrNull { it.isSelected }?.label ?: "VLC Software Audio"
    } else {
        "${activeAudioFormat?.sampleMimeType ?: "Default"} (${activeAudioFormat?.channelCount ?: 2} ch)"
    }

    Surface(
        color = Color(0xD8111622),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
        modifier = Modifier.widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stream Technical Info",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                TvFocusIconButton(
                    onClick = onClose,
                    icon = Icons.Filled.Close,
                    contentDescription = "Close info"
                )
            }
            Text(
                text = "Engine: ${activeEngine.shortLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "File: ${item.fileName}",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.effectiveFileIds.size > 1) {
                Text(
                    text = "Split Stream: ${item.effectiveFileIds.size} parts stitched seamlessly",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "Video: ${videoDimensions.ifBlank { "Auto" }} • ${item.mimeType}",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f)
            )
            Text(
                text = "Audio: $audioLabel",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f)
            )
            val pct = ((downloadedBytes.toFloat() / totalBytes.coerceAtLeast(1L).toFloat()) * 100).toInt().coerceIn(0, 100)
            Text(
                text = "TDLib Cache: ${FormatUtils.formatBytes(downloadedBytes)} / ${FormatUtils.formatBytes(totalBytes)} ($pct%)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TrackPickerDialog(
    activeEngine: PlaybackEngine,
    tracks: Tracks,
    vlcHandle: VlcPlayerHandle?,
    vlcTrackTick: Int,
    audioDisabled: Boolean,
    subtitlesDisabled: Boolean,
    onSelectExoTrack: (Tracks.Group, Int) -> Unit,
    onSelectVlcAudio: (Int) -> Unit,
    onSelectVlcSubtitle: (Int) -> Unit,
    onDisableAudio: () -> Unit,
    onDisableSubtitles: () -> Unit,
    onDismiss: () -> Unit
) {
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val vlcAudioTracks = remember(vlcHandle, vlcTrackTick, activeEngine) {
        if (activeEngine == PlaybackEngine.VLC) vlcHandle?.audioOptions().orEmpty() else emptyList()
    }
    val vlcSubTracks = remember(vlcHandle, vlcTrackTick, activeEngine) {
        if (activeEngine == PlaybackEngine.VLC) vlcHandle?.subtitleOptions().orEmpty() else emptyList()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 540.dp)
                .heightIn(max = 540.dp),
            shape = MaterialTheme.shapes.large,
            color = Color(0xF0121722),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Audio & Subtitles",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    TvFocusIconButton(
                        onClick = onDismiss,
                        icon = Icons.Filled.Close,
                        contentDescription = "Close"
                    )
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                Text("Audio Tracks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (activeEngine == PlaybackEngine.VLC) {
                    if (vlcAudioTracks.isEmpty()) {
                        Text(
                            text = "Loading audio tracks...",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    } else {
                        vlcAudioTracks.forEach { opt ->
                            TvFocusPillButton(
                                text = opt.label,
                                icon = if (!audioDisabled && opt.isSelected) Icons.Filled.Check else null,
                                isSelected = !audioDisabled && opt.isSelected,
                                onClick = { opt.id.toIntOrNull()?.let(onSelectVlcAudio) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    TvFocusPillButton(
                        text = "Mute Audio (Off)",
                        icon = Icons.AutoMirrored.Filled.VolumeOff,
                        isSelected = audioDisabled,
                        onClick = onDisableAudio,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (audioGroups.isEmpty()) {
                        Text(
                            text = "No selectable audio tracks exposed yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    } else {
                        audioGroups.forEach { group ->
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val codec = fmt.sampleMimeType?.substringAfter('/')?.uppercase()
                                val channels = when (fmt.channelCount) {
                                    6 -> "5.1"
                                    8 -> "7.1"
                                    2 -> "Stereo"
                                    1 -> "Mono"
                                    else -> fmt.channelCount.takeIf { it > 0 }?.let { "${it}ch" }
                                }
                                val label = listOfNotNull(
                                    fmt.language?.uppercase(),
                                    fmt.label,
                                    codec,
                                    channels
                                ).distinct().joinToString(" • ").ifBlank { "Audio Track ${i + 1}" }
                                val selected = !audioDisabled && group.isTrackSelected(i)
                                TvFocusPillButton(
                                    text = label,
                                    icon = if (selected) Icons.Filled.Check else null,
                                    isSelected = selected,
                                    onClick = { onSelectExoTrack(group, i) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        TvFocusPillButton(
                            text = "Mute Audio (Off)",
                            icon = Icons.AutoMirrored.Filled.VolumeOff,
                            isSelected = audioDisabled,
                            onClick = onDisableAudio,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Subtitles", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                TvFocusPillButton(
                    text = "Off",
                    icon = if (subtitlesDisabled) Icons.Filled.Check else null,
                    isSelected = subtitlesDisabled,
                    onClick = onDisableSubtitles,
                    modifier = Modifier.fillMaxWidth()
                )
                if (activeEngine == PlaybackEngine.VLC) {
                    vlcSubTracks.forEach { opt ->
                        TvFocusPillButton(
                            text = opt.label,
                            icon = if (!subtitlesDisabled && opt.isSelected) Icons.Filled.Check else null,
                            isSelected = !subtitlesDisabled && opt.isSelected,
                            onClick = { opt.id.toIntOrNull()?.let(onSelectVlcSubtitle) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    textGroups.forEach { group ->
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val label = listOfNotNull(
                                fmt.language?.uppercase(),
                                fmt.label
                            ).distinct().joinToString(" • ").ifBlank { "Subtitle ${i + 1}" }
                            val selected = !subtitlesDisabled && group.isTrackSelected(i)
                            TvFocusPillButton(
                                text = label,
                                icon = if (selected) Icons.Filled.Check else null,
                                isSelected = selected,
                                onClick = { onSelectExoTrack(group, i) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPickerDialog(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Color(0xF0121722),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Playback Speed",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        TvFocusPillButton(
                            text = "${speed}x",
                            isSelected = currentSpeed == speed,
                            isPrimary = currentSpeed == speed,
                            onClick = { onSelectSpeed(speed) }
                        )
                    }
                }
                TvFocusPillButton(text = "Close", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun UpNextQueueDialog(
    playlist: List<TelegramMediaItem>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 580.dp)
                .heightIn(max = 520.dp),
            shape = MaterialTheme.shapes.large,
            color = Color(0xF0121722),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Up Next (${playlist.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    TvFocusIconButton(
                        onClick = onDismiss,
                        icon = Icons.Filled.Close,
                        contentDescription = "Close queue"
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(playlist, key = { idx, item -> "${item.stableKey}_$idx" }) { idx, media ->
                        val isCurrent = idx == currentIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val isFocused by interactionSource.collectIsFocusedAsState()
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = when {
                                isFocused -> Color.White
                                isCurrent -> Color.White.copy(alpha = 0.16f)
                                else -> Color.White.copy(alpha = 0.06f)
                            },
                            border = if (isFocused) BorderStroke(2.dp, Color.White) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) { onSelect(idx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = if (isCurrent) "▶" else "${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isFocused) Color(0xFF090C12) else MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = media.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isFocused) Color(0xFF090C12) else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            media.chatTitle.takeIf { it.isNotBlank() },
                                            media.durationMs.takeIf { it > 0L }?.let { FormatUtils.formatDuration(it) },
                                            FormatUtils.formatBytes(media.fileSizeBytes)
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isFocused) Color(0xFF333B4D) else Color.White.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun deviceSupportsVideoSize(mimeType: String, width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0) return true
    val targetMime = when {
        mimeType.contains("hevc", ignoreCase = true) || mimeType.contains("h265", ignoreCase = true) -> "video/hevc"
        mimeType.contains("av01", ignoreCase = true) || mimeType.contains("av1", ignoreCase = true) -> "video/av01"
        mimeType.contains("avc", ignoreCase = true) || mimeType.contains("h264", ignoreCase = true) -> "video/avc"
        else -> "video/hevc" // Container MIMEs (e.g. video/x-matroska) at 4K are typically HEVC
    }
    return runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        list.codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(targetMime, ignoreCase = true) } &&
                runCatching {
                    info.getCapabilitiesForType(targetMime).videoCapabilities?.isSizeSupported(width, height) == true
                }.getOrDefault(false)
        }
    }.getOrDefault(true)
}

