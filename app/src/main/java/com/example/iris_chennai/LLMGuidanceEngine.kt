package com.example.iris_chennai

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class DetectedObject(
    val label: String,
    val confidence: Float,
    val distance: Float,
    val horizontalPosition: String,
    val bbox: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as DetectedObject
        return label == other.label && confidence == other.confidence &&
                distance == other.distance && horizontalPosition == other.horizontalPosition
    }

    override fun hashCode(): Int {
        var result = label.hashCode()
        result = 31 * result + confidence.hashCode()
        result = 31 * result + distance.hashCode()
        result = 31 * result + horizontalPosition.hashCode()
        return result
    }
}

data class PrioritizedObject(
    val obj: DetectedObject,
    val priority: String,
    val urgencyLevel: Int
)

class LLMGuidance(
    private val context: Context,
    private val groqApiKey: String = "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",
    private val language: String = "ta"  // "ta" for Tamil, "en" for English
) {

    companion object {
        private const val TAG = "LLMGuidance"

        // Distance thresholds (meters)
        private const val CRITICAL_DISTANCE = 1.0f
        private const val WARNING_DISTANCE = 2.5f
        private const val AWARENESS_DISTANCE = 5.0f

        // Timing
        private const val MIN_TIME_BETWEEN_CRITICAL_ALERTS_MS = 3000L
        private const val MIN_TIME_BETWEEN_WARNINGS_MS = 5000L
        private const val MIN_TIME_BETWEEN_VIBRATIONS_MS = 3000L
        private const val NARRATION_INTERVAL_MS = 25_000L
        private const val MIN_TIME_BETWEEN_NARRATIONS_MS = 20_000L

        private const val SCENE_STABILITY_FRAMES = 4
        
        // ═════════════════════════════════════════════════════════
        // ✅ SHARED PREFERENCES KEY (Same as ObjectDetectorHelper)
        // ═════════════════════════════════════════════════════════
        private const val PREFS_NAME = "accessibility_prefs"
        private const val KEY_ENABLE_HAPTICS = "enable_haptics"
        private const val KEY_ENABLE_SPATIAL_AUDIO = "enable_spatial_audio"
    }

    // ═════════════════════════════════════════════════════════
    // ✅ SHARED SETTINGS (Synced with ObjectDetectorHelper)
    // ═════════════════════════════════════════════════════════
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    
    // Check haptics setting LIVE from SharedPreferences (not cached)
    private val isHapticsEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLE_HAPTICS, true)
    
    private val isSpatialAudioEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLE_SPATIAL_AUDIO, true)

    // TTS engine
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    // ML Kit Translator (English → Tamil)
    private var translator: Translator? = null
    private var isTranslatorReady = false

    // Vibrator
    private val vibrator: Vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    // State tracking
    @Volatile private var isSpeaking = false
    @Volatile private var lastCriticalAlertTime = 0L
    @Volatile private var lastWarningTime = 0L
    @Volatile private var lastVibrationTime = 0L
    @Volatile private var lastNarrationTime = 0L
    @Volatile private var lastNarrationCompletionTime = 0L
    private var lastAlertedObject: String? = null

    // Scene stability
    private val recentObjectCounts = mutableListOf<Int>()
    private var stableFrameCount = 0
    private var frameCount = 0L

    // HTTP client
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    init {
        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "🚀 LLMGuidance Initialization Starting...")
        Log.d(TAG, "   Language requested: $language")
        Log.d(TAG, "═══════════════════════════════════════════════════")

        initializeTTS()
        initializeMLKitTranslator()

        // Check status after 5 seconds
        scope.launch {
            delay(5000)
            checkTranslationStatus()
        }
    }

    /**
     * Initialize Android TTS with Tamil
     */
    private fun initializeTTS() {
        Log.d(TAG, "🔄 Initializing TTS...")

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val locale = if (language == "ta") {
                    Locale("ta", "IN")
                } else {
                    Locale.US
                }

                val result = tts?.setLanguage(locale)

                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "⚠️ Tamil TTS not fully supported. Using available voice.")
                } else {
                    Log.d(TAG, "✅ Tamil TTS ready! Locale: $locale")
                }

                tts?.setSpeechRate(0.9f)
                isTtsReady = true

                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isSpeaking = true
                        Log.d(TAG, "🎤 Speaking utterance: $utteranceId")
                    }

                    override fun onDone(utteranceId: String?) {
                        isSpeaking = false
                        if (utteranceId?.startsWith("narration") == true) {
                            lastNarrationCompletionTime = System.currentTimeMillis()
                        }
                        Log.d(TAG, "✅ Speech completed: $utteranceId")
                    }

                    override fun onError(utteranceId: String?) {
                        isSpeaking = false
                        Log.e(TAG, "❌ Speech error: $utteranceId")
                    }
                })
            } else {
                Log.e(TAG, "❌ TTS initialization failed with status: $status")
            }
        }
    }

    /**
     * Initialize ML Kit Translator (English → Tamil)
     */
    private fun initializeMLKitTranslator() {
        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "🔧 ML Kit Translator Initialization")
        Log.d(TAG, "   Target language: $language")
        Log.d(TAG, "═══════════════════════════════════════════════════")

        if (language != "ta") {
            Log.w(TAG, "⚠️ Language is NOT 'ta', it's '$language' - Translation DISABLED")
            isTranslatorReady = true
            return
        }

        Log.d(TAG, "✅ Tamil mode confirmed - Setting up translator...")

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()

        translator = Translation.getClient(options)
        Log.d(TAG, "✅ Translator client created")

        Log.d(TAG, "📥 Starting Tamil model download (30-60 seconds)...")
        Log.d(TAG, "   Size: ~30-40 MB")
        Log.d(TAG, "   Requires: Internet connection (once)")

        // Try with WiFi first
        val conditions = DownloadConditions.Builder()
            .requireWifi()
            .build()

        translator?.downloadModelIfNeeded(conditions)
            ?.addOnSuccessListener {
                isTranslatorReady = true
                Log.d(TAG, "═══════════════════════════════════════════════════")
                Log.d(TAG, "✅✅✅ TAMIL MODEL READY - TRANSLATION ENABLED ✅✅✅")
                Log.d(TAG, "═══════════════════════════════════════════════════")
            }
            ?.addOnFailureListener { exception ->
                Log.e(TAG, "❌ WiFi download failed: ${exception.message}")
                Log.d(TAG, "🔄 Retrying without WiFi requirement...")

                val fallbackConditions = DownloadConditions.Builder().build()
                translator?.downloadModelIfNeeded(fallbackConditions)
                    ?.addOnSuccessListener {
                        isTranslatorReady = true
                        Log.d(TAG, "═══════════════════════════════════════════════════")
                        Log.d(TAG, "✅✅✅ TAMIL MODEL READY (Mobile Data) ✅✅✅")
                        Log.d(TAG, "═══════════════════════════════════════════════════")
                    }
                    ?.addOnFailureListener { fallbackException ->
                        Log.e(TAG, "═══════════════════════════════════════════════════")
                        Log.e(TAG, "❌❌❌ CRITICAL ERROR: TAMIL MODEL DOWNLOAD FAILED ❌❌❌")
                        Log.e(TAG, "   Error: ${fallbackException.message}")
                        Log.e(TAG, "   Translation will NOT work - Using English only")
                        Log.e(TAG, "═══════════════════════════════════════════════════")
                    }
            }
    }

    /**
     * Main entry point
     */
    fun analyzeScene(
        detections: List<DetectedObject>,
        frameBitmap: Bitmap? = null
    ) {
        frameCount++
        val now = System.currentTimeMillis()

        updateSceneStability(detections.size)
        if (!isSceneStable()) return

        val critical = detections.filter { it.distance < CRITICAL_DISTANCE }
        val warning = detections.filter { it.distance >= CRITICAL_DISTANCE && it.distance < WARNING_DISTANCE }
        val awareness = detections.filter { it.distance >= WARNING_DISTANCE && it.distance < AWARENESS_DISTANCE }

        val primary = findPrimaryObstacle(critical, warning)

        if (primary != null || critical.isNotEmpty() || warning.isNotEmpty()) {
            Log.d(TAG, "🎯 Critical: ${critical.size} | Warning: ${warning.size} | Primary: ${primary?.obj?.label}")
        }

        // Priority 1: Critical danger
        if (primary != null && primary.obj.distance < CRITICAL_DISTANCE) {
            handleCriticalDanger(primary, now)
            return
        }

        // Priority 2: Warning
        if (primary != null && !isSpeaking) {
            handleWarning(primary, now)
            return
        }

        // Priority 3: Background narration
        if (!isSpeaking && frameBitmap != null) {
            val timeSinceNarration = now - lastNarrationTime
            val timeSinceCompleted = now - lastNarrationCompletionTime

            if (timeSinceNarration >= NARRATION_INTERVAL_MS &&
                timeSinceCompleted >= MIN_TIME_BETWEEN_NARRATIONS_MS) {
                handleNarration(detections, now)
            }
        }
    }

    private fun findPrimaryObstacle(
        critical: List<DetectedObject>,
        warning: List<DetectedObject>
    ): PrioritizedObject? {
        critical.firstOrNull { it.horizontalPosition == "center" }?.let {
            return PrioritizedObject(it, "CRITICAL_CENTER", 5)
        }
        critical.firstOrNull()?.let {
            return PrioritizedObject(it, "CRITICAL", 4)
        }
        warning.firstOrNull { it.horizontalPosition == "center" }?.let {
            return PrioritizedObject(it, "WARNING_CENTER", 3)
        }
        warning.firstOrNull()?.let {
            return PrioritizedObject(it, "WARNING", 2)
        }
        return null
    }

    /**
     * Critical danger handler
     */
    private fun handleCriticalDanger(primary: PrioritizedObject, now: Long) {
        val obj = primary.obj
        val objectKey = "${obj.label}_${obj.horizontalPosition}"

        val timeSinceAlert = now - lastCriticalAlertTime
        if (timeSinceAlert < MIN_TIME_BETWEEN_CRITICAL_ALERTS_MS &&
            lastAlertedObject == objectKey) {
            return
        }

        lastCriticalAlertTime = now
        lastAlertedObject = objectKey

        triggerCriticalVibration()

        if (!isSpeaking) {
            requestGuidanceAndSpeak(obj, "CRITICAL")
        }
    }

    /**
     * Warning handler
     */
    private fun handleWarning(primary: PrioritizedObject, now: Long) {
        val obj = primary.obj
        val objectKey = "${obj.label}_${obj.horizontalPosition}"

        val timeSinceWarning = now - lastWarningTime
        if (timeSinceWarning < MIN_TIME_BETWEEN_WARNINGS_MS &&
            lastAlertedObject == objectKey) {
            return
        }

        lastWarningTime = now
        lastAlertedObject = objectKey

        val timeSinceVibration = now - lastVibrationTime
        if (timeSinceVibration >= MIN_TIME_BETWEEN_VIBRATIONS_MS) {
            triggerWarningVibration(obj.horizontalPosition)
            lastVibrationTime = now
        }

        requestGuidanceAndSpeak(obj, "WARNING")
    }

    /**
     * Vibration patterns - ✅ NOW CHECKS HAPTICS SETTING
     */
    private fun triggerCriticalVibration() {
        // ✅ CHECK HAPTICS SETTING BEFORE VIBRATING
        if (!isHapticsEnabled) {
            Log.d(TAG, "🚫 Haptics disabled - skipping critical vibration")
            return
        }
        
        val effect = VibrationEffect.createOneShot(800, VibrationEffect.DEFAULT_AMPLITUDE)
        vibrator.vibrate(effect)
        Log.d(TAG, "📳 CRITICAL vibration")
    }

    private fun triggerWarningVibration(position: String) {
        // ✅ CHECK HAPTICS SETTING BEFORE VIBRATING
        if (!isHapticsEnabled) {
            Log.d(TAG, "🚫 Haptics disabled - skipping warning vibration")
            return
        }
        
        val effect = when (position) {
            "left" -> VibrationEffect.createWaveform(longArrayOf(0, 200, 300, 200), -1)
            "right" -> VibrationEffect.createWaveform(longArrayOf(0, 200, 300, 200, 300, 150), -1)
            else -> VibrationEffect.createOneShot(400, 180)
        }
        vibrator.vibrate(effect)
        Log.d(TAG, "📳 Warning vibration: $position")
    }

    /**
     * 🆓 FREE METHOD: English LLM → ML Kit (EN→TA) → Android TTS
     */
    private fun requestGuidanceAndSpeak(obj: DetectedObject, urgency: String) {
        scope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "───────────────────────────────────────────────────")
                Log.d(TAG, "🎯 New Guidance Request")
                Log.d(TAG, "   Object: ${obj.label}")
                Log.d(TAG, "   Urgency: $urgency")
                Log.d(TAG, "───────────────────────────────────────────────────")

                // Step 1: Get English guidance from Groq LLM
                val englishPrompt = buildEnglishGuidancePrompt(obj, urgency)
                Log.d(TAG, "📤 Calling Groq API...")
                val englishText = callGroqAPI(englishPrompt)

                if (englishText != null) {
                    val cleanEnglish = englishText.trim()
                        .removePrefix("\"").removeSuffix("\"")
                        .trim()

                    Log.d(TAG, "✅ Groq Response:")
                    Log.d(TAG, "   English: $cleanEnglish")

                    // Step 2: Translate to Tamil using ML Kit
                    val finalText = if (language == "ta") {
                        Log.d(TAG, "🔄 Starting Tamil translation...")
                        translateToTamilMLKit(cleanEnglish) ?: cleanEnglish
                    } else {
                        Log.d(TAG, "ℹ️ English mode - skipping translation")
                        cleanEnglish
                    }

                    Log.d(TAG, "🔊 Final text to speak: $finalText")
                    Log.d(TAG, "───────────────────────────────────────────────────")

                    // Step 3: Speak using Android TTS
                    withContext(Dispatchers.Main) {
                        speakTamil(finalText)
                    }
                } else {
                    Log.e(TAG, "❌ LLM returned null")
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error in requestGuidanceAndSpeak: ${e.message}", e)
            }
        }
    }

    /**
     * Build English prompt for LLM
     */
    /**
     * Build English prompt for LLM
     * Distance is converted to steps for user-friendly understanding
     */
    private fun buildEnglishGuidancePrompt(obj: DetectedObject, urgency: String): String {
        // Convert meters to steps (1 step ≈ 0.75 meters)
        val steps = (obj.distance / 0.75f).toInt().coerceAtLeast(1)
        val stepsStr = if (steps == 1) "1 step" else "$steps steps"
        
        return when (urgency) {
            "CRITICAL" -> """
You are a navigation assistant for blind people. This is urgent.

Situation:
- Object: ${obj.label}
- Position: ${when(obj.horizontalPosition) {
                "center" -> "directly ahead"
                "left" -> "on your left"
                "right" -> "on your right"
                else -> obj.horizontalPosition
            }}
- Distance: very close (about $stepsStr away)

Give ONE clear, calm warning in simple English (10-15 words).
Use "steps" not "meters" when mentioning distance.

Examples:
- "Attention, a car is directly ahead, stop now"
- "Motorcycle on your left, move right carefully"
- "Person standing 2 steps ahead, walk slowly"

English only:
""".trimIndent()

            "WARNING" -> """
You are a navigation assistant for blind people.

Situation:
- Object: ${obj.label}
- Position: ${when(obj.horizontalPosition) {
                "center" -> "ahead"
                "left" -> "on your left"
                "right" -> "on your right"
                else -> obj.horizontalPosition
            }}
- Distance: approaching (about $stepsStr away)

Give ONE calm, clear guidance in simple English (8-12 words).
Use "steps" not "meters" when mentioning distance.

Examples:
- "Bus approaching ahead in 3 steps, be careful"
- "Table on your left, move right"
- "Person walking on your right, 4 steps away"

English only:
""".trimIndent()

            else -> ""
        }
    }

    /**
     * 🆓 FREE: Translate English → Tamil using ML Kit
     */
    private suspend fun translateToTamilMLKit(englishText: String): String? = withContext(Dispatchers.IO) {
        Log.d(TAG, "   ┌─────────────────────────────────────")
        Log.d(TAG, "   │ 🔄 TRANSLATION ATTEMPT")
        Log.d(TAG, "   ├─────────────────────────────────────")
        Log.d(TAG, "   │ Language: $language")
        Log.d(TAG, "   │ Translator null: ${translator == null}")
        Log.d(TAG, "   │ Translator ready: $isTranslatorReady")
        Log.d(TAG, "   │ Input: $englishText")
        Log.d(TAG, "   └─────────────────────────────────────")

        if (translator == null) {
            Log.e(TAG, "   ❌ Translator is NULL - Cannot translate!")
            return@withContext englishText
        }

        if (!isTranslatorReady) {
            Log.w(TAG, "   ⚠️ Translator not ready - Model still downloading")
            return@withContext englishText
        }

        try {
            Log.d(TAG, "   📤 Sending to ML Kit...")

            val result = suspendCancellableCoroutine<String?> { continuation ->
                translator?.translate(englishText)
                    ?.addOnSuccessListener { translatedText ->
                        Log.d(TAG, "   ✅ ML Kit SUCCESS!")
                        Log.d(TAG, "   │ Tamil: $translatedText")
                        continuation.resume(translatedText, null)
                    }
                    ?.addOnFailureListener { exception ->
                        Log.e(TAG, "   ❌ ML Kit FAILED: ${exception.message}")
                        continuation.resume(null, null)
                    }
            }

            if (result != null && result.isNotEmpty()) {
                Log.d(TAG, "   ✅✅✅ TRANSLATION SUCCESS ✅✅✅")
                result
            } else {
                Log.w(TAG, "   ⚠️ Empty result - Using English")
                englishText
            }
        } catch (e: Exception) {
            Log.e(TAG, "   ❌ Exception: ${e.message}", e)
            englishText
        }
    }

    /**
     * Speak Tamil text using Android TTS
     */
    private fun speakTamil(text: String) {
        if (!isTtsReady) {
            Log.w(TAG, "⚠️ TTS not ready")
            return
        }

        Log.d(TAG, "🔊 Starting TTS speech: $text")

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "guidance_${System.currentTimeMillis()}")
        }

        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "guidance")
    }

    /**
     * Background narration
     */
    private fun handleNarration(detections: List<DetectedObject>, now: Long) {
        lastNarrationTime = now

        scope.launch(Dispatchers.IO) {
            try {
                val englishPrompt = buildNarrationPrompt(detections)
                val englishNarration = callGroqAPI(englishPrompt)

                if (englishNarration != null) {
                    val cleanEnglish = englishNarration.trim()
                        .removePrefix("\"").removeSuffix("\"")
                        .trim()

                    val tamilNarration = if (language == "ta" && isTranslatorReady) {
                        translateToTamilMLKit(cleanEnglish) ?: cleanEnglish
                    } else {
                        cleanEnglish
                    }

                    Log.i(TAG, "🎬 Narration: $tamilNarration")

                    withContext(Dispatchers.Main) {
                        speakTamil(tamilNarration)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Narration error: ${e.message}")
            }
        }
    }

    private fun buildNarrationPrompt(detections: List<DetectedObject>): String {
        val counts = detections.groupBy { it.label }.mapValues { it.value.size }
        val summary = counts.entries.joinToString(", ") { (label, count) ->
            if (count > 1) "$count ${label}s" else "one $label"
        }

        return """
You are a navigation assistant for blind people. Describe the surroundings calmly.

Detected: $summary

Describe the environment in 1-2 calm, simple English sentences.

Example: "There are a few people around you. A chair is on your right side."

English only:
""".trimIndent()
    }

    /**
     * Call Groq API (English prompts)
     * Uses llama-3.1-8b-instant for fast responses (500 tokens/sec)
     */
    private suspend fun callGroqAPI(prompt: String): String? = withContext(Dispatchers.IO) {
        try {
            val messagesArray = JSONArray()

            messagesArray.put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            })

            // ✅ Using llama-3.1-8b-instant - Fast and reliable
            val requestBody = JSONObject().apply {
                put("model", "llama-3.1-8b-instant")
                put("messages", messagesArray)
                put("max_tokens", 100)
                put("temperature", 0.4)
            }

            Log.d(TAG, "📤 Calling Groq API...")

            val request = Request.Builder()
                .url("https://api.groq.com/openai/v1/chat/completions")
                .addHeader("Authorization", "Bearer $groqApiKey")
                .addHeader("Content-Type", "application/json")
                .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string()
                    Log.e(TAG, "Groq API failed: ${response.code}")
                    Log.e(TAG, "Error body: $errorBody")
                    return@withContext null
                }

                val body = response.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                val content = json.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                Log.d(TAG, "✅ Groq response: ${content.take(50)}...")
                content
            }
        } catch (e: Exception) {
            Log.e(TAG, "Groq API error: ${e.message}", e)
            null
        }
    }

    private fun updateSceneStability(objectCount: Int) {
        recentObjectCounts.add(objectCount)
        if (recentObjectCounts.size > SCENE_STABILITY_FRAMES) {
            recentObjectCounts.removeAt(0)
        }

        if (recentObjectCounts.size == SCENE_STABILITY_FRAMES) {
            val isStable = recentObjectCounts.zipWithNext().all { (a, b) -> abs(a - b) <= 2 }
            stableFrameCount = if (isStable) SCENE_STABILITY_FRAMES else 0
        } else {
            stableFrameCount = recentObjectCounts.size
        }
    }

    private fun isSceneStable(): Boolean = stableFrameCount >= SCENE_STABILITY_FRAMES

    /**
     * 🔍 Diagnostic function - Check translation status
     */
    fun checkTranslationStatus() {
        Log.d(TAG, "")
        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "🔍 TRANSLATION STATUS CHECK")
        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "Language setting: $language")
        Log.d(TAG, "Translator ready: $isTranslatorReady")
        Log.d(TAG, "Translator null: ${translator == null}")
        Log.d(TAG, "TTS ready: $isTtsReady")
        Log.d(TAG, "Speaking: $isSpeaking")

        if (language == "ta") {
            if (translator == null) {
                Log.e(TAG, "❌ PROBLEM: Translator is NULL!")
                Log.e(TAG, "   Check ML Kit dependency in build.gradle")
            } else if (!isTranslatorReady) {
                Log.w(TAG, "⚠️ PROBLEM: Model not downloaded yet")
                Log.w(TAG, "   Wait 30-60 seconds for download")
                Log.w(TAG, "   Check internet connection")
            } else {
                Log.d(TAG, "✅✅✅ Everything Ready - Tamil Translation Active! ✅✅✅")
            }
        } else {
            Log.w(TAG, "⚠️ WARNING: Language is '$language', NOT 'ta'!")
            Log.w(TAG, "   Translation is DISABLED")
            Log.w(TAG, "   To enable Tamil, set language = \"ta\" in initialization")
        }
        Log.d(TAG, "═══════════════════════════════════════════════════")
        Log.d(TAG, "")
    }

    fun cleanup() {
        scope.cancel()
        tts?.stop()
        tts?.shutdown()
        translator?.close()
        httpClient.dispatcher.executorService.shutdown()
        Log.d(TAG, "🧹 Cleaned up")
    }
}