<p align="center">
  <img src="LOGOIRIS.png" alt="IRIS Logo" width="180"/>
</p>

<h1 align="center">IRIS — Intelligent Real-world Interaction System</h1>

<p align="center">
  <strong>A Triple-Brain AI Navigation System for the Visually Impaired</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android"/>
  <img src="https://img.shields.io/badge/Kotlin-1.9+-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin"/>
  <img src="https://img.shields.io/badge/AI-YOLOv8-FF6F00?style=for-the-badge&logo=tensorflow&logoColor=white" alt="YOLOv8"/>
  <img src="https://img.shields.io/badge/LLM-Gemini%203%20Flash-4285F4?style=for-the-badge&logo=google&logoColor=white" alt="Gemini"/>
  <img src="https://img.shields.io/badge/AR-ARCore-000000?style=for-the-badge&logo=google&logoColor=white" alt="ARCore"/>
  <img src="https://img.shields.io/badge/TTS-ElevenLabs-000000?style=for-the-badge" alt="ElevenLabs"/>
</p>

<p align="center">
  <a href="#overview">Overview</a> •
  <a href="#triple-brain-architecture">Architecture</a> •
  <a href="#key-features">Features</a> •
  <a href="#technology-stack">Tech Stack</a> •
  <a href="#installation">Installation</a> •
  <a href="#usage">Usage</a> •
  <a href="#api-configuration">API Setup</a>
</p>

---

## Overview

**IRIS** (Intelligent Real-world Interaction System) is a production-grade Android application engineered to empower visually impaired individuals with real-time environmental awareness, intelligent conversational assistance, and autonomous indoor navigation capabilities.

Built on a revolutionary **Triple-Brain Architecture**, IRIS seamlessly integrates on-device computer vision, cloud-based large language models, and augmented reality spatial tracking to deliver a comprehensive assistive experience that adapts to the user's context and needs.

<p align="center">
  <img src="app/src/main/assets/IRIS12.png" alt="IRIS Brain 1 & 2 Workflow" width="85%"/>
</p>

---

## Triple-Brain Architecture

IRIS operates on three specialized neural subsystems, each optimized for distinct cognitive tasks:

```
╔═══════════════════════════════════════════════════════════════════════════════╗
║                              IRIS TRIPLE-BRAIN SYSTEM                         ║
╠═══════════════════════════════════════════════════════════════════════════════╣
║                                                                               ║
║   ┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐            ║
║   │   🧠 BRAIN 1    │   │   🧠 BRAIN 2    │   │   🧠 BRAIN 3    │            ║
║   │   DETECTION     │   │   COGNITION     │   │   NAVIGATION    │            ║
║   ├─────────────────┤   ├─────────────────┤   ├─────────────────┤            ║
║   │ • YOLOv8        │   │ • Gemini 3 Flash│   │ • ARCore Pose   │            ║
║   │ • TensorFlow    │   │ • OpenRouter    │   │ • ElevenLabs    │            ║
║   │ • Spatial Audio │   │ • Voice I/O     │   │ • Turn Tracking │            ║
║   │ • Haptic Alert  │   │ • GPS Context   │   │ • Return Path   │            ║
║   └────────┬────────┘   └────────┬────────┘   └────────┬────────┘            ║
║            │                     │                     │                      ║
║            └─────────────────────┼─────────────────────┘                      ║
║                                  │                                            ║
║                         ┌────────▼────────┐                                   ║
║                         │  VOLUME CONTROL │                                   ║
║                         │  VOL↓: Brain 1↔2│                                   ║
║                         │  VOL↑: Brain 3  │                                   ║
║                         └─────────────────┘                                   ║
║                                                                               ║
╚═══════════════════════════════════════════════════════════════════════════════╝
```

### Brain 1 — Detection (Always-On Awareness)

The **Detection Brain** provides continuous environmental monitoring through real-time object detection:

| Component | Technology | Purpose |
|-----------|------------|---------|
| Object Detection | YOLOv8n (TensorFlow Lite) | Identify 80+ object classes at 30+ FPS |
| Spatial Audio | Android AudioTrack | 3D sound positioning for object direction |
| Haptic Feedback | VibrationEffect API | Proximity warnings via vibration patterns |
| Distance Estimation | Bounding-box heuristics | Approximate object distance calculation |

**Output:** Spoken alerts like *"Person, 2 meters, left"* with corresponding spatial audio cues and haptic pulses for critical proximity warnings.

---

### Brain 2 — Cognition (Intelligent Assistant)

The **Cognition Brain** enables natural language interaction with full scene understanding:

