plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.iris.digitaleye"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.iris.digitaleye"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }

        // NDK configuration for TensorFlow Lite
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    androidResources {
        noCompress += "tflite"
        noCompress += "lite"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE"
            excludes += "META-INF/LICENSE.txt"
            excludes += "META-INF/license.txt"
            excludes += "META-INF/NOTICE"
            excludes += "META-INF/NOTICE.txt"
            excludes += "META-INF/notice.txt"
            excludes += "META-INF/ASL2.0"
            excludes += "META-INF/*.kotlin_module"
        }
    }

    buildFeatures {
        viewBinding = true
        mlModelBinding = true
    }
}

dependencies {

    // ════════════════════════════════════════════════════════════════
    // ✅ DUAL BRAIN SYSTEM DEPENDENCIES
    // BRAIN 1: Detection (YOLO + Spatial Audio + Haptics)
    // BRAIN 2: Cognition (Gemini + GPS + Voice + Scene Description)
    // ════════════════════════════════════════════════════════════════

    // ============================================
    // AndroidX Core & Lifecycle
    // ============================================
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")

    // ============================================
    // Testing
    // ============================================
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // ════════════════════════════════════════════════════════════════
    // 🧠 BRAIN 1: DETECTION (YOLO + Spatial Audio + Haptics)
    // ════════════════════════════════════════════════════════════════

    // ============================================
    // CameraX - For real-time camera feed
    // ============================================
    val cameraxVersion = "1.3.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("androidx.camera:camera-extensions:$cameraxVersion")

    // ============================================
    // TensorFlow Lite - YOLOv8 Object Detection
    // ============================================
    val tfLiteVersion = "2.14.0"
    implementation("org.tensorflow:tensorflow-lite:$tfLiteVersion")
    implementation("org.tensorflow:tensorflow-lite-gpu:$tfLiteVersion")
    implementation("org.tensorflow:tensorflow-lite-support:0.4.4")
    implementation("org.tensorflow:tensorflow-lite-gpu-api:$tfLiteVersion")
    implementation("org.tensorflow:tensorflow-lite-gpu-delegate-plugin:0.4.4")

    // ════════════════════════════════════════════════════════════════
    // 🧠 BRAIN 2: COGNITION (Gemini + GPS + Voice + Scene Description)
    // ════════════════════════════════════════════════════════════════

    // ============================================
    // Coroutines - For async LLM API calls
    // ✅ CRITICAL: Required for VoiceManager & GeminiBrain
    // ============================================
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.0")

    // ============================================
    // Networking - For OpenRouter/Gemini API communication
    // ✅ Required for LLM vision + text responses
    // ============================================
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // ============================================
    // JSON Parsing - For API request/response
    // ✅ CRITICAL: Required for OpenRouter/Gemini API format
    // ============================================
    implementation("org.json:json:20240303")

    // ============================================
    // GPS Location Services (Part of Brain 2: Cognition)
    // FusedLocationProviderClient for GPS
    // Geocoder for address reverse lookup
    // ============================================
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // ============================================
    // Google Play Services - Base (required)
    // ============================================
    implementation("com.google.android.gms:play-services-base:18.5.0")
    implementation("com.google.android.gms:play-services-tasks:18.2.0")

    // ════════════════════════════════════════════════════════════════
    // 🌐 OPTIONAL: MULTILINGUAL SUPPORT
    // ════════════════════════════════════════════════════════════════

    // ============================================
    // ✅ Google ML Kit - On-Device Translation
    // FREE & OFFLINE Tamil/Hindi Translation
    // Downloads model once (~30-40MB), then offline
    // ============================================
    implementation("com.google.mlkit:translate:17.0.2")

    // ════════════════════════════════════════════════════════════════
    // 🧠 BRAIN 3: NAVIGATION (ARCore + ElevenLabs TTS)
    // ════════════════════════════════════════════════════════════════

    // ============================================
    // ARCore - Pose tracking for navigation
    // ============================================
    implementation("com.google.ar:core:1.43.0")
}

// ════════════════════════════════════════════════════════════════
// DEPENDENCY RESOLUTION - Prevent Version Conflicts
// ════════════════════════════════════════════════════════════════
configurations.all {
    resolutionStrategy {
        // TensorFlow Lite consistency (Brain 1)
        force("org.tensorflow:tensorflow-lite:2.14.0")
        force("org.tensorflow:tensorflow-lite-gpu:2.14.0")

        // Google Play Services consistency (Brain 3)
        force("com.google.android.gms:play-services-base:18.5.0")
        force("com.google.android.gms:play-services-tasks:18.2.0")
        force("com.google.android.gms:play-services-location:21.3.0")
    }
}
