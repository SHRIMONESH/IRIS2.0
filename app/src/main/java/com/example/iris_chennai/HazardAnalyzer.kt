package com.example.iris_chennai

import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * 🚨 HAZARD ANALYZER - Uses shared IrisTypes
 */
class HazardAnalyzer(
    private val groqClient: GroqApiClient,
    private val alertManager: AlertManager,
    private val fallbackSystem: FallbackAlertSystem,
    private val languageManager: LanguageManager
) {
    
    companion object {
        private const val TAG = "IRIS_Hazard"
        private val VEHICLES = setOf("car", "truck", "bus", "motorcycle", "bicycle", "bike")
    }
    
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val objectHistory = ConcurrentHashMap<String, MutableList<ObjectState>>()
    private val lastAnalysisTime = AtomicLong(0)
    private val analysisInterval = 200L
    
    data class ObjectState(
        val size: Float,
        val timestamp: Long
    )
    
    /**
     * Process YOLO detections using shared YoloDetection type
     */
    fun processDetections(detections: List<YoloDetection>) {
        val now = System.currentTimeMillis()
        if (now - lastAnalysisTime.get() < analysisInterval) return
        lastAnalysisTime.set(now)
        
        scope.launch {
            try {
                val normalized = normalizeDetections(detections)
                
                if (normalized.objects.isEmpty()) return@launch
                
                val primaryObj = normalized.objects.first()
                val dangerLevel = calculateDangerLevel(primaryObj)
                
                if (dangerLevel.priority < DangerLevel.MEDIUM.priority) {
                    return@launch
                }
                
                val alertMessage = try {
                    withTimeout(300) {
                        groqClient.analyzeHazard(normalized)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Groq timeout, using fallback")
                    fallbackSystem.getFallbackAlertForContext(normalized, "EN")
                }
                
                val direction = parseDirection(primaryObj.direction)
                
                val alert = alertManager.createHazardAlert(
                    message = alertMessage,
                    dangerLevel = dangerLevel,
                    direction = direction,
                    objectType = primaryObj.type,
                    distance = parseDistance(primaryObj.distance)
                )
                
                alertManager.sendAlert(alert)
                
            } catch (e: Exception) {
                Log.e(TAG, "Analysis error: ${e.message}")
            }
        }
    }
    
    private fun normalizeDetections(detections: List<YoloDetection>): NormalizedHazardContext {
        val objects = detections
            .filter { it.confidence > 0.4f }
            .map { det ->
                val centerX = (det.left + det.right) / 2
                val size = (det.right - det.left) * (det.bottom - det.top)
                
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
                
                val objectId = "${det.label}_${(centerX * 10).toInt()}"
                val trend = calculateTrend(objectId, size)
                
                NormalizedObject(
                    type = det.label,
                    direction = direction,
                    distance = distance,
                    trend = trend
                )
            }
            .filter { it.distance != "far" || it.type in VEHICLES }
            .take(5)
        
        return NormalizedHazardContext(objects)
    }
    
    private fun calculateTrend(objectId: String, currentSize: Float): String {
        val history = objectHistory.getOrPut(objectId) { mutableListOf() }
        val now = System.currentTimeMillis()
        
        history.add(ObjectState(currentSize, now))
        history.removeAll { now - it.timestamp > 1000 }
        
        if (history.size < 3) return "static"
        
        val oldSize = history.first().size
        val sizeChange = currentSize - oldSize
        
        return when {
            sizeChange > 0.03f -> "approaching"
            sizeChange < -0.02f -> "receding"
            else -> "static"
        }
    }
    
    private fun calculateDangerLevel(obj: NormalizedObject): DangerLevel {
        val isVehicle = obj.type in VEHICLES
        val isApproaching = obj.trend == "approaching"
        val isAhead = obj.direction == "ahead"
        
        return when {
            obj.distance == "very close" && isAhead -> DangerLevel.CRITICAL
            obj.distance == "very close" && isVehicle -> DangerLevel.CRITICAL
            isVehicle && isApproaching && obj.distance == "close" -> DangerLevel.HIGH
            obj.distance == "close" && isAhead -> DangerLevel.HIGH
            obj.distance == "close" -> DangerLevel.MEDIUM
            obj.distance == "near" && isApproaching -> DangerLevel.MEDIUM
            obj.distance == "near" -> DangerLevel.LOW
            else -> DangerLevel.CLEAR
        }
    }
    
    private fun parseDirection(dirStr: String): Direction {
        return when (dirStr.lowercase()) {
            "left" -> Direction.LEFT
            "right" -> Direction.RIGHT
            "behind" -> Direction.BEHIND
            else -> Direction.CENTER
        }
    }
    
    private fun parseDistance(distStr: String): Float {
        return when (distStr) {
            "very close" -> 0.1f
            "close" -> 0.3f
            "near" -> 0.5f
            else -> 0.8f
        }
    }
    
    fun shutdown() {
        scope.cancel()
        objectHistory.clear()
    }
}
