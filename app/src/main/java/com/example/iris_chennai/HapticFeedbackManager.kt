package com.example.iris_chennai

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * 📳 HAPTIC FEEDBACK MANAGER - Uses shared IrisTypes
 */
class HapticFeedbackManager(context: Context) {
    
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vibratorManager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    
    // Vibration patterns
    private val patternStaticClose = longArrayOf(0, 100, 80, 100, 80, 100)
    private val patternMovingFast = longArrayOf(0, 40, 40, 40, 40, 40, 40, 40, 40, 40)
    private val patternApproaching = longArrayOf(0, 50, 100, 80, 80, 100, 60, 120)
    private val patternDangerWarning = longArrayOf(0, 200, 100, 200)
    private val patternDangerCritical = longArrayOf(0, 100, 50, 100, 50, 100, 50, 100, 50, 100)
    private val patternCollisionImminent = longArrayOf(0, 150, 50, 150, 100, 300, 50, 300)
    private val patternTurnLeft = longArrayOf(0, 150, 100, 100, 100, 50)
    private val patternTurnRight = longArrayOf(0, 50, 100, 100, 100, 150)
    private val patternStop = longArrayOf(0, 500)
    private val patternClear = longArrayOf(0, 30)
    
    private val amplitudeLow = 80
    private val amplitudeMedium = 150
    private val amplitudeHigh = 220
    private val amplitudeMax = 255
    
    /**
     * Vibrate based on danger level - uses shared DangerLevel enum
     */
    fun vibrateForDangerLevel(
        dangerLevel: DangerLevel,
        isMoving: Boolean = false,
        distance: Float = 0.5f
    ) {
        val pattern = when (dangerLevel) {
            DangerLevel.CRITICAL -> patternCollisionImminent
            DangerLevel.HIGH -> if (isMoving) patternApproaching else patternDangerWarning
            DangerLevel.MEDIUM -> if (isMoving) patternMovingFast else patternStaticClose
            DangerLevel.LOW -> patternDangerWarning
            DangerLevel.CLEAR -> patternClear
        }
        
        val amplitude = when (dangerLevel) {
            DangerLevel.CRITICAL -> amplitudeMax
            DangerLevel.HIGH -> amplitudeHigh
            DangerLevel.MEDIUM -> amplitudeMedium
            DangerLevel.LOW -> amplitudeLow
            DangerLevel.CLEAR -> amplitudeLow
        }
        
        val adjustedAmplitude = (amplitude * (1.2f - distance * 0.4f)).toInt().coerceIn(1, 255)
        vibrate(pattern, adjustedAmplitude)
    }
    
    /**
     * Vibrate for direction - uses shared Direction enum
     */
    fun vibrateDirection(direction: Direction) {
        val pattern = when (direction) {
            Direction.LEFT -> patternTurnLeft
            Direction.RIGHT -> patternTurnRight
            Direction.CENTER -> patternStop
            Direction.BEHIND -> patternDangerWarning
        }
        vibrate(pattern, amplitudeMedium)
    }
    
    /**
     * Vibrate for hazard alert - uses shared HazardAlert
     */
    fun vibrateForAlert(alert: HazardAlert) {
        val isMoving = alert.objectType.lowercase() in listOf(
            "car", "truck", "bus", "bike", "motorcycle", "bicycle", "person", "dog"
        )
        vibrateForDangerLevel(alert.dangerLevel, isMoving, alert.distance)
    }
    
    fun vibrateStop() {
        vibrate(patternStop, amplitudeMax)
    }
    
    fun vibrateClear() {
        vibrate(patternClear, amplitudeLow)
    }
    
    private fun vibrate(pattern: LongArray, amplitude: Int) {
        if (!vibrator.hasVibrator()) return
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amplitudes = IntArray(pattern.size) { i ->
                    if (i % 2 == 0) 0 else amplitude
                }
                val effect = VibrationEffect.createWaveform(pattern, amplitudes, -1)
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        } catch (e: Exception) {
            // Vibration not available
        }
    }
    
    fun cancel() {
        vibrator.cancel()
    }
}
