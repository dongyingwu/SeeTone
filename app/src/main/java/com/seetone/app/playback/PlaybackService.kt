package com.seetone.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.seetone.app.MainActivity
import com.seetone.app.data.SmbClientManager
import com.seetone.app.model.SleepTimerOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground MediaSessionService powering:
 * - Background playback with wake lock & network wake lock (for SMB/Drive)
 * - Gapless playback via ExoPlayer queue
 * - FFmpeg audio decoder extension (ALAC, FLAC, APE, WMA, Opus, AC3, DTS, etc.)
 * - Audio-only decoding for video files (video renderers completely disabled)
 * - Per-folder playback position persistence every 3s and on pause/track change/stop
 * - Reliable background sleep timer (countdown or end-of-current-track)
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepJob: Job? = null
    private var persistJob: Job? = null
    private var activeSleepOption: SleepTimerOption = SleepTimerOption.OFF
    private var endOfTrackArmed: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startPeriodicPersistence()
            } else {
                stopPeriodicPersistence()
                saveCurrentMemory()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (endOfTrackArmed &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                triggerSleepStop()
                return
            }
            PlaybackCoordinator.publishEmbeddedTitle(null)
            extractAndPublishEmbeddedTitle(player.currentTracks, player.mediaMetadata)
            saveCurrentMemory()
        }

        override fun onTracksChanged(tracks: Tracks) {
            extractAndPublishEmbeddedTitle(tracks, player.mediaMetadata)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            extractAndPublishEmbeddedTitle(player.currentTracks, mediaMetadata)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && endOfTrackArmed) {
                triggerSleepStop()
                return
            }
            if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                saveCurrentMemory()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                saveCurrentMemory()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        // Audio-only RenderersFactory with FFmpeg extension preferred so ALAC and exotic formats
        // decode reliably across all Android phones, and zero CPU is wasted on video frames.
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildVideoRenderers(
                context: android.content.Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: Handler,
                eventListener: VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: ArrayList<Renderer>
            ) {
                // Intentionally empty: play soundtrack only when given video files.
            }
        }.apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            setEnableDecoderFallback(true)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(RoutingDataSource.Factory(this))

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // Explicitly disable video track selection as well.
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        player.addListener(playerListener)

        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .build()

        val ffmpegReady = runCatching { FfmpegLibrary.isAvailable() }.getOrDefault(false)
        PlaybackCoordinator.registerServiceHooks(
            ffmpegReady = ffmpegReady,
            onSetSleepTimer = ::applySleepTimer
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    private fun applySleepTimer(option: SleepTimerOption) {
        sleepJob?.cancel()
        sleepJob = null
        activeSleepOption = option
        endOfTrackArmed = false

        when (option) {
            SleepTimerOption.OFF -> {
                PlaybackCoordinator.publishSleepTimer(SleepTimerOption.OFF, 0L)
            }
            SleepTimerOption.END_OF_TRACK -> {
                endOfTrackArmed = true
                PlaybackCoordinator.publishSleepTimer(SleepTimerOption.END_OF_TRACK, 0L)
            }
            else -> {
                val mins = option.minutes ?: return
                var remainingSec = mins * 60L
                PlaybackCoordinator.publishSleepTimer(option, remainingSec)
                sleepJob = serviceScope.launch {
                    while (remainingSec > 0L) {
                        delay(1_000L)
                        remainingSec--
                        PlaybackCoordinator.publishSleepTimer(option, remainingSec)
                    }
                    triggerSleepStop()
                }
            }
        }
    }

    private fun triggerSleepStop() {
        sleepJob?.cancel()
        sleepJob = null
        activeSleepOption = SleepTimerOption.OFF
        endOfTrackArmed = false
        saveCurrentMemory()
        player.pause()
        PlaybackCoordinator.publishSleepTimerFired()
    }

    private fun extractAndPublishEmbeddedTitle(tracks: Tracks, mediaMetadata: MediaMetadata) {
        // 1. Inspect raw container/file format tags directly (ID3v2 TIT2, FLAC/OGG Vorbis TITLE, MP4/ALAC ©nam, etc.)
        val tagBuilder = MediaMetadata.Builder()
        var foundInTracks = false
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO && !group.isSelected) continue
            for (i in 0 until group.length) {
                val meta = group.getTrackFormat(i).metadata ?: continue
                for (j in 0 until meta.length()) {
                    meta.get(j).populateMediaMetadata(tagBuilder)
                }
                val parsed = tagBuilder.build().title?.toString()?.trim()
                if (!parsed.isNullOrEmpty()) {
                    PlaybackCoordinator.publishEmbeddedTitle(parsed)
                    foundInTracks = true
                    break
                }
            }
            if (foundInTracks) break
        }
        if (foundInTracks) return

        // 2. Fallback to player.mediaMetadata.title (covers ICY radio metadata & late-arriving tags)
        val fallback = mediaMetadata.title?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        if (fallback != null) {
            PlaybackCoordinator.publishEmbeddedTitle(fallback)
        }
    }

    private fun startPeriodicPersistence() {
        if (persistJob?.isActive == true) return
        persistJob = serviceScope.launch {
            while (true) {
                delay(3_000L)
                saveCurrentMemory()
            }
        }
    }

    private fun stopPeriodicPersistence() {
        persistJob?.cancel()
        persistJob = null
    }

    private fun saveCurrentMemory() {
        val folderId = PlaybackCoordinator.activeFolderId.value ?: return
        val item = player.currentMediaItem ?: return
        val trackKey = item.mediaId
        if (trackKey.isBlank()) return
        val trackName = item.mediaMetadata.displayTitle?.toString()
            ?: item.mediaMetadata.title?.toString()
            ?: trackKey
        val isLive = item.mediaMetadata.extras?.getBoolean("is_live", false) == true
        val posMs = if (isLive) 0L else player.currentPosition.coerceAtLeast(0L)
        val durationMs = player.duration
        val savedPos = if (!isLive && durationMs > 0 && player.playbackState == Player.STATE_ENDED) 0L else posMs
        PlaybackCoordinator.persistMemory(
            context = applicationContext,
            folderId = folderId,
            trackKey = trackKey,
            trackName = trackName,
            positionMs = savedPos
        )
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Minimize / Home / screen-off does NOT call onTaskRemoved, so background playback keeps going.
        // Swiping the app away from Recents calls onTaskRemoved: save position, stop audio, clear notification.
        saveCurrentMemory()
        stopPeriodicPersistence()
        sleepJob?.cancel()
        sleepJob = null
        activeSleepOption = SleepTimerOption.OFF
        endOfTrackArmed = false
        player.pause()
        PlaybackCoordinator.publishEmbeddedTitle(null)
        PlaybackCoordinator.setSessionContext(
            null,
            false,
            com.seetone.app.model.RepeatModeOption.ALL,
            emptyList()
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        saveCurrentMemory()
        stopPeriodicPersistence()
        sleepJob?.cancel()
        PlaybackCoordinator.unregisterServiceHooks()
        player.removeListener(playerListener)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        serviceScope.cancel()
        SmbClientManager.closeAll()
        super.onDestroy()
    }
}
