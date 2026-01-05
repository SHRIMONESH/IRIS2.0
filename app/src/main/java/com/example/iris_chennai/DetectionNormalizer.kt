package com.example.iris_chennai

import android.graphics.RectF
import java.util.concurrent.ConcurrentHashMap

/**
 * 📊 DETECTION NORMALIZER - Uses shared IrisTypes
 * 
 * Converts raw YOLO detections into normalized context for Groq
 * NEVER sends raw bounding boxes to LLM
 */
class DetectionNormalizer {
    
    companion object {
        private val TYPE_MAP = mapOf(
            "car" to "car",
            "truck" to "truck",
            "bus" to "bus",
            "motorcycle" to "bike",
            "bicycle" to "bicycle",
            "person" to "person",
            "dog" to "dog",
            "cat" to "animal",
            "chair" to "obstacle",
            "bench" to "obstacle",
            "fire hydrant" to "obstacle",
            "parking meter" to "pole",
            "stop sign" to "sign",
            "traffic light" to "signal",
            "potted plant" to "obstacle",
            "dining table" to "table",
            "couch" to "furniture",
            "bed" to "furniture",
            "toilet" to "toilet",
            "tv" to "screen",
            "laptop" to "device",
            "cell phone" to "device",
            "book" to "object",
            "bottle" to "object",
            "cup" to "object",
            "bowl" to "object",
            "stairs" to "stairs",
            "wall" to "wall",
            "door" to "door",
            "pole" to "pole",
            "tree" to "tree",
            "curb" to "curb"
        )
        
        private val PRIORITY_OBJECTS = setOf(
            "car", "truck", "bus", "bike", "bicycle",
            "stairs", "wall", "pole", "curb", "hole"
        )
    }
    
    private val objectHistory = ConcurrentHashMap<String, MutableList<HistoryEntry>>()
    
    data class HistoryEntry(
        val size: Float,
        val timestamp: Long
    )
    
    data class RawDetection(
        val label: String,
        val confidence: Float,
        val bbox: RectF,
        val frameWidth: Int,
        val frameHeight: Int
    )
    
    /**
     * Normalize raw detections - returns shared NormalizedHazardContext
     */
    fun normalize(detections: List<RawDetection>): NormalizedHazardContext {
        val normalizedObjects: List<NormalizedObject> = detections
            .filter { it.confidence > 0.4f }
            .mapNotNull { normalizeDetection(it) }
            .sortedByDescending { getPriority(it) }
            .take(5)
        
        return NormalizedHazardContext(normalizedObjects)
    }
    
    private fun normalizeDetection(det: RawDetection): NormalizedObject? {
        val type = TYPE_MAP[det.label.lowercase()] ?: det.label.lowercase()
        
        val centerX = (det.bbox.left + det.bbox.right) / 2
        val size = det.bbox.width() * det.bbox.height()
        
        val direction = when {
            centerX < 0.33f -> "left"
            centerX > 0.67f -> "right"
            else -> "ahead"
        }
        
        val distance = when {
            size > 0.35f -> "very close"
            size > 0.20f -> "close"
            size > 0.08f -> "near"
            else -> "far"
        }
        
        val objectId = "${type}_${(centerX * 10).toInt()}"
        val trend = calculateTrend(objectId, size)
        
        if (distance == "far" && type !in PRIORITY_OBJECTS) {
            return null
        }
        
        return NormalizedObject(
            type = type,
            direction = direction,
            distance = distance,
            trend = trend
        )
    }
    
    private fun calculateTrend(objectId: String, currentSize: Float): String {
        val history = objectHistory.getOrPut(objectId) { mutableListOf() }
        val now = System.currentTimeMillis()
        
        history.add(HistoryEntry(currentSize, now))
        
        // Keep only last 1 second of history
        val iterator = history.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().timestamp > 1000) {
                iterator.remove()
            }
        }
        
        if (history.size < 3) return "static"
        
        val oldSize = history.first().size
        val sizeChange = currentSize - oldSize
        
        return when {
            sizeChange > 0.03f -> "approaching"
            sizeChange < -0.02f -> "receding"
            else -> "static"
        }
    }
    
    private fun getPriority(obj: NormalizedObject): Int {
        var priority = 0
        
        priority += when (obj.distance) {
            "very close" -> 100
            "close" -> 50
            "near" -> 20
            else -> 0
        }
        
        if (obj.type in PRIORITY_OBJECTS) {
            priority += 30
        }
        
        if (obj.trend == "approaching") {
            priority += 40
        }
        
        if (obj.direction == "ahead") {
            priority += 25
        }
        
        return priority
    }
    
    fun clear() {
        objectHistory.clear()
    }
}
