#include <ArduinoJson.h>
#include <HTTPClient.h>
#include <WiFi.h>

// --- WiFi Configuration ---
const char *ssid = "YOUR_WIFI_SSID";
const char *pass = "YOUR_WIFI_PASSWORD";

// --- Flask Server Configuration ---
const char *serverHost = "YOUR_SERVER_HOST_IP";
const int serverPort = 5000;

// --- Data Fetching Interval ---
const unsigned long fetchInterval =
    5000; // 5 seconds for faster demo mode response
unsigned long lastFetchTime = 0;

// --- Relay Pin Definitions ---
const int happyPin = 13;
const int sadPin = 12;
const int neutralPin = 14;
const int angryPin = 27;

// --- Global Variables for API Data ---
unsigned long sprayPeriodSeconds = 0; // Now in seconds (was minutes)
unsigned long sprayDurationSeconds = 0;
unsigned long sessionDurationMinutes = 0; // New: session duration in minutes
bool deviceOn = false;
String currentEmotion = "";
bool demoMode =
    false; // Demo mode: keep pin ON continuously without spray cycle

// --- Per-Emotion Session Tracking ---
// Each emotion maintains its own session time that decreases
unsigned long happySessionRemaining = 0; // Remaining session time in seconds
unsigned long sadSessionRemaining = 0;
unsigned long neutralSessionRemaining = 0;
unsigned long angrySessionRemaining = 0;

// Default session durations per emotion (in seconds)
const unsigned long HAPPY_DEFAULT_SESSION = 30 * 60;   // 30 minutes
const unsigned long SAD_DEFAULT_SESSION = 30 * 60;     // 30 minutes
const unsigned long NEUTRAL_DEFAULT_SESSION = 45 * 60; // 45 minutes
const unsigned long ANGRY_DEFAULT_SESSION = 30 * 60;   // 30 minutes

// Track last emotion to detect changes
String lastEmotion = "";
unsigned long lastEmotionChangeTime = 0;

// --- Session Tracking ---
unsigned long sessionStartTime = 0;
bool sessionActive = false;

// --- Timing Variables for Relays ---
unsigned long sprayPeriodMillis = 0;
unsigned long sprayDurationMillis = 0;
unsigned long lastSprayTimeHappy = 0;
unsigned long lastSprayTimeSad = 0;
unsigned long lastSprayTimeNeutral = 0;
unsigned long lastSprayTimeAngry = 0;

bool isSprayingHappy = false;
bool isSprayingSad = false;
bool isSprayingNeutral = false;
bool isSprayingAngry = false;

unsigned long sprayStartTimeHappy = 0;
unsigned long sprayStartTimeSad = 0;
unsigned long sprayStartTimeNeutral = 0;
unsigned long sprayStartTimeAngry = 0;

void setup() {
  Serial.begin(115200);
  delay(1000);

  pinMode(happyPin, OUTPUT);
  pinMode(sadPin, OUTPUT);
  pinMode(neutralPin, OUTPUT);
  pinMode(angryPin, OUTPUT);

  deactivateAllRelays();

  // Initialize session timers to defaults
  happySessionRemaining = HAPPY_DEFAULT_SESSION;
  sadSessionRemaining = SAD_DEFAULT_SESSION;
  neutralSessionRemaining = NEUTRAL_DEFAULT_SESSION;
  angrySessionRemaining = ANGRY_DEFAULT_SESSION;

  connectToWiFi();
}

