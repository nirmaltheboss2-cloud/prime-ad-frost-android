package com.primeadfrost.app

import android.content.Context
import android.media.AudioManager

class AudioMuteController(context: Context) {
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var mutedByUs = false
    private var wasAlreadyMuted = false
    private var savedVolume = -1

    fun setMuted(shouldMute: Boolean) {
        if (shouldMute) {
            if (!mutedByUs) {
                wasAlreadyMuted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
                savedVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                mutedByUs = true
            }
            if (!audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
                try {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        0
                    )
                } catch (_: Exception) {
                }
            }
        } else {
            if (!mutedByUs) return
            mutedByUs = false
            if (!wasAlreadyMuted) {
                try {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        0
                    )
                } catch (_: Exception) {
                }
                if (savedVolume > 0 && audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                    try {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
                    } catch (_: Exception) {
                    }
                }
            }
            savedVolume = -1
        }
    }

    fun forceReapplyMute() {
        if (!mutedByUs) return
        if (!audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
            try {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    0
                )
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        setMuted(false)
    }
}
