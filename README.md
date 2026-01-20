# 🌫️ MoodMist

**Emotion-Aware Smart Aromatherapy System**

---

### 📌 Project Overview

MoodMist is an intelligent aromatherapy system designed to automatically and adaptively personalize ambient atmosphere based on the user’s emotional state. The system combines **facial expression analysis**, **music-based emotion inference**, and **heart rate data** to perform multimodal emotion detection and trigger appropriate scent diffusion.

The project consists of three main components: an **Android mobile application**, an **emotion detection server**, and an **ESP32-based hardware system**. Users can operate the system in both fully automated and manual modes.

---

### 🧩 System Components

```
MoodMist/
│
├── Android_App/                # Android mobile application (Kotlin + Jetpack Compose)
│
├── Emotion_Detection_Server/   # Emotion detection & decision server (Python)
│
└── README.md                   # This file (root project overview)
```

#### 📱 Android App

* Emotion profile creation and management
* Manual and automated control modes
* Camera-based facial emotion analysis
* Spotify integration (music emotion inference via ChatGPT API)
* Heart rate acquisition from a custom smartwatch app

📄 See: `Android_App/README.md`

---

#### 🧠 Emotion Detection Server

* Receives data from the Android application
* AI-based facial emotion recognition
* LLM-based music emotion inference
* Multimodal decision logic
* Local network communication

📄 See: `Emotion_Detection_Server/README.md`

---

### ⚙️ Overall System Flow

```
Android App
   │
   │ (Wi-Fi / HTTP)
   ▼
Emotion Detection Server
   │
   ▼
Decision Logic
   │
   ▼
ESP32-Based MoodMist Device
```

---
