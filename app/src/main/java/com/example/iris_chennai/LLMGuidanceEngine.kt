package com.example.iris_chennai

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class DetectedObject(
    val label: String,
    val confidence: Float,
    val distance: Float,      // meters
    val horizontalPosition: String,  // "left", "center", "right"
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
    val priority: String,     // "HIGH", "MEDIUM", "LOW"
    val urgencyLevel: Int
)

class LLMGuidance(
    private val context: Context,
    private val groqApiKey: String
) {

    companion object {
        private const val TAG = "LLMGuidance"

        // Timing constants
        private const val MIN_TIME_BETWEEN_LLMS_MS = 3000L
        private const val MIN_TIME_AFTER_SPEECH_MS = 4000L
        private const val SCENE_STABILITY_FRAMES = 3

        // Narration constants
        private const val NARRATION_INTERVAL_MS = 12_000L  // 12 seconds
        private const val NARRATION_FRAME_MULTIPLE = 100   // every 100 frames

        // Distance thresholds (meters)
        private const val IMMEDIATE_DISTANCE = 1.5f
        private const val NEAR_DISTANCE = 3.0f
        private const val MID_DISTANCE = 5.0f
    }

    // TTS engine
    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    // Speech state tracking
    @Volatile private var isSpeaking = false
    @Volatile private var lastSpeechStartTime = 0L
    @Volatile private var lastSpeechEndTime = 0L

    // LLM request throttling
    @Volatile private var lastLLMRequestTime = 0L

    // Scene stability tracking
    private val recentObjectCounts = mutableListOf<Int>()
    private var stableFrameCount = 0

    // Frame counting for periodic narration
    private var frameCount = 0L
    private var lastNarrationTime = 0L
    private var lastNarrationObjectCount = 0

    // HTTP client for Groq API
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    // Coroutine scope
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    init {
        initializeTTS()
    }

    private fun initializeTTS() {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.1f)
                isTtsReady = true
                Log.d(TAG, "✅ TTS initialized")

                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        isSpeaking = true
                        lastSpeechStartTime = System.currentTimeMillis()
                        Log.d(TAG, "🎤 Speech started: $utteranceId")
                    }

                    override fun onDone(utteranceId: String?) {
                        isSpeaking = false
                        lastSpeechEndTime = System.currentTimeMillis()
                        Log.d(TAG, "✅ Speech completed: $utteranceId")
                    }

                    override fun onError(utteranceId: String?) {
                        isSpeaking = false
                        Log.e(TAG, "❌ Speech error: $utteranceId")
                    }
                })
            } else {
                Log.e(TAG, "❌ TTS initialization failed")
            }
        }
    }

    /**
     * Main entry point: analyze scene and provide guidance
     */
    fun analyzeScene(
        detections: List<DetectedObject>,
        frameBitmap: Bitmap? = null
    ) {
        frameCount++

        val now = System.currentTimeMillis()

        // Check if speech is in progress
        if (isSpeaking) {
            val elapsed = now - lastSpeechStartTime
            Log.d(TAG, "⏸️ Speech in progress, waiting... ($elapsed ms)")
            return
        }

        // Check minimum time since last speech
        val timeSinceLastSpeech = now - lastSpeechEndTime
        if (lastSpeechEndTime > 0 && timeSinceLastSpeech < MIN_TIME_AFTER_SPEECH_MS) {
            Log.d(TAG, "⏱️ Too soon: ${timeSinceLastSpeech}ms < ${MIN_TIME_AFTER_SPEECH_MS}ms")
            return
        }

        // Update scene stability
        updateSceneStability(detections.size)

        if (!isSceneStable()) {
            Log.d(TAG, "📊 Scene unstable: $stableFrameCount/$SCENE_STABILITY_FRAMES frames")
            return
        }

        // Categorize objects by distance
        val immediate = detections.filter { it.distance < IMMEDIATE_DISTANCE }
        val near = detections.filter { it.distance >= IMMEDIATE_DISTANCE && it.distance < NEAR_DISTANCE }
        val mid = detections.filter { it.distance >= NEAR_DISTANCE && it.distance < MID_DISTANCE }

        // Find primary object to warn about
        val primary = findPrimaryObject(detections, immediate, near, mid)

        // Log scene analysis
        logSceneAnalysis(detections, immediate, near, mid, primary)

        // 1. Handle immediate warnings (short callouts)
        handleImmediateGuidance(primary, now)

        // 2. Handle periodic scene narration (with image)
        handlePeriodicNarration(detections, immediate, near, mid, frameBitmap, now)
    }

    private fun handleImmediateGuidance(primary: PrioritizedObject?, now: Long) {
        if (primary == null) return

        val timeSinceLastLLM = now - lastLLMRequestTime

        // Check if we can make LLM request
        if (timeSinceLastLLM < MIN_TIME_BETWEEN_LLMS_MS) {
            Log.d(TAG, "⏭️ LLM throttled (${timeSinceLastLLM}ms < ${MIN_TIME_BETWEEN_LLMS_MS}ms), using fallback")
            speakFallbackGuidance(primary)
            return
        }

        // Request LLM-powered guidance
        lastLLMRequestTime = now
        requestLLMGuidance(primary)
    }

    private fun handlePeriodicNarration(
        detections: List<DetectedObject>,
        immediate: List<DetectedObject>,
        near: List<DetectedObject>,
        mid: List<DetectedObject>,
        frameBitmap: Bitmap?,
        now: Long
    ) {
        // Only narrate periodically
        val shouldNarrateByTime = (now - lastNarrationTime) >= NARRATION_INTERVAL_MS
        val shouldNarrateByFrame = (frameCount % NARRATION_FRAME_MULTIPLE) == 0L

        if (!shouldNarrateByTime && !shouldNarrateByFrame) return

        // Skip if scene hasn't changed
        if (detections.size == lastNarrationObjectCount) {
            Log.d(TAG, "🔄 Scene unchanged, skipping narration")
            return
        }

        // Must have bitmap for vision narration
        if (frameBitmap == null) {
            Log.w(TAG, "⚠️ No bitmap for narration")
            return
        }

        lastNarrationTime = now
        lastNarrationObjectCount = detections.size

        Log.d(TAG, "🎬 Triggering scene narration (frame: $frameCount)")

        requestSceneNarration(detections, immediate, near, mid, frameBitmap)
    }

    private fun updateSceneStability(objectCount: Int) {
        recentObjectCounts.add(objectCount)
        if (recentObjectCounts.size > SCENE_STABILITY_FRAMES) {
            recentObjectCounts.removeAt(0)
        }

        // Check if counts are similar (within ±1)
        if (recentObjectCounts.size == SCENE_STABILITY_FRAMES) {
            val isStable = recentObjectCounts.zipWithNext().all { (a, b) ->
                abs(a - b) <= 1
            }
            stableFrameCount = if (isStable) SCENE_STABILITY_FRAMES else 0
        } else {
            stableFrameCount = recentObjectCounts.size
        }
    }

    private fun isSceneStable(): Boolean = stableFrameCount >= SCENE_STABILITY_FRAMES

    private fun findPrimaryObject(
        all: List<DetectedObject>,
        immediate: List<DetectedObject>,
        near: List<DetectedObject>,
        mid: List<DetectedObject>
    ): PrioritizedObject? {
        // Prioritize immediate threats
        immediate.firstOrNull()?.let {
            return PrioritizedObject(it, "HIGH", 3)
        }

        // Then near obstacles in center path
        near.firstOrNull { it.horizontalPosition == "center" }?.let {
            return PrioritizedObject(it, "MEDIUM", 2)
        }

        // Then any near object
        near.firstOrNull()?.let {
            return PrioritizedObject(it, "LOW", 1)
        }

        // Then mid-range for awareness
        mid.firstOrNull()?.let {
            return PrioritizedObject(it, "LOW", 1)
        }

        return null
    }

    private fun logSceneAnalysis(
        all: List<DetectedObject>,
        immediate: List<DetectedObject>,
        near: List<DetectedObject>,
        mid: List<DetectedObject>,
        primary: PrioritizedObject?
    ) {
        Log.d(TAG, "🤖 LLM ANALYSIS REQUEST - Input: ${all.size} objects")
        Log.d(TAG, "═══════════════════════════════════════")
        Log.d(TAG, "📊 SCENE: ${all.size} objects")
        Log.d(TAG, "   🔴 IMMEDIATE: ${immediate.size}")
        Log.d(TAG, "   🟠 NEAR: ${near.size}")
        Log.d(TAG, "   🟢 MID: ${mid.size}")
        primary?.let {
            val distLabel = getDistanceLabel(it.obj.distance)
            Log.i(TAG, "🎯 PRIMARY: ${it.obj.label} ${it.obj.horizontalPosition} [$distLabel] Priority: ${it.priority}")
        }
        Log.d(TAG, "═══════════════════════════════════════")
    }

    private fun getDistanceLabel(dist: Float): String = when {
        dist < IMMEDIATE_DISTANCE -> "immediate"
        dist < NEAR_DISTANCE -> "close"
        dist < MID_DISTANCE -> "mid"
        else -> "far"
    }

    private fun speakFallbackGuidance(primary: PrioritizedObject) {
        val message = "${primary.obj.label} ${primary.obj.horizontalPosition} ${getDistanceLabel(primary.obj.distance)}"
        speak(message, "fallback_${System.currentTimeMillis()}")
    }

    private fun requestLLMGuidance(primary: PrioritizedObject) {
        scope.launch(Dispatchers.IO) {
            try {
                val prompt = buildGuidancePrompt(primary)
                val response = callGroqTextAPI(prompt, maxTokens = 60)

                if (response != null) {
                    val cleanResponse = response.trim().lowercase(Locale.US)
                    Log.i(TAG, "✅ LLM SUCCESS (${response.length}/${prompt.length}): $cleanResponse")
                    withContext(Dispatchers.Main) {
                        speak(cleanResponse, "llm_${System.currentTimeMillis()}")
                    }
                } else {
                    Log.w(TAG, "⚠️ LLM returned null, using fallback")
                    withContext(Dispatchers.Main) {
                        speakFallbackGuidance(primary)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ LLM request failed: ${e.message}")
                withContext(Dispatchers.Main) {
                    speakFallbackGuidance(primary)
                }
            }
        }
    }

    private fun requestSceneNarration(
        detections: List<DetectedObject>,
        immediate: List<DetectedObject>,
        near: List<DetectedObject>,
        mid: List<DetectedObject>,
        frameBitmap: Bitmap
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val summary = buildDetectionSummary(detections, immediate, near, mid)
                val narration = callGroqVisionAPI(frameBitmap, summary)

                if (narration != null) {
                    Log.i(TAG, "🎬 NARRATION SUCCESS: $narration")
                    withContext(Dispatchers.Main) {
                        speak(narration, "narration_${System.currentTimeMillis()}", queueMode = TextToSpeech.QUEUE_ADD)
                    }
                } else {
                    Log.w(TAG, "⚠️ Narration returned null, trying text-only fallback")
                    // Fallback to rich text-only narration
                    val textNarration = callGroqTextAPIForNarration(summary)
                    if (textNarration != null) {
                        Log.i(TAG, "🎬 TEXT NARRATION SUCCESS: $textNarration")
                        withContext(Dispatchers.Main) {
                            speak(textNarration, "narration_${System.currentTimeMillis()}", queueMode = TextToSpeech.QUEUE_ADD)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Narration request failed: ${e.message}")
            }
        }
    }

    private fun buildGuidancePrompt(primary: PrioritizedObject): String {
        val obj = primary.obj
        val distLabel = getDistanceLabel(obj.distance)

        return """
            You are helping a blind person walk safely. 
            Detected: ${obj.label} at ${obj.horizontalPosition} position, $distLabel (${String.format(Locale.US, "%.1f", obj.distance)}m).
            Give ONE very short phrase (max 5 words) for safe navigation. 
            Examples: "bicycle left close", "person ahead", "car approaching right"
        """.trimIndent()
    }

    private fun buildDetectionSummary(
        all: List<DetectedObject>,
        immediate: List<DetectedObject>,
        near: List<DetectedObject>,
        mid: List<DetectedObject>
    ): String {
        val countsByLabel = all.groupBy { it.label }.mapValues { it.value.size }
        val countsText = countsByLabel.entries.joinToString(", ") { (label, count) ->
            "$count $label${if (count > 1) "s" else ""}"
        }

        val positions = all.groupBy { it.horizontalPosition }.mapValues { it.value.size }
        val positionText = positions.entries.joinToString(", ") { (pos, count) ->
            "$count on $pos"
        }

        return """
            Scene: ${all.size} objects detected.
            Zones: ${immediate.size} immediate, ${near.size} near, ${mid.size} mid-range.
            Objects: $countsText.
            Distribution: $positionText.
        """.trimIndent()
    }

    private suspend fun callGroqTextAPI(
        prompt: String,
        maxTokens: Int = 60
    ): String? = withContext(Dispatchers.IO) {
        val messagesArray = JSONArray()
        val messageObj = JSONObject()
        messageObj.put("role", "user")
        messageObj.put("content", prompt)
        messagesArray.put(messageObj)

        val json = JSONObject()
        json.put("model", "llama-3.1-8b-instant")
        json.put("messages", messagesArray)
        json.put("max_completion_tokens", maxTokens)
        json.put("temperature", 0.2)

        val body = json.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .addHeader("Authorization", "Bearer $groqApiKey")
            .post(body)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e(TAG, "Groq API error: ${response.code}")
                return@withContext null
            }

            val responseBody = response.body?.string() ?: return@withContext null
            val responseJson = JSONObject(responseBody)
            responseJson.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    private suspend fun callGroqTextAPIForNarration(sceneSummary: String): String? {
        val prompt = """
            You are an accessibility assistant helping a blind person navigate.
            Based on the detection data below, describe the scene in 1-2 calm sentences.
            Focus on the environment type, nearby obstacles, and overall safety.
            Be reassuring and concise.
            
            $sceneSummary
        """.trimIndent()

        return callGroqTextAPI(prompt, maxTokens = 80)
    }

    private suspend fun callGroqVisionAPI(
        bitmap: Bitmap,
        detectionSummary: String
    ): String? = withContext(Dispatchers.IO) {
        val base64Image = bitmapToBase64(bitmap)

        val prompt = """
            You are an accessibility assistant helping a blind person walk.
            Describe what you see in this scene in 1-2 calm, clear sentences.
            Focus on: surroundings type (street, corridor, room, etc), nearby obstacles, 
            people or vehicles, and overall layout. Be concise and reassuring.
            
            Detection data: $detectionSummary
        """.trimIndent()

        // Build content array with text and image
        val contentArray = JSONArray()

        val textContent = JSONObject()
        textContent.put("type", "text")
        textContent.put("text", prompt)
        contentArray.put(textContent)

        val imageUrlObj = JSONObject()
        imageUrlObj.put("url", "data:image/jpeg;base64,$base64Image")

        val imageContent = JSONObject()
        imageContent.put("type", "image_url")
        imageContent.put("image_url", imageUrlObj)
        contentArray.put(imageContent)

        // Build message
        val messageObj = JSONObject()
        messageObj.put("role", "user")
        messageObj.put("content", contentArray)

        val messagesArray = JSONArray()
        messagesArray.put(messageObj)

        // Build final request with CORRECT vision model
        val json = JSONObject()
        json.put("model", "llama-3.2-11b-vision-preview")  // ✅ Groq's vision model
        json.put("messages", messagesArray)
        json.put("max_tokens", 100)
        json.put("temperature", 0.3)

        val body = json.toString().toRequestBody("application/json".toMediaType())

        Log.d(TAG, "📸 Vision API request (${base64Image.length} bytes image)")

        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .addHeader("Authorization", "Bearer $groqApiKey")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val responseBody = response.body?.string()

                if (!response.isSuccessful) {
                    Log.e(TAG, "📸 Groq Vision API error: ${response.code}")
                    Log.e(TAG, "📸 Response: ${responseBody?.take(500)}")
                    return@withContext null
                }

                if (responseBody.isNullOrBlank()) {
                    Log.e(TAG, "📸 Empty response body")
                    return@withContext null
                }

                val responseJson = JSONObject(responseBody)
                val narration = responseJson.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")

                Log.d(TAG, "📸 Vision API success: $narration")
                return@withContext narration
            }
        } catch (e: Exception) {
            Log.e(TAG, "📸 Vision API exception: ${e.message}", e)
            return@withContext null
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        // Resize to reduce payload size (max 800px)
        val maxDim = 800
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val scale = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt(),
                (bitmap.height * scale).toInt(),
                true
            )
        } else {
            bitmap
        }

        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos)
        val bytes = baos.toByteArray()

        Log.d(TAG, "📸 Image compressed: ${bitmap.width}x${bitmap.height} -> ${scaled.width}x${scaled.height}, ${bytes.size} bytes")

        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun speak(
        text: String,
        utteranceId: String,
        queueMode: Int = TextToSpeech.QUEUE_FLUSH
    ) {
        if (!isTtsReady) {
            Log.w(TAG, "⚠️ TTS not ready")
            return
        }

        val duration = estimateSpeechDuration(text)
        Log.i(TAG, "🔊 OUTPUT: \"$text\" [Duration: ~${duration}ms]")

        val params = Bundle()
        params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)

        tts?.speak(text, queueMode, params, utteranceId)
    }

    private fun estimateSpeechDuration(text: String): Int {
        // Rough estimate: ~100ms per word
        val wordCount = text.split("\\s+".toRegex()).size
        return wordCount * 100
    }

    fun cleanup() {
        scope.cancel()
        tts?.stop()
        tts?.shutdown()
        httpClient.dispatcher.executorService.shutdown()
        Log.d(TAG, "🧹 LLMGuidance cleaned up")
    }
}
