package com.example.iris_chennai

/**
 * ═══════════════════════════════════════════════════════════════
 * 📦 IRIS SHARED TYPES
 * 
 * Single source of truth for all enums and common data classes
 * Used by: HazardAnalyzer, AlertManager, HapticFeedbackManager,
 *          SpatialAudioManager, Brain2Controller
 * ═══════════════════════════════════════════════════════════════
 */

/**
 * Danger level for hazards - higher priority = more dangerous
 */
enum class DangerLevel(val priority: Int) {
    CLEAR(0),
    LOW(1),
    MEDIUM(2),
    HIGH(3),
    CRITICAL(4)
}

/**
 * Direction of detected object relative to user
 */
enum class Direction {
    LEFT,
    CENTER,
    RIGHT,
    BEHIND
}

/**
 * Haptic vibration patterns
 */
enum class HapticPattern {
    NONE,
    DANGER_CRITICAL,
    DANGER_HIGH,
    DANGER_MEDIUM,
    DANGER_LOW,
    NAVIGATION,
    CONFIRMATION
}

/**
 * Hazard alert data
 */
data class HazardAlert(
    val message: String,
    val messageTamil: String? = null,
    val dangerLevel: DangerLevel,
    val direction: Direction,
    val distance: Float = 0.5f,
    val objectType: String = "obstacle",
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Normalized object data for Groq analysis
 */
data class NormalizedObject(
    val type: String,
    val direction: String,
    val distance: String,
    val trend: String
)

/**
 * Normalized hazard context for Groq API
 */
data class NormalizedHazardContext(
    val objects: List<NormalizedObject>
)

/**
 * YOLO detection input
 */
data class YoloDetection(
    val label: String,
    val confidence: Float,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val frameWidth: Int = 640,
    val frameHeight: Int = 480
)
