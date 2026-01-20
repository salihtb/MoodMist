# 🌫️ MoodMist Android App

**An Intelligent, Emotion-Aware Atmosphere Assistant**

The MoodMist Android App is a modern Android application designed to intelligently personalize ambient atmosphere by analyzing the user’s emotional state and contextual signals. The application communicates wirelessly with the MoodMist hardware system (an ESP32-based scent diffusion device) to control when and which scent—or scent combination—is released into the environment.

The system leverages **multimodal emotion detection**, combining **facial expression analysis**, **music-based emotion inference**, and **heart rate data** to deliver a more contextual and reliable aromatherapy experience. Users may allow the system to operate fully automatically or manually intervene through direct controls when desired.

This project was developed using **Kotlin** and **Jetpack Compose**, following modern Android development best practices.

---

## ✨ Key Features

### 🔹 Emotion Profile Management

* Create emotion- or activity-based profiles such as *Focus*, *Relaxation*, or *Energizing*.
* Customize scent selection, spray duration, and activation intervals for each profile.
* Edit or delete profiles at any time.

### 🔹 Multiple Control Modes

* **Home Screen:** Switch between saved profiles and monitor the overall system state.
* **Manual Control:** Instantly trigger individual or combined scents based on immediate needs.
* **Image-Based Control:** Capture a photo using the device camera or select an image from the gallery to automatically generate an appropriate atmosphere through facial expression analysis.

### 🔹 Intelligent Multimodal Emotion Detection

* **Facial Expression Analysis:** AI-based emotion recognition using visual input.
* **Music-Based Analysis:** Song metadata obtained from Spotify is analyzed via the ChatGPT API to infer emotional context.
* **Heart Rate Integration:** Heart rate data is collected through a custom-developed smartwatch application.
* The system dynamically adapts to available data sources and does not block operation if one or more modalities are unavailable.

### 🔹 Advanced Alarm System

* **Time-Based Alarms:** Schedule one-time or interval-based activations.
* **Profile-Specific Alarms:** Assign a specific emotion profile to each alarm.
* **Smart Notifications:** Receive notifications indicating which profile was activated and the current system state.

### 🔹 Personalization

* Light and dark theme support.
* Multi-language support (English & Turkish).

---

## 🔧 System Architecture (Overview)

* **Mobile Application:** Android (Kotlin + Jetpack Compose)
* **Hardware:** ESP32-based MoodMist device
* **Communication:** Local Wi-Fi network
* **External Integrations:** Spotify API, ChatGPT API, Smartwatch Application

---

## 🚀 Installation & Setup

To run the project locally, follow these steps:

### 1️⃣ Clone the Repository

```bash
git clone https://github.com/your-username/moodmist-android-app.git
```

### 2️⃣ Open in Android Studio

Open the project using Android Studio (latest version recommended).

### 3️⃣ Install Dependencies

Gradle will automatically download all required libraries and dependencies.

### 4️⃣ Run the Application

Select an emulator or a physical Android device and launch the app.
Ensure that the MoodMist hardware is connected to the same local network.

---

## 📌 Notes

* Due to recent changes in the Spotify Web API, direct access to audio features such as *valence* and *energy* is no longer available. Music emotion analysis is therefore performed using the **ChatGPT API**.
* Facial images are processed **locally** on the device and are never stored on any server or database.
* Heart rate data is used only for real-time emotion inference and is not stored.

---