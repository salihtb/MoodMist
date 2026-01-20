package com.example.app2.network

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.app2.data.DeviceStatus
import com.example.app2.data.EmotionSetting // Import the new data class
import kotlinx.coroutines.Dispatchers
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

class NetworkManager {
    companion object {
        fun updateDeviceRequest(
            deviceOn: Boolean,
            emotionSettings: List<EmotionSetting>, // Updated parameter
            onResponse: (Boolean, String?) -> Unit
        ) {
            // Stop demo mode when manual control is used
            com.example.app2.service.DemoModeService.requestStop()
            
            val emotionsJsonArray = JSONArray()
            emotionSettings.forEach { setting ->
                val emotionJson = JSONObject().apply {
                    put("name", setting.name)
                    put("sprayPeriod", setting.sprayPeriod)
                    put("sprayDuration", setting.sprayDuration)
                    put("isActive", setting.isActive)
                }
                emotionsJsonArray.put(emotionJson)
            }

            val jsonPayload = JSONObject().apply {
                put("deviceOn", deviceOn)
                put("emotions", emotionsJsonArray)
            }.toString()

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonPayload.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("http://192.168.68.52:5000/upload-manual") // Ensure your backend expects this new structure
                .post(requestBody)
                .build()
            val client = OkHttpClient()
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e("NetworkManager", "Request failed: ${e.message}")
                    onResponse(false, e.message)
                }
                override fun onResponse(call: Call, response: Response) {
                    onResponse(response.isSuccessful, response.body?.string())
                }
            })
        }

        fun sendPhotoRequest(
            bitmap: Bitmap,
            songArtist: String? = null,
            songTrack: String? = null,
            songGenre: String? = null,
            heartRate: Int? = null,
            onResponse: (Boolean, String?) -> Unit
        ) {
            // Stop demo mode when photo is uploaded
            com.example.app2.service.DemoModeService.requestStop()
            
            val outputStream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
            val byteArray = outputStream.toByteArray()
            val base64String = Base64.encodeToString(byteArray, Base64.NO_WRAP)
            
            // Build JSON with photo and song info for server-side OpenAI mood detection
            val jsonObject = org.json.JSONObject().apply {
                put("photo", base64String)
                if (!songArtist.isNullOrBlank()) {
                    put("songArtist", songArtist)
                }
                if (!songTrack.isNullOrBlank()) {
                    put("songTrack", songTrack)
                }
                if (!songGenre.isNullOrBlank()) {
                    put("songGenre", songGenre)
                }
                if (heartRate != null && heartRate > 0) {
                    put("heartRate", heartRate)
                }
            }
            
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonObject.toString().toRequestBody(mediaType)
            val request = Request.Builder()
                .url("http://192.168.68.52:5000/upload-photo")
                .post(requestBody)
                .build()
            val client = OkHttpClient()
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    onResponse(false, e.message)
                }
                override fun onResponse(call: Call, response: Response) {
                    onResponse(response.isSuccessful, response.body?.string())
                }
            })
        }

        fun getDeviceStatus(
            onResponse: (Boolean, String?, DeviceStatus?) -> Unit
        ) {
            val request = Request.Builder()
                .url("http://192.168.68.52:5000/device") // Ensure your backend returns the new structure
                .build()
            val client = OkHttpClient()
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e("NetworkManager", "GET failed: ${e.message}")
                    onResponse(false, e.message, null)
                }
                override fun onResponse(call: Call, response: Response) {
                    response.body?.string()?.let { bodyString ->
                        try {
                            val jsonObject = JSONObject(bodyString)
                            val deviceOn = jsonObject.getBoolean("deviceOn")
                            val emotionsJsonArray = jsonObject.getJSONArray("emotions")
                            val emotionSettingsList = mutableListOf<EmotionSetting>()
                            for (i in 0 until emotionsJsonArray.length()) {
                                val emotionJson = emotionsJsonArray.getJSONObject(i)
                                emotionSettingsList.add(
                                    EmotionSetting(
                                        name = emotionJson.getString("name"),
                                        sprayPeriod = emotionJson.getDouble("sprayPeriod").toFloat(),
                                        sprayDuration = emotionJson.getDouble("sprayDuration").toFloat(),
                                        isActive = emotionJson.getBoolean("isActive")
                                    )
                                )
                            }
                            val status = DeviceStatus(
                                emotions = emotionSettingsList,
                                deviceOn = deviceOn
                            )
                            onResponse(true, null, status)
                        } catch (e: Exception) {
                            Log.e("NetworkManager", "Error parsing device status: ${e.message}")
                            onResponse(false, "Error parsing device status: ${e.message}", null)
                        }
                    } ?: onResponse(false, "Empty response", null)
                }
            })
        }

        /**
         * Send song info to server for automatic Spotify mood update.
         * Called when song changes and music is playing.
         */
        fun updateSpotifyMood(
            songArtist: String,
            songTrack: String,
            songGenre: String? = null,
            heartRate: Int? = null,
            stopDemoMode: Boolean = false,  // Flag to force exit demo mode
            onResponse: (Boolean, String?) -> Unit
        ) {
            val jsonObject = org.json.JSONObject().apply {
                put("songArtist", songArtist)
                put("songTrack", songTrack)
                if (!songGenre.isNullOrBlank()) {
                    put("songGenre", songGenre)
                }
                if (heartRate != null && heartRate > 0) {
                    put("heartRate", heartRate)
                }
                if (stopDemoMode) {
                    put("stopDemoMode", true)
                }
            }
            
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonObject.toString().toRequestBody(mediaType)
            val request = Request.Builder()
                .url("http://192.168.68.52:5000/update-spotify")
                .post(requestBody)
                .build()
            
            val client = OkHttpClient()
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e("NetworkManager", "Spotify update failed: ${e.message}")
                    onResponse(false, e.message)
                }
                override fun onResponse(call: Call, response: Response) {
                    val body = response.body?.string()
                    Log.d("NetworkManager", "Spotify update response: $body")
                    onResponse(response.isSuccessful, body)
                }
            })
        }

        /**
         * Send demo mood to server.
         * In demo mode, only the mood from the timeline is used (no face/heart data).
         */
        fun sendDemoMood(
            mood: String,
            songId: String,
            currentSecond: Int,
            isPaused: Boolean = false,
            onResponse: (Boolean, String?) -> Unit
        ) {
            val jsonObject = org.json.JSONObject().apply {
                put("mood", mood)
                put("songId", songId)
                put("currentSecond", currentSecond)
                put("isPaused", isPaused)
            }
            
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = jsonObject.toString().toRequestBody(mediaType)
            val request = Request.Builder()
                .url("http://192.168.68.52:5000/demo-mood")
                .post(requestBody)
                .build()
            
            val client = OkHttpClient()
            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Log.e("NetworkManager", "Demo mood failed: ${e.message}")
                    onResponse(false, e.message)
                }
                override fun onResponse(call: Call, response: Response) {
                    val body = response.body?.string()
                    Log.d("NetworkManager", "Demo mood response: $body")
                    onResponse(response.isSuccessful, body)
                }
            })
        }
    }
}