void loop() {
  if (WiFi.status() != WL_CONNECTED) {
    Serial.println("WiFi koptu! Tekrar bağlanılıyor...");
    WiFi.disconnect();
    connectToWiFi();
    return;
  }

  unsigned long currentTime = millis();

  if (currentTime - lastFetchTime >= fetchInterval) {
    lastFetchTime = currentTime;
    fetchDataFromServer();
    // Refresh currentTime after fetch since sessionStartTime may have been set
    // inside
    currentTime = millis();
  }

  // --- Per-Emotion Session Tracking ---
  // Detect if emotion changed
  if (currentEmotion != lastEmotion && currentEmotion.length() > 0) {
    Serial.print("MOOD DEGISTI: ");
    Serial.print(lastEmotion);
    Serial.print(" -> ");
    Serial.println(currentEmotion);

    // Reset ALL session timers to defaults when mood changes
    happySessionRemaining = HAPPY_DEFAULT_SESSION;
    sadSessionRemaining = SAD_DEFAULT_SESSION;
    neutralSessionRemaining = NEUTRAL_DEFAULT_SESSION;
    angrySessionRemaining = ANGRY_DEFAULT_SESSION;

    // Reset ALL spray timings so spray cycle starts fresh
    // Using 0 triggers immediate spray (see handleEmotionRelay: lastSprayTime
    // == 0)
    lastSprayTimeHappy = 0;
    lastSprayTimeSad = 0;
    lastSprayTimeNeutral = 0;
    lastSprayTimeAngry = 0;

    isSprayingHappy = false;
    isSprayingSad = false;
    isSprayingNeutral = false;
    isSprayingAngry = false;

    sprayStartTimeHappy = 0;
    sprayStartTimeSad = 0;
    sprayStartTimeNeutral = 0;
    sprayStartTimeAngry = 0;

    lastEmotion = currentEmotion;
    lastEmotionChangeTime = currentTime;
    Serial.println("Tum seans ve spray sureleri sifirlandi.");

    // Debug: show spray config to verify values are valid
    Serial.print("DEBUG: sprayDurationSeconds=");
    Serial.print(sprayDurationSeconds);
    Serial.print(", sprayPeriodSeconds=");
    Serial.println(sprayPeriodSeconds);
  }

  // Only decrease session time if NOT in demo mode and device is on
  if (deviceOn && !demoMode && currentEmotion.length() > 0) {
    // Decrease current emotion's session every second
    static unsigned long lastSessionDecrease = 0;
    if (currentTime - lastSessionDecrease >= 1000) { // Every second
      lastSessionDecrease = currentTime;

      if (currentEmotion == "Happy" && happySessionRemaining > 0) {
        happySessionRemaining--;
        if (happySessionRemaining == 0) {
          Serial.println("HAPPY SEANS SURESI DOLDU!");
        }
      } else if (currentEmotion == "Sad" && sadSessionRemaining > 0) {
        sadSessionRemaining--;
        if (sadSessionRemaining == 0) {
          Serial.println("SAD SEANS SURESI DOLDU!");
        }
      } else if (currentEmotion == "Neutral" && neutralSessionRemaining > 0) {
        neutralSessionRemaining--;
        if (neutralSessionRemaining == 0) {
          Serial.println("NEUTRAL SEANS SURESI DOLDU!");
        }
      } else if (currentEmotion == "Angry" && angrySessionRemaining > 0) {
        angrySessionRemaining--;
        if (angrySessionRemaining == 0) {
          Serial.println("ANGRY SEANS SURESI DOLDU!");
        }
      }
    }
  }

  // Röle Kontrol Mantığı
  if (!deviceOn) {
    deactivateAllRelays();
    isSprayingHappy = false;
    isSprayingSad = false;
    isSprayingNeutral = false;
    isSprayingAngry = false;
  } else {
    // Demo mode: keep pin ON continuously (no spray cycle)
    if (demoMode) {
      handleDemoRelay(happyPin, currentEmotion, "Happy");
      handleDemoRelay(sadPin, currentEmotion, "Sad");
      handleDemoRelay(neutralPin, currentEmotion, "Neutral");
      handleDemoRelay(angryPin, currentEmotion, "Angry");
    } else {
      // Normal mode: sprayPeriod is now in SECONDS (not minutes)
      sprayPeriodMillis = sprayPeriodSeconds * 1000UL;
      sprayDurationMillis = sprayDurationSeconds * 1000UL;

      handleEmotionRelay(happyPin, currentEmotion, "Happy", lastSprayTimeHappy,
                         isSprayingHappy, sprayStartTimeHappy);
      handleEmotionRelay(sadPin, currentEmotion, "Sad", lastSprayTimeSad,
                         isSprayingSad, sprayStartTimeSad);
      handleEmotionRelay(neutralPin, currentEmotion, "Neutral",
                         lastSprayTimeNeutral, isSprayingNeutral,
                         sprayStartTimeNeutral);
      handleEmotionRelay(angryPin, currentEmotion, "Angry", lastSprayTimeAngry,
                         isSprayingAngry, sprayStartTimeAngry);
    }
  }
}

