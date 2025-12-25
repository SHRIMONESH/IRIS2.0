package com.example.iris_chennai

import android.content.Context
import android.content.SharedPreferences
import android.graphics.*
import android.os.Build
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
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.*
import kotlin.math.sqrt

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
    private val pixelPerMeter = 234f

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

            Log.d(TAG, "✅ Detection system initialized: ${labels.size} classes, ${inputSize}x${inputSize} input")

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

                // Note: LLMGuidance has its own TTS with utterance listeners
                // This TTS is just for backwards compatibility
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
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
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

        // Store latest bitmap for LLM narration
        latestFrameBitmap = rotatedBitmap

        val imageHeight = rotatedBitmap.height
        val imageWidth = rotatedBitmap.width

        val inputBuffer = preprocessImage(rotatedBitmap)
        val outputArray = Array(1) { Array(84) { FloatArray(outputSize) } }

        try {
            interpreter?.run(inputBuffer, outputArray)

            val detections = postProcess(outputArray[0], imageWidth, imageHeight)

            val enhancedResults = detections.map { detection ->
                val distance = calculateDistance(detection.boundingBox, imageWidth, imageHeight)
                val spatialInfo = calculateSpatialInfo(detection.boundingBox, imageWidth, imageHeight)
                val priority = calculatePriority(detection.label, spatialInfo)
                EnhancedDetectionResult(detection, distance, spatialInfo, priority)
            }

            updateTracking(enhancedResults)

            // ✅ Convert to DetectedObject format for LLM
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

            // ✅ Use LLM for intelligent guidance (handles its own TTS)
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

    private fun calculateSpatialInfo(box: RectF, frameWidth: Int, frameHeight: Int): SpatialInfo {
        val centerX = (box.left + box.right) / 2
        val centerY = (box.top + box.bottom) / 2

        val horizontalPosition = when {
            centerX < frameWidth * 0.25f -> "far left"
            centerX < frameWidth * 0.45f -> "left"
            centerX < frameWidth * 0.55f -> "center"
            centerX < frameWidth * 0.75f -> "right"
            else -> "far right"
        }

        val verticalPosition = when {
            centerY < frameHeight * 0.33f -> "high"
            centerY > frameHeight * 0.67f -> "low"
            else -> "eye level"
        }

        val frameCenterX = frameWidth / 2f
        val frameCenterY = frameHeight.toFloat()
        val dx = centerX - frameCenterX
        val dy = centerY - frameCenterY
        val pixelDistance = sqrt(dx * dx + dy * dy)
        val distanceMeters = pixelDistance / pixelPerMeter

        val proximityLevel = when {
            distanceMeters < 0.5f -> "immediate"
            distanceMeters < 1.5f -> "very close"
            distanceMeters < 3.0f -> "close"
            distanceMeters < 5.0f -> "nearby"
            else -> "distant"
        }

        val angle = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()

        return SpatialInfo(horizontalPosition, verticalPosition, proximityLevel, distanceMeters, angle)
    }

    private fun calculatePriority(label: String, spatialInfo: SpatialInfo): Priority {
        val labelLower = label.lowercase(Locale.US)

        // CRITICAL: Moving vehicles in immediate zone
        if (criticalHazards.contains(labelLower) &&
            spatialInfo.proximityLevel in setOf("immediate", "very close")) {
            return Priority.CRITICAL
        }

        // HIGH: Center obstacles that are close
        if ((navigationObstacles.contains(labelLower) || criticalHazards.contains(labelLower)) &&
            spatialInfo.horizontalPosition.contains("center") &&
            spatialInfo.proximityLevel in setOf("very close", "close")) {
            return Priority.HIGH
        }

        // MEDIUM: Path markers and nearby obstacles
        if (pathMarkers.contains(labelLower) ||
            (navigationObstacles.contains(labelLower) && spatialInfo.proximityLevel == "nearby")) {
            return Priority.MEDIUM
        }

        // LOW: Everything else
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

        // Remove objects that haven't been seen recently
        trackedObjects.entries.removeIf { (_, obj) ->
            currentTime - obj.lastSeen > trackingTimeout
        }
    }

    private fun vibratePattern(pattern: VibrationPattern) {
        if (!enableHaptics) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val effect = when (pattern) {
                VibrationPattern.URGENT -> {
                    VibrationEffect.createWaveform(
                        longArrayOf(0, 200, 100, 200, 100, 200),
                        intArrayOf(0, 255, 0, 255, 0, 255),
                        -1
                    )
                }
                VibrationPattern.MODERATE -> {
                    VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                VibrationPattern.GENTLE -> {
                    VibrationEffect.createWaveform(
                        longArrayOf(0, 100, 100, 100),
                        intArrayOf(0, 100, 0, 100),
                        -1
                    )
                }
            }
            vibrator?.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            when (pattern) {
                VibrationPattern.URGENT -> vibrator?.vibrate(longArrayOf(0, 200, 100, 200, 100, 200), -1)
                VibrationPattern.MODERATE -> vibrator?.vibrate(400)
                VibrationPattern.GENTLE -> vibrator?.vibrate(longArrayOf(0, 100, 100, 100), -1)
            }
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
        speak(if (enableHaptics) "Haptic feedback enabled" else "Haptic feedback disabled")
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        distanceUnit = unit
        speak("Distance unit set to ${unit.name.lowercase(Locale.US)}")
    }

    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap {
        val yBuffer = imageProxy.planes[0].buffer
        val uBuffer = imageProxy.planes[1].buffer
        val vBuffer = imageProxy.planes[2].buffer

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)
        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)

        val yuvImage = YuvImage(nv21, ImageFormat.NV21, imageProxy.width, imageProxy.height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, imageProxy.width, imageProxy.height), 100, out)
        val imageBytes = out.toByteArray()
        return BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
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

    private fun postProcess(output: Array<FloatArray>, imageWidth: Int, imageHeight: Int): List<Detection> {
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
        val centerPointX = frameWidth / 2f
        val centerPointY = frameHeight.toFloat()

        val objectCenterX = (boundingBox.left + boundingBox.right) / 2
        val objectCenterY = (boundingBox.top + boundingBox.bottom) / 2

        val dx = objectCenterX - centerPointX
        val dy = objectCenterY - centerPointY
        val pixelDistance = sqrt(dx * dx + dy * dy)

        return pixelDistance / pixelPerMeter
    }

    fun cleanup() {
        tts?.stop()
        tts?.shutdown()
        interpreter?.close()
        gpuDelegate?.close()
        llmGuidance?.cleanup()
        interpreter = null
        gpuDelegate = null
        tts = null
        llmGuidance = null
        latestFrameBitmap = null
        Log.d(TAG, "✅ Cleanup completed")
    }

    interface DetectorListener {
        fun onError(error: String)
        fun onResults(results: List<DetectionResult>, inferenceTime: Long, imageHeight: Int, imageWidth: Int)
    }

    companion object {
        private const val TAG = "AccessibleDetector"
    }
}

// ═══════════════════════════════════════════════
// DATA CLASSES
// ═══════════════════════════════════════════════

data class Detection(
    val boundingBox: RectF,
    val label: String,
    val confidence: Float
)

data class DetectionResult(
    val detection: Detection,
    val distance: Float
)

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

// ═══════════════════════════════════════════════
// ENUMS
// ═══════════════════════════════════════════════

enum class Priority {
    CRITICAL, HIGH, MEDIUM, LOW
}

enum class VibrationPattern {
    URGENT, MODERATE, GENTLE
}

enum class DistanceUnit {
    METERS, FEET, STEPS
}
