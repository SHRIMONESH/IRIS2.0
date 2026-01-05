package com.example.iris_chennai

import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 🚨 ALERT MANAGER - Uses shared IrisTypes
 */
class AlertManager(
    private val tts: ElevenLabsTTS,
    private val hapticManager: HapticFeedbackManager,
    private val languageManager: LanguageManager
) {
    
    companion object {
        private const val TAG = "IRIS_Alert"
        
        const val PRIORITY_IMMEDIATE_DANGER = 100
        const val PRIORITY_NEARBY_HAZARD = 70
        const val PRIORITY_VOICE_RESPONSE = 50
        const val PRIORITY_GENERAL = 20
        
        private const val IMMEDIATE_COOLDOWN = 500L
        private const val HAZARD_COOLDOWN = 1200L
        private const val GENERAL_COOLDOWN = 2000L
    }
    
    data class QueuedAlert(
        val alert: HazardAlert,
        val priority: Int,
        val hapticPattern: HapticPattern = HapticPattern.NONE
    )
    
    private val alertQueue = ConcurrentLinkedQueue<QueuedAlert>()
    private val isProcessing = AtomicBoolean(false)
    private val lastAlertTimes = mutableMapOf<String, Long>()
    private val lastAlertTime = AtomicLong(0)
    
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    /**
     * Send alert using shared HazardAlert type
     */
    fun sendAlert(alert: HazardAlert) {
        val priority = when (alert.dangerLevel) {
            DangerLevel.CRITICAL -> PRIORITY_IMMEDIATE_DANGER
            DangerLevel.HIGH -> PRIORITY_NEARBY_HAZARD + 20
            DangerLevel.MEDIUM -> PRIORITY_NEARBY_HAZARD
            DangerLevel.LOW -> PRIORITY_GENERAL + 10
            DangerLevel.CLEAR -> PRIORITY_GENERAL
        }
        
        val now = System.currentTimeMillis()
        
        val cooldown = when {
            priority >= PRIORITY_IMMEDIATE_DANGER -> IMMEDIATE_COOLDOWN
            priority >= PRIORITY_NEARBY_HAZARD -> HAZARD_COOLDOWN
            else -> GENERAL_COOLDOWN
        }
        
        val alertKey = "${alert.message}_${priority}"
        val lastTime = lastAlertTimes[alertKey] ?: 0
        
        if (now - lastTime < cooldown && priority < PRIORITY_IMMEDIATE_DANGER) {
            Log.d(TAG, "Alert cooldown: ${alert.message}")
            return
        }
        
        lastAlertTimes[alertKey] = now
        
        if (priority >= PRIORITY_IMMEDIATE_DANGER) {
            processImmediateDanger(alert)
            return
        }
        
        val hapticPattern = when (alert.dangerLevel) {
            DangerLevel.CRITICAL -> HapticPattern.DANGER_CRITICAL
            DangerLevel.HIGH -> HapticPattern.DANGER_HIGH
            DangerLevel.MEDIUM -> HapticPattern.DANGER_MEDIUM
            DangerLevel.LOW -> HapticPattern.DANGER_LOW
            DangerLevel.CLEAR -> HapticPattern.NONE
        }
        
        alertQueue.add(QueuedAlert(alert, priority, hapticPattern))
        processQueue()
    }
    
    private fun processImmediateDanger(alert: HazardAlert) {
        Log.w(TAG, "⚠️ IMMEDIATE DANGER: ${alert.message}")
        
        tts.stopAll()
        hapticManager.vibrateForDangerLevel(DangerLevel.CRITICAL, isMoving = true, distance = 0.1f)
        
        val spokenMessage = if (languageManager.isTamil && alert.messageTamil != null) {
            alert.messageTamil
        } else {
            alert.message
        }
        
        tts.speakEmergency(spokenMessage, languageManager.currentLanguage)
        lastAlertTime.set(System.currentTimeMillis())
    }
    
    private fun processQueue() {
        if (isProcessing.getAndSet(true)) return
        
        scope.launch {
            try {
                while (alertQueue.isNotEmpty()) {
                    val queuedAlert = alertQueue.maxByOrNull { it.priority } ?: break
                    alertQueue.remove(queuedAlert)
                    
                    if (System.currentTimeMillis() - queuedAlert.alert.timestamp > 3000) {
                        continue
                    }
                    
                    processAlert(queuedAlert)
                    delay(100)
                }
            } finally {
                isProcessing.set(false)
            }
        }
    }
    
    private fun processAlert(queuedAlert: QueuedAlert) {
        val alert = queuedAlert.alert
        
        // Haptic feedback
        when (queuedAlert.hapticPattern) {
            HapticPattern.DANGER_CRITICAL -> hapticManager.vibrateForDangerLevel(DangerLevel.CRITICAL)
            HapticPattern.DANGER_HIGH -> hapticManager.vibrateForDangerLevel(DangerLevel.HIGH)
            HapticPattern.DANGER_MEDIUM -> hapticManager.vibrateForDangerLevel(DangerLevel.MEDIUM)
            HapticPattern.DANGER_LOW -> hapticManager.vibrateForDangerLevel(DangerLevel.LOW)
            HapticPattern.NAVIGATION -> hapticManager.vibrateDirection(alert.direction)
            HapticPattern.CONFIRMATION -> hapticManager.vibrateClear()
            HapticPattern.NONE -> { }
        }
        
        val ttsPriority = when {
            queuedAlert.priority >= PRIORITY_IMMEDIATE_DANGER -> ElevenLabsTTS.PRIORITY_EMERGENCY
            queuedAlert.priority >= PRIORITY_NEARBY_HAZARD -> ElevenLabsTTS.PRIORITY_HIGH
            else -> ElevenLabsTTS.PRIORITY_NORMAL
        }
        
        val spokenMessage = if (languageManager.isTamil && alert.messageTamil != null) {
            alert.messageTamil
        } else {
            alert.message
        }
        
        tts.speak(spokenMessage, languageManager.currentLanguage, ttsPriority)
        Log.d(TAG, "Alert processed: ${alert.message} (priority=${queuedAlert.priority})")
    }
    
    /**
     * Create hazard alert with Tamil translation
     */
    fun createHazardAlert(
        message: String,
        dangerLevel: DangerLevel,
        direction: Direction,
        objectType: String,
        distance: Float = 0.5f
    ): HazardAlert {
        val tamilMessage = translateToTamil(message, objectType, direction)
        
        return HazardAlert(
            message = message,
            messageTamil = tamilMessage,
            dangerLevel = dangerLevel,
            direction = direction,
            distance = distance,
            objectType = objectType
        )
    }
    
    private fun translateToTamil(
        message: String,
        objectType: String,
        direction: Direction
    ): String {
        val objectTA = when (objectType.lowercase()) {
            "car" -> "கார்"
            "truck" -> "லாரி"
            "bus" -> "பேருந்து"
            "bike", "motorcycle" -> "பைக்"
            "person" -> "நபர்"
            "wall" -> "சுவர்"
            "pole" -> "கம்பம்"
            "stairs", "steps" -> "படிகள்"
            "obstacle" -> "தடை"
            else -> objectType
        }
        
        val directionTA = when (direction) {
            Direction.LEFT -> "இடது"
            Direction.RIGHT -> "வலது"
            Direction.CENTER -> "முன்"
            Direction.BEHIND -> "பின்"
        }
        
        val actionTA = when {
            message.startsWith("Stop", ignoreCase = true) -> "நில்."
            message.startsWith("Slow", ignoreCase = true) -> "மெதுவாக."
            message.startsWith("Move", ignoreCase = true) -> "நகரவும்."
            message.startsWith("Wait", ignoreCase = true) -> "காத்திருங்கள்."
            message.equals("SAFE", ignoreCase = true) -> "பாதுகாப்பு."
            else -> "எச்சரிக்கை."
        }
        
        return "$actionTA $objectTA $directionTA."
    }
    
    fun shutdown() {
        scope.cancel()
        alertQueue.clear()
    }
}
