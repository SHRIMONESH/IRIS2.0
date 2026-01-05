package com.example.iris_chennai

import android.util.Log
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 🧠 GROQ API CLIENT - Uses shared IrisTypes
 */
class GroqApiClient(
    private val apiKey: String = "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"
) {
    
    companion object {
        private const val TAG = "IRIS_Groq"
        private const val BASE_URL = "https://api.groq.com/openai/v1/chat/completions"
        // ✅ Using llama-3.1-8b-instant - Fast (500 tokens/sec) and reliable
        private const val FAST_MODEL = "llama-3.1-8b-instant"
    }
    
    private val client = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(2, TimeUnit.SECONDS)
        .build()

    private val HAZARD_SYSTEM_PROMPT = """You are IRIS, a hazard alert system for blind users.

ABSOLUTE RULES:
1. Output MAXIMUM 6 words
2. Start with action: Stop/Slow/Move/Wait/Clear
3. NEVER describe what you see
4. If safe, output only: SAFE

VALID EXAMPLES:
- Stop. Wall ahead.
- Car right. Wait.
- SAFE"""

    /**
     * Analyze hazard using shared NormalizedHazardContext
     */
    suspend fun analyzeHazard(context: NormalizedHazardContext): String {
        val userPrompt = buildString {
            append("HAZARD CHECK:\n")
            context.objects.forEach { obj ->
                append("- ${obj.type}: ${obj.direction}, ${obj.distance}, ${obj.trend}\n")
            }
            if (context.objects.isEmpty()) {
                append("- No hazards detected\n")
            }
            append("\nALERT:")
        }
        
        return callGroqApi(HAZARD_SYSTEM_PROMPT, userPrompt, 15, 0.1f) ?: "Caution."
    }
    
    suspend fun processUserQuery(query: String, context: String? = null): String {
        val systemPrompt = """You are IRIS, helping a blind user navigate.
RULES:
1. Maximum 12 words
2. Be helpful and direct
3. Prioritize safety"""

        val userPrompt = if (context != null) "$query\n[Environment: $context]" else query
        
        return callGroqApi(systemPrompt, userPrompt, 30, 0.7f) ?: "Please try again."
    }
    
    private suspend fun callGroqApi(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float
    ): String? = withContext(Dispatchers.IO) {
        try {
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }
            
            val body = JSONObject().apply {
                put("model", FAST_MODEL)
                put("messages", messages)
                put("max_tokens", maxTokens)
                put("temperature", temperature)
                put("stream", false)
            }
            
            val request = Request.Builder()
                .url(BASE_URL)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            
            val response = client.newCall(request).execute()
            
            if (!response.isSuccessful) {
                Log.e(TAG, "API error: ${response.code}")
                return@withContext null
            }
            
            val responseBody = response.body?.string() ?: return@withContext null
            val content = JSONObject(responseBody)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
            
            return@withContext content
            
        } catch (e: Exception) {
            Log.e(TAG, "Groq error: ${e.message}")
            return@withContext null
        }
    }
    
    fun shutdown() {}
}
