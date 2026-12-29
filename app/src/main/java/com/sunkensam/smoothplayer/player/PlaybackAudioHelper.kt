package com.sunkensam.smoothplayer.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat

/**
 * P1 + P2: Hardened AudioFocus management and MediaSessionCompat integration.
 * Uses applicationContext and guards every call so platform quirks can never
 * crash playback startup.
 */
class PlaybackAudioHelper(
    context: Context,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onSeekBy: (Double) -> Unit,
    private val onSeekTo: (Double) -> Unit,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
    private val onAudioFocusLost: () -> Unit,
    private val onAudioFocusDuck: (Boolean) -> Unit,
) {
    private val appContext = context.applicationContext
    private val audioManager = try {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (_: Throwable) {
        null
    }
    private var focusRequest: AudioFocusRequest? = null

    val mediaSession: MediaSessionCompat? = try {
        MediaSessionCompat(appContext, "SmoothPlayer").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = this@PlaybackAudioHelper.onPlay()
                override fun onPause() = this@PlaybackAudioHelper.onPause()
                override fun onSeekTo(pos: Long) = onSeekTo(pos / 1000.0)
                override fun onFastForward() = onSeekBy(10.0)
                override fun onRewind() = onSeekBy(-10.0)
                override fun onSkipToNext() = onNext()
                override fun onSkipToPrevious() = onPrevious()
            })
            isActive = true
        }
    } catch (_: Throwable) {
        null
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focus ->
        when (focus) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> onAudioFocusLost()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onAudioFocusDuck(true)
            AudioManager.AUDIOFOCUS_GAIN -> onAudioFocusDuck(false)
        }
    }

    fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return false
        return try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setOnAudioFocusChangeListener(focusListener, android.os.Handler(android.os.Looper.getMainLooper()))
                .build()
            focusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun abandonAudioFocus() {
        try {
            focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        } catch (_: Throwable) {}
        focusRequest = null
    }

    fun updateMetadata(title: String, subtitle: String, durationMs: Long) {
        try {
            mediaSession?.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
                    .build(),
            )
        } catch (_: Throwable) {}
    }

    fun updatePlaybackState(playing: Boolean, positionMs: Long, speed: Double) {
        try {
            val state = if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
            val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SEEK_TO or
                PlaybackStateCompat.ACTION_FAST_FORWARD or
                PlaybackStateCompat.ACTION_REWIND or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            mediaSession?.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(actions)
                    .setState(state, positionMs.coerceAtLeast(0L), speed.toFloat())
                    .build(),
            )
        } catch (_: Throwable) {}
    }

    fun release() {
        abandonAudioFocus()
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Throwable) {}
    }
}