| Component | Technology | Purpose |
|-----------|------------|---------|
| Vision LLM | Gemini 3 Flash (OpenRouter) | Scene analysis from camera frames |
| Text LLM | Gemini 2.0 Flash | Conversational responses |
| Voice Input | Android SpeechRecognizer | Hands-free voice commands |
| Voice Output | Android TextToSpeech | Natural speech responses |
| Location | Google Play Services | GPS context for navigation queries |
| Translation | ML Kit Translate | Tamil language support |

**Interaction Flow:**
1. User presses **Volume Down** to activate
2. Speaks natural query: *"What's in front of me?"*
3. Current camera frame is analyzed by Gemini Vision
4. Response is spoken with location context: *"You're at Anna Nagar. There's a coffee shop entrance 5 meters ahead with steps."*

---

### Brain 3 — Navigation (Indoor Pathfinding)

The **Navigation Brain** provides autonomous indoor navigation using augmented reality:

| Component | Technology | Purpose |
|-----------|------------|---------|
| Spatial Tracking | Google ARCore | 6-DoF pose estimation |
| Turn Detection | Quaternion → Euler | Track 45°–135° rotations |
| Path Memory | Pose Stack | Remember turns for return navigation |
| Voice Guidance | ElevenLabs TTS | High-quality multilingual speech |
| Rendering | OpenGL ES 3.0 | AR camera background |

<p align="center">
  <img src="app/src/main/assets/IRIS3.png" alt="IRIS Brain 3 Navigation Workflow" width="85%"/>
</p>

**Navigation Flow:**
1. User presses **Volume Up** to activate Navigation Mode
2. Press **Volume Up** again to mark origin point
3. Walk freely — system tracks all turns automatically
4. Press **Volume Up** for return guidance: *"Turn around. Walk 3 meters. Turn left."*
5. Press **Volume Down** to exit Navigation Mode

---

## Key Features

### Accessibility-First Design

- **Zero Visual UI Dependency** — All interactions via voice and haptics
- **Simple Controls** — Only volume buttons required for full operation
- **Continuous Feedback** — Never silent; always informing the user
- **Offline Capable** — Brain 1 works without internet connectivity

### Intelligent Multimodal Fusion

- **Context Awareness** — GPS location enriches all responses
- **Scene Memory** — Conversation history for follow-up questions
- **Adaptive Alerts** — Priority-based object announcements (dangers first)
- **Language Switching** — Seamless English/Tamil/Hindi transitions

### Privacy & Performance

- **On-Device Detection** — YOLOv8 runs locally, no cloud upload
- **Minimal Data Transfer** — Only voice queries sent to LLM
- **Efficient Processing** — Optimized for real-time mobile performance
- **Battery Conscious** — Lazy initialization for unused features

---

## Technology Stack

### Core Technologies

| Layer | Technology | Version |
|-------|------------|---------|
| Platform | Android (Kotlin) | API 26+ (Android 8.0+) |
| Build System | Gradle (Kotlin DSL) | 8.x |
| Camera | CameraX | 1.3.1 |
| ML Runtime | TensorFlow Lite | 2.14.0 |
| AR Framework | Google ARCore | 1.43.0 |
| Location | Google Play Services | 21.0.1 |

### AI & ML Services

| Service | Provider | Usage |
|---------|----------|-------|
| Vision LLM | Gemini 3 Flash via OpenRouter | Scene understanding from images |
| Text LLM | Gemini 2.0 Flash via OpenRouter | Conversational responses |
| Object Detection | YOLOv8n (COCO) | 80-class real-time detection |
| Translation | Google ML Kit | English ↔ Tamil translation |
| Speech Synthesis | **ElevenLabs** | Premium multilingual TTS for navigation |

### ElevenLabs Integration

IRIS leverages **ElevenLabs' Eleven Multilingual v2** model for Brain 3 navigation guidance, providing:

- **Natural Human Voice** — High-fidelity speech that's easier to understand in noisy environments
- **Multilingual Support** — Native-quality voices for English, Hindi, and Tamil
- **Low Latency** — Streaming audio for real-time navigation commands
- **Voice Customization** — Male/female voice options per language

```kotlin
// ElevenLabs TTS integration in BlindNavManager
private val elevenLabsTTS = ElevenLabsTTS(
    apiKey = "your-api-key",
    modelId = "eleven_multilingual_v2"
)

// High-quality navigation guidance
elevenLabsTTS.speak(
    text = "Turn left and walk 5 meters",
    langCode = "EN",
    gender = "FEMALE"
)
```

---

## Installation

### Prerequisites

