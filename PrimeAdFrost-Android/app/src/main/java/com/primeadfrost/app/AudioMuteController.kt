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
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    0
                )
            }
            if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            }
        } else {
            if (!mutedByUs) return
            mutedByUs = false
            if (!wasAlreadyMuted) {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_UNMUTE,
                    0
                )
                if (savedVolume > 0) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedVolume, 0)
                }
            }
            savedVolume = -1
        }
    }

    fun release() {
        setMuted(false)
    }
}
