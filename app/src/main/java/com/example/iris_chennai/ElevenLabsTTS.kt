package com.example.iris_chennai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 🔊 ELEVENLABS TEXT-TO-SPEECH ENGINE
 */
class ElevenLabsTTS(
    private val context: Context,
    private val apiKey: String = "sk_551d2e2f3f0fe1c158880876bf0ae71082137db29d9fb1b9"
) {

    companion object {
        private const val TAG = "IRIS_TTS"
        const val PRIORITY_NORMAL = 0
        const val PRIORITY_HIGH = 1
        const val PRIORITY_EMERGENCY = 2
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    
    private var mediaPlayer: MediaPlayer? = null
    private val isPlayingAtomic = AtomicBoolean(false)
    private val audioQueue = ConcurrentLinkedQueue<PendingAudio>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastSpeakTime = 0L
    
    private var fallbackTts: android.speech.tts.TextToSpeech? = null
    private var fallbackReady = false
    
    init {
        initFallbackTts()
    }
    
    private fun initFallbackTts() {
        fallbackTts = android.speech.tts.TextToSpeech(context) { status ->
            fallbackReady = status == android.speech.tts.TextToSpeech.SUCCESS
            if (fallbackReady) {
                fallbackTts?.setSpeechRate(1.2f)
            }
        }
    }
    
    data class PendingAudio(
        val text: String,
        val langCode: String,
        val priority: Int,
        val timestamp: Long = System.currentTimeMillis()
    )

    private val voiceMap = mapOf(
        "EN_DEFAULT" to "MXGyTMlsvQgQ4BL0emIa",
        "TA_DEFAULT" to "OUBMjq0LvBjb07bhwD3H",
        "HI_DEFAULT" to "JTPrASXyK62cF3L7w8hv"
    )

    fun speak(
        text: String,
        langCode: String = "EN",
        priority: Int = PRIORITY_NORMAL,
        onFailure: (() -> Unit)? = null
    ) {
        Log.d(TAG, "Speak request: '$text' priority=$priority lang=$langCode")
        
        when (priority) {
            PRIORITY_EMERGENCY -> {
                stopImmediately()
                audioQueue.clear()
                executeSpeak(text, langCode, priority, onFailure)
            }
            PRIORITY_HIGH -> {
                if (isPlayingAtomic.get()) {
                    stopImmediately()
                }
                audioQueue.removeAll { it.priority < PRIORITY_HIGH }
                executeSpeak(text, langCode, priority, onFailure)
            }
            else -> {
                if (isPlayingAtomic.get()) {
                    audioQueue.removeAll { System.currentTimeMillis() - it.timestamp > 2000 }
                    if (audioQueue.size < 3) {
                        audioQueue.add(PendingAudio(text, langCode, priority))
                    }
                } else {
                    executeSpeak(text, langCode, priority, onFailure)
                }
            }
        }
    }
    
    private fun stopImmediately() {
        mainHandler.post {
            try {
                mediaPlayer?.stop()
                mediaPlayer?.release()
                mediaPlayer = null
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping media: ${e.message}")
            }
            isPlayingAtomic.set(false)
        }
        fallbackTts?.stop()
    }
    
    private fun executeSpeak(
        text: String, 
        langCode: String, 
        priority: Int,
        onFailure: (() -> Unit)?
    ) {
        val voiceId = getVoiceId(langCode)
        isPlayingAtomic.set(true)
        lastSpeakTime = System.currentTimeMillis()

        val json = JSONObject().apply {
            put("text", text)
            put("model_id", "eleven_multilingual_v2")
            put("voice_settings", JSONObject().apply {
                put("stability", 0.7)
                put("similarity_boost", 0.8)
                put("speed", if (priority >= PRIORITY_HIGH) 1.2 else 1.1)
            })
        }

        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId/stream")
            .addHeader("xi-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(json.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "ElevenLabs failed: ${e.message}")
                handleTtsFailure(text, langCode, onFailure)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) {
                    Log.e(TAG, "ElevenLabs error: ${response.code}")
                    handleTtsFailure(text, langCode, onFailure)
                    return
                }

                val bytes = response.body?.bytes()
                if (bytes == null || bytes.isEmpty()) {
                    handleTtsFailure(text, langCode, onFailure)
                    return
                }

                mainHandler.post { playAudio(bytes) }
            }
        })
    }
    
    private fun handleTtsFailure(text: String, langCode: String, onFailure: (() -> Unit)?) {
        Log.w(TAG, "Using fallback TTS for: $text")
        isPlayingAtomic.set(false)
        
        if (fallbackReady) {
            // Fix deprecated Locale constructor
            val locale = if (langCode == "TA") {
                Locale.Builder().setLanguage("ta").setRegion("IN").build()
            } else {
                Locale.US
            }
            fallbackTts?.language = locale
            fallbackTts?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "iris_${System.currentTimeMillis()}")
        }
        
        onFailure?.invoke()
        playNextInQueue()
    }
    
    private fun playNextInQueue() {
        val next = audioQueue.poll()
        if (next != null) {
            if (System.currentTimeMillis() - next.timestamp < 3000) {
                executeSpeak(next.text, next.langCode, next.priority, null)
            } else {
                playNextInQueue()
            }
        }
    }

    private fun playAudio(bytes: ByteArray) {
        try {
            val file = File.createTempFile("tts_", ".mp3", context.cacheDir)
            file.writeBytes(bytes)

            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setOnCompletionListener {
                    isPlayingAtomic.set(false)
                    file.delete()
                    playNextInQueue()
                }
                setOnErrorListener { _, _, _ ->
                    isPlayingAtomic.set(false)
                    file.delete()
                    playNextInQueue()
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Playback error: ${e.message}")
            isPlayingAtomic.set(false)
            playNextInQueue()
        }
    }

    fun speakEmergency(text: String, langCode: String = "EN") {
        speak(text, langCode, PRIORITY_EMERGENCY)
    }
    
    fun speakHighPriority(text: String, langCode: String = "EN") {
        speak(text, langCode, PRIORITY_HIGH)
    }
    
    fun stopAll() {
        stopImmediately()
        audioQueue.clear()
    }

    fun shutdown() {
        stopImmediately()
        audioQueue.clear()
        fallbackTts?.shutdown()
        fallbackTts = null
    }

    private fun getVoiceId(langCode: String): String {
        return voiceMap["${langCode.uppercase()}_DEFAULT"] ?: voiceMap["EN_DEFAULT"]!!
    }

    fun isConfigured(): Boolean = apiKey.isNotEmpty()
}
