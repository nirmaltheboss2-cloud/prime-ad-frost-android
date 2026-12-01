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
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val currentMute = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)

            if (!mutedByUs) {
                wasAlreadyMuted = currentMute
                savedVolume = currentVol
                mutedByUs = true
                applyMuteCommands()
            } else if (currentVol > 0 || !currentMute) {
                applyMuteCommands()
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
                if (savedVolume > 0) {
                    try {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
                    } catch (_: Exception) {
                    }
                }
            }
            savedVolume = -1
        }
    }

    private fun applyMuteCommands() {
        try {
            if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            }
        } catch (_: Exception) {
        }
        try {
            if (!audioManager.isStreamMute(AudioManager.STREAM_MUSIC)) {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    0
                )
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        setMuted(false)
    }
}
