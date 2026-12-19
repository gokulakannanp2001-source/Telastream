package com.example.player

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

data class UnifiedTrackOption(
    val id: String,
    val label: String,
    val isSelected: Boolean
)

enum class PlaybackEngine(val shortLabel: String) {
    EXO("Exo"),
    VLC("VLC SW")
}

class VlcPlayerHandle(
    val libVlc: LibVLC,
    val mediaPlayer: MediaPlayer
) {
    fun togglePlayPause() {
        if (mediaPlayer.isReleased) return
        if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
    }

    fun play() {
        if (!mediaPlayer.isReleased) mediaPlayer.play()
    }

    fun pause() {
        if (!mediaPlayer.isReleased) mediaPlayer.pause()
    }

    fun seekTo(positionMs: Long) {
        if (mediaPlayer.isReleased) return
        val dur = mediaPlayer.length
        val target = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        mediaPlayer.time = target
    }

    fun setRate(speed: Float) {
        if (!mediaPlayer.isReleased) mediaPlayer.rate = speed
    }

    fun setMuted(muted: Boolean) {
        if (!mediaPlayer.isReleased) mediaPlayer.volume = if (muted) 0 else 100
    }

    fun setResizeScale(modeName: String) {
        if (mediaPlayer.isReleased) return
        mediaPlayer.videoScale = when (modeName) {
            "ZOOM" -> MediaPlayer.ScaleType.SURFACE_FILL
            "STRETCH" -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
        }
    }

    fun audioOptions(): List<UnifiedTrackOption> {
        if (mediaPlayer.isReleased) return emptyList()
        val activeId = mediaPlayer.audioTrack
        return mediaPlayer.audioTracks
            ?.filter { it.id != -1 }
            ?.map { track ->
                UnifiedTrackOption(
                    id = track.id.toString(),
                    label = track.name.ifBlank { "Audio Track ${track.id}" },
                    isSelected = track.id == activeId
                )
            }
            .orEmpty()
    }

    fun subtitleOptions(): List<UnifiedTrackOption> {
        if (mediaPlayer.isReleased) return emptyList()
        val activeId = mediaPlayer.spuTrack
        return mediaPlayer.spuTracks
            ?.filter { it.id != -1 }
            ?.map { track ->
                UnifiedTrackOption(
                    id = track.id.toString(),
                    label = track.name.ifBlank { "Subtitle ${track.id}" },
                    isSelected = track.id == activeId
                )
            }
            .orEmpty()
    }

    fun isAudioDisabled(): Boolean = mediaPlayer.isReleased || mediaPlayer.audioTrack == -1

    fun isSubtitlesDisabled(): Boolean = mediaPlayer.isReleased || mediaPlayer.spuTrack == -1

    fun selectAudioTrack(id: Int) {
        if (!mediaPlayer.isReleased) mediaPlayer.audioTrack = id
    }

    fun selectSubtitleTrack(id: Int) {
        if (!mediaPlayer.isReleased) mediaPlayer.spuTrack = id
    }
}

