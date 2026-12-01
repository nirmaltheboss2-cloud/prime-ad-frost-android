package com.primeadfrost.app

import android.content.Context
import android.media.AudioManager

class AudioMuteController(context: Context) {
    private val audioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var mutedByUs = false
    private var savedVolume = -1

    fun setMuted(shouldMute: Boolean) {
        if (shouldMute) {
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (!mutedByUs) {
                savedVolume = currentVol
                mutedByUs = true
            }
            if (currentVol > 0) {
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                } catch (_: Exception) {
                }
            }
        } else {
            if (!mutedByUs) return
            mutedByUs = false
            if (savedVolume > 0) {
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
                } catch (_: Exception) {
                }
            }
            savedVolume = -1
        }
    }

    fun release() {
        setMuted(false)
    }
}
