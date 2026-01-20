# 🧠 Emotion_Detection_Server

**(EN) Emotion Detection Server Integrated with Android Application**

## 📌 Project Overview

Emotion_Detection_Server is a backend component developed as part of the MoodMist system. It receives data from the Android application and performs **emotion detection and decision support** processes. The server processes multiple data sources—including facial expressions, music context, and heart rate—to enable emotion-aware system behavior.

The server communicates with the Android application over a **local network**, providing real-time emotion inference results.

---

## ⚙️ Core Functionalities

* Receive data from the Android application (images, music metadata, heart rate)
* Perform **AI-based facial emotion recognition**
* Analyze music context using the **ChatGPT API**
* Fuse multiple data sources for multimodal emotion inference
* Adapt decision-making based on available inputs only
* Return inferred emotional state to the Android application

---

## 🧩 Role in the System Architecture

```
Android App
   │
   │  (Wi-Fi / HTTP)
   ▼
Emotion_Detection_Server
   │
   ├─ Facial Emotion Analysis
   ├─ Music-Based Emotion Inference (LLM)
   └─ Physiological Context (Heart Rate)
   │
   ▼
MoodMist Decision Logic / ESP32
```

---

## 🛠️ Technologies Used

* Python (server and emotion processing)
* AI-based facial emotion recognition model
* ChatGPT API (music emotion inference)
* HTTP / REST-based client–server communication
* Local Area Network (LAN) operation

---

## 🚀 Installation & Execution

### 1️⃣ Clone the Repository

```bash
git clone https://github.com/your-username/Emotion_Detection_Server.git
cd Emotion_Detection_Server
```

### 2️⃣ Install Dependencies

```bash
pip install -r requirements.txt
```

### 3️⃣ Start the Server

```bash
python server.py
```

Once running, the Android application can send requests to the server over the local network.

---

## 🔒 Privacy & Data Security

* Facial images are **not stored persistently**
* All data is processed in real time
* No cloud storage or database logging is used

---

## 📌 Notes

* Heart rate data alone does not trigger emotion decisions
* The system is designed to operate gracefully under partial data availability

---