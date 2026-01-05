package com.example.iris_chennai

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * ═══════════════════════════════════════════════════════════════
 * ⏱️ PERFORMANCE MONITOR
 * 
 * Tracks and logs latency for real-time requirements:
 * - Hazard alert: ≤ 300ms
 * - TTS start: ≤ 500ms
 * - Total pipeline: ≤ 800ms
 * ═══════════════════════════════════════════════════════════════
 */
class PerformanceMonitor {
    
    companion object {
        private const val TAG = "IRIS_Perf"
        
        // Target latencies (ms)
        const val TARGET_HAZARD_ANALYSIS = 300L
        const val TARGET_TTS_START = 500L
        const val TARGET_TOTAL_PIPELINE = 800L
    }
    
    private val metrics = ConcurrentHashMap<String, MetricData>()
    private val activeTimers = ConcurrentHashMap<String, Long>()
    
    data class MetricData(
        val count: AtomicLong = AtomicLong(0),
        val totalTime: AtomicLong = AtomicLong(0),
        val maxTime: AtomicLong = AtomicLong(0),
        val violations: AtomicLong = AtomicLong(0)
    )
    
    /**
     * Start timing an operation
     */
    fun startTimer(operationId: String): Long {
        val startTime = System.currentTimeMillis()
        activeTimers[operationId] = startTime
        return startTime
    }
    
    /**
     * End timing and record metric
     */
    fun endTimer(operationId: String, metricName: String, targetLatency: Long): Long {
        val startTime = activeTimers.remove(operationId) ?: return 0
        val elapsed = System.currentTimeMillis() - startTime
        
        val metric = metrics.getOrPut(metricName) { MetricData() }
        metric.count.incrementAndGet()
        metric.totalTime.addAndGet(elapsed)
        
        if (elapsed > metric.maxTime.get()) {
            metric.maxTime.set(elapsed)
        }
        
        if (elapsed > targetLatency) {
            metric.violations.incrementAndGet()
            Log.w(TAG, "⚠️ LATENCY VIOLATION: $metricName took ${elapsed}ms (target: ${targetLatency}ms)")
        } else {
            Log.d(TAG, "✓ $metricName: ${elapsed}ms")
        }
        
        return elapsed
    }
    
    /**
     * Quick timing helper for lambdas
     */
    inline fun <T> measure(metricName: String, targetLatency: Long, block: () -> T): T {
        val id = "$metricName-${System.nanoTime()}"
        startTimer(id)
        val result = block()
        endTimer(id, metricName, targetLatency)
        return result
    }
    
    /**
     * Get average latency for a metric
     */
    fun getAverageLatency(metricName: String): Long {
        val metric = metrics[metricName] ?: return 0
        val count = metric.count.get()
        return if (count > 0) metric.totalTime.get() / count else 0
    }
    
    /**
     * Get violation count
     */
    fun getViolationCount(metricName: String): Long {
        return metrics[metricName]?.violations?.get() ?: 0
    }
    
    /**
     * Log performance summary
     */
    fun logSummary() {
        Log.i(TAG, "═══════════════════════════════════════")
        Log.i(TAG, "       PERFORMANCE SUMMARY")
        Log.i(TAG, "═══════════════════════════════════════")
        
        metrics.forEach { (name, data) ->
            val avg = getAverageLatency(name)
            val violations = data.violations.get()
            val count = data.count.get()
            val max = data.maxTime.get()
            
            val status = if (violations == 0L) "✓" else "⚠️"
            Log.i(TAG, "$status $name: avg=${avg}ms, max=${max}ms, violations=$violations/$count")
        }
        
        Log.i(TAG, "═══════════════════════════════════════")
    }
    
    /**
     * Check if system is meeting real-time requirements
     */
    fun isRealTimeCompliant(): Boolean {
        val hazardAvg = getAverageLatency("hazard_analysis")
        val ttsAvg = getAverageLatency("tts_start")
        
        return hazardAvg <= TARGET_HAZARD_ANALYSIS && ttsAvg <= TARGET_TTS_START
    }
    
    fun clear() {
        metrics.clear()
        activeTimers.clear()
    }
}