void connectToWiFi() {
  Serial.print("Baglaniliyor: ");
  Serial.println(ssid);

  WiFi.mode(WIFI_STA);
  WiFi.begin(ssid, pass);

  unsigned long startTime = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - startTime < 30000) {
    delay(500);
    Serial.print(".");
  }

  if (WiFi.status() == WL_CONNECTED) {
    Serial.println("\nWiFi Baglandi!");
    Serial.print("IP Adresi: ");
    Serial.println(WiFi.localIP());
  } else {
    Serial.println("\nWiFi Baglantisi Basarisiz.");
  }
}

void fetchDataFromServer() {
  if (WiFi.status() == WL_CONNECTED) {
    WiFiClient client;
    HTTPClient http;

    String serverPath =
        "http://" + String(serverHost) + ":" + String(serverPort) + "/device";

    http.begin(client, serverPath);
    http.setTimeout(3000);

    int httpResponseCode = http.GET();

    if (httpResponseCode > 0) {
      if (httpResponseCode == HTTP_CODE_OK) {
        String payload = http.getString();
        Serial.println("Gelen Ham Veri: " + payload);
        parseJsonData(payload);
      } else {
        Serial.print("Sunucu Hatasi: ");
        Serial.println(httpResponseCode);
      }
    } else {
      Serial.print("Baglanti Hatasi: ");
      Serial.println(httpResponseCode);
    }

    http.end();
  }
}

// --- GÜNCELLENEN PARSE FONKSİYONU ---
void parseJsonData(String jsonData) {
  // Liste verisi olduğu için buffer boyutunu 2048 yaptık
  DynamicJsonDocument doc(2048);

  DeserializationError error = deserializeJson(doc, jsonData);

  if (error) {
    Serial.print(F("JSON Ayristirma Hatasi: "));
    Serial.println(error.f_str());
    return;
  }

  // 1. Cihazın genel durumunu al (Root seviyesinde)
  if (doc.containsKey("deviceOn")) {
    // Hem boolean hem string "True"/"False" desteği
    if (doc["deviceOn"].is<bool>()) {
      deviceOn = doc["deviceOn"].as<bool>();
    } else {
      String dOn = doc["deviceOn"].as<String>();
      dOn.toLowerCase();
      deviceOn = (dOn == "true");
    }
  }

  // 1b. Demo mode kontrolü
  if (doc.containsKey("demoMode")) {
    if (doc["demoMode"].is<bool>()) {
      demoMode = doc["demoMode"].as<bool>();
    } else {
      String dm = doc["demoMode"].as<String>();
      dm.toLowerCase();
      demoMode = (dm == "true");
    }
    if (demoMode) {
      Serial.println("[DEMO MODE] Pin surekli acik kalacak");
    }
  } else {
    demoMode = false;
  }

  // 2. Seans süresini oku (dakika cinsinden)
  if (doc.containsKey("sessionDuration")) {
    unsigned long newSessionDuration =
        doc["sessionDuration"].as<unsigned long>();

    // Eğer yeni bir seans başladıysa (seans süresi değiştiyse veya ilk kez
    // alındıysa)
    if (newSessionDuration != sessionDurationMinutes || !sessionActive) {
      sessionDurationMinutes = newSessionDuration;
      if (deviceOn && sessionDurationMinutes > 0) {
        sessionStartTime = millis();
        sessionActive = true;
        Serial.print("YENI SEANS BASLADI! Sure: ");
        Serial.print(sessionDurationMinutes);
        Serial.println(" dakika");
      }
    }
  }

  // 3. Emotions listesini tara ve aktif duyguyu bul
  if (doc.containsKey("emotions")) {
    JsonArray emotions = doc["emotions"].as<JsonArray>();

    // En yüksek değeri bulmak için değişkenler
    String dominantEmotion = "None";
    unsigned long bestDuration = 0;
    unsigned long bestPeriod = 0;
    bool activeFound = false;

    for (JsonObject emotion : emotions) {
      // isActive alanını kontrol et (True/False veya "True"/"False")
      bool isActive = false;
      if (emotion["isActive"].is<bool>()) {
        isActive = emotion["isActive"].as<bool>();
      } else {
        String activeStr = emotion["isActive"].as<String>();
        activeStr.toLowerCase();
        isActive = (activeStr == "true");
      }

      // Eğer bu duygu aktifse, değerleri al
      if (isActive) {
        unsigned long duration = emotion["sprayDuration"].as<unsigned long>();

        // Bu duygunun sprayDuration değeri şu ana kadar bulunanlardan yüksek
        // mi?
        if (duration > bestDuration || !activeFound) {
          bestDuration = duration;
          dominantEmotion = emotion["name"].as<String>();
          bestPeriod = emotion["sprayPeriod"].as<unsigned long>();
          activeFound = true;
        }
      }
    }

    // En yüksek değere sahip duyguyu ata
    if (activeFound) {
      currentEmotion = dominantEmotion;
      sprayDurationSeconds = bestDuration;
      sprayPeriodSeconds = bestPeriod; // Now in seconds

      Serial.print("Dominant Duygu: ");
      Serial.print(currentEmotion);
      Serial.print(" | Koku: ");
      Serial.print(sprayDurationSeconds);
      Serial.print("sn | Bekleme: ");
      Serial.print(sprayPeriodSeconds);
      Serial.println("sn");
    } else {
      currentEmotion = "None";
      Serial.println("Aktif bir duygu bulunamadi.");
    }
  }

  // Kalan seans süresini göster (per-emotion)
  if (deviceOn && currentEmotion.length() > 0) {
    unsigned long remaining = 0;
    if (currentEmotion == "Happy")
      remaining = happySessionRemaining;
    else if (currentEmotion == "Sad")
      remaining = sadSessionRemaining;
    else if (currentEmotion == "Neutral")
      remaining = neutralSessionRemaining;
    else if (currentEmotion == "Angry")
      remaining = angrySessionRemaining;

    Serial.print(currentEmotion);
    Serial.print(" Seans kalan sure: ");
    Serial.print(remaining / 60); // Convert seconds to minutes
    Serial.print(" Dakika ");
    Serial.print(remaining % 60);
    Serial.println(" Saniye");
  }
}

