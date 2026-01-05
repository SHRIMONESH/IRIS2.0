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
 * ═══════════════════════════════════════════════════════════════
 * 🧠 GROQ BRAIN - Brain 2: Communication & Intelligence Layer
 * 
 * REPLACES GEMINI/OPENROUTER COMPLETELY
 * Uses Groq API for ultra-fast LLM inference
 * 
 * Features:
 * - 👁️ VISION MODEL: meta-llama/llama-4-scout-17b-16e-instruct for image analysis
 * - Text-based conversational AI for blind user assistance
 * - Safety-focused, actionable responses
 * ═══════════════════════════════════════════════════════════════
 */
class GroqBrain {

    private val tag = "IRIS_Groq"

    // ════════════════════════════════════════════════════════════════
    // ✅ GROQ API CONFIGURATION - NO GEMINI/OPENROUTER
    // ════════════════════════════════════════════════════════════════

    private val apiKey = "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"
    private val apiUrl = "https://api.groq.com/openai/v1/chat/completions"
    
    // 👁️ VISION MODEL - Llama 4 Scout supports image input (20MB max)!
    private val visionModel = "meta-llama/llama-4-scout-17b-16e-instruct"
    // Text-only models for fast responses
    private val modelName = "llama-3.3-70b-versatile"
    private val fastModel = "llama-3.1-8b-instant"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    // ════════════════════════════════════════════════════════════════
    // ✅ CORE FUNCTIONALITY
    // ════════════════════════════════════════════════════════════════

