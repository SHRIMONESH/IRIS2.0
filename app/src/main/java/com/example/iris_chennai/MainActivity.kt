package com.example.iris_chennai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var overlayView: OverlayView
    private lateinit var objectDetectorHelper: ObjectDetectorHelper
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var gestureDetector: GestureDetector

    private val requiredPermissions = arrayOf(Manifest.permission.CAMERA)
    private val requestCodePermissions = 10

    private var lastErrorTime = 0L
    private val errorLogInterval = 1000L

    // ❌ REMOVED: currentVerbosity - LLM handles this automatically

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Create views programmatically to avoid R class issues
        val rootLayout = androidx.constraintlayout.widget.ConstraintLayout(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            id = android.view.View.generateViewId()
        }

        overlayView = OverlayView(this).apply {
            id = android.view.View.generateViewId()
        }

        // Add views to layout
        rootLayout.addView(previewView)
        rootLayout.addView(overlayView)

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

        setContentView(rootLayout)

        setupGestureControls()
        initializeDetector()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this, requiredPermissions, requestCodePermissions
            )
        }

        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    private fun initializeDetector() {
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
                        overlayView.setResults(results, imageHeight, imageWidth)

                        if (results.isNotEmpty()) {
                            Log.d(TAG, "Detected ${results.size} objects (${inferenceTime}ms)")
                        }
                    }
                }
            }
        )
    }

    // ✅ UPDATED: Simplified gesture controls (LLM handles verbosity/timing)
    private fun setupGestureControls() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {

            // ❌ REMOVED: onDoubleTap (verbosity cycling) - LLM handles automatically

            // ✅ KEPT: Long press for haptic toggle
            override fun onLongPress(e: MotionEvent) {
                toggleHaptics()
            }

            // ❌ REMOVED: onFling (announcement frequency) - LLM handles timing

            // Optional: Single tap for manual distance unit toggle
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                // You can optionally add distance unit cycling here
                // objectDetectorHelper.cycleDistanceUnit()
                return true
            }
        })

        previewView.setOnTouchListener { view, event ->
            view.performClick()
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    // ❌ REMOVED: cycleVerbosity() - LLM handles this

    // ✅ KEPT: Toggle haptics
    private fun toggleHaptics() {
        objectDetectorHelper.toggleHaptics()
    }

    // ❌ REMOVED: adjustAnnouncementFrequency() - LLM handles timing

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
                        detectObjects(imageProxy)
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageAnalyzer
                )
                Log.d(TAG, "✅ Camera started successfully")
                Log.d(TAG, "🤖 LLM-powered voice guidance active")
            } catch (exc: Exception) {
                Log.e(TAG, "❌ Camera binding failed", exc)
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun detectObjects(imageProxy: ImageProxy) {
        try {
            objectDetectorHelper.detect(imageProxy)
        } catch (e: Exception) {
            Log.e(TAG, "Detection exception: ${e.message}", e)
            imageProxy.close()
        }
    }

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
                Log.e(TAG, "❌ Camera permission denied")
                Toast.makeText(this, "Camera permission required for navigation", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        objectDetectorHelper.cleanup()
        Log.d(TAG, "🛑 Navigation assistant stopped")
    }

    companion object {
        private const val TAG = "AccessibleNavigation"
    }
}