void deactivateAllRelays() {
  digitalWrite(happyPin, HIGH);
  digitalWrite(sadPin, HIGH);
  digitalWrite(neutralPin, HIGH);
  digitalWrite(angryPin, HIGH);
}

// Demo mode: simply keep pin ON if emotion matches, OFF otherwise
void handleDemoRelay(int pin, const String &targetEmotion,
                     const char *emotionName) {
  bool emotionMatches = (currentEmotion == emotionName);

  if (emotionMatches) {
    digitalWrite(pin, LOW); // Relay ON (active LOW)
  } else {
    digitalWrite(pin, HIGH); // Relay OFF
  }
}

void handleEmotionRelay(int pin, const String &targetEmotion,
                        const char *emotionName, unsigned long &lastSprayTime,
                        bool &isSpraying, unsigned long &sprayStartTime) {
  bool emotionMatches = (currentEmotion == emotionName);

  if (emotionMatches) {
    // Check if it's time to start spraying
    // timeToSpray: either first time (lastSprayTime==0) or wait period has
    // passed
    bool waitPeriodPassed =
        (lastSprayTime == 0) || (millis() - lastSprayTime >= sprayPeriodMillis);
    bool validConfig = (sprayPeriodMillis > 0) && (sprayDurationMillis > 0);

    // Start spraying if not already spraying and wait period has passed
    if (!isSpraying && waitPeriodPassed && validConfig) {
      Serial.print(emotionName);
      Serial.println(" spraying BASLADI!");
      digitalWrite(pin, LOW); // LOW = relay ON
      isSpraying = true;
      sprayStartTime = millis();
      // Don't set lastSprayTime here - set it when spray ENDS
    }

    // Check if spray duration has elapsed - time to stop
    if (isSpraying) {
      if (millis() - sprayStartTime >= sprayDurationMillis) {
        Serial.print(emotionName);
        Serial.println(" spraying BITTI. Bekleme basladi...");
        digitalWrite(pin, HIGH); // HIGH = relay OFF
        isSpraying = false;
        lastSprayTime = millis(); // NOW start the wait period
      }
    }
  } else {
    // Different emotion - turn off this relay
    if (isSpraying || digitalRead(pin) == LOW) {
      digitalWrite(pin, HIGH);
      isSpraying = false;
    }
  }
}