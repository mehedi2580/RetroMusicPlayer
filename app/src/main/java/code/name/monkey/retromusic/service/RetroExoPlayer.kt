package code.name.monkey.retromusic.service

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.showToast
import code.name.monkey.retromusic.extensions.uri
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.playback.Playback.PlaybackCallbacks
import code.name.monkey.retromusic.util.PreferenceUtil.playbackPitch
import code.name.monkey.retromusic.util.PreferenceUtil.playbackSpeed
import code.name.monkey.retromusic.util.logE

class RetroExoPlayer(context: Context) : AudioManagerPlayback(context), Player.Listener {
    // Fix provided by : Zak (github: @arrhenius975, mail: zakariatalukdar123@gmail.com)
    // Definition and fix: Fix USB-C/Bluetooth audio routing by setting attributes at init
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private var player: ExoPlayer = createPlayer()

    @OptIn(UnstableApi::class)
    private fun createPlayer(): ExoPlayer {
        // Extension renderers (FFmpeg) decode formats the platform
        // MediaCodec cannot, e.g. ALAC in .m4a files.
        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        return ExoPlayer.Builder(context, renderersFactory)
            // Player must only be accessed on the main thread; MusicService
            // calls into playback from Dispatchers.Default, so pin the
            // application looper and marshal every access (see runOnMain).
            .setLooper(Looper.getMainLooper())
            .setAudioAttributes(audioAttributes, false)
            .build()
    }
    override var callbacks: PlaybackCallbacks? = null

    // Uri of the next track preloaded as the second playlist item, if any.
    // Keeping it in the ExoPlayer playlist lets ExoPlayer prepare it ahead of
    // time, so track changes (auto or manual next) don't cold-start.
    private var nextUri: Uri? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    // Cached player state, updated on the main thread via Player.Listener.
    // Getters are called from background dispatchers (MusicService runs
    // playSongAt/notifyChange on Dispatchers.Default), where touching the
    // player throws "Player is accessed on the wrong thread".
    @Volatile private var cachedIsPlaying = false
    @Volatile private var cachedPlaybackState = Player.STATE_IDLE
    @Volatile private var cachedDuration = -1
    @Volatile private var cachedPosition = 0
    @Volatile private var cachedPositionAtMs = 0L
    @Volatile private var cachedAudioSessionId = 0

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    /** Refresh cached state; main thread only. */
    private fun syncCachedState() {
        cachedIsPlaying = player.isPlaying
        cachedPlaybackState = player.playbackState
        cachedDuration = if (player.duration == C.TIME_UNSET) -1 else player.duration.toInt()
        cachedPosition = player.currentPosition.toInt().coerceAtLeast(0)
        cachedPositionAtMs = SystemClock.elapsedRealtime()
        @OptIn(UnstableApi::class)
        cachedAudioSessionId = player.audioSessionId
    }

    /**
     * @return True if the player is ready to go, false otherwise
     */
    override var isInitialized = false
        private set

    init {
        runOnMain {
            player.setWakeMode(C.WAKE_MODE_LOCAL)
            player.addListener(this)
            syncCachedState()
        }
    }

