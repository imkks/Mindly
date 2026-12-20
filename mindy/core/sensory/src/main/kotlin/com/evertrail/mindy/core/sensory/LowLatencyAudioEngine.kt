package com.evertrail.mindy.core.sensory

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LowLatencyAudioEngine @Inject constructor(
    @ApplicationContext context: Context,
) {
    @Volatile
    var isMuted: Boolean = false

    private val soundPool: SoundPool
    private val sfxHit: Int
    private val sfxError: Int
    private val sfxBrake: Int
    private val sfxShift: Int
    private val tones: IntArray

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        sfxHit = soundPool.load(context, R.raw.sfx_hit, 1)
        sfxError = soundPool.load(context, R.raw.sfx_error, 1)
        sfxBrake = soundPool.load(context, R.raw.sfx_brake, 1)
        sfxShift = soundPool.load(context, R.raw.sfx_shift, 1)
        tones = intArrayOf(
            soundPool.load(context, R.raw.tone_0, 1),
            soundPool.load(context, R.raw.tone_1, 1),
            soundPool.load(context, R.raw.tone_2, 1),
            soundPool.load(context, R.raw.tone_3, 1),
            soundPool.load(context, R.raw.tone_4, 1),
            soundPool.load(context, R.raw.tone_5, 1),
            soundPool.load(context, R.raw.tone_6, 1),
            soundPool.load(context, R.raw.tone_7, 1),
            soundPool.load(context, R.raw.tone_8, 1),
            soundPool.load(context, R.raw.tone_9, 1),
        )
    }

    fun playHit() = play(sfxHit, 0.85f)
    fun playError() = play(sfxError, 0.8f)
    fun playBrake() = play(sfxBrake, 0.9f)
    fun playShift() = play(sfxShift, 0.85f)

    fun playTone(index: Int) {
        val safeIdx = ((index % tones.size) + tones.size) % tones.size
        play(tones[safeIdx], 0.9f)
    }

    private fun play(soundId: Int, volume: Float) {
        if (isMuted || soundId == 0) return
        soundPool.play(soundId, volume, volume, 1, 0, 1f)
    }
}
