package com.example.iris_chennai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.ar.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Locale
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/**
 * ═══════════════════════════════════════════════════════════════
 * 🧭 BRAIN 3: BLINDNAV MANAGER
 * AR-based navigation system for visually impaired users
 * 
 * Features:
 * - Origin marking with ARCore pose tracking
 * - Automatic turn detection (45°-135°)
 * - Stack-based navigation for backtracking
 * - Voice guidance with ElevenLabs + Android TTS fallback
 * - Multi-language support (English, Hindi, Tamil)
 * ═══════════════════════════════════════════════════════════════
 */
class BlindNavManager(
    private val context: Context,
    private val onStatusUpdate: (String) -> Unit,
    private val onDebugUpdate: (String) -> Unit
) : GLSurfaceView.Renderer, TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "BlindNav"
        
        // Navigation thresholds
        private const val TURN_REACHED_THRESHOLD = 0.8f
        private const val ORIGIN_REACHED_THRESHOLD = 0.5f
    }

    // ═══════════════════════════════════════════════════════════════
    // AR Components
    // ═══════════════════════════════════════════════════════════════
    
    private var arSession: Session? = null
    private val backgroundRenderer = ARBackgroundRenderer()
    
    @Volatile
    private var lastCamera: Camera? = null
    
    // ═══════════════════════════════════════════════════════════════
    // Navigation State
    // ═══════════════════════════════════════════════════════════════
    
    private var originMarked = false
    private val originStack = mutableListOf<Pose>()
    private var lastPose: Pose? = null
    
    // Turn detection
    private var turnAccumulated = 0f
    private var isTurning = false
    private var turnHeadingYaw = 0f
    private var turnOriginPose: Pose? = null
    private var suppressNextTurn = false
    
    // Debug values
    private var dbgYaw = "-"
    private var dbgTurn = "NONE"
    private var dbgWalk = "-"
    private var dbgStack = "0"
    
    // ═══════════════════════════════════════════════════════════════
    // TTS Components
    // ═══════════════════════════════════════════════════════════════
    
    private var tts: TextToSpeech? = null
    private var elevenTTS: ElevenLabsTTS? = null
    private var currentLanguage = "EN" // EN, HI, TA
    private var currentGender = "MALE"
    
    // ElevenLabs API Key (from BuildConfig or hardcoded fallback)
    private val elevenLabsApiKey = "sk_2f6d6fe1ad2d5fad6fed91f316ef3b14cd77ab4f01e3e50b"
    
    // ═══════════════════════════════════════════════════════════════
    // Initialization
    // ═══════════════════════════════════════════════════════════════
    
    fun initialize(): Boolean {
        return try {
            // Initialize Android TTS as fallback
            tts = TextToSpeech(context, this)
            
            // Initialize ElevenLabs TTS
            elevenTTS = ElevenLabsTTS(context, elevenLabsApiKey)
            
            // Check if ARCore is available
            val availability = ArCoreApk.getInstance().checkAvailability(context)
            if (availability.isTransient) {
                // ARCore is checking, we'll try anyway
                Log.d(TAG, "ARCore availability is transient, attempting initialization...")
            }
            
            // Initialize ARCore session
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) 
                == PackageManager.PERMISSION_GRANTED) {
                arSession = Session(context)
                Log.d(TAG, "✅ ARCore session initialized")
                true
            } else {
                Log.e(TAG, "❌ Camera permission not granted")
                false
            }
        } catch (e: com.google.ar.core.exceptions.UnavailableException) {
            Log.e(TAG, "❌ ARCore not available: ${e.message}", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to initialize BlindNav: ${e.message}", e)
            false
        }
    }
    
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            Log.d(TAG, "✅ Android TTS initialized")
        }
    }
    
    // ═══════════════════════════════════════════════════════════════
    // GLSurfaceView.Renderer Implementation
    // ═══════════════════════════════════════════════════════════════
    
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        backgroundRenderer.createOnGlThread()
        arSession?.setCameraTextureName(backgroundRenderer.getTextureId())
    }
    
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        arSession?.setDisplayGeometry(0, width, height)
    }
    
    override fun onDrawFrame(gl: GL10?) {
        val frame = arSession?.update() ?: return
        val camera = frame.camera
        lastCamera = camera
        
        // Detect turns silently while walking
        detectSilentTurn(camera.pose)
        
        // Render camera background
        backgroundRenderer.draw(frame)
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Navigation Controls (Volume Up Handler)
    // ═══════════════════════════════════════════════════════════════
    
    fun handleVolumeUp(): Boolean {
        val camera = lastCamera
        if (camera == null || camera.trackingState != TrackingState.TRACKING) {
            speak("Tracking not ready. Please move your phone slowly.")
            return true
        }
        
        if (!originMarked) {
            // Mark origin
            originStack.clear()
            originStack.add(camera.pose)
            originMarked = true
            dbgStack = originStack.size.toString()
            dbgTurn = "ORIGIN MARKED"
            updateDebug()
            
            speak(localizedInstruction(
                "Origin marked. Walk freely, I will track your turns.",
                "शुरुआत बिंदु चिन्हित। आप घूमें, मैं रास्ता याद रखूँगा।",
                "ஆரம்ப இடம் குறிக்கப்பட்டது. நடங்கள், நான் திருப்பங்களை நினைவில் வைப்பேன்."
            ))
            onStatusUpdate("📍 Origin Marked | Walk freely")
        } else {
            // Get guidance back
            val target = originStack.last()
            val dist = distanceBetween(target, camera.pose)
            
            when {
                // Reached actual origin
                originStack.size == 1 && dist < ORIGIN_REACHED_THRESHOLD -> {
                    dbgTurn = "ORIGIN REACHED"
                    updateDebug()
                    speak(localizedInstruction(
                        "You have reached the origin. Navigation complete.",
                        "आप मूल स्थान पर पहुँच गए हैं।",
                        "நீங்கள் ஆரம்ப இடத்தை அடைந்துவிட்டீர்கள்."
                    ))
                    onStatusUpdate("✅ Origin Reached!")
                    
                    // Reset for next navigation
                    originMarked = false
                    originStack.clear()
                }
                
                // Reached a turn point
                dist < TURN_REACHED_THRESHOLD && originStack.size > 1 -> {
                    originStack.removeLast()
                    dbgStack = originStack.size.toString()
                    dbgTurn = "TURN POPPED"
                    suppressNextTurn = true
                    updateDebug()
                    
                    speak(localizedInstruction(
                        "Turn point reached. ${originStack.size} turns remaining.",
                        "मोड़ बिंदु पहुँचा। ${originStack.size} मोड़ बाकी।",
                        "திருப்ப புள்ளி அடையப்பட்டது. ${originStack.size} திருப்பங்கள் மீதமுள்ளன."
                    ))
                    onStatusUpdate("🔄 Turn Point | ${originStack.size} remaining")
                }
                
                // Give guidance
                else -> {
                    val instruction = guidanceToOrigin(target, camera.pose)
                    val distStr = "%.1f".format(dist)
                    
                    speak(localizedInstruction(
                        "$instruction. Distance $distStr meters.",
                        "$instruction। दूरी $distStr मीटर।",
                        "$instruction. தூரம் $distStr மீட்டர்."
                    ))
                    onStatusUpdate("🧭 $instruction | ${distStr}m")
                }
            }
        }
        
        return true
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Language Toggle (Volume Down Long Press in Nav Mode)
    // ═══════════════════════════════════════════════════════════════
    
    fun toggleLanguage() {
        currentLanguage = when (currentLanguage) {
            "EN" -> "HI"
            "HI" -> "TA"
            else -> "EN"
        }
        
        val langName = when (currentLanguage) {
            "EN" -> "English"
            "HI" -> "हिंदी"
            else -> "தமிழ்"
        }
        
        speak(langName)
        onStatusUpdate("🌐 Language: $langName")
        Log.d(TAG, "Language switched to: $currentLanguage")
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Silent Turn Detection (runs every frame)
    // ═══════════════════════════════════════════════════════════════
    
    private fun detectSilentTurn(current: Pose) {
        val prev = lastPose ?: run {
            lastPose = current
            return
        }
        
        val yawNow = yawFromPose(current)
        val yawPrev = yawFromPose(prev)
        
        var deltaYaw = yawNow - yawPrev
        if (deltaYaw > 180f) deltaYaw -= 360f
        if (deltaYaw < -180f) deltaYaw += 360f
        
        dbgYaw = "${"%.1f".format(deltaYaw)}°"
        
        // Detect rotation
        if (abs(deltaYaw) > 2f) {
            turnAccumulated += deltaYaw
            isTurning = true
            dbgTurn = "ROTATING ${"%.1f".format(turnAccumulated)}°"
            updateDebug()
        }
        
        // Rotation stopped
        if (isTurning && abs(deltaYaw) < 1f) {
            val absTurn = abs(turnAccumulated)
            
            // Ignore alignment turns after popping
            if (absTurn in 45f..135f && suppressNextTurn) {
                dbgTurn = "ALIGNMENT (ignored)"
                suppressNextTurn = false
                turnAccumulated = 0f
                isTurning = false
                updateDebug()
                lastPose = current
                return
            }
            
            // Valid turn detected
            if (absTurn in 45f..135f) {
                turnHeadingYaw = yawFromPose(current)
                turnOriginPose = current
                dbgTurn = "TURN LOCKED"
            } else {
                dbgTurn = "ROTATION IGNORED"
                turnOriginPose = null
            }
            
            turnAccumulated = 0f
            isTurning = false
            updateDebug()
        }
        
        // Confirm turn after walking forward
        if (turnOriginPose != null) {
            val dx = current.tx() - turnOriginPose!!.tx()
            val dz = current.tz() - turnOriginPose!!.tz()
            
            val fx = -sin(Math.toRadians(turnHeadingYaw.toDouble())).toFloat()
            val fz = -cos(Math.toRadians(turnHeadingYaw.toDouble())).toFloat()
            
            val forwardDist = dx * fx + dz * fz
            dbgWalk = "${"%.2f".format(forwardDist)} m"
            
            if (forwardDist > TURN_REACHED_THRESHOLD) {
                originStack.add(turnOriginPose!!)
                dbgStack = originStack.size.toString()
                dbgTurn = "TURN ADDED"
                turnOriginPose = null
                updateDebug()
                Log.d(TAG, "📌 Turn added to stack. Total: ${originStack.size}")
            }
        } else {
            dbgWalk = "-"
        }
        
        lastPose = current
    }
    
    private fun yawFromPose(pose: Pose): Float {
        val z = pose.getZAxis()
        return Math.toDegrees(atan2(z[0].toDouble(), z[2].toDouble())).toFloat()
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Navigation Guidance
    // ═══════════════════════════════════════════════════════════════
    
    private fun guidanceToOrigin(origin: Pose, camera: Pose): String {
        val dx = origin.tx() - camera.tx()
        val dz = origin.tz() - camera.tz()
        
        val cameraZ = camera.getZAxis()
        val fx = -cameraZ[0]
        val fz = -cameraZ[2]
        
        val tx = dx / hypot(dx, dz)
        val tz = dz / hypot(dx, dz)
        val fxl = fx / hypot(fx, fz)
        val fzl = fz / hypot(fx, fz)
        
        val dot = fxl * tx + fzl * tz
        val cross = fxl * tz - fzl * tx
        val angle = Math.toDegrees(atan2(cross, dot).toDouble())
        
        return when {
            angle in -15.0..15.0 -> localizedInstruction("Go straight", "सीधे चलें", "நேராக செல்லுங்கள்")
            angle in 15.0..45.0 -> localizedInstruction("Turn slightly right", "थोड़ा दाएँ मुड़ें", "சற்று வலது புறம் திரும்புங்கள்")
            angle in -45.0..-15.0 -> localizedInstruction("Turn slightly left", "थोड़ा बाएँ मुड़ें", "சற்று இடது புறம் திரும்புங்கள்")
            angle in 45.0..135.0 -> localizedInstruction("Turn right", "दाएँ मुड़ें", "வலது புறம் திரும்புங்கள்")
            angle in -135.0..-45.0 -> localizedInstruction("Turn left", "बाएँ मुड़ें", "இடது புறம் திரும்புங்கள்")
            else -> localizedInstruction("Turn back", "पीछे मुड़ें", "திரும்பிச் செல்லுங்கள்")
        }
    }
    
    private fun distanceBetween(p1: Pose, p2: Pose): Float {
        val dx = p1.tx() - p2.tx()
        val dy = p1.ty() - p2.ty()
        val dz = p1.tz() - p2.tz()
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Speech Output
    // ═══════════════════════════════════════════════════════════════
    
    private fun speak(text: String) {
        // Try ElevenLabs first, fallback to Android TTS
        elevenTTS?.speak(text, currentLanguage, ElevenLabsTTS.PRIORITY_NORMAL) {
            // Fallback to Android TTS
            tts?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "iris_nav")
        }
    }
    
    private fun localizedInstruction(en: String, hi: String, ta: String): String {
        return when (currentLanguage) {
            "HI" -> hi
            "TA" -> ta
            else -> en
        }
    }
    
    private fun updateDebug() {
        val debug = "Yaw: $dbgYaw | Turn: $dbgTurn | Walk: $dbgWalk | Stack: $dbgStack"
        onDebugUpdate(debug)
        Log.d(TAG, debug)
    }
    
    // ═══════════════════════════════════════════════════════════════
    // Lifecycle
    // ═══════════════════════════════════════════════════════════════
    
    fun resume() {
        try {
            arSession?.resume()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to resume ARCore", e)
        }
    }
    
    fun pause() {
        arSession?.pause()
    }
    
    fun cleanup() {
        arSession?.close()
        arSession = null
        tts?.shutdown()
        tts = null
        elevenTTS?.shutdown()
        elevenTTS = null
        originStack.clear()
        originMarked = false
        Log.d(TAG, "🛑 BlindNav cleanup complete")
    }
    
    fun isOriginMarked(): Boolean = originMarked
    
    fun getTurnCount(): Int = originStack.size - 1
    
    fun getSession(): Session? = arSession
}

/**
 * ═══════════════════════════════════════════════════════════════
 * 🎨 AR BACKGROUND RENDERER
 * OpenGL ES 2.0 renderer for ARCore camera background
 * ═══════════════════════════════════════════════════════════════
 */
class ARBackgroundRenderer {
    
    private var textureId = -1
    private var program = 0
    private var positionAttrib = 0
    private var texCoordAttrib = 0
    
    private val quadCoords: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 2 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
    
    private val quadTexCoords: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 2 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
            position(0)
        }
    
    private val transformedTexCoords: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 2 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    
    fun createOnGlThread() {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        
        val vertexShader = """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
        """
        
        val fragmentShader = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES sTexture;
            varying vec2 v_TexCoord;
            void main() {
                gl_FragColor = texture2D(sTexture, v_TexCoord);
            }
        """
        
        program = createProgram(vertexShader, fragmentShader)
        positionAttrib = GLES20.glGetAttribLocation(program, "a_Position")
        texCoordAttrib = GLES20.glGetAttribLocation(program, "a_TexCoord")
    }
    
    fun getTextureId(): Int = textureId
    
    fun draw(frame: Frame) {
        frame.transformCoordinates2d(
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            quadCoords,
            Coordinates2d.TEXTURE_NORMALIZED,
            transformedTexCoords
        )
        
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        
        GLES20.glEnableVertexAttribArray(positionAttrib)
        GLES20.glVertexAttribPointer(positionAttrib, 2, GLES20.GL_FLOAT, false, 0, quadCoords)
        
        GLES20.glEnableVertexAttribArray(texCoordAttrib)
        GLES20.glVertexAttribPointer(texCoordAttrib, 2, GLES20.GL_FLOAT, false, 0, transformedTexCoords)
        
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        
        GLES20.glDisableVertexAttribArray(positionAttrib)
        GLES20.glDisableVertexAttribArray(texCoordAttrib)
    }
    
    private fun createProgram(vs: String, fs: String): Int {
        val v = loadShader(GLES20.GL_VERTEX_SHADER, vs)
        val f = loadShader(GLES20.GL_FRAGMENT_SHADER, fs)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, v)
        GLES20.glAttachShader(program, f)
        GLES20.glLinkProgram(program)
        return program
    }
    
    private fun loadShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }
}