    /**
     * @param song The song object you want to play
     * @return True if the `player` has been prepared and is ready to play, false otherwise
     */
    override fun setDataSource(
        song: Song,
        force: Boolean,
        completion: (success: Boolean) -> Unit,
    ) {
        isInitialized = false
        val mediaItem = MediaItem.fromUri(song.uri)
        try {
            mainHandler.post {
                cachedDuration = -1
                cachedPosition = 0
                cachedPositionAtMs = SystemClock.elapsedRealtime()
                val preloadedNext = nextUri == song.uri &&
                    player.mediaItemCount > 1 &&
                    player.currentMediaItemIndex == 0 &&
                    (player.playbackState == Player.STATE_READY ||
                        player.playbackState == Player.STATE_BUFFERING)
                if (preloadedNext) {
                    // Requested song is already prepared as the next playlist
                    // item: jump to it instead of cold-starting a new source.
                    nextUri = null
                    player.seekToNextMediaItem()
                    player.removeMediaItem(0)
                    player.setAudioAttributes(audioAttributes, false)
                    player.playbackParameters = PlaybackParameters(playbackSpeed, playbackPitch)
                    player.addListener(this)
                    if (player.playbackState == Player.STATE_READY) {
                        isInitialized = true
                        syncCachedState()
                        completion(true)
                    } else {
                        player.addListener(object : Player.Listener {
                            override fun onPlaybackStateChanged(state: Int) {
                                if (state == Player.STATE_READY) {
                                    player.removeListener(this)
                                    isInitialized = true
                                    completion(true)
                                }
                            }
                        })
                    }
                    return@post
                }
                nextUri = null
                player.setMediaItem(mediaItem)
                player.setAudioAttributes(audioAttributes, false)
                player.playbackParameters = PlaybackParameters(playbackSpeed, playbackPitch)

                player.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY) {
                            player.removeListener(this)
                            isInitialized = true
                            syncCachedState()
                            completion(true)
                        }
                    }
                })
                player.addListener(this)
                player.prepare()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            completion(false)
        }
    }

    /**
     * Set the MediaPlayer to start when this MediaPlayer finishes playback.
     *
     * @param path The path of the file, or the http/rtsp URL of the stream you want to play
     */
    override fun setNextDataSource(path: Uri?) {
        mainHandler.post {
            if (path == null) {
                nextUri = null
                val current = player.currentMediaItemIndex
                if (player.mediaItemCount > current + 1) {
                    player.removeMediaItems(current + 1, player.mediaItemCount)
                }
                return@post
            }
            // Nothing to preload onto if the player isn't prepared; the next
            // setDataSource call cold-starts and prepareNext runs again after.
            if (player.mediaItemCount == 0 ||
                player.playbackState == Player.STATE_IDLE ||
                player.playbackState == Player.STATE_ENDED
            ) {
                return@post
            }
            if (path == nextUri && player.mediaItemCount > 1) {
                return@post // already preloaded
            }
            // Drop items before the current one (left over from an auto
            // transition) and any stale next item, then preload the new next.
            val current = player.currentMediaItemIndex
            if (current > 0) {
                player.removeMediaItems(0, current)
            }
            if (player.mediaItemCount > 1) {
                player.removeMediaItems(1, player.mediaItemCount)
            }
            nextUri = path
            player.addMediaItem(MediaItem.fromUri(path))
        }
    }

    /**
     * Starts or resumes playback.
     */
    override fun start(): Boolean {
        super.start()
        runOnMain {
            try {
                player.play()
                syncCachedState()
            } catch (e: IllegalStateException) {
                e.printStackTrace()
            }
        }
        return true
    }

    /**
     * Resets the MediaPlayer to its uninitialized state.
     */
    override fun stop() {
        super.stop()
        nextUri = null
        isInitialized = false
        cachedIsPlaying = false
        cachedPlaybackState = Player.STATE_IDLE
        runOnMain {
            player.stop()
            syncCachedState()
        }
    }

    /**
     * Releases resources associated with this MediaPlayer object.
     */
    override fun release() {
        stop()
        runOnMain { player.release() }
    }

    /**
     * Pauses playback. Call start() to resume.
     */
    override fun pause(): Boolean {
        super.pause()
        // Freeze extrapolated position before pausing.
        cachedPosition = position()
        cachedPositionAtMs = SystemClock.elapsedRealtime()
        cachedIsPlaying = false
        runOnMain {
            try {
                player.pause()
                syncCachedState()
            } catch (e: IllegalStateException) {
                e.printStackTrace()
            }
        }
        return true
    }

    /**
     * Checks whether the MultiPlayer is playing.
     */
    override val isPlaying: Boolean
        get() = isInitialized && (cachedIsPlaying || cachedPlaybackState == Player.STATE_ENDED)

    /**
     * Gets the duration of the file.
     *
     * @return The duration in milliseconds
     */
    override fun duration(): Int {
        if (!isInitialized) return -1
        if (Looper.myLooper() == Looper.getMainLooper()) syncCachedState()
        return cachedDuration
    }

    /**
     * Gets the current playback position.
     *
     * @return The current position in milliseconds
     */
    override fun position(): Int {
        if (!isInitialized) return -1
        if (Looper.myLooper() == Looper.getMainLooper()) {
            syncCachedState()
            return cachedPosition
        }
        // Extrapolate from the last main-thread sync while playing.
        return if (cachedIsPlaying) {
            val elapsed = (SystemClock.elapsedRealtime() - cachedPositionAtMs).toInt()
            val pos = cachedPosition + elapsed
            if (cachedDuration > 0) pos.coerceAtMost(cachedDuration) else pos
        } else {
            cachedPosition
        }
    }

    /**
     * Gets the current playback position.
     *
     * @param whereto The offset in milliseconds from the start to seek to
     * @return The offset in milliseconds from the start to seek to
     */
    override fun seek(whereto: Int, force: Boolean): Int {
        cachedPosition = whereto
        cachedPositionAtMs = SystemClock.elapsedRealtime()
        runOnMain {
            try {
                player.seekTo(whereto.toLong())
                syncCachedState()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return whereto
    }

    override fun setVolume(vol: Float): Boolean {
        runOnMain {
            try {
                player.volume = vol
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return true
    }

    /**
     * Sets the audio session ID.
     *
     * @param sessionId The audio session ID
     */
    @OptIn(UnstableApi::class)
    override fun setAudioSessionId(sessionId: Int): Boolean {
        cachedAudioSessionId = sessionId
        runOnMain {
            try {
                player.audioSessionId = sessionId
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return true
    }

    /**
     * Returns the audio session ID.
     *
     * @return The current audio session ID.
     */
    override val audioSessionId: Int
        get() {
            if (Looper.myLooper() == Looper.getMainLooper()) syncCachedState()
            return cachedAudioSessionId
        }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        syncCachedState()
    }

    override fun onPlaybackStateChanged(state: Int) {
        syncCachedState()
        if (state == Player.STATE_ENDED) {
            callbacks?.onTrackEnded()
        } else {
            callbacks?.onPlayStateChanged()
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        logE(error)
        isInitialized = false
        nextUri = null
        cachedIsPlaying = false
        cachedPlaybackState = Player.STATE_IDLE
        player.release()
        player = createPlayer()
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        player.addListener(this)
        syncCachedState()
        context.showToast(R.string.unplayable_file)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        syncCachedState()
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            callbacks?.onTrackWentToNext()
            return
        }
    }

    override fun setCrossFadeDuration(duration: Int) {}

    override fun setPlaybackSpeedPitch(speed: Float, pitch: Float) {
        runOnMain {
            player.playbackParameters = PlaybackParameters(speed, pitch)
            syncCachedState()
        }
    }

    companion object {
        val TAG: String = RetroExoPlayer::class.java.simpleName
    }
}