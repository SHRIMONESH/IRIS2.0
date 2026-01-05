package com.example.iris_chennai

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*

/**
 * 🧠 BRAIN 2 CONTROLLER - Uses shared IrisTypes
 * GROQ API ONLY - NO GEMINI/OPENROUTER
 */
class Brain2Controller(private val context: Context) {
    
    companion object {
        private const val TAG = "IRIS_Brain2"
    }
    
    val languageManager = LanguageManager(context)
    
    private val groqClient = GroqApiClient()
    private val tts = ElevenLabsTTS(context)
    private val hapticManager = HapticFeedbackManager(context)
    private val spatialAudio: SpatialAudioManager
    private val fallbackSystem = FallbackAlertSystem()
    private val alertManager: AlertManager
    private val hazardAnalyzer: HazardAnalyzer
    
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isRunning = false
    
    var onLanguageChanged: ((String) -> Unit)? = null
    var onAlertGenerated: ((String) -> Unit)? = null
    
    init {
        spatialAudio = SpatialAudioManager(context, tts, languageManager)
        alertManager = AlertManager(tts, hapticManager, languageManager)
        hazardAnalyzer = HazardAnalyzer(groqClient, alertManager, fallbackSystem, languageManager)
        
        Log.i(TAG, "Brain 2 initialized - GROQ API ONLY")
    }
    
    /**
     * Start Brain 2 system
     */
    fun start() {
        if (isRunning) return
        isRunning = true
        
        // Announce ready
        val welcomeMsg = languageManager.getString("welcome")
        tts.speak(welcomeMsg, languageManager.currentLanguage)
        hapticManager.vibrateClear()
        
        Log.i(TAG, "Brain 2 started")
    }
    
    /**
     * Stop Brain 2 system
     */
    fun stop() {
        isRunning = false
        Log.i(TAG, "Brain 2 stopped")
    }
    
    /**
     * Process YOLO detections using shared YoloDetection type
     */
    fun processDetections(detections: List<YoloDetection>) {
        if (!isRunning) return
        hazardAnalyzer.processDetections(detections)
    }
    
    /**
     * Toggle language between Tamil and English
     */
    fun toggleLanguage(): String {
        val newLang = languageManager.toggle()
        val announcement = languageManager.getString("language_changed")
        tts.speak(announcement, newLang)
        onLanguageChanged?.invoke(newLang)
        
        Log.i(TAG, "Language changed to: $newLang")
        return newLang
    }
    
    /**
     * Process user voice/text query
     */
    fun processUserQuery(query: String, callback: (String) -> Unit) {
        scope.launch {
            val response = groqClient.processUserQuery(query, null)
            tts.speak(response, languageManager.currentLanguage)
            callback(response)
        }
    }
    
    /**
     * Speak immediate message
     */
    fun speak(message: String, priority: Int = 0) {
        tts.speak(message, languageManager.currentLanguage, priority)
    }
    
    /**
     * Speak emergency alert
     */
    fun speakEmergency(message: String) {
        hapticManager.vibrateStop()
        tts.speakEmergency(message, languageManager.currentLanguage)
    }
    
    /**
     * Clean up resources
     */
    fun shutdown() {
        stop()
        scope.cancel()
        tts.shutdown()
        spatialAudio.shutdown()
        groqClient.shutdown()
        hapticManager.cancel()
        hazardAnalyzer.shutdown()
        alertManager.shutdown()
        Log.i(TAG, "Brain 2 shutdown complete")
    }
}
