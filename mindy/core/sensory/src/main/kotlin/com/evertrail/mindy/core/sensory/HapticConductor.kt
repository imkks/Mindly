package com.evertrail.mindy.core.sensory

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HapticConductor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile
    var isEnabled: Boolean = true

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun hit() {
        pulse(10L, 120)
    }

    fun brakeSuccess() {
        if (!isEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            val effect = VibrationEffect.createWaveform(longArrayOf(0L, 12L, 35L, 14L), intArrayOf(0, 140, 0, 110), -1)
            vib.vibrate(effect)
        }
    }

    fun ruleError() {
        pulse(42L, 190)
    }

    fun rhythmPulse() {
        pulse(8L, 75)
    }

    fun shiftCue() {
        pulse(20L, 150)
    }

    private fun pulse(durationMs: Long, amplitude: Int) {
        if (!isEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255))
            } else {
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vib.vibrate(effect)
        }
    }
}
