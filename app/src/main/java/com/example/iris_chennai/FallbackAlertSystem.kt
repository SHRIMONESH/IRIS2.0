package com.example.iris_chennai

/**
 * ═══════════════════════════════════════════════════════════════
 * 🛡️ FALLBACK ALERT SYSTEM
 * 
 * Provides predefined safety alerts when:
 * - Groq API fails
 * - No internet connection
 * - Response timeout
 * 
 * NEVER REMAIN SILENT during hazards
 * ═══════════════════════════════════════════════════════════════
 */
class FallbackAlertSystem {
    
    /**
     * Predefined alerts for common hazards
     */
    private val predefinedAlerts = mapOf(
        // Critical hazards
        "wall" to AlertPair("Stop. Wall ahead.", "நில். சுவர் முன்."),
        "car" to AlertPair("Stop. Car!", "நில். கார்!"),
        "truck" to AlertPair("Stop. Truck!", "நில். லாரி!"),
        "bus" to AlertPair("Stop. Bus!", "நில். பேருந்து!"),
        "bike" to AlertPair("Caution. Bike.", "எச்சரிக்கை. பைக்."),
        
        // Obstacles
        "pole" to AlertPair("Pole ahead.", "கம்பம் முன்."),
        "tree" to AlertPair("Tree ahead.", "மரம் முன்."),
        "obstacle" to AlertPair("Obstacle ahead.", "தடை முன்."),
        
        // Terrain
        "stairs" to AlertPair("Stairs. Slow down.", "படிகள். மெதுவாக."),
        
        // People/Animals
        "person" to AlertPair("Person ahead.", "நபர் முன்."),
        "dog" to AlertPair("Dog nearby.", "நாய் அருகில்."),
        
        // Directions
        "left" to AlertPair("Obstacle left.", "இடது தடை."),
        "right" to AlertPair("Obstacle right.", "வலது தடை."),
        
        // Default
        "default" to AlertPair("Caution. Obstacle.", "எச்சரிக்கை. தடை.")
    )
    
    data class AlertPair(
        val english: String,
        val tamil: String
    )
    
    /**
     * Get fallback alert based on detected object type and direction
     */
    fun getFallbackAlert(
        objectType: String,
        direction: String? = null,
        distance: String? = null,
        language: String = "EN"
    ): String {
        // Get base alert
        val baseAlert = predefinedAlerts[objectType.lowercase()]
            ?: predefinedAlerts["default"]!!
        
        val message = if (language == "TA") baseAlert.tamil else baseAlert.english
        
        // Add direction if different from center
        val directionSuffix = if (direction != null && direction != "ahead") {
            if (language == "TA") {
                when (direction) {
                    "left" -> " இடது."
                    "right" -> " வலது."
                    else -> ""
                }
            } else {
                when (direction) {
                    "left" -> " Left."
                    "right" -> " Right."
                    else -> ""
                }
            }
        } else ""
        
        // Add urgency for very close objects
        val urgencyPrefix = if (distance == "very close") {
            if (language == "TA") "நில்! " else "Stop! "
        } else ""
        
        return "$urgencyPrefix$message$directionSuffix"
    }
    
    /**
     * Get alert for multiple objects (priority-based)
     */
    fun getFallbackAlertForContext(
        context: NormalizedHazardContext,
        language: String = "EN"
    ): String {
        if (context.objects.isEmpty()) {
            return if (language == "TA") "பாதுகாப்பு." else "SAFE"
        }
        
        // Find most dangerous object
        val priorityOrder = listOf("car", "truck", "bus", "bike", "wall", "stairs", "pole", "person")
        
        val mostDangerous = context.objects
            .sortedWith(compareBy(
                { if (it.distance == "very close") 0 else if (it.distance == "close") 1 else 2 },
                { priorityOrder.indexOf(it.type).let { i -> if (i < 0) 100 else i } }
            ))
            .firstOrNull()
        
        return if (mostDangerous != null) {
            getFallbackAlert(
                objectType = mostDangerous.type,
                direction = mostDangerous.direction,
                distance = mostDangerous.distance,
                language = language
            )
        } else {
            if (language == "TA") "எச்சரிக்கை." else "Caution."
        }
    }
    
    /**
     * Emergency stop alert
     */
    fun getEmergencyStop(language: String = "EN"): String {
        return if (language == "TA") "நில்! ஆபத்து!" else "Stop! Danger!"
    }
    
    /**
     * Safe path confirmation
     */
    fun getSafeConfirmation(language: String = "EN"): String {
        return if (language == "TA") "பாதை தெளிவு." else "Path clear."
    }
}
