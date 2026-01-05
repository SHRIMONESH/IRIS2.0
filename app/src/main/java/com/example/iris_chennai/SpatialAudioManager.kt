package com.example.iris_chennai

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.*

/**
 * 🎧 SPATIAL AUDIO MANAGER - Uses shared IrisTypes
 */
class SpatialAudioManager(
    private val context: Context,
    private val tts: ElevenLabsTTS,
    private val languageManager: LanguageManager
) {
    
    private var soundPool: SoundPool? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var lastAlertTime = 0L
    private val minAlertInterval = 800L
    
    init {
        initializeSoundPool()
    }
    
    private fun initializeSoundPool() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(audioAttributes)
            .build()
    }
    
    /**
     * Play alert - uses shared HazardAlert type
     */
    fun playAlert(alert: HazardAlert) {
        val now = System.currentTimeMillis()
        
        if (alert.dangerLevel != DangerLevel.CRITICAL &&
            now - lastAlertTime < minAlertInterval) {
            return
        }
        lastAlertTime = now
        
        val priority = when (alert.dangerLevel) {
            DangerLevel.CRITICAL -> ElevenLabsTTS.PRIORITY_EMERGENCY
            DangerLevel.HIGH -> ElevenLabsTTS.PRIORITY_HIGH
            else -> ElevenLabsTTS.PRIORITY_NORMAL
        }
        
        val directionalMessage = buildDirectionalMessage(alert)
        tts.speak(directionalMessage, languageManager.currentLanguage, priority)
    }
    
    private fun buildDirectionalMessage(alert: HazardAlert): String {
        val direction = when (alert.direction) {
            Direction.LEFT -> if (languageManager.isTamil) "இடது" else "Left"
            Direction.RIGHT -> if (languageManager.isTamil) "வலது" else "Right"
            Direction.CENTER -> if (languageManager.isTamil) "முன்" else "Ahead"
            Direction.BEHIND -> if (languageManager.isTamil) "பின்" else "Behind"
        }
        
        val message = if (languageManager.isTamil && alert.messageTamil != null) {
            alert.messageTamil
        } else {
            alert.message
        }
        
        return if (languageManager.isTamil) {
            "$message $direction"
        } else {
            "$direction: $message"
        }
    }
    
    fun speakImmediate(message: String, direction: Direction? = null) {
        val prefix = direction?.let {
            when (it) {
                Direction.LEFT -> if (languageManager.isTamil) "இடது: " else "Left: "
                Direction.RIGHT -> if (languageManager.isTamil) "வலது: " else "Right: "
                Direction.CENTER -> if (languageManager.isTamil) "முன்: " else "Ahead: "
                Direction.BEHIND -> if (languageManager.isTamil) "பின்: " else "Behind: "
            }
        } ?: ""
        
        tts.speakHighPriority(prefix + message, languageManager.currentLanguage)
    }
    
    fun speakEmergency(message: String) {
        tts.speakEmergency(message, languageManager.currentLanguage)
    }
    
    fun shutdown() {
        scope.cancel()
        soundPool?.release()
        soundPool = null
    }
}
