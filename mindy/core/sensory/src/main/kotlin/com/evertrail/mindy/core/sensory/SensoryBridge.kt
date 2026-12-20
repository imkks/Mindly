package com.evertrail.mindy.core.sensory

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SensoryBridge @Inject constructor(
    val haptics: HapticConductor,
    val audio: LowLatencyAudioEngine,
    val calibrator: LatencyCalibrator,
) {
    fun onHit() {
        haptics.hit()
        audio.playHit()
    }

    fun onError() {
        haptics.ruleError()
        audio.playError()
    }

    fun onBrakeCue() {
        haptics.brakeSuccess()
        audio.playBrake()
    }

    fun onRuleShift() {
        haptics.shiftCue()
        audio.playShift()
    }

    fun onTone(index: Int) {
        haptics.rhythmPulse()
        audio.playTone(index)
    }
}
