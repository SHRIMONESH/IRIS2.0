plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.iris_chennai"  // ✅ UPDATED namespace
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.iris_chennai"  // ✅ UPDATED applicationId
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

    // ============================================
    // AndroidX Core & Lifecycle
    // ============================================
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")

    // ============================================
    // Testing
    // ============================================
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // ============================================
    // CameraX - For real-time object detection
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

    // ============================================
    // Coroutines - For LLM async operations
    // ✅ CRITICAL: Required for LLMGuidanceEngine
    // ============================================
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    // ============================================
    // Networking - For Groq API calls
    // ✅ NEW: OkHttp is OPTIONAL but recommended
    // The LLM engine uses HttpURLConnection by default
    // ============================================
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // ============================================
    // JSON - For API request/response parsing
    // ✅ CRITICAL: Required for LLM API communication
    // Note: org.json is included in Android SDK, but
    // explicit dependency ensures latest version
    // ============================================
    implementation("org.json:json:20231013")

    // ============================================
    // Location Services (Optional)
    // Can be used for future location-aware features
    // ============================================
    implementation("com.google.android.gms:play-services-location:21.1.0")
}

// ============================================
// Force TensorFlow Lite version consistency
// Prevents conflicts between dependencies
// ============================================
configurations.all {
    resolutionStrategy {
        force("org.tensorflow:tensorflow-lite:2.14.0")
        force("org.tensorflow:tensorflow-lite-gpu:2.14.0")
    }
}