    /**
     * 👁️ VISION ANALYSIS - Uses meta-llama/llama-4-scout-17b-16e-instruct
     * Sends image to Groq Llama 4 Scout for visual understanding!
     */
    suspend fun analyze(image: Bitmap, prompt: String): String {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(tag, "════════════════════════════════════════════════")
                Log.d(tag, "🧠 Sending to Groq LLM...")
                Log.d(tag, "👁️ Using VISION model: $visionModel")
                Log.d(tag, "Prompt length: ${prompt.length} chars")

                val startTime = System.currentTimeMillis()

                // Convert image to base64 for vision API
                val base64Image = bitmapToBase64(image)
                Log.d(tag, "📷 Image encoded: ${base64Image.length} chars")

                // Build vision request with image
                val requestBody = buildVisionRequestBody(prompt, base64Image)

                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()

                Log.d(tag, "🚀 Making Groq VISION API request...")

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()
                val latency = System.currentTimeMillis() - startTime

                if (!response.isSuccessful) {
                    Log.e(tag, "❌ Groq Vision API Error: ${response.code}")
                    Log.e(tag, "Response: $responseBody")
                    // Fallback to text-only if vision fails
                    return@withContext analyzeTextOnly(prompt)
                }

                if (responseBody == null) {
                    Log.e(tag, "❌ Empty response body")
                    return@withContext analyzeTextOnly(prompt)
                }

                val result = parseGroqResponse(responseBody)

                Log.d(tag, "✅ Groq VISION response received!")
                Log.d(tag, "⏱️ Latency: ${latency}ms")
                Log.d(tag, "📝 Response length: ${result.length} chars")
                Log.d(tag, "════════════════════════════════════════════════")

                result

            } catch (e: Exception) {
                Log.e(tag, "❌ Groq Vision API error", e)
                // Fallback to text-only analysis
                analyzeTextOnly(prompt)
            }
        }
    }

    /**
     * Convert Bitmap to Base64 string for vision API
     */
    private fun bitmapToBase64(bitmap: Bitmap): String {
        // Resize image to reduce size (max 1280px on longest side)
        val maxSize = 1280
        val scale = minOf(maxSize.toFloat() / bitmap.width, maxSize.toFloat() / bitmap.height, 1f)
        val scaledBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt(),
                (bitmap.height * scale).toInt(),
                true
            )
        } else {
            bitmap
        }

        val outputStream = ByteArrayOutputStream()
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
        val bytes = outputStream.toByteArray()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /**
     * Build vision API request with image
     */
    private fun buildVisionRequestBody(prompt: String, base64Image: String): String {
        val systemPrompt = """You are IRIS, an AI vision assistant helping a blind user understand their surroundings.

CRITICAL RULES:
1. DESCRIBE what you SEE in the image in detail
2. Keep responses under 60 words
3. Prioritize safety hazards first (obstacles, vehicles, stairs, etc.)
4. Use directional language: left, right, ahead, behind
5. Be specific: "red car 3 meters ahead" not just "vehicle nearby"
6. Include actionable guidance when needed"""

        val userContent = JSONArray().apply {
            // Text part
            put(JSONObject().apply {
                put("type", "text")
                put("text", prompt)
            })
            // Image part
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", "data:image/jpeg;base64,$base64Image")
                })
            })
        }

        return JSONObject().apply {
            put("model", visionModel)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userContent)
                })
            })
            put("temperature", 0.7)
            put("max_tokens", 500)
        }.toString()
    }

    /**
     * Fallback text-only analysis if vision fails
     */
    private suspend fun analyzeTextOnly(prompt: String): String {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(tag, "⚠️ Falling back to text-only analysis...")
                
                val enhancedPrompt = """You are IRIS, an AI assistant helping a blind user understand their surroundings.

The user is asking about what they're seeing or navigating. Based on the context provided, give a helpful, concise response.

RULES:
1. Keep responses under 50 words
2. Be specific and actionable
3. Prioritize safety information
4. Work with the context provided in the query

User query: $prompt

Provide a helpful response:"""

                val requestBody = buildRequestBody(enhancedPrompt, useSmartModel = true)

                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()

                if (!response.isSuccessful || responseBody == null) {
                    return@withContext "I'm having trouble analyzing the scene. Please try again."
                }

                parseGroqResponse(responseBody)

            } catch (e: Exception) {
                Log.e(tag, "❌ Text-only fallback error", e)
                "I'm having trouble right now. Please try again."
            }
        }
    }

    /**
     * Text-only query processing
     */
    suspend fun processQuery(query: String, context: String? = null): String {
        return withContext(Dispatchers.IO) {
            try {
                val systemPrompt = """You are IRIS, an AI assistant for a blind user navigating the real world.
Keep responses SHORT (under 30 words), CLEAR, and HELPFUL.
Prioritize safety information. Be conversational but concise."""

                val userPrompt = if (context != null) {
                    "$query\n\nContext: $context"
                } else {
                    query
                }

                val requestBody = buildChatRequestBody(systemPrompt, userPrompt)

                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()

                if (!response.isSuccessful || responseBody == null) {
                    return@withContext "Sorry, I couldn't process that. Please try again."
                }

                parseGroqResponse(responseBody)

            } catch (e: Exception) {
                Log.e(tag, "Query error", e)
                "Sorry, there was an error. Please try again."
            }
        }
    }

    /**
     * Hazard analysis for real-time alerts
     */
    suspend fun analyzeHazard(detections: String): String {
        return withContext(Dispatchers.IO) {
            try {
                val systemPrompt = """You are a hazard alert system for blind users.
RULES:
1. Output MAXIMUM 6 words
2. Start with action: Stop/Slow/Move/Wait/Clear
3. NEVER describe - only give safety commands
4. If safe, output: SAFE

Examples:
- Stop. Wall ahead.
- Car right. Wait.
- SAFE"""

                val requestBody = buildChatRequestBody(systemPrompt, "Analyze: $detections", useFastModel = true)

                val request = Request.Builder()
                    .url(apiUrl)
                    .post(requestBody.toRequestBody("application/json".toMediaType()))
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    .build()

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string()

                if (!response.isSuccessful || responseBody == null) {
                    return@withContext "Caution."
                }

                parseGroqResponse(responseBody)

            } catch (e: Exception) {
                "Caution."
            }
        }
    }

    private fun buildRequestBody(prompt: String, useSmartModel: Boolean = false): String {
        val model = if (useSmartModel) modelName else fastModel
        
        return JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            put("temperature", 0.7)
            put("max_tokens", 500)
        }.toString()
    }

    private fun buildChatRequestBody(
        systemPrompt: String, 
        userPrompt: String,
        useFastModel: Boolean = false
    ): String {
        val model = if (useFastModel) fastModel else modelName
        
        return JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            })
            put("temperature", 0.3)
            put("max_tokens", 100)
        }.toString()
    }

    private fun parseGroqResponse(responseBody: String): String {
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
        val configured = apiKey.isNotBlank() && apiKey.startsWith("gsk_")
        if (!configured) {
            Log.e(tag, "⚠️ Groq API key not configured!")
        }
        return configured
    }

    fun getModelInfo(): String {
        return """
            Provider: Groq
            Model: $modelName (smart), $fastModel (fast)
            Temperature: 0.7
            Configured: ${isConfigured()}
        """.trimIndent()
    }
}