- Android Studio Hedgehog (2023.1.1) or later
- Android SDK 26+ (target SDK 36)
- Physical Android device with:
  - Camera
  - Microphone
  - ARCore support (for Brain 3)
  - Google Play Services

### Build Steps

```bash
# Clone the repository
git clone https://github.com/sanggitsaaran/IRIS_D-EYE.git
cd IRIS_D-EYE

# Build debug APK
./gradlew assembleDebug

# Install on connected device
./gradlew installDebug
```

### APK Location

```
app/build/outputs/apk/debug/app-debug.apk
```

---

## Usage

### Quick Start

1. **Launch IRIS** — App starts in Detection Mode (Brain 1)
2. **Grant Permissions** — Camera, Microphone, Location when prompted
3. **Start Exploring** — Immediate object detection and spatial audio

### Control Reference

| Action | Control | Mode |
|--------|---------|------|
| Toggle Detection ↔ Cognition | **Volume Down** | Brain 1 ↔ Brain 2 |
| Activate Navigation | **Volume Up** | Enter Brain 3 |
| Mark Origin / Get Guidance | **Volume Up** | While in Brain 3 |
| Exit Navigation | **Volume Down** | Return to Brain 1 |
| Toggle Haptics | **Long Press Screen** | Brain 1 only |

### Voice Commands (Brain 2)

- *"What do you see?"*
- *"Is there a door nearby?"*
- *"How do I get to the elevator?"*
- *"What's the weather like?"*
- *"Read the sign in front of me"*

---

## API Configuration

### Required API Keys

Create accounts and obtain API keys from:

1. **OpenRouter** — [openrouter.ai](https://openrouter.ai) (for Gemini LLM access)
2. **ElevenLabs** — [elevenlabs.io](https://elevenlabs.io) (for premium TTS)

### Configuration

Update the following files with your API keys:

**GeminiBrain.kt:**
```kotlin
private val apiKey = "your-openrouter-api-key"
```

**BlindNavManager.kt:**
```kotlin
private val elevenLabsApiKey = "your-elevenlabs-api-key"
```

> ⚠️ **Security Note:** For production deployment, store API keys in `local.properties` or use Android's EncryptedSharedPreferences.

---

## Project Structure

```
IRIS_D-EYE/
├── app/
│   ├── src/main/
│   │   ├── java/com/example/iris_chennai/
│   │   │   ├── MainActivity.kt          # Triple-Brain coordinator
│   │   │   ├── ObjectDetectorHelper.kt  # Brain 1: YOLO + Spatial Audio
│   │   │   ├── LLMGuidanceEngine.kt     # Brain 1: Alert prioritization
│   │   │   ├── GeminiBrain.kt           # Brain 2: OpenRouter/Gemini
│   │   │   ├── VoiceManager.kt          # Brain 2: Speech I/O
│   │   │   ├── ConversationalManager.kt # Brain 2: Context management
│   │   │   ├── LocationHelper.kt        # Brain 2: GPS integration
│   │   │   ├── BlindNavManager.kt       # Brain 3: ARCore navigation
│   │   │   ├── ElevenLabsTTS.kt         # Brain 3: Premium TTS
│   │   │   └── OverlayView.kt           # Detection visualization
│   │   ├── assets/
│   │   │   ├── yolov8n_float16.tflite   # Detection model
│   │   │   └── labels.txt               # COCO class labels
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── LOGOIRIS.png                          # Project logo
├── README.md
└── build.gradle.kts
```

---

## System Requirements

### Minimum Requirements

| Requirement | Specification |
|-------------|---------------|
| Android Version | 8.0 (API 26) |
| RAM | 4 GB |
| Storage | 200 MB |
| Camera | Rear-facing |
| Network | Required for Brain 2 & 3 |

### Recommended for Optimal Performance

| Requirement | Specification |
|-------------|---------------|
| Android Version | 12+ (API 31+) |
| RAM | 6+ GB |
| Processor | Snapdragon 700+ series |
| ARCore | Certified device |

---

## Acknowledgments

IRIS was developed with the support of cutting-edge AI platforms:

- **Google** — ARCore, ML Kit, Play Services, Gemini
- **OpenRouter** — Unified LLM API access
- **ElevenLabs** — State-of-the-art voice synthesis
- **TensorFlow** — Mobile ML runtime
- **Ultralytics** — YOLOv8 architecture

---

## Team

Developed by **Team IRIS** for accessibility innovation.

---

<p align="center">
  <strong>IRIS — Empowering Independence Through Intelligent Vision</strong>
</p>

<p align="center">
  <em>"Technology should adapt to people, not the other way around."</em>
</p>
