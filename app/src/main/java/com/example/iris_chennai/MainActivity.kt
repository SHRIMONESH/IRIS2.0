package com.example.iris_chennai

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.iris.ConversationManager
import com.example.iris.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var overlayView: OverlayView
    private lateinit var objectDetectorHelper: ObjectDetectorHelper
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var gestureDetector: GestureDetector

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 2: COGNITION UI COMPONENTS
    // ═══════════════════════════════════════════════════════════════
    private lateinit var brain2StatusText: TextView
    private lateinit var brain2TranscriptText: TextView
    private lateinit var brain2ResponseText: TextView

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 3: NAVIGATION UI COMPONENTS
    // ═══════════════════════════════════════════════════════════════
    private lateinit var brain3StatusText: TextView
    private lateinit var brain3DebugText: TextView
    private lateinit var arSurfaceView: GLSurfaceView
    private var blindNavManager: BlindNavManager? = null

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 2: COGNITION COMPONENTS (Gemini + GPS + Voice + LLM)
    // ═══════════════════════════════════════════════════════════════
    private lateinit var voiceManager: VoiceManager
    private lateinit var geminiBrain: GeminiBrain
    private lateinit var conversationManager: ConversationManager
    private lateinit var locationHelper: LocationHelper

    private var currentMode = Mode.DETECTION
    private var isProcessingVoiceCommand = false
    private var lastCapturedFrame: Bitmap? = null

    private enum class Mode {
        DETECTION,  // Brain 1: YOLO object detection + spatial audio + haptics
        VOICE,      // Brain 2: Cognition (Gemini + GPS + Voice + Scene Description)
        NAVIGATION  // Brain 3: BlindNav (ARCore + Turn Detection + Voice Guidance)
    }

    // Required permissions for both brains
    private val requiredPermissions = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    private val requestCodePermissions = 10

    private var lastErrorTime = 0L
    private val errorLogInterval = 1000L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Create views programmatically
        val rootLayout = androidx.constraintlayout.widget.ConstraintLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            id = android.view.View.generateViewId()
        }

        overlayView = OverlayView(this).apply {
            id = android.view.View.generateViewId()
        }

        // ✅ Brain 2 Status UI - Simple Text Display
        brain2StatusText = TextView(this).apply {
            id = android.view.View.generateViewId()
            text = "🔇 Voice Mode Inactive"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC000000"))
            setPadding(24, 16, 24, 16)
            gravity = Gravity.CENTER
            visibility = android.view.View.GONE
        }

        brain2TranscriptText = TextView(this).apply {
            id = android.view.View.generateViewId()
            text = ""
            textSize = 16f
            setTextColor(Color.parseColor("#4CAF50")) // Green for user input
            setBackgroundColor(Color.parseColor("#CC000000"))
            setPadding(24, 16, 24, 16)
            visibility = android.view.View.GONE
        }

        brain2ResponseText = TextView(this).apply {
            id = android.view.View.generateViewId()
            text = ""
            textSize = 16f
            setTextColor(Color.parseColor("#2196F3")) // Blue for IRIS response
            setBackgroundColor(Color.parseColor("#CC000000"))
            setPadding(24, 16, 24, 16)
            visibility = android.view.View.GONE
        }

        // ✅ Brain 3 Navigation UI - Status and Debug
        brain3StatusText = TextView(this).apply {
            id = android.view.View.generateViewId()
            text = "🧭 Navigation Mode"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC1565C0"))
            setPadding(24, 16, 24, 16)
            gravity = Gravity.CENTER
            visibility = android.view.View.GONE
        }

        brain3DebugText = TextView(this).apply {
            id = android.view.View.generateViewId()
            text = "DEBUG ▾"
            textSize = 13f
            setTextColor(Color.GREEN)
            setBackgroundColor(Color.parseColor("#66000000"))
            setPadding(20, 20, 20, 20)
            visibility = android.view.View.GONE
        }

        // ✅ Brain 3 AR Surface View (GLSurfaceView for ARCore)
        arSurfaceView = GLSurfaceView(this).apply {
            id = android.view.View.generateViewId()
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            visibility = android.view.View.GONE
        }

        // Add views to layout
        rootLayout.addView(previewView)
        rootLayout.addView(overlayView)
        rootLayout.addView(arSurfaceView)
        rootLayout.addView(brain2StatusText)
        rootLayout.addView(brain2TranscriptText)
        rootLayout.addView(brain2ResponseText)
        rootLayout.addView(brain3StatusText)
        rootLayout.addView(brain3DebugText)

        // Set layout constraints
        val previewParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT
        )
        previewView.layoutParams = previewParams

        val overlayParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT
        )
        overlayView.layoutParams = overlayParams

        // Brain 2 UI Layout
        val statusParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        )
        statusParams.topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
        brain2StatusText.layoutParams = statusParams

        val transcriptParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        )
        transcriptParams.topToBottom = brain2StatusText.id
        transcriptParams.topMargin = 16
        brain2TranscriptText.layoutParams = transcriptParams

        val responseParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        )
        responseParams.topToBottom = brain2TranscriptText.id
        responseParams.topMargin = 8
        brain2ResponseText.layoutParams = responseParams

        // Brain 3 UI Layout
        val arParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT
        )
        arSurfaceView.layoutParams = arParams

        val brain3StatusParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        )
        brain3StatusParams.topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
        brain3StatusText.layoutParams = brain3StatusParams

        val brain3DebugParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.WRAP_CONTENT
        )
        brain3DebugParams.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
        brain3DebugText.layoutParams = brain3DebugParams

        setContentView(rootLayout)

        setupGestureControls()
        initializeBrain1()
        initializeBrain2()
        initializeBrain3()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this, requiredPermissions, requestCodePermissions
            )
        }

        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 1: DETECTION INITIALIZATION
    // ═══════════════════════════════════════════════════════════════

    private fun initializeBrain1() {
        objectDetectorHelper = ObjectDetectorHelper(
            context = this,
            objectDetectorListener = object : ObjectDetectorHelper.DetectorListener {
                override fun onError(error: String) {
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastErrorTime > errorLogInterval) {
                        Log.e(TAG, "Detection Error: $error")
                        lastErrorTime = currentTime
                    }
                }

                override fun onResults(
                    results: List<DetectionResult>,
                    inferenceTime: Long,
                    imageHeight: Int,
                    imageWidth: Int
                ) {
                    runOnUiThread {
                        if (currentMode == Mode.DETECTION) {
                            overlayView.setResults(results, imageHeight, imageWidth)

                            if (results.isNotEmpty()) {
                                Log.d(TAG, "Detected ${results.size} objects (${inferenceTime}ms)")
                            }
                        }
                    }
                }
            }
        )
        Log.d(TAG, "✅ Brain 1: Detection initialized")
    }

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 2: COGNITION INITIALIZATION (Gemini + GPS + Voice + LLM)
    // ═══════════════════════════════════════════════════════════════

    private fun initializeBrain2() {
        try {
            // Initialize VoiceManager
            voiceManager = VoiceManager(
                context = this,
                onListeningStateChanged = { isListening ->
                    runOnUiThread {
                        brain2StatusText.text = if (isListening) {
                            "🎤 Listening..."
                        } else {
                            "🔇 Standby"
                        }
                        brain2StatusText.setBackgroundColor(
                            if (isListening)
                                Color.parseColor("#CC1B5E20") // Green bg
                            else
                                Color.parseColor("#CC000000") // Black bg
                        )
                        Log.d(TAG, "Voice Status: ${brain2StatusText.text}")
                    }
                },
                onSpeechResult = { spokenText ->
                    runOnUiThread {
                        brain2TranscriptText.text = "👤 You: $spokenText"
                        brain2TranscriptText.visibility = android.view.View.VISIBLE
                    }
                    Log.d(TAG, "User said: $spokenText")
                    handleVoiceCommand(spokenText)
                },
                onError = { error ->
                    runOnUiThread {
                        brain2StatusText.text = "❌ Error: $error"
                        brain2StatusText.setBackgroundColor(Color.parseColor("#CCB71C1C"))
                        Toast.makeText(this, "Voice: $error", Toast.LENGTH_SHORT).show()
                        Log.e(TAG, "Voice error: $error")
                    }
                }
            )

            // Initialize GeminiBrain (OpenRouter/Gemini 3 Flash)
            geminiBrain = GeminiBrain()

            // Initialize ConversationManager
            conversationManager = ConversationManager(geminiBrain)

            // Initialize LocationHelper for GPS context
            locationHelper = LocationHelper(
                context = this,
                onLocationUpdate = { locationInfo ->
                    // Update conversation manager with new location
                    conversationManager.setLocationContext(locationInfo)

                    // Update UI with location if in voice mode
                    runOnUiThread {
                        if (currentMode == Mode.VOICE) {
                            val currentText = brain2StatusText.text.toString()
                            if (!currentText.contains("🎤") && !currentText.contains("⏳")) {
                                brain2StatusText.text = "📍 ${locationInfo.locality}"
                            }
                        }
                    }

                    Log.d(TAG, "📍 Location updated: ${locationInfo.locality}, ${locationInfo.city}")
                }
            )

            Log.d(TAG, "✅ Brain 2: Cognition initialized (Gemini + GPS + Voice)")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to initialize Brain 2: Cognition", e)
            Toast.makeText(this, "Voice/GPS mode not available", Toast.LENGTH_SHORT).show()
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 3: NAVIGATION INITIALIZATION (ARCore + BlindNav)
    // Lazy initialization - only initializes when Brain 3 is first activated
    // ═══════════════════════════════════════════════════════════════

    private var brain3Initialized = false

    private fun initializeBrain3() {
        // Brain 3 uses lazy initialization - will be fully initialized when activated
        Log.d(TAG, "✅ Brain 3: Navigation prepared (will initialize on first use)")
    }

    private fun ensureBrain3Initialized(): Boolean {
        if (brain3Initialized) return true
        
        return try {
            blindNavManager = BlindNavManager(
                context = this,
                onStatusUpdate = { status ->
                    runOnUiThread {
                        brain3StatusText.text = status
                    }
                },
                onDebugUpdate = { debug ->
                    runOnUiThread {
                        brain3DebugText.text = debug
                    }
                }
            )

            // Set the renderer for AR surface
            arSurfaceView.setRenderer(blindNavManager)
            arSurfaceView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

            // Initialize ARCore
            if (blindNavManager?.initialize() == true) {
                Log.d(TAG, "✅ Brain 3: Navigation initialized (ARCore + ElevenLabs)")
                brain3Initialized = true
                true
            } else {
                Log.w(TAG, "⚠️ Brain 3: ARCore not available")
                Toast.makeText(this, "ARCore not available on this device", Toast.LENGTH_LONG).show()
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to initialize Brain 3: ${e.message}", e)
            Toast.makeText(this, "Navigation mode not available", Toast.LENGTH_SHORT).show()
            blindNavManager = null
            false
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // VOLUME BUTTON CONTROL (Brain Mode Switching)
    // ═══════════════════════════════════════════════════════════════

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = event.action
        val keyCode = event.keyCode

        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    // Toggle between Detection and Voice modes
                    if (currentMode == Mode.NAVIGATION) {
                        // If in navigation, go back to detection first
                        deactivateBrain3()
                        currentMode = Mode.DETECTION
                        Toast.makeText(this, "👁️ Detection Mode", Toast.LENGTH_SHORT).show()
                    } else {
                        toggleBrain1And2()
                    }
                }
                return true
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    // Activate/use Brain 3 Navigation
                    handleVolumeUp()
                }
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
    }

    private fun handleVolumeUp() {
        if (currentMode == Mode.NAVIGATION) {
            // Already in navigation mode - handle navigation action
            blindNavManager?.handleVolumeUp()
        } else {
            // Switch to navigation mode
            activateBrain3()
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // MODE SWITCHING LOGIC
    // ═══════════════════════════════════════════════════════════════

    private fun toggleBrain1And2() {
        currentMode = when (currentMode) {
            Mode.DETECTION -> {
                activateBrain2()
                Mode.VOICE
            }
            Mode.VOICE -> {
                activateBrain1()
                Mode.DETECTION
            }
            Mode.NAVIGATION -> {
                // Should not happen, handled above
                Mode.DETECTION
            }
        }
    }

    private fun toggleBrainMode() {
        currentMode = when (currentMode) {
            Mode.DETECTION -> {
                activateBrain2()
                Mode.VOICE
            }
            Mode.VOICE -> {
                activateBrain1()
                Mode.DETECTION
            }
            Mode.NAVIGATION -> {
                deactivateBrain3()
                Mode.DETECTION
            }
        }
    }

    private fun activateBrain2() {
        Log.d(TAG, "🧠 Activating Brain 2: Cognition Mode")

        // Pause Brain 1
        overlayView.clear()
        overlayView.visibility = android.view.View.GONE

        // Show Brain 2 UI
        brain2StatusText.visibility = android.view.View.VISIBLE
        brain2StatusText.text = "📍 Getting location..."
        brain2StatusText.setBackgroundColor(Color.parseColor("#CCF57C00"))

        brain2TranscriptText.visibility = android.view.View.VISIBLE
        brain2TranscriptText.text = "Initializing GPS..."

        brain2ResponseText.visibility = android.view.View.VISIBLE
        brain2ResponseText.text = ""

        // Get current location first
        locationHelper.getLastKnownLocation { locationInfo ->
            runOnUiThread {
                if (locationInfo != null) {
                    // Update conversation manager with location
                    conversationManager.setLocationContext(locationInfo)

                    // Update UI
                    brain2StatusText.text = "📍 ${locationInfo.locality} | 🎤 Ready"
                    brain2StatusText.setBackgroundColor(Color.parseColor("#CC1565C0"))
                    brain2TranscriptText.text = "Waiting for your question..."

                    Log.d(TAG, "✅ Location acquired: ${locationInfo.fullAddress}")

                    // Start voice with location context
                    lifecycleScope.launch {
                        withContext(Dispatchers.Main) {
                            voiceManager.speak(
                                "Voice mode activated. I can see the scene and know your location in ${locationInfo.locality}. How can I help you?",
                                autoListenAfter = true
                            )
                        }
                    }
                } else {
                    // Location still acquiring (not necessarily unavailable)
                    brain2StatusText.text = "📍 GPS acquiring... | 🎤 Ready"
                    brain2StatusText.setBackgroundColor(Color.parseColor("#CCFF6F00"))
                    brain2TranscriptText.text = "Location updating. Vision guidance active."

                    Log.w(TAG, "⚠️ Location still acquiring, continuing with vision")

                    // Start voice without location context
                    lifecycleScope.launch {
                        withContext(Dispatchers.Main) {
                            voiceManager.speak(
                                "Voice mode activated. I can see the scene. Location is being acquired.",
                                autoListenAfter = true
                            )
                        }
                    }
                }
            }
        }

        // Start continuous location updates
        locationHelper.startLocationUpdates()

        // Capture current frame for LLM context
        captureFrameForVoiceMode()

        Toast.makeText(this, "🧠 Cognition Mode - Press Vol Down to return", Toast.LENGTH_SHORT).show()
    }

    private fun activateBrain1() {
        Log.d(TAG, "👁️ Activating Brain 1: Detection Mode")

        // Stop Brain 2: Cognition
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        locationHelper.stopLocationUpdates()

        conversationManager.clearConversation()
        lastCapturedFrame?.recycle()
        lastCapturedFrame = null

        // Hide Brain 2 UI
        brain2StatusText.visibility = android.view.View.GONE
        brain2TranscriptText.visibility = android.view.View.GONE
        brain2ResponseText.visibility = android.view.View.GONE

        // Restart Brain 1
        overlayView.visibility = android.view.View.VISIBLE

        Toast.makeText(this, "👁️ Detection Mode Active", Toast.LENGTH_SHORT).show()
    }

    // ═══════════════════════════════════════════════════════════════
    // BRAIN 3: NAVIGATION ACTIVATION/DEACTIVATION
    // ═══════════════════════════════════════════════════════════════

    private fun activateBrain3() {
        Log.d(TAG, "🧭 Activating Brain 3: Navigation Mode")

        // Lazy initialize Brain 3 on first use
        if (!ensureBrain3Initialized()) {
            Log.e(TAG, "❌ Cannot activate Brain 3 - initialization failed")
            return
        }

        // Stop any active Brain 1 or 2
        if (currentMode == Mode.VOICE) {
            voiceManager.stopListening()
            voiceManager.stopSpeaking()
            locationHelper.stopLocationUpdates()
            conversationManager.clearConversation()
        }

        // Hide Brain 1 & 2 UI
        overlayView.visibility = android.view.View.GONE
        previewView.visibility = android.view.View.GONE
        brain2StatusText.visibility = android.view.View.GONE
        brain2TranscriptText.visibility = android.view.View.GONE
        brain2ResponseText.visibility = android.view.View.GONE

        // Show Brain 3 UI
        arSurfaceView.visibility = android.view.View.VISIBLE
        brain3StatusText.visibility = android.view.View.VISIBLE
        brain3DebugText.visibility = android.view.View.VISIBLE
        brain3StatusText.text = "🧭 Navigation Mode | Press Vol Up to mark origin"

        // Resume ARCore
        arSurfaceView.onResume()
        blindNavManager?.resume()

        currentMode = Mode.NAVIGATION
        Toast.makeText(this, "🧭 Navigation Mode - Vol Up: Mark/Guide | Vol Down: Exit", Toast.LENGTH_LONG).show()
    }

    private fun deactivateBrain3() {
        Log.d(TAG, "🛑 Deactivating Brain 3: Navigation Mode")

        // Pause ARCore
        arSurfaceView.onPause()
        blindNavManager?.pause()

        // Hide Brain 3 UI
        arSurfaceView.visibility = android.view.View.GONE
        brain3StatusText.visibility = android.view.View.GONE
        brain3DebugText.visibility = android.view.View.GONE

        // Show Brain 1 UI (default mode)
        previewView.visibility = android.view.View.VISIBLE
        overlayView.visibility = android.view.View.VISIBLE

        Toast.makeText(this, "👁️ Detection Mode Active", Toast.LENGTH_SHORT).show()
    }

    // ═══════════════════════════════════════════════════════════════
    // VOICE COMMAND PROCESSING
    // ═══════════════════════════════════════════════════════════════

    private fun handleVoiceCommand(command: String) {
        if (isProcessingVoiceCommand) {
            Log.d(TAG, "Already processing a command, ignoring: $command")
            return
        }

        isProcessingVoiceCommand = true

        // ✅ Update UI - Processing
        runOnUiThread {
            brain2StatusText.text = "⏳ Processing..."
            brain2StatusText.setBackgroundColor(Color.parseColor("#CCF57C00"))
        }

        lifecycleScope.launch {
            try {
                // Ensure we have a fresh frame
                if (lastCapturedFrame == null || lastCapturedFrame!!.isRecycled) {
                    captureFrameForVoiceMode()
                    kotlinx.coroutines.delay(200)
                }

                // Get response from LLM (with location context if available)
                val response = conversationManager.getResponse(command)

                withContext(Dispatchers.Main) {
                    if (response.startsWith("Error:")) {
                        brain2StatusText.text = "❌ Error"
                        brain2StatusText.setBackgroundColor(Color.parseColor("#CCB71C1C"))
                        brain2ResponseText.text = "🤖 IRIS: $response"

                        Toast.makeText(this@MainActivity, response, Toast.LENGTH_LONG).show()
                        voiceManager.speak("Sorry, I encountered an error. Please try again.", true)
                    } else {
                        // ✅ Get current location for status display
                        val locationInfo = locationHelper.getCurrentLocationInfo()
                        val locationText = if (locationInfo != null) {
                            "📍 ${locationInfo.locality}"
                        } else {
                            "🔊 Speaking"
                        }

                        brain2StatusText.text = locationText
                        brain2StatusText.setBackgroundColor(Color.parseColor("#CC1565C0"))
                        brain2ResponseText.text = "🤖 IRIS: $response"

                        // Speak the response (will auto-listen after)
                        voiceManager.speak(response, autoListenAfter = true)
                        Log.d(TAG, "IRIS: ${response.take(100)}...")
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error processing voice command", e)
                withContext(Dispatchers.Main) {
                    brain2StatusText.text = "❌ Error"
                    brain2ResponseText.text = "🤖 IRIS: Error - ${e.message}"
                    voiceManager.speak("Sorry, something went wrong. Please try again.", true)
                }
            } finally {
                isProcessingVoiceCommand = false
            }
        }
    }

    private fun captureFrameForVoiceMode() {
        Log.d(TAG, "📸 Capturing frame for voice context...")
    }

    // ═══════════════════════════════════════════════════════════════
    // GESTURE CONTROLS (existing features preserved)
    // ═══════════════════════════════════════════════════════════════

    private fun setupGestureControls() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                if (currentMode == Mode.DETECTION) {
                    toggleHaptics()
                }
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                return true
            }
        })

        previewView.setOnTouchListener { view, event ->
            view.performClick()
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun toggleHaptics() {
        objectDetectorHelper.toggleHaptics()
    }

    // ═══════════════════════════════════════════════════════════════
    // CAMERA SETUP
    // ═══════════════════════════════════════════════════════════════

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setTargetResolution(Size(640, 640))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        processFrame(imageProxy)
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalyzer
                )
                Log.d(TAG, "✅ Camera started successfully")
                Log.d(TAG, "🤖 Triple Brain System Ready")
                Log.d(TAG, "📌 Press Volume Down to toggle modes")
            } catch (exc: Exception) {
                Log.e(TAG, "❌ Camera binding failed", exc)
            }

        }, ContextCompat.getMainExecutor(this))
    }

    // ═══════════════════════════════════════════════════════════════
    // FRAME PROCESSING (Triple Brain Logic)
    // ═══════════════════════════════════════════════════════════════

    private fun processFrame(imageProxy: ImageProxy) {
        try {
            when (currentMode) {
                Mode.DETECTION -> {
                    objectDetectorHelper.detect(imageProxy)
                }
                Mode.VOICE -> {
                    if (lastCapturedFrame == null || lastCapturedFrame!!.isRecycled) {
                        val bitmap = imageProxy.toBitmap()
                        lastCapturedFrame = bitmap.copy(
                            bitmap.config ?: Bitmap.Config.ARGB_8888,
                            true
                        )
                        conversationManager.setContextImage(lastCapturedFrame!!)
                        Log.d(TAG, "✅ Frame captured for voice mode")
                    }
                    imageProxy.close()
                }
                Mode.NAVIGATION -> {
                    // Brain 3 uses ARCore camera, not CameraX
                    // Just close the imageProxy
                    imageProxy.close()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Frame processing error: ${e.message}", e)
            try {
                imageProxy.close()
            } catch (closeException: Exception) {
                Log.e(TAG, "Failed to close imageProxy", closeException)
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // PERMISSIONS
    // ═══════════════════════════════════════════════════════════════

    private fun allPermissionsGranted() = requiredPermissions.all {
        ContextCompat.checkSelfPermission(baseContext, it) == PackageManager.PERMISSION_GRANTED
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestCodePermissions) {
            if (allPermissionsGranted()) {
                startCamera()
            } else {
                Log.e(TAG, "❌ Permissions denied")
                Toast.makeText(this, "Camera, microphone & location required", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LIFECYCLE & CLEANUP
    // ═══════════════════════════════════════════════════════════════

    override fun onResume() {
        super.onResume()
        if (currentMode == Mode.NAVIGATION && brain3Initialized) {
            blindNavManager?.resume()
            arSurfaceView.onResume()
        }
    }

    override fun onPause() {
        super.onPause()
        if (currentMode == Mode.VOICE) {
            voiceManager.stopListening()
            voiceManager.stopSpeaking()
        }
        if (currentMode == Mode.NAVIGATION && brain3Initialized) {
            arSurfaceView.onPause()
            blindNavManager?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        cameraExecutor.shutdown()
        objectDetectorHelper.cleanup()

        try {
            voiceManager.cleanup()
            conversationManager.clearConversation()
            geminiBrain.clearCache()
            locationHelper.stopLocationUpdates()
            lastCapturedFrame?.recycle()
            lastCapturedFrame = null
            
            // Brain 3 cleanup
            blindNavManager?.cleanup()
            blindNavManager = null
        } catch (e: Exception) {
            Log.e(TAG, "Cleanup error", e)
        }

        Log.d(TAG, "🛑 Triple Brain System Shutdown Complete")
    }

    companion object {
        private const val TAG = "IRIS_TripleBrain"
    }
}
