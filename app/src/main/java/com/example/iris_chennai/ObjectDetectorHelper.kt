package com.example.iris_chennai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.camera.core.ImageProxy
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.*
import kotlin.math.sqrt
import kotlin.math.max
import kotlin.math.min

class ObjectDetectorHelper(
    private val context: Context,
    private val objectDetectorListener: DetectorListener
) {

    private var interpreter: Interpreter? = null
    private var gpuDelegate: GpuDelegate? = null
    private val labels = mutableListOf<String>()

    private var inputSize = 640
    private var outputSize = 8400

    private val confidenceThreshold = 0.25f
    private val iouThreshold = 0.45f
    // Note: pixelPerMeter removed - now using class-aware distance exclusively

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var vibrator: Vibrator? = null
    private var preferences: SharedPreferences? = null

    // ✅ LLM Guidance for intelligent scene understanding
    private var llmGuidance: LLMGuidance? = null

    private val trackedObjects = mutableMapOf<String, TrackedObject>()
    private val trackingTimeout = 1000L

    private val criticalHazards = setOf(
        "car", "truck", "bus", "motorcycle", "bicycle", "train"
    )

    private val navigationObstacles = setOf(
        "person", "chair", "bench", "fire hydrant", "parking meter",
        "stop sign", "traffic light", "pole", "bollard"
    )

    private val pathMarkers = setOf(
        "door", "stairs", "elevator", "entrance", "exit", "ramp"
    )

    private var enableHaptics = true
    private var enableSpatialAudio = true
    private var distanceUnit = DistanceUnit.METERS

    // Track latest bitmap for LLM narration
    private var latestFrameBitmap: Bitmap? = null

    // ═══════════════════════════════════════════════════════════════
    // ✅ CLASS-AWARE DISTANCE SCALING (FReal-world object heights in meters)
    // ═══════════════════════════════════════════════════════════════
    private val objectHeightMap = mapOf(
        // Vehicles (tall objects)
        "car" to 1.5f,
        "truck" to 2.8f,
        "bus" to 3.2f,
        "motorcycle" to 1.1f,
        "bicycle" to 1.0f,
        "train" to 3.5f,
        // People
        "person" to 1.7f,
        // Furniture
        "chair" to 0.9f,
        "bench" to 0.8f,
        "couch" to 0.85f,
        "dining table" to 0.75f,
        "bed" to 0.6f,
        // Street objects
        "fire hydrant" to 0.5f,
        "parking meter" to 1.2f,
        "stop sign" to 2.1f,
        "traffic light" to 0.6f,
        // Animals
        "dog" to 0.5f,
        "cat" to 0.3f,
        "cow" to 1.4f,
        "horse" to 1.6f,
        // Default reference height
        "default" to 1.0f
    )

    // ═══════════════════════════════════════════════════════════════
    // ✅ LOCAL-FIRST FEEDBACK TRACKING
    // ═══════════════════════════════════════════════════════════════
    @Volatile
    private var lastLocalAlertTime = 0L
    @Volatile
    private var lastLocalAlertObject: String? = null
    @Volatile
    private var isLocalSpeaking = false
    private val MIN_LOCAL_ALERT_INTERVAL_MS = 2500L
    private val CRITICAL_DISTANCE_THRESHOLD = 2.5f
    private val WARNING_DISTANCE_THRESHOLD = 3.5f

    // Reusable bitmap buffer to reduce GC
    private var reusableBitmapBuffer: Bitmap? = null

    // ═══════════════════════════════════════════════════════════════
    // ✅ SPATIAL AUDIO SYSTEM
    // Uses stereo panning to indicate object direction
    // Left object = Audio from left speaker
    // Right object = Audio from right speaker  
    // Center object = Both speakers equally
    // ═══════════════════════════════════════════════════════════════
    private var soundPool: SoundPool? = null
    private var alertSoundId: Int = 0
    private var warningSoundId: Int = 0
    private var isSoundPoolReady = false

    init {
        setupObjectDetector()
        setupAccessibility()
        loadUserPreferences()

        // ✅ Initialize LLM Guidance with your API key
        llmGuidance = LLMGuidance(
            context = context,
            groqApiKey = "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"
        )
        Log.d(TAG, "🤖 LLM Guidance initialized")
    }

    private fun setupObjectDetector() {
        try {
            val model = loadModelFile("yolov8n_float16.tflite")

            val options = Interpreter.Options()
            options.setNumThreads(4)

            val compatList = CompatibilityList()
            if (compatList.isDelegateSupportedOnThisDevice) {
                val delegateOptions = compatList.bestOptionsForThisDevice
                gpuDelegate = GpuDelegate(delegateOptions)
                options.addDelegate(gpuDelegate)
                Log.d(TAG, "✅ GPU acceleration enabled")
            }

            interpreter = Interpreter(model, options)
            loadLabels()

            val inputTensor = interpreter?.getInputTensor(0)
            val outputTensor = interpreter?.getOutputTensor(0)

            val inputShape = inputTensor?.shape()
            val outputShape = outputTensor?.shape()

            if (inputShape != null && inputShape.size >= 4) {
                inputSize = inputShape[1]
            }

            if (outputShape != null && outputShape.size >= 3) {
                outputSize = outputShape[2]
            }

            Log.d(
                TAG,
                "✅ Detection system initialized: ${labels.size} classes, ${inputSize}x${inputSize} input"
            )

        } catch (e: Exception) {
            objectDetectorListener.onError("System initialization failed: ${e.message}")
            Log.e(TAG, "❌ Setup error", e)
        }
    }

    private fun setupAccessibility() {
        preferences = context.getSharedPreferences("accessibility_prefs", Context.MODE_PRIVATE)

        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.0f)
                tts?.setPitch(1.0f)

                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        Log.d(TAG, "🎤 Legacy TTS started: $utteranceId")
                    }

                    override fun onDone(utteranceId: String?) {
                        Log.d(TAG, "✅ Legacy TTS completed: $utteranceId")
                    }

                    override fun onError(utteranceId: String?) {
                        Log.e(TAG, "❌ Legacy TTS error: $utteranceId")
                    }
                })

                isTtsReady = true
                announceSystemReady()
            } else {
                Log.e(TAG, "❌ TTS initialization failed")
                objectDetectorListener.onError("Voice guidance unavailable")
            }
        }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager =
                context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun loadUserPreferences() {
        preferences?.let { prefs ->
            enableHaptics = prefs.getBoolean("enable_haptics", true)
            enableSpatialAudio = prefs.getBoolean("enable_spatial_audio", true)
        }
    }

    private fun announceSystemReady() {
        speak("Navigation assistant ready", priority = true)
    }

    private fun loadModelFile(modelPath: String): MappedByteBuffer {
        val fileDescriptor = context.assets.openFd(modelPath)
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val startOffset = fileDescriptor.startOffset
        val declaredLength = fileDescriptor.declaredLength
        return fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
    }

    private fun loadLabels() {
        try {
            BufferedReader(InputStreamReader(context.assets.open("labels.txt"))).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    labels.add(line!!)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error loading labels", e)
        }
    }

    fun detect(imageProxy: ImageProxy) {
        if (interpreter == null || !isTtsReady) {
            imageProxy.close()
            return
        }

        val startTime = SystemClock.uptimeMillis()

        val bitmap = imageProxyToBitmap(imageProxy)
        val rotatedBitmap = rotateBitmap(bitmap, imageProxy.imageInfo.rotationDegrees)

        latestFrameBitmap = rotatedBitmap

        val imageHeight = rotatedBitmap.height
        val imageWidth = rotatedBitmap.width

        val inputBuffer = preprocessImage(rotatedBitmap)
        val outputArray = Array(1) { Array(84) { FloatArray(outputSize) } }

        try {
            interpreter?.run(inputBuffer, outputArray)

            val detections = postProcess(outputArray[0], imageWidth, imageHeight)

            val enhancedResults = detections.map { detection ->
                // ✅ Step 1: Calculate class-aware distance FIRST
                val distance =
                    calculateDistanceClassAware(detection.boundingBox, detection.label, imageHeight)
                // ✅ Step 2: Pass distance to spatialInfo for unified proximity calculation
                val spatialInfo =
                    calculateSpatialInfo(detection.boundingBox, imageWidth, imageHeight, distance)
                val priority = calculatePriority(detection.label, spatialInfo)
                EnhancedDetectionResult(detection, distance, spatialInfo, priority)
            }

            updateTracking(enhancedResults)

            // ═══════════════════════════════════════════════════════════════
            // ✅ LOCAL-FIRST FEEDBACK: Immediate warnings (no cloud delay!)
            // ═══════════════════════════════════════════════════════════════
            processLocalFeedback(enhancedResults)

            val detectedObjects = enhancedResults.map { result ->
                DetectedObject(
                    label = result.detection.label,
                    confidence = result.detection.confidence,
                    distance = result.distance,
                    horizontalPosition = result.spatialInfo.horizontalPosition,
                    bbox = floatArrayOf(
                        result.detection.boundingBox.left,
                        result.detection.boundingBox.top,
                        result.detection.boundingBox.right,
                        result.detection.boundingBox.bottom
                    )
                )
            }

            // ✅ LLM Guidance: Reserved for periodic scene narration (non-blocking)
            llmGuidance?.analyzeScene(detectedObjects, latestFrameBitmap)

            val inferenceTime = SystemClock.uptimeMillis() - startTime

            val results = enhancedResults.map {
                DetectionResult(it.detection, it.distance)
            }

            objectDetectorListener.onResults(results, inferenceTime, imageHeight, imageWidth)

        } catch (e: Exception) {
            Log.e(TAG, "❌ Detection error: ${e.message}")
        }

        imageProxy.close()
    }

    // ═══════════════════════════════════════════════════════════════
    // ✅ CRITICAL FIX: ImageProxy to Bitmap Conversion (NO JPEG!)
    // ═══════════════════════════════════════════════════════════════

    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap {
        // ✅ Priority 1: CameraX built-in conversion (fastest, uses hardware)
        return try {
            imageProxy.toBitmap()
        } catch (e: Exception) {
            // ✅ Priority 2: Direct YUV-to-RGB conversion (NO JPEG compression!)
            Log.w(TAG, "Built-in toBitmap() failed, using optimized YUV conversion", e)
            convertYuvToBitmapDirect(imageProxy)
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ✅ OPTIMIZED: Direct YUV_420_888 to RGB Bitmap (No JPEG Bottleneck!)
    // ═══════════════════════════════════════════════════════════════
    private fun convertYuvToBitmapDirect(imageProxy: ImageProxy): Bitmap {
        val planes = imageProxy.planes

        if (planes.size < 3) {
            throw IllegalArgumentException("Expected YUV format with 3 planes, got ${planes.size} planes")
        }

        val width = imageProxy.width
        val height = imageProxy.height

        // Get plane data
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val uvRowStride = uPlane.rowStride
        val uvPixelStride = uPlane.pixelStride

        // Reuse bitmap buffer to reduce GC
        val outputBitmap = if (reusableBitmapBuffer != null &&
            reusableBitmapBuffer!!.width == width &&
            reusableBitmapBuffer!!.height == height
        ) {
            reusableBitmapBuffer!!
        } else {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                reusableBitmapBuffer = it
            }
        }

        val pixels = IntArray(width * height)

        // ✅ Direct YUV to RGB conversion (no JPEG encoding!)
        var pixelIndex = 0
        for (row in 0 until height) {
            for (col in 0 until width) {
                // Y plane: one byte per pixel
                val yIndex = row * yRowStride + col
                val y = (yBuffer.get(yIndex).toInt() and 0xFF)

                // UV planes: subsampled 2x2
                val uvRow = row / 2
                val uvCol = col / 2
                val uvIndex = uvRow * uvRowStride + uvCol * uvPixelStride

                val u = (uBuffer.get(uvIndex).toInt() and 0xFF) - 128
                val v = (vBuffer.get(uvIndex).toInt() and 0xFF) - 128

                // YUV to RGB conversion (ITU-R BT.601)
                val r = (y + 1.370705f * v).toInt()
                val g = (y - 0.337633f * u - 0.698001f * v).toInt()
                val b = (y + 1.732446f * u).toInt()

                // Clamp and pack ARGB
                pixels[pixelIndex++] = (0xFF shl 24) or
                        (clamp(r) shl 16) or
                        (clamp(g) shl 8) or
                        clamp(b)
            }
        }

        outputBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return outputBitmap
    }

    // ✅ Fast clamp helper
    private fun clamp(value: Int): Int = max(0, min(255, value))

    // ═══════════════════════════════════════════════════════════════
    // ✅ LOCAL-FIRST IMMEDIATE FEEDBACK (No Cloud Dependency!)
    // ═══════════════════════════════════════════════════════════════
    private fun processLocalFeedback(enhancedResults: List<EnhancedDetectionResult>) {
        if (!isTtsReady || isLocalSpeaking) return

        val now = SystemClock.uptimeMillis()
        val timeSinceLastAlert = now - lastLocalAlertTime

        // Find the most critical object
        val criticalObject = enhancedResults
            .filter { it.distance < CRITICAL_DISTANCE_THRESHOLD }
            .minByOrNull { it.distance }

        val warningObject = if (criticalObject == null) {
            enhancedResults
                .filter { it.distance >= CRITICAL_DISTANCE_THRESHOLD && it.distance < WARNING_DISTANCE_THRESHOLD }
                .filter { it.spatialInfo.horizontalPosition == "center" }
                .minByOrNull { it.distance }
        } else null

        val targetObject = criticalObject ?: warningObject

        if (targetObject != null) {
            val objectKey =
                "${targetObject.detection.label}_${targetObject.spatialInfo.horizontalPosition}"

            // Debounce: Don't repeat the same alert too quickly
            if (timeSinceLastAlert < MIN_LOCAL_ALERT_INTERVAL_MS && lastLocalAlertObject == objectKey) {
                return
            }

            lastLocalAlertTime = now
            lastLocalAlertObject = objectKey

            // Trigger immediate local feedback
            val isCritical = criticalObject != null
            speakLocalWarning(targetObject, isCritical)

            // Haptic feedback for critical
            if (isCritical && enableHaptics) {
                triggerLocalHaptic(targetObject.spatialInfo.horizontalPosition)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ✅ DISTANCE CONVERSION: Meters to Steps
    // Average adult walking stride ≈ 0.75 meters
    // This helps visually impaired users understand distance intuitively
    // ═══════════════════════════════════════════════════════════════
    private val METERS_PER_STEP = 0.75f

    private fun metersToSteps(meters: Float): Int {
        return (meters / METERS_PER_STEP).toInt().coerceAtLeast(1)
    }

    private fun formatDistanceAsSteps(meters: Float): String {
        val steps = metersToSteps(meters)
        return if (steps == 1) "1 step" else "$steps steps"
    }

    /**
     * ✅ IMMEDIATE LOCAL TTS WITH SPATIAL AUDIO
     * Uses stereo panning to indicate object direction.
     * Distance is spoken in STEPS (not meters) for better user understanding.
     */
    private fun speakLocalWarning(result: EnhancedDetectionResult, isCritical: Boolean) {
        if (!isTtsReady) return

        val label = result.detection.label
        val position = result.spatialInfo.horizontalPosition
        val stepsStr = formatDistanceAsSteps(result.distance)

        val message = if (isCritical) {
            // Critical: Short, urgent message
            when (position) {
                "center" -> "Stop! $label ahead"
                "left", "far left" -> "Stop! $label on left"
                "right", "far right" -> "Stop! $label on right"
                else -> "Stop! $label nearby"
            }
        } else {
            // Warning: Uses steps for intuitive understanding
            when (position) {
                "center" -> "Caution, $label ahead in $stepsStr"
                "left", "far left" -> "$label on your left, $stepsStr away"
                "right", "far right" -> "$label on your right, $stepsStr away"
                else -> "$label nearby, $stepsStr away"
            }
        }

        isLocalSpeaking = true
        val utteranceId = "local_${UUID.randomUUID()}"

        // Set up completion listener
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {
                Log.d(TAG, "🎤 Local warning started: $message")
            }

            override fun onDone(id: String?) {
                isLocalSpeaking = false
                Log.d(TAG, "✅ Local warning completed")
            }

            override fun onError(id: String?) {
                isLocalSpeaking = false
                Log.e(TAG, "❌ Local warning error")
            }
        })

        // ═══════════════════════════════════════════════════════════════
        // ✅ SPATIAL AUDIO: Apply stereo panning based on object position
        // ═══════════════════════════════════════════════════════════════
        val params = Bundle()

        if (enableSpatialAudio) {
            // Calculate pan value: -1.0 (full left) to 1.0 (full right)
            val pan = calculateSpatialPan(position)
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_PAN, pan)
            Log.d(TAG, "🔊 Spatial Audio: position=$position, pan=$pan")
        }

        // Speak with high priority (flush queue) + spatial params
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        Log.d(TAG, "🔊 LOCAL: $message")
    }

    /**
     * ✅ SPATIAL AUDIO PAN CALCULATION
     * Converts object position to stereo pan value.
     *
     * Pan values:
     * -1.0 = Full left speaker
     *  0.0 = Both speakers (center)
     *  1.0 = Full right speaker
     *
     * For visually impaired navigation:
     * - "far left" = strong left pan (-0.9)
     * - "left" = moderate left pan (-0.6)
     * - "center" = balanced (0.0)
     * - "right" = moderate right pan (0.6)
     * - "far right" = strong right pan (0.9)
     */
    private fun calculateSpatialPan(position: String): Float {
        return when (position) {
            "far left" -> -0.9f   // Almost full left
            "left" -> -0.6f       // Moderate left
            "center" -> 0.0f      // Balanced
            "right" -> 0.6f       // Moderate right
            "far right" -> 0.9f   // Almost full right
            else -> 0.0f          // Default center
        }
    }

    /**
     * ✅ Immediate haptic feedback based on object position
     * NOW PROPERLY CHECKS enableHaptics setting!
     */
    private fun triggerLocalHaptic(position: String) {
        // ✅ CRITICAL FIX: Check haptics setting from SharedPreferences (live read)
        val hapticsEnabled = preferences?.getBoolean("enable_haptics", true) ?: true

        if (!hapticsEnabled) {
            Log.d(TAG, "🚫 Haptics disabled - skipping local vibration")
            return
        }

        vibrator?.let { v ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pattern = when (position) {
                    "center" -> longArrayOf(0, 100, 50, 100, 50, 100) // Triple pulse
                    "left", "far left" -> longArrayOf(0, 150, 100, 150) // Double pulse (left feel)
                    "right", "far right" -> longArrayOf(
                        0,
                        150,
                        100,
                        150
                    ) // Double pulse (right feel)
                    else -> longArrayOf(0, 200) // Single pulse
                }
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
                Log.d(TAG, "📳 Local haptic triggered: $position")
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(200)
                Log.d(TAG, "📳 Local haptic triggered (legacy): $position")
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // ✅ UNIFIED SPATIAL INFO CALCULATION
    // Now accepts the class-aware distance to ensure consistency
    // ═══════════════════════════════════════════════════════════════
    private fun calculateSpatialInfo(
        box: RectF,
        frameWidth: Int,
        frameHeight: Int,
        classAwareDistance: Float
    ): SpatialInfo {
        val centerX = (box.left + box.right) / 2
        val centerY = (box.top + box.bottom) / 2

        // ═══════════════════════════════════════════════════════════════
        // HORIZONTAL POSITION (Based on X coordinate in frame)
        // ═══════════════════════════════════════════════════════════════
        val horizontalPosition = when {
            centerX < frameWidth * 0.25f -> "far left"
            centerX < frameWidth * 0.45f -> "left"
            centerX < frameWidth * 0.55f -> "center"
            centerX < frameWidth * 0.75f -> "right"
            else -> "far right"
        }

        // ═══════════════════════════════════════════════════════════════
        // VERTICAL POSITION (Based on Y coordinate in frame)
        // ═══════════════════════════════════════════════════════════════
        val verticalPosition = when {
            centerY < frameHeight * 0.33f -> "high"
            centerY > frameHeight * 0.67f -> "low"
            else -> "eye level"
        }

        // ═══════════════════════════════════════════════════════════════
        // ✅ PROXIMITY LEVEL (Now uses CLASS-AWARE distance!)
        // This fixes the tilt sensitivity issue
        // ═══════════════════════════════════════════════════════════════
        val proximityLevel = when {
            classAwareDistance < 0.5f -> "immediate"
            classAwareDistance < 1.5f -> "very close"
            classAwareDistance < 3.0f -> "close"
            classAwareDistance < 5.0f -> "nearby"
            else -> "distant"
        }

        // Angle from center (for potential future use)
        val frameCenterX = frameWidth / 2f
        val dx = centerX - frameCenterX
        val angle = Math.toDegrees(Math.atan2(0.0, dx.toDouble())).toFloat()

        return SpatialInfo(
            horizontalPosition,
            verticalPosition,
            proximityLevel,
            classAwareDistance,
            angle
        )
    }

    private fun calculatePriority(label: String, spatialInfo: SpatialInfo): Priority {
        val labelLower = label.lowercase(Locale.US)

        if (criticalHazards.contains(labelLower) &&
            spatialInfo.proximityLevel in setOf("immediate", "very close")
        ) {
            return Priority.CRITICAL
        }

        if ((navigationObstacles.contains(labelLower) || criticalHazards.contains(labelLower)) &&
            spatialInfo.horizontalPosition.contains("center") &&
            spatialInfo.proximityLevel in setOf("very close", "close")
        ) {
            return Priority.HIGH
        }

        if (pathMarkers.contains(labelLower) ||
            (navigationObstacles.contains(labelLower) && spatialInfo.proximityLevel == "nearby")
        ) {
            return Priority.MEDIUM
        }

        return Priority.LOW
    }

    private fun updateTracking(results: List<EnhancedDetectionResult>) {
        val currentTime = SystemClock.uptimeMillis()

        for (result in results) {
            val key = "${result.detection.label}_${result.spatialInfo.horizontalPosition}"

            val existing = trackedObjects[key]
            if (existing != null) {
                existing.lastSeen = currentTime
                existing.distance = result.distance
                existing.consecutiveFrames++
            } else {
                trackedObjects[key] = TrackedObject(
                    label = result.detection.label,
                    position = result.spatialInfo.horizontalPosition,
                    distance = result.distance,
                    lastSeen = currentTime,
                    firstSeen = currentTime,
                    consecutiveFrames = 1
                )
            }
        }

        trackedObjects.entries.removeIf { (_, obj) ->
            currentTime - obj.lastSeen > trackingTimeout
        }
    }

    private fun speak(text: String, priority: Boolean = false) {
        if (!isTtsReady) return

        val utteranceId = UUID.randomUUID().toString()

        if (priority) {
            tts?.stop()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } else {
            tts?.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId)
        }

        Log.d(TAG, "🔊 Speaking: $text")
    }

    fun toggleHaptics() {
        enableHaptics = !enableHaptics
        preferences?.edit()?.putBoolean("enable_haptics", enableHaptics)?.apply()

        // ✅ Log the state change clearly
        Log.d(TAG, "⚙️ Haptics toggled: enabled=$enableHaptics")

        speak(if (enableHaptics) "Haptic feedback enabled" else "Haptic feedback disabled")
    }

    fun toggleSpatialAudio() {
        enableSpatialAudio = !enableSpatialAudio
        preferences?.edit()?.putBoolean("enable_spatial_audio", enableSpatialAudio)?.apply()

        Log.d(TAG, "⚙️ Spatial audio toggled: enabled=$enableSpatialAudio")

        speak(if (enableSpatialAudio) "Spatial audio enabled" else "Spatial audio disabled")
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        distanceUnit = unit
        speak("Distance unit set to ${unit.name.lowercase(Locale.US)}")
    }

    private fun rotateBitmap(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap

        val matrix = Matrix()
        matrix.postRotate(rotationDegrees.toFloat())
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun preprocessImage(bitmap: Bitmap): ByteBuffer {
        val resizedBitmap = Bitmap.createScaledBitmap(bitmap, inputSize, inputSize, true)

        val bufferSize = 1 * inputSize * inputSize * 3 * 4
        val byteBuffer = ByteBuffer.allocateDirect(bufferSize)
        byteBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(inputSize * inputSize)
        resizedBitmap.getPixels(intValues, 0, inputSize, 0, 0, inputSize, inputSize)

        var pixel = 0
        for (i in 0 until inputSize) {
            for (j in 0 until inputSize) {
                val value = intValues[pixel++]
                byteBuffer.putFloat(((value shr 16) and 0xFF) / 255.0f)
                byteBuffer.putFloat(((value shr 8) and 0xFF) / 255.0f)
                byteBuffer.putFloat((value and 0xFF) / 255.0f)
            }
        }

        byteBuffer.rewind()
        return byteBuffer
    }

    private fun postProcess(
        output: Array<FloatArray>,
        imageWidth: Int,
        imageHeight: Int
    ): List<Detection> {
        val detections = mutableListOf<Detection>()

        for (i in 0 until outputSize) {
            var maxScore = 0f
            var maxIndex = 0

            for (classIdx in 0 until 80) {
                val score = output[4 + classIdx][i]
                if (score > maxScore) {
                    maxScore = score
                    maxIndex = classIdx
                }
            }

            if (maxScore > confidenceThreshold) {
                val cx = output[0][i] * imageWidth
                val cy = output[1][i] * imageHeight
                val w = output[2][i] * imageWidth
                val h = output[3][i] * imageHeight

                val left = (cx - w / 2).coerceIn(0f, imageWidth.toFloat())
                val top = (cy - h / 2).coerceIn(0f, imageHeight.toFloat())
                val right = (cx + w / 2).coerceIn(0f, imageWidth.toFloat())
                val bottom = (cy + h / 2).coerceIn(0f, imageHeight.toFloat())

                val label = if (maxIndex < labels.size) labels[maxIndex] else "Unknown"

                detections.add(Detection(RectF(left, top, right, bottom), label, maxScore))
            }
        }

        return applyNMS(detections)
    }

    private fun applyNMS(detections: List<Detection>): List<Detection> {
        val sortedDetections = detections.sortedByDescending { it.confidence }
        val selectedDetections = mutableListOf<Detection>()

        for (detection in sortedDetections) {
            var shouldSelect = true
            for (selected in selectedDetections) {
                if (calculateIoU(detection.boundingBox, selected.boundingBox) > iouThreshold) {
                    shouldSelect = false
                    break
                }
            }
            if (shouldSelect) selectedDetections.add(detection)
        }

        return selectedDetections
    }

    private fun calculateIoU(box1: RectF, box2: RectF): Float {
        val intersectionLeft = maxOf(box1.left, box2.left)
        val intersectionTop = maxOf(box1.top, box2.top)
        val intersectionRight = minOf(box1.right, box2.right)
        val intersectionBottom = minOf(box1.bottom, box2.bottom)

        val intersectionWidth = maxOf(0f, intersectionRight - intersectionLeft)
        val intersectionHeight = maxOf(0f, intersectionBottom - intersectionTop)
        val intersectionArea = intersectionWidth * intersectionHeight

        val box1Area = (box1.right - box1.left) * (box1.bottom - box1.top)
        val box2Area = (box2.right - box2.left) * (box2.bottom - box2.top)
        val unionArea = box1Area + box2Area - intersectionArea

        return if (unionArea > 0) intersectionArea / unionArea else 0f
    }

    private fun calculateDistance(boundingBox: RectF, frameWidth: Int, frameHeight: Int): Float {
        return calculateDistanceClassAware(boundingBox, "default", frameHeight)
    }

    /**
     * ✅ CLASS-AWARE DISTANCE CALCULATION
     * Uses real-world object heights for more accurate distance estimation.
     *
     * Formula: distance = (realHeight * focalLength) / pixelHeight
     * Simplified: distance = (realHeight * frameHeight * scaleFactor) / boundingBoxHeight
     */
    private fun calculateDistanceClassAware(
        boundingBox: RectF,
        label: String,
        frameHeight: Int
    ): Float {
        val boxHeight = boundingBox.height()
        if (boxHeight <= 0) return Float.MAX_VALUE

        // Get real-world height for this object class
        val realWorldHeight =
            objectHeightMap[label.lowercase(Locale.US)] ?: objectHeightMap["default"]!!

        // Calibration factor (tuned for typical phone camera ~60° FOV)
        // This represents: focalLength / sensorHeight ratio
        val calibrationFactor = 0.8f

        // Distance estimation using similar triangles
        // When object fills full frame height, it's at ~1m for a 1m tall object
        val distance = (realWorldHeight * frameHeight * calibrationFactor) / boxHeight

        // Clamp to reasonable range (0.3m to 20m)
        return distance.coerceIn(0.3f, 20.0f)
    }

    fun cleanup() {
        tts?.stop()
        tts?.shutdown()
        interpreter?.close()
        gpuDelegate?.close()
        llmGuidance?.cleanup()
        soundPool?.release()  // ✅ Release sound pool
        interpreter = null
        gpuDelegate = null
        tts = null
        llmGuidance = null
        soundPool = null
        latestFrameBitmap = null
        reusableBitmapBuffer = null  // ✅ Clear reusable buffer
        Log.d(TAG, "✅ Cleanup completed")
    }

    interface DetectorListener {
        fun onError(error: String)
        fun onResults(
            results: List<DetectionResult>,
            inferenceTime: Long,
            imageHeight: Int,
            imageWidth: Int
        )
    }

    companion object {
        private const val TAG = "AccessibleDetector"
    }
}

// DATA CLASSES
data class Detection(val boundingBox: RectF, val label: String, val confidence: Float)
data class DetectionResult(val detection: Detection, val distance: Float)
data class EnhancedDetectionResult(
    val detection: Detection,
    val distance: Float,
    val spatialInfo: SpatialInfo,
    val priority: Priority
)

data class SpatialInfo(
    val horizontalPosition: String,
    val verticalPosition: String,
    val proximityLevel: String,
    val distanceMeters: Float,
    val angleFromCenter: Float
)

data class TrackedObject(
    val label: String,
    val position: String,
    var distance: Float,
    var lastSeen: Long,
    val firstSeen: Long,
    var consecutiveFrames: Int
)

// ENUMS
enum class Priority { CRITICAL, HIGH, MEDIUM, LOW }
enum class VibrationPattern { URGENT, MODERATE, GENTLE }
enum class DistanceUnit { METERS, FEET, STEPS }