@Composable
fun VlcVideoPlayerView(
    sourceUri: Uri,
    initialSeekMs: Long,
    playbackSpeed: Float,
    isMuted: Boolean,
    resizeModeName: String,
    isVideo: Boolean,
    onHandleReady: (VlcPlayerHandle) -> Unit,
    onPlayingChanged: (Boolean) -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onTracksUpdated: () -> Unit,
    onCompleted: () -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val onPlayingCb by rememberUpdatedState(onPlayingChanged)
    val onBufferingCb by rememberUpdatedState(onBufferingChanged)
    val onProgressCb by rememberUpdatedState(onProgress)
    val onTracksCb by rememberUpdatedState(onTracksUpdated)
    val onCompletedCb by rememberUpdatedState(onCompleted)
    val onErrorCb by rememberUpdatedState(onError)

    val handle = remember(context) {
        val options = arrayListOf(
            "--network-caching=3000",
            "--file-caching=1500",
            "--no-spdif",
            "--no-video-title-show",
            "--no-sub-autodetect-file",
            "--drop-late-frames",
            "--avcodec-skiploopfilter=1",
            "--avcodec-threads=0"
        )
        val libVlc = LibVLC(context, options)
        val player = MediaPlayer(libVlc)
        VlcPlayerHandle(libVlc, player)
    }

    var attachedLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }
    var layoutListener by remember { mutableStateOf<View.OnLayoutChangeListener?>(null) }
    var isSurfaceReady by remember(isVideo) { mutableStateOf(!isVideo) }
    var hasStartedPlaying by remember(sourceUri) { mutableStateOf(false) }

    LaunchedEffect(handle) {
        onHandleReady(handle)
    }

    DisposableEffect(handle) {
        val mp = handle.mediaPlayer
        mp.setEventListener { event ->
            if (mp.isReleased) return@setEventListener
            when (event.type) {
                MediaPlayer.Event.Opening -> {
                    onBufferingCb(true)
                }
                MediaPlayer.Event.Buffering -> {
                    onBufferingCb(event.buffering < 99.5f && !mp.isPlaying)
                }
                MediaPlayer.Event.Playing -> {
                    hasStartedPlaying = true
                    onPlayingCb(true)
                    onBufferingCb(false)
                    if (playbackSpeed != 1.0f) {
                        mp.rate = playbackSpeed
                    }
                    if (isMuted) {
                        mp.volume = 0
                    }
                    onTracksCb()
                }
                MediaPlayer.Event.Paused -> {
                    onPlayingCb(false)
                    onBufferingCb(false)
                }
                MediaPlayer.Event.Stopped -> {
                    onPlayingCb(false)
                    onBufferingCb(false)
                }
                MediaPlayer.Event.TimeChanged -> {
                    onProgressCb(event.timeChanged.coerceAtLeast(0L), mp.length.coerceAtLeast(0L))
                }
                MediaPlayer.Event.LengthChanged -> {
                    onProgressCb(mp.time.coerceAtLeast(0L), event.lengthChanged.coerceAtLeast(0L))
                }
                MediaPlayer.Event.ESAdded,
                MediaPlayer.Event.ESSelected -> {
                    onTracksCb()
                }
                MediaPlayer.Event.EndReached -> {
                    onPlayingCb(false)
                    onCompletedCb()
                }
                MediaPlayer.Event.EncounteredError -> {
                    onPlayingCb(false)
                    onBufferingCb(false)
                    onErrorCb("Software decoder could not open this Telegram stream")
                }
            }
        }

        onDispose {
            val layout = attachedLayout
            val listener = layoutListener
            if (layout != null && listener != null) {
                layout.removeOnLayoutChangeListener(listener)
            }
            layoutListener = null
            runCatching {
                mp.setEventListener(null)
                if (!mp.isReleased) {
                    mp.stop()
                    if (layout != null) {
                        mp.detachViews()
                    }
                    mp.release()
                }
                handle.libVlc.release()
            }
            attachedLayout = null
        }
    }

    // Wait until VLCVideoLayout has valid non-zero dimensions before starting playback
    // to prevent LibVLC/VideoHelper "Invalid surface size" errors.
    LaunchedEffect(sourceUri, handle, isSurfaceReady) {
        if (!isSurfaceReady || handle.mediaPlayer.isReleased) return@LaunchedEffect
        onBufferingCb(true)
        val media = Media(handle.libVlc, sourceUri).apply {
            // Pure software decode prevents Android MediaCodec NO_EXCEEDS_CAPABILITIES on 10-bit HEVC
            setHWDecoderEnabled(false, false)
            // Seek cleanly to the nearest keyframe at demux open rather than jumping mid-GOP after Playing
            if (initialSeekMs > 2_000L) {
                addOption(":start-time=${initialSeekMs / 1000L}")
            }
            // Keep all reference frames intact to avoid HEVC "Could not find ref with POC" errors
            addOption(":avcodec-skip-frame=0")
            addOption(":avcodec-skiploopfilter=1")
            addOption(":network-caching=3000")
        }
        handle.mediaPlayer.media = media
        media.release()
        handle.mediaPlayer.play()
    }

    LaunchedEffect(playbackSpeed, hasStartedPlaying) {
        if (hasStartedPlaying) {
            handle.setRate(playbackSpeed)
        }
    }

    LaunchedEffect(isMuted, hasStartedPlaying) {
        if (hasStartedPlaying) {
            handle.setMuted(isMuted)
        }
    }

    LaunchedEffect(resizeModeName, isSurfaceReady) {
        if (isSurfaceReady) {
            handle.setResizeScale(resizeModeName)
        }
    }

    if (isVideo) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    var hasAttached = false
                    fun tryAttachIfSized(view: VLCVideoLayout) {
                        if (!hasAttached && view.width > 0 && view.height > 0 && !handle.mediaPlayer.isReleased) {
                            hasAttached = true
                            attachedLayout = view
                            handle.mediaPlayer.attachViews(view, null, true, false)
                            handle.setResizeScale(resizeModeName)
                            isSurfaceReady = true
                        }
                    }
                    val listener = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                        if (right - left > 0 && bottom - top > 0) {
                            tryAttachIfSized(this)
                        }
                    }
                    layoutListener = listener
                    addOnLayoutChangeListener(listener)
                    post { tryAttachIfSized(this) }
                }
            },
            modifier = modifier
        )
    }
}
