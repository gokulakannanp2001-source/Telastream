package com.example.player

import android.net.Uri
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
        if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
    }

    fun play() {
        mediaPlayer.play()
    }

    fun pause() {
        mediaPlayer.pause()
    }

    fun seekTo(positionMs: Long) {
        val dur = mediaPlayer.length
        val target = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        mediaPlayer.time = target
    }

    fun setRate(speed: Float) {
        mediaPlayer.rate = speed
    }

    fun setMuted(muted: Boolean) {
        mediaPlayer.volume = if (muted) 0 else 100
    }

    fun setResizeScale(modeName: String) {
        mediaPlayer.videoScale = when (modeName) {
            "ZOOM" -> MediaPlayer.ScaleType.SURFACE_FILL
            "STRETCH" -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            else -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
        }
    }

    fun audioOptions(): List<UnifiedTrackOption> {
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

    fun isAudioDisabled(): Boolean = mediaPlayer.audioTrack == -1

    fun isSubtitlesDisabled(): Boolean = mediaPlayer.spuTrack == -1

    fun selectAudioTrack(id: Int) {
        mediaPlayer.audioTrack = id
    }

    fun selectSubtitleTrack(id: Int) {
        mediaPlayer.spuTrack = id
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
            "--network-caching=1500",
            "--file-caching=1000",
            "--no-drop-late-frames",
            "--no-skip-frames",
            "--avcodec-threads=0"
        )
        val libVlc = LibVLC(context, options)
        val player = MediaPlayer(libVlc)
        VlcPlayerHandle(libVlc, player)
    }

    var pendingInitialSeek by remember(sourceUri) { mutableStateOf(initialSeekMs > 2_000L) }
    var attachedLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }

    LaunchedEffect(handle) {
        onHandleReady(handle)
    }

    DisposableEffect(handle) {
        val mp = handle.mediaPlayer
        mp.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Opening -> {
                    onBufferingCb(true)
                }
                MediaPlayer.Event.Buffering -> {
                    onBufferingCb(event.buffering < 99.5f && !mp.isPlaying)
                }
                MediaPlayer.Event.Playing -> {
                    onPlayingCb(true)
                    onBufferingCb(false)
                    if (pendingInitialSeek && initialSeekMs > 2_000L) {
                        pendingInitialSeek = false
                        mp.time = initialSeekMs
                    }
                    mp.rate = playbackSpeed
                    mp.volume = if (isMuted) 0 else 100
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
            runCatching {
                mp.setEventListener(null)
                mp.stop()
                if (attachedLayout != null) {
                    mp.detachViews()
                }
                mp.release()
                handle.libVlc.release()
            }
        }
    }

    LaunchedEffect(sourceUri, handle) {
        onBufferingCb(true)
        val media = Media(handle.libVlc, sourceUri).apply {
            // Pure software decode prevents Android MediaCodec NO_EXCEEDS_CAPABILITIES on 10-bit HEVC
            setHWDecoderEnabled(false, false)
        }
        handle.mediaPlayer.media = media
        media.release()
        handle.mediaPlayer.rate = playbackSpeed
        handle.mediaPlayer.volume = if (isMuted) 0 else 100
        handle.mediaPlayer.play()
    }

    LaunchedEffect(playbackSpeed) {
        handle.setRate(playbackSpeed)
    }

    LaunchedEffect(isMuted) {
        handle.setMuted(isMuted)
    }

    LaunchedEffect(resizeModeName) {
        handle.setResizeScale(resizeModeName)
    }

    if (isVideo) {
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    attachedLayout = this
                    handle.mediaPlayer.attachViews(this, null, true, false)
                    handle.setResizeScale(resizeModeName)
                }
            },
            modifier = modifier
        )
    }
}
