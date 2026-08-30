package com.kyanro.sim_speed_viewer.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.kyanro.sim_speed_viewer.R

/** Plays the optional in-app BGM without tying it to the monitoring service. */
internal class AppBgmPlayer(context: Context) {
    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val audioManager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = MediaPlayer.create(
        context,
        R.raw.nyaa_nyaa_nyaa,
        audioAttributes,
        AudioManager.AUDIO_SESSION_ID_GENERATE
    )?.apply {
        isLooping = true
        setVolume(BGM_VOLUME, BGM_VOLUME)
        setOnErrorListener { _, _, _ ->
            handlePermanentStop()
            true
        }
    }

    private var hostActive = false
    private var playRequested = false
    private var focusRequestActive = false
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var released = false

    var onPermanentlyStopped: (() -> Unit)? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                val shouldResume = resumeOnFocusGain || playRequested
                resumeOnFocusGain = false
                if (shouldResume && playRequested && hostActive && !startPlayer()) {
                    handlePermanentStop()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                focusRequestActive = false
                hasAudioFocus = false
                resumeOnFocusGain = false
                pausePlayer()
                if (playRequested) {
                    playRequested = false
                    onPermanentlyStopped?.invoke()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasAudioFocus = false
                resumeOnFocusGain = playRequested
                pausePlayer()
            }
        }
    }

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(audioAttributes)
        .setAcceptsDelayedFocusGain(true)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
        .build()

    fun setHostActive(active: Boolean) {
        if (released || hostActive == active) return
        hostActive = active
        if (active && playRequested) {
            if (!requestFocusAndPlay()) handlePermanentStop()
        } else if (!active) {
            resumeOnFocusGain = false
            pausePlayer()
            abandonAudioFocus()
        }
    }

    fun play(): Boolean {
        if (released || mediaPlayer == null) return false
        playRequested = true
        if (!hostActive) return true
        return requestFocusAndPlay().also { success ->
            if (!success) playRequested = false
        }
    }

    fun stop() {
        playRequested = false
        resumeOnFocusGain = false
        pausePlayer()
        abandonAudioFocus()
    }

    fun release() {
        if (released) return
        released = true
        playRequested = false
        onPermanentlyStopped = null
        abandonAudioFocus()
        mediaPlayer?.release()
        mediaPlayer = null
    }

    private fun requestFocusAndPlay(): Boolean {
        if (focusRequestActive) {
            return if (hasAudioFocus) {
                startPlayer()
            } else {
                resumeOnFocusGain = true
                true
            }
        }

        return when (audioManager.requestAudioFocus(focusRequest)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                focusRequestActive = true
                hasAudioFocus = true
                resumeOnFocusGain = false
                startPlayer()
            }

            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                focusRequestActive = true
                hasAudioFocus = false
                resumeOnFocusGain = true
                true
            }

            else -> false
        }
    }

    private fun startPlayer(): Boolean {
        if (!playRequested || !hostActive || !hasAudioFocus) return true
        return try {
            mediaPlayer?.let { player ->
                player.setVolume(BGM_VOLUME, BGM_VOLUME)
                if (!player.isPlaying) player.start()
                true
            } ?: false
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun pausePlayer() {
        try {
            mediaPlayer?.takeIf { it.isPlaying }?.pause()
        } catch (_: IllegalStateException) {
            handlePermanentStop()
        }
    }

    private fun abandonAudioFocus() {
        if (focusRequestActive) {
            audioManager.abandonAudioFocusRequest(focusRequest)
        }
        focusRequestActive = false
        hasAudioFocus = false
    }

    private fun handlePermanentStop() {
        val shouldNotify = playRequested
        playRequested = false
        resumeOnFocusGain = false
        abandonAudioFocus()
        if (shouldNotify) onPermanentlyStopped?.invoke()
    }

    private companion object {
        const val BGM_VOLUME = 0.25f
    }
}
