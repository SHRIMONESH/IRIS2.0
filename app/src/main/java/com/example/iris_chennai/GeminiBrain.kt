package com.example.iris_chennai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * GeminiBrain - OpenRouter API Integration for Gemini 3 Flash
 *
 * Uses OpenRouter to access Google's Gemini 3 Flash Preview model
 * Features:
 * - Vision + text multimodal understanding
 * - Unified API for multiple providers
 * - Simple HTTP-based implementation
 *
 * API Documentation: https://openrouter.ai/docs
 */
class GeminiBrain {

    private val tag = "IRIS_Gemini3"

    // ════════════════════════════════════════════════════════════════
    // ✅ OPENROUTER CONFIGURATION
    // ════════════════════════════════════════════════════════════════

    private val apiKey = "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"
    private val apiUrl = "https://openrouter.ai/api/v1/chat/completions"
    private val modelName = "google/gemini-3-flash-preview"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // ════════════════════════════════════════════════════════════════
    // ✅ CORE FUNCTIONALITY
    // ════════════════════════════════════════════════════════════════

    suspend fun analyze(image: Bitmap, prompt: String): String {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(tag, "════════════════════════════════════════════════")
                Log.d(tag, "📸 Sending to Gemini 3 Flash via OpenRouter...")
                Log.d(tag, "Image size: ${image.width}x${image.height}")
                Log.d(tag, "Prompt length: ${prompt.length} chars")

                val startTime = System.currentTimeMillis()
                val base64Image = bitmapToBase64(image)
                Log.d(tag, "📦 Image encoded to base64: ${base64Image.length} chars")

                val requestBody = buildRequestBody(base64Image, prompt)

                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("HTTP-Referer", "https://irisbrain2.app")
                    .addHeader("X-Title", "IRISBRAIN2")
                    .build()

                Log.d(tag, "🚀 Making API request...")

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()
                val latency = System.currentTimeMillis() - startTime

                if (!response.isSuccessful) {
                    Log.e(tag, "❌ API Error: ${response.code}")
                    Log.e(tag, "Response: $responseBody")
                    return@withContext "Error: API returned ${response.code}"
                }

                if (responseBody == null) {
                    Log.e(tag, "❌ Empty response body")
                    return@withContext "Error: Empty response from API"
                }

                val result = parseOpenRouterResponse(responseBody)

                Log.d(tag, "✅ Gemini 3 Flash response received!")
                Log.d(tag, "⏱️ Latency: ${latency}ms")
                Log.d(tag, "📝 Response length: ${result.length} chars")
                Log.d(tag, "Response preview: ${result.take(150)}...")
                Log.d(tag, "════════════════════════════════════════════════")

                result

            } catch (e: Exception) {
                Log.e(tag, "❌ Gemini 3 Flash API error", e)
                val errorMessage = e.message ?: "Unknown error"
                when {
                    errorMessage.contains("timeout", ignoreCase = true) -> {
                        "Error: Request timed out. Please try again."
                    }
                    errorMessage.contains("network", ignoreCase = true) ||
                            errorMessage.contains("connection", ignoreCase = true) -> {
                        "Error: Network connection issue. Please check your internet."
                    }
                    else -> {
                        "Error: ${errorMessage.take(100)}"
                    }
                }
            }
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
        val imageBytes = outputStream.toByteArray()
        Log.d(tag, "📊 Image size: ${imageBytes.size / 1024} KB")
        return Base64.encodeToString(imageBytes, Base64.NO_WRAP)
    }

    private fun buildRequestBody(base64Image: String, prompt: String): String {
        val requestJson = JSONObject().apply {
            put("model", modelName)

            val messagesArray = JSONArray()
            val messageObject = JSONObject().apply {
                put("role", "user")

                val contentArray = JSONArray()
                contentArray.put(JSONObject().apply {
                    put("type", "image_url")
                    put("image_url", JSONObject().apply {
                        put("url", "data:image/jpeg;base64,$base64Image")
                    })
                })
                contentArray.put(JSONObject().apply {
                    put("type", "text")
                    put("text", prompt)
                })

                put("content", contentArray)
            }

            messagesArray.put(messageObject)
            put("messages", messagesArray)
            put("temperature", 0.7)
            put("max_tokens", 2048)
            put("top_p", 0.95)
        }

        return requestJson.toString()
    }

    private fun parseOpenRouterResponse(responseBody: String): String {
        return try {
            val jsonResponse = JSONObject(responseBody)
            val choices = jsonResponse.getJSONArray("choices")
            if (choices.length() > 0) {
                val firstChoice = choices.getJSONObject(0)
                val message = firstChoice.getJSONObject("message")
                val content = message.getString("content")
                content.trim()
            } else {
                "Error: No response content"
            }
        } catch (e: Exception) {
            Log.e(tag, "❌ Failed to parse response", e)
            "Error: Failed to parse API response"
        }
    }

    fun clearCache() {
        Log.d(tag, "🧹 Cache cleared")
    }

    fun isConfigured(): Boolean {
        val configured = apiKey.isNotBlank() && apiKey.startsWith("sk-or-v1-")
        if (!configured) {
            Log.e(tag, "⚠️ OpenRouter API key not configured!")
        }
        return configured
    }

    fun getModelInfo(): String {
        return """
            Provider: OpenRouter
            Model: google/gemini-3-flash-preview
            Temperature: 0.7
            Max Tokens: 2048
            Configured: ${isConfigured()}
        """.trimIndent()
    }
}
