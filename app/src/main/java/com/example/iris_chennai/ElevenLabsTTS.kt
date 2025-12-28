package com.example.iris_chennai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import okhttp3.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * ═══════════════════════════════════════════════════════════════
 * 🔊 ELEVENLABS TEXT-TO-SPEECH ENGINE
 * Premium AI voice synthesis for navigation guidance
 * 
 * Part of Brain 3: Navigation (BlindNav)
 * Provides high-quality multilingual voice output
 * ═══════════════════════════════════════════════════════════════
 */
class ElevenLabsTTS(
    private val context: Context,
    private val apiKey: String
) {

    private val client = OkHttpClient()
    private var mediaPlayer: MediaPlayer? = null

    // Voice mapping for different languages and genders
    private val voiceMap = mapOf(
        "EN_MALE" to "MXGyTMlsvQgQ4BL0emIa",
        "EN_FEMALE" to "TmPeb2hSxdVrThJLywkg",

        "HI_MALE" to "JTPrASXyK62cF3L7w8hv",
        "HI_FEMALE" to "Ag50Eld5oCoZVliw70iY",

        "TA_MALE" to "yt40uMsmnhVftG8ngHsz",
        "TA_FEMALE" to "6qq2wIqsoWwSH2ed23B2"
    )

    /**
     * Speak text using ElevenLabs API
     * @param text The text to speak
     * @param langCode Language code (EN, HI, TA)
     * @param gender Voice gender (MALE, FEMALE)
     * @param onFailure Callback if API call fails (for fallback to Android TTS)
     */
    fun speak(
        text: String,
        langCode: String = "EN",
        gender: String = "MALE",
        onFailure: (() -> Unit)? = null
    ) {
        val voiceId = getVoiceId(langCode, gender)

        val json = JSONObject().apply {
            put("text", text)
            put("model_id", "eleven_multilingual_v2")
        }

        val requestBody = json.toString()
            .toRequestBody("application/json".toMediaType())

        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
            .addHeader("xi-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        client.newCall(request).enqueue(object : Callback {

            override fun onFailure(call: Call, e: IOException) {
                onFailure?.invoke()
            }

            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) {
                    onFailure?.invoke()
                    return
                }

                val bytes = response.body?.bytes()
                if (bytes == null) {
                    onFailure?.invoke()
                    return
                }

                play(bytes)
            }
        })
    }

    private fun play(bytes: ByteArray) {
        val file = File.createTempFile("nav_audio", ".mp3", context.cacheDir)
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
            prepare()
            start()
        }
    }

    fun shutdown() {
        mediaPlayer?.release()
        mediaPlayer = null
    }

    private fun getVoiceId(langCode: String, gender: String): String {
        val key = "${langCode.uppercase()}_${gender.uppercase()}"
        return voiceMap[key] ?: "MXGyTMlsvQgQ4BL0emIa" // Default to EN_MALE
    }

    fun isConfigured(): Boolean = apiKey.isNotEmpty()
}
