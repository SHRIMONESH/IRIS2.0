package com.example.iris

import android.graphics.Bitmap
import android.util.Log
import com.example.iris_chennai.GroqBrain
import com.example.iris_chennai.LocationInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Message(
    val role: String, // "user" or "assistant"
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

class ConversationManager(private val groqBrain: GroqBrain) {

    private val tag = "IRIS_CONV"
    private val conversationHistory = mutableListOf<Message>()
    private var currentImage: Bitmap? = null

    // ✅ Brain 3: Location context
    private var currentLocation: LocationInfo? = null

    private val maxHistoryLength = 20 // Keep last 20 messages for context

    /**
     * Set the image context for the conversation
     * This clears previous conversation history
     */
    fun setContextImage(image: Bitmap) {
        currentImage = image
        conversationHistory.clear()
        Log.d(tag, "Context image set, conversation reset")
    }

    /**
     * ✅ Brain 3: Set location context for navigation queries
     */
    fun setLocationContext(location: LocationInfo?) {
        currentLocation = location
        if (location != null) {
            Log.d(tag, "📍 Location context updated: ${location.locality}, ${location.city}")
        } else {
            Log.d(tag, "⚠️ Location context cleared")
        }
    }

    /**
     * Add a user message to the conversation history
     */
    private fun addUserMessage(text: String) {
        conversationHistory.add(Message("user", text))
        trimHistoryIfNeeded()
        Log.d(tag, "User said: $text")
    }

    /**
     * Add an assistant response to the conversation history
     */
    private fun addAssistantMessage(text: String) {
        conversationHistory.add(Message("assistant", text))
        trimHistoryIfNeeded()
        Log.d(tag, "IRIS responded: ${text.take(100)}...")
    }

    /**
     * Trim conversation history to prevent token limit issues
     */
    private fun trimHistoryIfNeeded() {
        if (conversationHistory.size > maxHistoryLength) {
            val firstMessage = conversationHistory.first()
            val recentMessages = conversationHistory.takeLast(maxHistoryLength - 1)
            conversationHistory.clear()
            conversationHistory.add(firstMessage)
            conversationHistory.addAll(recentMessages)
            Log.d(tag, "Trimmed conversation history to $maxHistoryLength messages")
        }
    }

    /**
     * Get a response from Groq with full conversation context
     */
    suspend fun getResponse(userMessage: String): String {
        addUserMessage(userMessage)

        return withContext(Dispatchers.IO) {
            try {
                if (currentImage == null) {
                    return@withContext "Error: No image context available. Please restart voice mode."
                }

                // Build comprehensive prompt with conversation history and location
                val conversationPrompt = buildConversationPrompt(userMessage)

                Log.d(tag, "Sending request to Groq LLM...")

                val response = groqBrain.analyze(currentImage!!, conversationPrompt)

                if (!response.startsWith("Error:")) {
                    addAssistantMessage(response)
                    Log.d(tag, "Successfully got response from Groq")
                } else {
                    Log.e(tag, "Error from Groq: $response")
                }

                response
            } catch (e: Exception) {
                Log.e(tag, "Error getting response from Groq", e)
                "Error: ${e.message ?: "Failed to get response"}"
            }
        }
    }

    /**
     * ✅ Brain 3: Enhanced prompt builder with location awareness
     * Works with Groq's vision model (meta-llama/llama-4-scout-17b-16e-instruct)
     */
    private fun buildConversationPrompt(currentUserMessage: String): String {
        val prompt = StringBuilder()

        // Clear instructions for VISION model to LOOK at the image
        prompt.append("You are IRIS, an AI VISION assistant for blind users. ")
        prompt.append("CRITICAL: You MUST describe what you SEE in the camera image! ")
        prompt.append("Look at the actual image content - describe objects, people, text, buildings, roads, obstacles. ")
        prompt.append("Combine what you see with the GPS location context provided. ")

        // ✅ Add current location context if available
        if (currentLocation != null) {
            prompt.append("\n\n📍 GPS LOCATION (combine with what you SEE):\n")
            prompt.append(currentLocation!!.toPromptContext())
            prompt.append("\n")

            // ✅ Add Chennai-specific local context
            val locality = currentLocation!!.locality.lowercase()
            val city = currentLocation!!.city.lowercase()

            if (city.contains("chennai")) {
                when {
                    locality.contains("t nagar") || locality.contains("t.nagar") -> {
                        prompt.append("📌 Local Context: T Nagar is Chennai's premier shopping district. ")
                        prompt.append("Major landmarks: Ranganathan Street (shopping), Pondy Bazaar, Panagal Park (bus hub). ")
                        prompt.append("Common bus routes: 15, 21, 21G, 23C connect to Marina Beach. MTC buses from Panagal Park stop. ")
                    }
                    locality.contains("marina") || locality.contains("beach road") -> {
                        prompt.append("📌 Local Context: Marina Beach area - second longest urban beach in the world. ")
                        prompt.append("Landmarks: Lighthouse, Anna Memorial, Aquarium. Bus routes: 21, 23 series buses. ")
                    }
                    locality.contains("egmore") -> {
                        prompt.append("📌 Local Context: Egmore - major railway station and commercial area. ")
                        prompt.append("Landmarks: Egmore Railway Station, Gandhi Statue. Many MTC bus routes converge here. ")
                    }
                    locality.contains("mylapore") -> {
                        prompt.append("📌 Local Context: Mylapore - historic temple area. ")
                        prompt.append("Landmarks: Kapaleeshwarar Temple, Luz Circle. ")
                    }
                    locality.contains("adyar") -> {
                        prompt.append("📌 Local Context: Adyar - residential and institutional area. ")
                        prompt.append("Landmarks: Adyar River, Theosophical Society, Elliot's Beach. ")
                    }
                    locality.contains("velachery") -> {
                        prompt.append("📌 Local Context: Velachery - southern suburb with metro connectivity. ")
                        prompt.append("Metro: Green Line available. ")
                    }
                    locality.contains("anna nagar") -> {
                        prompt.append("📌 Local Context: Anna Nagar - planned residential area. ")
                        prompt.append("Landmarks: Anna Nagar Tower, Shanti Colony. ")
                    }
                    else -> {
                        prompt.append("📌 Location: ${currentLocation!!.locality}, Chennai. ")
                    }
                }
            } else {
                prompt.append("📌 Location: ${currentLocation!!.locality}, ${currentLocation!!.city}. ")
            }
        } else {
            prompt.append("\n⚠️ GPS location not available. Using visual context only.\n")
        }

        // Detect query type and provide targeted instructions
        val lowerMessage = currentUserMessage.lowercase()
        val isLocationQuery = lowerMessage.contains("where am i") ||
                lowerMessage.contains("where are we") ||
                lowerMessage.contains("what place")

        val isDirectionQuery = lowerMessage.contains("how to go") ||
                lowerMessage.contains("how do i get") ||
                lowerMessage.contains("directions to") ||
                lowerMessage.contains("route to") ||
                lowerMessage.contains("how to reach") ||
                lowerMessage.contains("which bus")

        // First message gets special instructions
        if (conversationHistory.size == 1) {
            prompt.append("\n\n📷 LOOK AT THE IMAGE and respond to: ")

            when {
                isLocationQuery -> {
                    prompt.append("\"$currentUserMessage\"\n")
                    prompt.append("1) DESCRIBE what you see in the image - buildings, signs, roads, people\n")
                    prompt.append("2) Combine with GPS: ${currentLocation?.locality ?: "unknown"}\n")
                    prompt.append("3) Mention visible landmarks\n")
                    prompt.append("Keep it under 60 words.")
                }
                isDirectionQuery -> {
                    prompt.append("\"$currentUserMessage\"\n")
                    prompt.append("1) Describe what's visible in the direction they need to go\n")
                    prompt.append("2) Mention obstacles or landmarks visible in the image\n")
                    prompt.append("3) Give specific directions using what you see\n")
                    prompt.append("Keep it under 60 words.")
                }
                else -> {
                    prompt.append("\"$currentUserMessage\"\n")
                    prompt.append("DESCRIBE what you see in the image that relates to their question.\n")
                    prompt.append("Be specific about objects, their positions (left/right/ahead), colors, and text.\n")
                    prompt.append("Keep it under 60 words.")
                }
            }
        } else {
            // Include conversation history for context
            prompt.append("\n\nPrevious conversation about this scene:\n")
            prompt.append("─────────────────────────────────\n")

            // Include recent conversation (last 10 exchanges)
            conversationHistory.takeLast(10).forEach { msg ->
                when (msg.role) {
                    "user" -> prompt.append("👤 User: ${msg.content}\n")
                    "assistant" -> prompt.append("🤖 IRIS: ${msg.content}\n")
                }
            }

            prompt.append("─────────────────────────────────\n")
            prompt.append("\nNow the user asks: $currentUserMessage\n")

            // ✅ Brain 3: Context-aware follow-up instructions
            when {
                isDirectionQuery -> {
                    prompt.append("Provide specific local bus routes, landmarks, and walking directions. ")
                    prompt.append("If destination is far, suggest Metro routes if available. ")
                }
                lowerMessage.contains("bus stop") || lowerMessage.contains("where is") -> {
                    prompt.append("Describe the location using landmarks visible in the camera or known from GPS. ")
                    prompt.append("Give walking directions with distance estimates. ")
                }
                else -> {
                    prompt.append("Respond naturally based on the conversation context, image, and location. ")
                }
            }
        }

        return prompt.toString()
    }

    /**
     * Get formatted conversation history for display in UI
     */
    fun getConversationText(): String {
        if (conversationHistory.isEmpty()) {
            return "No conversation yet."
        }

        return conversationHistory.joinToString("\n\n") { msg ->
            val speaker = if (msg.role == "user") "You" else "IRIS"
            val icon = if (msg.role == "user") "👤" else "🤖"
            "$icon $speaker: ${msg.content}"
        }
    }

    /**
     * Clear conversation history and release image resources
     */
    fun clearConversation() {
        conversationHistory.clear()
        currentImage?.let {
            if (!it.isRecycled) {
                it.recycle()
            }
        }
        currentImage = null
        currentLocation = null
        Log.d(tag, "Conversation history cleared")
    }
}
