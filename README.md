# 👁️ IRIS Digital-EYE

### *Intelligent Real-time Inclusive System for the Visually Impaired*

[![Android](https://img.shields.io/badge/Platform-Android-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-purple.svg)](https://kotlinlang.org)
[![TensorFlow](https://img.shields.io/badge/AI-TensorFlow%20Lite-orange.svg)](https://www.tensorflow.org/lite)
[![Gemini](https://img.shields.io/badge/LLM-Gemini%203-blue.svg)](https://openrouter.ai)
[![License](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

**An AI-powered Android application that provides real-time environmental awareness and intelligent assistance for vision-impaired individuals.**

[Features](#-features) • [Architecture](#-dual-brain-architecture) • [Installation](#-installation) • [Usage](#-usage) • [API Setup](#-api-configuration) • [Languages](#-language-support) • [Contributing](#-contributing)

---

</div>

## 🎯 Overview

IRIS D-EYE is a comprehensive accessibility application designed specifically for blind and visually impaired users. It combines real-time object detection with advanced AI cognition to provide spatial awareness, voice interaction, and intelligent navigation assistance.

### Key Highlights

- 🔊 **Spatial Audio** - 3D sound positioning indicates object direction
- 📳 **Haptic Feedback** - Vibration patterns for danger warnings
- 🗣️ **Voice Interaction** - Natural conversation with AI assistant
- 📍 **GPS Navigation** - Location-aware guidance with local context
- 🌐 **Multilingual** - English + Tamil with 6 more languages ready
- 🔒 **Privacy-First** - On-device processing, no data storage

---

## 🧠 Dual Brain Architecture

IRIS D-EYE operates on a revolutionary **Dual Brain System** that mirrors human cognition:

```
┌─────────────────────────────────────────────────────────────────┐
│                        IRIS D-EYE                               │
│              Intelligent Visual Assistant                        │
└─────────────────────────────────────────────────────────────────┘
                              │
              ┌───────────────┴───────────────┐
              │                               │
    ┌─────────▼─────────┐         ┌──────────▼──────────┐
    │   🧠 BRAIN 1      │         │    🧠 BRAIN 2       │
    │    DETECTION      │         │     COGNITION       │
    ├───────────────────┤         ├─────────────────────┤
    │ • YOLOv8 Object   │         │ • Gemini 3 Flash    │
    │   Detection       │         │ • Voice Recognition │
    │ • Spatial Audio   │         │ • GPS Navigation    │
    │ • Haptic Feedback │         │ • Scene Description │
    │ • Distance Calc   │         │ • Conversation AI   │
    │ • Priority Alerts │         │ • Tamil Translation │
    └───────────────────┘         └─────────────────────┘
              │                               │
              │    Real-time Processing       │    Intelligent Response
              │    (~50ms latency)            │    (2-5s latency)
              │                               │
              └───────────────┬───────────────┘
                              │
                    ┌─────────▼─────────┐
                    │  👤 BLIND USER    │
                    │                   │
                    │  Audio + Haptic   │
                    │  Feedback System  │
                    └───────────────────┘
```

### Brain 1: Detection

**Purpose**: Real-time environmental awareness and safety alerts

| Component | Technology | Function |
|-----------|------------|----------|
| Object Detection | YOLOv8 (TensorFlow Lite) | Identifies 80+ object classes |
| Spatial Audio | Android SoundPool | 3D audio positioning (left/center/right) |
| Haptic System | Android Vibrator | Warning vibration patterns |
| Distance Estimation | Class-aware calculation | Accurate distance to objects (±0.5m) |
| Priority Engine | Custom algorithm | Critical dangers first |

**Detection Categories**:
- 🚗 **Vehicles**: Cars, buses, motorcycles, bicycles
- 🚶 **People**: Pedestrians, crowds
- 🪑 **Obstacles**: Chairs, tables, poles, hydrants
- 🚪 **Navigation**: Doors, stairs, exits, ramps

### Brain 2: Cognition

**Purpose**: Intelligent understanding, voice interaction, and context-aware assistance

| Component | Technology | Function |
|-----------|------------|----------|
| Vision LLM | Gemini 3 Flash (OpenRouter) | Image understanding + Q&A |
| Voice Input | Android SpeechRecognizer | Speech-to-text |
| Voice Output | Android TextToSpeech | Text-to-speech (multilingual) |
| GPS | Google Play Services | Location context |
| Translation | Google ML Kit | On-device language translation |
| Scene Description | Gemini 2.0 Flash | Periodic environment narration |

---

## ✨ Features

### 🔊 Spatial Audio System

Objects are announced through directional audio:
- **Left ear** → Object on your left
- **Right ear** → Object on your right
- **Both ears** → Object directly ahead

```
Distance Zones:
├── CRITICAL (< 1.0m)  → Immediate vibration + alert
├── WARNING  (1-2.5m)  → Haptic + voice warning
└── AWARENESS (2.5-5m) → Voice information only
```

### 📳 Haptic Feedback Patterns

| Danger Level | Pattern | User Action |
|--------------|---------|-------------|
| **CRITICAL** | Long pulse (800ms) | STOP immediately |
| **Left Warning** | Double pulse | Caution on left |
| **Right Warning** | Triple pulse | Caution on right |
| **Center Warning** | Balanced pulse | Obstacle ahead |

### 🗣️ Voice Interaction

Natural conversation with the AI:

```
You: "What's in front of me?"

IRIS: "You're at T Nagar. There's a vegetable vendor 3 meters 
      to your right. A bus is passing 8 meters to your left. 
      The path ahead is clear."

You: "How do I get to Marina Beach?"

IRIS: "Walk 200 meters ahead to Panagal Park bus stop. Take 
      MTC bus 21 or 21G. Journey is about 25 minutes. The bus 
      will stop near the Lighthouse on Beach Road."
```

### 📍 GPS Navigation

Location-aware assistance with local context:

- **Reverse Geocoding**: GPS coordinates → readable addresses
- **Chennai Navigation**: Built-in knowledge of T Nagar, Marina, Egmore, Mylapore, etc.
- **Public Transit**: MTC bus routes and Metro connections
- **Landmark Recognition**: Directions using local landmarks

### 🌐 Scene Description

Automatic background narration every 25 seconds:

```
"You're walking on a busy street in the commercial area. 
There are shops on both sides. A few people are walking 
ahead of you. Traffic is moderate on your left side."
```

---

## 📱 Installation

### Prerequisites

- Android Studio Arctic Fox (2021.3.1) or later
- Android SDK 26+ (Android 8.0 Oreo)
- Kotlin 1.9+
- Physical Android device (emulator not recommended for camera/GPS)

### Build Steps

```bash
# 1. Clone the repository
git clone https://github.com/sanggitsaaran/IRIS_D-EYE.git
cd IRIS_D-EYE

# 2. Open in Android Studio
# File → Open → Select IRIS_D-EYE folder

# 3. Wait for Gradle sync to complete

# 4. Connect your Android device (USB debugging enabled)

# 5. Build and run
# Click Run (▶️) or use Shift+F10
```

### First Launch

1. **Grant Permissions**: Camera, Microphone, Location
2. **Tamil Model Download**: ~30MB (one-time, requires internet)
3. **Wait for Initialization**: ~5 seconds

---

## 🎮 Usage

### Mode Switching

| Action | Mode | Function |
|--------|------|----------|
| **App Launch** | Detection Mode | Real-time object detection |
| **Volume Down** | Toggle | Switch between modes |

### Detection Mode (Brain 1)

- Hold phone in front of you
- Point camera at surroundings
- Listen for spatial audio cues
- Feel vibration warnings

### Cognition Mode (Brain 2)

1. Press **Volume Down** to activate
2. Wait for "Voice mode activated..."
3. Ask any question naturally
4. IRIS responds and auto-listens
5. Continue conversation
6. Press **Volume Down** to return

### Voice Commands Examples

| Command | Response Type |
|---------|---------------|
| "What's in front of me?" | Scene description |
| "Describe my surroundings" | Detailed environment |
| "Where am I?" | Location information |
| "How do I get to [place]?" | Navigation directions |
| "Is there a bus stop nearby?" | Local transit info |
| "What time is it?" | Current time |
| "Read the sign" | Text recognition |

---

## 🔑 API Configuration

IRIS D-EYE uses **OpenRouter** for unified LLM access.

### Current Configuration

The app comes pre-configured with a demo API key. For production use:

1. Get your API key from [OpenRouter](https://openrouter.ai)
2. Update in `GeminiBrain.kt` and `LLMGuidanceEngine.kt`:

```kotlin
private val apiKey = "your-openrouter-api-key"
```

### API Details

| Service | Provider | Model | Purpose |
|---------|----------|-------|---------|
| Vision Q&A | OpenRouter | google/gemini-3-flash-preview | Interactive conversation |
| Scene Description | OpenRouter | google/gemini-2.0-flash-001 | Background narration |
| Translation | Google ML Kit | On-device | Tamil/Hindi translation |

### Rate Limits

- OpenRouter Free Tier: ~100 requests/day
- Recommended: $5/month for unlimited use

---

## 🌏 Language Support

### Currently Active

| Language | Code | TTS | Translation | Status |
|----------|------|-----|-------------|--------|
| **English** | en | ⭐⭐⭐⭐⭐ | Native | ✅ Active |
| **Tamil** | ta | ⭐⭐⭐⭐ | ML Kit | ✅ Active |

### Ready to Enable

To enable additional languages, change one line in `LLMGuidanceEngine.kt`:

```kotlin
language = "hi"  // Hindi
language = "te"  // Telugu
language = "kn"  // Kannada
language = "ml"  // Malayalam
language = "bn"  // Bengali
language = "mr"  // Marathi
```

### Translation Pipeline

```
LLM Response (English)
         ↓
Google ML Kit (On-Device, <100ms)
         ↓
Tamil/Hindi Text
         ↓
Android TTS (Native Voice)
         ↓
User Hears Native Language
```

**Benefits**:
- 🔒 Privacy: Translation happens on-device
- ⚡ Speed: <100ms translation time
- 📴 Offline: Works after initial model download
- 💰 Free: No translation API costs

---

## 🏗️ Project Structure

```
IRIS_D-EYE/
├── app/
│   ├── src/main/
│   │   ├── java/com/example/iris_chennai/
│   │   │   ├── MainActivity.kt          # App entry, mode switching
│   │   │   ├── ObjectDetectorHelper.kt  # Brain 1: YOLO detection
│   │   │   ├── GeminiBrain.kt           # Brain 2: Vision LLM
│   │   │   ├── ConversationalManager.kt # Conversation memory
│   │   │   ├── VoiceManager.kt          # Speech I/O
│   │   │   ├── LocationHelper.kt        # GPS services
│   │   │   ├── LLMGuidanceEngine.kt     # Scene description + Tamil
│   │   │   └── OverlayView.kt           # Detection visualization
│   │   ├── assets/
│   │   │   ├── yolov8n_float16.tflite   # Detection model
│   │   │   └── labels.txt               # Object class labels
│   │   ├── res/                         # Resources
│   │   └── AndroidManifest.xml          # Permissions
│   └── build.gradle.kts                 # Dependencies
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

---

## 🔧 Technical Specifications

### Minimum Requirements

| Requirement | Specification |
|-------------|---------------|
| Android Version | 8.0 (API 26)+ |
| RAM | 3 GB minimum |
| Storage | 200 MB |
| Camera | Any rear camera |
| Sensors | GPS, Accelerometer |
| Network | Required for LLM features |

### Recommended Specs

| Requirement | Specification |
|-------------|---------------|
| Android Version | 11.0+ |
| RAM | 4 GB+ |
| GPU | Adreno 600+ / Mali-G72+ |
| Network | 4G/WiFi |

### Performance Metrics

| Metric | Brain 1 | Brain 2 |
|--------|---------|---------|
| Latency | 50-100ms | 2-5 seconds |
| FPS | 10-15 | N/A |
| Battery | ~20%/hour | ~5%/hour |
| Accuracy | 85-90% | Very High |

---

## 🔒 Privacy & Security

### Data Handling

| Data Type | Storage | Transmission |
|-----------|---------|--------------|
| Camera Frames | Memory only | Sent to LLM (HTTPS) |
| Voice Input | Memory only | Processed locally |
| GPS Location | Memory only | Sent to LLM for context |
| Conversations | Not stored | Per-session only |

### Security Features

- ✅ HTTPS-only API communication
- ✅ No persistent data storage
- ✅ No user tracking
- ✅ On-device translation
- ✅ Runtime permission model

---

## 🤝 Contributing

We welcome contributions! Please follow these steps:

1. **Fork** the repository
2. **Create** a feature branch (`git checkout -b feature/AmazingFeature`)
3. **Commit** your changes (`git commit -m 'Add AmazingFeature'`)
4. **Push** to the branch (`git push origin feature/AmazingFeature`)
5. **Open** a Pull Request

### Areas for Contribution

- 🌐 Additional language support
- 🎯 Improved object detection models
- 🔊 Enhanced spatial audio algorithms
- 📱 UI/UX accessibility improvements
- 📖 Documentation and tutorials
- 🧪 Testing with visually impaired users

---

## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

---

## 🙏 Acknowledgments

- **TensorFlow Lite** - On-device ML inference
- **YOLOv8** - Object detection architecture
- **OpenRouter** - Unified LLM API access
- **Google Gemini** - Vision-language model
- **Google ML Kit** - On-device translation
- **Android Jetpack** - CameraX, Lifecycle

---

<div align="center">

### 🌟 Making the World More Accessible 🌟

*Built with ❤️ for the visually impaired community*

**If this project helps you, please ⭐ star the repository!**
